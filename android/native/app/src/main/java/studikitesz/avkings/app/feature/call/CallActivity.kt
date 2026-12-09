package studikitesz.avkings.app.feature.call

import android.Manifest
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.ui.theme.StudioTheme

/**
 * Voice and video call surface.
 *
 * Outgoing: the caller writes calls/{id} first, then this screen offers.
 * Incoming: this screen shows Accept/Reject, then answers the stored offer.
 */
class CallActivity : ComponentActivity() {

    private val engineState = mutableStateOf<CallEngine?>(null)
    private var callId: String = ""
    private var peerUid: String = ""
    private var peerName: String = ""
    private var peers: List<String> = emptyList()
    private var video: Boolean = true
    private var incoming: Boolean = false
    private var started = false

    private var callView: FrameLayout? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private var localRenderer: SurfaceViewRenderer? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) startEngine() else finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        callId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
        peerUid = intent.getStringExtra(EXTRA_PEER_UID).orEmpty()
        peerName = intent.getStringExtra(EXTRA_PEER_NAME).orEmpty()
        peers = intent.getStringArrayListExtra(EXTRA_PEERS)?.filter { it.isNotBlank() }.orEmpty()
        video = intent.getBooleanExtra(EXTRA_VIDEO, true)
        incoming = intent.getBooleanExtra(EXTRA_INCOMING, false)

        if (callId.isBlank()) {
            finish()
            return
        }

        setContent {
            val theme by studi.prefs.themeId.collectAsState()
            StudioTheme(theme) {
                CallSurface(
                    peerName = peerName.ifBlank { "Conversation" },
                    video = video,
                    incoming = incoming,
                    engineState = engineState,
                    callView = { ensureCallView() },
                    onAccept = { requestPermissionsAndStart() },
                    onEnd = {
                        engineState.value?.hangUp()
                        finish()
                    },
                )
            }
        }

        if (!incoming) requestPermissionsAndStart()
    }

    override fun onDestroy() {
        engineState.value?.release()
        engineState.value = null
        callView = null
        remoteRenderer = null
        localRenderer = null
        super.onDestroy()
    }

    private fun requestPermissionsAndStart() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (video) needed.add(Manifest.permission.CAMERA)
        val missing = needed.filter {
            checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startEngine() else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun startEngine() {
        if (started) return
        started = true
        val container = studi
        val uid = container.sessions.read()?.uid.orEmpty()
        if (uid.isBlank()) {
            finish()
            return
        }
        val root = ensureCallView()
        remoteRenderer = SurfaceViewRenderer(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        localRenderer = SurfaceViewRenderer(this).apply {
            val size = (140 * resources.displayMetrics.density).toInt()
            layoutParams = FrameLayout.LayoutParams(size, (size * 1.3f).toInt()).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(24, 120, 24, 24)
            }
        }
        root.addView(remoteRenderer)
        if (video) root.addView(localRenderer)

        lifecycleScope.launch {
            val ice = runCatching { iceServersFrom(container.api.callConfig()) }.getOrDefault(iceServersFrom(org.json.JSONObject()))
            val engine = CallEngine(
                context = this@CallActivity,
                callId = callId,
                myUid = uid,
                video = video,
                isCaller = !incoming,
                peers = peers.ifEmpty { listOf(peerUid).filter { it.isNotBlank() } },
                iceServers = ice,
                onStatus = { },
                onEnded = { runOnUiThread { finish() } },
            )
            engine.attachRenderers(localRenderer, remoteRenderer)
            engine.start()
            runOnUiThread { engineState.value = engine }
        }
    }

    private fun ensureCallView(): FrameLayout {
        callView?.let { return it }
        val created = FrameLayout(this)
        callView = created
        return created
    }

    companion object {
        const val EXTRA_CALL_ID = "callId"
        const val EXTRA_PEER_UID = "peerUid"
        const val EXTRA_PEER_NAME = "peer"
        const val EXTRA_VIDEO = "video"
        const val EXTRA_INCOMING = "incoming"
        const val EXTRA_PEERS = "peers"

        fun intent(
            context: Context,
            callId: String,
            peerUid: String,
            peerName: String,
            video: Boolean,
            incoming: Boolean,
            peers: List<String>? = null,
        ): android.content.Intent {
            val intent = android.content.Intent(context, CallActivity::class.java)
            intent.putExtra(EXTRA_CALL_ID, callId)
            intent.putExtra(EXTRA_PEER_UID, peerUid)
            intent.putExtra(EXTRA_PEER_NAME, peerName)
            intent.putExtra(EXTRA_VIDEO, video)
            intent.putExtra(EXTRA_INCOMING, incoming)
            if (peers != null) intent.putStringArrayListExtra(EXTRA_PEERS, ArrayList(peers))
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            return intent
        }
    }
}

@Composable
private fun CallSurface(
    peerName: String,
    video: Boolean,
    incoming: Boolean,
    engineState: MutableState<CallEngine?>,
    callView: () -> FrameLayout,
    onAccept: () -> Unit,
    onEnd: () -> Unit,
) {
    val colors = Studio.colors
    var accepted by remember { mutableStateOf(!incoming) }
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(false) }
    var seconds by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf(if (incoming) "Incoming call" else "Calling…") }

    val engine = engineState.value

    LaunchedEffect(accepted, engine) {
        if (!accepted || engine == null) return@LaunchedEffect
        status = "Connected"
        while (true) {
            delay(1000)
            seconds += 1
        }
    }

    val pulse = rememberInfiniteTransition(label = "call")
    val ring by pulse.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "ring",
    )

    Box(Modifier.fillMaxSize().background(colors.background)) {
        if (video && accepted && engine != null) {
            AndroidView(
                factory = { callView() },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(Spacing.x6),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(Spacing.x8))
            Text(
                when {
                    incoming && !accepted -> "Incoming ${if (video) "video" else "voice"} call"
                    else -> if (video) "Video call" else "Voice call"
                },
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
            Spacer(Modifier.height(Spacing.x2))
            Text(peerName, style = MaterialTheme.typography.headlineMedium, color = colors.ink)
            Text(
                if (accepted) format(seconds) else status,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted,
            )

            if (!video || !accepted || engine == null) {
                Spacer(Modifier.height(Spacing.x8))
                Box(
                    Modifier
                        .size(160.dp)
                        .graphicsLayer { scaleX = ring; scaleY = ring }
                        .clip(CircleShape)
                        .background(colors.surface),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        peerName.take(1).uppercase(),
                        style = MaterialTheme.typography.displayMedium,
                        color = colors.ink,
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            if (incoming && !accepted) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    CallButton("Decline", filled = true, onClick = onEnd)
                    CallButton("Accept") {
                        accepted = true
                        onAccept()
                    }
                }
            } else {
                Text(
                    "Peer-to-peer media is encrypted end to end.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Spacing.x4))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    CallButton(if (muted) "Unmute" else "Mute") {
                        muted = !muted
                        engineState.value?.setMuted(muted)
                    }
                    CallButton(if (speaker) "Speaker off" else "Speaker") {
                        speaker = !speaker
                        engineState.value?.setSpeaker(speaker)
                    }
                    CallButton("End", filled = true, onClick = onEnd)
                }
            }
        }
    }
}

@Composable
private fun CallButton(label: String, filled: Boolean = false, onClick: () -> Unit) {
    val colors = Studio.colors
    Box(
        Modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(if (filled) colors.ink else colors.surface)
            .bounceClick(scaleTo = 0.92f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (filled) colors.inverse else colors.ink,
            textAlign = TextAlign.Center,
        )
    }
}

private fun format(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}
