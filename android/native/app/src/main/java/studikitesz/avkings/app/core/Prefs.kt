package studikitesz.avkings.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** Small preferences store for theme, the PW session and the FCM token. */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("mono_prefs", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(sp.getString("theme", "system") ?: "system")
    val theme = _theme

    fun setTheme(value: String) {
        sp.edit().putString("theme", value).apply()
        _theme.value = value
    }

    var pwSession: String
        get() = sp.getString("pw_session", "").orEmpty()
        set(value) {
            sp.edit().putString("pw_session", value).apply()
        }

    var fcmToken: String
        get() = sp.getString("fcm_token", "").orEmpty()
        set(value) {
            sp.edit().putString("fcm_token", value).apply()
        }

    // Last lesson opened on this device, used by the Home hero card.
    val lastLessonTitle: String
        get() = sp.getString("last_lesson_title", "").orEmpty()
    val lastLessonSub: String
        get() = sp.getString("last_lesson_sub", "").orEmpty()
    val lastLessonAt: Long
        get() = sp.getLong("last_lesson_at", 0L)

    // USB-debugging strike is reported at most once per 12 hours per user.
    fun shouldReportUsb(uid: String): Boolean {
        if (uid.isBlank()) return false
        val lastUid = sp.getString("usb_uid", "").orEmpty()
        val lastAt = sp.getLong("usb_at", 0L)
        if (lastUid == uid && System.currentTimeMillis() - lastAt < 12 * 3600 * 1000L) return false
        sp.edit().putString("usb_uid", uid).putLong("usb_at", System.currentTimeMillis()).apply()
        return true
    }

    fun setLastLesson(title: String, sub: String) {
        sp.edit()
            .putString("last_lesson_title", title)
            .putString("last_lesson_sub", sub)
            .putLong("last_lesson_at", System.currentTimeMillis())
            .apply()
    }
}
