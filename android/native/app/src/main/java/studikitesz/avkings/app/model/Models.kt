package studikitesz.avkings.app.model

import org.json.JSONArray
import org.json.JSONObject

fun JSONObject.obj(key: String): JSONObject = optJSONObject(key) ?: JSONObject()
fun JSONObject.arr(key: String): JSONArray = optJSONArray(key) ?: JSONArray()
fun JSONObject.str(key: String, fallback: String = ""): String {
    val value = optString(key)
    return if (value.isBlank() || value == "null") fallback else value
}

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
    val suspendedUntil: Long = 0L,
    val strikes: Int = 0,
    val onboardingDone: Boolean = false,
    val batches: List<String> = emptyList(),
    val mainBatch: String = "",
    val provider: String = "",
    val appealStatus: String = "none",
    val banReason: String = "",
) {
    val isAdmin: Boolean get() = role.equals("admin", true) || role.equals("owner", true)

    companion object {
        fun from(json: JSONObject): User {
            val onboarding = json.obj("onboarding")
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
                suspendedUntil = json.optLong("suspendedUntil", 0L),
                strikes = json.optInt("strikes", 0),
                onboardingDone = onboarding.optBoolean("done", false),
                batches = batches,
                mainBatch = onboarding.str("mainBatch").ifBlank { batches.firstOrNull().orEmpty() },
                provider = json.str("provider"),
                appealStatus = json.str("appealStatus", "none"),
                banReason = json.str("banReason"),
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
                out.add(
                    Lesson(
                        id = id,
                        title = item.str("title").ifBlank { item.str("name") }.ifBlank { "Lesson $id" },
                        isFolder = type == "folder",
                        vdcId = item.str("vdc_id"),
                        thumbnail = item.str("thumbnail").ifBlank { item.str("image") },
                        subtitle = item.str("subtitle").ifBlank { item.str("description") },
                        fileType = item.optInt("file_type", 0),
                    ),
                )
            }
            return out
        }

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
                val counts = item.optJSONObject("content_counts")
                val subtitle = if (isFolder && counts != null) {
                    val video = counts.optInt("video", 0)
                    val pdf = counts.optInt("pdf", 0)
                    listOfNotNull(
                        video.takeIf { it > 0 }?.let { "$it video" },
                        pdf.takeIf { it > 0 }?.let { "$it PDF" },
                    ).joinToString(" · ").ifBlank { "Folder" }
                } else if (kind == "live") "Live now"
                else if (kind == "pdf") "PDF notes"
                else "Video lesson"
                out.add(
                    Lesson(
                        id = id,
                        title = item.str("title").ifBlank { item.str("name") }.ifBlank { "Lesson" },
                        isFolder = isFolder,
                        custom = true,
                        url = contentUrl,
                        fileType = fileType,
                        thumbnail = item.str("thumbnail").ifBlank { item.str("image") },
                        subtitle = subtitle,
                        isLive = kind == "live" || item.optBoolean("isLive", false),
                    ),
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
    val kind: String = "",
    val callId: String = "",
    val callVideo: Boolean = true,
    val callState: String = "",
) {
    val isCall: Boolean get() = kind == "call" || callId.isNotBlank()

    companion object {
        fun from(id: String, json: JSONObject, myUid: String): ChatMessage {
            val author = json.str("by").ifBlank { json.str("from") }.ifBlank { json.str("uid") }
            return ChatMessage(
                id = id,
                text = json.str("text").ifBlank { json.str("message") },
                authorId = author,
                authorName = json.str("fromName").ifBlank { json.str("name") },
                at = json.optLong("at", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
                mine = author == myUid,
                kind = json.str("kind").ifBlank { json.str("type") },
                callId = json.str("callId"),
                callVideo = json.optBoolean("video", true),
                callState = json.str("state").ifBlank { json.str("callState") },
            )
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

data class PersonRow(
    val uid: String,
    val name: String,
    val role: String = "user",
    val provider: String = "",
) {
    val isAdmin: Boolean get() = role.equals("admin", true) || role.equals("owner", true)
    val isPhoneLogin: Boolean get() = provider.equals("phone", true) || uid.startsWith("phone_")

    companion object {
        fun list(root: JSONObject): List<PersonRow> {
            val array = root.optJSONArray("rows") ?: JSONArray()
            val out = mutableListOf<PersonRow>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val uid = item.str("uid")
                if (uid.isBlank()) continue
                out.add(PersonRow(uid, item.str("name", "Learner"), item.str("role", "user"), item.str("provider")))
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
    val route: String = "",
    val image: String = "",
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
                        route = item.str("route"),
                        image = item.str("image"),
                        at = item.optLong("at", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
                        read = item.optBoolean("read", false),
                    ),
                )
            }
            return out.sortedByDescending { it.at }
        }

        /** Admin announcements from the separate announcements collection. */
        fun announcements(root: JSONObject): List<NoticeItem> {
            val array = root.optJSONArray("announcements") ?: JSONArray()
            val out = mutableListOf<NoticeItem>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                out.add(
                    NoticeItem(
                        id = item.str("id"),
                        title = item.str("title"),
                        body = item.str("body"),
                        kind = "announcement",
                        route = item.str("route"),
                        image = item.str("image"),
                        at = item.optLong("at", 0L).let { if (it in 1..9_999_999_999L) it * 1000 else it },
                        read = true,
                    ),
                )
            }
            return out.sortedByDescending { it.at }
        }
    }
}

data class AdminPresence(
    val uid: String,
    val displayName: String,
    val role: String = "admin",
    val online: Boolean = false,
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
                    ),
                )
            }
            return out
        }
    }
}

// ------------------------------------------------------- streak / XP

