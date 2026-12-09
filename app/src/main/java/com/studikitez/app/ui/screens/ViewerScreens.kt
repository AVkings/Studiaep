package com.studikitez.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.studikitez.app.Graph
import com.studikitez.app.data.ContentItem
import com.studikitez.app.data.MediaResult
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.EmptyState
import com.studikitez.app.ui.components.Pill
import com.studikitez.app.ui.components.RingLoader
import com.studikitez.app.ui.components.formatDuration
import com.studikitez.app.util.Downloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

@Composable
fun PlayerScreen(vm: MainViewModel, item: ContentItem, onBack: () -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  var loading by remember { mutableStateOf(true) }
  var error by remember { mutableStateOf<String?>(null) }
  var media by remember { mutableStateOf<MediaResult?>(null) }

  LaunchedEffect(item.entityId) {
    loading = true
    error = null
    val result = runCatching { Graph.api.openMedia(item, ui.session) }
    result.onSuccess { media = it }
      .onFailure { error = it.message ?: "This lesson could not be opened" }
    loading = false
  }

  Box(Modifier.fillMaxSize().background(Color.Black)) {
    when {
      loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          RingLoader()
          Spacer(Modifier.height(12.dp))
          Text("Unlocking lessonâ€¦", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
      }
      error != null -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        EmptyState("ðŸš«", "Can't open this lesson", error ?: "")
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Go back") }
      }
      media != null -> {
        val m = media!!
        if (m.fileType == 1 || item.isPdf) {
          PdfViewer(
            title = m.title.ifBlank { item.title },
            url = m.url,
            key = item.entityId,
            onBack = onBack,
          )
        } else {
          VideoPlayer(
            title = m.title.ifBlank { item.title },
            url = m.url,
            downloads = m.downloads,
            key = item.entityId,
            onBack = onBack,
          )
        }
      }
    }
  }
}

