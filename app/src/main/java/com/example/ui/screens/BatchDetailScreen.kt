package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.BatchItem
import com.example.data.CourseContentItem
import com.example.data.CourseProgress
import com.example.data.LiveClassItem
import com.example.ui.FolderBreadcrumb
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard

@Composable
fun BatchDetailScreen(
  batch: BatchItem,
  folderTrail: List<FolderBreadcrumb>,
  items: List<CourseContentItem>,
  loading: Boolean,
  error: String?,
  liveClasses: List<LiveClassItem>,
  liveLoading: Boolean,
  liveType: String,
  progress: CourseProgress?,
  isEnrolled: Boolean,
  isMainBatch: Boolean,
  onBack: () -> Unit,
  onNavigateBreadcrumb: (Int) -> Unit,
  onOpenFolder: (CourseContentItem) -> Unit,
  onOpenContent: (CourseContentItem) -> Unit,
  onSelectLiveType: (String) -> Unit,
  onOpenLiveClass: (LiveClassItem) -> Unit,
  onToggleEnroll: () -> Unit,
  onSetMainBatch: () -> Unit,
  onRetryFolder: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var selectedTab by remember { mutableIntStateOf(0) } // 0 = Content, 1 = Live, 2 = Overview

  BackHandler {
    if (folderTrail.isNotEmpty() && selectedTab == 0) {
      onNavigateBreadcrumb(folderTrail.size - 2)
    } else {
      onBack()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
  ) {
    // Top bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = {
          if (folderTrail.isNotEmpty() && selectedTab == 0) {
            onNavigateBreadcrumb(folderTrail.size - 2)
          } else {
            onBack()
          }
        },
        modifier = Modifier.testTag("batch_detail_back"),
      ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "BATCH ${batch.id}",
          style = MaterialTheme.typography.labelSmall,
          color = scheme.onSurfaceVariant,
        )
        Text(
          text = batch.title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onSetMainBatch,
        modifier = Modifier.testTag("pin_main_batch_button"),
      ) {
        Icon(
          imageVector = Icons.Default.PushPin,
          contentDescription = "Set as main batch",
          tint = if (isMainBatch) scheme.primary else scheme.onSurfaceVariant,
        )
      }
    }

    // Banner + Enroll row
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AsyncImage(
        model = batch.thumbnail,
        contentDescription = batch.title,
        modifier = Modifier
          .size(width = 104.dp, height = 62.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(scheme.surfaceVariant),
        contentScale = ContentScale.Crop,
      )
      Spacer(modifier = Modifier.width(12.dp))
      TactileButton(
        onClick = onToggleEnroll,
        primary = !isEnrolled,
        height = 44.dp,
        modifier = Modifier
          .weight(1f)
          .testTag("enroll_toggle_button"),
      ) {
        Icon(
          imageVector = if (isEnrolled) Icons.Default.Check else Icons.Default.Add,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = if (isEnrolled) "Enrolled" else "Enroll Batch",
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Segmented Monochrome Tabs: Content / Live / Overview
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
      listOf("Lessons", "Live", "Overview").forEachIndexed { idx, label ->
        val active = selectedTab == idx
        Box(
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) scheme.primary else scheme.surfaceVariant)
            .clickable { selectedTab = idx }
            .padding(vertical = 10.dp)
            .testTag("batch_tab_${label.lowercase()}"),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    when (selectedTab) {
      0 -> {
        // Breadcrumbs
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Root",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = if (folderTrail.isEmpty()) scheme.onBackground else scheme.onSurfaceVariant,
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .clickable { onNavigateBreadcrumb(-1) }
              .padding(horizontal = 6.dp, vertical = 4.dp),
          )
          folderTrail.forEachIndexed { i, crumb ->
            Text(" / ", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text(
              text = crumb.title,
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (i == folderTrail.lastIndex) FontWeight.Bold else FontWeight.Normal,
              ),
              color = if (i == folderTrail.lastIndex) scheme.onBackground else scheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { onNavigateBreadcrumb(i) }
                .padding(horizontal = 6.dp, vertical = 4.dp),
            )
          }
        }

        when {
          loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(color = scheme.primary)
            }
          }
          !error.isNullOrBlank() -> {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              TactileCard {
                Text("Could not load folder", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(4.dp))
                Text(error, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(12.dp))
                TactileButton(onClick = onRetryFolder, modifier = Modifier.fillMaxWidth()) {
                  Text("Retry", style = MaterialTheme.typography.labelLarge)
                }
              }
            }
          }
          items.isEmpty() -> {
            Column(
              modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
              Image(
                painter = painterResource(id = R.drawable.img_empty_notes),
                contentDescription = "Empty folder",
                modifier = Modifier
                  .size(110.dp)
                  .clip(RoundedCornerShape(16.dp)),
              )
              Spacer(modifier = Modifier.height(10.dp))
              Text("Empty folder", style = MaterialTheme.typography.titleLarge)
              Text(
                "Go back or choose another chapter.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
              )
            }
          }
          else -> {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(items, key = { "${it.type}_${it.entityId}" }) { item ->
                val isDone = progress?.watched?.get(item.entityId)?.done == true
                TactileCard(
                  selected = isDone,
                  onClick = {
                    if (item.isFolder) onOpenFolder(item) else onOpenContent(item)
                  },
                  modifier = Modifier.testTag("course_item_${item.entityId}"),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (item.isFolder) scheme.primary else scheme.surfaceVariant)
                        .border(1.dp, scheme.outline, RoundedCornerShape(12.dp)),
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(
                        imageVector = when {
                          item.isFolder -> Icons.Default.Folder
                          item.isPdf -> Icons.Default.Description
                          else -> Icons.Default.PlayArrow
                        },
                        contentDescription = null,
                        tint = if (item.isFolder) scheme.onPrimary else scheme.onSurface,
                      )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        val meta = when {
                          item.isFolder -> "${item.videoCount} VIDEOS · ${item.pdfCount} PDFS"
                          item.isLive -> "LIVE · VIDEO"
                          item.isPdf -> "PDF NOTES"
                          else -> "VIDEO · ${formatDuration(item.durationSeconds)}"
                        }
                        Text(
                          text = meta,
                          style = MaterialTheme.typography.labelSmall,
                          color = scheme.onSurfaceVariant,
                        )
                        if (item.isFree) {
                          Box(
                            modifier = Modifier
                              .clip(CircleShape)
                              .background(scheme.primary)
                              .padding(horizontal = 6.dp, vertical = 2.dp),
                          ) {
                            Text(
                              text = "FREE",
                              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                              color = scheme.onPrimary,
                            )
                          }
                        }
                      }
                      Spacer(modifier = Modifier.height(3.dp))
                      Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    if (isDone) {
                      Spacer(modifier = Modifier.width(8.dp))
                      Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Completed",
                        tint = scheme.primary,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      1 -> {
        // Live classes tab
        Column(modifier = Modifier.fillMaxSize()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            listOf("1" to "Live", "0" to "Upcoming", "2" to "Completed").forEach { (id, label) ->
              val active = liveType == id
              Box(
                modifier = Modifier
                  .clip(CircleShape)
                  .background(if (active) scheme.primary else scheme.surfaceVariant)
                  .border(1.5.dp, if (active) scheme.primary else scheme.outline, CircleShape)
                  .clickable { onSelectLiveType(id) }
                  .padding(horizontal = 14.dp, vertical = 8.dp),
              ) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.labelLarge,
                  color = if (active) scheme.onPrimary else scheme.onSurface,
                )
              }
            }
          }

          if (liveLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(color = scheme.primary)
            }
          } else if (liveClasses.isEmpty()) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
              contentAlignment = Alignment.Center,
            ) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                  Icons.Default.LiveTv,
                  contentDescription = null,
                  modifier = Modifier.size(44.dp),
                  tint = scheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text("No live classes here", style = MaterialTheme.typography.titleLarge)
                Text(
                  "Check Upcoming or Completed classes.",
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
              items(liveClasses, key = { it.id.ifBlank { it.title } }) { live ->
                TactileCard(onClick = { onOpenLiveClass(live) }) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LiveTv, contentDescription = null)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(live.title, style = MaterialTheme.typography.titleMedium)
                      if (live.startTimeText.isNotBlank()) {
                        Text(
                          live.startTimeText,
                          style = MaterialTheme.typography.labelSmall,
                          color = scheme.onSurfaceVariant,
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
        // Overview tab
        val folders = items.count { it.isFolder }
        val vids = items.count { !it.isFolder && !it.isPdf }
        val pdfs = items.count { it.isPdf }
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TactileCard(modifier = Modifier.weight(1f)) {
              Text("$folders", style = MaterialTheme.typography.headlineMedium)
              Text("Folders", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
            TactileCard(modifier = Modifier.weight(1f)) {
              Text("$vids", style = MaterialTheme.typography.headlineMedium)
              Text("Videos", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
            TactileCard(modifier = Modifier.weight(1f)) {
              Text("$pdfs", style = MaterialTheme.typography.headlineMedium)
              Text("PDFs", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
          }
          TactileCard(modifier = Modifier.fillMaxWidth()) {
            Text("About this batch", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              "Concepts first, then problem solving. Open any folder in the Lessons tab to stream HD lectures, read PDF notes, and earn XP toward your daily streak.",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

private fun formatDuration(seconds: Int): String {
  if (seconds <= 0) return "--:--"
  val m = seconds / 60
  val s = seconds % 60
  return "%d:%02d".format(m, s)
}
