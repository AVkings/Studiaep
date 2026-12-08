package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdminNoticeItem
import com.example.data.AppVersionInfo
import com.example.data.AuthGate
import com.example.data.BatchItem
import com.example.data.ChatMessageItem
import com.example.data.ChatThreadSummary
import com.example.data.CommunityPost
import com.example.data.CourseContentItem
import com.example.data.CourseProgress
import com.example.data.DownloadStore
import com.example.data.DownloadedMedia
import com.example.data.ForceMessageItem
import com.example.data.ForcePollResults
import com.example.data.FreeScreenItem
import com.example.data.GamificationState
import com.example.data.InboxMessageItem
import com.example.data.LatestBatchUpload
import com.example.data.LeaderboardEntry
import com.example.data.LearnerLookupItem
import com.example.data.LectureNoteItem
import com.example.data.LiveClassItem
import com.example.data.PlayMediaResult
import com.example.data.ProfileEffectPreset
import com.example.data.SessionStore
import com.example.data.StudiKitApiClient
import com.example.data.StudiKitRepository
import com.example.data.UserProfile
import com.example.data.UserSession
import com.example.notifications.NotificationHelper
import com.example.widget.StreakWidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class FolderBreadcrumb(
  val id: String,
  val title: String,
)

data class PlayerUiState(
  val loading: Boolean = false,
  val courseId: String = "",
  val contentId: String = "",
  val title: String = "",
  val vdcId: String = "",
  val customUrl: String = "",
  val customFileType: Int = 2,
  val media: PlayMediaResult? = null,
  val notes: List<LectureNoteItem> = emptyList(),
  val error: String? = null,
  val markedDone: Boolean = false,
)

data class PdfUiState(
  val loading: Boolean = false,
  val courseId: String = "",
  val contentId: String = "",
  val title: String = "",
  val customUrl: String = "",
  val pdfUrl: String = "",
  val pdfBytes: ByteArray? = null,
  val error: String? = null,
  val markedDone: Boolean = false,
)

data class FocusUiState(
  val focusMinutes: Int = 25,
  val breakMinutes: Int = 5,
  val remainingSeconds: Int = 25 * 60,
  val running: Boolean = false,
  val onBreak: Boolean = false,
)

data class AuthUiState(
  val otpStep: Int = 1, // 1 = phone, 2 = otp, 3 = profile
  val pendingMobile: String = "",
  val busy: Boolean = false,
  val error: String? = null,
  val info: String? = null,
  val showCodeFallback: Boolean = false,
)

data class AppUiState(
  val gate: AuthGate = AuthGate.Loading,
  val guestBrowse: Boolean = false,
  val editingOnboarding: Boolean = false,
  val auth: AuthUiState = AuthUiState(),
  val batches: List<BatchItem> = emptyList(),
  val batchesLoading: Boolean = false,
  val batchesError: String? = null,
  val progressByBatch: Map<String, CourseProgress> = emptyMap(),
  val leaderboard: List<LeaderboardEntry> = emptyList(),
  val posts: List<CommunityPost> = emptyList(),
  val communityLoading: Boolean = false,
  val communityError: String? = null,
  val activeBatch: BatchItem? = null,
  val folderTrail: List<FolderBreadcrumb> = emptyList(),
  val courseItems: List<CourseContentItem> = emptyList(),
  val courseLoading: Boolean = false,
  val courseError: String? = null,
  val liveClasses: List<LiveClassItem> = emptyList(),
  val liveLoading: Boolean = false,
  val liveType: String = "1",
  val player: PlayerUiState = PlayerUiState(),
  val pdf: PdfUiState = PdfUiState(),
  val focus: FocusUiState = FocusUiState(),
  val availableUpdate: AppVersionInfo? = null,
  val showUpdateDialog: Boolean = false,
  val profileEffects: List<ProfileEffectPreset> = emptyList(),
  val adminNotices: List<AdminNoticeItem> = emptyList(),
  val forceMessage: ForceMessageItem? = null,
  val forcePollResults: ForcePollResults = ForcePollResults(),
  val banned: Boolean = false,
  val bannedReason: String = "",
  val inboxItems: List<InboxMessageItem> = emptyList(),
  val threads: List<ChatThreadSummary> = emptyList(),
  val activeThread: ChatThreadSummary? = null,
  val threadMessages: List<ChatMessageItem> = emptyList(),
  val threadsLoading: Boolean = false,
  val messagesLoading: Boolean = false,
  val threadError: String? = null,
  val sendingMessage: Boolean = false,
  val learnerResults: List<LearnerLookupItem> = emptyList(),
  val learnersLoading: Boolean = false,
  val showTelegramDialog: Boolean = false,
  val showTelegramBanner: Boolean = false,
  val telegramUrlToOpen: String? = null,
  val showReportDialog: Boolean = false,
  val reportPrefillSubject: String = "",
  val reportBusy: Boolean = false,
  val showLeaderboardDialog: Boolean = false,
  val leaderboardBusy: Boolean = false,
  val latestEnrolledUpload: LatestBatchUpload? = null,
  val confettiTick: Int = 0,
  val blooperIndex: Int = 0,
  val brandLogo: String = "",
  val brandLogoName: String = "StudiKitEZ",
  val activeScreenCode: String = "",
  val openScreenRequest: Int = 0,
  val downloadProgress: Map<String, Float> = emptyMap(),
  val boopCount: Int = 0,
  val toastMessage: String? = null,
  val openMsgsRequest: Int = 0,
  val downloadsBusy: Boolean = false,
  val freeScreens: List<FreeScreenItem> = emptyList(),
  val freeScreensLoading: Boolean = false,
  val freeScreensError: String? = null,
) {
  val unreadAlertsCount: Int
    get() = adminNotices.size + inboxItems.count { !it.read }

  val currentBlooper: String
    get() = STUDY_BLOOPERS[blooperIndex % STUDY_BLOOPERS.size]
}

