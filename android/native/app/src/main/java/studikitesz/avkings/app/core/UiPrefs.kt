package studikitesz.avkings.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import studikitesz.avkings.app.model.AiNote
import studikitesz.avkings.app.model.StudyTask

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

    fun byId(id: String, extra: List<ThemeChoice> = emptyList()): ThemeChoice =
        (all + extra).firstOrNull { it.id == id } ?: all.first()

    fun merged(extra: List<ThemeChoice>): List<ThemeChoice> {
        val byId = LinkedHashMap<String, ThemeChoice>()
        all.forEach { byId[it.id] = it }
        extra.forEach { byId[it.id] = it }
        return byId.values.toList()
    }

    /** Parses the admin-published themes array from GET /api/app/design. */
    fun fromServer(root: JSONObject): List<ThemeChoice> {
        val array = root.optJSONArray("themes") ?: return emptyList()
        fun color(v: Any?, fallback: Long): Long = when (v) {
            is Number -> v.toLong()
            is String -> runCatching {
                android.graphics.Color.parseColor(v).toLong() and 0xFFFFFFFF
            }.getOrDefault(fallback)
            else -> fallback
        }
        val out = mutableListOf<ThemeChoice>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id").trim()
            if (id.isBlank()) continue
            val ink = color(item.opt("ink"), 0xFF000000)
            out.add(
                ThemeChoice(
                    id = id,
                    label = item.optString("label").ifBlank { item.optString("name") }.ifBlank { id },
                    dark = item.optBoolean("dark", false),
                    background = color(item.opt("background"), 0xFFFFFFFF),
                    surface = color(item.opt("surface"), 0xFFF5F5F5),
                    divider = color(item.opt("divider"), 0xFFE5E5E5),
                    ink = ink,
                ),
            )
        }
        return out
    }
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

    // USB-debugging warning is disabled (see PushWork): never resurrect a
    // stale stored flag on cold start.
    private val _usbFlag = MutableStateFlow(false)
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

    // Admin-published themes (GET /api/app/design), cached for offline use.
    private val _serverThemes = MutableStateFlow(parseServerThemes(prefs.getString(KEY_SERVER_THEMES, "") ?: ""))
    val serverThemes: StateFlow<List<ThemeChoice>> = _serverThemes

    fun setServerThemes(themes: List<ThemeChoice>) {
        if (themes.isEmpty()) return
        val array = JSONArray()
        themes.forEach { theme ->
            array.put(
                JSONObject()
                    .put("id", theme.id)
                    .put("label", theme.label)
                    .put("dark", theme.dark)
                    .put("background", theme.background)
                    .put("surface", theme.surface)
                    .put("divider", theme.divider)
                    .put("ink", theme.ink),
            )
        }
        prefs.edit().putString(KEY_SERVER_THEMES, array.toString()).apply()
        _serverThemes.value = themes
    }

    private fun parseServerThemes(raw: String): List<ThemeChoice> {
        if (raw.isBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<ThemeChoice>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id")
            if (id.isBlank()) continue
            out.add(
                ThemeChoice(
                    id = id,
                    label = item.optString("label", id),
                    dark = item.optBoolean("dark", false),
                    background = item.optLong("background", 0xFFFFFFFF),
                    surface = item.optLong("surface", 0xFFF5F5F5),
                    divider = item.optLong("divider", 0xFFE5E5E5),
                    ink = item.optLong("ink", 0xFF000000),
                ),
            )
        }
        return out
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

    // ------------------------------------------------------------ study tasks

    private val _tasks = MutableStateFlow(parseTasks(prefs.getString(KEY_TASKS, "") ?: ""))
    val tasks: StateFlow<List<StudyTask>> = _tasks

    fun addTask(title: String) {
        val clean = title.trim().take(120)
        if (clean.isBlank()) return
        val now = System.currentTimeMillis()
        persistTasks(_tasks.value + StudyTask(id = "task_$now", title = clean, createdAt = now))
    }

    fun toggleTask(id: String) {
        persistTasks(_tasks.value.map { if (it.id == id) it.copy(done = !it.done) else it })
    }

    fun deleteTask(id: String) {
        persistTasks(_tasks.value.filterNot { it.id == id })
    }

    private fun persistTasks(list: List<StudyTask>) {
        val array = JSONArray()
        list.forEach { task ->
            array.put(
                JSONObject()
                    .put("id", task.id)
                    .put("title", task.title)
                    .put("done", task.done)
                    .put("createdAt", task.createdAt),
            )
        }
        prefs.edit().putString(KEY_TASKS, array.toString()).apply()
        _tasks.value = list
    }

    private fun parseTasks(raw: String): List<StudyTask> {
        if (raw.isBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<StudyTask>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id")
            val title = item.optString("title")
            if (id.isBlank() || title.isBlank()) continue
            out.add(StudyTask(id, title, item.optBoolean("done", false), item.optLong("createdAt", 0L)))
        }
        return out
    }

    // ------------------------------------------------------------ AI notes

    private val _aiNotes = MutableStateFlow(parseAiNotes(prefs.getString(KEY_AI_NOTES, "") ?: ""))
    val aiNotes: StateFlow<List<AiNote>> = _aiNotes

    fun saveAiNote(title: String, body: String, mode: String) {
        val cleanTitle = title.trim().take(120).ifBlank { "AI notes" }
        val cleanBody = body.trim().take(20000)
        if (cleanBody.isBlank()) return
        val now = System.currentTimeMillis()
        persistAiNotes(
            listOf(AiNote(id = "ai_$now", title = cleanTitle, body = cleanBody, mode = mode, createdAt = now)) + _aiNotes.value
        )
    }

    fun deleteAiNote(id: String) {
        persistAiNotes(_aiNotes.value.filterNot { it.id == id })
    }

    private fun persistAiNotes(list: List<AiNote>) {
        val array = JSONArray()
        list.take(60).forEach { note ->
            array.put(
                JSONObject()
                    .put("id", note.id)
                    .put("title", note.title)
                    .put("body", note.body.take(20000))
                    .put("mode", note.mode)
                    .put("createdAt", note.createdAt),
            )
        }
        prefs.edit().putString(KEY_AI_NOTES, array.toString()).apply()
        _aiNotes.value = list.take(60)
    }

    private fun parseAiNotes(raw: String): List<AiNote> {
        if (raw.isBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<AiNote>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id")
            val body = item.optString("body")
            if (id.isBlank() || body.isBlank()) continue
            out.add(
                AiNote(
                    id = id,
                    title = item.optString("title", "AI notes"),
                    body = body,
                    mode = item.optString("mode", "notes"),
                    createdAt = item.optLong("createdAt", 0L),
                )
            )
        }
        return out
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

    /** Per-user last Telegram-nag timestamp; the popup repeats weekly. */
    fun telegramLastShown(uid: String): Long =
        prefs.getLong("tg_shown_$uid", 0L)

    fun markTelegramShown(uid: String) {
        if (uid.isBlank()) return
        prefs.edit().putLong("tg_shown_$uid", System.currentTimeMillis()).apply()
    }

    fun telegramNagDue(uid: String): Boolean {
        if (uid.isBlank()) return false
        val last = telegramLastShown(uid)
        return last == 0L || System.currentTimeMillis() - last > TELEGRAM_NAG_INTERVAL_MS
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
        const val TELEGRAM_NAG_INTERVAL_MS = 7L * 24 * 3600 * 1000
        const val KEY_THEME = "theme_id"
        const val KEY_SERVER_THEMES = "server_themes"
        const val KEY_TASKS = "study_tasks"
        const val KEY_AI_NOTES = "ai_notes"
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
