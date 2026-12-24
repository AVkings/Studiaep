package studikitesz.avkings.app.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import studikitesz.avkings.app.MainActivity
import studikitesz.avkings.app.core.Downloads
import studikitesz.avkings.app.model.Lesson
import studikitesz.avkings.app.model.PlayResult
import studikitesz.avkings.app.ui.components.Pill
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.studi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

    // FLAG_SECURE is set app-wide by MainActivity and must never be cleared
    // here: disposing this screen used to unprotect every other screen.
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    LaunchedEffect(lesson.id) {
        loading = true
        error = null
        runCatching {
            if (lesson.url.isNotBlank()) {
                PlayResult(
                    url = lesson.url,
                    fileType = if (lesson.fileType == 1) 1 else 2,
                    title = lesson.title,
                )
            } else {
                val json = container.api.play(batchId, lesson.id, lesson.vdcId, lesson.title)
                PlayResult(
                    url = json.optString("file_url"),
                    fileType = json.optInt("file_type", 2),
                    title = json.optString("title").ifBlank { lesson.title },
                    vdcId = json.optString("vdc_id"),
                    token = json.optString("token"),
                )
            }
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
                val play = result!!
                if (play.fileType == 1 || play.url.contains(".pdf", true)) {
                    PdfLesson(
                        url = play.url,
                        courseId = batchId,
                        contentId = lesson.id,
                        title = play.title,
                    )
                } else {
                    VideoLesson(
                        url = play.url,
                        courseId = batchId,
                        contentId = lesson.id,
                        title = play.title,
                        live = lesson.isLive,
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun VideoLesson(
    url: String,
    courseId: String,
    contentId: String,
    title: String,
    live: Boolean,
) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val activity = context as? Activity
    val colors = Studio.colors
    val scope = rememberCoroutineScope()

    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            seekTo(container.prefs.resumeAt(contentId))
            playWhenReady = true
        }
    }

    var fullscreen by remember { mutableStateOf(false) }
    /** Fullscreen shows ONLY the video until tapped; controls then auto-hide. */
    var fsControls by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1f) }
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var buffering by remember { mutableStateOf(true) }
    var downloaded by remember { mutableStateOf(Downloads.find(context, contentId) != null) }
    var saving by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(-1f) }
    var playing by remember { mutableStateOf(true) }
    /** AI mode to open (summarize/notes/quiz…), null = player UI. */
    var aiMode by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                duration = player.duration.coerceAtLeast(0L)
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_ENDED) {
                    container.prefs.markActive(1)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                buffering = isPlaying && player.playbackState == Player.STATE_BUFFERING
            }
        }
        player.addListener(listener)
        onDispose {
            container.prefs.saveResume(contentId, player.currentPosition)
            if (player.currentPosition > 30_000) container.prefs.markActive(1)
            player.removeListener(listener)
            player.release()
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0L)
            playing = player.isPlaying
            delay(500)
        }
    }

    DisposableEffect(fullscreen) {
        val window = activity?.window
        if (fullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (fullscreen) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                window?.let {
                    WindowCompat.getInsetsController(it, it.decorView).show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    // Read in composition so toggling re-applies PlayerView's controller.
    val showPlayerControls = !fullscreen || fsControls

    LaunchedEffect(fullscreen, fsControls) {
        if (fullscreen && fsControls) {
            delay(3_000)
            fsControls = false
            showChat = false
        }
    }

    fun toggleFullscreen() {
        showChat = false
        fsControls = false
        fullscreen = !fullscreen
    }

    fun save() {
        if (saving || downloaded) return
        saving = true
        downloadProgress = -1f
        scope.launch {
            val item = Downloads.save(context, contentId, title, url, false) { fraction ->
                downloadProgress = fraction
            }
            downloaded = item != null
            saving = false
            downloadProgress = -1f
            container.banner.value = if (downloaded) {
                "Saved. Open it from Profile → Downloads, only inside the app."
            } else {
                "Download failed. Try again on Wi-Fi."
            }
        }
    }

    val video: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            if (fullscreen) {
                                fsControls = !fsControls
                                if (!fsControls) showChat = false
                            }
                        },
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
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        // No built-in controller anywhere: the default
                        // transport double-rendered with our custom bars
                        // (especially rotated) and swallowed taps.
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        this.player = player
                    }
                },
                update = { view ->
                    view.useController = false
                    view.player = player
                },
            )
            // While fullscreen controls are hidden the PlayerView controller
            // is off and may swallow taps, so catch the reveal-tap here.
            // The layer only exists while hidden, so it never blocks the
            // real controller once controls are shown.
            if (fullscreen && !fsControls) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { fsControls = true },
                )
            }
            if (buffering) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text("Buffering…", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (!fullscreen) Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (live) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Red)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("LIVE", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
                RoundIcon(Icons.Filled.PictureInPictureAlt, "Floating player") {
                    (context as? MainActivity)?.enterFloatingPlayer()
                }
                RoundIcon(Icons.Filled.Fullscreen, "Full screen") { toggleFullscreen() }
            }
        }
    }

    val ai = aiMode
    if (ai != null) {
        AiTutorScreen(
            onBack = { aiMode = null },
            initialMode = ai,
            contextTitle = title,
            summaryKind = "video",
            autoSend = true,
        )
        return
    }

    if (fullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            video(Modifier.fillMaxSize())
            if (fsControls) {
                // Solid top bar (no gradients): exit, title, LIVE, PiP.
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RoundIcon(Icons.Filled.FullscreenExit, "Exit full screen") { toggleFullscreen() }
                    Text(
                        title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    if (live) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Red)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text("LIVE", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    RoundIcon(Icons.Filled.PictureInPictureAlt, "Floating player") {
                        (context as? MainActivity)?.enterFloatingPlayer()
                    }
                }

                // Centre play / pause.
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .bounceClick(scaleTo = 0.92f) {
                            if (player.isPlaying) player.pause() else player.play()
                            playing = !playing
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                }

                if (showChat) {
                    LiveChat(
                        courseId = courseId,
                        contentId = contentId,
                        overlay = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(240.dp)
                            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 132.dp),
                    )
                }

                // Solid bottom control panel: seek, transport, speed, chat, AI.
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmt(position), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                            onValueChange = { fraction ->
                                if (duration > 0) {
                                    val target = (fraction * duration).toLong()
                                    position = target
                                    player.seekTo(target)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Text(fmt(duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RoundIcon(Icons.Filled.Replay10, "Back 10 seconds") {
                            player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
                        }
                        RoundIcon(Icons.Filled.Forward10, "Forward 10 seconds") {
                            player.seekTo(player.currentPosition + 10_000)
                        }
                        Pill(text = "${speed}x", selected = true, onClick = { speedMenu = !speedMenu })
                        Box {
                            DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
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
                        Pill(
                            text = if (showChat) "Hide chat" else "Live chat",
                            selected = showChat,
                            onClick = { showChat = !showChat },
                        )
                        Pill(
                            text = "AI summary",
                            selected = false,
                            onClick = {
                                player.pause()
                                playing = false
                                toggleFullscreen()
                                aiMode = "summarize"
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        RoundIcon(
                            Icons.Filled.Download,
                            if (downloaded) "Saved" else if (saving) "Saving" else "Download",
                        ) { save() }
                    }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        video(Modifier.fillMaxWidth().aspectRatio(16f / 9f))

        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.ink,
            maxLines = 2,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x2),
        )

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x1),
            horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
        ) {
            Pill(text = "AI summary", selected = false, onClick = {
                player.pause(); playing = false; aiMode = "summarize"
            })
            Pill(text = "AI notes", selected = false, onClick = {
                player.pause(); playing = false; aiMode = "notes"
            })
            Pill(text = "AI quiz", selected = false, onClick = {
                player.pause(); playing = false; aiMode = "quiz"
            })
        }

        // Seek bar with elapsed / remaining time.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                fmt(position),
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
            Slider(
                value = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                onValueChange = { fraction ->
                    if (duration > 0) {
                        val target = (fraction * duration).toLong()
                        position = target
                        player.seekTo(target)
                    }
                },
                modifier = Modifier.weight(1f),
            )
            Text(
                fmt(duration),
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
        }

        // Transport + actions, including chat, on one clear row.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x2),
            horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (playing) "Pause" else "Play",
                tint = colors.ink,
            ) {
                if (player.isPlaying) player.pause() else player.play()
                playing = !playing
            }
            RoundIcon(Icons.Filled.Replay10, "Back 10 seconds", tint = colors.ink) {
                player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0))
            }
            RoundIcon(Icons.Filled.Forward10, "Forward 10 seconds", tint = colors.ink) {
                player.seekTo(player.currentPosition + 10_000)
            }
            Pill(text = "${speed}x", selected = true, onClick = { speedMenu = true })
            Box {
                DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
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
            Pill(
                text = if (showChat) "Hide chat" else "Live chat",
                selected = showChat,
                onClick = { showChat = !showChat },
            )
            RoundIcon(
                Icons.Filled.Download,
                if (downloaded) "Saved" else if (saving) "Saving" else "Download",
                tint = if (downloaded) colors.muted else colors.ink,
            ) { save() }
        }

        if (saving) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.x4, vertical = Spacing.x1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                if (downloadProgress >= 0f) {
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${(downloadProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.weight(1f))
                    Text("Downloading…", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                }
            }
        }

        Spacer(Modifier.height(Spacing.x3))

        if (showChat) {
            LiveChat(
                courseId = courseId,
                contentId = contentId,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.x4)
                    .weight(1f),
            )
        } else {
            Column(Modifier.padding(horizontal = Spacing.x4)) {
                Text(
                    "Double-tap to jump 10 seconds. In full screen, tap the video for controls. AI summary, notes and quiz are based on the lesson title.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                )
                Text(
                    "Downloaded files live inside the app only. They are not visible to other apps.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    modifier = Modifier.padding(top = Spacing.x1),
                )
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun RoundIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.45f))
            .bounceClick(scaleTo = 0.9f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun PdfLesson(
    url: String,
    courseId: String,
    contentId: String,
    title: String,
) {
    val context = LocalContext.current
    val container = remember { context.studi }
    val colors = Studio.colors
    val scope = rememberCoroutineScope()

    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var night by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(1f) }
    var jump by remember { mutableStateOf(false) }
    var jumpText by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(-1f) }
    var scrollMode by remember { mutableStateOf(true) }
    var downloaded by remember { mutableStateOf(Downloads.find(context, contentId) != null) }
    var aiMode by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    LaunchedEffect(url) {
        runCatching {
            withContext(Dispatchers.IO) {
                val file = if (url.startsWith("http", true)) {
                    File(context.cacheDir, "lesson_${contentId.hashCode()}.pdf").also { target ->
                        URL(url).openStream().use { input ->
                            target.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                } else {
                    File(url.removePrefix("file://"))
                }
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(descriptor)
                val out = mutableListOf<Bitmap>()
                for (index in 0 until renderer.pageCount.coerceAtMost(200)) {
                    val page = renderer.openPage(index)
                    try {
                        val width = 1240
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

    val pager = rememberPagerState(pageCount = { pages.size })
    val nightFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
        )
    }
    val transform = rememberTransformableState { scaleChange, _, _ ->
        zoom = (zoom * scaleChange).coerceIn(1f, 5f)
    }

    val pdfAi = aiMode
    if (pdfAi != null) {
        AiTutorScreen(
            onBack = { aiMode = null },
            initialMode = pdfAi,
            contextTitle = title,
            summaryKind = "pdf",
            autoSend = true,
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x2),
            horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Pill(text = if (night) "Night" else "Day", selected = night, onClick = { night = !night })
            Pill(text = "${(zoom * 100).toInt()}%", onClick = { zoom = if (zoom > 1f) 1f else 2f })
            Pill(
                text = if (scrollMode) "Scrolling" else "Page by page",
                selected = scrollMode,
                onClick = { scrollMode = !scrollMode },
            )
            if (!scrollMode) Pill(text = "Pages", onClick = { jump = true })
            Spacer(Modifier.weight(1f))
            RoundIcon(
                Icons.Filled.Download,
                if (downloaded) "Saved" else "Download",
                tint = if (downloaded) colors.muted else colors.ink,
            ) {
                if (downloading || downloaded) return@RoundIcon
                downloading = true
                downloadProgress = -1f
                scope.launch {
                    downloaded = Downloads.save(context, contentId, title, url, true) { fraction ->
                        downloadProgress = fraction
                    } != null
                    downloading = false
                    downloadProgress = -1f
                    container.banner.value = if (downloaded) "PDF saved in app downloads." else "Download failed."
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x1),
            horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
        ) {
            Pill(text = "AI summary", selected = false, onClick = { aiMode = "summarize" })
            Pill(text = "AI notes", selected = false, onClick = { aiMode = "notes" })
            Pill(text = "AI quiz", selected = false, onClick = { aiMode = "quiz" })
        }

        if (downloading) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.x4, vertical = Spacing.x2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
            ) {
                if (downloadProgress >= 0f) {
                    LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.weight(1f))
                    Text(
                        "${(downloadProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.weight(1f))
                    Text("Downloading…", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                }
            }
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

            scrollMode -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = Spacing.x3, end = Spacing.x3, top = Spacing.x2, bottom = Spacing.x6,
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.x3),
                ) {
                    itemsIndexed(pages, key = { index, _ -> index }) { index, bitmap ->
                        Column {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Page ${index + 1}",
                                contentScale = ContentScale.FillWidth,
                                colorFilter = if (night) nightFilter else null,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                "${index + 1} / ${pages.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(top = Spacing.x1),
                            )
                        }
                    }
                }
            }

            else -> {
                Box(Modifier.weight(1f)) {
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.fillMaxSize(),
                        pageSpacing = 12.dp,
                    ) { index ->
                        Box(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp)
                                .pointerInput(index) {
                                    detectTapGestures(
                                        onDoubleTap = { zoom = if (zoom > 1f) 1f else 2f }
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = pages[index].asImageBitmap(),
                                contentDescription = "Page ${index + 1}",
                                contentScale = ContentScale.Fit,
                                colorFilter = if (night) nightFilter else null,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = zoom
                                        scaleY = zoom
                                        transformOrigin = TransformOrigin.Center
                                    }
                                    .transformable(transform),
                            )
                        }
                    }
                    Row(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            "${pager.currentPage + 1} / ${pages.size}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.navigationBarsPadding())
    }

    if (jump && pages.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { jump = false },
            confirmButton = {
                TextButton(onClick = {
                    val page = jumpText.filter { it.isDigit() }.toIntOrNull()
                    if (page != null && page in 1..pages.size) {
                        scope.launch { pager.scrollToPage(page - 1) }
                    }
                    jump = false
                    jumpText = ""
                }) { Text("Go") }
            },
            dismissButton = { TextButton(onClick = { jump = false }) { Text("Cancel") } },
            title = { Text("Jump to page") },
            text = {
                Column {
                    Text("This PDF has ${pages.size} pages.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    StudioField(
                        value = jumpText,
                        onValueChange = { jumpText = it.filter { c -> c.isDigit() }.take(4) },
                        placeholder = "Page number",
                    )
                }
            },
            containerColor = colors.surface,
            titleContentColor = colors.ink,
            textContentColor = colors.ink,
        )
    }
}

private fun fmt(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val minutes = total / 60
    val seconds = total % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
