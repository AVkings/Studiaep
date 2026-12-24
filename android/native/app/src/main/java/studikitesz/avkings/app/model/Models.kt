package studikitesz.avkings.app.model

import org.json.JSONArray
import org.json.JSONObject

fun JSONObject.obj(key: String): JSONObject = optJSONObject(key) ?: JSONObject()

fun JSONObject.arr(key: String): JSONArray = optJSONArray(key) ?: JSONArray()

fun JSONObject.str(key: String, fallback: String = ""): String {
    val value = optString(key)
    return if (value.isBlank() || value == "null") fallback else value
}

fun JSONObject.num(key: String): Int = optInt(key, 0)

data class User(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val mobile: String = "",
    val photo: String = "",
    val role: String = "user",
    val premium: Boolean = false,
    val banned: Boolean = false,
    val suspended: Boolean = false,
    val strikes: Int = 0,
    val onboardingDone: Boolean = false,
    val batches: List<String> = emptyList(),
    val mainBatch: String = "",
    val xp: Int = 0,
    val streak: Int = 0,
    val streakBest: Int = 0,
    val weekXp: Int = 0,
    val weeklyGoal: Int = 0,
    val badges: List<String> = emptyList(),
    val bio: String = "",
    val username: String = "",
    val nameColor: String = "",
    val profileFont: String = "default",
    val profileEffect: String = "none",
    val avatarFrame: String = "",
    val telegramVerified: Boolean = false,
    val appealStatus: String = "none",
    val appealedAt: Long = 0L,
) {
    val isAdmin: Boolean get() = role.equals("admin", true) || role.equals("owner", true)

    companion object {
        fun from(json: JSONObject): User {
            val gam = json.obj("gamification")
            val streakObj = gam.optJSONObject("streak")
            val onboarding = json.obj("onboarding")
            val badgesArray = gam.optJSONArray("badges") ?: JSONArray()
            val batchArray = onboarding.optJSONArray("batches") ?: json.optJSONArray("batches")

            val batches = mutableListOf<String>()
            if (batchArray != null) {
                for (i in 0 until batchArray.length()) {
                    val value = batchArray.opt(i)
                    val text = when (value) {
                        is Int -> value.toString()
                        is Long -> value.toString()
                        else -> value?.toString().orEmpty()
                    }
                    if (text.isNotBlank()) batches.add(text)
                }
            }

            val badges = mutableListOf<String>()
            for (i in 0 until badgesArray.length()) {
                badgesArray.optString(i).takeIf { it.isNotBlank() }?.let(badges::add)
            }

            return User(
                uid = json.str("uid"),
                name = json.str("displayName").ifBlank { json.str("name") },
                email = json.str("email"),
                mobile = json.str("mobile").ifBlank { json.str("contactMobile") },
                photo = json.str("photoURL"),
                role = json.str("role", "user").lowercase(),
                premium = json.optBoolean("premiumActive", false),
                banned = json.optBoolean("banned", false),
                suspended = json.optBoolean("suspended", false),
                strikes = json.optInt("strikes", 0),
                onboardingDone = onboarding.optBoolean("done", false),
                batches = batches,
                mainBatch = onboarding.str("mainBatch").ifBlank { batches.firstOrNull().orEmpty() },
                xp = gam.optInt("xp", 0),
                streak = streakObj?.optInt("current", 0) ?: gam.optInt("streak", 0),
                streakBest = streakObj?.optInt("best", 0) ?: 0,
                weekXp = gam.optInt("weekXp", 0),
                weeklyGoal = gam.optInt("weeklyGoal", 0),
                badges = badges,
                bio = json.str("bio"),
                username = json.str("username"),
                nameColor = json.str("nameColor"),
                profileFont = json.str("profileFont", "default"),
                profileEffect = json.str("profileEffect", "none"),
                avatarFrame = json.str("avatarFrame"),
                telegramVerified = json.optBoolean("telegramVerified", false),
                appealStatus = json.str("appealStatus", "none"),
                appealedAt = json.optLong("appealedAt", 0L),
            )
        }
    }
}

