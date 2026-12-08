package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.AuthGate
import com.example.notifications.NotificationHelper
import com.example.notifications.MotivationReminderScheduler
import com.example.notifications.AlertSyncScheduler
import com.example.ui.MainViewModel
import com.example.ui.components.BrandMark
import com.example.ui.components.MonochromeConfettiBurst
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.ui.screens.AppUpdateDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BatchDetailScreen
import com.example.ui.screens.BatchesScreen
import com.example.ui.screens.CommunityScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.FreeScreensScreen
import com.example.ui.screens.ForceAnnouncementDialog
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LeaderboardSettingsDialog
import com.example.ui.screens.MsgsScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PdfReaderScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.PremiumWelcomeDialog
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ReportIssueDialog
import com.example.ui.screens.TelegramPromptDialog
import com.example.ui.theme.StudiKitEZTheme
import com.example.util.TelegramLauncher

private object Routes {
  const val HOME = "home"
  const val BATCHES = "batches"
  const val COMMUNITY = "community"
  const val MSGS = "msgs"
  const val PROFILE = "profile"
  const val BATCH_DETAIL = "batch_detail"
  const val PLAYER = "player"
  const val PDF = "pdf"
  const val DOWNLOADS = "downloads"
  const val SCREENS = "screens"
}

