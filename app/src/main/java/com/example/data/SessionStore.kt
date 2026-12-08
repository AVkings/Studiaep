package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Context.skDataStore: DataStore<Preferences> by preferencesDataStore(name = "studikitez_prefs")

class SessionStore(private val context: Context) {

  private object Keys {
    val UID = stringPreferencesKey("uid")
    val PROVIDER = stringPreferencesKey("provider")
    val DISPLAY_NAME = stringPreferencesKey("display_name")
    val EMAIL = stringPreferencesKey("email")
    val MOBILE = stringPreferencesKey("mobile")
    val PHOTO_URL = stringPreferencesKey("photo_url")
    val SESSION_TOKEN = stringPreferencesKey("sk_session")
    val ID_TOKEN = stringPreferencesKey("id_token")
    val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
    val DEVICE_ID = stringPreferencesKey("device_id")
    val PENDING_AUTH_STATE = stringPreferencesKey("pending_auth_state")
    val ONBOARDING_JSON = stringPreferencesKey("onboarding_json")
    val ONBOARDED_UID = stringPreferencesKey("onboarded_uid")
    val MAIN_BATCH = stringPreferencesKey("main_batch")
    val ENROLLED_IDS = stringPreferencesKey("enrolled_ids")
    val ACTIVITY_JSON = stringPreferencesKey("activity_json")
    val DARK_MODE = booleanPreferencesKey("dark_mode")
    val FOCUS_COMPLETED_TODAY = longPreferencesKey("focus_completed_today")
    val FOCUS_DAY = stringPreferencesKey("focus_day")
    val TG_DISMISSED_AT = longPreferencesKey("tg_dismissed_at")
    val NOTIFIED_IDS = stringPreferencesKey("notified_ids")
    val THEME_STYLE = stringPreferencesKey("theme_style")
    val THEME_ACCENT = stringPreferencesKey("theme_accent")
    val APP_ICON = stringPreferencesKey("app_icon")
    val BRAND_LOGO = stringPreferencesKey("brand_logo_url")
    val BRAND_LOGO_NAME = stringPreferencesKey("brand_logo_name")
  }

  val sessionFlow: Flow<UserSession> = context.skDataStore.data.map { prefs ->
    UserSession(
      uid = prefs[Keys.UID].orEmpty(),
      provider = prefs[Keys.PROVIDER].orEmpty(),
      displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
      email = prefs[Keys.EMAIL].orEmpty(),
      mobile = prefs[Keys.MOBILE].orEmpty(),
      photoUrl = prefs[Keys.PHOTO_URL].orEmpty(),
      sessionToken = prefs[Keys.SESSION_TOKEN].orEmpty(),
      idToken = prefs[Keys.ID_TOKEN].orEmpty(),
      refreshToken = prefs[Keys.REFRESH_TOKEN].orEmpty(),
    )
  }

  val darkModeFlow: Flow<Boolean> = context.skDataStore.data.map { it[Keys.DARK_MODE] ?: false }

  val themeStyleFlow: Flow<String> = context.skDataStore.data.map { it[Keys.THEME_STYLE].orEmpty() }

  val themeAccentFlow: Flow<String> = context.skDataStore.data.map { it[Keys.THEME_ACCENT].orEmpty() }

  val appIconFlow: Flow<String> = context.skDataStore.data.map { it[Keys.APP_ICON].orEmpty() }

  val brandLogoFlow: Flow<String> = context.skDataStore.data.map { it[Keys.BRAND_LOGO].orEmpty() }

  val brandLogoNameFlow: Flow<String> = context.skDataStore.data.map { it[Keys.BRAND_LOGO_NAME].orEmpty() }

  val mainBatchFlow: Flow<String> = context.skDataStore.data.map { it[Keys.MAIN_BATCH].orEmpty() }

  val enrolledIdsFlow: Flow<List<String>> = context.skDataStore.data.map { prefs ->
    parseStringArray(prefs[Keys.ENROLLED_IDS])
  }

  val activityFlow: Flow<Map<String, Int>> = context.skDataStore.data.map { prefs ->
    parseActivityMap(prefs[Keys.ACTIVITY_JSON])
  }

  val focusSessionsTodayFlow: Flow<Int> = context.skDataStore.data.map { prefs ->
    val today = todayKey()
    if (prefs[Keys.FOCUS_DAY] == today) (prefs[Keys.FOCUS_COMPLETED_TODAY] ?: 0L).toInt() else 0
  }

  suspend fun getSession(): UserSession = sessionFlow.first()

