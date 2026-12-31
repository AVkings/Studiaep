package studikitesz.avkings.app.feature.call

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.webrtc.SurfaceViewRenderer
import studikitesz.avkings.app.feature.push.Channels
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.LocalMonoColors
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.MonoTheme
import studikitesz.avkings.app.ui.initials
import studikitesz.avkings.app.ui.rememberBreath
import studikitesz.avkings.app.ui.theme.Space
import java.util.concurrent.atomic.AtomicBoolean

class CallActivity : ComponentActivity() {

    private val engineState = mutableStateOf<CallEngine?>(null)
    private val statusState = mutableStateOf("")
    private val connectedState = mutableStateOf(0L)
    private val mutedState = mutableStateOf(false)
    private val speakerState = mutableStateOf(false)
    private val videoOnState = mutableStateOf(true)

    private var callId: String = ""
    private var peerUid: String = ""
    private var peerName: String = ""
    private var peers: List<String> = emptyList()
    private var threadId: String = ""
    private var callMessageId: String = ""
    private var video: Boolean = true
    private var incoming: Boolean = false
    private var autoAccept: Boolean = false
    private var started = false

    private val ending = AtomicBoolean(false)
    private val logWritten = AtomicBoolean(false)
    private var callStateListener: ListenerRegistration? = null

    private var callView: FrameLayout? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private var localRenderer: SurfaceViewRenderer? = null

    private var permissionsRequested = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionsRequested = false
        if (result.values.all { it }) startEngine() else finishCall()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        readIntent(intent)
        if (callId.isBlank()) {
            finish()
            return
        }
        Channels.cancelCall(this, callId)
        statusState.value = if (incoming) "Incoming call" else "Calling..."
        videoOnState.value = video

        if (intent.getBooleanExtra(EXTRA_DECLINE, false)) {
            declineIncoming()
            return
        }

        callView = FrameLayout(this)

        setContent {
            val theme by studi.prefs.theme.collectAsState()
            MonoTheme(themeMode = theme) {
                CallSurface(
                    peerName = peerName.ifBlank { "Conversation" },
                    video = video,
                    incoming = incoming,
                    accepted = !incoming || autoAccept,
                    status = statusState.value,
                    connectedAt = connectedState.value,
                    muted = mutedState.value,
                    speaker = speakerState.value,
                    videoOn = videoOnState.value,
                    callView = callView,
                    onAccept = { requestPermissionsAndStart() },
                    onEnd = { finishCall() },
                    onMute = {
                        val next = !mutedState.value
                        mutedState.value = next
                        engineState.value?.setMuted(next)
                    },
                    onSpeaker = {
                        val next = !speakerState.value
                        speakerState.value = next
                        engineState.value?.setSpeaker(next)
                    },
                    onVideo = {
                        val next = !videoOnState.value
                        videoOnState.value = next
                        engineState.value?.setVideoEnabled(next)
                    },
                    onSwitch = { engineState.value?.switchCamera() },
                )
            }
        }

        watchRemoteEnd()
        if (!incoming || autoAccept) requestPermissionsAndStart()

