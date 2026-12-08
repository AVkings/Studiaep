package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.example.ui.theme.PureWhite
import com.example.ui.theme.InkBlack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.AppVersionInfo
import com.example.data.BatchItem
import com.example.data.CourseProgress
import com.example.data.LatestBatchUpload
import com.example.data.ProfileEffectPreset
import com.example.data.SessionStore
import com.example.data.UserProfile
import com.example.ui.components.AnimatedCounterText
import com.example.ui.components.BrandMark
import com.example.ui.components.DuolingoProgressBar
import com.example.ui.components.PulsingBadgeDot
import com.example.ui.components.StaggeredEntrance
import com.example.ui.components.StatPill
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.ui.components.PremiumNameText
import java.util.Calendar
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(
  profile: UserProfile?,
  isGuest: Boolean,
  batches: List<BatchItem>,
  enrolledIds: List<String>,
  mainBatchId: String,
  progressByBatch: Map<String, CourseProgress>,
  activityMap: Map<String, Int>,
  profileEffects: List<ProfileEffectPreset>,
  availableUpdate: AppVersionInfo? = null,
  unreadAlertsCount: Int = 0,
  showTelegramBanner: Boolean = false,
  latestUpload: LatestBatchUpload? = null,
  blooperText: String = "",
  onOpenBatch: (BatchItem) -> Unit,
  onExploreBatches: () -> Unit,
  onOpenLogin: () -> Unit,
  onOpenUpdate: () -> Unit = {},
  onOpenAlerts: () -> Unit = {},
  onOpenTelegram: () -> Unit = {},
  onOpenReportIssue: () -> Unit = {},
  onShuffleBlooper: () -> Unit = {},
  onBoopMascot: () -> Unit = {},
) {
  val scheme = MaterialTheme.colorScheme
  val myIds = remember(profile, enrolledIds) {
    val ob = profile?.onboarding?.batches.orEmpty()
    if (ob.isNotEmpty()) ob else enrolledIds
  }
  val myBatches = remember(batches, myIds) {
    if (myIds.isEmpty()) batches.take(4) else batches.filter { myIds.contains(it.id) }
  }
  val activeMain = remember(myBatches, mainBatchId, batches) {
    myBatches.firstOrNull { it.id == mainBatchId }
      ?: myBatches.firstOrNull()
      ?: batches.firstOrNull()
  }
  val mainProg = activeMain?.let { progressByBatch[it.id] }
  val mainTotal = mainProg?.watched?.size ?: 0
  val mainDone = mainProg?.completedCount ?: 0
  val mainPct = if (mainTotal > 0) (mainDone * 100f / mainTotal).toInt() else 0

  val firstName = remember(profile) {
    val raw = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Learner"
    raw.replace(Regex("^\\+91\\s*"), "").split(" ").firstOrNull().orEmpty().ifBlank { "Learner" }
  }

  val streak = profile?.gamification?.streakCurrent ?: 0
  val infTransition = rememberInfiniteTransition(label = "streakPulse")
  val streakScale by infTransition.animateFloat(
    initialValue = 1f,
    targetValue = if (streak > 0) 1.05f else 1f,
    animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
    label = "streakScale",
  )

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // Duolingo-inspired monochrome header + notification bell + stats pills
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          BrandMark(size = 36.dp, onBoop = onBoopMascot)
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            PremiumNameText(
              text = if (isGuest) "Free Preview" else "Hi, $firstName",
              profileEffect = profile?.profileEffect ?: "none",
              nameColor = profile?.nameColor.orEmpty(),
              premiumActive = profile?.hasPremiumAccess() == true,
              effects = profileEffects,
              fallback = scheme.onSurface,
              style = MaterialTheme.typography.titleLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (isGuest) "Tap S to boop · Free preview" else "${profile?.onboarding?.dailyMinutes ?: 30}m goal · Tap S to boop",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
            if (profile?.hasPremiumAccess() == true) {
              val expiry = profile.subscriptionExpiresAt
              val expiryLabel = if (expiry > 0L) " · through ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(expiry))}" else ""
              Text(
                text = (profile.premiumPlan.ifBlank { "Premium member" }) + expiryLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = PureWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box {
            IconButton(
              onClick = onOpenAlerts,
              modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .border(1.5.dp, scheme.outline, CircleShape)
                .testTag("home_notifications_button"),
            ) {
              Icon(
                imageVector = Icons.Default.Notifications,
                contentDescription = "Notifications and messages",
                modifier = Modifier.size(18.dp),
              )
            }
            if (unreadAlertsCount > 0) {
              PulsingBadgeDot(
                modifier = Modifier
                  .align(Alignment.TopEnd)
                  .padding(top = 4.dp, end = 4.dp)
              )
            }
          }
          StatPill(
            icon = Icons.Default.LocalFireDepartment,
            value = "${streak}d",
            label = "Streak",
            modifier = Modifier.scale(streakScale),
          )
          StatPill(
            icon = Icons.Default.Bolt,
            value = "${profile?.gamification?.xp ?: 0}",
            label = "XP",
            inverted = true,
          )
        }
      }
    }

    if (availableUpdate != null) {
      item {
        AnimatedVisibility(visible = true, enter = fadeIn() + slideInVertically { -it / 3 }) {
          TactileCard(
            selected = true,
            onClick = onOpenUpdate,
            modifier = Modifier.testTag("home_update_banner"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.SystemUpdate, contentDescription = null)
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                  Text(
                    text = "Update Available · v${availableUpdate.version.ifBlank { "${availableUpdate.versionCode}" }}",
                    style = MaterialTheme.typography.titleMedium,
                  )
                  Text(
                    text = availableUpdate.notes.ifBlank { "Tap to download the latest APK." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              Spacer(modifier = Modifier.width(10.dp))
              TactileButton(
                onClick = onOpenUpdate,
                height = 42.dp,
                modifier = Modifier.width(88.dp),
              ) {
                Text("Update", style = MaterialTheme.typography.labelLarge)
              }
            }
          }
        }
      }
    }

    if (showTelegramBanner && !isGuest) {
      item {
        TactileCard(
          onClick = onOpenTelegram,
          modifier = Modifier.testTag("home_telegram_banner"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(10.dp))
              Column {
                Text("Join @studikitesz on Telegram", style = MaterialTheme.typography.titleSmall)
                Text(
                  "Get instant class drops & verify with @Studikitesbot",
                  style = MaterialTheme.typography.labelSmall,
                  color = scheme.onSurfaceVariant,
                )
              }
            }
            Spacer(modifier = Modifier.width(8.dp))
            TactileButton(
              onClick = onOpenTelegram,
              primary = false,
              height = 40.dp,
              modifier = Modifier.width(78.dp),
            ) {
              Text("Join", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
    }

    if (isGuest) {
      item {
        TactileCard(
          selected = true,
          onClick = onOpenLogin,
          modifier = Modifier.testTag("guest_signin_banner"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Sync your batches & streak", style = MaterialTheme.typography.titleMedium)
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                "First lecture of every batch is free. Sign in with OTP or Google anytime.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            TactileButton(
              onClick = onOpenLogin,
              height = 42.dp,
              modifier = Modifier.width(92.dp),
            ) {
              Text("Sign in", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
    }

    if (latestUpload != null && !isGuest) {
      item {
        StaggeredEntrance(index = 0) {
          TactileCard(
            onClick = {
              batches.firstOrNull { it.id == latestUpload.batchId }?.let(onOpenBatch)
            },
            modifier = Modifier.testTag("home_latest_upload_card"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Default.NewReleases, contentDescription = null, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "LATEST ${if (latestUpload.itemType == "pdf") "NOTES" else "LECTURE"} · ${latestUpload.batchTitle}",
                  style = MaterialTheme.typography.labelSmall,
                  color = scheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                  text = latestUpload.itemTitle,
                  style = MaterialTheme.typography.titleSmall,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }

    // Continue Learning Hero Card
    if (activeMain != null) {
      item {
        val animatedSweep by animateFloatAsState(
          targetValue = (mainPct / 100f) * 360f,
          animationSpec = spring(stiffness = 180f),
          label = "heroRing",
        )
        StaggeredEntrance(index = 1) {
          TactileCard(
            selected = true,
            onClick = { onOpenBatch(activeMain) },
            modifier = Modifier.testTag("continue_learning_card"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "CURRENT PATH · BATCH ${activeMain.id}",
                  style = MaterialTheme.typography.labelSmall,
                  color = scheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = activeMain.title,
                  style = MaterialTheme.typography.headlineSmall,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = mainProg?.lastTitle?.takeIf { it.isNotBlank() } ?: "Pick up your next lecture",
                  style = MaterialTheme.typography.bodyMedium,
                  color = scheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(modifier = Modifier.width(12.dp))
              Box(
                modifier = Modifier.size(64.dp),
                contentAlignment = Alignment.Center,
              ) {
                val ringTrack = scheme.outline
                val ringFill = scheme.primary
                Canvas(modifier = Modifier.size(60.dp)) {
                  val stroke = 6.dp.toPx()
                  drawArc(
                    color = ringTrack,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                  )
                  drawArc(
                    color = ringFill,
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                  )
                }
                Text(
                  text = "$mainPct%",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                )
              }
            }

            Spacer(modifier = Modifier.height(14.dp))
            TactileButton(
              onClick = { onOpenBatch(activeMain) },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("continue_batch_button"),
            ) {
              Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Continue Learning", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
    }

    // Duolingo-style Quick Metrics Row with animated roll-up counters
    item {
      val totalCompleted = progressByBatch.values.sumOf { it.completedCount }
      StaggeredEntrance(index = 2) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          TactileCard(modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.height(6.dp))
            AnimatedCounterText(target = totalCompleted)
            Text("Done", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
          }
          TactileCard(modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.height(6.dp))
            AnimatedCounterText(target = profile?.gamification?.streakBest ?: 0, suffix = "d")
            Text("Best streak", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
          }
          TactileCard(modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.height(6.dp))
            AnimatedCounterText(target = myBatches.size)
            Text("Batches", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
          }
        }
      }
    }

    // Study Quest & Bloopers Reel
    if (blooperText.isNotBlank()) {
      item {
        val todayPoints = activityMap[SessionStore.todayKey(Date())] ?: 0
        val questGoal = 5
        val questProgress = (todayPoints.toFloat() / questGoal).coerceIn(0f, 1f)
        StaggeredEntrance(index = 3) {
          TactileCard(
            onClick = onShuffleBlooper,
            modifier = Modifier.testTag("home_blooper_card"),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("DAILY QUEST · $todayPoints/$questGoal PTS", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
              }
              Icon(Icons.Default.Casino, contentDescription = "Shuffle blooper", modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.height(8.dp))
            DuolingoProgressBar(progress = questProgress, height = 8.dp)
            Spacer(modifier = Modifier.height(10.dp))
            AnimatedContent(
              targetState = blooperText,
              transitionSpec = { (fadeIn(tween(220)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(140)) },
              label = "blooperQuip",
            ) { text ->
              Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
              )
            }
          }
        }
      }
    }

    // Study Pulse Heatmap (Last 10 weeks = 70 days)
    if (!isGuest) {
      item {
        StaggeredEntrance(index = 4) {
          TactileCard(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("STUDY PULSE", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
              val activeDays = activityMap.values.count { it > 0 }
              Text("$activeDays active days", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.height(10.dp))
            StudyHeatmapRow(activityMap = activityMap)
          }
        }
      }
    }

    // Section Header: My Batches
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (isGuest) "Featured Batches" else "Your Batches",
          style = MaterialTheme.typography.titleLarge,
        )
        Row(
          modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onExploreBatches)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("see_all_batches_button"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Browse all", style = MaterialTheme.typography.labelLarge)
        }
      }
    }

    itemsIndexed(myBatches, key = { _, it -> it.id }) { idx, batch ->
      val prog = progressByBatch[batch.id]
      val total = prog?.watched?.size ?: 0
      val done = prog?.completedCount ?: 0
      val frac = if (total > 0) done.toFloat() / total else 0f

      StaggeredEntrance(index = idx) {
        TactileCard(
          onClick = { onOpenBatch(batch) },
          modifier = Modifier.testTag("home_batch_${batch.id}"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            AsyncImage(
              model = batch.thumbnail,
              contentDescription = batch.title,
              modifier = Modifier
                .size(width = 96.dp, height = 58.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.surfaceVariant),
              contentScale = ContentScale.Crop,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "BATCH ${batch.id}",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
              )
              Text(
                text = batch.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              if (total > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                DuolingoProgressBar(progress = frac, height = 8.dp)
              }
            }
          }
        }
      }
    }

    item {
      TactileButton(
        onClick = onOpenReportIssue,
        primary = false,
        height = 46.dp,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("home_report_issue_button"),
      ) {
        Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Report a Broken Lecture or Issue", style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}

@Composable
private fun StudyHeatmapRow(activityMap: Map<String, Int>) {
  val scheme = MaterialTheme.colorScheme
  val days = remember(activityMap) {
    val cal = Calendar.getInstance()
    val out = mutableListOf<Pair<String, Int>>()
    for (i in 69 downTo 0) {
      val c = cal.clone() as Calendar
      c.add(Calendar.DAY_OF_YEAR, -i)
      val key = SessionStore.todayKey(Date(c.timeInMillis))
      out.add(key to (activityMap[key] ?: 0))
    }
    out.chunked(7)
  }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    days.forEach { week ->
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        week.forEach { (_, count) ->
          val alpha = when {
            count <= 0 -> 0.08f
            count == 1 -> 0.30f
            count <= 4 -> 0.60f
            else -> 1f
          }
          Box(
            modifier = Modifier
              .size(16.dp)
              .clip(RoundedCornerShape(4.dp))
              .background(scheme.primary.copy(alpha = alpha))
              .border(0.5.dp, scheme.outline, RoundedCornerShape(4.dp))
          )
        }
      }
    }
  }
}