  suspend fun saveSession(session: UserSession) {
    context.skDataStore.edit { prefs ->
      prefs[Keys.UID] = session.uid
      prefs[Keys.PROVIDER] = session.provider
      prefs[Keys.DISPLAY_NAME] = session.displayName
      prefs[Keys.EMAIL] = session.email
      prefs[Keys.MOBILE] = session.mobile
      prefs[Keys.PHOTO_URL] = session.photoUrl
      prefs[Keys.SESSION_TOKEN] = session.sessionToken
      prefs[Keys.ID_TOKEN] = session.idToken
      prefs[Keys.REFRESH_TOKEN] = session.refreshToken
    }
  }

  suspend fun clearSession() {
    context.skDataStore.edit { prefs ->
      prefs.remove(Keys.UID)
      prefs.remove(Keys.PROVIDER)
      prefs.remove(Keys.DISPLAY_NAME)
      prefs.remove(Keys.EMAIL)
      prefs.remove(Keys.MOBILE)
      prefs.remove(Keys.PHOTO_URL)
      prefs.remove(Keys.SESSION_TOKEN)
      prefs.remove(Keys.ID_TOKEN)
      prefs.remove(Keys.REFRESH_TOKEN)
      prefs.remove(Keys.PENDING_AUTH_STATE)
      prefs.remove(Keys.ONBOARDED_UID)
      prefs.remove(Keys.ONBOARDING_JSON)
    }
  }

  suspend fun getOrCreateDeviceId(): String {
    val existing = context.skDataStore.data.first()[Keys.DEVICE_ID]
    if (!existing.isNullOrBlank()) return existing
    val created = UUID.randomUUID().toString()
    context.skDataStore.edit { it[Keys.DEVICE_ID] = created }
    return created
  }

  suspend fun saveDeviceId(id: String) {
    if (id.isBlank()) return
    context.skDataStore.edit { it[Keys.DEVICE_ID] = id }
  }

  suspend fun setPendingAuthState(state: String) {
    context.skDataStore.edit { it[Keys.PENDING_AUTH_STATE] = state }
  }

  suspend fun getPendingAuthState(): String {
    return context.skDataStore.data.first()[Keys.PENDING_AUTH_STATE].orEmpty()
  }

  suspend fun saveOnboardingCache(uid: String, onboarding: OnboardingState) {
    val json = JSONObject().apply {
      put("done", onboarding.done)
      put("batches", JSONArray(onboarding.batches))
      put("mainBatch", onboarding.mainBatch)
      put("goal", onboarding.goal)
      put("dailyMinutes", onboarding.dailyMinutes)
      put("reminders", onboarding.reminders)
      put("level", onboarding.level)
      put("contactMobile", onboarding.contactMobile)
      put("updatedAt", onboarding.updatedAt)
    }
    context.skDataStore.edit { prefs ->
      prefs[Keys.ONBOARDED_UID] = uid
      prefs[Keys.ONBOARDING_JSON] = json.toString()
      prefs[Keys.ENROLLED_IDS] = JSONArray(onboarding.batches).toString()
      if (onboarding.mainBatch.isNotBlank()) {
        prefs[Keys.MAIN_BATCH] = onboarding.mainBatch
      } else if (onboarding.batches.isNotEmpty() && prefs[Keys.MAIN_BATCH].isNullOrBlank()) {
        prefs[Keys.MAIN_BATCH] = onboarding.batches.first()
      }
    }
  }

  suspend fun getCachedOnboarding(uid: String): OnboardingState? {
    val prefs = context.skDataStore.data.first()
    if (prefs[Keys.ONBOARDED_UID] != uid) return null
    val raw = prefs[Keys.ONBOARDING_JSON] ?: return null
    return runCatching {
      val obj = JSONObject(raw)
      val arr = obj.optJSONArray("batches") ?: JSONArray()
      val batches = buildList {
        for (i in 0 until arr.length()) {
          val id = arr.optString(i)
          if (id.isNotBlank()) add(id)
        }
      }
      OnboardingState(
        done = obj.optBoolean("done", false),
        batches = batches,
        mainBatch = obj.optString("mainBatch"),
        goal = obj.optString("goal", "board"),
        dailyMinutes = obj.optInt("dailyMinutes", 30),
        reminders = obj.optBoolean("reminders", true),
        level = obj.optString("level", "beginner"),
        contactMobile = obj.optString("contactMobile"),
        updatedAt = obj.optLong("updatedAt", 0L),
      )
    }.getOrNull()
  }

  suspend fun setMainBatch(batchId: String) {
    context.skDataStore.edit { it[Keys.MAIN_BATCH] = batchId }
  }