@Composable
private fun VideoPlayer(
  title: String,
  url: String,
  downloads: List<com.studikitez.app.data.DownloadLink>,
  key: String,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val activity = remember(context) { context.findActivity() }
  val scope = rememberCoroutineScope()
  var fullscreen by remember { mutableStateOf(false) }
  var position by remember { mutableLongStateOf(0L) }
  var duration by remember { mutableLongStateOf(0L) }
  var playing by remember { mutableStateOf(true) }
  var speed by remember { mutableFloatStateOf(1f) }
  var showSpeed by remember { mutableStateOf(false) }
  var showDownloads by remember { mutableStateOf(false) }
  var error by remember { mutableStateOf<String?>(null) }

  val store = Graph.store
  val bookmarks by store.bookmarks.collectAsStateWithLifecycle(initialValue = emptyMap())
  val marks = bookmarks[key].orEmpty()

  val player = remember {
    ExoPlayer.Builder(context).build().apply {
      setMediaItem(MediaItem.fromUri(url))
      prepare()
      playWhenReady = true
    }
  }

  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
      override fun onPlaybackStateChanged(state: Int) {
        if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0)
      }
      override fun onPlayerError(err: androidx.media3.common.PlaybackException) {
        error = err.message ?: "Playback failed"
      }
    }
    player.addListener(listener)
    onDispose {
      val at = player.currentPosition
      Graph.scope.launch { runCatching { store.savePosition(key, at) } }
      player.removeListener(listener)
      player.release()
    }
  }

  LaunchedEffect(player, key) {
    val resume = runCatching { store.positions.first()[key] }.getOrNull() ?: 0L
    if (resume > 5000) player.seekTo(resume)
    while (isActive) {
      position = player.currentPosition
      duration = player.duration.coerceAtLeast(0)
      delay(500)
    }
  }

  LaunchedEffect(fullscreen) {
    val window = activity?.window ?: return@LaunchedEffect
    val controller = WindowInsetsControllerCompat(window, window.decorView)
    if (fullscreen) {
      activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
      controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
      activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      controller.show(WindowInsetsCompat.Type.systemBars())
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      activity?.let {
        WindowInsetsControllerCompat(it.window, it.window.decorView).show(WindowInsetsCompat.Type.systemBars())
      }
    }
  }

  Box(Modifier.fillMaxSize().background(Color.Black)) {
    AndroidView(
      factory = { ctx ->
        PlayerView(ctx).apply {
          this.player = player
          useController = false
          setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
          resizeMode = if (fullscreen) AspectRatioFrameLayout.RESIZE_MODE_FILL else AspectRatioFrameLayout.RESIZE_MODE_FIT
          layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
      },
      update = { view -> view.resizeMode = if (fullscreen) AspectRatioFrameLayout.RESIZE_MODE_FILL else AspectRatioFrameLayout.RESIZE_MODE_FIT },
      modifier = Modifier.fillMaxSize(),
    )

    Row(
      Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.4f)).padding(horizontal = 6.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = {
        if (fullscreen) fullscreen = false
        onBack()
      }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
      Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
      IconButton(onClick = { showDownloads = !showDownloads; showSpeed = false }) {
        Icon(Icons.Rounded.Download, contentDescription = "Download", tint = Color.White)
      }
      IconButton(onClick = {
        val at = player.currentPosition
        scope.launch {
          store.addBookmark(key, at)
        }
      }) { Icon(Icons.Rounded.BookmarkBorder, contentDescription = "Bookmark", tint = Color.White) }
    }

    if (playing.not()) {
      Box(
        Modifier.align(Alignment.Center).size(76.dp).clip(CircleShape)
          .background(Color.Black.copy(alpha = 0.4f)).clickable { player.play() },
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(42.dp))
      }
    }

    if (error != null) {
      Box(Modifier.align(Alignment.Center).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text("Playback problem", color = Color.White, fontWeight = FontWeight.Bold)
          Text(error ?: "", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, textAlign = TextAlign.Center)
          TextButton(onClick = { error = null; player.prepare(); player.play() }) { Text("Try again") }
        }
      }
    }

    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 10.dp, vertical = 8.dp)) {
      AnimatedVisibility(visible = marks.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          marks.takeLast(8).forEach { mark ->
            Pill(
              formatDuration(mark / 1000),
              filled = false,
              onClick = { player.seekTo(mark) },
            )
          }
        }
        Spacer(Modifier.height(6.dp))
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(formatDuration(position / 1000), color = Color.White, fontSize = 10.5.sp)
        Slider(
          value = if (duration > 0) position.toFloat() / duration else 0f,
          onValueChange = { if (duration > 0) player.seekTo((it * duration).toLong()) },
          modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(formatDuration(duration / 1000), color = Color.White, fontSize = 10.5.sp)
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)) }) {
          Icon(Icons.Rounded.FastRewind, contentDescription = "Back 10s", tint = Color.White)
        }
        IconButton(onClick = { if (playing) player.pause() else player.play() }) {
          Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play or pause", tint = Color.White)
        }
        IconButton(onClick = { player.seekTo((player.currentPosition + 10_000).coerceAtMost(player.duration.coerceAtLeast(0))) }) {
          Icon(Icons.Rounded.FastForward, contentDescription = "Forward 10s", tint = Color.White)
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { showSpeed = !showSpeed }) {
          Text("${speed}x", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        IconButton(onClick = { fullscreen = !fullscreen }) {
          Icon(
            if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
            contentDescription = "Fullscreen", tint = Color.White,
          )
        }
      }
    }

    AnimatedVisibility(visible = showSpeed, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 132.dp)) {
      Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.8f)).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { value ->
          Text(
            "${value}x",
            color = if (speed == value) Color(0xFF8B93FF) else Color.White,
            fontSize = 11.sp,
            fontWeight = if (speed == value) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable {
              speed = value
              player.setPlaybackSpeed(value)
              showSpeed = false
            }.padding(horizontal = 8.dp, vertical = 6.dp),
          )
        }
      }
    }

    AnimatedVisibility(visible = showDownloads, modifier = Modifier.align(Alignment.TopEnd).padding(top = 62.dp, end = 12.dp)) {
      Column(
        Modifier.width(230.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.9f)).padding(10.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Download", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
          IconButton(onClick = { showDownloads = false }, modifier = Modifier.size(26.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(15.dp))
          }
        }
        Text("Saved to your Downloads folder", color = Color.White.copy(alpha = 0.55f), fontSize = 9.5.sp)
        Spacer(Modifier.height(6.dp))
        if (downloads.isEmpty()) {
          Text(
            "Original quality", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().clickable {
              Downloader.enqueue(context, url, title)
              showDownloads = false
            }.padding(vertical = 6.dp),
          )
        } else {
          downloads.forEach { link ->
            Text(
              link.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
              modifier = Modifier.fillMaxWidth().clickable {
                Downloader.enqueue(context, link.url, "$title ${link.label}")
                showDownloads = false
              }.padding(vertical = 6.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PdfViewer(title: String, url: String, key: String, onBack: () -> Unit) {
  val context = LocalContext.current
  val store = Graph.store
  val scope = rememberCoroutineScope()
  val bookmarks by store.bookmarks.collectAsStateWithLifecycle(initialValue = emptyMap())
  var loading by remember { mutableStateOf(true) }
  var error by remember { mutableStateOf<String?>(null) }
  var doc by remember { mutableStateOf<PdfPages?>(null) }
  var current by remember { mutableIntStateOf(0) }
  val listState = rememberLazyListState()

  LaunchedEffect(url) {
    loading = true
    error = null
    val result = runCatching { withContext(Dispatchers.IO) { fetchPdf(context, url, key) } }
    result.onSuccess { file -> doc = runCatching { PdfPages(file) }.getOrElse { null } }
      .onFailure { error = it.message ?: "The PDF could not be downloaded" }
    loading = false
  }

  DisposableEffect(doc) {
    onDispose { runCatching { doc?.close() } }
  }

  LaunchedEffect(listState.firstVisibleItemIndex) {
    current = listState.firstVisibleItemIndex + 1
  }

  Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    when {
      loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          RingLoader()
          Spacer(Modifier.height(10.dp))
          Text("Preparing notesâ€¦", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      error != null -> EmptyState("ðŸ“„", "Couldn't open the PDF", error ?: "")
      else -> Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
          IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
          Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
              "${doc?.count ?: 0} pages Â· page $current",
              color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.5.sp,
            )
          }
          IconButton(onClick = {
            scope.launch { store.addBookmark(key, current.toLong()) }
          }) { Icon(Icons.Rounded.Bookmark, contentDescription = "Bookmark page", tint = MaterialTheme.colorScheme.primary) }
          IconButton(onClick = { Downloader.enqueue(context, url, title) }) {
            Icon(Icons.Rounded.Download, contentDescription = "Download PDF")
          }
        }

        val marks = bookmarks[key].orEmpty()
        if (marks.isNotEmpty()) {
          Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            marks.forEach { page ->
              Pill("Page $page", onClick = {
                scope.launch { listState.scrollToItem((page - 1).toInt().coerceAtLeast(0)) }
              })
            }
          }
        }

        val pages = doc
        if (pages == null) {
          EmptyState("ðŸ“„", "Nothing to show", "The document has no pages.")
        } else {
          LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
            items(pages.count) { index ->
              PdfPage(pages, index, url)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PdfPage(pages: PdfPages, index: Int, keyPrefix: String) {
  val bitmap by produceState<Bitmap?>(initialValue = null, pages, index) {
    value = withContext(Dispatchers.IO) { runCatching { pages.render(index, 1.85f) }.getOrNull() }
  }
  Box(
    Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(10.dp))
      .background(Color.White),
  ) {
    val bmp = bitmap
    if (bmp == null) {
      Box(Modifier.fillMaxWidth().height(420.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
    } else {
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = "Page ${index + 1}",
        modifier = Modifier.fillMaxWidth(),
        contentScale = ContentScale.FillWidth,
      )
    }
  }
}

private class PdfPages(file: File) {
  private val descriptor: ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
  private val renderer = PdfRenderer(descriptor)
  val count: Int get() = renderer.pageCount

  @Synchronized
  fun render(index: Int, scale: Float): Bitmap {
    val page = renderer.openPage(index)
    try {
      val width = (page.width * scale).toInt().coerceAtLeast(1)
      val height = (page.height * scale).toInt().coerceAtLeast(1)
      val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      bitmap.eraseColor(android.graphics.Color.WHITE)
      page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
      return bitmap
    } finally {
      page.close()
    }
  }

  @Synchronized
  fun close() {
    runCatching { renderer.close() }
    runCatching { descriptor.close() }
  }
}

private suspend fun fetchPdf(context: Context, url: String, key: String): File = withContext(Dispatchers.IO) {
  val file = Downloader.cacheFile(context, url, key)
  if (file.exists() && file.length() > 2048) return@withContext file
  URL(url).openStream().use { input ->
    file.outputStream().use { output -> input.copyTo(output) }
  }
  if (!file.exists() || file.length() < 512) throw IllegalStateException("This PDF looks empty")
  file
}

internal fun Context.findActivity(): Activity? {
  var ctx = this
  while (ctx is ContextWrapper) {
    if (ctx is Activity) return ctx
    ctx = ctx.baseContext
  }
  return null
}
