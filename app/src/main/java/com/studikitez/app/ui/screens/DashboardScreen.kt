package com.studikitez.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.studikitez.app.data.Batch
import com.studikitez.app.data.ContentItem
import com.studikitez.app.data.FreeScreen
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.Avatar
import com.studikitez.app.ui.components.EmptyState
import com.studikitez.app.ui.components.GlassCard
import com.studikitez.app.ui.components.Pill
import com.studikitez.app.ui.components.RingLoader
import com.studikitez.app.ui.components.SectionTitle
import com.studikitez.app.ui.components.enterFade
import com.studikitez.app.ui.theme.EffectText

@Composable
fun DashboardScreen(
  vm: MainViewModel,
  onExplore: () -> Unit,
  onOpenBatch: (Batch) -> Unit,
  @Suppress("UNUSED_PARAMETER") onOpenPlayer: (ContentItem) -> Unit,
  onNotifications: () -> Unit,
  onAppearance: () -> Unit,
) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val profile = ui.profile
  LaunchedEffect(Unit) { vm.loadBatches() }

  val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
  val greeting = when {
    hour < 5 -> "Still up"
    hour < 12 -> "Good morning"
    hour < 17 -> "Good afternoon"
    else -> "Good evening"
  }

  AuroraBackground {
    LazyColumn(
      Modifier.fillMaxSize(),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item {
        Row(Modifier.enterFade(0), verticalAlignment = Alignment.CenterVertically) {
          Avatar(
            name = profile?.displayName ?: ui.session.name,
            photo = profile?.photo ?: ui.session.photo,
            size = 46.dp,
          )
          Spacer(Modifier.width(12.dp))
          Column(Modifier.weight(1f)) {
            Text(greeting, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            EffectText(
              text = profile?.displayName?.takeIf { it.isNotBlank() } ?: ui.session.firstName,
              effectId = if (profile?.hasPremium == true) profile.profileEffect else "none",
              design = ui.design,
              style = MaterialTheme.typography.titleLarge,
              modifier = Modifier.fillMaxWidth(),
            )
          }
          val badgeScale by animateFloatAsState(
            if (ui.unread > 0) 1f else 0.6f,
            spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
            label = "badge",
          )
          Box(
            Modifier.size(44.dp).clip(CircleShape)
              .background(MaterialTheme.colorScheme.surfaceVariant)
              .clickable(onClick = onNotifications),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Rounded.Notifications, contentDescription = "Notifications", modifier = Modifier.size(21.dp))
            if (ui.unread > 0) {
              Box(
                Modifier.size(17.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error)
                  .align(Alignment.TopEnd)
                  .graphicsLayer { scaleX = badgeScale; scaleY = badgeScale },
                contentAlignment = Alignment.Center,
              ) {
                Text("${ui.unread.coerceAtMost(9)}", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }

      item {
        Box(Modifier.enterFade(80)) {
          StreakHero(
            minutes = profile?.dailyMinutes ?: 30,
            xp = profile?.xp ?: 0,
            streak = profile?.streak ?: 0,
            best = profile?.bestStreak ?: 0,
            onAppearance = onAppearance,
          )
        }
      }

      if (ui.screens.isNotEmpty()) {
        item {
          Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            ui.screens.take(6).forEachIndexed { index, screen ->
              Box(Modifier.enterFade(index * 60)) { AnnouncementCard(screen) }
            }
          }
        }
      }

      item {
        Column(Modifier.enterFade(140)) {
          SectionTitle("Quick jumps", "Browse all", onExplore)
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction("Explore", "Batches & notes", Icons.Rounded.Explore, onExplore, Modifier.weight(1f))
            QuickAction("Community", "Your people", Icons.Rounded.Groups, { vm.toast("Open the Community tab") }, Modifier.weight(1f))
          }
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction("Messages", if (ui.unread > 0) "${ui.unread} new" else "Chats & calls", Icons.Rounded.Forum, { vm.toast("Open the Messages tab") }, Modifier.weight(1f))
            QuickAction("Look", "Themes & icons", Icons.Rounded.Palette, onAppearance, Modifier.weight(1f))
          }
        }
      }

      item { SectionTitle("Your batches", if (ui.loadingBatches) "Loading" else "${ui.batches.size} live") }

      if (ui.loadingBatches && ui.batches.isEmpty()) {
        item {
          Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
            RingLoader()
          }
        }
      } else if (ui.batches.isEmpty()) {
        item { EmptyState("📚", "No batches yet", "New batches appear here as soon as the team publishes them.") }
      } else {
        itemsIndexed(ui.batches.take(8)) { index, batch ->
          Box(Modifier.enterFade(index * 45)) { BatchRow(batch) { onOpenBatch(batch) } }
        }
      }

      item {
        GlassCard(Modifier.fillMaxWidth().enterFade(200)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
              Text(
                if (profile?.hasPremium == true) "Premium is active" else "Go Premium",
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                if (profile?.hasPremium == true) "Name effects, icon packs and frames are unlocked."
                else "Name effects, icon packs, frames and badges.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
              )
            }
            Pill(if (profile?.hasPremium == true) "Active" else "See", filled = true, onClick = onAppearance)
          }
        }
      }
    }
  }
}

