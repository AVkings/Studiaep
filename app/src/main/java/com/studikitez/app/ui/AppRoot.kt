package com.studikitez.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studikitez.app.data.CallInvite
import com.studikitez.app.data.ContentItem
import com.studikitez.app.ui.screens.BannedScreen
import com.studikitez.app.ui.screens.BatchScreen
import com.studikitez.app.ui.screens.CallScreen
import com.studikitez.app.ui.screens.ChatScreen
import com.studikitez.app.ui.screens.CommunityScreen
import com.studikitez.app.ui.screens.DashboardScreen
import com.studikitez.app.ui.screens.ExploreScreen
import com.studikitez.app.ui.screens.LockedScreen
import com.studikitez.app.ui.screens.LoginScreen
import com.studikitez.app.ui.screens.LiquidS
import com.studikitez.app.ui.screens.MessagesScreen
import com.studikitez.app.ui.screens.NotificationsScreen
import com.studikitez.app.ui.screens.OnboardingScreen
import com.studikitez.app.ui.screens.PlayerScreen
import com.studikitez.app.ui.screens.PremiumScreen
import com.studikitez.app.ui.screens.ProfileScreen
import com.studikitez.app.ui.screens.SplashScreen
import com.studikitez.app.ui.screens.SuspendedScreen
import com.studikitez.app.ui.screens.ThemeStudioScreen
import com.studikitez.app.ui.theme.StudiKitTheme

sealed interface Route {
  data object Tabs : Route
  data class Batch(val id: String, val title: String) : Route
  data class Player(val item: ContentItem) : Route
  data class Chat(val id: String, val title: String, val otherUid: String, val kind: String) : Route
  data object Notifications : Route
  data object Appearance : Route
  data object Premium : Route
  data class Call(val invite: CallInvite) : Route
}

