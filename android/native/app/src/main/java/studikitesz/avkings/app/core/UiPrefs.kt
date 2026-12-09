package studikitesz.avkings.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One theme in the catalog. All of them are monochrome on purpose. */
data class ThemeChoice(
    val id: String,
    val label: String,
    val dark: Boolean,
    val background: Long,
    val surface: Long,
    val divider: Long,
    val ink: Long,
)

object Themes {
    val all = listOf(
        ThemeChoice("paper", "Paper", false, 0xFFFFFFFF, 0xFFF5F5F5, 0xFFE5E5E5, 0xFF000000),
        ThemeChoice("snow", "Snow", false, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFEDEDED, 0xFF111111),
        ThemeChoice("offwhite", "Off white", false, 0xFFFAFAF8, 0xFFF2F2EF, 0xFFE4E4DF, 0xFF121212),
        ThemeChoice("warmgrey", "Warm grey", false, 0xFFF6F4F1, 0xFFEDE9E4, 0xFFDDD7CF, 0xFF1A1714),
        ThemeChoice("coolgrey", "Cool grey", false, 0xFFF4F6F8, 0xFFEAEDF1, 0xFFD8DDE3, 0xFF141A20),
        ThemeChoice("ink", "Ink", true, 0xFF000000, 0xFF111111, 0xFF222222, 0xFFFFFFFF),
        ThemeChoice("charcoal", "Charcoal", true, 0xFF121212, 0xFF1C1C1C, 0xFF2A2A2A, 0xFFF2F2F2),
        ThemeChoice("graphite", "Graphite", true, 0xFF1A1A1A, 0xFF242424, 0xFF333333, 0xFFEDEDED),
        ThemeChoice("noir", "Noir", true, 0xFF0A0A0A, 0xFF141414, 0xFF242424, 0xFFFFFFFF),
        ThemeChoice("contrast", "Contrast", false, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000, 0xFF000000),
        ThemeChoice("contrastdark", "Contrast dark", true, 0xFF000000, 0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF),
        ThemeChoice("minimal", "Minimal", false, 0xFFFFFFFF, 0xFFFAFAFA, 0xFFF0F0F0, 0xFF000000),
        ThemeChoice("midnight", "Midnight", true, 0xFF05070A, 0xFF0E1218, 0xFF1B222B, 0xFFF5F7FA),
    )

    fun byId(id: String): ThemeChoice = all.firstOrNull { it.id == id } ?: all.first()
}

/**
 * Small synchronous preference store. Values are read on the UI thread, so a
 * StateFlow keeps every screen in sync after a change.
 */
class UiPrefs(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("sk_ui", Context.MODE_PRIVATE)

    private val _themeId = MutableStateFlow(prefs.getString(KEY_THEME, "ink") ?: "ink")
    val themeId: StateFlow<String> = _themeId

    private val _premiumPack = MutableStateFlow(prefs.getString(KEY_PACK, "") ?: "")
    val premiumPack: StateFlow<String> = _premiumPack

    private val _onboardingDone = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDING, false))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone

    private val _usbFlag = MutableStateFlow(prefs.getBoolean(KEY_USB, false))
    val usbFlag: StateFlow<Boolean> = _usbFlag

    fun setUsbFlag(flag: Boolean) {
        if (prefs.getBoolean(KEY_USB, false) == flag) return
        prefs.edit().putBoolean(KEY_USB, flag).apply()
        _usbFlag.value = flag
    }

    fun setTheme(id: String) {
        prefs.edit().putString(KEY_THEME, id).apply()
        _themeId.value = id
    }

    fun setPremiumPack(id: String) {
        prefs.edit().putString(KEY_PACK, id).apply()
        _premiumPack.value = id
    }

    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING, done).apply()
        _onboardingDone.value = done
    }

    fun resumeAt(contentId: String): Long = prefs.getLong("resume_$contentId", 0L)

    fun saveResume(contentId: String, positionMs: Long) {
        prefs.edit().putLong("resume_$contentId", positionMs).apply()
    }

    // ------------------------------------------------------- tour and nudges

    fun tourSeen(version: Int): Boolean = prefs.getInt(KEY_TOUR, 0) >= version

    fun markTourSeen(version: Int) {
        prefs.edit().putInt(KEY_TOUR, version).apply()
    }

    fun telegramAsked(): Boolean = prefs.getBoolean(KEY_TELEGRAM, false)

    fun markTelegramAsked() {
        prefs.edit().putBoolean(KEY_TELEGRAM, true).apply()
    }

    // ------------------------------------------------------- activity track

    /** Records today as an active day and adds study minutes. */
    fun markActive(minutes: Int = 0) {
        val today = dayKey()
        val days = activityDays().toMutableSet()
        days.add(today)
        val ordered = days.sorted().takeLast(60)
        prefs.edit()
            .putStringSet(KEY_ACTIVE_DAYS, ordered.toSet())
            .putLong("minutes_$today", prefs.getLong("minutes_$today", 0L) + minutes)
            .apply()
    }

    fun activityDays(): Set<String> = prefs.getStringSet(KEY_ACTIVE_DAYS, emptySet()).orEmpty()

    fun minutesOn(day: String): Long = prefs.getLong("minutes_$day", 0L)

    fun dayKey(offsetDays: Int = 0): String {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, offsetDays)
        return "%04d-%02d-%02d".format(
            cal.get(java.util.Calendar.YEAR),
            cal.get(java.util.Calendar.MONTH) + 1,
            cal.get(java.util.Calendar.DAY_OF_MONTH),
        )
    }

    // ------------------------------------------------------------ widget cache

    fun saveWidgetSnapshot(name: String, xp: Int, streak: Int) {
        prefs.edit()
            .putString(KEY_WIDGET_NAME, name)
            .putInt(KEY_WIDGET_XP, xp)
            .putInt(KEY_WIDGET_STREAK, streak)
            .apply()
    }

    fun widgetSnapshot(): Triple<String, Int, Int> = Triple(
        prefs.getString(KEY_WIDGET_NAME, "Learner").orEmpty(),
        prefs.getInt(KEY_WIDGET_XP, 0),
        prefs.getInt(KEY_WIDGET_STREAK, 0),
    )

    private companion object {
        const val KEY_THEME = "theme_id"
        const val KEY_PACK = "premium_pack"
        const val KEY_ONBOARDING = "onboarding_done"
        const val KEY_USB = "usb_debug_on"
        const val KEY_TOUR = "tour_version"
        const val KEY_TELEGRAM = "telegram_asked"
        const val KEY_ACTIVE_DAYS = "active_days"
        const val KEY_WIDGET_NAME = "widget_name"
        const val KEY_WIDGET_XP = "widget_xp"
        const val KEY_WIDGET_STREAK = "widget_streak"
    }
}
