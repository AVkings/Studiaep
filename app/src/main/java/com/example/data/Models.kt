package com.example.data

import androidx.compose.runtime.Immutable

@Immutable
data class FirebaseProjectConfig(
  val apiKey: String,
  val authDomain: String,
  val projectId: String,
  val storageBucket: String = "",
  val messagingSenderId: String = "",
  val appId: String = "",
)

@Immutable
data class RemoteConfig(
  val studiki: FirebaseProjectConfig,
  val smexgod: FirebaseProjectConfig,
  val siteUrl: String = "https://studikitesz.pages.dev",
  val telegramUrl: String = "https://t.me/studikitesz",
)

@Immutable
data class UserSession(
  val uid: String = "",
  val provider: String = "", // "phone" or "google"
  val displayName: String = "",
  val email: String = "",
  val mobile: String = "",
  val photoUrl: String = "",
  val sessionToken: String = "", // x-sk-session
  val idToken: String = "", // Firebase Auth ID token
  val refreshToken: String = "", // Firebase Auth refresh token
) {
  val isSignedIn: Boolean get() = uid.isNotBlank() && (sessionToken.isNotBlank() || idToken.isNotBlank())
}

@Immutable
data class OnboardingState(
  val done: Boolean = false,
  val batches: List<String> = emptyList(),
  val mainBatch: String = "",
  val goal: String = "board", // board, school, competitive, curious
  val dailyMinutes: Int = 30,
  val reminders: Boolean = true,
  val level: String = "beginner", // beginner, revision, advanced
  val contactMobile: String = "",
  val updatedAt: Long = 0L,
)

@Immutable
data class GamificationState(
  val xp: Int = 0,
  val streakCurrent: Int = 0,
  val streakBest: Int = 0,
  val lastActiveDay: String = "",
)

@Immutable
data class UserProfile(
  val uid: String = "",
  val displayName: String = "",
  val email: String = "",
  val mobile: String = "",
  val contactMobile: String = "",
  val provider: String = "",
  val banned: Boolean = false,
  val telegramVerified: Boolean = false,
  val leaderboardHidden: Boolean = false,
  val role: String = "user",
  val premiumActive: Boolean = false,
  val premiumPlan: String = "",
  val subscriptionExpiresAt: Long = 0L,
  val profileEffect: String = "none",
  val nameColor: String = "",
  val onboarding: OnboardingState = OnboardingState(),
  val gamification: GamificationState = GamificationState(),
  val activity: Map<String, Int> = emptyMap(),
) {
  fun hasPremiumAccess(nowMillis: Long = System.currentTimeMillis()): Boolean =
    role.equals("admin", ignoreCase = true) ||
      (premiumActive && (subscriptionExpiresAt <= 0L || subscriptionExpiresAt > nowMillis))
}

@Immutable
data class ProfileEffectPreset(
  val id: String,
  val name: String,
  val startColor: String,
  val highlightColor: String,
  val endColor: String,
  val animation: String = "shimmer",
)

@Immutable
data class BatchItem(
  val id: String,
  val title: String,
  val thumbnail: String,
)

@Immutable
data class CourseContentItem(
  val type: String, // "folder" or "file"
  val courseId: String,
  val parentId: String,
  val entityId: String,
  val title: String,
  val fileType: Int = 0, // 1 = PDF, 2 = Video
  val vdcId: String = "",
  val durationSeconds: Int = 0,
  val thumbnail: String = "",
  val videoCount: Int = 0,
  val pdfCount: Int = 0,
  val isFree: Boolean = false,
  val isCustom: Boolean = false,
  val customUrl: String = "",
  val sourceType: String = "",
  val isLive: Boolean = false,
) {
  val isFolder: Boolean get() = type == "folder"
  val isPdf: Boolean get() = !isFolder && fileType == 1
}

@Immutable
data class QualityDownloadLink(
  val label: String,
  val url: String,
)

@Immutable
data class PlayMediaResult(
  val fileUrl: String,
  val fileType: Int,
  val title: String,
  val downloadLinks: List<QualityDownloadLink> = emptyList(),
)

@Immutable
data class LiveClassItem(
  val id: String,
  val title: String,
  val thumbnail: String,
  val startTimeText: String,
  val vdcId: String,
  val fileUrl: String,
  val isLive: Boolean,
)

@Immutable
data class WatchedItem(
  val pct: Int = 0,
  val posSeconds: Long = 0L,
  val page: Int = 0,
  val done: Boolean = false,
  val at: Long = 0L,
  val title: String = "",
  val type: String = "video",
)

