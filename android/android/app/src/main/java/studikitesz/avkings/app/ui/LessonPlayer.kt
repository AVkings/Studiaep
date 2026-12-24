package studikitesz.avkings.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import studikitesz.avkings.app.model.Lesson
import studikitesz.avkings.app.model.PlayResult
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)

@Composable
fun LessonPlayerScreen(batchId: String, lesson: Lesson, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<PlayResult?>(null) }

    // Paid content must not be captured.
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    LaunchedEffect(lesson.id) {
        loading = true
        error = null
        runCatching {
            val json = container.api.play(batchId, lesson.id, lesson.vdcId, lesson.title)
            PlayResult(
                url = json.optString("file_url"),
                fileType = json.optInt("file_type", 2),
                title = json.optString("title").ifBlank { lesson.title },
                vdcId = json.optString("vdc_id"),
                token = json.optString("token"),
            )
        }.onSuccess {
            if (it.url.isBlank()) error = "This lesson has no playable file yet." else result = it
        }.onFailure {
            error = it.message ?: "Could not open this lesson."
        }
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Close",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier
                    .bounceClick { onBack() }
                    .padding(end = Spacing.x4),
            )
            Text(
                lesson.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                maxLines = 1,
            )
        }

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Preparing…", color = colors.muted)
            }

            error != null -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(Spacing.x4),
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Cannot open lesson", style = MaterialTheme.typography.titleMedium, color = colors.ink)
                Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.muted)
            }

            result != null -> {
                if (result!!.fileType == 1 || result!!.url.contains(".pdf", true)) {
                    PdfLesson(url = result!!.url, contentKey = lesson.id)
                } else {
                    VideoLesson(url = result!!.url, contentKey = lesson.id)
                }
            }
        }
    }
}

@kotlin.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun VideoLesson(url: String, contentKey: String) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            seekTo(container.prefs.resumeAt(contentKey))
            playWhenReady = true
        }
    }

    var speedMenu by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1f) }
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                duration = player.duration.coerceAtLeast(0L)
            }
        }
        player.addListener(listener)
        onDispose {
            container.prefs.saveResume(contentKey, player.currentPosition)
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0L)
            kotlinx.coroutines.delay(500)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(colors.ink.copy(alpha = 0.04f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            if (offset.x < size.width / 2) {
                                player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
                            } else {
                                player.seekTo(player.currentPosition + 10_000)
                            }
                        }
                    )
                },
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(232.dp),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        this.player = player
                    }
                },
            )
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(Spacing.x4),
            horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${fmt(position)} / ${fmt(duration)}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
                modifier = Modifier.weight(1f),
            )
            Pill(text = "${speed}x", selected = true, onClick = { speedMenu = true })
            Box {
                DropdownMenu(
                    expanded = speedMenu,
                    onDismissRequest = { speedMenu = false },
                ) {
                    speeds.forEach { value ->
                        DropdownMenuItem(
                            text = { Text("${value}x") },
                            onClick = {
                                speed = value
                                player.setPlaybackSpeed(value)
                                speedMenu = false
                            },
                        )
                    }
                }
            }
        }

        Column(Modifier.padding(horizontal = Spacing.x4)) {
            Text(
                "Double-tap the video to jump 10 seconds.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
            )
            Text(
                "Your position is saved. Download from the player menu in Profile.",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                modifier = Modifier.padding(top = Spacing.x1),
            )
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun PdfLesson(url: String, contentKey: String) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors

    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    var invert by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    LaunchedEffect(url) {
        runCatching {
            withContext(Dispatchers.IO) {
                val file = File(context.cacheDir, "lesson_${contentKey.hashCode()}.pdf")
                URL(url).openStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(descriptor)
                val out = mutableListOf<Bitmap>()
                for (index in 0 until renderer.pageCount.coerceAtMost(60)) {
                    val page = renderer.openPage(index)
                    try {
                        val width = 1080
                        val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        out.add(bitmap)
                    } finally {
                        page.close()
                    }
                }
                renderer.close()
                descriptor.close()
                out
            }
        }.onSuccess { pages = it }
            .onFailure { error = it.message ?: "Could not open the PDF." }
    }

    val transform = rememberTransformableState { scaleChange, _, _ ->
        zoom = (zoom * scaleChange).coerceIn(1f, 4f)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4),
            horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
        ) {
            Pill(text = if (invert) "Night" else "Day", selected = invert, onClick = { invert = !invert })
            Pill(text = "Reset zoom", onClick = { zoom = 1f })
            Text(
                "${pages.size} pages",
                style = MaterialTheme.typography.labelSmall,
                color = colors.muted,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        when {
            error != null -> Text(
                error.orEmpty(),
                color = colors.ink,
                modifier = Modifier.padding(Spacing.x4),
            )

            pages.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Rendering pages…", color = colors.muted)
            }

            else -> LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(Spacing.x3),
                verticalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                items(pages) { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                rotationZ = if (invert) 0f else 0f
                            }
                            .clip(RoundedCornerShape(4.dp))
                            .transformable(transform),
                    )
                }
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

private fun fmt(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val minutes = total / 60
    val seconds = total % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
