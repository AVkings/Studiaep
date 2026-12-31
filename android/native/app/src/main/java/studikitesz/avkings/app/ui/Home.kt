package studikitesz.avkings.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studikitesz.avkings.app.model.AdminPresence
import studikitesz.avkings.app.model.Batch
import studikitesz.avkings.app.model.Gamification
import studikitesz.avkings.app.model.NoticeItem
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space

@Composable
fun HomeScreen(
    user: User?,
    notices: List<NoticeItem>,
    unreadChats: Int,
    game: Gamification?,
    onOpenNotifications: () -> Unit,
    onOpenSallie: () -> Unit,
    onOpenTab: (Int) -> Unit,
) {
    val c = Mono.colors
    val context = LocalContext.current
    val container = remember { context.studi }
    var admins by remember { mutableStateOf<List<AdminPresence>>(emptyList()) }
    var enrolled by remember { mutableStateOf<List<Batch>>(emptyList()) }
    val unreadCount = notices.count { !it.read }
    val firstName = user?.name.orEmpty().ifBlank { "Learner" }.substringBefore(' ')

    LaunchedEffect(user?.uid) {
        runCatching { AdminPresence.list(container.api.onlineAdmins()) }
            .onSuccess { admins = it }
        runCatching { Batch.list(container.api.batches()) }.onSuccess { all ->
            val mine = user?.batches.orEmpty().toSet()
            enrolled = all.filter { it.id in mine }
        }
    }

    val lastTitle = container.prefs.lastLessonTitle
    val lastSub = container.prefs.lastLessonSub
    val lastAt = container.prefs.lastLessonAt

    MonoBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.x5),
        ) {
            Spacer(Modifier.height(Space.x3))
            Appear(delayMs = 20) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BrandMark(size = 14.dp, color = c.muted)
                        Spacer(Modifier.width(Space.x2))
                        Text(todayLabel(), style = MaterialTheme.typography.labelMedium, color = c.muted)
                    }
                    Spacer(Modifier.height(Space.x1))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${greeting()}, $firstName",
                            style = MaterialTheme.typography.headlineLarge,
                            color = c.ink,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        RoundIcon(
                            Icons.Rounded.Notifications,
                            contentDescription = "Notifications",
                            onClick = onOpenNotifications,
                            badge = unreadCount,
                        )
                    }
                }
            }

            Spacer(Modifier.height(Space.x4))

            // Streak + XP hero
            Appear(delayMs = 70) {
                StreakCard(game)
            }

            Spacer(Modifier.height(Space.x3))

            // Activity boxes (last 28 days)
            Appear(delayMs = 120) {
                MonoCard(padding = PaddingValues(Space.x4)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "STUDY ACTIVITY",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = c.muted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${game?.minutesToday ?: 0} min today",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.ink,
                        )
                    }
                    Spacer(Modifier.height(Space.x3))
                    ActivityGrid(game)
                    Spacer(Modifier.height(Space.x3))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "10 min on the app = 20 XP",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted,
                            modifier = Modifier.weight(1f),
                        )
                        val wait = game?.nextXpInSeconds ?: 0
                        Text(
                            if (wait > 0) "${(wait + 59) / 60} min to next XP" else "Start studying",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.muted,
                        )
                    }
                }
            }

            Spacer(Modifier.height(Space.x3))

            // Sallie AI card with flame aura
            Appear(delayMs = 170) {
                val shape = RoundedCornerShape(R.card)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(c.alt)
                        .border(1.dp, c.line, shape)
                        .pressScale { onOpenSallie() }
                        .padding(horizontal = Space.x4, vertical = Space.x3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Aura(glow = c.ink, intensity = 1f, modifier = Modifier.size(54.dp)) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(c.ink),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.onInk, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.width(Space.x3))
                    Column(Modifier.weight(1f)) {
                        Text("Ask Sallie", style = MaterialTheme.typography.titleMedium, color = c.ink)
                        Text(
                            "Doubt solving, quizzes and notes — anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted,
                            maxLines = 2,
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.muted, modifier = Modifier.size(20.dp))
                }
            }

            Spacer(Modifier.height(Space.x3))

            // Enrolled courses (dashboard)
            if (enrolled.isNotEmpty()) {
                Appear(delayMs = 195) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Your courses",
                                style = MaterialTheme.typography.titleLarge,
                                color = c.ink,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "See all",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(R.pill))
                                    .pressScale { onOpenTab(1) }
                                    .padding(vertical = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(Space.x2))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                            items(enrolled, key = { it.id }) { batch ->
                                MonoCard(
                                    modifier = Modifier.width(210.dp),
                                    onClick = { onOpenTab(1) },
                                    padding = PaddingValues(Space.x4),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        MonoTag("Enrolled", filled = true)
                                        Spacer(Modifier.weight(1f))
                                        Icon(
                                            Icons.Rounded.School,
                                            contentDescription = null,
                                            tint = c.muted,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(Modifier.height(Space.x3))
                                    Text(
                                        batch.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = c.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "Open course",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.muted,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(Space.x3))
            }

            // Continue learning
            Appear(delayMs = 220) {
                MonoCard(filled = true, padding = PaddingValues(Space.x4)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulsingDot(size = 6.dp)
                        Spacer(Modifier.width(Space.x2))
                        Text(
                            "CONTINUE LEARNING",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = c.muted,
                            modifier = Modifier.weight(1f),
                        )
                        if (lastTitle.isNotBlank() && lastAt > 0) {
                            Text(timeAgo(lastAt), style = MaterialTheme.typography.labelMedium, color = c.muted)
                        }
                    }
                    Spacer(Modifier.height(Space.x3))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(R.small))
                                .background(c.surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = c.ink, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(Space.x3))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (lastTitle.isNotBlank()) lastTitle else "Start learning",
                                style = MaterialTheme.typography.titleMedium,
                                color = c.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (lastTitle.isNotBlank()) lastSub.ifBlank { "Pick up where you left off" }
                                else "Your batches, lectures and notes are ready.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(Space.x4))
                    MonoButton(
                        text = if (lastTitle.isNotBlank()) "Resume lesson" else "Open catalogue",
                        icon = Icons.Rounded.PlayArrow,
                        aura = true,
                        onClick = { onOpenTab(1) },
                    )
                }
            }

            Spacer(Modifier.height(Space.x3))

            Appear(delayMs = 270) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                    StatCard(
                        label = "Unread",
                        value = unreadCount,
                        caption = listOfNotNull(
                            unreadChats.takeIf { it > 0 }?.let { "$it chat" + if (it > 1) "s" else "" },
                            unreadCount.takeIf { it > 0 }?.let { "$it notice" + if (it > 1) "s" else "" },
                        ).joinToString(" · ").ifBlank { "All caught up" },
                        dot = unreadCount > 0 || unreadChats > 0,
                        onClick = onOpenNotifications,
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        label = "Chats",
                        value = unreadChats,
                        caption = if (unreadChats == 0) "No unread messages" else "Unread messages",
                        dot = false,
                        onClick = { onOpenTab(2) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(Space.x5))
            Appear(delayMs = 320) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Live from admin", style = MaterialTheme.typography.titleLarge, color = c.ink, modifier = Modifier.weight(1f))
                        if (notices.isNotEmpty()) {
                            Text(
                                "View all",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(R.pill))
                                    .pressScale(onClick = onOpenNotifications)
                                    .padding(vertical = 4.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(Space.x2))
                    if (notices.isEmpty()) {
                        Text(
                            "No notifications yet. Messages from the admin team appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted,
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(Space.x3),
                            contentPadding = PaddingValues(end = Space.x2),
                        ) {
                            items(notices.take(6), key = { it.id }) { notice ->
                                NoticeCard(notice = notice, onClick = onOpenNotifications)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(Space.x5))
            Appear(delayMs = 370) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                    QuickTile("Learn", Icons.Rounded.MenuBook, Modifier.weight(1f)) { onOpenTab(1) }
                    QuickTile("Chats", Icons.Rounded.ChatBubbleOutline, Modifier.weight(1f)) { onOpenTab(2) }
                    QuickTile("Sallie", Icons.Rounded.AutoAwesome, Modifier.weight(1f)) { onOpenTab(3) }
                }
            }

            Spacer(Modifier.height(Space.x5))
            Appear(delayMs = 420) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Admin online", style = MaterialTheme.typography.titleLarge, color = c.ink, modifier = Modifier.weight(1f))
                        Text("Tap to chat", style = MaterialTheme.typography.labelMedium, color = c.muted)
                    }
                    Spacer(Modifier.height(Space.x3))
                    val online = admins.filter { it.online }
                    if (online.isEmpty()) {
                        Text(
                            "No admin is online right now. Messages still reach the team.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.muted,
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                            items(online, key = { it.uid }) { admin ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(64.dp)
                                        .clip(RoundedCornerShape(R.small))
                                        .pressScale { onOpenTab(2) },
                                ) {
                                    Box {
                                        MonoAvatar(admin.displayName.ifBlank { "Admin" }, size = 46.dp)
                                        Box(Modifier.align(Alignment.BottomEnd).padding(2.dp)) {
                                            PulsingDot(color = c.ok, size = 9.dp)
                                        }
                                    }
                                    Spacer(Modifier.height(Space.x1))
                                    Text(
                                        admin.displayName.ifBlank { "Admin" }.substringBefore(' '),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun StreakCard(game: Gamification?) {
    val c = Mono.colors
    val streak = game?.streak ?: 0
    val best = game?.best ?: 0
    val level = game?.level ?: 1
    val xp = game?.xp ?: 0
    val progress = game?.levelProgress ?: 0f
    val into = game?.levelInto ?: 0
    val next = game?.levelNext ?: 100

    MonoCard(filled = true, padding = PaddingValues(Space.x4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Aura(glow = c.ink, intensity = if (streak > 0) 1f else 0.35f, modifier = Modifier.size(64.dp)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(c.ink),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = c.onInk,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(Space.x3))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    CountingText(value = streak, style = MaterialTheme.typography.headlineMedium, color = c.ink)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (streak == 1) "day streak" else "day streak",
                        style = MaterialTheme.typography.titleSmall,
                        color = c.ink,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                Text(
                    if (best > 0) "Best: $best day" + if (best == 1) "" else "s" else "Study today to start your streak",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.muted,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                MonoTag("LV $level", filled = true)
                Spacer(Modifier.height(Space.x1))
                Text("$xp XP", style = MaterialTheme.typography.titleSmall, color = c.ink)
            }
        }
        Spacer(Modifier.height(Space.x3))
        ProgressLine(progress)
        Spacer(Modifier.height(Space.x2))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$into / $next XP", style = MaterialTheme.typography.labelSmall, color = c.muted, modifier = Modifier.weight(1f))
            Text("Level ${level + 1} awaits", style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
    }
}

@Composable
private fun ActivityGrid(game: Gamification?) {
    val c = Mono.colors
    val days = game?.activity.orEmpty()
    val cells = 28
    val start = (cells - days.size).coerceAtLeast(0)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (row in 0 until 4) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                for (col in 0 until 7) {
                    val index = row * 7 + col
                    val day = days.getOrNull(index - start)
                    val level = day?.level ?: 0
                    val isToday = index == cells - 1
                    val alpha = when (level) {
                        0 -> 1f
                        1 -> 0.20f
                        2 -> 0.42f
                        3 -> 0.68f
                        else -> 1f
                    }
                    val bg = if (level == 0) c.alt else c.ink.copy(alpha = alpha)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(bg)
                            .then(
                                if (isToday) Modifier.border(1.dp, c.ink, RoundedCornerShape(7.dp)) else Modifier,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: Int,
    caption: String,
    dot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Mono.colors
    MonoCard(modifier = modifier, onClick = onClick, padding = PaddingValues(Space.x4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.weight(1f))
            if (dot) PulsingDot(size = 7.dp)
        }
        Spacer(Modifier.height(Space.x1))
        CountingText(value = value, style = MaterialTheme.typography.headlineMedium, color = c.ink)
        Text(caption, style = MaterialTheme.typography.labelMedium, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NoticeCard(notice: NoticeItem, onClick: () -> Unit) {
    val c = Mono.colors
    MonoCard(
        modifier = Modifier.width(260.dp),
        onClick = onClick,
        padding = PaddingValues(Space.x4),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoTag(if (!notice.read) "Live" else "Notice", filled = !notice.read, danger = !notice.read)
            Spacer(Modifier.weight(1f))
            Text(noticeTime(notice.at), style = MaterialTheme.typography.labelSmall, color = c.muted)
        }
        Spacer(Modifier.height(Space.x3))
        Text(
            notice.title.ifBlank { "Notification" },
            style = MaterialTheme.typography.titleMedium,
            color = c.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (notice.body.isNotBlank()) {
            Spacer(Modifier.height(Space.x1))
            Text(
                notice.body,
                style = MaterialTheme.typography.bodySmall,
                color = c.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickTile(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val c = Mono.colors
    MonoCard(modifier = modifier, onClick = onClick, padding = PaddingValues(Space.x3)) {
        Icon(icon, contentDescription = null, tint = c.ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(Space.x3))
        Text(label, style = MaterialTheme.typography.titleSmall, color = c.ink, maxLines = 1)
    }
}
