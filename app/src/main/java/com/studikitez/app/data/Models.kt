package com.studikitez.app.data

data class Session(
  val uid: String = "",
  val provider: String = "phone",
  val name: String = "",
  val email: String = "",
  val mobile: String = "",
  val photo: String = "",
  val skSession: String = "",
) {
  val signedIn: Boolean get() = uid.isNotBlank()
  val firstName: String get() = name.trim().split(" ").firstOrNull()?.takeIf { it.isNotBlank() } ?: "Learner"
}

data class AppConfig(
  val studikiKey: String = "",
  val studikiProject: String = "studiki",
  val smexKey: String = "",
  val smexProject: String = "",
  val siteUrl: String = "https://studikitesz.pages.dev",
  val telegramUrl: String = "https://t.me/studikitesz",
)

data class Batch(val id: String, val title: String, val thumbnail: String = "")
data class DownloadLink(val label: String, val url: String)

data class ContentItem(
  val type: String,
  val courseId: String,
  val parentId: String,
  val entityId: String,
  val title: String,
  val fileType: Int,
  val vdcId: String = "",
  val thumbnail: String = "",
  val durationSeconds: Int = 0,
  val customUrl: String = "",
  val isLive: Boolean = false,
) {
  val isFolder: Boolean get() = type == "folder"
  val isPdf: Boolean get() = !isFolder && (fileType == 1 || customUrl.endsWith(".pdf", true))
}

data class MediaResult(
  val url: String,
  val fileType: Int,
  val title: String,
  val downloads: List<DownloadLink> = emptyList(),
)

data class FreeScreen(
  val id: String,
  val title: String,
  val subtitle: String = "",
  val body: String = "",
  val emoji: String = "",
  val badges: List<String> = emptyList(),
  val bullets: List<String> = emptyList(),
  val ctaLabel: String = "",
  val ctaUrl: String = "",
)

data class UserProfile(
  val uid: String = "",
  val name: String = "",
  val email: String = "",
  val mobile: String = "",
  val role: String = "user",
  val banned: Boolean = false,
  val suspended: Boolean = false,
  val strikes: Int = 0,
  val banReason: String = "",
  val suspensionReason: String = "",
  val appealStatus: String = "",
  val premiumActive: Boolean = false,
  val premiumPlan: String = "",
  val premiumUntil: Long = 0,
  val profileEffect: String = "",
  val nameColor: String = "",
  val onboardingDone: Boolean = false,
  val batches: List<String> = emptyList(),
  val mainBatch: String = "",
  val goal: String = "board",
  val dailyMinutes: Int = 30,
  val contactMobile: String = "",
  val xp: Int = 0,
  val streak: Int = 0,
  val bestStreak: Int = 0,
  val photo: String = "",
  val locked: Boolean = false,
  val lockReason: String = "",
) {
  val isStaff: Boolean get() = role.equals("admin", true) || role.equals("owner", true)
  val hasPremium: Boolean get() = isStaff || (premiumActive && (premiumUntil <= 0 || premiumUntil > System.currentTimeMillis()))
  val displayName: String get() = name.ifBlank { if (mobile.isNotBlank()) "+91 $mobile" else "Learner" }
}

data class ThreadSummary(
  val id: String,
  val title: String,
  val lastText: String,
  val lastAt: Long,
  val kind: String,
  val otherUid: String = "",
  val unread: Boolean = false,
)

data class ChatMessage(
  val id: String,
  val from: String,
  val name: String,
  val role: String,
  val text: String,
  val at: Long,
  val reactions: Map<String, Int> = emptyMap(),
  val mine: String = "",
  val sending: Boolean = false,
)

data class CommunityPost(
  val id: String,
  val uid: String,
  val authorName: String,
  val authorRole: String,
  val title: String,
  val body: String,
  val at: Long,
  val profileEffect: String = "",
  val nameColor: String = "",
  val premium: Boolean = false,
  val reactionCount: Int = 0,
  val mine: Boolean = false,
)

data class NotificationItem(
  val id: String,
  val title: String,
  val body: String,
  val kind: String,
  val route: String,
  val image: String,
  val at: Long,
  val read: Boolean,
  val superNotification: Boolean = false,
)

data class ThemeSpec(
  val id: String,
  val name: String,
  val dark: Boolean,
  val bg: Long,
  val surface: Long,
  val card: Long,
  val accent: Long,
  val accent2: Long,
  val text: Long,
  val muted: Long,
  val premium: Boolean = false,
)

data class NameEffect(
  val id: String,
  val name: String,
  val colors: List<Long>,
  val animation: String = "shimmer",
)

data class IconPack(val id: String, val name: String, val component: String, val premium: Boolean = false)

data class Policy(
  val maxStrikes: Int = 3,
  val screenshotStrike: Boolean = true,
  val usbGraceSeconds: Int = 60,
  val allowAppeal: Boolean = true,
)

data class DesignCatalog(
  val themes: List<ThemeSpec> = emptyList(),
  val effects: List<NameEffect> = emptyList(),
  val icons: List<IconPack> = emptyList(),
  val policy: Policy = Policy(),
  val version: Long = 0,
)

data class LeaderEntry(val uid: String, val name: String, val xp: Int, val streak: Int, val role: String, val effect: String, val color: String)

data class PendingCall(val callId: String, val fromUid: String, val fromName: String, val video: Boolean, val incoming: Boolean)

data class CallInvite(
  val callId: String,
  val from: String,
  val fromName: String,
  val video: Boolean,
  val incoming: Boolean,
  val participants: List<String> = emptyList(),
)

data class CallRoom(
  val callId: String = "",
  val from: String = "",
  val fromName: String = "",
  val video: Boolean = false,
  val status: String = "",
  val participants: List<String> = emptyList(),
  val names: Map<String, String> = emptyMap(),
  val createdAt: Long = 0,
)

data class CallPeer(val uid: String, val name: String, val renderer: Any? = null)

data class IceServer(val urls: List<String>, val username: String = "", val credential: String = "")