  suspend fun toggleEnrolledBatch(batchId: String): List<String> {
    var updated = emptyList<String>()
    context.skDataStore.edit { prefs ->
      val current = parseStringArray(prefs[Keys.ENROLLED_IDS]).toMutableList()
      if (current.contains(batchId)) current.remove(batchId) else current.add(batchId)
      updated = current
      prefs[Keys.ENROLLED_IDS] = JSONArray(current).toString()
    }
    return updated
  }

  suspend fun setEnrolledBatches(batchIds: List<String>) {
    context.skDataStore.edit { prefs ->
      prefs[Keys.ENROLLED_IDS] = JSONArray(batchIds.distinct()).toString()
    }
  }

  suspend fun recordActivity(points: Int) {
    val today = todayKey()
    context.skDataStore.edit { prefs ->
      val current = parseActivityMap(prefs[Keys.ACTIVITY_JSON]).toMutableMap()
      val next = ((current[today] ?: 0) + points).coerceAtMost(999)
      current[today] = next
      val obj = JSONObject()
      current.entries.sortedByDescending { it.key }.take(140).forEach { (k, v) ->
        obj.put(k, v)
      }
      prefs[Keys.ACTIVITY_JSON] = obj.toString()
    }
  }

  suspend fun mergeActivityFromServer(serverActivity: Map<String, Int>) {
    if (serverActivity.isEmpty()) return
    context.skDataStore.edit { prefs ->
      val current = parseActivityMap(prefs[Keys.ACTIVITY_JSON]).toMutableMap()
      serverActivity.forEach { (day, count) ->
        current[day] = maxOf(current[day] ?: 0, count)
      }
      val obj = JSONObject()
      current.entries.sortedByDescending { it.key }.take(140).forEach { (k, v) ->
        obj.put(k, v)
      }
      prefs[Keys.ACTIVITY_JSON] = obj.toString()
    }
  }

  suspend fun incrementFocusToday() {
    val today = todayKey()
    context.skDataStore.edit { prefs ->
      val cur = if (prefs[Keys.FOCUS_DAY] == today) (prefs[Keys.FOCUS_COMPLETED_TODAY] ?: 0L) else 0L
      prefs[Keys.FOCUS_DAY] = today
      prefs[Keys.FOCUS_COMPLETED_TODAY] = cur + 1L
    }
  }

  suspend fun setDarkMode(enabled: Boolean) {
    context.skDataStore.edit { it[Keys.DARK_MODE] = enabled }
  }

  suspend fun setThemeStyle(id: String) {
    context.skDataStore.edit { it[Keys.THEME_STYLE] = id }
  }

  suspend fun setThemeAccent(id: String) {
    context.skDataStore.edit { it[Keys.THEME_ACCENT] = id }
  }

  suspend fun setAppIcon(id: String) {
    context.skDataStore.edit { it[Keys.APP_ICON] = id }
  }

  suspend fun setBrandLogo(url: String, name: String) {
    context.skDataStore.edit {
      it[Keys.BRAND_LOGO] = url
      it[Keys.BRAND_LOGO_NAME] = name
    }
  }

  suspend fun getTelegramDismissedAt(): Long {
    return context.skDataStore.data.first()[Keys.TG_DISMISSED_AT] ?: 0L
  }

  suspend fun snoozeTelegramPrompt() {
    context.skDataStore.edit { it[Keys.TG_DISMISSED_AT] = System.currentTimeMillis() }
  }

  suspend fun getNotifiedIds(): Set<String> {
    return parseStringArray(context.skDataStore.data.first()[Keys.NOTIFIED_IDS]).toSet()
  }

  suspend fun markNotifiedIds(ids: Collection<String>) {
    if (ids.isEmpty()) return
    context.skDataStore.edit { prefs ->
      val updated = (parseStringArray(prefs[Keys.NOTIFIED_IDS]) + ids).distinct().takeLast(80)
      prefs[Keys.NOTIFIED_IDS] = JSONArray(updated).toString()
    }
  }

  private fun parseStringArray(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val v = arr.optString(i)
          if (v.isNotBlank()) add(v)
        }
      }
    }.getOrDefault(emptyList())
  }

  private fun parseActivityMap(raw: String?): Map<String, Int> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
      val obj = JSONObject(raw)
      val out = linkedMapOf<String, Int>()
      val keys = obj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = obj.optInt(k, 0)
        if (v > 0) out[k] = v
      }
      out
    }.getOrDefault(emptyMap())
  }

  companion object {
    fun todayKey(date: Date = Date()): String =
      SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
  }
}