@Composable
fun AppRoot(
  vm: MainViewModel,
  onGoogle: () -> Unit,
  deepRoute: String?,
  onConsumeRoute: () -> Unit,
) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  var splash by rememberSaveable { mutableStateOf(true) }
  var tab by rememberSaveable { mutableIntStateOf(0) }
  var route by remember { mutableStateOf<Route>(Route.Tabs) }
  val stack = remember { mutableStateListOf<Route>() }
  val snackbar = remember { SnackbarHostState() }

  fun go(next: Route) {
    if (route == next) return
    stack.add(route)
    route = next
  }

  fun back() {
    route = if (stack.isEmpty()) Route.Tabs else stack.removeAt(stack.lastIndex)
  }

  fun switchTab(index: Int) {
    tab = index
    stack.clear()
    route = Route.Tabs
  }

  LaunchedEffect(ui.toast) {
    ui.toast?.let {
      snackbar.showSnackbar(it)
      vm.clearToast()
    }
  }

  LaunchedEffect(ui.pendingCall) {
    val call = ui.pendingCall
    if (call != null && route !is Route.Call && ui.gate == Gate.READY) {
      go(
        Route.Call(
          CallInvite(
            callId = call.callId,
            from = call.fromUid,
            fromName = call.fromName,
            video = call.video,
            incoming = call.incoming,
            participants = listOf(call.fromUid, ui.session.uid),
          )
        )
      )
    }
  }

  LaunchedEffect(deepRoute) {
    val target = deepRoute ?: return@LaunchedEffect
    when {
      target.startsWith("notification") -> go(Route.Notifications)
      target.startsWith("message") || target.startsWith("chat") -> switchTab(3)
      target.startsWith("community") || target.startsWith("post") -> switchTab(2)
      target.startsWith("profile") -> switchTab(4)
      target.startsWith("explore") || target.startsWith("batch") -> switchTab(1)
      target.startsWith("home") || target.startsWith("dashboard") -> switchTab(0)
    }
    onConsumeRoute()
  }

  BackHandler(enabled = route != Route.Tabs) { back() }
  BackHandler(enabled = route == Route.Tabs && tab != 0) { tab = 0 }

  StudiKitTheme(ui.theme) {
    Surface(Modifier.fillMaxSize(), color = Color(ui.theme.bg)) {
      Box(Modifier.fillMaxSize()) {
        AnimatedContent(
          targetState = splash,
          transitionSpec = { fadeIn(tween(480)) togetherWith fadeOut(tween(300)) },
          label = "splash",
        ) { showingSplash ->
          if (showingSplash) {
            SplashScreen(onDone = { splash = false })
          } else {
            when (ui.gate) {
              Gate.LOADING -> BootScreen()
              Gate.SIGNED_OUT -> LoginScreen(vm, onGoogle)
              Gate.ONBOARDING -> OnboardingScreen(vm, ui.profile)
              Gate.SUSPENDED -> SuspendedScreen(vm, ui.profile)
              Gate.BANNED -> BannedScreen(vm, ui.profile)
              Gate.LOCKED -> LockedScreen(vm, ui.profile)
              Gate.READY -> when (val current = route) {
                Route.Tabs -> MainTabs(
                  vm = vm,
                  tab = tab,
                  onTab = { switchTab(it) },
                  onOpenBatch = { go(Route.Batch(it.id, it.title)) },
                  onOpenPlayer = { go(Route.Player(it)) },
                  onOpenChat = { go(Route.Chat(it.id, it.title, it.otherUid, it.kind)) },
                  onNotifications = { go(Route.Notifications) },
                  onAppearance = { go(Route.Appearance) },
                  onPremium = { go(Route.Premium) },
                  onStartCall = { invite -> go(Route.Call(invite)) },
                )
                is Route.Batch -> BatchScreen(
                  vm = vm,
                  batchId = current.id,
                  title = current.title,
                  onBack = { back() },
                  onOpen = { go(Route.Player(it)) },
                )
                is Route.Player -> PlayerScreen(
                  vm = vm,
                  item = current.item,
                  onBack = { back() },
                )
                is Route.Chat -> ChatScreen(
                  vm = vm,
                  threadId = current.id,
                  title = current.title,
                  otherUid = current.otherUid,
                  kind = current.kind,
                  onBack = { back() },
                  onStartCall = { invite -> go(Route.Call(invite)) },
                )
                Route.Notifications -> NotificationsScreen(
                  vm = vm,
                  onBack = { back() },
                )
                Route.Appearance -> ThemeStudioScreen(
                  vm = vm,
                  onBack = { back() },
                  onPremium = { go(Route.Premium) },
                )
                Route.Premium -> PremiumScreen(
                  vm = vm,
                  onBack = { back() },
                )
                is Route.Call -> CallScreen(
                  vm = vm,
                  invite = current.invite,
                  onFinished = {
                    vm.clearPendingCall()
                    back()
                  },
                )
              }
            }
          }
        }

        SnackbarHost(
          hostState = snackbar,
          modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp, vertical = 26.dp),
        )

        ui.security?.let { alert ->
          SecurityOverlay(
            message = alert.message,
            isStrike = alert.kind == "strike",
            grace = alert.graceSeconds,
            onDismiss = { vm.dismissSecurity() },
          )
        }
      }
    }
  }
}

