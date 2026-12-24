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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalFireDepartment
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import studikitesz.avkings.app.model.Batch
import studikitesz.avkings.app.model.User
import studikitesz.avkings.app.model.obj
import studikitesz.avkings.app.model.str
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

    LaunchedEffect(user?.uid) {
        loading = true
        runCatching { Batch.list(container.api.batches()) }.onSuccess { batches = it }
        loading = false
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
                Column {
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
                AvatarBubble(user = user, size = 44.dp)
            }
        }

        val main = notices.firstOrNull { it.id != dismissed }
        if (main != null) {
            item {
                StudioCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = null,
                ) {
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

        item {
            ProgressCard(
                xp = user?.xp ?: 0,
                goal = (user?.weeklyGoal ?: 0).takeIf { it > 0 } ?: 500,
                streak = user?.streak ?: 0,
            )
        }

        item { WeekStrip(streak = user?.streak ?: 0) }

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
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.x3)) {
                    itemsIndexed(enrolled.take(12)) { index, batch ->
                        StaggeredAppear(index) { BatchTile(batch) }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(Spacing.x6)) }
    }
}

@Composable
private fun BatchTile(batch: Batch) {
    val colors = Studio.colors
    Column(
        Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(Radii.card))
            .background(colors.surface),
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
        Text(
            batch.title,
            style = MaterialTheme.typography.labelLarge,
            color = colors.ink,
            maxLines = 2,
            modifier = Modifier.padding(Spacing.x3),
        )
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

@Composable
private fun WeekStrip(streak: Int) {
    val colors = Studio.colors
    val labels = listOf("M", "T", "W", "T", "F", "S", "S")
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
    ) {
        labels.forEachIndexed { index, label ->
            val fromEnd = 6 - index
            val done = streak > fromEnd && streak > 0
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(Radii.button))
                    .background(if (done) colors.ink else colors.surface)
                    .padding(vertical = Spacing.x2),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (done) colors.inverse else colors.muted,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (done) colors.inverse else colors.divider),
                )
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

private val Any.aspect: Modifier
    get() = Modifier.aspectRatio(1f)

private fun Dp.half(): Dp = this / 2