data class ActivityDay(val day: String, val minutes: Int, val level: Int)

data class Gamification(
    val streak: Int = 0,
    val best: Int = 0,
    val xp: Int = 0,
    val level: Int = 1,
    val levelInto: Int = 0,
    val levelNext: Int = 100,
    val levelProgress: Float = 0f,
    val minutesToday: Int = 0,
    val nextXpInSeconds: Int = 0,
    val activity: List<ActivityDay> = emptyList(),
    val awarded: Int = 0,
) {
    companion object {
        fun from(root: JSONObject): Gamification {
            val days = mutableListOf<ActivityDay>()
            root.optJSONArray("activity")?.let { array ->
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    days.add(
                        ActivityDay(
                            day = item.str("day"),
                            minutes = item.optInt("minutes", 0),
                            level = item.optInt("level", 0),
                        ),
                    )
                }
            }
            val streakObj = root.optJSONObject("streak") ?: JSONObject()
            return Gamification(
                streak = root.optInt("effective", streakObj.optInt("current", 0)),
                best = root.optInt("best", streakObj.optInt("best", 0)),
                xp = root.optInt("xp", 0),
                level = root.optInt("level", 1),
                levelInto = root.optInt("levelInto", 0),
                levelNext = root.optInt("levelNext", 100),
                levelProgress = root.optDouble("levelProgress", 0.0).toFloat().coerceIn(0f, 1f),
                minutesToday = root.optInt("minutesToday", 0),
                nextXpInSeconds = root.optInt("nextXpInSeconds", 0),
                activity = days,
                awarded = root.optInt("awardedThisCall", 0),
            )
        }
    }
}

// ------------------------------------------------------------------ PW

data class PwBatch(
    val id: String,
    val title: String,
    val thumb: String = "",
    val language: String = "",
    val byName: String = "",
) {
    companion object {
        fun list(root: JSONObject): List<PwBatch> {
            val array = root.optJSONArray("batches") ?: JSONArray()
            val out = mutableListOf<PwBatch>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.str("id").ifBlank { item.str("batchId") }
                if (id.isBlank()) continue
                out.add(
                    PwBatch(
                        id = id,
                        title = item.str("title").ifBlank { "PW Batch" },
                        thumb = item.str("thumbnail"),
                        language = item.str("language"),
                        byName = item.str("byName"),
                    ),
                )
            }
            return out
        }
    }
}

data class PwSubject(
    val id: String,
    val title: String,
    val lectureCount: Int = 0,
    val tagCount: Int = 0,
) {
    companion object {
        fun list(root: JSONObject): List<PwSubject> {
            val array = root.optJSONArray("items") ?: root.optJSONArray("subjects") ?: JSONArray()
            val out = mutableListOf<PwSubject>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.str("id").ifBlank { item.str("subjectId") }
                if (id.isBlank()) continue
                out.add(
                    PwSubject(
                        id = id,
                        title = item.str("title").ifBlank { item.str("subject") }.ifBlank { "Subject" },
                        lectureCount = item.optInt("lectureCount", 0),
                        tagCount = item.optInt("tagCount", 0),
                    ),
                )
            }
            return out
        }
    }
}

data class PwTopic(
    val id: String,
    val title: String,
    val videos: Int = 0,
    val notes: Int = 0,
    val exercises: Int = 0,
) {
    companion object {
        fun list(root: JSONObject): List<PwTopic> {
            val array = root.optJSONArray("items") ?: root.optJSONArray("topics") ?: JSONArray()
            val out = mutableListOf<PwTopic>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.str("id")
                if (id.isBlank()) continue
                out.add(
                    PwTopic(
                        id = id,
                        title = item.str("title").ifBlank { "Chapter" },
                        videos = item.optInt("videos", 0),
                        notes = item.optInt("notes", 0),
                        exercises = item.optInt("exercises", 0),
                    ),
                )
            }
            return out
        }
    }
}

data class PwAttachment(val id: String, val name: String, val url: String)

data class PwItem(
    val id: String,
    val title: String,
    val kind: String,
    val videoId: String = "",
    val thumbnail: String = "",
    val date: String = "",
    val durationSec: Int = 0,
    val questions: Int = 0,
    val attachments: List<PwAttachment> = emptyList(),
) {
    val isVideo: Boolean get() = kind == "video"
    val isPdf: Boolean get() = kind == "pdf"

    companion object {
        fun list(root: JSONObject): List<PwItem> {
            val array = root.optJSONArray("items") ?: JSONArray()
            val out = mutableListOf<PwItem>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.str("id").ifBlank { item.str("contentId") }
                if (id.isBlank()) continue
                var kind = item.str("kind").ifBlank { item.str("contentType") }.lowercase()
                if (kind.isBlank()) kind = if (item.optJSONObject("videoDetails") != null) "video" else "file"
                val atts = mutableListOf<PwAttachment>()
                item.optJSONArray("attachments")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val a = arr.optJSONObject(j) ?: continue
                        atts.add(
                            PwAttachment(
                                id = a.str("id").ifBlank { a.str("attachmentId") },
                                name = a.str("name").ifBlank { item.str("title", "Notes") },
                                url = a.str("url"),
                            ),
                        )
                    }
                }
                out.add(
                    PwItem(
                        id = id,
                        title = item.str("title").ifBlank { item.str("name") }.ifBlank { "Item" },
                        kind = kind,
                        videoId = item.str("videoId"),
                        thumbnail = item.str("thumbnail"),
                        date = item.str("date"),
                        durationSec = item.optInt("duration", 0),
                        questions = item.optInt("questions", 0),
                        attachments = atts,
                    ),
                )
            }
            return out
        }
    }
}