private data class NavTab(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val MAIN_TABS = listOf(
  NavTab(Routes.HOME, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
  NavTab(Routes.BATCHES, R.string.nav_batches, Icons.Filled.Explore, Icons.Outlined.Explore),
  NavTab(Routes.COMMUNITY, R.string.nav_community, Icons.Filled.Leaderboard, Icons.Outlined.Leaderboard),
  NavTab(Routes.MSGS, R.string.nav_msgs, Icons.Filled.Forum, Icons.Outlined.Forum),
  NavTab(Routes.PROFILE, R.string.nav_profile, Icons.Filled.Person, Icons.Outlined.Person),
)

class MainActivity : ComponentActivity() {

  private val viewModel: MainViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    handleAuthIntent(intent)
    handleRouteIntent(intent)
    setContent {
      val darkMode by viewModel.darkMode.collectAsStateWithLifecycle()
      val ui by viewModel.ui.collectAsStateWithLifecycle()
      val styleId by viewModel.themeStyle.collectAsStateWithLifecycle()
      val accentId by viewModel.themeAccent.collectAsStateWithLifecycle()
      val premium = when (val gate = ui.gate) {
        is AuthGate.Ready -> gate.profile.hasPremiumAccess()
        is AuthGate.NeedsOnboarding -> gate.profile?.hasPremiumAccess() == true
        else -> false
      }
      val requestedStyle = com.example.ui.theme.appThemeStyle(styleId)
      val effectiveStyle = if (requestedStyle.premium && !premium) {
        com.example.ui.theme.DEFAULT_STYLE_ID
      } else {
        requestedStyle.id
      }
      StudiKitEZTheme(darkTheme = darkMode, styleId = effectiveStyle, accentId = accentId) {
        StudiKitEZApp(viewModel = viewModel)
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleAuthIntent(intent)
    handleRouteIntent(intent)
  }

  private fun handleRouteIntent(intent: Intent?) {
    if (intent?.getBooleanExtra("open_msgs", false) == true) {
      viewModel.requestOpenMessages()
      intent.removeExtra("open_msgs")
    }
    val threadId = intent?.getStringExtra("open_thread").orEmpty()
    if (threadId.isNotBlank()) {
      viewModel.openThreadById(threadId)
      intent?.removeExtra("open_thread")
    }
  }

  private fun handleAuthIntent(intent: Intent?) {
    val data = intent?.data ?: return
    if (data.scheme == "studikitesz" && data.host == "auth") {
      viewModel.handleIncomingDeepLink(data)
    }
  }
}

@Composable
private fun StudiKitEZApp(viewModel: MainViewModel) {
  val ui by viewModel.ui.collectAsStateWithLifecycle()
  val darkMode by viewModel.darkMode.collectAsStateWithLifecycle()
  val enrolledIds by viewModel.enrolledIds.collectAsStateWithLifecycle()
  val mainBatchId by viewModel.mainBatchId.collectAsStateWithLifecycle()
  val activityMap by viewModel.activityMap.collectAsStateWithLifecycle()
  val focusToday by viewModel.focusSessionsToday.collectAsStateWithLifecycle()
  val session by viewModel.sessionFlow.collectAsStateWithLifecycle()
  val appIcon by viewModel.appIcon.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  val latestUi = rememberUpdatedState(ui)
  val latestAppIcon = rememberUpdatedState(appIcon)

  val snackbarHostState = remember { SnackbarHostState() }
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  var askedNotifOnce by remember { mutableStateOf(false) }
  var showPremiumWelcome by remember { mutableStateOf(false) }
  val premiumUser = when (val gate = ui.gate) {
    is AuthGate.Ready -> gate.profile.hasPremiumAccess()
    is AuthGate.NeedsOnboarding -> gate.profile?.hasPremiumAccess() == true
    else -> false
  }

  LaunchedEffect(premiumUser) {
    if (!premiumUser) return@LaunchedEffect
    val prefs = context.getSharedPreferences("sk_premium_welcome", 0)
    val key = "seen"
    if (!prefs.getBoolean(key, false)) {
      // Record it before showing so a crash or quick exit can never turn this into a
      // pop-up-every-launch loop. Premium Studio stays available in Profile.
      prefs.edit().putBoolean(key, true).apply()
      showPremiumWelcome = true
    }
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) viewModel.onAppForeground()
      if (event == Lifecycle.Event.ON_PAUSE) viewModel.onAppBackground()
      if (event == Lifecycle.Event.ON_STOP) {
        val currentUi = latestUi.value
        if (currentUi.gate != AuthGate.Loading) {
          val profile = when (val gate = currentUi.gate) {
            is AuthGate.Ready -> gate.profile
            is AuthGate.NeedsOnboarding -> gate.profile
            else -> null
          }
          // Apply launcher-icon changes only once the app is in the background. Toggling
          // the activity-alias that hosts the running task makes Android finish the task,
          // which looked like the app "closing itself" right after login.
          LauncherIconController.apply(context, profile, currentUi.profileEffects, latestAppIcon.value)
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      NotificationHelper.ensureChannels(context)
      viewModel.refreshAlertsAndMessages()
    }
    syncMotivationReminder(context, ui.gate)
    syncBackgroundAlerts(context, ui.gate)
  }

  val requestNotifications: () -> Unit = {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasPermission(context)) {
      notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      NotificationHelper.ensureChannels(context)
      viewModel.refreshAlertsAndMessages()
      syncMotivationReminder(context, ui.gate)
      syncBackgroundAlerts(context, ui.gate)
    }
  }

  LaunchedEffect(ui.gate, showPremiumWelcome) {
    syncMotivationReminder(context, ui.gate)
    syncBackgroundAlerts(context, ui.gate)
    if (ui.gate is AuthGate.Ready && !askedNotifOnce && !showPremiumWelcome) {
      askedNotifOnce = true
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasPermission(context)) {
        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  LaunchedEffect(ui.telegramUrlToOpen) {
    val rawUrl = ui.telegramUrlToOpen ?: return@LaunchedEffect
    val openedInApp = TelegramLauncher.openTelegramUrl(context, rawUrl)
    if (!openedInApp && (rawUrl.startsWith("https://") || rawUrl.startsWith("http://"))) {
      Toast.makeText(context, "Telegram app not installed — opening in browser", Toast.LENGTH_SHORT).show()
    }
    viewModel.consumeTelegramUrl()
  }

  LaunchedEffect(ui.toastMessage) {
    val msg = ui.toastMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearToast()
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = scheme.background,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      AnimatedContent(
        targetState = ui.gate,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "authGateTransition",
      ) { gate ->
      when (gate) {
        AuthGate.Loading -> {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            BrandMark(size = 56.dp)
            Spacer(modifier = Modifier.height(16.dp))
            CircularProgressIndicator(color = scheme.primary)
            Spacer(modifier = Modifier.height(10.dp))
            Text("Syncing StudiKitEZ…", style = MaterialTheme.typography.labelMedium)
          }
        }

        is AuthGate.Banned -> {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            TactileCard {
              Text("Account Restricted", style = MaterialTheme.typography.headlineSmall)
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                "${gate.label} is currently suspended from accessing StudiKitEZ.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(14.dp))
              TactileButton(onClick = viewModel::signOut, modifier = Modifier.fillMaxWidth()) {
                Text("Sign Out", style = MaterialTheme.typography.labelLarge)
              }
            }

          }
        }

        AuthGate.Unauthenticated, is AuthGate.NeedsPhoneProfile -> {
          if (ui.guestBrowse) {
            MainAppNavigation(
              viewModel = viewModel,
              profile = null,
              isGuest = true,
              darkMode = darkMode,
              enrolledIds = enrolledIds,
              mainBatchId = mainBatchId,
              activityMap = activityMap,
              focusToday = focusToday,
              session = session,
              onRequestNotifications = requestNotifications,
            )
          } else {
            AuthScreen(
              authState = ui.auth,
              onSendOtp = viewModel::sendOtp,
              onVerifyOtp = viewModel::verifyOtp,
              onBackToPhone = viewModel::backToPhoneStep,
              onSavePhoneProfile = viewModel::saveNewPhoneProfile,
              onBuildAppAuthUri = viewModel::createAppAuthLaunchUri,
              onToggleCodeFallback = viewModel::toggleCodeFallback,
              onSubmitManualCode = viewModel::submitManualAppCode,
              onBrowseFree = viewModel::enterGuestPreview,
            )
          }
        }

        is AuthGate.NeedsOnboarding -> {
          OnboardingScreen(
            session = gate.session,
            existingProfile = gate.profile,
            batches = ui.batches,
            batchesLoading = ui.batchesLoading,
            busy = ui.auth.busy,
            error = ui.auth.error,
            isEditMode = false,
            onCancelEdit = null,
            onComplete = viewModel::saveOnboarding,
          )
        }

        is AuthGate.Ready -> {
          if (ui.editingOnboarding) {
            OnboardingScreen(
              session = gate.session,
              existingProfile = gate.profile,
              batches = ui.batches,
              batchesLoading = ui.batchesLoading,
              busy = ui.auth.busy,
              error = ui.auth.error,
              isEditMode = true,
              onCancelEdit = viewModel::cancelEditOnboarding,
              onComplete = viewModel::saveOnboarding,
            )
          } else {
            MainAppNavigation(
              viewModel = viewModel,
              profile = gate.profile,
              isGuest = false,
              darkMode = darkMode,
              enrolledIds = enrolledIds,
              mainBatchId = mainBatchId,
              activityMap = activityMap,
              focusToday = focusToday,
              session = gate.session,
              onRequestNotifications = requestNotifications,
            )
          }
        }
      }
      }

      if (ui.showUpdateDialog && ui.availableUpdate != null) {
        AppUpdateDialog(
          update = ui.availableUpdate!!,
          onDismiss = viewModel::dismissUpdateDialog,
        )
      }

      if (showPremiumWelcome) {
        PremiumWelcomeDialog(
          onDismiss = {
            context.getSharedPreferences("sk_premium_welcome", 0)
              .edit()
              .putBoolean("seen", true)
              .apply()
            showPremiumWelcome = false
          },
        )
      }

      ui.forceMessage?.let { forceMessage ->
        ForceAnnouncementDialog(
          message = forceMessage,
          results = ui.forcePollResults,
          onVote = viewModel::voteForcePoll,
          onDismiss = viewModel::dismissForceMessage,
        )
      }

      if (ui.banned) {
        AlertDialog(
          onDismissRequest = { },
          title = { Text("Account Suspended") },
          text = { Text(ui.bannedReason.ifBlank { "Your account has been suspended. Contact support if you believe this is a mistake." }) },
          confirmButton = { TextButton(onClick = { }) { Text("OK") } },
        )
      }

      if (ui.showTelegramDialog && ui.gate is AuthGate.Ready) {
        TelegramPromptDialog(
          onVerifyWithBot = viewModel::startTelegramVerification,
          onSnooze = viewModel::snoozeTelegramPrompt,
        )
      }

      if (ui.showReportDialog) {
        ReportIssueDialog(
          prefillSubject = ui.reportPrefillSubject,
          busy = ui.reportBusy,
          onSubmit = viewModel::submitIssueReport,
          onDismiss = viewModel::dismissReportDialog,
        )
      }

      if (ui.showLeaderboardDialog) {
        val readyProfile = (ui.gate as? AuthGate.Ready)?.profile
        LeaderboardSettingsDialog(
          initialHidden = readyProfile?.leaderboardHidden ?: false,
          busy = ui.leaderboardBusy,
          onSave = viewModel::saveLeaderboardSettings,
          onDismiss = viewModel::dismissLeaderboardDialog,
        )
      }

      MonochromeConfettiBurst(triggerKey = ui.confettiTick)
    }
  }
}

@Composable
private fun MainAppNavigation(
  viewModel: MainViewModel,
  profile: com.example.data.UserProfile?,
  isGuest: Boolean,
  darkMode: Boolean,
  enrolledIds: List<String>,
  mainBatchId: String,
  activityMap: Map<String, Int>,
  focusToday: Int,
  session: com.example.data.UserSession,
  onRequestNotifications: () -> Unit,
) {
  val ui by viewModel.ui.collectAsStateWithLifecycle()
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME
  val showChrome = currentRoute in MAIN_TABS.map { it.route }
  val scheme = MaterialTheme.colorScheme
  val themeStyle by viewModel.themeStyle.collectAsStateWithLifecycle()
  val themeAccent by viewModel.themeAccent.collectAsStateWithLifecycle()
  val appIcon by viewModel.appIcon.collectAsStateWithLifecycle()
  val downloads by viewModel.downloads.collectAsStateWithLifecycle()
  val context = LocalContext.current

  LaunchedEffect(ui.openMsgsRequest) {
    if (ui.openMsgsRequest > 0 && currentRoute != Routes.MSGS) {
      navController.navigate(Routes.MSGS) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 840.dp

    val navContent: @Composable (Modifier) -> Unit = { modifier ->
      NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        modifier = modifier,
        enterTransition = { fadeIn(tween(220)) + scaleIn(initialScale = 0.98f, animationSpec = tween(220)) },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(160)) },
      ) {
        composable(Routes.HOME) {
          HomeScreen(
            profile = profile,
            isGuest = isGuest,
            batches = ui.batches,
            enrolledIds = enrolledIds,
            mainBatchId = mainBatchId,
            progressByBatch = ui.progressByBatch,
            activityMap = activityMap,
            profileEffects = ui.profileEffects,
            availableUpdate = ui.availableUpdate,
            unreadAlertsCount = ui.unreadAlertsCount,
            showTelegramBanner = ui.showTelegramBanner,
            latestUpload = ui.latestEnrolledUpload,
            blooperText = ui.currentBlooper,
            onOpenBatch = { batch ->
              viewModel.openBatch(batch)
              navController.navigate(Routes.BATCH_DETAIL)
            },
            onExploreBatches = {
              navController.navigate(Routes.BATCHES) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
              }
            },
            onOpenLogin = viewModel::exitGuestPreviewToLogin,
            onOpenUpdate = viewModel::openUpdateDialog,
            onOpenAlerts = {
              navController.navigate(Routes.MSGS) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
              }
            },
            onOpenTelegram = viewModel::openTelegramPromptDialog,
            onOpenReportIssue = { viewModel.openReportDialog() },
            onShuffleBlooper = viewModel::shuffleBlooper,
            onBoopMascot = viewModel::boopMascot,
          )
        }

        composable(Routes.BATCHES) {
          BatchesScreen(
            batches = ui.batches,
            loading = ui.batchesLoading,
            error = ui.batchesError,
            enrolledIds = enrolledIds,
            onRefresh = { viewModel.loadBatches(force = true) },
            onOpenBatch = { batch ->
              viewModel.openBatch(batch)
              navController.navigate(Routes.BATCH_DETAIL)
            },
          )
        }

        composable(Routes.COMMUNITY) {
          CommunityScreen(
            currentUid = session.uid,
            isGuest = isGuest,
            myDisplayName = profile?.displayName?.ifBlank { session.displayName } ?: session.displayName,
            leaderboardHidden = profile?.leaderboardHidden ?: false,
            leaderboard = ui.leaderboard,
            profileEffects = ui.profileEffects,
            posts = ui.posts,
            loading = ui.communityLoading,
            focusState = ui.focus,
            focusSessionsToday = focusToday,
            onRefresh = viewModel::loadCommunity,
            onOpenLeaderboardSettings = viewModel::openLeaderboardDialog,
            onOpenProfile = { navController.navigate(Routes.PROFILE) },
            onPublishPost = viewModel::publishPost,
            onVotePoll = viewModel::votePoll,
            onSelectFocusMode = viewModel::selectFocusMode,
            onToggleFocus = viewModel::toggleFocusTimer,
            onResetFocus = viewModel::resetFocusTimer,
          )
        }

        composable(Routes.MSGS) {
          MsgsScreen(
            currentUid = session.uid,
            isGuest = isGuest,
            threads = ui.threads,
            activeThread = ui.activeThread,
            threadMessages = ui.threadMessages,
            threadsLoading = ui.threadsLoading,
            messagesLoading = ui.messagesLoading,
            threadError = ui.threadError,
            sendingMessage = ui.sendingMessage,
            adminNotices = ui.adminNotices,
            inboxItems = ui.inboxItems,
            learnerResults = ui.learnerResults,
            profileEffects = ui.profileEffects,
            learnersLoading = ui.learnersLoading,
            onRefresh = viewModel::refreshAlertsAndMessages,
            onOpenThread = viewModel::openThread,
            onCloseThread = viewModel::closeThread,
            onSendMessage = viewModel::sendThreadMessage,
            onDismissNotice = viewModel::dismissAdminNotice,
            onMarkInboxRead = viewModel::markInboxRead,
            onSearchLearners = viewModel::searchLearners,
            onStartDirectChat = viewModel::startDirectChat,
            onOpenReportIssue = { viewModel.openReportDialog() },
            onOpenLogin = viewModel::exitGuestPreviewToLogin,
          )
        }

        composable(Routes.PROFILE) {
          ProfileScreen(
            session = session,
            profile = profile,
            isGuest = isGuest,
            darkMode = darkMode,
            hasUpdate = ui.availableUpdate != null,
            profileEffects = ui.profileEffects,
            onToggleDarkMode = viewModel::setDarkMode,
            onEditOnboarding = viewModel::startEditOnboarding,
            onOpenLogin = viewModel::exitGuestPreviewToLogin,
            onSignOut = viewModel::signOut,
            onOpenReportIssue = { viewModel.openReportDialog() },
            onOpenTelegram = viewModel::openTelegramPromptDialog,
            onRequestNotifications = onRequestNotifications,
            onCheckUpdates = { viewModel.checkForAppUpdate(userInitiated = true) },
            onOpenLeaderboardSettings = viewModel::openLeaderboardDialog,
            onSaveDisplayName = viewModel::saveProfileName,
            onSaveProfileStyle = viewModel::saveProfileStyle,
            themeStyle = themeStyle,
            themeAccent = themeAccent,
            appIcon = appIcon,
            onSelectTheme = viewModel::setThemeStyle,
            onSelectAccent = viewModel::setThemeAccent,
            onSelectIcon = viewModel::setAppIcon,
            onOpenDownloads = {
              viewModel.refreshDownloads()
              navController.navigate(Routes.DOWNLOADS)
            },
            onOpenSupportChat = viewModel::openSupportChat,
            onOpenFreeScreens = {
              viewModel.loadFreeScreens()
              navController.navigate(Routes.SCREENS)
            },
            freeScreenCount = ui.freeScreens.size,
          )
        }

        composable(Routes.BATCH_DETAIL) {
          val batch = ui.activeBatch
          if (batch != null) {
            BatchDetailScreen(
              batch = batch,
              folderTrail = ui.folderTrail,
              items = ui.courseItems,
              loading = ui.courseLoading,
              error = ui.courseError,
              liveClasses = ui.liveClasses,
              liveLoading = ui.liveLoading,
              liveType = ui.liveType,
              progress = ui.progressByBatch[batch.id],
              isEnrolled = enrolledIds.contains(batch.id),
              isMainBatch = mainBatchId == batch.id,
              onBack = { navController.popBackStack() },
              onNavigateBreadcrumb = viewModel::navigateToBreadcrumb,
              onOpenFolder = viewModel::openFolder,
              onOpenContent = { item ->
                if (item.isPdf) {
                  viewModel.openPdfDocument(batch.id, item.entityId, item.vdcId, item.title, item.customUrl)
                  navController.navigate(Routes.PDF)
                } else {
                  viewModel.openVideoLecture(
                    batch.id,
                    item.entityId,
                    item.vdcId,
                    item.title,
                    customUrl = item.customUrl,
                    customFileType = item.fileType,
                  )
                  navController.navigate(Routes.PLAYER)
                }
              },
              onSelectLiveType = { type -> viewModel.loadLiveClasses(batch.id, type) },
              onOpenLiveClass = { live ->
                viewModel.openVideoLecture(batch.id, live.id, live.vdcId, live.title)
                navController.navigate(Routes.PLAYER)
              },
              onToggleEnroll = { viewModel.toggleEnroll(batch.id) },
              onSetMainBatch = { viewModel.setMainBatch(batch.id) },
              onRetryFolder = {
                val idx = ui.folderTrail.lastIndex
                viewModel.navigateToBreadcrumb(idx)
              },
            )
          }
        }

        composable(Routes.PLAYER) {
          PlayerScreen(
            state = ui.player,
            onBack = { navController.popBackStack() },
            onRefreshLink = {
              val p = ui.player
              viewModel.openVideoLecture(
                p.courseId, p.contentId, p.vdcId, p.title,
                forceRefresh = true,
                customUrl = p.customUrl,
                customFileType = p.customFileType,
              )
            },
            onMarkCompleted = {
              val p = ui.player
              viewModel.markLessonCompleted(p.courseId, p.contentId, p.title, "video")
            },
            onAddNote = viewModel::addLectureNote,
            onDownload = { url, title -> viewModel.downloadMedia(url, title, "video") },
          )
        }

        composable(Routes.PDF) {
          PdfReaderScreen(
            state = ui.pdf,
            onBack = { navController.popBackStack() },
            onMarkCompleted = {
              val d = ui.pdf
              viewModel.markLessonCompleted(d.courseId, d.contentId, d.title, "pdf")
            },
            onDownload = {
              val d = ui.pdf
              viewModel.downloadMedia(d.pdfUrl, d.title, "pdf")
            },
          )
        }

        composable(Routes.DOWNLOADS) {
          DownloadsScreen(
            items = downloads,
            onBack = { navController.popBackStack() },
            onOpen = { item ->
              viewModel.openDownloaded(item) { route ->
                navController.navigate(if (route == "pdf") Routes.PDF else Routes.PLAYER)
              }
            },
            onDelete = viewModel::deleteDownload,
            onRefresh = viewModel::refreshDownloads,
          )
        }

        composable(Routes.SCREENS) {
          FreeScreensScreen(
            screens = ui.freeScreens,
            loading = ui.freeScreensLoading,
            error = ui.freeScreensError,
            onBack = { navController.popBackStack() },
            onRefresh = viewModel::loadFreeScreens,
            onCta = { screen ->
              val url = screen.ctaUrl.trim()
              when {
                url.startsWith("studikitez://tab/") -> {
                  val tab = url.removePrefix("studikitez://tab/")
                  navController.navigate(tab) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                  }
                }
                url.startsWith("https://") || url.startsWith("http://") -> {
                  runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show() }
                }
                else -> Toast.makeText(context, screen.ctaLabel, Toast.LENGTH_SHORT).show()
              }
            },
          )
        }
      }
    }

    if (useRail) {
      Row(modifier = Modifier.fillMaxSize()) {
        if (showChrome) {
          NavigationRail(
            modifier = Modifier
              .fillMaxHeight()
              .border(1.dp, scheme.outline),
            containerColor = scheme.surface,
          ) {
            Spacer(modifier = Modifier.height(12.dp))
            BrandMark(size = 38.dp)
            Spacer(modifier = Modifier.height(20.dp))
            MAIN_TABS.forEach { tab ->
              val selected = currentRoute == tab.route
              NavigationRailItem(
                selected = selected,
                onClick = {
                  navController.navigate(tab.route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                  }
                },
                icon = {
                  val showBadge = tab.route == Routes.MSGS && ui.unreadAlertsCount > 0
                  BadgedBox(
                    badge = {
                      if (showBadge) {
                        Badge(containerColor = scheme.primary, contentColor = scheme.onPrimary) {
                          Text("${ui.unreadAlertsCount}")
                        }
                      }
                    }
                  ) {
                    AnimatedNavTabIcon(
                      selectedIcon = tab.selectedIcon,
                      unselectedIcon = tab.unselectedIcon,
                      selected = selected,
                      contentDescription = stringResource(tab.labelRes),
                    )
                  }
                },
                label = { Text(stringResource(tab.labelRes)) },
                colors = NavigationRailItemDefaults.colors(
                  selectedIconColor = scheme.onPrimary,
                  selectedTextColor = scheme.onSurface,
                  indicatorColor = scheme.primary,
                  unselectedIconColor = scheme.onSurfaceVariant,
                  unselectedTextColor = scheme.onSurfaceVariant,
                ),
                modifier = Modifier.testTag("nav_${tab.route}"),
              )
            }
          }
        }
        navContent(
          Modifier
            .weight(1f)
            .fillMaxHeight()
            .then(if (showChrome) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier),
        )
      }
    } else {
      Column(modifier = Modifier.fillMaxSize()) {
        navContent(
          Modifier
            .weight(1f)
            .fillMaxSize()
            .then(
              if (showChrome) {
                Modifier.windowInsetsPadding(WindowInsets.statusBars)
              } else Modifier
            ),
        )
        if (showChrome) {
          NavigationBar(
            modifier = Modifier
              .background(scheme.surface)
              .border(1.dp, scheme.outline)
              .windowInsetsPadding(WindowInsets.navigationBars),
            containerColor = scheme.surface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0, 0, 0, 0),
          ) {
            MAIN_TABS.forEach { tab ->
              val selected = currentRoute == tab.route
              NavigationBarItem(
                selected = selected,
                onClick = {
                  navController.navigate(tab.route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                  }
                },
                icon = {
                  val showBadge = tab.route == Routes.MSGS && ui.unreadAlertsCount > 0
                  BadgedBox(
                    badge = {
                      if (showBadge) {
                        Badge(containerColor = scheme.primary, contentColor = scheme.onPrimary) {
                          Text("${ui.unreadAlertsCount}")
                        }
                      }
                    }
                  ) {
                    AnimatedNavTabIcon(
                      selectedIcon = tab.selectedIcon,
                      unselectedIcon = tab.unselectedIcon,
                      selected = selected,
                      contentDescription = stringResource(tab.labelRes),
                    )
                  }
                },
                label = { Text(stringResource(tab.labelRes)) },
                colors = NavigationBarItemDefaults.colors(
                  selectedIconColor = scheme.onPrimary,
                  selectedTextColor = scheme.onSurface,
                  indicatorColor = scheme.primary,
                  unselectedIconColor = scheme.onSurfaceVariant,
                  unselectedTextColor = scheme.onSurfaceVariant,
                ),
                modifier = Modifier.testTag("nav_${tab.route}"),
                      )
                    }
                  }
                }
      }
    }
  }
}