data class Batch(
    val id: String,
    val title: String,
    val thumbnail: String,
    val old: Boolean = false,
) {
    companion object {
        fun list(root: JSONObject): List<Batch> {
            val out = mutableListOf<Batch>()
            val seen = mutableSetOf<String>()
            fun read(array: JSONArray?, old: Boolean) {
                if (array == null) return
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.opt("id")?.toString().orEmpty()
                    val title = item.str("title").ifBlank { item.str("name") }
                    val thumb = item.str("thumbnail").ifBlank { item.str("image") }
                    if (id.isBlank() || title.isBlank()) continue
                    if (!seen.add(id)) continue
                    out.add(Batch(id, title, thumb, old))
                }
            }
            read(root.optJSONArray("new"), false)
            read(root.optJSONArray("old"), true)
            val data = root.optJSONObject("data")
            if (data != null) {
                read(data.optJSONArray("new"), false)
                read(data.optJSONArray("old"), true)
            }
            return out
        }
    }
}

/**
 * One row in the course browser. Provider lessons and admin-published lessons
 * share this model; [custom] marks the second kind.
 */
data class Lesson(
    val id: String,
    val title: String,
    val isFolder: Boolean,
    val vdcId: String = "",
    val custom: Boolean = false,
    val url: String = "",
    val fileType: Int = 0,
    val thumbnail: String = "",
    val subtitle: String = "",
    val isLive: Boolean = false,
) {
    companion object {
        fun list(root: JSONObject): List<Lesson> {
            val data = root.optJSONArray("data") ?: JSONArray()
            val out = mutableListOf<Lesson>()
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val id = item.opt("entity_id")?.toString().orEmpty()
                if (id.isBlank()) continue
                val type = item.str("type").lowercase()
                val title = item.str("title").ifBlank { item.str("name") }.ifBlank { "Lesson $id" }
                out.add(
                    Lesson(
                        id = id,
                        title = title,
                        isFolder = type == "folder",
                        vdcId = item.str("vdc_id"),
                        thumbnail = item.str("thumbnail").ifBlank { item.str("image") },
                        subtitle = item.str("subtitle").ifBlank { item.str("description") },
                        fileType = item.optInt("file_type", 0),
                    )
                )
            }
            return out
        }

        /** Admin-published /api/courses/custom payload. */
        fun customList(root: JSONObject): List<Lesson> {
            val data = root.optJSONArray("lessons") ?: JSONArray()
            val out = mutableListOf<Lesson>()
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val id = item.str("id")
                if (id.isBlank()) continue
                val kind = item.str("kind").ifBlank { item.str("contentType", "video") }
                val isFolder = kind == "folder"
                val contentUrl = item.str("contentUrl")
                    .ifBlank { item.str("pdfUrl") }
                    .ifBlank { item.str("videoUrl") }
                    .ifBlank { item.str("fallbackUrl") }
                val fileType = when {
                    item.optInt("fileType", 0) > 0 -> item.optInt("fileType", 0)
                    kind == "pdf" || contentUrl.contains(".pdf", true) -> 1
                    else -> 2
                }
                val title = item.str("title").ifBlank { item.str("name") }.ifBlank { "Lesson" }
                val counts = item.optJSONObject("content_counts")
                val subtitle = if (isFolder && counts != null) {
                    val video = counts.optInt("video", 0)
                    val pdf = counts.optInt("pdf", 0)
                    listOfNotNull(
                        video.takeIf { it > 0 }?.let { "$it video" },
                        pdf.takeIf { it > 0 }?.let { "$it PDF" },
                    ).joinToString(" · ").ifBlank { "Folder" }
                } else if (kind == "live") {
                    "Live now"
                } else if (kind == "pdf") {
                    "PDF notes"
                } else {
                    "Video lesson"
                }
                out.add(
                    Lesson(
                        id = id,
                        title = title,
                        isFolder = isFolder,
                        custom = true,
                        url = contentUrl,
                        fileType = fileType,
                        thumbnail = item.str("thumbnail").ifBlank { item.str("image") },
                        subtitle = subtitle,
                        isLive = kind == "live" || item.optBoolean("isLive", false),
                    )
                )
            }
            return out
        }
    }
}

