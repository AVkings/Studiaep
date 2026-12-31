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
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class ApiError(message: String, val status: Int = 0) : Exception(message)

/**
 * Talks to the StudiKitEZ worker.
 *
 * Every call carries the short-lived site token (x-sk-site) for the origin
 * gate and the HMAC session (x-sk-session) after sign-in. PW calls also send
 * X-PW-Session.
 */
class Api(private val sessions: SessionStore, private val prefs: Prefs) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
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
        pw: Boolean = false,
    ): JSONObject = withContext(Dispatchers.IO) {
        var attempt = 0
        while (true) {
            val response = runCatching { execute(path, method, body, withSession, pw) }
            val error = response.exceptionOrNull()
            if (error == null) return@withContext response.getOrThrow()
            val apiError = error as? ApiError
            val gate = apiError != null && apiError.status == 403 &&
                apiError.message?.contains("Unknown request", ignoreCase = true) == true
            if (gate && attempt == 0) {
                siteStamp = 0L
                attempt++
                continue
            }
            throw apiError ?: ApiError(error.message ?: "Network error")
        }
        @Suppress("UNREACHABLE_CODE") JSONObject()
    }

    private fun newRequest(url: String, withSession: Boolean, pw: Boolean): Request.Builder {
        if (siteStamp == 0L || System.currentTimeMillis() - siteStamp > 120_000L) refreshSiteToken()
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "StudiKitEZ/100 (Android)")
            .header("X-SK-App-Version", APP_VERSION)
        if (BuildConfig.APP_API_KEY.isNotBlank()) builder.header("X-SK-App-Key", BuildConfig.APP_API_KEY)
        if (siteToken.isNotBlank()) builder.header("X-SK-Site", siteToken)
        if (withSession) {
            sessions.read()?.token?.takeIf { it.isNotBlank() }?.let {
                builder.header("X-SK-Session", it)
            }
        }
        if (pw) {
            prefs.pwSession.takeIf { it.isNotBlank() }?.let { builder.header("X-PW-Session", it) }
        }
        return builder
    }

    private fun execute(
        path: String,
        method: String,
        body: JSONObject?,
        withSession: Boolean,
        pw: Boolean,
    ): JSONObject {
        val url = if (path.startsWith("http")) path else apiBase + path
        val builder = newRequest(url, withSession, pw)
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
                .header("User-Agent", "StudiKitEZ/100 (Android)")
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

    /** Raw GET (PDF bytes etc). Adds the same auth headers as JSON calls. */
    suspend fun rawBytes(path: String, pw: Boolean = false): ByteArray = withContext(Dispatchers.IO) {
        if (siteStamp == 0L || System.currentTimeMillis() - siteStamp > 120_000L) refreshSiteToken()
        val url = if (path.startsWith("http")) path else apiBase + path
        val builder = newRequest(url, withSession = true, pw = pw).header("Accept", "*/*")
        client.newCall(builder.get().build()).execute().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                val text = String(bytes).take(300)
                val json = runCatching { JSONObject(text) }.getOrNull()
                val message = json?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: json?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: "Request failed (${response.code})"
                throw ApiError(message, response.code)
            }
            bytes
        }
    }

    // ------------------------------------------------------------ account

    suspend fun me(): JSONObject = call("/api/auth/app-me")

    suspend fun sendOtp(mobile: String) {
        call(
            "/api/auth/send-otp",
            "POST",
            JSONObject().put("mobile", mobile).put("deviceId", sessions.deviceId()),
            withSession = false,
        )
    }

    suspend fun verifyOtp(mobile: String, otp: String): Session {
        val response = call(
            "/api/auth/verify-otp",
            "POST",
            JSONObject().put("mobile", mobile).put("otp", otp).put("deviceId", sessions.deviceId()),
            withSession = false,
        )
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

    suspend fun exchangeCode(code: String): Session {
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
    ): JSONObject = call(
        "/api/auth/app-onboarding",
        "POST",
        JSONObject()
            .put("displayName", name)
            .put("email", email)
            .put("contactMobile", contactMobile)
            .put("batches", JSONArray(batches))
            .put("mainBatch", batches.firstOrNull().orEmpty()),
    )

    suspend fun presence(): JSONObject = call(
        "/api/auth/app-presence",
        "POST",
        JSONObject().put("appVersion", APP_VERSION),
    )

    suspend fun onlineAdmins(): JSONObject = call("/api/auth/app-presence?admins=1")

    suspend fun appeal(message: String): JSONObject = call(
        "/api/security/appeal",
        "POST",
        JSONObject().put("message", message),
    )

    /** Reports USB debugging being on. 1st/2nd time = 24h hold, 3rd = ban. */
    suspend fun usbStrike(): JSONObject = call(
        "/api/auth/strike",
        "POST",
        JSONObject().put("reason", "usb_debugging"),
    )

    suspend fun firebaseToken(): String =
        call("/api/auth/firebase-token", "POST", JSONObject()).optString("customToken")

    suspend fun registerDevice(fcmToken: String): JSONObject = call(
        "/api/devices/register",
        "POST",
        JSONObject()
            .put("token", fcmToken)
            .put("platform", "android")
            .put("deviceId", sessions.deviceId())
            .put("appVersion", APP_VERSION),
    )

    // ------------------------------------------------- streak / XP / Sallie

    suspend fun streak(): JSONObject = call("/api/auth/streak")

    suspend fun study(seconds: Int): JSONObject = call(
        "/api/auth/streak",
        "POST",
        JSONObject().put("action", "study").put("seconds", seconds),
    )

    suspend fun aiChat(
        prompt: String,
        mode: String = "doubt",
        history: List<Pair<String, String>> = emptyList(),
    ): JSONObject {
        val arr = JSONArray()
        history.takeLast(6).forEach { (role, content) ->
            arr.put(JSONObject().put("role", role).put("content", content.take(1500)))
        }
        return call(
            "/api/ai/chat",
            "POST",
            JSONObject().put("prompt", prompt).put("mode", mode).put("history", arr),
        )
    }

    // ------------------------------------------------------ notifications

    suspend fun notifications(): JSONObject = call("/api/notifications")

    suspend fun markNotificationRead(id: String = "", all: Boolean = false): JSONObject =
        call(
            "/api/notifications",
            "POST",
            JSONObject().put("all", if (all) 1 else 0).put("id", id),
        )

    // ---------------------------------------------------------- catalogue

    suspend fun batches(): JSONObject = call("/api/courses/batches")

    suspend fun content(batchId: String, folder: String = "0"): JSONObject =
        call("/api/courses/content?content=$batchId&folder=$folder")

    suspend fun customContent(courseId: String, parent: String = "0"): JSONObject =
        call("/api/courses/custom?course=$courseId&parent=$parent")

    suspend fun overview(courseId: String): JSONObject =
        call("/api/courses/overview?course_id=${enc(courseId)}")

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
            if (title.isNotBlank()) append("&title=").append(enc(title))
        }
        return call(query)
    }

    fun playbackKey(): Pair<String, String> {
        val random = SecureRandom()
        fun seg(): String = buildString {
            repeat(4) { append("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"[random.nextInt(36)]) }
        }
        return "SB-${seg()}-${seg()}" to sessions.deviceId()
    }

    // --------------------------------------------------------------- chat

    suspend fun people(query: String = "", limit: Int = 50): JSONObject =
        call("/api/auth/app-leaderboard?people=1&limit=$limit&q=${enc(query)}")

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

    suspend fun notifyMessage(threadId: String, text: String, fromName: String = ""): JSONObject =
        call(
            "/api/messages/notify",
            "POST",
            JSONObject()
                .put("threadId", threadId)
                .put("text", text.take(300))
                .put("fromName", fromName.take(80)),
        )

    suspend fun callConfig(): JSONObject = call("/api/calls/turn")

    // ----------------------------------------------------------------- PW

    suspend fun pwSession(): JSONObject {
        val json = try {
            call("/api/pw/session", pw = true)
        } catch (e: ApiError) {
            if (e.status == 401) {
                prefs.pwSession = ""
                return JSONObject().put("loggedIn", false)
            }
            throw e
        }
        val token = json.optString("sessionToken")
        if (token.isNotBlank()) prefs.pwSession = token
        if (json.has("loggedIn") && !json.optBoolean("loggedIn", true)) prefs.pwSession = ""
        return json
    }

    suspend fun pwLogout(): JSONObject {
        val json = runCatching { call("/api/pw/session", "POST", JSONObject(), pw = true) }.getOrDefault(JSONObject())
        prefs.pwSession = ""
        return json
    }

    suspend fun pwSendOtp(phone: String) {
        call(
            "/api/pw/auth-send-otp",
            "POST",
            JSONObject().put("phoneNumber", phone).put("smsType", "1"),
            pw = true,
        )
    }

    suspend fun pwVerifyOtp(phone: String, otp: String): JSONObject {
        val json = call(
            "/api/pw/auth-verify-otp",
            "POST",
            JSONObject().put("phoneNumber", phone).put("otp", otp),
            pw = true,
        )
        val token = json.optString("sessionToken")
        if (token.isNotBlank()) prefs.pwSession = token
        return json
    }

    suspend fun pwBatches(page: Int = 1, q: String = "", refresh: Boolean = false): JSONObject {
        val sb = StringBuilder("/api/pw/batches?page=$page")
        if (q.isNotBlank()) sb.append("&q=").append(enc(q))
        if (refresh) sb.append("&refresh=1")
        return call(sb.toString(), pw = true)
    }

    suspend fun pwBatch(batchId: String, type: String = "subjects"): JSONObject =
        call("/api/pw/batch?batchId=${enc(batchId)}&type=${enc(type)}", pw = true)

    suspend fun pwSubject(batchId: String, subjectId: String, page: Int = 1): JSONObject =
        call("/api/pw/subject?batchId=${enc(batchId)}&subjectId=${enc(subjectId)}&page=$page", pw = true)

    suspend fun pwTopic(
        batchId: String,
        subjectId: String,
        topicId: String,
        contentType: String = "all",
        page: Int = 1,
    ): JSONObject = call(
        "/api/pw/topic?batchId=${enc(batchId)}&subjectId=${enc(subjectId)}&topicId=${enc(topicId)}&contentType=${enc(contentType)}&page=$page",
        pw = true,
    )

    suspend fun pwVideo(payload: JSONObject): JSONObject =
        call("/api/pw/video", "POST", payload, pw = true)

    suspend fun pwPdfInfo(
        batchId: String,
        subjectId: String,
        pdfId: String,
        title: String = "",
        url: String = "",
    ): JSONObject {
        val sb = StringBuilder("/api/pw/pdf?batchId=${enc(batchId)}&subjectId=${enc(subjectId)}&pdfId=${enc(pdfId)}")
        if (title.isNotBlank()) sb.append("&title=").append(enc(title))
        if (url.isNotBlank()) sb.append("&url=").append(enc(url))
        return call(sb.toString(), pw = true)
    }

    suspend fun pwPdfBytes(
        batchId: String,
        subjectId: String,
        pdfId: String,
        title: String = "",
        url: String = "",
    ): ByteArray {
        val sb = StringBuilder("/api/pw/pdf?batchId=${enc(batchId)}&subjectId=${enc(subjectId)}&pdfId=${enc(pdfId)}&stream=1")
        if (title.isNotBlank()) sb.append("&title=").append(enc(title))
        if (url.isNotBlank()) sb.append("&url=").append(enc(url))
        return rawBytes(sb.toString(), pw = true)
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    companion object {
        const val APP_VERSION = "104"
        private const val TAG = "StudiKitEZ"
    }
}
