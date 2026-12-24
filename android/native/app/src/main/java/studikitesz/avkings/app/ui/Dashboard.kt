package studikitesz.avkings.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import studikitesz.avkings.app.model.Batch
import studikitesz.avkings.app.model.LeaderRow
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.model.obj
import studikitesz.avkings.app.model.str
import studikitesz.avkings.app.ui.components.EmptyState
import studikitesz.avkings.app.ui.components.SectionHeader
import studikitesz.avkings.app.ui.components.StudioCard
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.motion.Motion
import studikitesz.avkings.app.ui.motion.RollingNumber
import studikitesz.avkings.app.ui.motion.ShimmerCard
import studikitesz.avkings.app.ui.motion.StaggeredAppear
import studikitesz.avkings.app.ui.theme.Radii
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import kotlinx.coroutines.tasks.await
import java.util.Calendar

private data class Notice(val id: String, val title: String, val body: String)

@Composable
fun DashboardScreen(
    user: User?,
    onRefresh: () -> Unit,
    onOpenExplore: () -> Unit,
) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors

    var batches by remember { mutableStateOf<List<Batch>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var notices by remember { mutableStateOf<List<Notice>>(emptyList()) }
    var dismissed by remember { mutableStateOf<String?>(null) }
    var topRanks by remember { mutableStateOf<List<LeaderRow>>(emptyList()) }
    var showFocus by remember { mutableStateOf(false) }
    var showTasks by remember { mutableStateOf(false) }
    val studyTasks by container.prefs.tasks.collectAsState()
    val pendingTasks = studyTasks.count { !it.done }
    var openBatch by remember { mutableStateOf<Batch?>(null) }
    var showRanks by remember { mutableStateOf(false) }
    var showNotices by remember { mutableStateOf(false) }
    var showAi by remember { mutableStateOf(false) }
    var showRooms by remember { mutableStateOf(false) }
    var timetableBatch by remember { mutableStateOf<Batch?>(null) }
    val onlineAdmins = rememberOnlineAdmins()
    val pack by container.prefs.premiumPack.collectAsState()

    LaunchedEffect(user?.uid) {
        loading = true
        container.prefs.markActive(0)
        runCatching { Batch.list(container.api.batches()) }.onSuccess { batches = it }
        loading = false
    }

    LaunchedEffect(user?.uid) {
        if (user == null) return@LaunchedEffect
        container.prefs.saveWidgetSnapshot(user.name, user.xp, user.streak)
        studikitesz.avkings.app.feature.widget.StudiWidget.refresh(context)
        runCatching { LeaderRow.list(container.api.leaderboard(5)) }.onSuccess { topRanks = it.take(3) }
    }

    LaunchedEffect(user?.uid) {
        runCatching {
            com.google.firebase.firestore.FirebaseFirestore.getInstance()
                .collection("announcements")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(3)
                .get()
                .await()
                .documents
                .mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    if (data["active"] == false) return@mapNotNull null
                    Notice(
                        id = doc.id,
                        title = (data["title"] as? String).orEmpty(),
                        body = (data["body"] as? String).orEmpty(),
                    )
                }
        }.onSuccess { notices = it }
    }

    if (showTasks) {
        TasksScreen(
            onBack = { showTasks = false },
            onFocus = {
                showTasks = false
                showFocus = true
            },
        )
        return
    }
    if (showFocus) {
        FocusTimerScreen(onBack = { showFocus = false })
        return
    }
    if (openBatch != null) {
        CourseDetailScreen(batch = openBatch!!, onBack = { openBatch = null })
        return
    }
    if (showRanks) {
        LeaderboardScreen(user = user, onBack = { showRanks = false })
        return
    }
    if (showNotices) {
        NotificationsScreen(onBack = { showNotices = false })
        return
    }
    if (showAi) {
        AiTutorScreen(onBack = { showAi = false })
        return
    }
    if (showRooms) {
        StudyRoomsScreen(user = user, onBack = { showRooms = false })
        return
    }
    val ttBatch = timetableBatch
    if (ttBatch != null) {
        TimetableScreen(batch = ttBatch, onBack = { timetableBatch = null })
        return
    }

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Still up"
    }
    val name = user?.name?.trim()?.ifBlank { null } ?: "learner"
    val enrolled = batches.filter { batch -> user?.batches?.contains(batch.id) == true }
        .ifEmpty { batches }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = Spacing.x4,
            end = Spacing.x4,
            top = Spacing.x3,
            bottom = Spacing.x8,
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.x3),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "$greeting, $name",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.ink,
                    )
                    Text(
                        "Small steps today. Big streak tomorrow.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .bounceClick { showNotices = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Notifications,
                        contentDescription = "Notifications",
                        tint = colors.ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(Spacing.x2))
                AvatarBubble(user = user, size = 40.dp)
            }
        }

        if (pack == "manga") {
            item { MangaBanner(height = 84) }
        }

        val main = notices.firstOrNull { it.id != dismissed }
        if (main != null) {
            item {
                StudioCard(modifier = Modifier.fillMaxWidth(), onClick = null) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "ANNOUNCEMENT",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                            Text(
                                main.title.ifBlank { "Update" },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.ink,
                            )
                            if (main.body.isNotBlank()) {
                                Text(
                                    main.body.take(160),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.muted,
                                )
                            }
                        }
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Dismiss",
                            tint = colors.muted,
                            modifier = Modifier
                                .size(20.dp)
                                .bounceClick { dismissed = main.id },
                        )
                    }
                }
            }
        }

        item { AdminOnlineCard(onlineAdmins) }

        item {
            StudioCard(Modifier.fillMaxWidth(), onClick = { showTasks = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Study tasks",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.ink,
                        )
                        Text(
                            when {
                                studyTasks.isEmpty() -> "Plan today's study, tick it off, then focus."
                                pendingTasks == 0 -> "All tasks done. Plan the next ones."
                                pendingTasks == 1 -> "1 task to do today."
                                else -> "$pendingTasks tasks to do today."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.muted,
                        )
                    }
                    Text("Open", style = MaterialTheme.typography.labelMedium, color = colors.ink)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.x2)) {
                ShortcutTile(
                    title = "AI Tutor",
                    hint = "Solve, notes, summaries",
                    modifier = Modifier.weight(1f),
                ) { showAi = true }
                ShortcutTile(
                    title = "Study Rooms",
                    hint = "Chat & focus together",
                    modifier = Modifier.weight(1f),
                ) { showRooms = true }
                ShortcutTile(
                    title = "Time Table",
                    hint = "Batch schedule",
                    modifier = Modifier.weight(1f),
                ) {
                    val target = enrolled.firstOrNull()
                        ?: batches.firstOrNull()
                    if (target != null) {
                        timetableBatch = target
                    } else {
                        container.banner.value = "Pick a batch in Explore first — its time table will show here."
                    }
                }
            }
        }

        item {
            ProgressCard(
                xp = user?.xp ?: 0,
                goal = (user?.weeklyGoal ?: 0).takeIf { it > 0 } ?: 500,
                streak = user?.streak ?: 0,
            )
        }

        item { ActivityStrip() }

        item {
            SectionHeader(
                title = "Your batches",
                trailing = "See all",
                onTrailing = onOpenExplore,
            )
        }

        item {
            if (loading) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.x3)) {
                    items(3) { ShimmerCard(height = 128.dp, width = 168.dp) }
                }
            } else if (enrolled.isEmpty()) {
                EmptyState("No batches yet", "Open Explore and pick your exam track.")
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.x3)) {
                    itemsIndexed(enrolled.take(12)) { index, batch ->
                        StaggeredAppear(index) {
                            BatchTile(batch) { openBatch = batch }
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Leaderboard",
                trailing = "See all",
                onTrailing = { showRanks = true },
            )
        }

        item {
            StudioCard(Modifier.fillMaxWidth()) {
                if (topRanks.isEmpty()) {
                    Text(
                        "Ranks appear after the first week of XP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                } else {
                    topRanks.forEachIndexed { index, row ->
                        if (index > 0) Spacer(Modifier.height(Spacing.x2))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.muted,
                                modifier = Modifier.width(28.dp),
                            )
                            Text(
                                row.name.ifBlank { "Learner" },
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.ink,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${row.xp} XP",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.muted,
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(Spacing.x6)) }
    }
}

@Composable
private fun ShortcutTile(
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = Studio.colors
    Column(
        modifier
            .clip(RoundedCornerShape(Radii.card))
            .background(colors.surface)
            .bounceClick(onClick = onClick)
            .padding(Spacing.x3),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.ink)
        Text(
            hint,
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
            modifier = Modifier.padding(top = Spacing.x1),
        )
    }
}

@Composable
private fun BatchTile(batch: Batch, onClick: () -> Unit) {
    val colors = Studio.colors
    Column(
        Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(Radii.card))
            .background(colors.surface)
            .bounceClick(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .background(colors.divider),
        ) {
            if (batch.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = batch.thumbnail,
                    contentDescription = batch.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(Modifier.padding(Spacing.x3)) {
            Text(
                batch.title,
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
                maxLines = 2,
            )
            Text(
                "Open course",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun ProgressCard(xp: Int, goal: Int, streak: Int) {
    val colors = Studio.colors
    val ratio = (xp.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f)
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(ratio) {
        sweep.animateTo(ratio, Motion.springSpec())
    }
    val pulse = rememberInfiniteTransition(label = "flame")
    val flame by pulse.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "flameScale",
    )

    StudioCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 8.dp.toPx()
                    drawArc(
                        color = colors.divider,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                    )
                    drawArc(
                        color = colors.ink,
                        startAngle = -90f,
                        sweepAngle = 360f * sweep.value,
                        useCenter = false,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                    )
                }
                Text(
                    "${(ratio * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            }
            Spacer(Modifier.width(Spacing.x4))
            Column(Modifier.weight(1f)) {
                Text("Weekly XP", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text(
                    "$xp / $goal",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.ink,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.LocalFireDepartment,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { scaleX = flame; scaleY = flame },
                    )
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.height(24.dp)) {
                        RollingNumber(value = streak, style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("day streak", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                }
            }
        }
    }
}

/** Seven-day activity track kept on the device. */
@Composable
private fun ActivityStrip() {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    val labels = listOf("M", "T", "W", "T", "F", "S", "S")
    val today = Calendar.getInstance()
    val active = container.prefs.activityDays()

    Column {
        Text(
            "This week",
            style = MaterialTheme.typography.labelMedium,
            color = colors.muted,
        )
        Spacer(Modifier.height(Spacing.x2))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
        ) {
            labels.forEachIndexed { index, label ->
                val offset = index - 6
                val day = container.prefs.dayKey(offset)
                val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
                val done = active.contains(day)
                val minutes = container.prefs.minutesOn(day)
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(Radii.button))
                        .background(if (done) colors.ink else colors.surface)
                        .padding(vertical = Spacing.x2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        labels[cal.get(Calendar.DAY_OF_WEEK) - 1],
                        style = MaterialTheme.typography.labelSmall,
                        color = if (done) colors.inverse else colors.muted,
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (done) colors.inverse else colors.divider),
                    )
                    if (minutes > 0) {
                        Text(
                            "${minutes}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (done) colors.inverse else colors.muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AvatarBubble(user: User?, size: Dp = 40.dp) {
    val colors = Studio.colors
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        if (!user?.photo.isNullOrBlank()) {
            AsyncImage(
                model = user?.photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val initial = (user?.name?.take(1) ?: "S").uppercase()
            Text(initial, style = MaterialTheme.typography.titleMedium, color = colors.ink)
        }
    }
}