data class ChatMessage(
    val id: String,
    val text: String,
    val authorId: String = "",
    val authorName: String = "",
    val at: Long = 0L,
    val mine: Boolean = false,
    /** "call" for call-log entries written when a call is placed/ends. */
    val kind: String = "",
    val callId: String = "",
    val callVideo: Boolean = true,
    val callState: String = "",
    val callDurationSec: Long = 0L,
) {
    val isCall: Boolean get() = kind == "call" || callId.isNotBlank()

    companion object {
        fun from(id: String, json: JSONObject, myUid: String): ChatMessage = ChatMessage(
            id = id,
            text = json.str("text").ifBlank { json.str("message") },
            authorId = json.str("by").ifBlank { json.str("from") }.ifBlank { json.str("uid") },
            authorName = json.str("fromName").ifBlank { json.str("name") },
            at = json.optLong("at", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
            mine = json.str("by").ifBlank { json.str("from") }.ifBlank { json.str("uid") } == myUid,
            kind = json.str("kind").ifBlank { json.str("type") },
            callId = json.str("callId"),
            callVideo = json.optBoolean("video", true),
            callState = json.str("state"),
            callDurationSec = json.optLong("durationSec", 0L),
        )
    }
}

/** One admin/owner presence row from GET /api/auth/app-presence?admins=1. */
data class AdminPresence(
    val uid: String,
    val displayName: String,
    val role: String = "admin",
    val online: Boolean = false,
    val lastSeenAt: Long = 0L,
) {
    companion object {
        fun list(root: JSONObject): List<AdminPresence> {
            val array = root.optJSONArray("admins") ?: JSONArray()
            val out = mutableListOf<AdminPresence>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val uid = item.str("uid")
                if (uid.isBlank()) continue
                out.add(
                    AdminPresence(
                        uid = uid,
                        displayName = item.str("displayName").ifBlank { "Admin" },
                        role = item.str("role", "admin"),
                        online = item.optBoolean("online", false),
                        lastSeenAt = item.optLong("lastSeenAt", 0L),
                    ),
                )
            }
            return out
        }
    }
}