private val STUDY_BLOOPERS = listOf(
  "Blooper #1: Opened a 2-hour lecture at 2x speed. Now your brain thinks in chipmunk.",
  "Blooper #2: Highlighted 98% of the PDF. Congratulations, the whole textbook is now neon.",
  "Blooper #3: Said 'just 5 mins of scrolling' at 9:00 PM. Next lecture started at 1:47 AM.",
  "Blooper #4: Studied hard for 18 minutes, rewarded self with a 4-hour documentary on snails.",
  "Blooper #5: Confidently solved the question... using the formula from last chapter's meme.",
  "Blooper #6: Kept 14 tabs of notes open so your RAM feels as stressed as exam week.",
  "Blooper #7: Told yourself you'll wake up at 5 AM to revise. Snooze button filed a restraining order.",
  "Blooper #8: Wrote 'IMPORTANT!!' in the margin, forgot why 30 seconds later.",
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val store = SessionStore(application.applicationContext)
  private val api = StudiKitApiClient()
  private val repo = StudiKitRepository(api, store)

  private val _ui = MutableStateFlow(AppUiState())
  val ui: StateFlow<AppUiState> = _ui.asStateFlow()

  val darkMode: StateFlow<Boolean> = repo.darkModeFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  val enrolledIds: StateFlow<List<String>> = repo.enrolledIdsFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val mainBatchId: StateFlow<String> = repo.mainBatchFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

  val activityMap: StateFlow<Map<String, Int>> = repo.activityFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

  val focusSessionsToday: StateFlow<Int> = repo.focusSessionsTodayFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  val sessionFlow: StateFlow<UserSession> = repo.sessionFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSession())

  val themeStyle: StateFlow<String> = repo.themeStyleFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

  val themeAccent: StateFlow<String> = repo.themeAccentFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

  val appIcon: StateFlow<String> = repo.appIconFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

  val brandLogo: StateFlow<String> = repo.brandLogoFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

  val brandLogoName: StateFlow<String> = repo.brandLogoNameFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "StudiKitEZ")

  private val _downloads = MutableStateFlow<List<DownloadedMedia>>(emptyList())
  val downloads: StateFlow<List<DownloadedMedia>> = _downloads.asStateFlow()

  private var downloadJob: Job? = null

  private var focusJob: Job? = null
  private var chatPollJob: Job? = null
  private var appPresenceJob: Job? = null
  private var alertsPollJob: Job? = null
  private var alertsRefreshJob: Job? = null
  private var appInForeground = false

  init {
    bootstrap()
    refreshDownloads()
    viewModelScope.launch {
      repo.sessionFlow.collect { session ->
        if (!session.isSignedIn) {
          appPresenceJob?.cancel()
          appPresenceJob = null
          alertsPollJob?.cancel()
          alertsPollJob = null
        } else if (appInForeground) {
          startAppPresenceHeartbeat(session)
          startAlertsPolling()
        }
      }
    }
  }

  fun bootstrap() {
    viewModelScope.launch {
      _ui.update { it.copy(gate = AuthGate.Loading) }
      val gate = repo.bootstrapGate()
      _ui.update { it.copy(gate = gate) }
      runCatching { repo.getProfileEffects() }
        .onSuccess { effects -> _ui.update { it.copy(profileEffects = effects) } }
        .onFailure { Log.w("StudiKitEZ", "Could not load premium profile effects", it) }
      loadBatches(force = false)
      checkForAppUpdate()
      loadFreeScreens()
      if (gate is AuthGate.Ready) {
        startAppPresenceHeartbeat(gate.session)
        onReadyStateSynced(gate.profile)
        _ui.update { it.copy(banned = gate.profile.banned, bannedReason = if (gate.profile.banned) "Your account has been suspended." else "") }
        if (!gate.profile.banned) refreshAlertsAndMessages()
      } else if (gate is AuthGate.NeedsOnboarding) {
        startAppPresenceHeartbeat(gate.session)
      }
    }
  }

  fun saveProfileName(displayName: String) {
    viewModelScope.launch {
      runCatching { repo.updateProfileName(displayName) }
        .onSuccess { profile ->
          val g = _ui.value.gate
          val nextGate = if (g is AuthGate.Ready) {
            val name = profile?.displayName?.ifBlank { displayName.trim() } ?: displayName.trim()
            g.copy(
              session = g.session.copy(displayName = name),
              profile = profile ?: g.profile.copy(displayName = name),
            )
          } else g
          _ui.update { it.copy(gate = nextGate, toastMessage = "Profile name updated") }
          loadCommunity()
        }
        .onFailure { error ->
          _ui.update { it.copy(toastMessage = error.message ?: "Could not update profile name") }
        }
    }
  }

  fun saveProfileStyle(profileEffect: String, nameColor: String) {
    viewModelScope.launch {
      runCatching { repo.saveProfileStyle(profileEffect, nameColor) }
        .onSuccess { profile ->
          val gate = _ui.value.gate
          val nextGate = when (gate) {
            is AuthGate.Ready -> gate.copy(profile = profile ?: gate.profile.copy(profileEffect = profileEffect, nameColor = nameColor))
            is AuthGate.NeedsOnboarding -> gate.copy(profile = profile ?: gate.profile?.copy(profileEffect = profileEffect, nameColor = nameColor))
            else -> gate
          }
          _ui.update { it.copy(gate = nextGate, toastMessage = "Premium profile style updated") }
          loadCommunity()
        }
        .onFailure { error ->
          Log.w("StudiKitEZ", "Could not save premium profile style", error)
          _ui.update { it.copy(toastMessage = error.message ?: "Could not save profile style") }
        }
    }
  }

  fun clearToast() {
    _ui.update { it.copy(toastMessage = null) }
  }

  fun setDarkMode(enabled: Boolean) {
    viewModelScope.launch { repo.setDarkMode(enabled) }
  }

  fun setThemeStyle(id: String) {
    viewModelScope.launch { repo.setThemeStyle(id) }
  }

  fun setThemeAccent(id: String) {
    viewModelScope.launch { repo.setThemeAccent(id) }
  }

  fun setAppIcon(id: String) {
    viewModelScope.launch { repo.setAppIcon(id) }
    _ui.update { it.copy(toastMessage = "Launcher icon updates when you leave the app") }
  }

  fun requestOpenMessages() {
    _ui.update { it.copy(openMsgsRequest = it.openMsgsRequest + 1) }
  }

  // ---- Free screens (remote content pages) ----

  fun loadFreeScreens() {
    if (_ui.value.freeScreensLoading) return
    viewModelScope.launch {
      _ui.update { it.copy(freeScreensLoading = true, freeScreensError = null) }
      runCatching { repo.getFreeScreens() }
        .onSuccess { screens ->
          _ui.update { it.copy(freeScreens = screens, freeScreensLoading = false) }
        }
        .onFailure { error ->
          _ui.update {
            it.copy(
              freeScreensLoading = false,
              freeScreensError = error.message ?: "Could not load fresh screens",
            )
          }
        }
    }
  }

  // ---- In-app media downloads (vault stays inside the app sandbox) ----

  fun refreshDownloads() {
    _downloads.value = DownloadStore.list(getApplication())
  }

  fun downloadMedia(url: String, title: String, type: String) {
    if (url.isBlank()) return
    downloadJob?.cancel()
    downloadJob = viewModelScope.launch {
      _ui.update { it.copy(downloadsBusy = true, toastMessage = "Downloading “$title”…") }
      runCatching { DownloadStore.save(getApplication(), url, title, type) }
        .onSuccess { item ->
          refreshDownloads()
          _ui.update {
            it.copy(
              downloadsBusy = false,
              toastMessage = "Saved to My Downloads · ${item.title}",
            )
          }
        }
        .onFailure { error ->
          _ui.update { it.copy(downloadsBusy = false, toastMessage = error.message ?: "Download failed") }
        }
    }
  }

  fun deleteDownload(item: DownloadedMedia) {
    DownloadStore.delete(getApplication(), item)
    refreshDownloads()
    _ui.update { it.copy(toastMessage = "Removed ${item.title}") }
  }

  /** Loads a downloaded file into the existing in-app viewers and reports the route to open. */
  fun openDownloaded(item: DownloadedMedia, onRoute: (String) -> Unit) {
    if (item.isPdf) {
      val bytes = runCatching { DownloadStore.readBytes(item) }.getOrNull()
      if (bytes == null || bytes.isEmpty()) {
        _ui.update { it.copy(toastMessage = "This PDF is missing from storage") }
        return
      }
      _ui.update {
        it.copy(
          pdf = PdfUiState(
            loading = false,
            title = item.title,
            pdfUrl = item.path,
            pdfBytes = bytes,
            markedDone = true,
          )
        )
      }
      onRoute("pdf")
    } else {
      _ui.update {
        it.copy(
          player = PlayerUiState(
            loading = false,
            title = item.title,
            media = PlayMediaResult(
              fileUrl = Uri.fromFile(File(item.path)).toString(),
              fileType = 2,
              title = item.title,
              downloadLinks = emptyList(),
            ),
            markedDone = true,
          )
        )
      }
      onRoute("player")
    }
  }

  fun openSupportChat() {
    viewModelScope.launch {
      val threads = _ui.value.threads.ifEmpty {
        runCatching { repo.getMyThreads() }.getOrDefault(emptyList())
      }
      if (_ui.value.threads.isEmpty() && threads.isNotEmpty()) {
        _ui.update { it.copy(threads = threads) }
      }
      val support = threads.firstOrNull {
        it.kind.equals("support", true) || it.kind.equals("community", true)
      }
      if (support != null) {
        requestOpenMessages()
        openThread(support)
      } else {
        requestOpenMessages()
        _ui.update {
          it.copy(toastMessage = "No live support thread yet — send us a report and we'll reply in Messages.")
        }
      }
    }
  }

  fun enterGuestPreview() {
    _ui.update { it.copy(guestBrowse = true) }
    if (_ui.value.batches.isEmpty()) loadBatches(force = false)
  }

  fun exitGuestPreviewToLogin() {
    _ui.update { it.copy(guestBrowse = false, auth = AuthUiState()) }
  }

  // ---- Phone OTP Auth ----

  fun sendOtp(rawMobile: String) {
    viewModelScope.launch {
      _ui.update { it.copy(auth = it.auth.copy(busy = true, error = null, info = null)) }
      runCatching { repo.sendOtp(rawMobile) }
        .onSuccess { mobile ->
          _ui.update {
            it.copy(
              auth = it.auth.copy(
                busy = false,
                otpStep = 2,
                pendingMobile = mobile,
                info = "OTP sent to +91 $mobile",
              )
            )
          }
        }
        .onFailure { e ->
          _ui.update { it.copy(auth = it.auth.copy(busy = false, error = e.message ?: "Failed to send OTP")) }
        }
    }
  }

  fun backToPhoneStep() {
    _ui.update { it.copy(auth = it.auth.copy(otpStep = 1, error = null, info = null)) }
  }

  fun verifyOtp(otp: String) {
    val mobile = _ui.value.auth.pendingMobile
    viewModelScope.launch {
      _ui.update { it.copy(auth = it.auth.copy(busy = true, error = null, info = null)) }
      runCatching { repo.verifyOtp(mobile, otp) }
        .onSuccess { gate ->
          val nextStep = if (gate is AuthGate.NeedsPhoneProfile) 3 else 1
          _ui.update {
            it.copy(
              gate = gate,
              guestBrowse = false,
              auth = it.auth.copy(busy = false, otpStep = nextStep, error = null),
            )
          }
          onAuthGateUpdated(gate)
        }
        .onFailure { e ->
          _ui.update { it.copy(auth = it.auth.copy(busy = false, error = e.message ?: "Invalid OTP")) }
        }
    }
  }

  fun saveNewPhoneProfile(name: String, email: String) {
    viewModelScope.launch {
      _ui.update { it.copy(auth = it.auth.copy(busy = true, error = null)) }
      runCatching { repo.saveNewPhoneProfile(name, email) }
        .onSuccess { gate ->
          _ui.update { it.copy(gate = gate, auth = AuthUiState()) }
          onAuthGateUpdated(gate)
        }
        .onFailure { e ->
          _ui.update { it.copy(auth = it.auth.copy(busy = false, error = e.message ?: "Could not save profile")) }
        }
    }
  }

  // ---- Google Browser /app-auth ----

  suspend fun createAppAuthLaunchUri(): Uri = repo.buildAppAuthUrl()

  fun toggleCodeFallback(show: Boolean) {
    _ui.update { it.copy(auth = it.auth.copy(showCodeFallback = show, error = null)) }
  }

  fun handleIncomingDeepLink(uri: Uri) {
    if (uri.scheme != "studikitesz" || uri.host != "auth") return
    viewModelScope.launch {
      _ui.update { it.copy(auth = it.auth.copy(busy = true, error = null, info = "Completing sign-in…")) }
      runCatching { repo.handleAppAuthRedirect(uri) }
        .onSuccess { gate ->
          _ui.update {
            it.copy(
              gate = gate,
              guestBrowse = false,
              auth = AuthUiState(),
              toastMessage = "Signed in with Google",
            )
          }
          onAuthGateUpdated(gate)
        }
        .onFailure { e ->
          _ui.update {
            it.copy(
              auth = it.auth.copy(
                busy = false,
                error = e.message ?: "Google sign-in failed",
                info = null,
              )
            )
          }
        }
    }
  }

  fun submitManualAppCode(code: String) {
    viewModelScope.launch {
      _ui.update { it.copy(auth = it.auth.copy(busy = true, error = null, info = "Verifying code…")) }
      runCatching { repo.exchangeAppCode(code) }
        .onSuccess { gate ->
          _ui.update {
            it.copy(
              gate = gate,
              guestBrowse = false,
              auth = AuthUiState(),
              toastMessage = "Signed in with Google",
            )
          }
          onAuthGateUpdated(gate)
        }
        .onFailure { e ->
          _ui.update {
            it.copy(
              auth = it.auth.copy(
                busy = false,
                error = e.message ?: "Invalid or expired code",
                info = null,
              )
            )
          }
        }
    }
  }

  private fun onAuthGateUpdated(gate: AuthGate) {
    if (_ui.value.batches.isEmpty()) loadBatches(force = false)
    if (gate is AuthGate.Ready) {
      onReadyStateSynced(gate.profile)
    }
  }

  private fun onReadyStateSynced(profile: UserProfile) {
    refreshWidgetFromProfile(profile)
    refreshDashboardProgress(profile)
    loadCommunity()
    refreshAlertsAndMessages()
    syncLatestEnrolledUploadForWidget(profile)
    viewModelScope.launch {
      val showTg = repo.shouldShowTelegramPrompt(profile)
      _ui.update {
        it.copy(
          showTelegramBanner = !profile.telegramVerified,
          showTelegramDialog = showTg,
        )
      }
    }
  }

  private fun refreshWidgetFromProfile(profile: UserProfile?) {
    if (profile == null) return
    val enrolled = profile.onboarding.batches.ifEmpty { enrolledIds.value }
    StreakWidgetProvider.saveAndRefresh(
      context = getApplication(),
      streak = profile.gamification.streakCurrent,
      xp = profile.gamification.xp,
      dailyMinutes = profile.onboarding.dailyMinutes,
      enrolledIds = enrolled,
      batches = _ui.value.batches,
    )
  }

  private fun syncLatestEnrolledUploadForWidget(profile: UserProfile? = (_ui.value.gate as? AuthGate.Ready)?.profile) {
    val enrolled = profile?.onboarding?.batches?.ifEmpty { enrolledIds.value } ?: enrolledIds.value
    if (enrolled.isEmpty()) return
    viewModelScope.launch {
      val catalog = _ui.value.batches.ifEmpty { runCatching { repo.getBatches(false) }.getOrDefault(emptyList()) }
      refreshWidgetFromProfile(profile)
      val latest = repo.fetchLatestEnrolledUpload(enrolled, catalog) ?: return@launch
      _ui.update { it.copy(latestEnrolledUpload = latest) }
      StreakWidgetProvider.saveLatestUpload(getApplication(), latest)
      val key = "drop_${latest.batchId}_${latest.entityId}_${latest.itemTitle.hashCode()}"
      val fresh = repo.filterUnnotifiedIds(listOf(key))
      if (fresh.isNotEmpty() && NotificationHelper.hasPermission(getApplication())) {
        val shown = NotificationHelper.showContentDropNotice(
          getApplication(),
          key,
          "New ${if (latest.itemType == "pdf") "notes" else "lecture"} · ${latest.batchTitle}",
          latest.itemTitle,
        )
        if (shown) repo.markNotifiedIds(fresh)
      }
    }
  }

  // ---- Onboarding ----

  fun startEditOnboarding() {
    if (_ui.value.batches.isEmpty()) loadBatches(force = false)
    _ui.update { it.copy(editingOnboarding = true) }
  }

  fun cancelEditOnboarding() {
    _ui.update { it.copy(editingOnboarding = false) }
  }

  fun saveOnboarding(
    displayName: String,
    contactMobile: String,
    batchIds: List<String>,
    goal: String,
    dailyMinutes: Int,
    level: String,
    reminders: Boolean,
  ) {
    viewModelScope.launch {
      _ui.update { it.copy(auth = it.auth.copy(busy = true, error = null)) }
      runCatching {
        repo.saveOnboarding(displayName, contactMobile, batchIds, goal, dailyMinutes, level, reminders)
      }.onSuccess { savedOnboarding ->
        val freshGate = repo.bootstrapGate()
        val finalGate = if (freshGate is AuthGate.Ready) {
          freshGate
        } else {
          val s = sessionFlow.value
          AuthGate.Ready(
            s.copy(displayName = displayName),
            UserProfile(
              uid = s.uid,
              displayName = displayName,
              email = s.email,
              mobile = s.mobile,
              contactMobile = savedOnboarding.contactMobile,
              provider = s.provider,
              onboarding = savedOnboarding,
            ),
          )
        }
        _ui.update {
          it.copy(
            gate = finalGate,
            editingOnboarding = false,
            auth = AuthUiState(),
            toastMessage = "${savedOnboarding.batches.size} batch(es) synced!",
          )
        }
        if (finalGate is AuthGate.Ready) {
          onReadyStateSynced(finalGate.profile)
        }
      }.onFailure { e ->
        _ui.update { it.copy(auth = it.auth.copy(busy = false, error = e.message ?: "Could not save onboarding")) }
      }
    }
  }

  fun signOut() {
    chatPollJob?.cancel()
    appPresenceJob?.cancel()
    appPresenceJob = null
    viewModelScope.launch {
      repo.signOut()
      StreakWidgetProvider.saveAndRefresh(getApplication(), 0, 0, 30)
      _ui.update {
        AppUiState(
          gate = AuthGate.Unauthenticated,
          batches = it.batches,
        )
      }
    }
  }

  // ---- Batches & Dashboard ----

  fun loadBatches(force: Boolean = false) {
    viewModelScope.launch {
      _ui.update { it.copy(batchesLoading = true, batchesError = null) }
      runCatching { repo.getBatches(force) }
        .onSuccess { list ->
          _ui.update { it.copy(batches = list, batchesLoading = false) }
          syncLatestEnrolledUploadForWidget()
        }
        .onFailure { e ->
          _ui.update { it.copy(batchesLoading = false, batchesError = e.message ?: "Catalog unavailable") }
        }
    }
  }

  fun refreshDashboardProgress(profile: UserProfile? = (_ui.value.gate as? AuthGate.Ready)?.profile) {
    val ids = profile?.onboarding?.batches?.ifEmpty { enrolledIds.value } ?: enrolledIds.value
    if (ids.isEmpty()) return
    viewModelScope.launch {
      val map = linkedMapOf<String, CourseProgress>()
      ids.take(8).forEach { id ->
        map[id] = repo.getCourseProgress(id)
      }
      _ui.update { it.copy(progressByBatch = map) }
    }
  }

  fun setMainBatch(batchId: String) {
    viewModelScope.launch {
      repo.setMainBatch(batchId)
      _ui.update { it.copy(toastMessage = "Main batch updated") }
    }
  }

  fun toggleEnroll(batchId: String) {
    viewModelScope.launch {
      repo.toggleEnrolledBatch(batchId)
      _ui.update { it.copy(toastMessage = "Batch list updated") }
    }
  }

  // ---- Batch Detail & Folders ----

  fun openBatch(batch: BatchItem) {
    _ui.update {
      it.copy(
        activeBatch = batch,
        folderTrail = emptyList(),
        courseItems = emptyList(),
        courseLoading = true,
        courseError = null,
        liveClasses = emptyList(),
      )
    }
    loadFolder(batch.id, "0")
    loadLiveClasses(batch.id, _ui.value.liveType)
  }

  fun openFolder(folder: CourseContentItem) {
    val batchId = _ui.value.activeBatch?.id ?: folder.courseId
    val trail = _ui.value.folderTrail + FolderBreadcrumb(folder.entityId, folder.title)
    _ui.update { it.copy(folderTrail = trail, courseLoading = true, courseError = null) }
    loadFolder(batchId, folder.entityId)
  }

  fun navigateToBreadcrumb(index: Int) {
    val batchId = _ui.value.activeBatch?.id ?: return
    val nextTrail = if (index < 0) emptyList() else _ui.value.folderTrail.take(index + 1)
    val folderId = nextTrail.lastOrNull()?.id ?: "0"
    _ui.update { it.copy(folderTrail = nextTrail, courseLoading = true, courseError = null) }
    loadFolder(batchId, folderId)
  }

  private fun loadFolder(courseId: String, folderId: String) {
    viewModelScope.launch {
      runCatching { repo.getCourseContent(courseId, folderId) }
        .onSuccess { list ->
          _ui.update { it.copy(courseItems = list, courseLoading = false, courseError = null) }
        }
        .onFailure { e ->
          _ui.update { it.copy(courseLoading = false, courseError = e.message ?: "Could not load folder") }
        }
    }
  }

  fun loadLiveClasses(courseId: String, type: String) {
    viewModelScope.launch {
      _ui.update { it.copy(liveType = type, liveLoading = true) }
      runCatching { repo.getLiveClasses(courseId, type) }
        .onSuccess { list ->
          _ui.update { it.copy(liveClasses = list, liveLoading = false) }
        }
        .onFailure {
          _ui.update { it.copy(liveClasses = emptyList(), liveLoading = false) }
        }
    }
  }

  // ---- Video Player & PDF Notes ----

  fun openVideoLecture(
    courseId: String,
    contentId: String,
    vdcId: String,
    title: String,
    forceRefresh: Boolean = false,
    customUrl: String = "",
    customFileType: Int = 2,
  ) {
    viewModelScope.launch {
      _ui.update {
        it.copy(
          player = PlayerUiState(
            loading = true,
            courseId = courseId,
            contentId = contentId,
            title = title,
            vdcId = vdcId,
            customUrl = customUrl,
            customFileType = customFileType,
          )
        )
      }
      runCatching { repo.openMedia(courseId, contentId, vdcId, title, forceRefresh, customUrl, customFileType) }
        .onSuccess { res ->
          val notes = repo.getLectureNotes(courseId, contentId)
          val doneAlready = _ui.value.progressByBatch[courseId]?.watched?.get(contentId)?.done == true
          _ui.update {
            it.copy(
              player = it.player.copy(
                loading = false,
                title = res.title.ifBlank { title },
                media = res,
                notes = notes,
                markedDone = doneAlready,
                error = null,
              )
            )
          }
          // Record view start
          repo.markLessonProgress(courseId, contentId, res.title, "video", pct = 10, done = false)
        }
        .onFailure { e ->
          _ui.update {
            it.copy(player = it.player.copy(loading = false, error = e.message ?: "Could not open lecture"))
          }
        }
    }
  }

  fun openPdfDocument(
    courseId: String,
    contentId: String,
    vdcId: String,
    title: String,
    customUrl: String = "",
  ) {
    viewModelScope.launch {
      _ui.update {
        it.copy(
          pdf = PdfUiState(
            loading = true,
            courseId = courseId,
            contentId = contentId,
            title = title,
            customUrl = customUrl,
          )
        )
      }
      runCatching {
        val media = repo.openMedia(
          courseId = courseId,
          contentId = contentId,
          vdcId = vdcId,
          title = title,
          customUrl = customUrl,
          customFileType = 1,
        )
        val bytes = repo.downloadPdfBytes(media.fileUrl)
        media to bytes
      }.onSuccess { (media, bytes) ->
        val doneAlready = _ui.value.progressByBatch[courseId]?.watched?.get(contentId)?.done == true
        _ui.update {
          it.copy(
            pdf = it.pdf.copy(
              loading = false,
              title = media.title.ifBlank { title },
              pdfUrl = media.fileUrl,
              pdfBytes = bytes,
              markedDone = doneAlready,
              error = null,
            )
          )
        }
        repo.markLessonProgress(courseId, contentId, media.title, "pdf", pct = 25, page = 1, done = false)
      }.onFailure { e ->
        _ui.update {
          it.copy(pdf = it.pdf.copy(loading = false, error = e.message ?: "Could not open PDF notes"))
        }
      }
    }
  }

  fun markLessonCompleted(courseId: String, contentId: String, title: String, type: String) {
    viewModelScope.launch {
      val updatedGamification = repo.markLessonProgress(
        courseId = courseId,
        contentId = contentId,
        title = title,
        type = type,
        pct = 100,
        done = true,
      )
      applyGamificationUpdate(updatedGamification)
      _ui.update { state ->
        state.copy(
          player = if (state.player.contentId == contentId) state.player.copy(markedDone = true) else state.player,
          pdf = if (state.pdf.contentId == contentId) state.pdf.copy(markedDone = true) else state.pdf,
          toastMessage = if (type == "pdf") "+5 XP · Notes completed!" else "+10 XP · Lesson completed!",
        )
      }
      refreshDashboardProgress()
    }
  }

  fun addLectureNote(text: String) {
    val p = _ui.value.player
    if (text.isBlank() || p.courseId.isBlank() || p.contentId.isBlank()) return
    viewModelScope.launch {
      runCatching { repo.addLectureNote(p.courseId, p.contentId, p.notes, text) }
        .onSuccess { updated ->
          _ui.update { it.copy(player = it.player.copy(notes = updated), toastMessage = "Note saved") }
        }
        .onFailure { e ->
          _ui.update { it.copy(toastMessage = e.message ?: "Sign in to save notes") }
        }
    }
  }

  private fun applyGamificationUpdate(g: GamificationState?) {
    if (g == null) return
    val currentGate = _ui.value.gate
    if (currentGate is AuthGate.Ready) {
      val updatedProfile = currentGate.profile.copy(gamification = g)
      _ui.update {
        it.copy(
          gate = currentGate.copy(profile = updatedProfile),
          confettiTick = it.confettiTick + 1,
        )
      }
      refreshWidgetFromProfile(updatedProfile)
    }
  }

  // ---- Community & Focus Timer ----

  fun loadCommunity() {
    viewModelScope.launch {
      _ui.update { it.copy(communityLoading = true, communityError = null) }
      val lb = runCatching { repo.getLeaderboard() }.getOrDefault(emptyList())
      val posts = runCatching { repo.getCommunityPosts() }.getOrDefault(emptyList())
      _ui.update {
        it.copy(
          leaderboard = lb,
          posts = posts,
          communityLoading = false,
        )
      }
    }
  }

  fun publishPost(title: String, body: String) {
    if (body.isBlank()) return
    val premiumProfile = (_ui.value.gate as? AuthGate.Ready)?.profile
      ?.takeIf { it.hasPremiumAccess() }
    val premiumActive = premiumProfile != null
    viewModelScope.launch {
      runCatching {
        repo.createPost(
          title = title.trim(),
          body = body.trim(),
          profileEffect = premiumProfile?.profileEffect ?: "none",
          nameColor = premiumProfile?.nameColor.orEmpty(),
          premiumActive = premiumActive,
        )
      }
        .onSuccess {
          _ui.update { it.copy(toastMessage = "Post published") }
          loadCommunity()
        }
        .onFailure { e ->
          _ui.update { it.copy(toastMessage = e.message ?: "Could not publish post") }
        }
    }
  }

  fun votePoll(postId: String, optionId: String) {
    viewModelScope.launch {
      runCatching { repo.voteOnPoll(postId, optionId) }
        .onSuccess {
          _ui.update { state ->
            val updatedPosts = state.posts.map { p ->
              if (p.id == postId) p.copy(myVoteOptionId = optionId) else p
            }
            state.copy(posts = updatedPosts, toastMessage = "Vote recorded")
          }
        }
        .onFailure { e ->
          _ui.update { it.copy(toastMessage = e.message ?: "Sign in to vote") }
        }
    }
  }

  fun selectFocusMode(minutes: Int) {
    val breakMin = when (minutes) {
      50 -> 10
      90 -> 15
      else -> 5
    }
    focusJob?.cancel()
    _ui.update {
      it.copy(
        focus = FocusUiState(
          focusMinutes = minutes,
          breakMinutes = breakMin,
          remainingSeconds = minutes * 60,
          running = false,
          onBreak = false,
        )
      )
    }
  }

  fun toggleFocusTimer() {
    val current = _ui.value.focus
    if (current.running) {
      focusJob?.cancel()
      _ui.update { it.copy(focus = it.focus.copy(running = false)) }
      return
    }
    _ui.update { it.copy(focus = it.focus.copy(running = true)) }
    focusJob?.cancel()
    focusJob = viewModelScope.launch {
      while (_ui.value.focus.running) {
        delay(1000L)
        val f = _ui.value.focus
        if (!f.running) break
        if (f.remainingSeconds > 1) {
          _ui.update { it.copy(focus = f.copy(remainingSeconds = f.remainingSeconds - 1)) }
        } else {
          if (!f.onBreak) {
            val g = repo.recordFocusCompletion()
            applyGamificationUpdate(g)
            _ui.update {
              it.copy(
                focus = f.copy(
                  onBreak = true,
                  running = false,
                  remainingSeconds = f.breakMinutes * 60,
                ),
                toastMessage = "+15 XP · Focus session complete! Time for a ${f.breakMinutes}m break.",
              )
            }
          } else {
            _ui.update {
              it.copy(
                focus = f.copy(
                  onBreak = false,
                  running = false,
                  remainingSeconds = f.focusMinutes * 60,
                ),
                toastMessage = "Break complete — ready for another round!",
              )
            }
          }
          break
        }
      }
    }
  }

  fun resetFocusTimer() {
    focusJob?.cancel()
    _ui.update {
      val f = it.focus
      it.copy(
        focus = f.copy(
          running = false,
          onBreak = false,
          remainingSeconds = f.focusMinutes * 60,
        )
      )
    }
  }

  // ---- App Version Updates ----

  fun checkForAppUpdate(userInitiated: Boolean = false) {
    viewModelScope.launch {
      val update = repo.checkAppUpdate()
      if (update != null) {
        _ui.update { it.copy(availableUpdate = update, showUpdateDialog = true) }
        val key = "app_ver_${update.versionCode}"
        val fresh = repo.filterUnnotifiedIds(listOf(key))
        if (fresh.isNotEmpty()) {
          NotificationHelper.showAppUpdateNotice(
            context = getApplication(),
            versionName = update.version.ifBlank { "${update.versionCode}" },
            notes = update.notes,
          )
          repo.markNotifiedIds(fresh)
        }
      } else if (userInitiated) {
        _ui.update { it.copy(toastMessage = "You're on the latest version (v1.1)") }
      }
    }
  }

  fun openUpdateDialog() {
    if (_ui.value.availableUpdate != null) {
      _ui.update { it.copy(showUpdateDialog = true) }
    }
  }

  // Compulsory update: cannot be dismissed.
  fun dismissUpdateDialog() { /* no-op */ }

  // ---- Admin Notifications & Messaging System ----

  fun refreshAlertsAndMessages() {
    if (alertsRefreshJob?.isActive == true) return
    alertsRefreshJob = viewModelScope.launch {
      _ui.update { it.copy(threadsLoading = true) }
      val notices = repo.getActiveNotices()
      val inbox = repo.getInbox()
      val threads = repo.getMyThreads()
      val currentForceMessage = _ui.value.forceMessage
      val forceMessage = runCatching { repo.getForceMessage() }.getOrElse { error ->
        Log.w("StudiKitEZ", "Could not refresh the active force message", error)
        currentForceMessage
      }
      val forcePollResults = if (forceMessage?.poll != null) {
        runCatching { repo.getForcePollResults() }.getOrElse { error ->
          Log.w("StudiKitEZ", "Could not refresh force poll results", error)
          _ui.value.forcePollResults
        }
      } else ForcePollResults()
      _ui.update {
        it.copy(
          adminNotices = notices,
          inboxItems = inbox,
          threads = threads,
          threadsLoading = false,
          forceMessage = forceMessage,
          forcePollResults = forcePollResults,
        )
      }

      val candidateIds = notices.map { "notice_${it.id}" } + inbox.filter { !it.read }.map { "inbox_${it.id}" }
      val recentThreads = threads.filter {
        it.lastAt > 0L && System.currentTimeMillis() - it.lastAt < 48L * 60L * 60L * 1000L &&
          it.lastText.isNotBlank()
      }
      val threadCandidates = recentThreads.map { "thread_${it.id}_${it.lastAt}" }
      val unnotified = repo.filterUnnotifiedIds(candidateIds + threadCandidates)
      if (unnotified.isNotEmpty() && NotificationHelper.hasPermission(getApplication())) {
        val shownIds = mutableListOf<String>()
        notices.filter { unnotified.contains("notice_${it.id}") }.forEach { notice ->
          if (NotificationHelper.showAdminNotice(getApplication(), notice.id, notice.title, notice.body)) {
            shownIds += "notice_${notice.id}"
          }
        }
        inbox.filter { !it.read && unnotified.contains("inbox_${it.id}") }.forEach { message ->
          if (NotificationHelper.showAdminNotice(
            getApplication(),
            message.id,
            "New message from ${message.fromName}",
            message.text,
          )) {
            shownIds += "inbox_${message.id}"
          }
        }
        recentThreads.filter { unnotified.contains("thread_${it.id}_${it.lastAt}") }.forEach { thread ->
          if (NotificationHelper.showMessageNotice(
            getApplication(),
            thread.id,
            thread.title.ifBlank { "StudiKitEZ chat" },
            thread.lastText,
          )) {
            shownIds += "thread_${thread.id}_${thread.lastAt}"
          }
        }
        repo.markNotifiedIds(shownIds)
      }
    }
  }

  fun dismissForceMessage() {
    refreshAlertsAndMessages()
  }

  fun voteForcePoll(optionId: String) {
    viewModelScope.launch {
      runCatching { repo.voteForcePoll(optionId) }
        .onSuccess { results -> _ui.update { it.copy(forcePollResults = results) } }
        .onFailure { error ->
          Log.w("StudiKitEZ", "Could not submit force poll vote", error)
          _ui.update { it.copy(toastMessage = "Your answer could not be saved. Try again.") }
        }
    }
  }

  fun refreshForegroundState() {
    val ready = _ui.value.gate as? AuthGate.Ready ?: return
    viewModelScope.launch {
      runCatching { repo.fetchUserProfile(ready.session) }
        .onSuccess { profile ->
          if (profile == null) return@onSuccess
          if (profile.banned) {
            appPresenceJob?.cancel()
            appPresenceJob = null
            val label = profile.mobile.takeIf { it.isNotBlank() }?.let { "+91 $it" }
              ?: profile.email.ifBlank { "This account" }
            _ui.update { it.copy(gate = AuthGate.Banned(label), banned = true, bannedReason = "Your account has been suspended.") }
          } else {
            _ui.update {
              val currentGate = it.gate as? AuthGate.Ready ?: return@update it
              it.copy(gate = currentGate.copy(profile = profile), banned = false, bannedReason = "")
            }
            refreshAlertsAndMessages()
          }
        }
        .onFailure {
          _ui.update { it.copy(toastMessage = "Could not refresh account status. Check your connection.") }
        }
    }
  }

  fun onAppForeground() {
    appInForeground = true
    refreshForegroundState()
    startAlertsPolling()
    if (sessionFlow.value.isSignedIn) startAppPresenceHeartbeat(sessionFlow.value)
  }

  fun onAppBackground() {
    appInForeground = false
    appPresenceJob?.cancel()
    appPresenceJob = null
    alertsPollJob?.cancel()
    alertsPollJob = null
  }

  private fun startAlertsPolling() {
    if (!sessionFlow.value.isSignedIn || alertsPollJob?.isActive == true) return
    alertsPollJob = viewModelScope.launch {
      while (appInForeground) {
        delay(30_000L)
        if (appInForeground) refreshAlertsAndMessages()
      }
    }
  }

  private fun startAppPresenceHeartbeat(session: UserSession) {
    if (!appInForeground || !session.isSignedIn || appPresenceJob?.isActive == true) return
    appPresenceJob = viewModelScope.launch {
      while (appInForeground) {
        runCatching { repo.recordAppPresence(session) }
          .onFailure { Log.w("StudiKitEZ", "App presence heartbeat failed", it) }
        delay(60_000L)
      }
    }
  }

  fun dismissAdminNotice(noticeId: String) {
    viewModelScope.launch {
      _ui.update { state ->
        state.copy(adminNotices = state.adminNotices.filterNot { it.id == noticeId })
      }
      repo.dismissNotice(noticeId)
    }
  }

  fun openThread(thread: ChatThreadSummary) {
    _ui.update {
      it.copy(
        activeThread = thread,
        threadMessages = emptyList(),
        messagesLoading = true,
        threadError = null,
      )
    }
    chatPollJob?.cancel()
    chatPollJob = viewModelScope.launch {
      while (true) {
        runCatching { repo.getThreadMessages(thread.id) }
          .onSuccess { msgs ->
            _ui.update { state ->
              // Keep optimistic unsynced local messages if server hasn't echoed them yet
              val existingIds = msgs.map { it.id }.toSet()
              val pendingLocal = state.threadMessages.filter { it.id.startsWith("local_") && !existingIds.contains(it.id) }
              val merged = (msgs + pendingLocal).sortedBy { it.at }
              state.copy(threadMessages = merged, messagesLoading = false, threadError = null)
            }
          }
          .onFailure { e ->
            _ui.update {
              it.copy(
                messagesLoading = false,
                threadError = e.message ?: "Could not load chat messages",
              )
            }
          }
        delay(4500L)
      }
    }
  }

  fun closeThread() {
    chatPollJob?.cancel()
    chatPollJob = null
    _ui.update { it.copy(activeThread = null, threadMessages = emptyList(), messagesLoading = false, threadError = null) }
    refreshAlertsAndMessages()
  }

  /** Opens a chat from a notification (deep link) even if the thread list isn't loaded yet. */
  fun openThreadById(threadId: String) {
    if (threadId.isBlank()) return
    requestOpenMessages()
    val existing = _ui.value.threads.firstOrNull { it.id == threadId }
    if (existing != null) {
      openThread(existing)
      return
    }
    viewModelScope.launch {
      val threads = _ui.value.threads.ifEmpty {
        runCatching { repo.getMyThreads() }.getOrDefault(emptyList())
      }
      if (_ui.value.threads.isEmpty() && threads.isNotEmpty()) {
        _ui.update { it.copy(threads = threads) }
      }
      val match = threads.firstOrNull { it.id == threadId }
      if (match != null) {
        openThread(match)
      } else {
        _ui.update { it.copy(toastMessage = "That conversation is no longer available.") }
      }
    }
  }

  fun sendThreadMessage(text: String) {
    val thread = _ui.value.activeThread ?: return
    val clean = text.trim()
    if (clean.isEmpty()) return
    val session = sessionFlow.value
    val premiumProfile = (_ui.value.gate as? AuthGate.Ready)?.profile
      ?.takeIf { it.hasPremiumAccess() }
    val premiumActive = premiumProfile != null
    val optimisticId = "local_${System.currentTimeMillis()}"
    val optimistic = ChatMessageItem(
      id = optimisticId,
      fromUid = session.uid,
      senderName = session.displayName.ifBlank { "You" },
      authorRole = "user",
      text = clean,
      at = System.currentTimeMillis(),
      profileEffect = premiumProfile?.profileEffect ?: "none",
      nameColor = premiumProfile?.nameColor.orEmpty(),
      premiumActive = premiumActive,
    )
    _ui.update {
      it.copy(
        sendingMessage = true,
        threadMessages = it.threadMessages + optimistic,
        threadError = null,
      )
    }
    viewModelScope.launch {
      runCatching {
        repo.sendThreadMessage(
          threadId = thread.id,
          text = clean,
          profileEffect = premiumProfile?.profileEffect ?: "none",
          nameColor = premiumProfile?.nameColor.orEmpty(),
          premiumActive = premiumActive,
        )
      }
        .onSuccess { sentItem ->
          _ui.update { state ->
            val replaced = state.threadMessages.map { if (it.id == optimisticId) sentItem else it }
            state.copy(sendingMessage = false, threadMessages = replaced, threadError = null)
          }
        }
        .onFailure { e ->
          _ui.update { state ->
            state.copy(
              sendingMessage = false,
              threadMessages = state.threadMessages.filterNot { it.id == optimisticId },
              threadError = e.message ?: "Failed to send message",
              toastMessage = e.message ?: "Could not send message",
            )
          }
        }
    }
  }

  fun markInboxRead(inboxId: String) {
    viewModelScope.launch {
      _ui.update { state ->
        state.copy(
          inboxItems = state.inboxItems.map { item ->
            if (item.id == inboxId) item.copy(read = true) else item
          }
        )
      }
      repo.markInboxRead(inboxId)
    }
  }

  // ---- Leaderboard Privacy & Name ----

  fun openLeaderboardDialog() {
    _ui.update { it.copy(showLeaderboardDialog = true) }
  }

  fun dismissLeaderboardDialog() {
    _ui.update { it.copy(showLeaderboardDialog = false) }
  }

  fun saveLeaderboardSettings(hidden: Boolean) {
    viewModelScope.launch {
      _ui.update { it.copy(leaderboardBusy = true) }
      runCatching { repo.updateLeaderboardVisibility(hidden) }
        .onSuccess { savedHidden ->
          val g = _ui.value.gate
          val nextGate = if (g is AuthGate.Ready) {
            g.copy(
              profile = g.profile.copy(leaderboardHidden = savedHidden),
            )
          } else g
          _ui.update {
            it.copy(
              gate = nextGate,
              leaderboardBusy = false,
              showLeaderboardDialog = false,
              toastMessage = if (savedHidden) "Hidden from leaderboard" else "Visible on leaderboard",
            )
          }
          loadCommunity()
        }
        .onFailure { e ->
          _ui.update {
            it.copy(
              leaderboardBusy = false,
              toastMessage = e.message ?: "Could not update leaderboard settings",
            )
          }
        }
    }
  }

  // ---- Bloopers & Mascot Easter Egg ----

  fun shuffleBlooper() {
    _ui.update { it.copy(blooperIndex = it.blooperIndex + 1) }
  }

  fun boopMascot() {
    _ui.update { state ->
      val nextBoop = state.boopCount + 1
      val burst = if (nextBoop % 5 == 0) state.confettiTick + 1 else state.confettiTick
      val quip = when {
        nextBoop == 1 -> "Hey! That tickles."
        nextBoop % 5 == 0 -> "🎉 Party boop x$nextBoop! Here's confetti for studying!"
        else -> STUDY_BLOOPERS[(nextBoop + state.blooperIndex) % STUDY_BLOOPERS.size]
      }
      state.copy(
        boopCount = nextBoop,
        blooperIndex = state.blooperIndex + 1,
        confettiTick = burst,
        toastMessage = quip,
      )
    }
  }

  fun searchLearners(query: String) {
    viewModelScope.launch {
      _ui.update { it.copy(learnersLoading = true) }
      val list = repo.searchLearners(query)
      _ui.update { it.copy(learnerResults = list, learnersLoading = false) }
    }
  }

  fun startDirectChat(learner: LearnerLookupItem) {
    viewModelScope.launch {
      runCatching { repo.startDirectThread(learner.uid) }
        .onSuccess { tid ->
          val summary = ChatThreadSummary(
            id = tid,
            title = learner.name,
            subtitle = learner.subtitle,
            kind = "dm",
          )
          openThread(summary)
        }
        .onFailure { e ->
          _ui.update { it.copy(toastMessage = e.message ?: "Could not open chat") }
        }
    }
  }

  // ---- Report Issue Box ----

  fun openReportDialog(prefillSubject: String = "") {
    _ui.update { it.copy(showReportDialog = true, reportPrefillSubject = prefillSubject) }
  }

  fun dismissReportDialog() {
    _ui.update { it.copy(showReportDialog = false, reportPrefillSubject = "") }
  }

  fun submitIssueReport(subject: String, message: String) {
    viewModelScope.launch {
      _ui.update { it.copy(reportBusy = true) }
      runCatching { repo.submitIssueReport(subject, message) }
        .onSuccess {
          _ui.update {
            it.copy(
              reportBusy = false,
              showReportDialog = false,
              reportPrefillSubject = "",
              toastMessage = "Report sent! Our team will review it shortly.",
            )
          }
        }
        .onFailure { e ->
          _ui.update {
            it.copy(
              reportBusy = false,
              toastMessage = e.message ?: "Could not submit report",
            )
          }
        }
    }
  }

  // ---- Telegram Join & Verify ----

  fun openTelegramPromptDialog() {
    _ui.update { it.copy(showTelegramDialog = true) }
  }

  fun snoozeTelegramPrompt() {
    viewModelScope.launch {
      repo.snoozeTelegramPrompt()
      _ui.update { it.copy(showTelegramDialog = false) }
    }
  }

  fun startTelegramVerification() {
    viewModelScope.launch {
      runCatching { repo.createTelegramVerifyUrl() }
        .onSuccess { url ->
          _ui.update { it.copy(telegramUrlToOpen = url, showTelegramDialog = false) }
        }
        .onFailure {
          // Fallback to community Telegram group
          _ui.update {
            it.copy(
              telegramUrlToOpen = "https://t.me/studikitesz",
              showTelegramDialog = false,
            )
          }
        }
    }
  }

  fun consumeTelegramUrl() {
    _ui.update { it.copy(telegramUrlToOpen = null) }
  }

  override fun onCleared() {
    super.onCleared()
    focusJob?.cancel()
    chatPollJob?.cancel()
    appPresenceJob?.cancel()
  }
}