        lifecycleScope.launch {
            delay(45_000)
            if (!isFinishing && !isDestroyed && !ending.get() && connectedState.value == 0L) {
                runOnUiThread { finishCall() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val nextId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
        if (nextId.isNotBlank() && nextId != callId && engineState.value == null) {
            val restart = Intent(intent).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(restart)
            finish()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (video && engineState.value != null && !ending.get()) {
            runCatching {
                enterPictureInPictureMode(
                    PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build(),
                )
            }
        }
    }

    override fun onDestroy() {
        callStateListener?.remove()
        callStateListener = null
        remoteRenderer?.let { (it.parent as? ViewGroup)?.removeView(it) }
        localRenderer?.let { (it.parent as? ViewGroup)?.removeView(it) }
        engineState.value?.release()
        engineState.value = null
        callView = null
        remoteRenderer = null
        localRenderer = null
        super.onDestroy()
    }

    private fun readIntent(intent: Intent) {
        callId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
        peerUid = intent.getStringExtra(EXTRA_PEER_UID).orEmpty()
        peerName = intent.getStringExtra(EXTRA_PEER_NAME).orEmpty()
        peers = intent.getStringArrayListExtra(EXTRA_PEERS)?.filter { it.isNotBlank() }.orEmpty()
        threadId = intent.getStringExtra(EXTRA_THREAD_ID).orEmpty()
        callMessageId = intent.getStringExtra(EXTRA_CALL_MESSAGE_ID).orEmpty()
        video = intent.getBooleanExtra(EXTRA_VIDEO, true)
        incoming = intent.getBooleanExtra(EXTRA_INCOMING, false)
        autoAccept = intent.getBooleanExtra(EXTRA_AUTO_ACCEPT, false)
    }

    private fun watchRemoteEnd() {
        callStateListener = FirebaseFirestore.getInstance()
            .collection("calls").document(callId)
            .addSnapshotListener { snapshot, _ ->
                val state = (snapshot?.get("state")?.toString()).orEmpty()
                if (state == "ended" || state == "declined" || state == "cancelled") {
                    runOnUiThread { finishCall() }
                }
            }
    }

    private fun declineIncoming() {
        ending.set(true)
        Channels.cancelCall(this, callId)
        val now = System.currentTimeMillis()
        lifecycleScope.launch {
            runCatching {
                FirebaseFirestore.getInstance().collection("calls").document(callId)
                    .set(mapOf("state" to "declined", "endedAt" to now), SetOptions.merge())
                    .await()
            }
            writeCallLog(
                state = "missed",
                text = "Missed ${if (video) "video" else "voice"} call",
                durationSec = 0,
            )
            finish()
        }
    }

    private fun finishCall() {
        if (!ending.compareAndSet(false, true)) return
        Channels.cancelCall(this, callId)
        val durationSec = if (connectedState.value > 0) {
            ((System.currentTimeMillis() - connectedState.value) / 1000).coerceAtLeast(0)
        } else 0
        val kindLabel = if (video) "Video" else "Voice"
        val (state, text) = when {
            durationSec > 0 -> "ended" to "$kindLabel call · ${format(durationSec.toInt())}"
            incoming -> "missed" to "Missed ${kindLabel.lowercase()} call"
            else -> "no_answer" to "$kindLabel call · No answer"
        }
        writeCallLog(state, text, durationSec)
        val engine = engineState.value
        if (engine != null) {
            engine.hangUp()
        } else {
            runCatching {
                FirebaseFirestore.getInstance().collection("calls").document(callId)
                    .set(
                        mapOf(
                            "state" to if (incoming) "declined" else "ended",
                            "endedAt" to System.currentTimeMillis(),
                        ),
                        SetOptions.merge(),
                    )
            }
        }
        finish()
    }

    private fun writeCallLog(state: String, text: String, durationSec: Long) {
        if (threadId.isBlank()) return
        if (!logWritten.compareAndSet(false, true)) return
        val now = System.currentTimeMillis()
        val myUid = studi.sessions.read()?.uid.orEmpty()
        lifecycleScope.launch {
            runCatching {
                val db = FirebaseFirestore.getInstance()
                val thread = db.collection("threads").document(threadId)
                val resolvedId = callMessageId.ifBlank {
                    thread.collection("messages")
                        .whereEqualTo("callId", callId)
                        .limit(1)
                        .get().await()
                        .documents.firstOrNull()?.id.orEmpty()
                }
                if (resolvedId.isBlank()) return@runCatching
                thread.collection("messages").document(resolvedId).set(
                    mapOf(
                        "kind" to "call",
                        "type" to "call",
                        "text" to text,
                        "state" to state,
                        "callState" to state,
                        "durationSec" to durationSec,
                        "callId" to callId,
                        "video" to video,
                        "endedAt" to now,
                        "at" to now,
                    ),
                    SetOptions.merge(),
                ).await()
                thread.set(
                    mapOf(
                        "lastText" to text,
                        "lastAt" to now,
                        "lastBy" to if (incoming) peerUid else myUid,
                        "lastByName" to if (incoming) peerName else studi.sessions.read()?.displayName.orEmpty(),
                    ),
                    SetOptions.merge(),
                ).await()
            }
        }
    }

    private fun requestPermissionsAndStart() {
        if (started || permissionsRequested) return
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (video) needed.add(Manifest.permission.CAMERA)
        val missing = needed.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            startEngine()
        } else {
            permissionsRequested = true
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun startEngine() {
        if (started || isFinishing || isDestroyed) return
        started = true
        runCatching { PeerConnectionFactoryHolder.init(this) }
        val container = studi
        val uid = container.sessions.read()?.uid.orEmpty()
        if (uid.isBlank()) {
            finishCall()
            return
        }
        val root = callView ?: FrameLayout(this).also { callView = it }
        remoteRenderer = SurfaceViewRenderer(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        localRenderer = SurfaceViewRenderer(this).apply {
            val size = (120 * resources.displayMetrics.density).toInt()
            layoutParams = FrameLayout.LayoutParams(size, (size * 1.3f).toInt()).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(24, 96, 24, 24)
            }
        }
        root.addView(remoteRenderer)
        if (video) root.addView(localRenderer)

        lifecycleScope.launch {
            val ice = runCatching { iceServersFrom(container.api.callConfig()) }
                .getOrDefault(iceServersFrom(JSONObject()))
            val engine = CallEngine(
                context = this@CallActivity,
                callId = callId,
                myUid = uid,
                video = video,
                isCaller = !incoming,
                peers = peers.ifEmpty { listOf(peerUid).filter { it.isNotBlank() } },
                iceServers = ice,
                onStatus = { status ->
                    runOnUiThread {
                        statusState.value = status
                        if (status == "Connected" && connectedState.value == 0L) {
                            connectedState.value = System.currentTimeMillis()
                            runCatching {
                                FirebaseFirestore.getInstance().collection("calls").document(callId)
                                    .set(
                                        mapOf("state" to "answered", "answeredAt" to connectedState.value),
                                        SetOptions.merge(),
                                    )
                            }
                        }
                        if (status.startsWith("Call failed") || status == "Connection failed") {
                            finishCall()
                        }
                    }
                },
                onEnded = { runOnUiThread { finishCall() } },
            )
            engine.attachRenderers(localRenderer, remoteRenderer)
            withContext(Dispatchers.Main) { engine.initRenderersOnMain() }
            withContext(Dispatchers.IO) { engine.start() }
            runOnUiThread { engineState.value = engine }
        }
    }

    companion object {
        const val EXTRA_CALL_ID = "callId"
        const val EXTRA_PEER_UID = "peerUid"
        const val EXTRA_PEER_NAME = "peer"
        const val EXTRA_VIDEO = "video"
        const val EXTRA_INCOMING = "incoming"
        const val EXTRA_PEERS = "peers"
        const val EXTRA_THREAD_ID = "threadId"
        const val EXTRA_CALL_MESSAGE_ID = "callMessageId"
        const val EXTRA_AUTO_ACCEPT = "autoAccept"
        const val EXTRA_DECLINE = "decline"

        fun intent(
            context: Context,
            callId: String,
            peerUid: String,
            peerName: String,
            video: Boolean,
            incoming: Boolean,
            peers: List<String>? = null,
            threadId: String = "",
            callMessageId: String = "",
            autoAccept: Boolean = false,
            decline: Boolean = false,
        ): Intent {
            val intent = Intent(context, CallActivity::class.java)
            intent.putExtra(EXTRA_CALL_ID, callId)
            intent.putExtra(EXTRA_PEER_UID, peerUid)
            intent.putExtra(EXTRA_PEER_NAME, peerName)
            intent.putExtra(EXTRA_VIDEO, video)
            intent.putExtra(EXTRA_INCOMING, incoming)
            intent.putExtra(EXTRA_THREAD_ID, threadId)
            intent.putExtra(EXTRA_CALL_MESSAGE_ID, callMessageId)
            intent.putExtra(EXTRA_AUTO_ACCEPT, autoAccept)
            intent.putExtra(EXTRA_DECLINE, decline)
            if (peers != null) intent.putStringArrayListExtra(EXTRA_PEERS, ArrayList(peers))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return intent
        }
    }
}

private fun format(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%02d:%02d".format(m, s)
}

private fun formatLong(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

@Composable
private fun CallSurface(
    peerName: String,
    video: Boolean,
    incoming: Boolean,
    accepted: Boolean,
    status: String,
    connectedAt: Long,
    muted: Boolean,
    speaker: Boolean,
    videoOn: Boolean,
    callView: FrameLayout?,
    onAccept: () -> Unit,
    onEnd: () -> Unit,
    onMute: () -> Unit,
    onSpeaker: () -> Unit,
    onVideo: () -> Unit,
    onSwitch: () -> Unit,
) {
    val c = Mono.colors
    val context = LocalContext.current
    var elapsed by remember { mutableStateOf(0) }
    LaunchedEffect(connectedAt) {
        if (connectedAt <= 0) {
            elapsed = 0
            return@LaunchedEffect
        }
        while (true) {
            elapsed = ((System.currentTimeMillis() - connectedAt) / 1000).toInt().coerceAtLeast(0)
            delay(500)
        }
    }
    BackHandler(enabled = incoming && !accepted) { onEnd() }

    if (incoming && !accepted) {
        // Incoming call overlay: calm editorial screen with avatar rings.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = Space.x5),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(20.dp))
            Text(
                if (video) "Incoming video call" else "Incoming voice call",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
            )
            Spacer(Modifier.weight(1f))
            val ring = rememberBreath(1400)
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(204.dp)
                        .graphicsLayer {
                            scaleX = 0.86f + 0.20f * ring
                            scaleY = 0.86f + 0.20f * ring
                            alpha = 0.25f + 0.55f * ring
                        }
                        .border(1.dp, c.ink, CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .graphicsLayer {
                            scaleX = 0.92f + 0.14f * (1f - ring)
                            scaleY = 0.92f + 0.14f * (1f - ring)
                        }
                        .border(1.dp, c.line, CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .clip(CircleShape)
                        .background(c.alt)
                        .border(1.dp, c.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        initials(peerName),
                        style = MaterialTheme.typography.headlineLarge,
                        color = c.ink,
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            Text(
                peerName,
                style = MaterialTheme.typography.headlineLarge,
                color = c.ink,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Studi Kitesz",
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CallButton(
                    icon = Icons.Rounded.CallEnd,
                    label = "Decline",
                    background = c.danger,
                    tint = Color.White,
                    labelColor = c.muted,
                    size = 72.dp,
                    onClick = onEnd,
                )
                CallButton(
                    icon = Icons.Rounded.Call,
                    label = "Accept",
                    background = c.ink,
                    tint = c.onInk,
                    labelColor = c.muted,
                    size = 72.dp,
                    onClick = onAccept,
                )
            }
            Spacer(Modifier.height(28.dp))
            Text(
                "End-to-end encrypted · Studi Kitesz",
                style = MaterialTheme.typography.labelMedium,
                color = c.muted,
            )
            Spacer(Modifier.height(16.dp))
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (video) Color.Black else c.bg),
    ) {
        if (callView != null) {
            AndroidView(
                factory = { callView },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = Space.x5, vertical = Space.x4),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top: name + status
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(if (video) 24.dp else 48.dp))
                Text(
                    peerName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (video) Color.White else c.ink,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        elapsed > 0 -> "Connected · ${formatLong(elapsed)}"
                        status.isNotBlank() -> status
                        else -> if (video) "Video call" else "Voice call"
                    },
                    style = if (elapsed > 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    color = if (video) Color.White.copy(alpha = 0.9f) else c.ink,
                )
            }

            // Bottom: controls
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CallButton(
                        icon = if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        label = if (muted) "Unmute" else "Mute",
                        background = if (muted) Color.White else Color.White.copy(alpha = 0.16f),
                        tint = if (muted) Color.Black else Color.White,
                        labelColor = Color.White.copy(alpha = 0.8f),
                        onClick = onMute,
                    )
                    CallButton(
                        icon = if (speaker) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                        label = if (speaker) "Speaker on" else "Speaker",
                        background = if (speaker) Color.White else Color.White.copy(alpha = 0.16f),
                        tint = if (speaker) Color.Black else Color.White,
                        labelColor = Color.White.copy(alpha = 0.8f),
                        onClick = onSpeaker,
                    )
                    if (video) {
                        CallButton(
                            icon = if (videoOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            label = if (videoOn) "Camera on" else "Camera off",
                            background = if (videoOn) Color.White.copy(alpha = 0.16f) else Color.White,
                            tint = if (videoOn) Color.White else Color.Black,
                            labelColor = Color.White.copy(alpha = 0.8f),
                            onClick = onVideo,
                        )
                        CallButton(
                            icon = Icons.Rounded.Cameraswitch,
                            label = "Flip",
                            background = Color.White.copy(alpha = 0.16f),
                            tint = Color.White,
                            labelColor = Color.White.copy(alpha = 0.8f),
                            onClick = onSwitch,
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                CallButton(
                    icon = Icons.Rounded.CallEnd,
                    label = "End call",
                    background = c.danger,
                    tint = Color.White,
                    labelColor = Color.White.copy(alpha = 0.8f),
                    size = 64.dp,
                    onClick = onEnd,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun CallButton(
    icon: ImageVector,
    label: String,
    background: Color,
    tint: Color,
    labelColor: Color,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 58.dp,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(background)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = labelColor)
    }
}
