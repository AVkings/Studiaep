package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.BatchItem
import com.example.data.StudiKitRepository
import com.example.data.UserProfile
import com.example.data.UserSession
import com.example.ui.components.DuolingoProgressBar
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard

private data class GoalOption(
  val id: String,
  val num: String,
  val title: String,
  val subtitle: String,
)

private val GOAL_OPTIONS = listOf(
  GoalOption("board", "01", "Board exams", "Class 10 & 12 mastery"),
  GoalOption("school", "02", "School", "Daily concepts & notes"),
  GoalOption("competitive", "03", "Competitive", "CUET & entrance prep"),
  GoalOption("curious", "04", "Just curious", "Learn at your own pace"),
)

private val MINUTE_OPTIONS = listOf(15, 30, 45, 60, 90, 120)
private val LEVEL_OPTIONS = listOf(
  "beginner" to "Just starting",
  "revision" to "Revising",
  "advanced" to "I know this well",
)

@Composable
fun OnboardingScreen(
  session: UserSession,
  existingProfile: UserProfile?,
  batches: List<BatchItem>,
  batchesLoading: Boolean,
  busy: Boolean,
  error: String?,
  isEditMode: Boolean,
  onCancelEdit: (() -> Unit)?,
  onComplete: (
    displayName: String,
    contactMobile: String,
    batchIds: List<String>,
    goal: String,
    dailyMinutes: Int,
    level: String,
    reminders: Boolean,
  ) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var step by remember { mutableIntStateOf(0) }

  var name by remember(existingProfile, session) {
    mutableStateOf(
      (existingProfile?.displayName?.takeIf { it.isNotBlank() } ?: session.displayName)
        .replace(Regex("^\\+91\\s*"), "")
        .take(40)
    )
  }
  var contactMobile by remember(existingProfile, session) {
    mutableStateOf(
      (existingProfile?.contactMobile?.takeIf { it.isNotBlank() }
        ?: existingProfile?.mobile?.takeIf { it.isNotBlank() }
        ?: session.mobile)
        .filter { it.isDigit() }
        .takeLast(10)
    )
  }
  var goal by remember(existingProfile) {
    mutableStateOf(existingProfile?.onboarding?.goal?.takeIf { it.isNotBlank() } ?: "board")
  }
  var selectedBatches by remember(existingProfile) {
    mutableStateOf(existingProfile?.onboarding?.batches.orEmpty())
  }
  var dailyMinutes by remember(existingProfile) {
    mutableIntStateOf(existingProfile?.onboarding?.dailyMinutes?.takeIf { it > 0 } ?: 30)
  }
  var level by remember(existingProfile) {
    mutableStateOf(existingProfile?.onboarding?.level?.takeIf { it.isNotBlank() } ?: "beginner")
  }
  var reminders by remember(existingProfile) {
    mutableStateOf(existingProfile?.onboarding?.reminders ?: true)
  }
  var batchQuery by remember { mutableStateOf("") }
  var localError by remember { mutableStateOf<String?>(null) }

  BackHandler(enabled = step > 0 || isEditMode) {
    if (step > 0) {
      step--
      localError = null
    } else if (isEditMode) {
      onCancelEdit?.invoke()
    }
  }

  val displayError = localError ?: error

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 600.dp)
        .fillMaxSize()
        .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
      // Duolingo-style top progress bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (step > 0 || isEditMode) {
          IconButton(
            onClick = {
              if (step > 0) {
                step--
                localError = null
              } else {
                onCancelEdit?.invoke()
              }
            },
            modifier = Modifier.testTag("onboarding_back_button"),
          ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
          }
        } else {
          Spacer(modifier = Modifier.width(8.dp))
        }
        DuolingoProgressBar(
          progress = (step + 1) / 3f,
          modifier = Modifier.weight(1f),
          height = 14.dp,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
          text = "${step + 1}/3",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
          color = scheme.onSurfaceVariant,
        )
      }

      if (!displayError.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(10.dp))
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.errorContainer)
            .border(1.5.dp, scheme.error, RoundedCornerShape(12.dp))
            .padding(12.dp),
        ) {
          Text(
            text = displayError,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.error,
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      when (step) {
        0 -> {
          Column(
            modifier = Modifier
              .weight(1f)
              .verticalScroll(rememberScrollState()),
          ) {
            Text(
              text = if (isEditMode) "Update your profile" else "Let's make this yours.",
              style = MaterialTheme.typography.headlineMedium,
              color = scheme.onBackground,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "Three quick steps to personalize your batches and daily goal.",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(18.dp))

            val fieldColors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = scheme.outlineVariant,
              unfocusedBorderColor = scheme.outline,
            )
            OutlinedTextField(
              value = name,
              onValueChange = { name = it.take(40) },
              label = { Text("What should we call you?") },
              placeholder = { Text("Your name") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("onboarding_name_input"),
              shape = RoundedCornerShape(14.dp),
              colors = fieldColors,
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
              value = contactMobile,
              onValueChange = { raw -> contactMobile = raw.filter { it.isDigit() }.takeLast(10) },
              label = { Text("Contact mobile number (India)") },
              placeholder = { Text("98765 43210") },
              prefix = { Text("+91  ", style = MaterialTheme.typography.labelMedium) },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("onboarding_contact_input"),
              shape = RoundedCornerShape(14.dp),
              colors = fieldColors,
            )

            Spacer(modifier = Modifier.height(20.dp))
            Text(
              text = "WHAT ARE YOU PREPARING FOR?",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))

            GOAL_OPTIONS.chunked(2).forEach { pair ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                pair.forEach { option ->
                  val isSelected = goal == option.id
                  TactileCard(
                    modifier = Modifier
                      .weight(1f)
                      .testTag("goal_option_${option.id}"),
                    selected = isSelected,
                    containerColor = if (isSelected) scheme.primary else scheme.surface,
                    onClick = { goal = option.id },
                  ) {
                    Text(
                      text = option.num,
                      style = MaterialTheme.typography.labelSmall,
                      color = if (isSelected) scheme.onPrimary.copy(alpha = 0.7f) else scheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                      text = option.title,
                      style = MaterialTheme.typography.titleMedium,
                      color = if (isSelected) scheme.onPrimary else scheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = option.subtitle,
                      style = MaterialTheme.typography.bodyMedium,
                      color = if (isSelected) scheme.onPrimary.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                      maxLines = 2,
                    )
                  }
                }
              }
              Spacer(modifier = Modifier.height(10.dp))
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          TactileButton(
            onClick = {
              val cleanName = name.trim()
              val cleanPhone = StudiKitRepository.normalizeIndianMobile(contactMobile)
              when {
                cleanName.length < 2 -> localError = "Enter at least 2 characters for your name"
                cleanPhone == null -> localError = "Enter a valid 10-digit Indian mobile number"
                else -> {
                  contactMobile = cleanPhone
                  localError = null
                  step = 1
                }
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("onboarding_next_1"),
          ) {
            Text("Continue", style = MaterialTheme.typography.labelLarge)
          }
        }

        1 -> {
          Text(
            text = "Pick your batches.",
            style = MaterialTheme.typography.headlineMedium,
            color = scheme.onBackground,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "Choose one or more batches to sync to your home screen.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(12.dp))

          OutlinedTextField(
            value = batchQuery,
            onValueChange = { batchQuery = it },
            placeholder = { Text("Search batches…") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("onboarding_batch_search"),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = scheme.outlineVariant,
              unfocusedBorderColor = scheme.outline,
            ),
          )

          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${selectedBatches.size} selected",
              style = MaterialTheme.typography.labelMedium,
              color = scheme.onSurfaceVariant,
            )
            if (batches.isNotEmpty()) {
              TextButton(
                onClick = { selectedBatches = batches.take(4).map { it.id } },
              ) {
                Text("Select popular", color = scheme.onSurface)
              }
            }
          }

          val filtered = remember(batches, batchQuery) {
            val q = batchQuery.trim().lowercase()
            if (q.isBlank()) batches else batches.filter {
              it.title.lowercase().contains(q) || it.id.contains(q)
            }
          }

          if (batchesLoading && batches.isEmpty()) {
            Box(
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = scheme.primary)
            }
          } else {
            LazyColumn(
              modifier = Modifier.weight(1f),
              contentPadding = PaddingValues(vertical = 4.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(filtered, key = { it.id }) { batch ->
                val isSelected = selectedBatches.contains(batch.id)
                TactileCard(
                  selected = isSelected,
                  onClick = {
                    selectedBatches = if (isSelected) {
                      selectedBatches - batch.id
                    } else {
                      (selectedBatches + batch.id).take(12)
                    }
                  },
                  modifier = Modifier.testTag("onboarding_batch_${batch.id}"),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    AsyncImage(
                      model = batch.thumbnail,
                      contentDescription = batch.title,
                      modifier = Modifier
                        .size(width = 88.dp, height = 52.dp)
                        .clip(RoundedCornerShape(10.dp))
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
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                      modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) scheme.primary else scheme.surfaceVariant)
                        .border(1.5.dp, if (isSelected) scheme.primary else scheme.outline, CircleShape),
                      contentAlignment = Alignment.Center,
                    ) {
                      if (isSelected) {
                        Icon(
                          Icons.Default.Check,
                          contentDescription = "Selected",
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

          Spacer(modifier = Modifier.height(10.dp))
          TactileButton(
            onClick = {
              if (selectedBatches.isEmpty()) {
                localError = "Pick at least one batch to continue"
              } else {
                localError = null
                step = 2
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("onboarding_next_2"),
          ) {
            Text("Continue (${selectedBatches.size})", style = MaterialTheme.typography.labelLarge)
          }
        }

        2 -> {
          Column(
            modifier = Modifier
              .weight(1f)
              .verticalScroll(rememberScrollState()),
          ) {
            Text(
              text = "Set your daily rhythm.",
              style = MaterialTheme.typography.headlineMedium,
              color = scheme.onBackground,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "Consistency builds your streak. Pick a realistic daily target.",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(20.dp))

            Text(
              text = "DAILY STUDY TARGET",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))

            MINUTE_OPTIONS.chunked(3).forEach { rowItems ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                rowItems.forEach { mins ->
                  val selected = dailyMinutes == mins
                  TactileCard(
                    modifier = Modifier
                      .weight(1f)
                      .testTag("daily_mins_$mins"),
                    selected = selected,
                    containerColor = if (selected) scheme.primary else scheme.surface,
                    onClick = { dailyMinutes = mins },
                  ) {
                    Text(
                      text = "${mins}m",
                      style = MaterialTheme.typography.titleLarge,
                      color = if (selected) scheme.onPrimary else scheme.onSurface,
                    )
                    Text(
                      text = "per day",
                      style = MaterialTheme.typography.labelSmall,
                      color = if (selected) scheme.onPrimary.copy(alpha = 0.7f) else scheme.onSurfaceVariant,
                    )
                  }
                }
              }
              Spacer(modifier = Modifier.height(10.dp))
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
              text = "WHERE ARE YOU NOW?",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))

            LEVEL_OPTIONS.forEach { (id, label) ->
              val selected = level == id
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(bottom = 8.dp)
                  .clip(RoundedCornerShape(14.dp))
                  .background(if (selected) scheme.primary else scheme.surface)
                  .border(
                    width = if (selected) 2.dp else 1.5.dp,
                    color = if (selected) scheme.primary else scheme.outline,
                    shape = RoundedCornerShape(14.dp),
                  )
                  .clickable { level = id }
                  .padding(horizontal = 16.dp, vertical = 14.dp)
                  .testTag("level_option_$id"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.titleMedium,
                  color = if (selected) scheme.onPrimary else scheme.onSurface,
                )
                if (selected) {
                  Icon(
                    Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = scheme.onPrimary,
                  )
                }
              }
            }

            Spacer(modifier = Modifier.height(10.dp))
            TactileCard(onClick = { reminders = !reminders }) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("Daily reminder", style = MaterialTheme.typography.titleMedium)
                  Text(
                    "Gentle nudge if you haven't studied yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                  )
                }
                Switch(
                  checked = reminders,
                  onCheckedChange = { reminders = it },
                  colors = SwitchDefaults.colors(
                    checkedThumbColor = scheme.onPrimary,
                    checkedTrackColor = scheme.primary,
                  ),
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          TactileButton(
            onClick = {
              onComplete(name, contactMobile, selectedBatches, goal, dailyMinutes, level, reminders)
            },
            enabled = !busy,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("onboarding_finish_button"),
          ) {
            if (busy) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = scheme.onPrimary,
              )
              Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
              text = if (isEditMode) "Save Changes" else "Open My Dashboard",
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }
    }
  }
}
