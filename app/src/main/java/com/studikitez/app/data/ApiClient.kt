package com.studikitez.app.data

import kotlinx.coroutines.Dispatchers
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

class ApiException(message: String, val status: Int = 0) : IOException(message)

class ApiClient {
  companion object {
    const val BASE = "https://studikitesz.studikitesz.workers.dev"
    const val SITE = "https://studikitesz.pages.dev"
    const val VERSION = "2.0"
    const val APP_KEY = "skapp_08d3819611b343bdb42af0c67aaee7d25b4c0b9f40adb528"
    private val JSON = "application/json; charset=utf-8".toMediaType()
  }

  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  @Volatile private var cachedConfig: AppConfig? = null
  @Volatile private var smexToken: String? = null

  fun auth(session: Session): Map<String, String> = buildMap {
    if (session.skSession.isNotBlank()) put("x-sk-session", session.skSession)
  }

  suspend fun config(force: Boolean = false): AppConfig {
    cachedConfig?.takeIf { !force }?.let { return it }
    val root = request("GET", "/api/config")
    val st = root.optJSONObject("STUDIKI") ?: JSONObject()
    val sm = root.optJSONObject("SMEXGOD") ?: JSONObject()
    val cfg = AppConfig(
      studikiKey = st.optString("apiKey"),
      studikiProject = st.optString("projectId", "studiki"),
      smexKey = sm.optString("apiKey"),
      smexProject = sm.optString("projectId"),
      siteUrl = root.optString("SITE_URL", SITE).ifBlank { SITE },
      telegramUrl = root.optString("TELEGRAM_URL", "https://t.me/studikitesz"),
    )
    cachedConfig = cfg
    return cfg
  }

  suspend fun sendOtp(mobile: String, deviceId: String): String? {
    val resp = request("POST", "/api/auth/send-otp", JSONObject().put("mobile", mobile).put("deviceId", deviceId))
    return resp.optString("deviceId").takeIf { it.isNotBlank() }
  }

  suspend fun verifyOtp(mobile: String, otp: String, deviceId: String): String {
    val resp = request(
      "POST", "/api/auth/verify-otp",
      JSONObject().put("mobile", mobile).put("otp", otp).put("deviceId", deviceId),
    )
    val data = resp.optJSONObject("data")
    return resp.optString("session").ifBlank { data?.optString("session").orEmpty() }
  }

  data class AppLogin(val session: String, val uid: String, val email: String, val name: String, val photo: String, val mobile: String, val provider: String)

  suspend fun exchangeAppLogin(code: String): AppLogin {
    val resp = request("POST", "/api/auth/app-login", JSONObject().put("action", "exchange").put("code", code.trim()))
    val data = resp.optJSONObject("data")
    val user = resp.optJSONObject("user") ?: data?.optJSONObject("user")
    val email = user?.optString("email").orEmpty().ifBlank { resp.optString("email") }
    return AppLogin(
      session = resp.optString("session").ifBlank { resp.optString("skSession") }.ifBlank { data?.optString("session").orEmpty() },
      uid = user?.optString("uid").orEmpty().ifBlank { resp.optString("uid") },
      email = email,
      name = user?.optString("displayName").orEmpty().ifBlank { user?.optString("name").orEmpty() }
        .ifBlank { resp.optString("displayName") }.ifBlank { email.substringBefore("@") },
      photo = user?.optString("photoURL").orEmpty().ifBlank { resp.optString("photoURL") },
      mobile = user?.optString("mobile").orEmpty().ifBlank { resp.optString("mobile") },
      provider = user?.optString("provider").orEmpty().ifBlank { if (email.isBlank()) "phone" else "google" },
    )
  }

  suspend fun firebaseToken(session: Session): String {
    val resp = request("POST", "/api/auth/firebase-token", JSONObject(), auth(session))
    return resp.optString("customToken")
  }