@Composable
private fun StreakHero(minutes: Int, xp: Int, streak: Int, best: Int, onAppearance: () -> Unit) {
  val pulse = rememberInfiniteTransition(label = "hero-dot")
  val dotAlpha by pulse.animateFloat(
    0.3f, 1f,
    infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
    label = "dot",
  )
  val level = (xp / 250).coerceAtLeast(0) + 1
  val targetProgress = ((xp % 250) / 250f).coerceIn(0.05f, 1f)
  val sweep = remember { Animatable(0f) }
  val streakCount = remember { Animatable(0f) }
  LaunchedEffect(xp, streak) {
    sweep.animateTo(targetProgress, tween(1100, easing = FastOutSlowInEasing))
    streakCount.animateTo(streak.toFloat(), tween(900, easing = FastOutSlowInEasing))
  }
  val primary = MaterialTheme.colorScheme.primary

  Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
      .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
      .clickable(onClick = onAppearance)
      .padding(20.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
          val stroke = 8.dp.toPx()
          drawArc(
            color = Color.White.copy(alpha = 0.12f),
            startAngle = -90f, sweepAngle = 360f, useCenter = false,
            style = Stroke(stroke, cap = StrokeCap.Round),
            topLeft = Offset(stroke / 2, stroke / 2),
            size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
          )
          drawArc(
            color = primary,
            startAngle = -90f, sweepAngle = 360f * sweep.value, useCenter = false,
            style = Stroke(stroke, cap = StrokeCap.Round),
            topLeft = Offset(stroke / 2, stroke / 2),
            size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
          )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text("Lv $level", fontWeight = FontWeight.Black, fontSize = 19.sp)
          Text("$xp XP", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.5.sp)
        }
      }
      Spacer(Modifier.width(16.dp))
      Column(Modifier.weight(1f)) {
        Text("DAILY MOMENTUM", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.Bottom) {
          Text("${streakCount.value.toInt()}", fontSize = 40.sp, fontWeight = FontWeight.Black, lineHeight = 42.sp)
          Text("  day streak", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(bottom = 7.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
          if (streak == 0) "Start with $minutes minutes today" else "Best: $best days · target $minutes min",
          color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Pill("Keep going")
          Pill("+${(minutes * 2).coerceAtLeast(10)} XP", filled = true)
        }
      }
    }
    Box(
      Modifier.align(Alignment.TopEnd).size(10.dp).clip(CircleShape)
        .background(primary.copy(alpha = dotAlpha))
    )
  }
}

@Composable
private fun AnnouncementCard(screen: FreeScreen) {
  Box(
    Modifier.width(208.dp).height(116.dp).clip(RoundedCornerShape(22.dp))
      .background(MaterialTheme.colorScheme.surfaceVariant)
      .padding(16.dp)
  ) {
    Column(Modifier.fillMaxSize()) {
      if (screen.emoji.isNotBlank()) Text(screen.emoji, fontSize = 20.sp)
      Spacer(Modifier.weight(1f))
      Text(screen.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
      if (screen.subtitle.isNotBlank()) {
        Text(screen.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun QuickAction(
  title: String,
  subtitle: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  GlassCard(modifier = modifier, padding = 14.dp, onClick = onClick) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
    Spacer(Modifier.height(10.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp)
    Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp)
  }
}

@Composable
fun BatchRow(batch: Batch, onClick: () -> Unit) {
  GlassCard(Modifier.fillMaxWidth(), padding = 12.dp, onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        Modifier.size(width = 64.dp, height = 56.dp).clip(RoundedCornerShape(14.dp))
          .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
      ) {
        if (batch.thumbnail.startsWith("http")) {
          AsyncImage(
            model = batch.thumbnail, contentDescription = batch.title,
            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
          )
        } else {
          Text(
            batch.title.trim().take(2).uppercase(),
            fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, fontSize = 18.sp,
          )
        }
      }
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(batch.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("Tap to open lessons", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
      }
      Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
  }
}