data class ThreadRow(
    val id: String,
    val title: String,
    val lastText: String,
    val lastAt: Long,
    val lastBy: String = "",
    val lastByName: String = "",
    val kind: String = "dm",
    val unread: Int = 0,
    val members: List<String> = emptyList(),
) {
    companion object {
        fun from(id: String, json: JSONObject): ThreadRow {
            val members = mutableListOf<String>()
            json.optJSONArray("members")?.let { array ->
                for (i in 0 until array.length()) {
                    val value = array.optString(i)
                    if (value.isNotBlank()) members.add(value)
                }
            }
            return ThreadRow(
                id = id,
                title = json.str("title"),
                lastText = json.str("lastText"),
                lastAt = json.optLong("lastAt", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
                lastBy = json.str("lastBy"),
                lastByName = json.str("lastByName"),
                kind = json.str("kind", "dm"),
                unread = json.optInt("unreadCount", 0),
                members = members,
            )
        }
    }
}

data class PollOption(val id: String, val text: String)

data class PostItem(
    val id: String,
    val text: String,
    val image: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val at: Long = 0L,
    val likes: Int = 0,
    val comments: Int = 0,
    val pollQuestion: String = "",
    val pollOptions: List<PollOption> = emptyList(),
) {
    val hasPoll: Boolean get() = pollQuestion.isNotBlank() && pollOptions.isNotEmpty()

    companion object {
        fun from(id: String, json: JSONObject): PostItem {
            val options = mutableListOf<PollOption>()
            json.optJSONObject("poll")?.optJSONArray("options")?.let { array ->
                for (i in 0 until array.length()) {
                    val option = array.optJSONObject(i) ?: continue
                    val text = option.str("text")
                    if (text.isBlank()) continue
                    options.add(PollOption(option.str("id").ifBlank { "o$i" }, text))
                }
            }
            return PostItem(
                id = id,
                text = json.str("text").ifBlank { json.str("body") },
                image = json.str("image").ifBlank { json.str("imageUrl") },
                authorId = json.str("by").ifBlank { json.str("uid") },
                authorName = json.str("name").ifBlank { json.str("fromName") },
                at = json.optLong("at", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
                likes = json.optInt("likes", 0),
                comments = json.optInt("comments", 0),
                pollQuestion = json.optJSONObject("poll")?.str("question", "").orEmpty(),
                pollOptions = options,
            )
        }
    }
}

data class LeaderRow(
    val uid: String,
    val name: String,
    val xp: Int,
    val streak: Int,
    val role: String = "user",
    val provider: String = "",
) {
    val isAdmin: Boolean get() = role.equals("admin", true) || role.equals("owner", true)
    val isPhoneLogin: Boolean get() = provider.equals("phone", true) || uid.startsWith("phone_")

    companion object {
        fun list(root: JSONObject): List<LeaderRow> {
            val array = root.optJSONArray("rows") ?: JSONArray()
            val out = mutableListOf<LeaderRow>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                out.add(
                    LeaderRow(
                        uid = item.str("uid"),
                        name = item.str("name", "Learner"),
                        xp = item.optInt("xp", 0),
                        streak = item.optInt("streak", 0),
                        role = item.str("role", "user"),
                        provider = item.str("provider"),
                    )
                )
            }
            return out
        }
    }
}

data class NoticeItem(
    val id: String,
    val title: String,
    val body: String,
    val kind: String = "general",
    val at: Long = 0L,
    val read: Boolean = false,
) {
    companion object {
        fun list(root: JSONObject): List<NoticeItem> {
            val array = root.optJSONArray("notifications") ?: JSONArray()
            val out = mutableListOf<NoticeItem>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                out.add(
                    NoticeItem(
                        id = item.str("id"),
                        title = item.str("title"),
                        body = item.str("body"),
                        kind = item.str("kind", "general"),
                        at = item.optLong("at", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
                        read = item.optBoolean("read", false),
                    )
                )
            }
            return out.sortedByDescending { it.at }
        }
    }
}

data class NameEffect(
    val id: String,
    val name: String,
    val startColor: String = "",
    val highlightColor: String = "",
    val endColor: String = "",
    val animation: String = "shimmer",
    val style: String = "classic",
    val preset: String = "",
    val script: String = "",
    val speed: Double = 1.0,
    val intensity: Double = 1.0,
    val layers: List<String> = emptyList(),
) {
    companion object {
        fun list(root: JSONObject): List<NameEffect> {
            val array = root.optJSONArray("effects") ?: JSONArray()
            val out = mutableListOf<NameEffect>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.str("id")
                if (id.isBlank()) continue
                val layers = item.optJSONArray("layers")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it, null) }.filter { it.isNotBlank() }
                } ?: item.str("layers", "").let { if (it.isBlank()) emptyList() else it.split(",").map { it.trim() }.filter { it.isNotBlank() } }
                out.add(
                    NameEffect(
                        id = id,
                        name = item.str("name", "Effect"),
                        startColor = item.str("startColor"),
                        highlightColor = item.str("highlightColor"),
                        endColor = item.str("endColor"),
                        animation = item.str("animation", "shimmer"),
                        style = item.str("style", "classic"),
                        preset = item.str("preset", ""),
                        script = item.str("script", ""),
                        speed = item.optDouble("speed", 1.0),
                        intensity = item.optDouble("intensity", 1.0),
                        layers = layers,
                    )
                )
            }
            return out
        }
    }
}

/** AI-generated item saved on-device (notes, summaries, solutions). */
data class AiNote(
    val id: String,
    val title: String,
    val body: String,
    val mode: String = "notes",
    val createdAt: Long = 0L,
)

/** Local study task (device-only, stored in UiPrefs). */
data class StudyTask(
    val id: String,
    val title: String,
    val done: Boolean = false,
    val createdAt: Long = 0L,
)

data class PlayResult(
    val url: String,
    val fileType: Int,
    val title: String,
    val vdcId: String = "",
    val token: String = "",
)
