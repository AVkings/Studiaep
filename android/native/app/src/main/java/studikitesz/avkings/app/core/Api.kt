package studikitesz.avkings.app.core

import android.util.Log
import studikitesz.avkings.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class ApiError(message: String, val status: Int = 0) : Exception(message)

/**
 * Talks to the existing StudioKitEZ worker.
 *
 * Calls carry the app key (x-sk-app-key) when one is configured, the HMAC
 * session (x-sk-session) after sign-in, and a short first-party site token
 * (x-sk-site) for the strict origin gate. The gate is a "no Origin header plus
 * proof" check, and a native client has no Origin, so either the app key or the
 * site token must be present.
 */
class Api(private val sessions: SessionStore) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(50, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    @Volatile private var siteToken: String = ""
    @Volatile private var siteStamp: Long = 0L

    val apiBase: String get() = BuildConfig.API_BASE
    val siteBase: String get() = BuildConfig.SITE_BASE

    // ---------------------------------------------------------------- core

    suspend fun call(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        withSession: Boolean = true,
    ): JSONObject = withContext(Dispatchers.IO) {
        var attempt = 0
        var lastError: ApiError? = null
        while (attempt < 2) {
            val response = runCatching { execute(path, method, body, withSession) }
            val error = response.exceptionOrNull()
            if (error == null) return@withContext response.getOrThrow()

            val apiError = error as? ApiError
            val gated = apiError != null && apiError.status == 403 &&
                apiError.message?.contains("Unknown request", ignoreCase = true) == true
            if (gated && attempt == 0) {
                siteStamp = 0L
                attempt++
                continue
            }
            lastError = apiError ?: ApiError(error.message ?: "Network error")
            break
        }
        throw lastError ?: ApiError("Request failed")
    }

    private fun execute(
        path: String,
        method: String,
        body: JSONObject?,
        withSession: Boolean,
    ): JSONObject {
        if (siteStamp == 0L || System.currentTimeMillis() - siteStamp > 120_000L) refreshSiteToken()

        val url = if (path.startsWith("http")) path else apiBase + path
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "StudiKitEZ/32 (Android)")
            .header("X-SK-App-Version", APP_VERSION)

        if (BuildConfig.APP_API_KEY.isNotBlank()) {
            builder.header("X-SK-App-Key", BuildConfig.APP_API_KEY)
        }
        if (siteToken.isNotBlank()) builder.header("X-SK-Site", siteToken)
        if (withSession) {
            sessions.read()?.token?.takeIf { it.isNotBlank() }?.let {
                builder.header("X-SK-Session", it)
            }
        }

        val requestBody = when {
            body != null -> body.toString().toRequestBody(jsonType)
            method == "POST" -> "{}".toRequestBody(jsonType)
            else -> null
        }
        builder.method(method, requestBody)

        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = try {
                if (text.isBlank()) JSONObject() else JSONObject(text)
            } catch (t: Throwable) {
                JSONObject()
            }
            if (!response.isSuccessful) {
                val message = json.optString("error")
                    .ifBlank { json.optString("message") }
                    .ifBlank { "Request failed (${response.code})" }
                throw ApiError(message, response.code)
            }
            return json
        }
    }

    private fun refreshSiteToken() {
        try {
            val request = Request.Builder()
                .url(apiBase + "/api/site/boot")
                .header("Accept", "application/json")
                .header("User-Agent", "StudiKitEZ/32 (Android)")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
                val token = json.optString("token")
                    .ifBlank { json.optJSONObject("data")?.optString("token").orEmpty() }
                if (token.isNotBlank()) {
                    siteToken = token
                    siteStamp = System.currentTimeMillis()
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "site boot failed: ${t.message}")
        }
    }

    // ------------------------------------------------------------ account

    suspend fun me(): JSONObject = call("/api/auth/app-me")

    suspend fun sendOtp(mobile: String) {
        val payload = JSONObject()
            .put("mobile", mobile)
            .put("deviceId", sessions.deviceId())
        call("/api/auth/send-otp", "POST", payload)
    }

    suspend fun verifyOtp(mobile: String, otp: String): Session {
        val payload = JSONObject()
            .put("mobile", mobile)
            .put("otp", otp)
            .put("deviceId", sessions.deviceId())
        val response = call("/api/auth/verify-otp", "POST", payload)
        val session = Session.fromLogin(response, "phone").let {
            it.copy(
                uid = it.uid.ifBlank { "phone_$mobile" },
                provider = "phone",
                mobile = it.mobile.ifBlank { mobile },
            )
        }
        if (session.token.isBlank()) throw ApiError("No secure session was created")
        sessions.save(session)
        return session
    }

    suspend fun exchangeGoogleCode(code: String): Session {
        val response = call(
            "/api/auth/app-login",
            "POST",
            JSONObject().put("action", "exchange").put("code", code),
            withSession = false,
        )
        val session = Session.fromLogin(response)
        if (session.token.isBlank()) throw ApiError("No secure session was created")
        sessions.save(session)
        return session
    }

    suspend fun onboarding(
        name: String,
        email: String,
        contactMobile: String,
        batches: List<String>,
        mainBatch: String = batches.firstOrNull().orEmpty(),
    ): JSONObject = call(
        "/api/auth/app-onboarding",
        "POST",
        JSONObject()
            .put("displayName", name)
            .put("email", email)
            .put("contactMobile", contactMobile)
            .put("batches", JSONArray(batches))
            .put("mainBatch", mainBatch),
    )

    suspend fun presence(): JSONObject = call(
        "/api/auth/app-presence",
        "POST",
        JSONObject().put("appVersion", APP_VERSION),
    )

    /** Admins currently online in the app (name + online flag only). */
    suspend fun onlineAdmins(): JSONObject = call("/api/auth/app-presence?admins=1")

    /** Rings the recipients of a ringing call with a full-screen push. */
    suspend fun notifyCall(
        callId: String,
        toUids: List<String>,
        threadId: String = "",
        video: Boolean = true,
    ): JSONObject = call(
        "/api/calls/notify",
        "POST",
        JSONObject()
            .put("callId", callId)
            .put("toUids", JSONArray(toUids))
            .put("threadId", threadId)
            .put("video", video),
    )

    suspend fun registerDevice(fcmToken: String): JSONObject = call(
        "/api/devices/register",
        "POST",
        JSONObject()
            .put("token", fcmToken)
            .put("platform", "android")
            .put("deviceId", sessions.deviceId())
            .put("appVersion", APP_VERSION),
    )

    suspend fun securityEvent(type: String, detail: String = ""): JSONObject = call(
        "/api/security/event",
        "POST",
        JSONObject().put("type", type).put("detail", detail).put("appVersion", APP_VERSION),
    )

    // ----------------------------------------------------------- catalogue

    suspend fun batches(): JSONObject = call("/api/courses/batches")

    suspend fun content(batchId: String, folder: String = "0"): JSONObject =
        call("/api/courses/content?content=$batchId&folder=$folder")

    /** Admin-published folders and lessons for one course. */
    suspend fun customContent(courseId: String, parent: String = "0"): JSONObject =
        call("/api/courses/custom?course=$courseId&parent=$parent")

    suspend fun callConfig(): JSONObject = call("/api/calls/turn")

    /** Course details + timetable images (same source as the website Time Table tab). */
    suspend fun overview(courseId: String): JSONObject =
        call("/api/courses/overview?course_id=${java.net.URLEncoder.encode(courseId, "UTF-8")}")

    // --------------------------------------------------------------- AI

    /** Conversational tutor: modes doubt/explain/quiz/notes/summarize/solver/flashcards/talker. */
    suspend fun aiChat(
        mode: String,
        prompt: String,
        contextTitle: String = "",
        contextText: String = "",
        history: List<Pair<String, String>> = emptyList(),
    ): JSONObject {
        val hist = JSONArray()
        history.takeLast(6).forEach { (role, content) ->
            hist.put(JSONObject().put("role", role).put("content", content.take(1500)))
        }
        val payload = JSONObject()
            .put("mode", mode)
            .put("prompt", prompt.take(4000))
            .put("history", hist)
        if (contextTitle.isNotBlank() || contextText.isNotBlank()) {
            val ctx = JSONObject().put("title", contextTitle.take(200))
            if (contextText.isNotBlank()) ctx.put("text", contextText.take(5000))
            payload.put("context", ctx)
        }
        return call("/api/ai/chat", "POST", payload)
    }

    /** Invite Sallie into a conversation thread (chat / DM / group / support). */
    suspend fun aiSallie(
        threadId: String,
        text: String,
        userName: String = "",
    ): JSONObject {
        val payload = JSONObject()
            .put("threadId", threadId.take(120))
            .put("text", text.take(1000))
            .put("userName", userName.take(60))
        return call("/api/ai/sallie", "POST", payload)
    }

    /**
     * AI Studio actions: notes | solver | summarize | flashcards |
     * call-summary | talker | routine | reminders | reminder-create |
     * reminder-delete | notify-send | list | get | delete.
     * `kind` selects video/pdf/course summary. Saves server-side too when [save] is true.
     */
    suspend fun aiStudio(
        action: String,
        title: String = "",
        text: String = "",
        kind: String = "",
        save: Boolean = false,
        contextTitle: String = "",
        contextText: String = "",
        history: List<Pair<String, String>> = emptyList(),
        goal: String = "",
        hoursPerDay: String = "",
        days: String = "",
        subjects: String = "",
        details: String = "",
        at: Long = 0,
        id: String = "",
        audience: String = "",
        uids: List<String> = emptyList(),
        batchId: String = "",
        role: String = "",
        scheduleAt: Long = 0,
    ): JSONObject {
        val hist = JSONArray()
        history.takeLast(6).forEach { (role, content) ->
            hist.put(JSONObject().put("role", role).put("content", content.take(1500)))
        }
        val payload = JSONObject()
            .put("action", action.take(40))
            .put("title", title.take(300))
            .put("text", text.take(12000))
            .put("kind", kind)
            .put("save", save)
            .put("history", hist)
        if (contextTitle.isNotBlank() || contextText.isNotBlank()) {
            val ctx = JSONObject().put("title", contextTitle.take(200))
            if (contextText.isNotBlank()) ctx.put("text", contextText.take(5000))
            payload.put("context", ctx)
        }
        if (goal.isNotBlank()) payload.put("goal", goal.take(300))
        if (hoursPerDay.isNotBlank()) payload.put("hoursPerDay", hoursPerDay.take(20))
        if (days.isNotBlank()) payload.put("days", days.take(20))
        if (subjects.isNotBlank()) payload.put("subjects", subjects.take(300))
        if (details.isNotBlank()) payload.put("details", details.take(500))
        if (at > 0) payload.put("at", at)
        if (id.isNotBlank()) payload.put("id", id.take(80))
        if (audience.isNotBlank()) payload.put("audience", audience.take(20))
        if (uids.isNotEmpty()) payload.put("uids", JSONArray(uids))
        if (batchId.isNotBlank()) payload.put("batchId", batchId.take(160))
        if (role.isNotBlank()) payload.put("role", role.take(40))
        if (scheduleAt > 0) payload.put("scheduleAt", scheduleAt)
        return call("/api/ai/studio", "POST", payload)
    }

    // --------------------------------------------------------------- extras

    suspend fun leaderboard(limit: Int = 30): JSONObject =
        call("/api/auth/app-leaderboard?limit=$limit")

    /** Everyone you can chat with / add to a group (searchable by name or mobile). */
    suspend fun people(query: String = "", limit: Int = 50): JSONObject =
        call("/api/auth/app-leaderboard?people=1&limit=$limit&q=${java.net.URLEncoder.encode(query, "UTF-8")}")

    suspend fun design(): JSONObject = call("/api/app/design")

    suspend fun profileEffects(): JSONObject = call("/api/auth/profile-effects")

    suspend fun notifications(): JSONObject = call("/api/notifications")

    suspend fun markNotificationRead(id: String = "", all: Boolean = false): JSONObject =
        call(
            "/api/notifications",
            "POST",
            JSONObject().put("all", if (all) 1 else 0).put("id", id),
        )

    suspend fun customize(payload: JSONObject): JSONObject =
        call("/api/auth/customize", "POST", payload)

    /** Appeal a ban/suspension. Works while restricted (see /api/security/appeal). */
    suspend fun appeal(message: String): JSONObject = call(
        "/api/security/appeal",
        "POST",
        JSONObject().put("message", message),
    )

    suspend fun telegramLink(): JSONObject = call(
        "/api/telegram/link",
        "POST",
        JSONObject().put("action", "create"),
    )

    // ------------------------------------------------------------ playback

    fun playbackKey(): Pair<String, String> {
        val random = SecureRandom()
        fun seg(): String = buildString {
            repeat(4) { append("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"[random.nextInt(36)]) }
        }
        return "SB-${seg()}-${seg()}" to sessions.deviceId()
    }

    suspend fun play(
        courseId: String,
        contentId: String,
        vdcId: String = "",
        title: String = "",
    ): JSONObject {
        val (key, deviceId) = playbackKey()
        val query = buildString {
            append("/api/media/play?course_id=").append(courseId)
            append("&content_id=").append(contentId)
            append("&key=").append(key)
            append("&device_id=").append(deviceId)
            if (vdcId.isNotBlank()) append("&vdc_id=").append(vdcId)
            if (title.isNotBlank()) append("&title=").append(java.net.URLEncoder.encode(title, "UTF-8"))
        }
        return call(query)
    }

    companion object {
        const val APP_VERSION = "33"
        private const val TAG = "StudiKitEZ"
    }
}
