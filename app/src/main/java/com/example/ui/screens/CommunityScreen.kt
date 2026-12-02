package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CommunityPost
import com.example.data.LeaderboardEntry
import com.example.data.ProfileEffectPreset
import com.example.ui.FocusUiState
import com.example.ui.components.StaggeredEntrance
import com.example.ui.components.StatPill
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.ui.components.PremiumNameText

@Composable
fun CommunityScreen(
  currentUid: String,
  isGuest: Boolean,
  myDisplayName: String,
  leaderboardHidden: Boolean,
  leaderboard: List<LeaderboardEntry>,
  profileEffects: List<ProfileEffectPreset>,
  posts: List<CommunityPost>,
  loading: Boolean,
  focusState: FocusUiState,
  focusSessionsToday: Int,
  onRefresh: () -> Unit,
  onOpenLeaderboardSettings: () -> Unit,
  onOpenProfile: () -> Unit,
  onPublishPost: (String, String) -> Unit,
  onVotePoll: (String, String) -> Unit,
  onSelectFocusMode: (Int) -> Unit,
  onToggleFocus: () -> Unit,
  onResetFocus: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var tab by remember { mutableIntStateOf(0) } // 0 = Ranks, 1 = Feed, 2 = Focus
  var showComposer by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text("Community", style = MaterialTheme.typography.headlineMedium)
        Text(
          "Ranks, posts & focus timer",
          style = MaterialTheme.typography.labelSmall,
          color = scheme.onSurfaceVariant,
        )
      }
      Row {
        if (tab == 1 && !isGuest) {
          IconButton(
            onClick = { showComposer = true },
            modifier = Modifier.testTag("new_post_button"),
          ) {
            Icon(Icons.Default.Add, contentDescription = "Create post")
          }
        }
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.testTag("refresh_community_button"),
        ) {
          Icon(Icons.Default.Refresh, contentDescription = "Refresh")
        }
      }
    }

    // Segmented monochrome tabs
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(scheme.surfaceVariant)
        .border(1.5.dp, scheme.outline, RoundedCornerShape(14.dp))
        .padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      listOf("Leaderboard", "Feed", "Focus").forEachIndexed { i, title ->
        val active = tab == i
        Box(
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) scheme.primary else scheme.surfaceVariant)
            .clickable { tab = i }
            .padding(vertical = 10.dp)
            .testTag("community_tab_${title.lowercase()}"),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    AnimatedContent(
      targetState = tab,
      transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
      label = "communityTabTransition",
    ) { activeTab ->
    when (activeTab) {
      0 -> {
        if (loading && leaderboard.isEmpty()) {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = scheme.primary)
          }
        } else if (leaderboard.isEmpty()) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            TactileCard {
              Text("Leaderboard loading", style = MaterialTheme.typography.titleLarge)
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                "Complete lectures and focus sessions to earn XP and appear on the board.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
              )
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (!isGuest) {
              item {
                TactileCard(
                  onClick = onOpenLeaderboardSettings,
                  modifier = Modifier.testTag("leaderboard_privacy_card"),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                      Icon(
                        imageVector = if (leaderboardHidden) Icons.Default.VisibilityOff else Icons.Default.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                      )
                      Spacer(modifier = Modifier.width(10.dp))
                      Column {
                        Text(
                          text = if (leaderboardHidden) "Hidden from Leaderboard" else "Shown as: ${myDisplayName.ifBlank { "Learner" }}",
                          style = MaterialTheme.typography.titleSmall,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          text = "Tap to change leaderboard visibility",
                          style = MaterialTheme.typography.labelSmall,
                          color = scheme.onSurfaceVariant,
                        )
                      }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Edit", style = MaterialTheme.typography.labelLarge)
                  }
                }
                TextButton(onClick = onOpenProfile, modifier = Modifier.testTag("leaderboard_profile_link")) {
                  Text("Change name in Profile")
                }
              }
            }
            itemsIndexed(leaderboard, key = { idx, it -> "${idx}_${it.uid}" }) { idx, entry ->
              val isMe = entry.uid == currentUid
              StaggeredEntrance(index = idx) {
                TactileCard(
                  selected = isMe,
                  containerColor = if (isMe) scheme.primary else scheme.surface,
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isMe) scheme.onPrimary else scheme.surfaceVariant)
                        .border(1.dp, scheme.outline, CircleShape),
                      contentAlignment = Alignment.Center,
                    ) {
                      Text(
                        text = "#${idx + 1}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isMe) scheme.primary else scheme.onSurface,
                      )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      PremiumNameText(
                        text = entry.name + if (isMe) " (You)" else "",
                        profileEffect = entry.profileEffect,
                        nameColor = entry.nameColor,
                        premiumActive = entry.hasPremiumAccess(),
                        effects = profileEffects,
                        fallback = if (isMe) scheme.onPrimary else scheme.onSurface,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = "${entry.streak}d streak",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isMe) scheme.onPrimary.copy(alpha = 0.75f) else scheme.onSurfaceVariant,
                      )
                    }
                    StatPill(
                      icon = Icons.Default.Bolt,
                      value = "${entry.xp} XP",
                      inverted = !isMe,
                    )
                  }
                }
              }
            }
          }
        }
      }

      1 -> {
        if (loading && posts.isEmpty()) {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = scheme.primary)
          }
        } else if (posts.isEmpty()) {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            TactileCard {
              Text("No community posts yet", style = MaterialTheme.typography.titleLarge)
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                "Tap + to share a study tip or ask a question.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
              )
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(posts, key = { it.id }) { post ->
              TactileCard {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  PremiumNameText(
                    text = post.authorName.uppercase(),
                    profileEffect = post.profileEffect,
                    nameColor = post.nameColor,
                    premiumActive = post.premiumActive,
                    effects = profileEffects,
                    fallback = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  )
                  if (post.authorRole == "admin") {
                    Box(
                      modifier = Modifier
                        .clip(CircleShape)
                        .background(scheme.primary)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                      Text(
                        "ADMIN",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onPrimary,
                      )
                    }
                  }
                }
                if (post.title.isNotBlank()) {
                  Spacer(modifier = Modifier.height(6.dp))
                  Text(post.title, style = MaterialTheme.typography.titleMedium)
                }
                if (post.body.isNotBlank()) {
                  Spacer(modifier = Modifier.height(4.dp))
                  Text(
                    post.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                  )
                }
                if (!post.pollQuestion.isNullOrBlank() && post.pollOptions.isNotEmpty()) {
                  Spacer(modifier = Modifier.height(10.dp))
                  Text(
                    post.pollQuestion,
                    style = MaterialTheme.typography.labelLarge,
                  )
                  Spacer(modifier = Modifier.height(6.dp))
                  post.pollOptions.forEach { opt ->
                    val picked = post.myVoteOptionId == opt.id
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (picked) scheme.primary else scheme.surfaceVariant)
                        .border(1.dp, if (picked) scheme.primary else scheme.outline, RoundedCornerShape(10.dp))
                        .clickable { onVotePoll(post.id, opt.id) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Text(
                        opt.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (picked) scheme.onPrimary else scheme.onSurface,
                      )
                      if (picked) {
                        Icon(
                          Icons.Default.Check,
                          contentDescription = "Voted",
                          tint = scheme.onPrimary,
                          modifier = Modifier.size(16.dp),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      else -> {
        // Focus Pomodoro Timer
        val totalSecs = (if (focusState.onBreak) focusState.breakMinutes else focusState.focusMinutes) * 60
        val progress = if (totalSecs > 0) 1f - (focusState.remainingSeconds.toFloat() / totalSecs) else 0f
        val animatedSweep by animateFloatAsState(
          targetValue = progress * 360f,
          animationSpec = tween(400),
          label = "focusSweep",
        )
        val mins = focusState.remainingSeconds / 60
        val secs = focusState.remainingSeconds % 60

        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(25, 50, 90).forEach { m ->
              val active = focusState.focusMinutes == m
              Box(
                modifier = Modifier
                  .clip(CircleShape)
                  .background(if (active) scheme.primary else scheme.surfaceVariant)
                  .border(1.5.dp, if (active) scheme.primary else scheme.outline, CircleShape)
                  .clickable { onSelectFocusMode(m) }
                  .padding(horizontal = 16.dp, vertical = 8.dp)
                  .testTag("focus_mode_$m"),
              ) {
                Text(
                  text = "${m}m",
                  style = MaterialTheme.typography.labelLarge,
                  color = if (active) scheme.onPrimary else scheme.onSurface,
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(24.dp))

          Box(
            modifier = Modifier.size(220.dp),
            contentAlignment = Alignment.Center,
          ) {
            val track = scheme.outline
            val fill = scheme.primary
            Canvas(modifier = Modifier.size(210.dp)) {
              val stroke = 14.dp.toPx()
              drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
              )
              drawArc(
                color = fill,
                startAngle = -90f,
                sweepAngle = animatedSweep,
                useCenter = false,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
              )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "%02d:%02d".format(mins, secs),
                style = MaterialTheme.typography.displaySmall,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = when {
                  focusState.running && focusState.onBreak -> "BREAK"
                  focusState.running -> "FOCUS"
                  else -> "READY"
                },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
              )
            }
          }

          Spacer(modifier = Modifier.height(24.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            TactileButton(
              onClick = onToggleFocus,
              modifier = Modifier
                .weight(1f)
                .testTag("focus_start_pause_button"),
            ) {
              Icon(
                imageVector = if (focusState.running) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = null,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = if (focusState.running) "Pause" else "Start Focus",
                style = MaterialTheme.typography.labelLarge,
              )
            }
            TactileButton(
              onClick = onResetFocus,
              primary = false,
              modifier = Modifier
                .width(100.dp)
                .testTag("focus_reset_button"),
            ) {
              Icon(Icons.Default.RestartAlt, contentDescription = "Reset")
            }
          }

          Spacer(modifier = Modifier.height(18.dp))
          TactileCard(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocalFireDepartment, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sessions completed today", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                text = "$focusSessionsToday",
                style = MaterialTheme.typography.headlineSmall,
              )
            }
          }
        }
      }
    }
    }
  }

  if (showComposer) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showComposer = false },
      title = { Text("New Community Post") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(120) },
            label = { Text("Title (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = body,
            onValueChange = { body = it.take(2000) },
            label = { Text("What are you studying today?") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (body.isNotBlank()) {
              onPublishPost(title, body)
              showComposer = false
            }
          },
        ) {
          Text("Publish")
        }
      },
      dismissButton = {
        TextButton(onClick = { showComposer = false }) {
          Text("Cancel")
        }
      },
    )
  }
}
