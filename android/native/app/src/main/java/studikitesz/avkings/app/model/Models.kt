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

data class Lesson(
    val id: String,
    val title: String,
    val isFolder: Boolean,
    val vdcId: String = "",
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
) {
    companion object {
        fun from(id: String, json: JSONObject, myUid: String): ChatMessage = ChatMessage(
            id = id,
            text = json.str("text").ifBlank { json.str("message") },
            authorId = json.str("by").ifBlank { json.str("from") }.ifBlank { json.str("uid") },
            authorName = json.str("fromName").ifBlank { json.str("name") },
            at = json.optLong("at", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
            mine = json.str("by").ifBlank { json.str("from") } == myUid,
        )
    }
}

data class ThreadRow(
    val id: String,
    val title: String,
    val lastText: String,
    val lastAt: Long,
    val lastBy: String = "",
    val kind: String = "dm",
    val unread: Int = 0,
) {
    companion object {
        fun from(id: String, json: JSONObject): ThreadRow = ThreadRow(
            id = id,
            title = json.str("title"),
            lastText = json.str("lastText"),
            lastAt = json.optLong("lastAt", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
            lastBy = json.str("lastBy"),
            kind = json.str("kind", "dm"),
            unread = json.optInt("unreadCount", 0),
        )
    }
}

data class PostItem(
    val id: String,
    val text: String,
    val image: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val at: Long = 0L,
    val likes: Int = 0,
    val comments: Int = 0,
) {
    companion object {
        fun from(id: String, json: JSONObject): PostItem = PostItem(
            id = id,
            text = json.str("text").ifBlank { json.str("body") },
            image = json.str("image").ifBlank { json.str("imageUrl") },
            authorId = json.str("by").ifBlank { json.str("uid") },
            authorName = json.str("name").ifBlank { json.str("fromName") },
            at = json.optLong("at", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
            likes = json.optInt("likes", 0),
            comments = json.optInt("comments", 0),
        )
    }
}

data class Announcement(
    val id: String,
    val title: String,
    val body: String,
    val image: String = "",
    val at: Long = 0L,
)

data class NameEffect(
    val id: String,
    val name: String,
    val start: String = "#FFFFFF",
    val highlight: String = "#FFFFFF",
    val end: String = "#FFFFFF",
    val animation: String = "shimmer",
)

data class PlayResult(
    val url: String,
    val fileType: Int,
    val title: String,
    val vdcId: String = "",
    val token: String = "",
)
