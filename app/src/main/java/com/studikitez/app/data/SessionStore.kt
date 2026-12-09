package com.studikitez.app.data

import android.content.Context
import android.provider.Settings
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "studikitez")

class SessionStore(private val context: Context) {
  private object K {
    val session = stringPreferencesKey("session")
    val theme = stringPreferencesKey("theme")
    val icon = stringPreferencesKey("icon_pack")
    val effect = stringPreferencesKey("name_effect")
    val onboardingShown = booleanPreferencesKey("onboarding_shown")
    val deviceId = stringPreferencesKey("device_id")
    val pendingState = stringPreferencesKey("pending_state")
    val bookmarks = stringPreferencesKey("bookmarks")
    val positions = stringPreferencesKey("positions")
    val fcmToken = stringPreferencesKey("fcm_token")
    val lastNotificationsRead = stringPreferencesKey("notifications_read_at")
  }

  val session: Flow<Session> = context.dataStore.data.map { p ->
    val raw = p[K.session] ?: return@map Session()
    runCatching {
      val j = JSONObject(raw)
      Session(
        uid = j.optString("uid"),
        provider = j.optString("provider", "phone"),
        name = j.optString("name"),
        email = j.optString("email"),
        mobile = j.optString("mobile"),
        photo = j.optString("photo"),
        skSession = j.optString("skSession"),
      )
    }.getOrDefault(Session())
  }

  suspend fun current(): Session = session.first()

  suspend fun saveSession(s: Session) {
    val json = JSONObject()
      .put("uid", s.uid).put("provider", s.provider).put("name", s.name)
      .put("email", s.email).put("mobile", s.mobile).put("photo", s.photo)
      .put("skSession", s.skSession)
    context.dataStore.edit { it[K.session] = json.toString() }
  }

  suspend fun clearSession() {
    context.dataStore.edit { it.remove(K.session); it.remove(K.pendingState) }
    runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().signOut() }
  }

  val themeId: Flow<String> = context.dataStore.data.map { it[K.theme] ?: "ink" }
  suspend fun setTheme(id: String) = context.dataStore.edit { it[K.theme] = id }

  val iconPack: Flow<String> = context.dataStore.data.map { it[K.icon] ?: "default" }
  suspend fun setIconPack(id: String) = context.dataStore.edit { it[K.icon] = id }

  val nameEffect: Flow<String> = context.dataStore.data.map { it[K.effect] ?: "none" }
  suspend fun setNameEffect(id: String) = context.dataStore.edit { it[K.effect] = id }

  val onboardingShown: Flow<Boolean> = context.dataStore.data.map { it[K.onboardingShown] == true }
  suspend fun setOnboardingShown(v: Boolean) = context.dataStore.edit { it[K.onboardingShown] = v }

  suspend fun deviceId(): String {
    val existing = context.dataStore.data.first()[K.deviceId]
    if (!existing.isNullOrBlank()) return existing
    val fresh = "dev_" + Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
      .orEmpty().ifBlank { UUID.randomUUID().toString().replace("-", "").take(16) }
    context.dataStore.edit { it[K.deviceId] = fresh }
    return fresh
  }

  suspend fun setPendingState(state: String) = context.dataStore.edit { it[K.pendingState] = state }
  suspend fun pendingState(): String = context.dataStore.data.first()[K.pendingState].orEmpty()

  val bookmarks: Flow<Map<String, List<Long>>> = context.dataStore.data.map { prefs ->
    runCatching {
      val root = JSONObject(prefs[K.bookmarks] ?: "{}")
      buildMap {
        root.keys().forEach { key ->
          val arr = root.optJSONArray(key) ?: return@forEach
          put(key, (0 until arr.length()).map { arr.optLong(it) }.filter { it > 0 })
        }
      }
    }.getOrDefault(emptyMap())
  }

  suspend fun addBookmark(key: String, seconds: Long) {
    val current = bookmarks.first().toMutableMap()
    val list = (current[key] ?: emptyList()).toMutableList()
    list.add(seconds)
    current[key] = list.distinct().sorted().takeLast(60)
    val root = JSONObject()
    current.forEach { (k, v) -> root.put(k, org.json.JSONArray(v)) }
    context.dataStore.edit { it[K.bookmarks] = root.toString() }
  }

  val positions: Flow<Map<String, Long>> = context.dataStore.data.map { prefs ->
    runCatching {
      val root = JSONObject(prefs[K.positions] ?: "{}")
      buildMap { root.keys().forEach { key -> put(key, root.optLong(key)) } }
    }.getOrDefault(emptyMap())
  }

  suspend fun savePosition(key: String, seconds: Long) {
    val current = positions.first().toMutableMap()
    current[key] = seconds
    val root = JSONObject()
    current.forEach { (k, v) -> root.put(k, v) }
    context.dataStore.edit { it[K.positions] = root.toString() }
  }

  val fcmToken: Flow<String> = context.dataStore.data.map { it[K.fcmToken].orEmpty() }
  suspend fun setFcmToken(token: String) = context.dataStore.edit { it[K.fcmToken] = token }
}