  suspend fun batches(): List<Batch> {
    val root = runCatching { request("GET", "/api/courses/batches") }
      .getOrElse { request("GET", "/batches.json", base = SITE) }
    val out = mutableListOf<Batch>()
    val seen = HashSet<String>()
    listOf("new", "old").forEach { key ->
      val arr = root.optJSONArray(key) ?: return@forEach
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.opt("id")?.toString()?.trim().orEmpty()
        if (id.isBlank() || !seen.add(id)) continue
        out.add(Batch(id, o.optString("title").trim(), o.optString("thumbnail").trim()))
      }
    }
    return out
  }

  suspend fun content(courseId: String, folderId: String = "0"): List<ContentItem> {
    // The upstream content endpoint only understands numeric folder ids; for
    // custom folders (uuid ids) it would fall back to the root listing, so
    // only query it for numeric folders and merge custom content otherwise.
    val numericFolder = folderId.isNotEmpty() && folderId.all { it.isDigit() }
    val items = mutableListOf<ContentItem>()
    if (numericFolder) {
      val root = request("GET", "/api/courses/content?content=${enc(courseId)}&folder=${enc(folderId)}&_t=${System.currentTimeMillis()}")
      val arr = root.optJSONArray("data") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val data = o.optJSONObject("data") ?: JSONObject()
        items.add(
          ContentItem(
            type = o.optString("type", "file"),
            courseId = o.opt("course_id")?.toString() ?: courseId,
            parentId = o.opt("parent_id")?.toString() ?: folderId,
            entityId = o.opt("entity_id")?.toString().orEmpty(),
            title = o.optString("title", "Untitled").trim(),
            fileType = data.optInt("file_type", 0),
            vdcId = data.opt("vdc_id")?.takeIf { it != JSONObject.NULL }?.toString().orEmpty(),
            thumbnail = data.optString("thumbnail").takeIf { it.startsWith("http") }.orEmpty(),
            durationSeconds = data.opt("duration")?.toString()?.toDoubleOrNull()?.toInt() ?: 0,
          )
        )
      }
    }
    val custom = runCatching { customContent(courseId, folderId) }.getOrDefault(emptyList())
    return (items + custom).distinctBy { it.entityId }.filter { it.entityId.isNotBlank() }
  }

  private suspend fun customContent(courseId: String, folderId: String): List<ContentItem> {
    val root = request("GET", "/api/courses/custom?course=${enc(courseId)}&parent=${enc(folderId)}&_t=${System.currentTimeMillis()}")
    val arr = root.optJSONArray("lessons") ?: return emptyList()
    return buildList {
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id").trim()
        if (id.isBlank()) continue
        val folder = o.optString("kind") == "folder"
        val url = o.optString("contentUrl").ifBlank { o.optString("pdfUrl") }
          .ifBlank { o.optString("videoUrl") }.ifBlank { o.optString("fallbackUrl") }
        add(
          ContentItem(
            type = if (folder) "folder" else "file",
            courseId = courseId,
            parentId = folderId,
            entityId = id,
            title = o.optString("title", "Untitled").trim(),
            fileType = if (o.optString("contentType") == "pdf" || o.optInt("fileType") == 1 || url.endsWith(".pdf", true)) 1 else 2,
            customUrl = url,
            isLive = o.optBoolean("isLive"),
          )
        )
      }
    }
  }

  suspend fun openMedia(item: ContentItem, session: Session): MediaResult {
    if (item.customUrl.isNotBlank()) {
      return MediaResult(item.customUrl, if (item.isPdf) 1 else 2, item.title)
    }
    val key = mintPlaybackKey()
    val q = "/api/media/play?course_id=${enc(item.courseId)}&content_id=${enc(item.entityId)}" +
      "&key=${enc(key.first)}&device_id=${enc(key.second)}&vdc_id=${enc(item.vdcId)}" +
      "&title=${enc(item.title)}&_t=${System.currentTimeMillis()}"
    val root = request("GET", q, headers = auth(session))
    val data = root.optJSONObject("decryptedData") ?: root
    val url = data.optString("file_url").trim()
    if (url.isBlank()) throw ApiException(root.optString("error", "No media link returned"))
    val downloads = mutableListOf<DownloadLink>()
    val raw = data.opt("download_urls")
    val arr = when (raw) {
      is JSONArray -> raw
      is String -> runCatching { JSONArray(raw) }.getOrNull()
      else -> null
    }
    arr?.let {
      for (i in 0 until it.length()) {
        val o = it.optJSONObject(i) ?: continue
        val u = o.optString("url")
        if (u.startsWith("http")) downloads.add(DownloadLink(o.opt("title")?.toString()?.replace("p", "") ?: "HD", u))
      }
    }
    return MediaResult(url, data.optInt("file_type", if (item.isPdf) 1 else 2), data.optString("title", item.title), downloads)
  }

  private suspend fun mintPlaybackKey(): Pair<String, String> {
    val cfg = config()
    val token = smexToken ?: signInAnonymously(cfg.smexKey).also { smexToken = it }
    val key = "SB-${seg()}-${seg()}"
    val device = "dev_${seg()}${seg()}"
    val now = System.currentTimeMillis()
    val fields = JSONObject().apply {
      put("fields", JSONObject().apply {
        put("createdAt", JSONObject().put("integerValue", now.toString()))
        put("expiresAt", JSONObject().put("integerValue", (now + 172_800_000L).toString()))
        put("status", JSONObject().put("stringValue", "active"))
        put("maxDevices", JSONObject().put("integerValue", "1"))
        put("registeredDevices", JSONObject().put("arrayValue", JSONObject().put("values", JSONArray().put(JSONObject().put("stringValue", device)))))
      })
    }
    val url = "https://firestore.googleapis.com/v1/projects/${cfg.smexProject}/databases/(default)/documents/valid_keys?documentId=${enc(key)}"
    suspend fun write(t: String) = request("POST", url, fields, mapOf("Authorization" to "Bearer $t"), absolute = true)
    try {
      write(token)
    } catch (e: ApiException) {
      if (e.status == 401 || e.status == 403) {
        val fresh = signInAnonymously(cfg.smexKey)
        smexToken = fresh
        write(fresh)
      } else throw e
    }
    return key to device
  }

  private suspend fun signInAnonymously(apiKey: String): String {
    val resp = request(
      "POST", "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=${enc(apiKey)}",
      JSONObject().put("returnSecureToken", true), absolute = true,
    )
    return resp.optString("idToken")
  }

  suspend fun turn(): List<IceServer> {
    val root = runCatching { request("GET", "/api/calls/turn") }.getOrNull() ?: return emptyList()
    val arr = root.optJSONArray("iceServers") ?: return emptyList()
    return buildList {
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val urls = mutableListOf<String>()
        when (val raw = o.opt("urls")) {
          is JSONArray -> for (j in 0 until raw.length()) urls.add(raw.optString(j))
          is String -> urls.add(raw)
        }
        if (urls.isNotEmpty()) add(IceServer(urls, o.optString("username"), o.optString("credential")))
      }
    }
  }

  suspend fun registerDevice(token: String, session: Session, deviceId: String) {
    request(
      "POST", "/api/devices/register",
      JSONObject().put("action", "register").put("token", token).put("deviceId", deviceId).put("appVersion", VERSION),
      auth(session),
    )
  }

  suspend fun notifications(session: Session): List<NotificationItem> {
    val root = request("GET", "/api/notifications", headers = auth(session))
    val arr = root.optJSONArray("notifications") ?: return emptyList()
    return buildList {
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        add(
          NotificationItem(
            id = o.optString("id"), title = o.optString("title"), body = o.optString("body"),
            kind = o.optString("kind", "general"), route = o.optString("route"), image = o.optString("image"),
            at = o.optLong("at"), read = o.optBoolean("read"), superNotification = o.optBoolean("super"),
          )
        )
      }
    }
  }

  suspend fun markNotificationsRead(session: Session, id: String? = null) {
    val body = if (id.isNullOrBlank()) JSONObject().put("all", true) else JSONObject().put("id", id)
    request("POST", "/api/notifications", body, auth(session))
  }

  suspend fun securityEvent(session: Session, type: String, detail: String = ""): JSONObject {
    return request("POST", "/api/security/event", JSONObject().put("type", type).put("detail", detail).put("appVersion", VERSION), auth(session))
  }

  suspend fun appeal(session: Session, message: String) {
    request("POST", "/api/security/appeal", JSONObject().put("message", message), auth(session))
  }

  suspend fun design(): DesignCatalog {
    val root = request("GET", "/api/app/design")
    val themes = mutableListOf<ThemeSpec>()
    root.optJSONArray("themes")?.let { arr ->
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id").trim()
        if (id.isBlank()) continue
        themes.add(
          ThemeSpec(
            id = id, name = o.optString("name", id), dark = o.optBoolean("dark", true),
            bg = color(o.opt("bg"), 0xFF000000), surface = color(o.opt("surface"), 0xFF0B0B0F),
            card = color(o.opt("card"), 0xFF14141B), accent = color(o.opt("accent"), 0xFFFFFFFF),
            accent2 = color(o.opt("accent2"), 0xFF7C8CFF), text = color(o.opt("text"), 0xFFFFFFFF),
            muted = color(o.opt("muted"), 0xFF9AA0AE), premium = o.optBoolean("premium"),
          )
        )
      }
    }
    val effects = mutableListOf<NameEffect>()
    root.optJSONArray("effects")?.let { arr ->
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id").trim()
        if (id.isBlank()) continue
        val colors = mutableListOf<Long>()
        listOf("startColor", "highlightColor", "endColor").forEach { k ->
          val v = o.optString(k)
          if (v.isNotBlank()) colors.add(color(v, 0xFFFFFFFF))
        }
        effects.add(NameEffect(id, o.optString("name", id), colors.ifEmpty { listOf(0xFFFFFFFF, 0xFF7C8CFF) }, o.optString("animation", "shimmer")))
      }
    }
    val icons = mutableListOf<IconPack>()
    root.optJSONArray("icons")?.let { arr ->
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id").trim()
        if (id.isBlank()) continue
        icons.add(IconPack(id, o.optString("name", id), o.optString("component"), o.optBoolean("premium")))
      }
    }
    val p = root.optJSONObject("policy") ?: JSONObject()
    return DesignCatalog(
      themes = themes, effects = effects, icons = icons,
      policy = Policy(
        maxStrikes = p.optInt("maxStrikes", 3),
        screenshotStrike = p.optBoolean("screenshotStrike", true),
        usbGraceSeconds = p.optInt("usbGraceSeconds", 60),
        allowAppeal = p.optBoolean("allowAppeal", true),
      ),
      version = root.optLong("updatedAt"),
    )
  }

  suspend fun screens(): List<FreeScreen> {
    val root = runCatching { request("GET", "/api/app/screens") }.getOrNull() ?: return emptyList()
    val arr = root.optJSONArray("screens") ?: return emptyList()
    return buildList {
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val title = o.optString("title").trim()
        if (title.isBlank()) continue
        fun list(key: String): List<String> {
          val a = o.optJSONArray(key) ?: return emptyList()
          return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        }
        add(
          FreeScreen(
            id = o.optString("id", title), title = title, subtitle = o.optString("subtitle"),
            body = o.optString("body"), emoji = o.optString("emoji"),
            badges = list("badges") + listOfNotNull(o.optString("badge").takeIf { it.isNotBlank() }),
            bullets = list("bullets"), ctaLabel = o.optString("ctaLabel"), ctaUrl = o.optString("ctaUrl"),
          )
        )
      }
    }
  }

  suspend fun request(
    method: String,
    path: String,
    body: JSONObject? = null,
    headers: Map<String, String> = emptyMap(),
    base: String = BASE,
    absolute: Boolean = false,
  ): JSONObject = withContext(Dispatchers.IO) {
    val url = if (absolute || path.startsWith("http")) path else base + path
    val builder = Request.Builder().url(url)
      .addHeader("X-SK-App-Key", APP_KEY)
      .addHeader("X-SK-App-Version", VERSION)
      .addHeader("User-Agent", "StudiKitEZ/$VERSION (Android)")
      .addHeader("Accept", "application/json")
    headers.forEach { (k, v) -> builder.addHeader(k, v) }
    when (method.uppercase()) {
      "GET" -> builder.get()
      "DELETE" -> builder.delete()
      else -> builder.method(method.uppercase(), (body?.toString() ?: "{}").toRequestBody(JSON))
    }
    client.newCall(builder.build()).execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      val json = runCatching { if (text.isBlank()) JSONObject() else JSONObject(text) }.getOrNull()
      if (!resp.isSuccessful) {
        val msg = json?.optString("error")?.ifBlank { json.optString("message") }?.ifBlank { json.optString("reason") }
        throw ApiException(msg?.takeIf { it.isNotBlank() } ?: "HTTP ${resp.code}", resp.code)
      }
      json ?: JSONObject()
    }
  }

  private fun color(raw: Any?, fallback: Long): Long {
    return when (raw) {
      is Number -> raw.toLong().let { if (it < 0) it else it or 0xFF000000 }
      is String -> runCatching {
        val s = raw.trim()
        if (s.startsWith("#")) {
          val hex = s.removePrefix("#")
          when (hex.length) {
            6 -> 0xFF000000 or hex.toLong(16)
            8 -> hex.toLong(16)
            else -> fallback
          }
        } else s.toLong()
      }.getOrDefault(fallback)
      else -> fallback
    }
  }

  private fun seg(): String = (1..2).map { ('A'..'Z').random() + ('0'..'9').random().toString() }.joinToString("").take(8)
  private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