@Composable
private fun AnimatedNavTabIcon(
  selectedIcon: ImageVector,
  unselectedIcon: ImageVector,
  selected: Boolean,
  contentDescription: String,
) {
  val navScale by animateFloatAsState(
    targetValue = if (selected) 1.2f else 1f,
    animationSpec = spring(dampingRatio = 0.42f, stiffness = 520f),
    label = "navTabScale",
  )
  Icon(
    imageVector = if (selected) selectedIcon else unselectedIcon,
    contentDescription = contentDescription,
    modifier = Modifier.scale(navScale),
  )
}

private fun syncMotivationReminder(context: android.content.Context, gate: AuthGate) {
  val profile = when (gate) {
    is AuthGate.Ready -> gate.profile
    is AuthGate.NeedsOnboarding -> gate.profile
    else -> null
  }
  if (profile?.onboarding?.reminders == true && NotificationHelper.hasPermission(context)) {
    MotivationReminderScheduler.schedule(context)
  } else {
    MotivationReminderScheduler.cancel(context)
  }
}

private fun syncBackgroundAlerts(context: android.content.Context, gate: AuthGate) {
  val session = when (gate) {
    is AuthGate.Ready -> gate.session
    is AuthGate.NeedsOnboarding -> gate.session
    else -> null
  }
  if (session?.isSignedIn == true && NotificationHelper.hasPermission(context)) {
    AlertSyncScheduler.schedule(context)
  } else {
    AlertSyncScheduler.cancel(context)
  }
}
