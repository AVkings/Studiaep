package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.ui.PlayerUiState
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.ui.theme.InkBlack
import com.example.ui.theme.PureWhite

@Composable
fun PlayerScreen(
  state: PlayerUiState,
  onBack: () -> Unit,
  onRefreshLink: () -> Unit,
  onMarkCompleted: () -> Unit,
  onAddNote: (String) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  var noteText by remember { mutableStateOf("") }

  BackHandler { onBack() }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
  ) {
    // Header
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.testTag("player_back_button"),
      ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "LECTURE",
          style = MaterialTheme.typography.labelSmall,
          color = scheme.onSurfaceVariant,
        )
        Text(
          text = state.title.ifBlank { "Loading…" },
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onRefreshLink,
        modifier = Modifier.testTag("player_refresh_button"),
      ) {
        Icon(Icons.Default.Refresh, contentDescription = "Refresh lecture stream")
      }
    }

    // Video Stage (always sleek ink black)
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .aspectRatio(16f / 9f)
        .background(InkBlack),
      contentAlignment = Alignment.Center,
    ) {
      when {
        state.loading -> {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = PureWhite)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = "Preparing stream…",
              style = MaterialTheme.typography.labelMedium,
              color = PureWhite,
            )
          }
        }
        !state.error.isNullOrBlank() -> {
          Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = state.error,
              style = MaterialTheme.typography.bodyMedium,
              color = PureWhite,
            )
            Spacer(modifier = Modifier.height(12.dp))
            TactileButton(
              onClick = onRefreshLink,
              primary = false,
              height = 42.dp,
              modifier = Modifier.width(160.dp),
            ) {
              Text("Get Fresh Link", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
        state.media != null -> {
          val url = state.media.fileUrl
          val youtubeId = remember(url) { extractYoutubeId(url) }
          if (youtubeId != null) {
            YoutubeEmbedView(
              videoId = youtubeId,
              onOpenExternal = {
                val ytUri = Uri.parse("https://www.youtube.com/watch?v=$youtubeId")
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, ytUri)) }
              },
            )
          } else {
            ExoVideoStage(url = url)
          }
        }
      }
    }

    // Controls, Downloads & Lecture Notes
    LazyColumn(
      modifier = Modifier.weight(1f),
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Text(
          text = state.title.ifBlank { "Lecture" },
          style = MaterialTheme.typography.titleLarge,
        )
      }

      item {
        TactileButton(
          onClick = onMarkCompleted,
          enabled = !state.markedDone && !state.loading,
          primary = !state.markedDone,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("mark_lecture_done_button"),
        ) {
          Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = if (state.markedDone) "Completed (+10 XP Earned)" else "Mark Complete (+10 XP)",
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }

      val links = state.media?.downloadLinks.orEmpty()
      if (links.isNotEmpty()) {
        item {
          TactileCard {
            Text("DOWNLOAD QUALITIES", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              links.forEach { link ->
                Row(
                  modifier = Modifier
                    .clip(CircleShape)
                    .background(scheme.surfaceVariant)
                    .border(1.5.dp, scheme.outline, CircleShape)
                    .clickable {
                      if (link.url.startsWith("https://") || link.url.startsWith("http://")) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url))) }
                      }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(link.label, style = MaterialTheme.typography.labelMedium)
                }
              }
            }
          }
        }
      }

      item {
        Text("MY LECTURE NOTES", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it.take(500) },
            placeholder = { Text("Jot down a key formula or timestamp…") },
            modifier = Modifier
              .weight(1f)
              .testTag("lecture_note_input"),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedBorderColor = scheme.outlineVariant,
              unfocusedBorderColor = scheme.outline,
            ),
          )
          Spacer(modifier = Modifier.width(8.dp))
          IconButton(
            onClick = {
              if (noteText.isNotBlank()) {
                onAddNote(noteText)
                noteText = ""
              }
            },
            modifier = Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(scheme.primary)
              .testTag("save_note_button"),
          ) {
            Icon(
              Icons.AutoMirrored.Filled.Send,
              contentDescription = "Save note",
              tint = scheme.onPrimary,
            )
          }
        }
      }

      if (state.notes.isEmpty()) {
        item {
          TactileCard {
            Text(
              "No notes yet for this lecture.",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
          }
        }
      } else {
        items(state.notes, key = { it.id }) { note ->
          TactileCard {
            Text(note.text, style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              note.authorName,
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@OptIn(UnstableApi::class)
@Composable
private fun ExoVideoStage(url: String) {
  val context = LocalContext.current
  val exoPlayer = remember(url) {
    ExoPlayer.Builder(context).build().apply {
      setMediaItem(MediaItem.fromUri(url))
      prepare()
      playWhenReady = true
    }
  }

  DisposableEffect(exoPlayer) {
    onDispose {
      exoPlayer.release()
    }
  }

  AndroidView(
    modifier = Modifier.fillMaxSize(),
    factory = { ctx ->
      PlayerView(ctx).apply {
        player = exoPlayer
        useController = true
        layoutParams = ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
      }
    },
    update = { view ->
      view.player = exoPlayer
    },
  )
}

@Composable
private fun YoutubeEmbedView(
  videoId: String,
  onOpenExternal: () -> Unit,
) {
  val embedUrl = "https://www.youtube.com/embed/$videoId?rel=0&modestbranding=1"
  Box(modifier = Modifier.fillMaxSize()) {
    AndroidView(
      modifier = Modifier.fillMaxSize(),
      factory = { ctx ->
        WebView(ctx).apply {
          settings.javaScriptEnabled = true
          settings.domStorageEnabled = true
          webViewClient = WebViewClient()
          loadUrl(embedUrl)
        }
      },
    )
    Row(
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(8.dp)
        .clip(CircleShape)
        .background(InkBlack.copy(alpha = 0.78f))
        .clickable(onClick = onOpenExternal)
        .padding(horizontal = 10.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        Icons.Default.OpenInNew,
        contentDescription = "Open in YouTube",
        tint = PureWhite,
        modifier = Modifier.size(14.dp),
      )
      Spacer(modifier = Modifier.width(4.dp))
      Text("YouTube", style = MaterialTheme.typography.labelSmall, color = PureWhite)
    }
  }
}

private fun extractYoutubeId(url: String): String? {
  val trimmed = url.trim()
  if (Regex("^[A-Za-z0-9_-]{11}$").matches(trimmed)) return trimmed
  if (trimmed.contains(".m3u8", ignoreCase = true) || trimmed.contains(".mp4", ignoreCase = true)) return null
  val match = Regex("(?:v=|youtu\\.be/|embed/|shorts/)([A-Za-z0-9_-]{11})").find(trimmed)
  return match?.groupValues?.getOrNull(1)
}
