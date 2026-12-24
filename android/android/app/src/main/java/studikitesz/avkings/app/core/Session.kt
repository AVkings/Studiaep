package studikitesz.avkings.app.core

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject
import java.security.SecureRandom

/**
 * A signed-in learner. [token] is the backend HMAC session sent as x-sk-session.
 */
data class Session(
    val uid: String,
    val provider: String,
    val token: String,
    val name: String = "",
    val email: String = "",
    val mobile: String = "",
    val photo: String = "",
) {
    val displayName: String
        get() = name.ifBlank {
            email.substringBefore('@').ifBlank { mobile.ifBlank { "Learner" } }
        }

    fun toJson(): JSONObject = JSONObject()
        .put("uid", uid)
        .put("provider", provider)
        .put("sessionToken", token)
        .put("name", name)
        .put("email", email)
        .put("mobile", mobile)
        .put("photoUrl", photo)

    companion object {
        fun from(json: JSONObject): Session = Session(
            uid = json.optString("uid"),
            provider = json.optString("provider", "phone"),
            token = json.optString("sessionToken"),
            name = json.optString("name"),
            email = json.optString("email"),
            mobile = json.optString("mobile"),
            photo = json.optString("photoUrl"),
        )

        /** Reads the login response shapes the backend uses. */
        fun fromLogin(root: JSONObject, fallbackProvider: String = "google"): Session {
            val data = root.optJSONObject("data") ?: JSONObject()
            val user = root.optJSONObject("user") ?: data.optJSONObject("user") ?: JSONObject()
            val email = user.optString("email").ifBlank { root.optString("email") }
            val name = user.optString("displayName").ifBlank {
                user.optString("name").ifBlank {
                    root.optString("displayName").ifBlank { email.substringBefore('@') }
                }
            }
            return Session(
                uid = user.optString("uid").ifBlank { root.optString("uid") },
                provider = user.optString("provider")
                    .ifBlank { root.optString("provider", fallbackProvider) },
                token = root.optString("session").ifBlank {
                    root.optString("skSession").ifBlank { data.optString("session") }
                },
                name = name,
                email = email,
                mobile = user.optString("mobile").ifBlank { root.optString("mobile") },
                photo = user.optString("photoURL").ifBlank { root.optString("photoURL") },
            )
        }
    }
}

/**
 * Session and device identity live in EncryptedSharedPreferences so a dumped
 * data directory does not expose a 30-day session.
 */
class SessionStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val app = context.applicationContext
        try {
            val key = MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                app,
                "sk_secure",
                key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (t: Throwable) {
            app.getSharedPreferences("sk_fallback", Context.MODE_PRIVATE)
        }
    }

    fun read(): Session? {
        val raw = prefs.getString(KEY_SESSION, null) ?: return null
        return try {
            Session.from(JSONObject(raw)).takeIf { it.token.isNotBlank() && it.uid.isNotBlank() }
        } catch (t: Throwable) {
            prefs.edit().remove(KEY_SESSION).apply()
            null
        }
    }

    fun save(session: Session) {
        prefs.edit().putString(KEY_SESSION, session.toJson().toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_SESSION).remove(KEY_STATE).apply()
    }

    fun setPendingState(state: String) = prefs.edit().putString(KEY_STATE, state).apply()

    fun pendingState(): String = prefs.getString(KEY_STATE, "").orEmpty()

    fun clearPendingState() = prefs.edit().remove(KEY_STATE).apply()

    fun deviceId(): String {
        val saved = prefs.getString(KEY_DEVICE, null)
        if (!saved.isNullOrBlank()) return saved
        val random = SecureRandom()
        val id = buildString {
            append("dev_")
            repeat(24) { append("0123456789abcdef"[random.nextInt(16)]) }
        }
        prefs.edit().putString(KEY_DEVICE, id).apply()
        return id
    }

    private companion object {
        const val KEY_SESSION = "session"
        const val KEY_STATE = "pending_google_state"
        const val KEY_DEVICE = "device_id"
    }
}
