package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DownloadedMedia
import com.example.ui.components.TactileCard

@Composable
fun DownloadsScreen(
  items: List<DownloadedMedia>,
  onBack: () -> Unit,
  onOpen: (DownloadedMedia) -> Unit,
  onDelete: (DownloadedMedia) -> Unit,
  onRefresh: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  BackHandler { onBack() }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("downloads_back_button")) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("MY DOWNLOADS", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        Text("Offline vault", style = MaterialTheme.typography.titleMedium)
      }
      IconButton(onClick = onRefresh) {
        Icon(Icons.Default.Refresh, contentDescription = "Refresh downloads")
      }
    }

    if (items.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        TactileCard(selected = true) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text("Nothing saved yet", style = MaterialTheme.typography.titleLarge)
          }
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            "Use “Save in app” on any lecture or PDF. Files are stored privately and only open inside StudiKitEZ.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
          )
        }
      }
      return
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Text(
          "${items.size} offline item${if (items.size == 1) "" else "s"} · private to this app",
          style = MaterialTheme.typography.labelSmall,
          color = scheme.onSurfaceVariant,
        )
      }
      items(items, key = { it.id }) { item ->
        TactileCard(onClick = { onOpen(item) }) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(scheme.primaryContainer)
                .border(1.dp, scheme.outline, CircleShape),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = if (item.isPdf) Icons.Default.PictureAsPdf else Icons.Default.PlayCircle,
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp),
              )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                item.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                "${if (item.isPdf) "PDF notes" else "Lecture video"} · ${formatSize(item.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
              )
            }
            IconButton(onClick = { onDelete(item) }) {
              Icon(Icons.Default.Delete, contentDescription = "Delete ${item.title}")
            }
          }
        }
      }
      item {
        Text(
          "Deleting removes the file from this device. You can re-download anytime.",
          style = MaterialTheme.typography.labelSmall,
          color = scheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp),
        )
      }
    }
  }
}

private fun formatSize(bytes: Long): String = when {
  bytes <= 0L -> "size unknown"
  bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
  bytes >= 1_024L -> String.format("%.0f KB", bytes / 1_024.0)
  else -> "$bytes B"
}