@Composable
private fun MainTabs(
  vm: MainViewModel,
  tab: Int,
  onTab: (Int) -> Unit,
  onOpenBatch: (com.studikitez.app.data.Batch) -> Unit,
  onOpenPlayer: (ContentItem) -> Unit,
  onOpenChat: (com.studikitez.app.data.ThreadSummary) -> Unit,
  onNotifications: () -> Unit,
  onAppearance: () -> Unit,
  onPremium: () -> Unit,
  onStartCall: (CallInvite) -> Unit,
) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val items = listOf(
    Triple(0, "Home", Icons.Rounded.Home),
    Triple(1, "Explore", Icons.Rounded.Explore),
    Triple(2, "Community", Icons.Rounded.Groups),
    Triple(3, "Messages", Icons.Rounded.Forum),
    Triple(4, "You", Icons.Rounded.Person),
  )

  Scaffold(
    containerColor = Color(ui.theme.bg),
    bottomBar = {
      Column {
        NavigationBar(
          containerColor = Color(ui.theme.surface),
          tonalElevation = 0.dp,
          modifier = Modifier.navigationBarsPadding(),
        ) {
          items.forEach { (index, label, icon) ->
            NavigationBarItem(
              selected = tab == index,
              onClick = { onTab(index) },
              icon = {
                val iconScale by animateFloatAsState(
                  targetValue = if (tab == index) 1.22f else 1f,
                  animationSpec = spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium),
                  label = "tab-icon-$index",
                )
                Box {
                  Icon(
                    icon, contentDescription = label,
                    modifier = Modifier.size(22.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                  )
                  if (index == 3 && ui.unread > 0) {
                    Box(
                      Modifier.size(7.dp).clip(CircleShape)
                        .background(MaterialThemeError())
                        .align(Alignment.TopEnd)
                    )
                  }
                }
              },
              label = { Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) },
              colors = NavigationBarItemDefaults.colors(
                selectedIconColor = MaterialThemeColor(),
                selectedTextColor = MaterialThemeColor(),
                indicatorColor = MaterialThemeColor().copy(alpha = 0.12f),
                unselectedIconColor = Color(ui.theme.muted),
                unselectedTextColor = Color(ui.theme.muted),
              ),
            )
          }
        }
      }
    },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
      AnimatedContent(
        targetState = tab,
        transitionSpec = {
          val forward = targetState > initialState
          (slideInHorizontally(tween(300)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(220))) togetherWith
            (slideOutHorizontally(tween(250)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(170)))
        },
        label = "tab",
      ) { index ->
        when (index) {
          0 -> DashboardScreen(
            vm = vm,
            onExplore = { onTab(1) },
            onOpenBatch = onOpenBatch,
            onOpenPlayer = onOpenPlayer,
            onNotifications = onNotifications,
            onAppearance = onAppearance,
          )
          1 -> ExploreScreen(vm, onOpenBatch, onOpenPlayer)
          2 -> CommunityScreen(vm, onOpenChat)
          3 -> MessagesScreen(
            vm = vm,
            onOpenChat = onOpenChat,
            onStartCall = onStartCall,
          )
          else -> ProfileScreen(
            vm = vm,
            onAppearance = onAppearance,
            onPremium = onPremium,
            onNotifications = onNotifications,
          )
        }
      }
    }
  }
}

@Composable
private fun MaterialThemeError(): Color = androidx.compose.material3.MaterialTheme.colorScheme.error

@Composable
private fun MaterialThemeColor(): Color = androidx.compose.material3.MaterialTheme.colorScheme.primary

@Composable
private fun BootScreen() {
  Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      LiquidS(size = 120.dp, fill = 1f)
      Spacer(Modifier.height(20.dp))
      CircularProgressIndicator(strokeWidth = 2.dp, color = MaterialThemeColor(), modifier = Modifier.size(22.dp))
      Spacer(Modifier.height(14.dp))
      Text("Getting your studio ready", color = Color(0xFF9AA0AE), fontSize = 12.sp)
    }
  }
}

@Composable
private fun SecurityOverlay(message: String, isStrike: Boolean, grace: Int, onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = { if (!isStrike) onDismiss() },
    icon = {
      Icon(
        if (isStrike) Icons.Rounded.Lock else Icons.Rounded.Warning,
        contentDescription = null,
        tint = if (isStrike) androidx.compose.material3.MaterialTheme.colorScheme.error else androidx.compose.material3.MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        if (isStrike) "Strike recorded" else "Turn off USB debugging",
        fontWeight = FontWeight.Bold,
      )
    },
    text = { Text(message, textAlign = TextAlign.Center) },
    confirmButton = {
      if (isStrike) {
        Button(onClick = onDismiss) { Text("I understand") }
      } else {
        TextButton(onClick = onDismiss) {
          Text("I turned it off", fontWeight = FontWeight.Bold)
        }
      }
    },
    shape = RoundedCornerShape(26.dp),
  )
}
