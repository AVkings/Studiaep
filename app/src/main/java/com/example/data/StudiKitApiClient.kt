package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class ApiException(
  override val message: String,
  val statusCode: Int = 0,
  val retryable: Boolean = false,
) : IOException(message)

data class OtpVerifyPayload(
  val accessToken: String,
  val session: String,
)

data class AppLoginExchangePayload(
  val session: String = "",
  val idToken: String = "",
  val refreshToken: String = "",
  val customToken: String = "",
  val uid: String = "",
  val email: String = "",
  val displayName: String = "",
  val photoUrl: String = "",
  val mobile: String = "",
  val provider: String = "google",
)

data class MintedPlaybackKey(
  val key: String,
  val deviceId: String,
)

private fun subscriptionExpiryMillis(subscription: JSONObject): Long {
  var expiry = subscription.optLong("expiry", 0L)
  if (expiry in 1 until 10_000_000_000L) expiry *= 1000
  return expiry
}

private fun hasPremiumAccess(role: String, subscription: JSONObject, now: Long = System.currentTimeMillis()): Boolean {
  if (role.equals("admin", ignoreCase = true)) return true
  if (!subscription.optBoolean("active", false)) return false
  val expiry = subscriptionExpiryMillis(subscription)
  return expiry <= 0L || expiry > now
}

class StudiKitApiClient {

  companion object {
    const val WORKER_BASE = "https://studikitesz.studikitesz.workers.dev"
    const val SITE_BASE = "https://studikitesz.pages.dev"
    const val APP_VERSION = "1.2"
    const val APP_API_KEY = "skapp_08d3819611b343bdb42af0c67aaee7d25b4c0b9f40adb528"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
  }

  private val client = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(25, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .build()

  @Volatile
  private var cachedConfig: RemoteConfig? = null

  @Volatile
  private var smexgodAnonToken: String? = null

  suspend fun getConfig(force: Boolean = false): RemoteConfig {
    cachedConfig?.takeIf { !force }?.let { return it }
    val json = requestJson("GET", "$WORKER_BASE/api/config")
    val studikiObj = json.getJSONObject("STUDIKI")
    val smexgodObj = json.getJSONObject("SMEXGOD")
    val cfg = RemoteConfig(
      studiki = FirebaseProjectConfig(
        apiKey = studikiObj.getString("apiKey"),
        authDomain = studikiObj.optString("authDomain"),
        projectId = studikiObj.getString("projectId"),
        storageBucket = studikiObj.optString("storageBucket"),
        messagingSenderId = studikiObj.optString("messagingSenderId"),
        appId = studikiObj.optString("appId"),
      ),
      smexgod = FirebaseProjectConfig(
        apiKey = smexgodObj.getString("apiKey"),
        authDomain = smexgodObj.optString("authDomain"),
        projectId = smexgodObj.getString("projectId"),
        storageBucket = smexgodObj.optString("storageBucket"),
        messagingSenderId = smexgodObj.optString("messagingSenderId"),
        appId = smexgodObj.optString("appId"),
      ),
      siteUrl = json.optString("SITE_URL", SITE_BASE),
      telegramUrl = json.optString("TELEGRAM_URL", "https://t.me/studikitesz"),
    )
    cachedConfig = cfg
    return cfg
  }

  /** Remote "free screens" feed — content-only features that ship without an APK update. */
  suspend fun getFreeScreens(code: String = ""): List<FreeScreenItem> {
    val qs = if (code.isBlank()) "" else "?code=${java.net.URLEncoder.encode(code, "UTF-8")}"
    val json = requestJson("GET", "$WORKER_BASE/api/app/screens$qs")
    val arr = json.optJSONArray("screens") ?: return emptyList()
    val out = mutableListOf<FreeScreenItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val id = obj.optString("id").trim()
      val title = obj.optString("title").trim()
      if (id.isBlank() || title.isBlank()) continue
      fun stringList(key: String): List<String> {
        val list = obj.optJSONArray(key) ?: return emptyList()
        return buildList {
          for (j in 0 until list.length()) {
            val value = list.optString(j).trim()
            if (value.isNotBlank()) add(value)
          }
        }
      }
      val badge = obj.optString("badge").trim()
      out.add(
        FreeScreenItem(
          id = id,
          title = title,
          subtitle = obj.optString("subtitle").trim(),
          body = obj.optString("body").trim(),
          badges = (if (badge.isBlank()) emptyList() else listOf(badge)) + stringList("badges"),
          bullets = stringList("bullets"),
          ctaLabel = obj.optString("ctaLabel").trim(),
          ctaUrl = obj.optString("ctaUrl").trim(),
          emoji = obj.optString("emoji").trim(),
          premium = obj.optBoolean("premium", false),
        )
      )
    }
    return out
  }