@Immutable
data class CourseProgress(
  val watched: Map<String, WatchedItem> = emptyMap(),
  val lastContentId: String? = null,
  val lastTitle: String = "",
  val updatedAt: Long = 0L,
) {
  val completedCount: Int get() = watched.values.count { it.done }
}

@Immutable
data class LeaderboardEntry(
  val uid: String,
  val name: String,
  val xp: Int,
  val streak: Int,
  val role: String = "user",
  val profileEffect: String = "none",
  val nameColor: String = "",
  val premiumActive: Boolean = false,
  val subscriptionExpiresAt: Long = 0L,
) {
  fun hasPremiumAccess(nowMillis: Long = System.currentTimeMillis()): Boolean =
    role.equals("admin", ignoreCase = true) ||
      (premiumActive && (subscriptionExpiresAt <= 0L || subscriptionExpiresAt > nowMillis))
}

@Immutable
data class PollOption(
  val id: String,
  val text: String,
  val votes: Int = 0,
)

@Immutable
data class CommunityPost(
  val id: String,
  val authorName: String,
  val authorRole: String,
  val title: String,
  val body: String,
  val at: Long,
  val pollQuestion: String? = null,
  val pollOptions: List<PollOption> = emptyList(),
  val totalVotes: Int = 0,
  val myVoteOptionId: String = "",
  val profileEffect: String = "none",
  val nameColor: String = "",
  val premiumActive: Boolean = false,
)

@Immutable
data class LectureNoteItem(
  val id: String,
  val authorName: String,
  val text: String,
  val at: Long,
)

@Immutable
data class AppVersionInfo(
  val id: String = "",
  val version: String = "",
  val versionCode: Int = 0,
  val url: String = "",
  val notes: String = "",
  val size: String = "",
)

@Immutable
data class AdminNoticeItem(
  val id: String,
  val title: String,
  val body: String,
  val link: String = "",
  val createdAt: Long = 0L,
)

@Immutable
data class ForcePollOption(
  val id: String,
  val text: String,
)

@Immutable
data class ForcePoll(
  val question: String,
  val options: List<ForcePollOption>,
  val endsAt: Long = 0L,
)

@Immutable
data class ForcePollResults(
  val counts: Map<String, Int> = emptyMap(),
  val total: Int = 0,
  val mine: String = "",
)

@Immutable
data class ForceMessageItem(
  val id: String,
  val title: String,
  val text: String,
  val poll: ForcePoll? = null,
)

@Immutable
data class InboxMessageItem(
  val id: String,
  val fromName: String,
  val text: String,
  val kind: String = "",
  val read: Boolean = false,
  val at: Long = 0L,
)

@Immutable
data class ChatThreadSummary(
  val id: String,
  val title: String,
  val subtitle: String = "",
  val lastText: String = "",
  val lastAt: Long = 0L,
  val kind: String = "dm", // "community", "support", "dm"
)

@Immutable
data class ChatMessageItem(
  val id: String,
  val fromUid: String,
  val senderName: String,
  val authorRole: String = "user",
  val text: String,
  val at: Long,
  val profileEffect: String = "none",
  val nameColor: String = "",
  val premiumActive: Boolean = false,
)

@Immutable
data class LearnerLookupItem(
  val uid: String,
  val name: String,
  val subtitle: String,
)

@Immutable
data class LatestBatchUpload(
  val batchId: String = "",
  val batchTitle: String = "",
  val itemTitle: String = "",
  val itemType: String = "video",
  val entityId: String = "",
  val isNew: Boolean = false,
)

/**
 * A server-defined mini screen. New content-only features can be published as
 * JSON on `/api/app/screens` and rendered by the installed app without shipping
 * an APK update.
 */
@Immutable
data class FreeScreenItem(
  val id: String,
  val code: String = "",
  val title: String,
  val subtitle: String = "",
  val body: String = "",
  val badges: List<String> = emptyList(),
  val bullets: List<String> = emptyList(),
  val ctaLabel: String = "",
  val ctaUrl: String = "",
  val emoji: String = "",
  val premium: Boolean = false,
)

/** Admin-managed logo options for the in-app brand mark and launcher tiles. */
@Immutable
data class BrandLogoOption(
  val id: String,
  val name: String,
  val url: String = "",
  val premium: Boolean = false,
  val launcher: String = "", // "none" | "gold" | "ice" | "rose"
)
