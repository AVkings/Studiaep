package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.Rational
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

@Composable
fun PlayerScreen(
  state: PlayerUiState,
  onBack: () -> Unit,
  onRefreshLink: () -> Unit,
  onMarkCompleted: () -> Unit,
  onAddNote: (String) -> Unit,
  onDownload: (String, String) -> Unit = { _, _ -> },
) {
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  var noteText by remember { mutableStateOf("") }
  var speed by remember { mutableFloatStateOf(1f) }
  var fullscreen by remember { mutableStateOf(false) }
  val youtubeId = remember(state.media?.fileUrl) { extractYoutubeId(state.media?.fileUrl.orEmpty()) }

  val enterPip: () -> Unit = {
    val activity = context.findActivity()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
      runCatching {
        activity.enterPictureInPictureMode(
          PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .build()
        )
      }.onFailure {
        Toast.makeText(context, "Floating player is not available on this device", Toast.LENGTH_SHORT).show()
      }
    } else {
      Toast.makeText(context, "Floating player needs Android 8+", Toast.LENGTH_SHORT).show()
    }
  }

  BackHandler {
    if (fullscreen) fullscreen = false else onBack()
  }

  if (fullscreen) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(InkBlack),
    ) {
      VideoStage(
        state = state,
        youtubeId = youtubeId,
        speed = speed,
        modifier = Modifier.fillMaxSize(),
        onRefreshLink = onRefreshLink,
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OverlayCircleButton(
          icon = Icons.Default.PictureInPictureAlt,
          description = "Floating player",
          onClick = enterPip,
        )
        Spacer(modifier = Modifier.width(8.dp))
        OverlayCircleButton(
          icon = Icons.Default.FullscreenExit,
          description = "Exit fullscreen",
          onClick = { fullscreen = false },
        )
      }
      Box(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .background(InkBlack.copy(alpha = 0.55f))
          .padding(vertical = 12.dp),
      ) {
        SpeedRail(current = speed, onSpeed = { speed = it }, dark = true)
      }
    }
    return
  }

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
      VideoStage(
        state = state,
        youtubeId = youtubeId,
        speed = speed,
        modifier = Modifier.fillMaxSize(),
        onRefreshLink = onRefreshLink,
      )
      if (state.media != null) {
        Row(
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OverlayCircleButton(
            icon = Icons.Default.PictureInPictureAlt,
            description = "Floating player",
            onClick = enterPip,
          )
          OverlayCircleButton(
            icon = Icons.Default.Fullscreen,
            description = "Fullscreen",
            onClick = { fullscreen = true },
          )
        }
      }
    }

    // Playback speed
    SpeedRail(current = speed, onSpeed = { speed = it })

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
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                "SAVE IN APP (OFFLINE)",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              "Downloads live only inside StudiKitEZ · My Downloads.",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              links.forEach { link ->
                Row(
                  modifier = Modifier
                    .clip(CircleShape)
                    .background(scheme.surfaceVariant)
                    .border(1.5.dp, scheme.outline, CircleShape)
                    .clickable { onDownload(link.url, "${state.title} · ${link.label}") }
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
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("CLASSROOM COMMENTS", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
          Spacer(modifier = Modifier.weight(1f))
          Text("${state.notes.size}", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it.take(500) },
            placeholder = { Text("Ask a doubt or drop a timestamped note…") },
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
              contentDescription = "Post comment",
              tint = scheme.onPrimary,
            )
          }
        }
      }

      if (state.notes.isEmpty()) {
        item {
          TactileCard {
            Text(
              "No comments yet. Be the first to ask a doubt on this lecture.",
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
            )
          }
        }
      } else {
        items(state.notes, key = { it.id }) { note ->
          TactileCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier = Modifier
                  .size(26.dp)
                  .clip(CircleShape)
                  .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  note.authorName.firstOrNull()?.uppercaseChar()?.toString() ?: "S",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  color = scheme.onPrimaryContainer,
                )
              }
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                note.authorName.ifBlank { "Learner" },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(note.text, style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    }
  }
}

@Composable
private fun SpeedRail(
  current: Float,
  onSpeed: (Float) -> Unit,
  dark: Boolean = false,
) {
  val scheme = MaterialTheme.colorScheme
  val fg = if (dark) PureWhite else scheme.onSurface
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      Icons.Default.Speed,
      contentDescription = "Playback speed",
      tint = fg.copy(alpha = 0.8f),
      modifier = Modifier.size(18.dp),
    )
    SPEEDS.forEach { s ->
      val selected = current == s
      val bg = if (selected) scheme.primary else if (dark) PureWhite.copy(alpha = 0.12f) else scheme.surfaceVariant
      val textColor = if (selected) scheme.onPrimary else fg
      Box(
        modifier = Modifier
          .clip(CircleShape)
          .background(bg)
          .border(1.dp, if (dark) PureWhite.copy(alpha = 0.25f) else scheme.outline, CircleShape)
          .clickable { onSpeed(s) }
          .padding(horizontal = 11.dp, vertical = 6.dp),
      ) {
        Text(
          text = if (s == 1f) "1x" else "${s}x",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
          color = textColor,
        )
      }
    }
  }
}

@Composable
private fun OverlayCircleButton(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  description: String,
  onClick: () -> Unit,
) {
  Box(
    modifier = Modifier
      .size(38.dp)
      .clip(CircleShape)
      .background(InkBlack.copy(alpha = 0.55f))
      .border(1.dp, PureWhite.copy(alpha = 0.25f), CircleShape)
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(icon, contentDescription = description, tint = PureWhite, modifier = Modifier.size(20.dp))
  }
}

@Composable
private fun VideoStage(
  state: PlayerUiState,
  youtubeId: String?,
  speed: Float,
  modifier: Modifier = Modifier,
  onRefreshLink: () -> Unit,
) {
  Box(modifier = modifier, contentAlignment = Alignment.Center) {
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
        if (youtubeId != null) {
          YoutubeEmbedView(videoId = youtubeId)
        } else {
          ExoVideoStage(url = url, speed = speed)
        }
      }
    }
  }
}

private fun Context.findActivity(): Activity? {
  var ctx: Context? = this
  while (ctx is ContextWrapper) {
    if (ctx is Activity) return ctx
    ctx = ctx.baseContext
  }
  return null
}

@OptIn(UnstableApi::class)
@Composable
private fun ExoVideoStage(url: String, speed: Float) {
  val context = LocalContext.current
  val exoPlayer = remember(url) {
    ExoPlayer.Builder(context).build().apply {
      setMediaItem(MediaItem.fromUri(url))
      prepare()
      playWhenReady = true
      setPlaybackSpeed(speed)
    }
  }

  LaunchedEffect(speed) {
    exoPlayer.setPlaybackSpeed(speed)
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
) {
  val embedUrl = "https://www.youtube.com/embed/$videoId?rel=0&modestbranding=1"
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
}

private fun extractYoutubeId(url: String): String? {
  val trimmed = url.trim()
  if (trimmed.isEmpty()) return null
  if (Regex("^[A-Za-z0-9_-]{11}$").matches(trimmed)) return trimmed
  if (trimmed.contains(".m3u8", ignoreCase = true) || trimmed.contains(".mp4", ignoreCase = true)) return null
  val match = Regex("(?:v=|youtu\\.be/|embed/|shorts/)([A-Za-z0-9_-]{11})").find(trimmed)
  return match?.groupValues?.getOrNull(1)
}
