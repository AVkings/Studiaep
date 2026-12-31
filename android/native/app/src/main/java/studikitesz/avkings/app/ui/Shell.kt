package studikitesz.avkings.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import studikitesz.avkings.app.model.Gamification
import studikitesz.avkings.app.model.NoticeItem
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

private data class Tab(val label: String, val icon: ImageVector)

// Home, Learn (NextToppers + PW), Chats (direct / support / community), Sallie, You.
private val tabs = listOf(
    Tab("Home", Icons.Rounded.Home),
    Tab("Learn", Icons.Rounded.MenuBook),
    Tab("Chats", Icons.Rounded.ChatBubbleOutline),
    Tab("Sallie", Icons.Rounded.AutoAwesome),
    Tab("You", Icons.Rounded.PersonOutline),
)

@Composable
fun Shell(
    user: User?,
    onSignOut: () -> Unit,
    onRefreshUser: () -> Unit,
) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()

    var index by remember { mutableStateOf(0) }
    var previousIndex by remember { mutableStateOf(0) }
    var showNotifications by remember { mutableStateOf(false) }
    var notices by remember { mutableStateOf<List<NoticeItem>>(emptyList()) }
    var announcements by remember { mutableStateOf<List<NoticeItem>>(emptyList()) }
    var unreadChats by remember { mutableStateOf(0) }
    var game by remember { mutableStateOf<Gamification?>(null) }
    var xpBurst by remember { mutableStateOf(0) }
    var xpShow by remember { mutableStateOf(false) }
    val pendingRoute by container.pendingRoute.collectAsState()
    val playerActive by container.playerActive.collectAsState()
    val mini by container.miniVideo.collectAsState()
    var expandMini by remember { mutableStateOf(false) }
    LaunchedEffect(mini) { if (mini == null) expandMini = false }
    val miniNow = mini
    if (expandMini && miniNow != null) {
        VideoPlayerScreen(
            url = miniNow.url,
            title = miniNow.title,
            onBack = { expandMini = false },
        )
        return
    }

    fun loadNotices() {
        scope.launch {
            runCatching { container.api.notifications() }.onSuccess { json ->
                notices = NoticeItem.list(json)
                announcements = NoticeItem.announcements(json)
            }
        }
    }

    fun loadStreak() {
        scope.launch {
            runCatching { container.api.streak() }.onSuccess { game = Gamification.from(it) }
        }
    }

    LaunchedEffect(user?.uid) {
        if (user == null) return@LaunchedEffect
        loadStreak()
        while (true) {
            loadNotices()
            delay(45_000)
        }
    }

    // Study time: only counts while the app is in the foreground.
    // Every 10 minutes on the app gives 20 XP (checked on the server).
    val lifecycleOwner = LocalLifecycleOwner.current
    var foreground by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) foreground = true
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) foreground = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(user?.uid) {
        if (user == null) return@LaunchedEffect
        var pending = 0
        while (true) {
            delay(15_000)
            if (foreground) {
                pending += 15
                if (pending >= 60) {
                    val send = pending
                    pending = 0
                    runCatching { container.api.study(send) }.onSuccess { json ->
                        val fresh = Gamification.from(json)
                        if (fresh.awarded > 0) {
                            xpBurst = fresh.awarded
                            xpShow = true
                        }
                        game = fresh
                    }
                }
            }
        }
    }
    LaunchedEffect(xpShow) {
        if (xpShow) {
            delay(2400)
            xpShow = false
        }
    }

    LaunchedEffect(pendingRoute) {
        val route = pendingRoute?.lowercase()?.trim().orEmpty()
        if (route.isBlank()) return@LaunchedEffect
        previousIndex = index
        when (route) {
            "notifications", "notification", "notice", "announcement" -> showNotifications = true
            "chat", "message", "messages", "dm", "group" -> index = 2
            "sallie", "ai" -> index = 3
            "pw", "explore", "batch", "batches", "catalogue", "catalog", "learn" -> index = 1
            else -> index = 0
        }
        container.pendingRoute.value = null
    }

    if (showNotifications) {
        NotificationsScreen(
            notices = notices,
            announcements = announcements,
            onBack = { showNotifications = false },
            onReload = { loadNotices() },
            onMarkRead = { id ->
                scope.launch {
                    runCatching { container.api.markNotificationRead(id) }
                    loadNotices()
                }
            },
            onMarkAll = {
                scope.launch {
                    runCatching { container.api.markNotificationRead(all = true) }
                    loadNotices()
                }
            },
        )
        return
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg),
    ) {
        // Screen area sits above the floating nav bar. Full-screen player hides it.
        Box(
            Modifier
                .fillMaxSize()
                .padding(bottom = if (playerActive) 0.dp else 84.dp),
        ) {
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    val forward = targetState >= initialState
                    (slideInHorizontally(tween(300)) { w -> if (forward) w / 5 else -w / 5 } +
                        fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(240)) { w -> if (forward) -w / 6 else w / 6 } +
                            fadeOut(tween(160)))
                },
                label = "tab",
            ) { tab ->
                when (tab) {
                    0 -> HomeScreen(
                        user = user,
                        notices = notices,
                        unreadChats = unreadChats,
                        game = game,
                        onOpenNotifications = { showNotifications = true },
                        onOpenSallie = { index = 3 },
                        onOpenTab = { next ->
                            if (next != index) {
                                previousIndex = index
                                index = next
                            }
                        },
                    )
                    1 -> LearnScreen(user = user)
                    2 -> ChatsScreen(user = user, onUnread = { unreadChats = it })
                    3 -> SallieScreen(
                        userName = user?.name.orEmpty().substringBefore(' '),
                        onBack = null,
                    )
                    else -> ProfileScreen(user = user, onSignOut = onSignOut, onRefreshUser = onRefreshUser)
                }
            }
        }

        // "+20 XP" animated burst
        AnimatedVisibility(
            visible = xpShow,
            enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = 380f)) + fadeIn(tween(180)),
            exit = scaleOut(tween(180)) + fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp),
        ) {
            val pulse = rememberBreath(900)
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = 0.97f + 0.06f * pulse
                        scaleY = 0.97f + 0.06f * pulse
                    }
                    .clip(RoundedCornerShape(R.pill))
                    .background(c.ink)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(
                    "+$xpBurst XP · Keep going!",
                    style = MaterialTheme.typography.labelLarge,
                    color = c.onInk,
                )
            }
        }

        if (!playerActive && miniNow != null) {
            MiniPlayerBar(
                mini = miniNow,
                player = container.sharedPlayer,
                onExpand = {
                    container.miniVideo.value = null
                    expandMini = true
                },
                onClose = {
                    container.releaseSharedPlayer()
                    container.miniVideo.value = null
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 86.dp),
            )
        }

        if (!playerActive) {
            FloatingNav(
                index = index,
                unreadChats = unreadChats,
                onSelect = { next ->
                    if (next != index) {
                        previousIndex = index
                        index = next
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun FloatingNav(
    index: Int,
    unreadChats: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Mono.colors
    val shape = RoundedCornerShape(R.pill)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .shadow(
                elevation = 18.dp,
                shape = shape,
                ambientColor = c.ink.copy(alpha = 0.30f),
                spotColor = c.ink.copy(alpha = 0.30f),
            )
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.line, shape),
    ) {
        val itemWidth = maxWidth / tabs.size
        val indicatorX by androidx.compose.animation.core.animateDpAsState(
            targetValue = itemWidth * index,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
            label = "navIndicator",
        )
        // Sliding ink pill behind the active tab.
        Box(
            modifier = Modifier
                .offset(x = indicatorX + 6.dp)
                .padding(vertical = 6.dp)
                .width(itemWidth - 12.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(R.pill))
                .background(c.ink),
        )
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEachIndexed { i, tab ->
                val active = i == index
                val tint by animateColorAsState(
                    targetValue = if (active) c.onInk else c.muted,
                    animationSpec = tween(220),
                    label = "navTint",
                )
                val scale by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (active) 1.12f else 1f,
                    animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f),
                    label = "navScale",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .pressScale { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Box {
                        Icon(
                            tab.icon,
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                },
                        )
                        if (i == 2 && unreadChats > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 3.dp, y = (-2).dp),
                            ) {
                                PulsingDot(size = 6.dp)
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 10.sp,
                        color = tint,
                    )
                }
            }
        }
    }
}
