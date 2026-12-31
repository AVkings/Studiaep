package studikitesz.avkings.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import studikitesz.avkings.app.MiniVideo
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space
import java.io.File

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun setImmersive(activity: Activity?, immersive: Boolean) {
    if (activity == null) return
    val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    if (immersive) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    url: String,
    title: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val activity = remember { context.findActivity() }

    var isPlaying by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableStateOf(1f) }
    var fill by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }

    // Hide the app nav bar and all system bars while the player is open.
    DisposableEffect(Unit) {
        container.playerActive.value = true
        setImmersive(activity, true)
        onDispose {
            container.playerActive.value = false
            setImmersive(activity, false)
            runCatching { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    val player = remember(url) {
        val shared = container.sharedPlayer
        if (shared != null && container.sharedUrl == url) {
            shared
        } else {
            container.releaseSharedPlayer()
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(androidx.media3.common.MediaItem.fromUri(url))
                prepare()
                playWhenReady = true
                container.sharedPlayer = this
                container.sharedUrl = url
            }
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
            }
        }
        player.addListener(listener)
        player.playWhenReady = true
        onDispose {
            player.removeListener(listener)
            // Keep the player alive so the mini player can keep playing.
        }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            val d = player.duration
            if (d > 0) duration = d
            delay(300)
        }
    }
    LaunchedEffect(controls, isPlaying) {
        if (controls && isPlaying) {
            delay(3500)
            controls = false
        }
    }

    fun toggleFill() {
        fill = !fill
        controls = true
        // Fullscreen means horizontal (landscape). Exit returns to normal.
        runCatching {
            activity?.requestedOrientation = if (fill) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        setImmersive(activity, true)
    }

    // Close the full player but keep the lesson in the small bar at the bottom.
    fun minimize() {
        val pos = runCatching { player.currentPosition }.getOrDefault(0L)
        val dur = runCatching { player.duration }.getOrDefault(0L)
        val playingNow = runCatching { player.playWhenReady }.getOrDefault(false)
        if (dur > 1500L && pos > 0L && pos < dur - 1500L) {
            container.miniVideo.value = MiniVideo(url, title, pos, playingNow)
        } else {
            container.releaseSharedPlayer()
        }
        onBack()
    }

    // Back in fullscreen leaves fullscreen first; it never closes the player by accident.
    BackHandler {
        if (fill) toggleFill() else minimize()
    }

    val controlsAlpha by animateFloatAsState(if (controls) 1f else 0f, label = "controlsAlpha")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { controls = !controls },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { view ->
                view.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (buffering) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                PulsingDot(color = Color.White, size = 8.dp)
            }
        }

        // Center play/pause always visible briefly; fades with controls.
        AnimatedVisibility(
            visible = controls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .graphicsLayer { alpha = 0.96f }
                    .clip(CircleShape)
                    .background(Color.White)
                    .pressScale {
                        if (player.isPlaying) player.pause() else player.play()
                        controls = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.Black,
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        // Top bar
        AnimatedVisibility(
            visible = controls,
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = Space.x4, vertical = Space.x3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(Icons.Rounded.Close, contentDescription = "Close player", onClick = { minimize() }, dark = true)
                Spacer(Modifier.width(Space.x3))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "NOW PLAYING",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.width(Space.x3))
                RoundIcon(
                    if (fill) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription = "Fullscreen",
                    onClick = { toggleFill() },
                    dark = true,
                )
            }
        }

        // Bottom transport + seek
        AnimatedVisibility(
            visible = controls,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = Space.x4, vertical = Space.x3),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerIconButton(Icons.Rounded.Replay10) {
                        player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0L))
                        controls = true
                    }
                    Spacer(Modifier.width(Space.x6))
                    PlayerIconButton(Icons.Rounded.Forward10) {
                        val max = if (duration > 0) duration else Long.MAX_VALUE
                        player.seekTo((player.currentPosition + 10_000).coerceAtMost(max))
                        controls = true
                    }
                }
                Spacer(Modifier.height(Space.x2))
                Slider(
                    value = position.toFloat().coerceIn(0f, duration.toFloat().coerceAtLeast(1f)),
                    onValueChange = { value ->
                        position = value.toLong()
                        player.seekTo(position)
                        controls = true
                    },
                    valueRange = 0f..duration.toFloat().coerceAtLeast(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatMillis(position), style = MaterialTheme.typography.labelMedium, color = Color.White)
                    Spacer(Modifier.weight(1f))
                    Text(formatMillis(duration), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
                }
                Spacer(Modifier.height(Space.x2))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    listOf(1.0f, 1.25f, 1.5f, 2.0f).forEach { value ->
                        val active = speed == value
                        val label = if (value == 1f) "1.0x" else "${value}x"
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) Color.Black else Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(R.pill))
                                .background(if (active) Color.White else Color.White.copy(alpha = 0.12f))
                                .pressScale {
                                    speed = value
                                    player.setPlaybackSpeed(value)
                                    controls = true
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (fill) "Fit" else "Full screen",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(R.pill))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(R.pill))
                            .pressScale { toggleFill() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerIconButton(icon: ImageVector, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
            .pressScale(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

private fun formatMillis(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000).toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

@Composable
fun PdfViewerScreen(
    title: String,
    load: suspend () -> ByteArray,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val c = Mono.colors
    val container = remember { context.studi }
    val activity = remember { context.findActivity() }
    BackHandler { onBack() }

    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var currentPage by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val stack = listOf(1f, 1.5f, 2f)

    // Full-screen reading: hide the nav bar and system bars.
    DisposableEffect(Unit) {
        container.playerActive.value = true
        setImmersive(activity, true)
        onDispose {
            container.playerActive.value = false
            setImmersive(activity, false)
        }
    }

    LaunchedEffect(title) {
        loading = true
        error = null
        runCatching {
            withContext(Dispatchers.IO) {
                val bytes = load()
                val file = File(context.cacheDir, "doc_${title.hashCode()}_${System.currentTimeMillis()}.pdf")
                file.outputStream().use { it.write(bytes) }
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(descriptor)
                val out = mutableListOf<Bitmap>()
                try {
                    for (index in 0 until renderer.pageCount.coerceAtMost(200)) {
                        val page = renderer.openPage(index)
                        try {
                            val width = 1400
                            val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            out.add(bitmap)
                        } finally {
                            page.close()
                        }
                    }
                } finally {
                    renderer.close()
                    descriptor.close()
                    runCatching { file.delete() }
                }
                out
            }
        }.onSuccess { pages = it }
            .onFailure { error = it.message ?: "Could not open the PDF." }
        loading = false
    }

    val topAlpha by animateFloatAsState(if (loading) 1f else 0.96f, label = "pdfAlpha")

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg),
    ) {
        // Top bar (floating over the page for more reading space).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = topAlpha }
                .background(c.bg)
                .statusBarsPadding()
                .padding(horizontal = Space.x3, vertical = Space.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
            Spacer(Modifier.width(Space.x2))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (pages.isNotEmpty()) {
                        "Page ${(currentPage + 1).coerceAtMost(pages.size)} of ${pages.size} · ${(zoom * 100).toInt()}%"
                    } else "PDF",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                )
            }
            RoundIcon(
                Icons.Rounded.ZoomIn,
                contentDescription = "Zoom",
                onClick = {
                    val next = stack.indexOfFirst { it > zoom + 0.01f }
                    zoom = if (next == -1) stack.first() else stack[next]
                },
            )
        }
        when {
            loading -> LoadingBox("Opening PDF...")
            error != null -> Column(Modifier.padding(Space.x5)) {
                ErrorNote(error.orEmpty())
            }
            pages.isEmpty() -> EmptyState("Empty PDF", "This document has no pages.")
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = if (zoom > 1f) Space.x1 else Space.x3, vertical = Space.x2),
                verticalArrangement = Arrangement.spacedBy(Space.x4),
            ) {
                itemsIndexed(pages) { index, bitmap ->
                    LaunchedEffect(listState.firstVisibleItemIndex) {
                        currentPage = listState.firstVisibleItemIndex
                    }
                    Appear {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(R.small))
                                .border(1.dp, c.line, RoundedCornerShape(R.small))
                                .background(Color.White),
                        ) {
                            val ratio = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val targetWidth = maxWidth * zoom
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "Page ${index + 1}",
                                        modifier = Modifier
                                            .width(targetWidth)
                                            .aspectRatio(ratio),
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Page ${index + 1} / ${pages.size}", style = MaterialTheme.typography.labelSmall, color = c.muted)
                    }
                }
            }
        }
    }
}