  /** Admin-managed logo options for the in-app brand mark and launcher tiles. */
  suspend fun getBrandLogos(): List<BrandLogoOption> {
    val json = runCatching { requestJson("GET", "$WORKER_BASE/api/app/branding") }.getOrNull()
      ?: return emptyList()
    val arr = json.optJSONArray("logos") ?: return emptyList()
    val out = mutableListOf<BrandLogoOption>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val id = obj.optString("id").trim()
      if (id.isBlank()) continue
      out.add(
        BrandLogoOption(
          id = id,
          name = obj.optString("name").trim().ifBlank { id },
          url = obj.optString("url").trim(),
          premium = obj.optBoolean("premium", false),
          launcher = obj.optString("launcher").trim(),
        )
      )
    }
    return out
  }

  suspend fun getAllBatches(force: Boolean = false): List<BatchItem> {
    val json = try {
      val qs = if (force) "?refresh=1&_t=${System.currentTimeMillis()}" else ""
      requestJson("GET", "$WORKER_BASE/api/courses/batches$qs")
    } catch (_: Throwable) {
      requestJson("GET", "$SITE_BASE/batches.json")
    }
    val out = mutableListOf<BatchItem>()
    val seen = HashSet<String>()
    listOf("new", "old").forEach { key ->
      val arr = json.optJSONArray(key) ?: return@forEach
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val id = obj.opt("id")?.toString()?.trim().orEmpty()
        if (id.isBlank() || !seen.add(id)) continue
        out.add(
          BatchItem(
            id = id,
            title = obj.optString("title").trim(),
            thumbnail = obj.optString("thumbnail").trim(),
          )
        )
      }
    }
    return out
  }

  suspend fun getCourseContent(courseId: String, folderId: String = "0"): List<CourseContentItem> {
    var attempts = 0
    var upstream = emptyList<CourseContentItem>()
    var upstreamFailure: ApiException? = null
    while (upstreamFailure == null) {
      try {
        val url = "$WORKER_BASE/api/courses/content?content=${enc(courseId)}&folder=${enc(folderId)}&_t=${System.currentTimeMillis()}"
        val json = requestJson("GET", url)
        val arr = json.optJSONArray("data") ?: JSONArray()
        upstream = parseContentArray(arr, courseId)
        break
      } catch (e: ApiException) {
        attempts++
        if (e.retryable && attempts < 3) {
          delay(attempts * 1100L)
          continue
        }
        upstreamFailure = e
      }
    }
    val custom = try {
      val customUrl = "$WORKER_BASE/api/courses/custom?course=${enc(courseId)}&parent=${enc(folderId)}&_t=${System.currentTimeMillis()}"
      val customJson = requestJson("GET", customUrl)
      parseCustomContentArray(customJson.optJSONArray("lessons") ?: JSONArray(), courseId, folderId)
    } catch (error: Exception) {
      Log.w("StudiKitEZ", "Could not load admin-published course content", error)
      emptyList()
    }
    if (upstream.isEmpty() && custom.isEmpty() && upstreamFailure != null) throw upstreamFailure
    val seen = HashSet<String>()
    return (upstream + custom).filter { seen.add(it.entityId) }
  }

  private fun parseCustomContentArray(
    arr: JSONArray,
    fallbackCourseId: String,
    fallbackParentId: String,
  ): List<CourseContentItem> = buildList {
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val id = obj.optString("id").trim()
      if (id.isBlank()) continue
      val kind = obj.optString("kind")
      val isFolder = kind == "folder"
      val url = obj.optString("contentUrl")
        .ifBlank { obj.optString("pdfUrl") }
        .ifBlank { obj.optString("videoUrl") }
        .ifBlank { obj.optString("fallbackUrl") }
      val isPdf = !isFolder && (
        obj.optString("contentType") == "pdf" ||
        obj.optInt("fileType") == 1 ||
          runCatching { android.net.Uri.parse(url).lastPathSegment?.endsWith(".pdf", ignoreCase = true) == true }
            .getOrDefault(false)
        )
      val counts = obj.optJSONObject("content_counts")
      add(
        CourseContentItem(
          type = if (isFolder) "folder" else "file",
          courseId = obj.optString("courseId").ifBlank { fallbackCourseId },
          parentId = if (obj.has("parentId")) obj.optString("parentId").ifBlank { "0" } else fallbackParentId,
          entityId = id,
          title = obj.optString("title").trim().ifBlank { "Untitled" },
          fileType = if (isPdf) 1 else 2,
          thumbnail = obj.optString("thumbnail").takeIf { it.startsWith("https://") }.orEmpty(),
          videoCount = counts?.optInt("video", 0) ?: 0,
          pdfCount = counts?.optInt("pdf", 0) ?: 0,
          isCustom = true,
          customUrl = url,
          sourceType = obj.optString("sourceType"),
          isLive = obj.optBoolean("isLive", kind == "live"),
        )
      )
    }
  }

  private fun parseContentArray(arr: JSONArray, fallbackCourseId: String): List<CourseContentItem> {
    val items = mutableListOf<CourseContentItem>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val type = obj.optString("type", "file")
      val data = obj.optJSONObject("data") ?: JSONObject()
      val cc = data.optJSONObject("content_counts")
      val videoCount = extractCount(cc, "video", "videos")
      val pdfCount = extractCount(cc, "pdf", "pdfs")
      val thumb = data.optString("thumbnail").takeIf { it.startsWith("http") }.orEmpty()
      items.add(
        CourseContentItem(
          type = type,
          courseId = obj.opt("course_id")?.toString() ?: fallbackCourseId,
          parentId = obj.opt("parent_id")?.toString() ?: "0",
          entityId = obj.opt("entity_id")?.toString().orEmpty(),
          title = obj.optString("title", "Untitled").trim(),
          fileType = data.optInt("file_type", 0),
          vdcId = data.opt("vdc_id")?.takeIf { it != JSONObject.NULL }?.toString().orEmpty(),
          durationSeconds = parseDurationInt(data.opt("duration")),
          thumbnail = thumb,
          videoCount = videoCount,
          pdfCount = pdfCount,
        )
      )
    }
    return items
  }

  private fun extractCount(cc: JSONObject?, primary: String, alt: String): Int {
    if (cc == null) return 0
    val raw = cc.opt(primary) ?: cc.opt(alt) ?: return 0
    return when (raw) {
      is Number -> raw.toInt()
      is JSONObject -> {
        if (raw.has("free") || raw.has("paid")) {
          raw.optInt("free", 0) + raw.optInt("paid", 0)
        } else {
          raw.optInt("total", raw.optInt("direct", 0))
        }
      }
      is String -> raw.toIntOrNull() ?: 0
      else -> 0
    }
  }

  private fun parseDurationInt(raw: Any?): Int {
    if (raw == null || raw == JSONObject.NULL) return 0
    return when (raw) {
      is Number -> raw.toInt()
      is String -> raw.toIntOrNull() ?: 0
      else -> 0
    }
  }

  suspend fun findFreePreviewId(courseId: String): String? {
    val root = getCourseContent(courseId, "0")
    val directFile = root.firstOrNull { !it.isFolder }
    if (directFile != null) return directFile.entityId
    val firstFolder = root.firstOrNull { it.isFolder } ?: return null
    val nested = getCourseContent(courseId, firstFolder.entityId)
    return nested.firstOrNull { !it.isFolder }?.entityId
  }

  suspend fun mintPlaybackKey(): MintedPlaybackKey {
    val cfg = getConfig()
    val smex = cfg.smexgod
    val anonToken = smexgodAnonToken ?: signInAnonymously(smex.apiKey).also { smexgodAnonToken = it }

    val key = "SB-${seg()}-${seg()}"
    val dev = "dev_${seg()}${seg()}"
    val now = System.currentTimeMillis()
    val docBody = JSONObject().apply {
      put(
        "fields",
        JSONObject().apply {
          put("createdAt", JSONObject().put("integerValue", now.toString()))
          put("expiresAt", JSONObject().put("integerValue", (now + 172_800_000L).toString()))
          put("status", JSONObject().put("stringValue", "active"))
          put("maxDevices", JSONObject().put("integerValue", "1"))
          put(
            "registeredDevices",
            JSONObject().put(
              "arrayValue",
              JSONObject().put(
                "values",
                JSONArray().put(JSONObject().put("stringValue", dev)),
              ),
            ),
          )
        },
      )
    }

    val url = "https://firestore.googleapis.com/v1/projects/${smex.projectId}/databases/(default)/documents/valid_keys?documentId=${enc(key)}"
    try {
      requestJson(
        method = "POST",
        url = url,
        body = docBody,
        headers = mapOf("Authorization" to "Bearer $anonToken"),
      )
    } catch (e: ApiException) {
      if (e.statusCode == 401 || e.statusCode == 403) {
        val freshToken = signInAnonymously(smex.apiKey)
        smexgodAnonToken = freshToken
        requestJson(
          method = "POST",
          url = url,
          body = docBody,
          headers = mapOf("Authorization" to "Bearer $freshToken"),
        )
      } else {
        throw e
      }
    }
    return MintedPlaybackKey(key = key, deviceId = dev)
  }

  private suspend fun signInAnonymously(apiKey: String): String {
    val resp = requestJson(
      method = "POST",
      url = "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=${enc(apiKey)}",
      body = JSONObject().put("returnSecureToken", true),
    )
    return resp.getString("idToken")
  }

  suspend fun playMedia(
    courseId: String,
    contentId: String,
    key: String,
    deviceId: String,
    authHeaders: Map<String, String>,
    vdcId: String = "",
    title: String = "",
    forceRefresh: Boolean = false,
  ): PlayMediaResult {
    var attempts = 0
    var refresh = forceRefresh
    while (true) {
      try {
        val sb = StringBuilder("$WORKER_BASE/api/media/play")
        sb.append("?course_id=").append(enc(courseId))
        sb.append("&content_id=").append(enc(contentId))
        sb.append("&key=").append(enc(key))
        sb.append("&device_id=").append(enc(deviceId))
        sb.append("&vdc_id=").append(enc(vdcId))
        sb.append("&title=").append(enc(title))
        if (refresh) sb.append("&refresh=1")
        sb.append("&_t=").append(System.currentTimeMillis())

        val json = requestJson("GET", sb.toString(), headers = authHeaders)
        val data = json.optJSONObject("decryptedData") ?: json
        val fileUrl = data.optString("file_url").trim()
        if (fileUrl.isBlank()) {
          throw ApiException(json.optString("error", "No media link returned"))
        }
        val downloads = parseDownloadLinks(data.opt("download_urls"))
        return PlayMediaResult(
          fileUrl = fileUrl,
          fileType = data.optInt("file_type", 2),
          title = data.optString("title", title).ifBlank { title.ifBlank { "Lecture" } },
          downloadLinks = downloads,
        )
      } catch (e: ApiException) {
        attempts++
        if (e.retryable && attempts < 3) {
          refresh = true
          delay(attempts * 1100L)
          continue
        }
        throw e
      }
    }
  }

  private fun parseDownloadLinks(raw: Any?): List<QualityDownloadLink> {
    if (raw == null || raw == JSONObject.NULL) return emptyList()
    val arr = when (raw) {
      is JSONArray -> raw
      is String -> runCatching { JSONArray(raw) }.getOrNull()
      else -> null
    } ?: return emptyList()
    val order = mapOf("720" to 0, "480" to 1, "360" to 2, "240" to 3)
    return buildList {
      for (i in 0 until arr.length()) {
        val item = arr.optJSONObject(i) ?: continue
        val url = item.optString("url").trim()
        if (!url.startsWith("http")) continue
        val rawTitle = item.opt("title")?.toString()?.replace("p", "")?.trim().orEmpty()
        add((order[rawTitle] ?: 9) to QualityDownloadLink("${rawTitle}p", url))
      }
    }.sortedBy { it.first }.map { it.second }
  }

  suspend fun getLiveClasses(
    courseId: String,
    type: String, // "1" = live, "0" = upcoming, "2" = completed
    key: String,
    deviceId: String,
    authHeaders: Map<String, String>,
  ): List<LiveClassItem> {
    val url = "$WORKER_BASE/api/media/live?course_id=${enc(courseId)}&type=${enc(type)}&key=${enc(key)}&device_id=${enc(deviceId)}"
    val json = requestJson("GET", url, headers = authHeaders)
    val arr = json.optJSONArray("data") ?: JSONArray()
    return buildList {
      for (i in 0 until arr.length()) {
        val item = arr.optJSONObject(i) ?: continue
        add(
          LiveClassItem(
            id = item.opt("id")?.toString() ?: item.opt("entity_id")?.toString().orEmpty(),
            title = item.optString("title", "Live session").trim(),
            thumbnail = item.optString("thumbnail").takeIf { it.startsWith("http") }.orEmpty(),
            startTimeText = item.optString("start_date").ifBlank { item.optString("start_time") },
            vdcId = item.opt("vdc_id")?.takeIf { it != JSONObject.NULL }?.toString().orEmpty(),
            fileUrl = item.optString("file_url").trim(),
            isLive = type == "1",
          )
        )
      }
    }
  }

  // ---- Authentication ----

  suspend fun sendOtp(mobile: String, deviceId: String): String? {
    val resp = requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/auth/send-otp",
      body = JSONObject().put("mobile", mobile).put("deviceId", deviceId),
    )
    return resp.optString("deviceId").takeIf { it.isNotBlank() }
  }

  suspend fun verifyOtp(mobile: String, otp: String, deviceId: String): OtpVerifyPayload {
    val resp = requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/auth/verify-otp",
      body = JSONObject()
        .put("mobile", mobile)
        .put("otp", otp)
        .put("deviceId", deviceId),
    )
    val dataObj = resp.optJSONObject("data")
    val accessToken = dataObj?.optString("accessToken").orEmpty()
    val session = resp.optString("session").ifBlank { dataObj?.optString("session").orEmpty() }
    if (session.isBlank() && accessToken.isBlank()) {
      throw ApiException("Verification response missing session")
    }
    return OtpVerifyPayload(accessToken = accessToken, session = session)
  }

  suspend fun exchangeAppLoginCode(code: String): AppLoginExchangePayload {
    val resp = requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/auth/app-login",
      body = JSONObject().put("action", "exchange").put("code", code.trim()),
    )
    val dataObj = resp.optJSONObject("data")
    val userObj = resp.optJSONObject("user") ?: dataObj?.optJSONObject("user")

    var idToken = resp.optString("idToken")
      .ifBlank { resp.optString("token") }
      .ifBlank { dataObj?.optString("idToken").orEmpty() }
      .ifBlank { dataObj?.optString("token").orEmpty() }
    var refreshToken = resp.optString("refreshToken")
      .ifBlank { dataObj?.optString("refreshToken").orEmpty() }
    val customToken = resp.optString("customToken")
      .ifBlank { dataObj?.optString("customToken").orEmpty() }
    val session = resp.optString("session")
      .ifBlank { resp.optString("skSession") }
      .ifBlank { dataObj?.optString("session").orEmpty() }

    var uid = userObj?.optString("uid")
      ?.ifBlank { resp.optString("uid") }
      .orEmpty()
      .ifBlank { resp.optString("uid") }

    if (idToken.isBlank() && customToken.isNotBlank()) {
      val cfg = getConfig()
      val exchanged = signInWithCustomToken(cfg.studiki.apiKey, customToken)
      idToken = exchanged.first
      refreshToken = exchanged.second
      if (uid.isBlank()) uid = exchanged.third
    }

    val email = userObj?.optString("email").orEmpty().ifBlank { resp.optString("email") }
    val displayName = userObj?.optString("displayName").orEmpty()
      .ifBlank { userObj?.optString("name").orEmpty() }
      .ifBlank { resp.optString("displayName") }
      .ifBlank { email.substringBefore("@") }
    val photoUrl = userObj?.optString("photoURL").orEmpty().ifBlank { resp.optString("photoURL") }
    val mobile = userObj?.optString("mobile").orEmpty().ifBlank { resp.optString("mobile") }
    val provider = userObj?.optString("provider").orEmpty()
      .ifBlank { if (mobile.isNotBlank() && email.isBlank()) "phone" else "google" }

    return AppLoginExchangePayload(
      session = session,
      idToken = idToken,
      refreshToken = refreshToken,
      customToken = customToken,
      uid = uid,
      email = email,
      displayName = displayName,
      photoUrl = photoUrl,
      mobile = mobile,
      provider = provider,
    )
  }

  private suspend fun signInWithCustomToken(apiKey: String, customToken: String): Triple<String, String, String> {
    val resp = requestJson(
      method = "POST",
      url = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithCustomToken?key=${enc(apiKey)}",
      body = JSONObject().put("token", customToken).put("returnSecureToken", true),
    )
    return Triple(
      resp.optString("idToken"),
      resp.optString("refreshToken"),
      resp.optString("localId"),
    )
  }

  suspend fun recordAppPresence(appVersion: String, authHeaders: Map<String, String>) {
    requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/auth/app-presence",
      body = JSONObject().put("appVersion", appVersion),
      headers = authHeaders,
    )
  }

  suspend fun refreshStudikiIdToken(refreshToken: String): Pair<String, String> {
    val cfg = getConfig()
    val bodyStr = "grant_type=refresh_token&refresh_token=${enc(refreshToken)}"
    return withContext(Dispatchers.IO) {
      val req = Request.Builder()
        .url("https://securetoken.googleapis.com/v1/token?key=${enc(cfg.studiki.apiKey)}")
        .post(bodyStr.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
        .build()
      client.newCall(req).execute().use { resp ->
        val txt = resp.body?.string().orEmpty()
        val json = runCatching { JSONObject(txt) }.getOrNull() ?: JSONObject()
        if (!resp.isSuccessful) {
          throw ApiException(json.optString("error", "Token refresh failed"), resp.code)
        }
        json.getString("id_token") to json.optString("refresh_token", refreshToken)
      }
    }
  }

  // ---- Phone Profile Endpoints ----

  suspend fun getPhoneProfile(skSession: String): UserProfile? {
    val resp = requestJson(
      method = "GET",
      url = "$WORKER_BASE/api/auth/profile",
      headers = mapOf("x-sk-session" to skSession),
    )
    if (!resp.optBoolean("exists", false)) return null
    val p = resp.optJSONObject("profile") ?: return null
    return parseProfileJson(p.optString("uid"), p)
  }

  suspend fun postPhoneProfile(
    skSession: String,
    action: String,
    payload: JSONObject,
  ): JSONObject {
    val body = JSONObject(payload.toString()).put("action", action)
    return requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/auth/profile",
      body = body,
      headers = mapOf("x-sk-session" to skSession),
    )
  }

  // ---- STUDIKI Firestore REST API (syncs directly with studikitesz.pages.dev) ----

  suspend fun getFirestoreUserProfile(uid: String, idToken: String?): UserProfile? {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users/${enc(uid)}"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    return try {
      val doc = requestJson("GET", url, headers = headers)
      val plain = firestoreDocToJson(doc)
      parseProfileJson(uid, plain)
    } catch (e: ApiException) {
      if (e.statusCode == 404) null else throw e
    }
  }

  suspend fun upsertFirestoreUser(
    uid: String,
    idToken: String?,
    fields: Map<String, Any?>,
  ) {
    val cfg = getConfig()
    val mask = fields.keys.joinToString("&") { "updateMask.fieldPaths=${enc(it)}" }
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users/${enc(uid)}?$mask"
    val body = JSONObject().put("fields", mapToFirestoreFields(fields))
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    requestJson("PATCH", url, body = body, headers = headers)
  }

  suspend fun getCourseProgress(uid: String, courseId: String, idToken: String?): CourseProgress {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/progress/${enc(uid)}/batches/${enc(courseId)}"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    return try {
      val doc = requestJson("GET", url, headers = headers)
      val plain = firestoreDocToJson(doc)
      val watchedObj = plain.optJSONObject("watched") ?: JSONObject()
      val watched = linkedMapOf<String, WatchedItem>()
      val keys = watchedObj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val w = watchedObj.optJSONObject(k) ?: continue
        watched[k] = WatchedItem(
          pct = w.optInt("pct", 0),
          posSeconds = w.optLong("pos", 0L),
          page = w.optInt("page", 0),
          done = w.optBoolean("done", false),
          at = w.optLong("at", 0L),
          title = w.optString("title"),
          type = w.optString("type", "video"),
        )
      }
      CourseProgress(
        watched = watched,
        lastContentId = plain.optString("lastContentId").takeIf { it.isNotBlank() },
        lastTitle = plain.optString("lastTitle"),
        updatedAt = plain.optLong("updatedAt", 0L),
      )
    } catch (e: ApiException) {
      if (e.statusCode == 404) CourseProgress() else throw e
    }
  }

  suspend fun saveCourseProgress(
    uid: String,
    courseId: String,
    progress: CourseProgress,
    idToken: String?,
  ) {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/progress/${enc(uid)}/batches/${enc(courseId)}"
    val watchedMap = progress.watched.mapValues { (_, w) ->
      mapOf(
        "pct" to w.pct,
        "pos" to w.posSeconds,
        "page" to w.page,
        "done" to w.done,
        "at" to w.at,
        "title" to w.title,
        "type" to w.type,
      )
    }
    val payload = mapOf(
      "watched" to watchedMap,
      "lastContentId" to (progress.lastContentId ?: ""),
      "lastTitle" to progress.lastTitle,
      "updatedAt" to progress.updatedAt,
    )
    val body = JSONObject().put("fields", mapToFirestoreFields(payload))
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    requestJson("PATCH", url, body = body, headers = headers)
  }

  suspend fun getLeaderboard(idToken: String?, limit: Int = 25): List<LeaderboardEntry> {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents:runQuery"
    val query = JSONObject().put(
      "structuredQuery",
      JSONObject().apply {
        put("from", JSONArray().put(JSONObject().put("collectionId", "users")))
        put(
          "orderBy",
          JSONArray().put(
            JSONObject().apply {
              put("field", JSONObject().put("fieldPath", "gamification.xp"))
              put("direction", "DESCENDING")
            }
          )
        )
        put("limit", limit)
      }
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    val arr = requestJsonArray("POST", url, body = query, headers = headers)
    return buildList {
      for (i in 0 until arr.length()) {
        val row = arr.optJSONObject(i) ?: continue
        val doc = row.optJSONObject("document") ?: continue
        val uid = doc.optString("name").substringAfterLast("/")
        val plain = firestoreDocToJson(doc)
        if (plain.optBoolean("leaderboardHidden", false) || plain.optBoolean("leaderboardSuspended", false)) continue
        val g = plain.optJSONObject("gamification") ?: JSONObject()
        val st = g.optJSONObject("streak") ?: JSONObject()
        val sub = plain.optJSONObject("subscription") ?: JSONObject()
        val expiry = subscriptionExpiryMillis(sub)
        val role = plain.optString("role", "user")
        val plan = sub.optString("plan")
        val premiumActive = hasPremiumAccess(role, sub)
        val mobile = plain.optString("mobile")
        val rawName = plain.optString("displayName")
          .ifBlank { plain.optString("name") }
          .ifBlank { if (mobile.isNotBlank()) "+91 $mobile" else "Learner" }
          .replace(Regex("^\\+91\\s*"), "")
          .take(40)
        add(
          LeaderboardEntry(
            uid = uid,
            name = rawName,
            xp = g.optInt("xp", 0),
            streak = st.optInt("current", 0),
            role = role,
            profileEffect = if (premiumActive) plain.optString("profileEffect", "none") else "none",
            nameColor = if (premiumActive) plain.optString("nameColor") else "",
            premiumActive = premiumActive,
            subscriptionExpiresAt = expiry,
          )
        )
      }
    }
  }

  suspend fun updateLeaderboardVisibility(
    authHeaders: Map<String, String>,
    hidden: Boolean,
  ): Boolean {
    val body = JSONObject()
      .put("action", "update")
      .put("hidden", hidden)
    val resp = requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/auth/leaderboard",
      body = body,
      headers = authHeaders,
    )
    return if (resp.has("hidden")) resp.optBoolean("hidden", hidden) else hidden
  }

  suspend fun updateProfileName(
    authHeaders: Map<String, String>,
    displayName: String,
  ) {
    val name = displayName.trim().replace(Regex("\\s+"), " ").take(40)
    if (name.length < 2) throw IllegalArgumentException("Name must be at least 2 characters")
    requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/auth/customize",
      body = JSONObject().put("displayName", name),
      headers = authHeaders,
    )
  }

  suspend fun getProfileEffects(): List<ProfileEffectPreset> {
    val resp = requestJson("GET", "$WORKER_BASE/api/auth/profile-effects")
    val effects = resp.optJSONArray("effects") ?: JSONArray()
    return buildList {
      for (i in 0 until effects.length()) {
        val effect = effects.optJSONObject(i) ?: continue
        val id = effect.optString("id").trim()
        val startColor = effect.optString("startColor")
        val highlightColor = effect.optString("highlightColor")
        val endColor = effect.optString("endColor")
        if (id.isBlank() || !listOf(startColor, highlightColor, endColor).all { it.matches(Regex("#[0-9a-fA-F]{6}")) }) continue
        add(
          ProfileEffectPreset(
            id = id,
            name = effect.optString("name").ifBlank { "Custom effect" }.take(40),
            startColor = startColor,
            highlightColor = highlightColor,
            endColor = endColor,
            animation = effect.optString("animation", "shimmer"),
          )
        )
      }
    }
  }

  suspend fun saveProfileStyle(
    authHeaders: Map<String, String>,
    profileEffect: String,
    nameColor: String,
  ) {
    requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/auth/customize",
      body = JSONObject()
        .put("profileEffect", profileEffect)
        .put("nameColor", nameColor),
      headers = authHeaders,
    )
  }

  suspend fun getCommunityPosts(idToken: String?, limit: Int = 20): List<CommunityPost> {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents:runQuery"
    val query = JSONObject().put(
      "structuredQuery",
      JSONObject().apply {
        put("from", JSONArray().put(JSONObject().put("collectionId", "posts")))
        put(
          "orderBy",
          JSONArray().put(
            JSONObject().apply {
              put("field", JSONObject().put("fieldPath", "at"))
              put("direction", "DESCENDING")
            }
          )
        )
        put("limit", limit)
      }
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    val arr = requestJsonArray("POST", url, body = query, headers = headers)
    return buildList {
      for (i in 0 until arr.length()) {
        val row = arr.optJSONObject(i) ?: continue
        val doc = row.optJSONObject("document") ?: continue
        val id = doc.optString("name").substringAfterLast("/")
        val plain = firestoreDocToJson(doc)
        val poll = plain.optJSONObject("poll")
        val optsArr = poll?.optJSONArray("options")
        val options = if (optsArr != null) {
          buildList {
            for (j in 0 until optsArr.length()) {
              val o = optsArr.optJSONObject(j) ?: continue
              add(PollOption(id = o.optString("id", j.toString()), text = o.optString("text")))
            }
          }
        } else emptyList()
        add(
          CommunityPost(
            id = id,
            authorName = plain.optString("authorName").ifBlank { plain.optString("name", "Learner") },
            authorRole = plain.optString("authorRole", "user"),
            title = plain.optString("title"),
            body = plain.optString("body").ifBlank { plain.optString("text") },
            at = plain.optLong("at", 0L),
            pollQuestion = poll?.optString("question")?.takeIf { it.isNotBlank() },
            pollOptions = options,
            profileEffect = plain.optString("profileEffect", "none"),
            nameColor = plain.optString("nameColor"),
            premiumActive = plain.optBoolean("premiumActive", false),
          )
        )
      }
    }
  }

  suspend fun createCommunityPost(
    uid: String,
    authorName: String,
    title: String,
    bodyText: String,
    profileEffect: String,
    nameColor: String,
    premiumActive: Boolean,
    idToken: String?,
  ) {
    val cfg = getConfig()
    val now = System.currentTimeMillis()
    val id = "${now}_${seg().lowercase()}"
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/posts?documentId=${enc(id)}"
    val body = JSONObject().put(
      "fields",
      mapToFirestoreFields(
        mapOf(
          "uid" to uid,
          "authorName" to authorName.take(40),
          "authorRole" to "user",
          "title" to title.take(120),
          "body" to bodyText.take(2000),
          "at" to now,
          "likeCount" to 0,
          "profileEffect" to profileEffect,
          "nameColor" to nameColor,
          "premiumActive" to premiumActive,
        )
      ),
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    requestJson("POST", url, body = body, headers = headers)
  }

  suspend fun voteOnPoll(postId: String, uid: String, optionId: String, idToken: String?) {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/posts/${enc(postId)}/votes/${enc(uid)}"
    val body = JSONObject().put(
      "fields",
      mapToFirestoreFields(mapOf("option" to optionId, "at" to System.currentTimeMillis())),
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    requestJson("PATCH", url, body = body, headers = headers)
  }

  suspend fun getLectureNotes(courseId: String, contentId: String, uid: String, idToken: String?): List<LectureNoteItem> {
    val cfg = getConfig()
    val docId = "${uid}_${courseId}_${contentId}"
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/notes/${enc(docId)}"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    return try {
      val doc = requestJson("GET", url, headers = headers)
      val plain = firestoreDocToJson(doc)
      val arr = plain.optJSONArray("items") ?: return emptyList()
      buildList {
        for (i in 0 until arr.length()) {
          val it = arr.optJSONObject(i) ?: continue
          add(
            LectureNoteItem(
              id = it.optString("id", i.toString()),
              authorName = it.optString("authorName", "You"),
              text = it.optString("text"),
              at = it.optLong("at", 0L),
            )
          )
        }
      }.sortedByDescending { it.at }
    } catch (e: ApiException) {
      if (e.statusCode == 404) emptyList() else throw e
    }
  }

  suspend fun saveLectureNote(
    courseId: String,
    contentId: String,
    uid: String,
    authorName: String,
    existing: List<LectureNoteItem>,
    newText: String,
    idToken: String?,
  ): List<LectureNoteItem> {
    val cfg = getConfig()
    val docId = "${uid}_${courseId}_${contentId}"
    val item = LectureNoteItem(
      id = "${System.currentTimeMillis()}_${seg()}",
      authorName = authorName,
      text = newText.trim(),
      at = System.currentTimeMillis(),
    )
    val updated = listOf(item) + existing
    val serialized = updated.take(50).map {
      mapOf("id" to it.id, "authorName" to it.authorName, "text" to it.text, "at" to it.at)
    }
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/notes/${enc(docId)}"
    val body = JSONObject().put(
      "fields",
      mapToFirestoreFields(
        mapOf(
          "uid" to uid,
          "courseId" to courseId,
          "contentId" to contentId,
          "items" to serialized,
          "updatedAt" to System.currentTimeMillis(),
        )
      ),
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    requestJson("PATCH", url, body = body, headers = headers)
    return updated
  }

  suspend fun downloadPdfBytes(url: String): ByteArray {
    if (!url.startsWith("https://") && !url.startsWith("http://")) {
      throw ApiException("Invalid document URL")
    }
    return withContext(Dispatchers.IO) {
      val req = Request.Builder().url(url).get().build()
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) throw ApiException("Could not load PDF (${resp.code})", resp.code)
        resp.body?.bytes() ?: throw ApiException("Empty PDF response")
      }
    }
  }

  // ---- App Version Check ----

  suspend fun getLatestAppVersion(idToken: String?): AppVersionInfo? {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents:runQuery"
    val query = JSONObject().put(
      "structuredQuery",
      JSONObject().apply {
        put("from", JSONArray().put(JSONObject().put("collectionId", "app")))
        put(
          "orderBy",
          JSONArray().put(
            JSONObject().apply {
              put("field", JSONObject().put("fieldPath", "versionCode"))
              put("direction", "DESCENDING")
            }
          )
        )
        put("limit", 1)
      }
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    val arr = requestJsonArray("POST", url, body = query, headers = headers)
    for (i in 0 until arr.length()) {
      val doc = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
      val id = doc.optString("name").substringAfterLast("/")
      val plain = firestoreDocToJson(doc)
      return AppVersionInfo(
        id = id,
        version = plain.optString("version"),
        versionCode = plain.optInt("versionCode", 0),
        url = plain.optString("url"),
        notes = plain.optString("notes"),
        size = plain.optString("size"),
      )
    }
    return null
  }

  // ---- Admin Notices & Inbox ----

  suspend fun getForceMessage(uid: String, idToken: String?): org.json.JSONObject? {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/forceMsgs/${enc(uid)}"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    return try {
      val doc = requestJson("GET", url, headers = headers)
      firestoreDocToJson(doc).put("id", uid)
    } catch (e: ApiException) {
      if (e.statusCode == 404) null else throw e
    }
  }

  suspend fun getForcePollResults(uid: String, voterUid: String, idToken: String?): ForcePollResults {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/forceMsgs/${enc(uid)}/votes?pageSize=500"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    val resp = requestJson("GET", url, headers = headers)
    val docs = resp.optJSONArray("documents") ?: JSONArray()
    val counts = mutableMapOf<String, Int>()
    var mine = ""
    var total = 0
    for (i in 0 until docs.length()) {
      val doc = docs.optJSONObject(i) ?: continue
      val fields = firestoreDocToJson(doc)
      val option = fields.optString("option")
      if (option.isBlank()) continue
      counts[option] = (counts[option] ?: 0) + 1
      total++
      if (doc.optString("name").substringAfterLast("/") == voterUid) mine = option
    }
    return ForcePollResults(counts = counts, total = total, mine = mine)
  }

  suspend fun voteForcePoll(uid: String, voterUid: String, displayName: String, optionId: String, idToken: String?) {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/forceMsgs/${enc(uid)}/votes/${enc(voterUid)}"
    val body = JSONObject().put(
      "fields",
      mapToFirestoreFields(
        mapOf(
          "option" to optionId,
          "at" to System.currentTimeMillis(),
          "name" to displayName.take(40),
        )
      ),
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    requestJson("PATCH", url, body = body, headers = headers)
  }

  suspend fun getActiveNotices(uid: String, idToken: String?): List<AdminNoticeItem> {
    val cfg = getConfig()
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()

    val dismissedIds = HashSet<String>()
    runCatching {
      val viewsUrl = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users/${enc(uid)}/noticeViews?pageSize=120"
      val viewsResp = requestJson("GET", viewsUrl, headers = headers)
      val docs = viewsResp.optJSONArray("documents") ?: JSONArray()
      for (i in 0 until docs.length()) {
        val doc = docs.optJSONObject(i) ?: continue
        val nid = doc.optString("name").substringAfterLast("/")
        val plain = firestoreDocToJson(doc)
        if (plain.optBoolean("dismissed", false)) dismissedIds.add(nid)
      }
    }

    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents:runQuery"
    val query = JSONObject().put(
      "structuredQuery",
      JSONObject().apply {
        put("from", JSONArray().put(JSONObject().put("collectionId", "notices")))
        put(
          "orderBy",
          JSONArray().put(
            JSONObject().apply {
              put("field", JSONObject().put("fieldPath", "createdAt"))
              put("direction", "DESCENDING")
            }
          )
        )
        put("limit", 40)
      }
    )
    val arr = requestJsonArray("POST", url, body = query, headers = headers)
    val now = System.currentTimeMillis()
    return buildList {
      for (i in 0 until arr.length()) {
        val doc = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
        val id = doc.optString("name").substringAfterLast("/")
        if (dismissedIds.contains(id)) continue
        val plain = firestoreDocToJson(doc)
        if (plain.has("active") && !plain.optBoolean("active", true)) continue
        val expiresAt = plain.optLong("expiresAt", 0L)
        if (expiresAt > 0L && now > expiresAt) continue
        val audience = plain.optString("audience", "all")
        val targetUid = plain.optString("uid").ifBlank { plain.optString("targetUid") }
        val forUser = when {
          audience == "user" -> targetUid == uid
          targetUid.isNotBlank() && audience != "all" -> targetUid == uid
          else -> audience == "all" || audience.isBlank()
        }
        if (!forUser) continue
        add(
          AdminNoticeItem(
            id = id,
            title = plain.optString("title", "Notice"),
            body = plain.optString("body"),
            link = plain.optString("link"),
            createdAt = plain.optLong("createdAt", 0L),
          )
        )
      }
    }
  }

  suspend fun dismissNotice(uid: String, noticeId: String, idToken: String?) {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users/${enc(uid)}/noticeViews/${enc(noticeId)}"
    val body = JSONObject().put(
      "fields",
      mapToFirestoreFields(mapOf("dismissed" to true, "msgId" to noticeId, "lastAt" to System.currentTimeMillis())),
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    requestJson("PATCH", url, body = body, headers = headers)
  }

  suspend fun getInboxMessages(uid: String, skSession: String?, idToken: String?): List<InboxMessageItem> {
    if (!skSession.isNullOrBlank()) {
      return runCatching {
        val resp = requestJson(
          method = "GET",
          url = "$WORKER_BASE/api/auth/profile?action=inbox&limit=30",
          headers = mapOf("x-sk-session" to skSession),
        )
        val arr = resp.optJSONArray("items") ?: resp.optJSONArray("inbox") ?: JSONArray()
        buildList {
          for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            add(
              InboxMessageItem(
                id = it.optString("id", i.toString()),
                fromName = it.optString("fromName", "Admin"),
                text = it.optString("text"),
                kind = it.optString("kind"),
                read = it.optBoolean("read", false),
                at = it.optLong("at", 0L),
              )
            )
          }
        }
      }.getOrDefault(emptyList())
    }

    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users/${enc(uid)}/inbox?pageSize=30"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    return try {
      val resp = requestJson("GET", url, headers = headers)
      val docs = resp.optJSONArray("documents") ?: return emptyList()
      buildList {
        for (i in 0 until docs.length()) {
          val doc = docs.optJSONObject(i) ?: continue
          val id = doc.optString("name").substringAfterLast("/")
          val plain = firestoreDocToJson(doc)
          add(
            InboxMessageItem(
              id = id,
              fromName = plain.optString("fromName", "Team"),
              text = plain.optString("text"),
              kind = plain.optString("kind"),
              read = plain.optBoolean("read", false),
              at = plain.optLong("at", 0L),
            )
          )
        }
      }.sortedByDescending { it.at }
    } catch (e: ApiException) {
      if (e.statusCode == 404) emptyList() else throw e
    }
  }

  suspend fun markInboxRead(uid: String, inboxId: String, skSession: String?, idToken: String?) {
    if (!skSession.isNullOrBlank()) {
      runCatching {
        postPhoneProfile(skSession, "mark-inbox-read", JSONObject().put("id", inboxId))
      }
      return
    }
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users/${enc(uid)}/inbox/${enc(inboxId)}?updateMask.fieldPaths=read"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    runCatching {
      requestJson("PATCH", url, body = JSONObject().put("fields", mapToFirestoreFields(mapOf("read" to true))), headers = headers)
    }
  }

  // ---- Messaging System (Community, Admin Support, Direct Messages) ----

  suspend fun getMyThreads(uid: String, idToken: String?): List<ChatThreadSummary> {
    val cfg = getConfig()
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()

    var community = ChatThreadSummary(
      id = "community",
      title = "Community Room",
      subtitle = "Everyone can talk here",
      kind = "community",
    )
    var support = ChatThreadSummary(
      id = "support__$uid",
      title = "Admin Support",
      subtitle = "Private chat with the team",
      kind = "support",
    )

    runCatching {
      val cDoc = requestJson(
        "GET",
        "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/threads/community",
        headers = headers,
      )
      val plain = firestoreDocToJson(cDoc)
      community = community.copy(
        lastText = plain.optString("lastText"),
        lastAt = plain.optLong("lastAt", 0L),
      )
    }

    runCatching {
      val sDoc = requestJson(
        "GET",
        "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/threads/${enc("support__$uid")}",
        headers = headers,
      )
      val plain = firestoreDocToJson(sDoc)
      support = support.copy(
        lastText = plain.optString("lastText"),
        lastAt = plain.optLong("lastAt", 0L),
      )
    }

    val dms = mutableListOf<ChatThreadSummary>()
    runCatching {
      val listUrl = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/threads?pageSize=100"
      val resp = requestJson("GET", listUrl, headers = headers)
      val docs = resp.optJSONArray("documents") ?: JSONArray()
      for (i in 0 until docs.length()) {
        val doc = docs.optJSONObject(i) ?: continue
        val tid = doc.optString("name").substringAfterLast("/")
        val plain = firestoreDocToJson(doc)
        if (tid == "community") {
          community = community.copy(
            lastText = plain.optString("lastText").ifBlank { community.lastText },
            lastAt = maxOf(community.lastAt, plain.optLong("lastAt", 0L)),
          )
        } else if (tid == "support__$uid") {
          support = support.copy(
            lastText = plain.optString("lastText").ifBlank { support.lastText },
            lastAt = maxOf(support.lastAt, plain.optLong("lastAt", 0L)),
          )
        } else if (tid.startsWith("${uid}__") || tid.endsWith("__$uid")) {
          val other = tid.split("__").firstOrNull { it.isNotBlank() && it != uid }.orEmpty()
          val resolvedName = if (other.isNotBlank()) {
            runCatching {
              val uDoc = requestJson(
                "GET",
                "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users/${enc(other)}",
                headers = headers,
              )
              val up = firestoreDocToJson(uDoc)
              up.optString("displayName").ifBlank { up.optString("name") }
            }.getOrDefault("")
          } else ""
          val fallbackLabel = other.replace(Regex("^phone_"), "+91 ").ifBlank { tid }
          dms.add(
            ChatThreadSummary(
              id = tid,
              title = resolvedName.ifBlank { plain.optString("name").ifBlank { fallbackLabel } },
              subtitle = "Direct message",
              lastText = plain.optString("lastText"),
              lastAt = plain.optLong("lastAt", 0L),
              kind = "dm",
            )
          )
        }
      }
    }

    return listOf(community, support) + dms.sortedByDescending { it.lastAt }
  }

  suspend fun getThreadMessages(threadId: String, idToken: String?): List<ChatMessageItem> {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents:runQuery"
    val parent = "projects/${cfg.studiki.projectId}/databases/(default)/documents/threads/${enc(threadId)}"
    val query = JSONObject().apply {
      put("parent", parent)
      put(
        "structuredQuery",
        JSONObject().apply {
          put("from", JSONArray().put(JSONObject().put("collectionId", "messages")))
          put(
            "orderBy",
            JSONArray().put(
              JSONObject().apply {
                put("field", JSONObject().put("fieldPath", "at"))
                put("direction", "DESCENDING")
              }
            )
          )
          put("limit", 80)
        }
      )
    }
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    val queried = runCatching {
      val arr = requestJsonArray("POST", url, body = query, headers = headers)
      buildList {
        for (i in 0 until arr.length()) {
          val doc = arr.optJSONObject(i)?.optJSONObject("document") ?: continue
          val mid = doc.optString("name").substringAfterLast("/")
          val plain = firestoreDocToJson(doc)
          add(
            ChatMessageItem(
              id = mid,
              fromUid = plain.optString("from"),
              senderName = plain.optString("name", "Learner"),
              authorRole = plain.optString("authorRole", "user"),
              text = plain.optString("text"),
              at = plain.optLong("at", 0L),
              profileEffect = plain.optString("profileEffect", "none"),
              nameColor = plain.optString("nameColor"),
              premiumActive = plain.optBoolean("premiumActive", false),
            )
          )
        }
      }.reversed()
    }
    if (queried.isSuccess) return queried.getOrThrow()

    // Fallback direct collection GET sorted locally by timestamp
    val listUrl = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/threads/${enc(threadId)}/messages?pageSize=100"
    return try {
      val resp = requestJson("GET", listUrl, headers = headers)
      val docs = resp.optJSONArray("documents") ?: return emptyList()
      buildList {
        for (i in 0 until docs.length()) {
          val doc = docs.optJSONObject(i) ?: continue
          val mid = doc.optString("name").substringAfterLast("/")
          val plain = firestoreDocToJson(doc)
          add(
            ChatMessageItem(
              id = mid,
              fromUid = plain.optString("from"),
              senderName = plain.optString("name", "Learner"),
              authorRole = plain.optString("authorRole", "user"),
              text = plain.optString("text"),
              at = plain.optLong("at", 0L),
              profileEffect = plain.optString("profileEffect", "none"),
              nameColor = plain.optString("nameColor"),
              premiumActive = plain.optBoolean("premiumActive", false),
            )
          )
        }
      }.sortedBy { it.at }
    } catch (e: ApiException) {
      if (e.statusCode == 404) emptyList() else throw e
    }
  }

  suspend fun sendThreadMessage(
    threadId: String,
    uid: String,
    senderName: String,
    text: String,
    profileEffect: String,
    nameColor: String,
    premiumActive: Boolean,
    idToken: String?,
  ): ChatMessageItem {
    val cfg = getConfig()
    val clean = text.trim().take(1000)
    if (clean.isEmpty()) throw ApiException("Message cannot be empty")
    val now = System.currentTimeMillis()
    val mid = "${now}_${seg().lowercase()}"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()

    val msgUrl = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/threads/${enc(threadId)}/messages?documentId=${enc(mid)}"
    val msgBody = JSONObject().put(
      "fields",
      mapToFirestoreFields(
        mapOf(
          "from" to uid,
          "name" to senderName.take(40),
          "authorRole" to "user",
          "text" to clean,
          "at" to now,
          "profileEffect" to profileEffect,
          "nameColor" to nameColor,
          "premiumActive" to premiumActive,
        )
      ),
    )
    requestJson("POST", msgUrl, body = msgBody, headers = headers)

    val isSupport = threadId.startsWith("support__")
    val summaryFields = mutableMapOf<String, Any?>(
      "id" to threadId,
      "lastText" to clean.take(80),
      "lastAt" to now,
      "lastBy" to uid,
      "lastRole" to "user",
      "community" to (threadId == "community"),
    )
    if (isSupport) {
      summaryFields["kind"] = "support"
      summaryFields["uid"] = uid
      summaryFields["name"] = senderName.take(40)
    }
    val mask = summaryFields.keys.joinToString("&") { "updateMask.fieldPaths=${enc(it)}" }
    val threadUrl = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/threads/${enc(threadId)}?$mask"
    runCatching {
      requestJson("PATCH", threadUrl, body = JSONObject().put("fields", mapToFirestoreFields(summaryFields)), headers = headers)
    }

    if (!isSupport && threadId != "community") {
      val other = threadId.split("__").firstOrNull { it.isNotBlank() && it != uid }
      if (!other.isNullOrBlank()) {
        runCatching {
          val inboxUrl = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users/${enc(other)}/inbox?documentId=${enc(mid)}"
          requestJson(
            "POST",
            inboxUrl,
            body = JSONObject().put(
              "fields",
              mapToFirestoreFields(
                mapOf(
                  "from" to uid,
                  "fromName" to senderName.take(40),
                  "authorRole" to "user",
                  "text" to clean.take(200),
                  "at" to now,
                  "read" to false,
                  "kind" to "general",
                  "thread" to threadId,
                )
              ),
            ),
            headers = headers,
          )
        }
      }
    }

    return ChatMessageItem(
      id = mid,
      fromUid = uid,
      senderName = senderName.take(40),
      authorRole = "user",
      text = clean,
      at = now,
      profileEffect = profileEffect,
      nameColor = nameColor,
      premiumActive = premiumActive,
    )
  }

  suspend fun searchLearners(queryText: String, currentUid: String, idToken: String?): List<LearnerLookupItem> {
    val cfg = getConfig()
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/users?pageSize=200"
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    val resp = requestJson("GET", url, headers = headers)
    val docs = resp.optJSONArray("documents") ?: JSONArray()
    val q = queryText.trim().lowercase()
    return buildList {
      for (i in 0 until docs.length()) {
        val doc = docs.optJSONObject(i) ?: continue
        val uid = doc.optString("name").substringAfterLast("/")
        if (uid.isBlank() || uid == currentUid) continue
        val plain = firestoreDocToJson(doc)
        val name = plain.optString("displayName").ifBlank { plain.optString("name") }
        val email = plain.optString("email")
        val mobile = plain.optString("mobile")
        val label = name.ifBlank { email.ifBlank { if (mobile.isNotBlank()) "+91 $mobile" else uid } }
        val sub = email.ifBlank { if (mobile.isNotBlank()) "+91 $mobile" else "Learner" }
        if (q.isEmpty() || label.lowercase().contains(q) || sub.lowercase().contains(q) || mobile.contains(q)) {
          add(LearnerLookupItem(uid = uid, name = label.take(40), subtitle = sub))
        }
      }
    }.take(20)
  }

  // ---- Report Issue (contact_messages collection) ----

  suspend fun submitIssueReport(
    name: String,
    contact: String,
    uid: String,
    subject: String,
    message: String,
    idToken: String?,
  ) {
    val cfg = getConfig()
    val now = System.currentTimeMillis()
    val id = "rep_${now}_${seg().lowercase()}"
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.studiki.projectId}/databases/(default)/documents/contact_messages?documentId=${enc(id)}"
    val body = JSONObject().put(
      "fields",
      mapToFirestoreFields(
        mapOf(
          "name" to name.take(60),
          "email" to contact.take(80),
          "uid" to uid,
          "subject" to subject.ifBlank { "(no subject)" }.take(120),
          "message" to message.take(2000),
          "at" to now,
          "status" to "open",
        )
      ),
    )
    val headers = if (!idToken.isNullOrBlank()) mapOf("Authorization" to "Bearer $idToken") else emptyMap()
    requestJson("POST", url, body = body, headers = headers)
  }

  // ---- Telegram Verification Link ----

  suspend fun createTelegramLinkToken(authHeaders: Map<String, String>): String {
    val resp = requestJson(
      method = "POST",
      url = "$WORKER_BASE/api/telegram/link",
      body = JSONObject().put("action", "create"),
      headers = authHeaders,
    )
    val token = resp.optString("token")
    if (token.isBlank()) throw ApiException(resp.optString("error", "Telegram link unavailable"))
    return token
  }

  // ---- Parsing & Helpers ----

  private fun parseProfileJson(uidHint: String, p: JSONObject): UserProfile {
    val o = p.optJSONObject("onboarding") ?: JSONObject()
    val batchesArr = o.optJSONArray("batches") ?: JSONArray()
    val batches = buildList {
      for (i in 0 until batchesArr.length()) {
        val id = batchesArr.opt(i)?.toString()?.trim().orEmpty()
        if (id.isNotBlank()) add(id)
      }
    }
    val g = p.optJSONObject("gamification") ?: JSONObject()
    val st = g.optJSONObject("streak") ?: JSONObject()
    val sub = p.optJSONObject("subscription") ?: JSONObject()
    val subscriptionExpiresAt = subscriptionExpiryMillis(sub)
    val role = p.optString("role", "user")
    val premiumPlan = sub.optString("plan")
    val premiumActive = hasPremiumAccess(role, sub)
    val actObj = p.optJSONObject("activity") ?: JSONObject()
    val activity = linkedMapOf<String, Int>()
    val actKeys = actObj.keys()
    while (actKeys.hasNext()) {
      val k = actKeys.next()
      val v = actObj.optInt(k, 0)
      if (v > 0) activity[k] = v
    }
    val uid = uidHint.ifBlank { p.optString("uid") }
    return UserProfile(
      uid = uid,
      displayName = p.optString("displayName").ifBlank { p.optString("name") },
      email = p.optString("email"),
      mobile = p.optString("mobile"),
      contactMobile = p.optString("contactMobile").ifBlank { o.optString("contactMobile") },
      provider = p.optString("provider"),
      banned = p.optBoolean("banned", false),
      telegramVerified = p.optBoolean("telegramVerified", false),
      leaderboardHidden = p.optBoolean("leaderboardHidden", false),
      role = role,
      premiumActive = premiumActive,
      premiumPlan = premiumPlan,
      subscriptionExpiresAt = subscriptionExpiresAt,
      profileEffect = if (premiumActive) p.optString("profileEffect", "none") else "none",
      nameColor = if (premiumActive) p.optString("nameColor") else "",
      onboarding = OnboardingState(
        done = o.optBoolean("done", false),
        batches = batches,
        mainBatch = o.optString("mainBatch"),
        goal = o.optString("goal", "board"),
        dailyMinutes = o.optInt("dailyMinutes", 30),
        reminders = o.optBoolean("reminders", true),
        level = o.optString("level", "beginner"),
        contactMobile = o.optString("contactMobile").ifBlank { p.optString("contactMobile") },
        updatedAt = o.optLong("updatedAt", 0L),
      ),
      gamification = GamificationState(
        xp = g.optInt("xp", 0),
        streakCurrent = st.optInt("current", 0),
        streakBest = st.optInt("best", 0),
        lastActiveDay = st.optString("lastActiveDay"),
      ),
      activity = activity,
    )
  }

  private fun firestoreDocToJson(doc: JSONObject): JSONObject {
    val fields = doc.optJSONObject("fields") ?: return JSONObject()
    return firestoreFieldsToJson(fields)
  }

  private fun firestoreFieldsToJson(fields: JSONObject): JSONObject {
    val out = JSONObject()
    val keys = fields.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      out.put(k, firestoreValueToAny(fields.optJSONObject(k)))
    }
    return out
  }

  private fun firestoreValueToAny(v: JSONObject?): Any {
    if (v == null) return JSONObject.NULL
    return when {
      v.has("stringValue") -> v.getString("stringValue")
      v.has("booleanValue") -> v.getBoolean("booleanValue")
      v.has("integerValue") -> v.getString("integerValue").toLongOrNull() ?: 0L
      v.has("doubleValue") -> v.getDouble("doubleValue")
      v.has("timestampValue") -> v.getString("timestampValue")
      v.has("nullValue") -> JSONObject.NULL
      v.has("mapValue") -> {
        val f = v.getJSONObject("mapValue").optJSONObject("fields")
        if (f != null) firestoreFieldsToJson(f) else JSONObject()
      }
      v.has("arrayValue") -> {
        val vals = v.getJSONObject("arrayValue").optJSONArray("values") ?: JSONArray()
        JSONArray().apply {
          for (i in 0 until vals.length()) {
            put(firestoreValueToAny(vals.optJSONObject(i)))
          }
        }
      }
      else -> JSONObject.NULL
    }
  }

  private fun mapToFirestoreFields(map: Map<String, Any?>): JSONObject {
    val fields = JSONObject()
    map.forEach { (k, v) -> fields.put(k, anyToFirestoreValue(v)) }
    return fields
  }

  @Suppress("UNCHECKED_CAST")
  private fun anyToFirestoreValue(v: Any?): JSONObject {
    return when (v) {
      null -> JSONObject().put("nullValue", JSONObject.NULL)
      is Boolean -> JSONObject().put("booleanValue", v)
      is Int -> JSONObject().put("integerValue", v.toString())
      is Long -> JSONObject().put("integerValue", v.toString())
      is Double -> JSONObject().put("doubleValue", v)
      is Float -> JSONObject().put("doubleValue", v.toDouble())
      is String -> JSONObject().put("stringValue", v)
      is List<*> -> {
        val arr = JSONArray()
        v.forEach { arr.put(anyToFirestoreValue(it)) }
        JSONObject().put("arrayValue", JSONObject().put("values", arr))
      }
      is Map<*, *> -> {
        val typed = v as Map<String, Any?>
        JSONObject().put("mapValue", JSONObject().put("fields", mapToFirestoreFields(typed)))
      }
      else -> JSONObject().put("stringValue", v.toString())
    }
  }

  private suspend fun requestJson(
    method: String,
    url: String,
    body: JSONObject? = null,
    headers: Map<String, String> = emptyMap(),
  ): JSONObject {
    val (code, text) = executeRaw(method, url, body, headers)
    val parsed = runCatching { if (text.isNotBlank()) JSONObject(text) else JSONObject() }.getOrNull()
    if (code !in 200..299 || parsed == null) {
      val msg = parsed?.optString("error")
        ?.ifBlank { parsed.optString("message") }
        ?.ifBlank { parsed.optString("reason") }
        ?.takeIf { it.isNotBlank() }
        ?: "HTTP $code"
      throw ApiException(msg, code, retryable = code == 429 || code >= 502)
    }
    return parsed
  }

  private suspend fun requestJsonArray(
    method: String,
    url: String,
    body: JSONObject? = null,
    headers: Map<String, String> = emptyMap(),
  ): JSONArray {
    val (code, text) = executeRaw(method, url, body, headers)
    val parsed = runCatching { if (text.isNotBlank()) JSONArray(text) else JSONArray() }.getOrNull()
    if (code !in 200..299 || parsed == null) {
      val errObj = runCatching { JSONObject(text) }.getOrNull()
      val msg = errObj?.optString("error")?.ifBlank { "HTTP $code" } ?: "HTTP $code"
      throw ApiException(msg, code, retryable = code == 429 || code >= 502)
    }
    return parsed
  }

  private suspend fun executeRaw(
    method: String,
    url: String,
    body: JSONObject?,
    headers: Map<String, String>,
  ): Pair<Int, String> = withContext(Dispatchers.IO) {
    val builder = Request.Builder()
      .url(url)
      .addHeader("Accept", "application/json")
    builder.addHeader("X-SK-App-Version", APP_VERSION)
    builder.addHeader("X-SK-App-Key", APP_API_KEY)
    headers.forEach { (k, v) -> if (v.isNotBlank()) builder.addHeader(k, v) }
    val reqBody = body?.toString()?.toRequestBody(JSON_MEDIA)
    when (method.uppercase()) {
      "GET" -> builder.get()
      "POST" -> builder.post(reqBody ?: "{}".toRequestBody(JSON_MEDIA))
      "PATCH" -> builder.patch(reqBody ?: "{}".toRequestBody(JSON_MEDIA))
      else -> builder.method(method, reqBody)
    }
    try {
      client.newCall(builder.build()).execute().use { resp ->
        resp.code to (resp.body?.string().orEmpty())
      }
    } catch (e: IOException) {
      throw ApiException(e.message ?: "Network unavailable", 0, retryable = true)
    }
  }

  private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

  private fun seg(): String {
    val chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    return buildString(4) {
      repeat(4) { append(chars[Random.nextInt(chars.length)]) }
    }
  }
}
