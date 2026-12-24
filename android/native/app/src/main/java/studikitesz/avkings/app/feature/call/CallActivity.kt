package studikitesz.avkings.app.feature.call

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Rational
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import org.webrtc.SurfaceViewRenderer
import studikitesz.avkings.app.feature.push.Channels
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.components.bounceClick
import studikitesz.avkings.app.ui.theme.Spacing
import studikitesz.avkings.app.ui.theme.Studio
import studikitesz.avkings.app.ui.theme.StudioTheme
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Voice and video call surface.
 *
 * Outgoing: the caller writes calls/{id} + a call-log chat message first,
 * then this screen offers. Incoming: this screen shows Accept/Reject (or is
 * opened already-accepted from the notification's Accept action), then
 * answers the stored offer. Ending the call updates the chat call-log
 * message with the outcome/duration so it can be called back from chat.
 */
class CallActivity : ComponentActivity() {

    private val engineState = mutableStateOf<CallEngine?>(null)
    private val statusState = mutableStateOf("")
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

    @Volatile private var connectedAt: Long = 0L
    private val ending = AtomicBoolean(false)
    private val logWritten = AtomicBoolean(false)
    private var callStateListener: ListenerRegistration? = null

    private var callView: FrameLayout? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private var localRenderer: SurfaceViewRenderer? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) startEngine() else finishCall()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Call screens carry paid/private content: block screenshots too.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // Show over the lock screen and wake the display for incoming calls,
        // like a regular phone/WhatsApp call.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        readIntent(intent)
        if (callId.isBlank()) {
            finish()
            return
        }
        Channels.cancelCall(this, callId)
        statusState.value = if (incoming) "Incoming call" else "Calling…"

        // "Decline" action on the incoming-call notification: log the missed
        // call, tell the caller, and leave without ever opening the UI.
        if (intent.getBooleanExtra(EXTRA_DECLINE, false)) {
            declineIncoming()
            return
        }

        setContent {
            val theme by studi.prefs.themeId.collectAsState()
            val serverThemes by studi.prefs.serverThemes.collectAsState()
            val pack by studi.prefs.premiumPack.collectAsState()
            StudioTheme(theme, serverThemes = serverThemes, pack = pack) {
                CallSurface(
                    peerName = peerName.ifBlank { "Conversation" },
                    video = video,
                    incoming = incoming,
                    initialAccepted = !incoming || autoAccept,
                    statusText = statusState.value,
                    engineState = engineState,
                    callView = { ensureCallView() },
                    onAccept = { requestPermissionsAndStart() },
                    onEnd = { finishCall() },
                )
            }
        }

        watchRemoteEnd()
        if (!incoming || autoAccept) requestPermissionsAndStart()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val nextId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
        // A second call while this screen is up: restart cleanly with the
        // new extras instead of silently keeping the old call's state.
        if (nextId.isNotBlank() && nextId != callId && engineState.value == null) {
            val restart = android.content.Intent(intent).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                    android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(restart)
            finish()
        }
    }

    /** Home/recents during a video call shrinks it to PiP instead of leaving. */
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
        // Detach the renderers before releasing them so a renderer is never
        // released while still attached to the dying window (the old
        // freeze/crash on hangup).
        remoteRenderer?.let { (it.parent as? ViewGroup)?.removeView(it) }
        localRenderer?.let { (it.parent as? ViewGroup)?.removeView(it) }
        engineState.value?.release()
        engineState.value = null
        callView = null
        remoteRenderer = null
        localRenderer = null
        super.onDestroy()
    }

    private fun readIntent(intent: android.content.Intent) {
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

    /** If the other side cancels/declines before we answer, close this UI. */
    private fun watchRemoteEnd() {
        if (!incoming) return
        callStateListener = FirebaseFirestore.getInstance()
            .collection("calls").document(callId)
            .addSnapshotListener { snapshot, _ ->
                val state = snapshot?.getString("state").orEmpty()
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

    /**
     * Single exit path for End / Decline / permission-denied / remote-end /
     * engine failure. Guarded so double taps and racing listeners can only
     * end (and log) the call once.
     */
    private fun finishCall() {
        if (!ending.compareAndSet(false, true)) return
        Channels.cancelCall(this, callId)
        val durationSec = if (connectedAt > 0) {
            ((System.currentTimeMillis() - connectedAt) / 1000).coerceAtLeast(0)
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
        } else if (incoming) {
            runCatching {
                FirebaseFirestore.getInstance().collection("calls").document(callId)
                    .set(
                        mapOf("state" to "declined", "endedAt" to System.currentTimeMillis()),
                        SetOptions.merge(),
                    )
            }
        }
        finish()
    }

    /** Updates the chat call-log entry (and thread preview) exactly once. */
    private fun writeCallLog(state: String, text: String, durationSec: Long) {
        if (threadId.isBlank()) return
        if (!logWritten.compareAndSet(false, true)) return
        val now = System.currentTimeMillis()
        val myUid = studi.sessions.read()?.uid.orEmpty()
        lifecycleScope.launch {
            runCatching {
                val db = FirebaseFirestore.getInstance()
                val thread = db.collection("threads").document(threadId)
                // The receiving side may not know the message id (it arrives
                // via push); find the entry the caller wrote by callId.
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
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (video) needed.add(Manifest.permission.CAMERA)
        val missing = needed.filter {
            checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) startEngine() else permissionLauncher.launch(missing.toTypedArray())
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
                onStatus = { status ->
                    runOnUiThread {
                        statusState.value = status
                        if (status == "Connected" && connectedAt == 0L) {
                            connectedAt = System.currentTimeMillis()
                            // The call was answered: mark it on the call doc.
                            runCatching {
                                FirebaseFirestore.getInstance().collection("calls").document(callId)
                                    .set(mapOf("state" to "answered", "answeredAt" to connectedAt), SetOptions.merge())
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
            // Renderer init on main (views live there); factory/codec/camera
            // startup off-main so the call UI never sticks on open.
            withContext(Dispatchers.Main) { engine.initRenderersOnMain() }
            withContext(Dispatchers.IO) { engine.start() }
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
        ): android.content.Intent {
            val intent = android.content.Intent(context, CallActivity::class.java)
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
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            return intent
        }
    }
}

/** Wake-word parse: "Sallie \<request\>" (optional hey/okay before). Normal talk never triggers. */
private fun sallieWakeRequestAndroid(text: String): String {
    val t = text.trim()
    val m = Regex("""\bsallie\b""", RegexOption.IGNORE_CASE).find(t) ?: return ""
    val filler = setOf("hey", "ok", "okay", "yo", "please", "and", "um", "uh")
    val before = t.substring(0, m.range.first).lowercase().replace(Regex("[^a-z ]"), " ").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (before.size > 2 || before.any { it !in filler }) return ""
    val rest = t.substring(m.range.last + 1).trimStart(' ', ',', ':', ';', '.', '-').replace(Regex("(?i)^ai\\b[\\s,:;-]*"), "").trim()
    return if (rest.length > 2) rest else ""
}

private val SALLIE_BRAND_RE = Regex(
    """\b(oswaal|xkiro|gemini|chatgpt|openai|deepseek|claude|anthropic|qwen|grok|perplexity|mistral)(\s*(ai|books))?\b""",
    RegexOption.IGNORE_CASE,
)

@Composable
private fun CallSurface(
    peerName: String,
    video: Boolean,
    incoming: Boolean,
    initialAccepted: Boolean,
    statusText: String,
    engineState: MutableState<CallEngine?>,
    callView: () -> FrameLayout,
    onAccept: () -> Unit,
    onEnd: () -> Unit,
) {
    val colors = Studio.colors
    var accepted by remember { mutableStateOf(initialAccepted) }
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(video) }
    var videoOn by remember { mutableStateOf(true) }
    var seconds by remember { mutableStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }

    val engine = engineState.value
    val connected = statusText == "Connected"

    /* ---------- Sallie voice in this call (wake word, opt-in toggle) ---------- */
    val context = LocalContext.current
    val container = remember { context.studi }
    val scope = rememberCoroutineScope()
    var sallieOn by remember { mutableStateOf(false) }
    var sallieCaption by remember { mutableStateOf("") }
    val sallieSpeaking = remember { mutableStateOf(false) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var recog by remember { mutableStateOf<SpeechRecognizer?>(null) }

    var startSallieListening: () -> Unit = {}

    fun restartSallieSoon() {
        Handler(Looper.getMainLooper()).postDelayed({ if (sallieOn && !sallieSpeaking.value) startSallieListening() }, 400)
    }

    fun speakSallieText(text: String) {
        sallieCaption = text
        val ttsEngine = tts
        if (ttsEngine == null || !ttsReady) {
            sallieSpeaking.value = false
            restartSallieSoon()
            return
        }
        runCatching { recog?.cancel() }
        ttsEngine.speak(text.replace(Regex("[*#`_>|]"), ""), TextToSpeech.QUEUE_FLUSH, null, "sallie-call")
    }

    fun askSallieVoice(request: String) {
        if (sallieSpeaking.value) return
        sallieSpeaking.value = true
        runCatching { recog?.cancel() }
        scope.launch {
            runCatching {
                val r = container.api.aiStudio(action = "talker", title = "Call Sallie", text = request)
                val reply = r.optString("reply").trim()
                require(reply.isNotBlank()) { "empty" }
                reply.replace(SALLIE_BRAND_RE, "Sallie")
            }.onSuccess { reply ->
                engineState.value?.sendSallieSay(reply)
                speakSallieText(reply)
            }.onFailure {
                sallieSpeaking.value = false
                sallieCaption = "Sallie could not answer. Try again."
                restartSallieSoon()
            }
        }
    }

    startSallieListening = {
      if (sallieOn && !sallieSpeaking.value && SpeechRecognizer.isRecognitionAvailable(context)) {
        val rec = recog ?: SpeechRecognizer.createSpeechRecognizer(context).also { created ->
            created.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onError(error: Int) { restartSallieSoon() }
                override fun onResults(results: Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    val req = sallieWakeRequestAndroid(text)
                    if (req.isNotBlank()) askSallieVoice(req) else restartSallieSoon()
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recog = created
        }
        val recogIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        runCatching { rec.startListening(recogIntent) }.onFailure { restartSallieSoon() }
      }
    }

    DisposableEffect(Unit) {
        val ttsEngine = TextToSpeech(context) { st ->
            ttsReady = st == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = java.util.Locale.getDefault()
        }
        ttsEngine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                Handler(Looper.getMainLooper()).post {
                    sallieSpeaking.value = false
                    if (sallieOn) startSallieListening()
                }
            }
            @Deprecated("deprecated")
            override fun onError(utteranceId: String?) {
                Handler(Looper.getMainLooper()).post {
                    sallieSpeaking.value = false
                    if (sallieOn) startSallieListening()
                }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                Handler(Looper.getMainLooper()).post {
                    sallieSpeaking.value = false
                    if (sallieOn) startSallieListening()
                }
            }
        })
        tts = ttsEngine
        onDispose {
            ttsEngine.stop()
            ttsEngine.shutdown()
            runCatching { recog?.destroy() }
            recog = null
        }
    }

    LaunchedEffect(engine, sallieOn, accepted, connected) {
        if (sallieOn && accepted && engine != null && connected) startSallieListening()
    }
    LaunchedEffect(engine) {
        engine?.onSallieSay = { txt ->
            if (sallieOn && !sallieSpeaking.value) {
                sallieSpeaking.value = true
                speakSallieText(txt.replace(SALLIE_BRAND_RE, "Sallie"))
            }
        }
    }

    LaunchedEffect(engine) {
        if (engine != null && video) {
            speaker = true
            engine.setSpeaker(true)
        }
    }

    LaunchedEffect(accepted, engine, connected) {
        if (!accepted || engine == null || !connected) return@LaunchedEffect
        while (true) {
            delay(1000)
            seconds += 1
        }
    }

    val onVideo = video && accepted && engine != null
    val headerInk = if (onVideo) Color.White else colors.ink
    val headerMuted = if (onVideo) Color.White.copy(alpha = 0.85f) else colors.muted
    val showChrome = !onVideo || controlsVisible

    // Chrome (header + controls) auto-hides over video; tap the video to
    // bring it back — like every practical calling app.
    LaunchedEffect(onVideo, controlsVisible) {
        if (onVideo && controlsVisible) {
            delay(4_000)
            controlsVisible = false
        }
    }

    Box(Modifier.fillMaxSize().background(colors.background)) {
        if (video && accepted && engine != null) {
            AndroidView(
                factory = { callView() },
                modifier = Modifier.fillMaxSize(),
            )
            // Tap-to-toggle chrome layer. Solid translucent bars (in the
            // header/controls containers below) replace the old gradient
            // scrims — hard-edged bars read better over live video.
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { controlsVisible = !controlsVisible },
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
            if (showChrome) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(28.dp))
                        .background(if (onVideo) Color.Black.copy(alpha = 0.6f) else androidx.compose.ui.graphics.Color.Transparent)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when {
                                incoming && !accepted -> "Incoming ${if (video) "video" else "voice"} call"
                                else -> if (video) "Video call" else "Voice call"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = headerMuted,
                        )
                        Spacer(Modifier.height(Spacing.x1))
                        Text(
                            peerName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = headerInk,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            if (accepted && engine != null && connected) format(seconds)
                            else statusText.ifBlank { if (incoming) "Incoming call" else "Calling…" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = headerMuted,
                            textAlign = TextAlign.Center,
                        )
                        if (incoming && !accepted) {
                            Text(
                                "Tap Accept to answer with ${if (video) "video" else "voice"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = headerMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            if (!video || !accepted || engine == null) {
                // Pulse only exists while the avatar is on screen (was an
                // infinite animation running behind the video for the
                // whole call).
                val pulse = rememberInfiniteTransition(label = "call")
                val ring by pulse.animateFloat(
                    initialValue = 0.96f,
                    targetValue = 1.06f,
                    animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
                    label = "ring",
                )
                Spacer(Modifier.height(Spacing.x8))
                Box(Modifier.size(196.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(196.dp)
                            .border(2.dp, colors.ink.copy(alpha = 0.22f), CircleShape),
                    )
                    Box(
                        Modifier
                            .size(176.dp)
                            .border(2.dp, colors.ink.copy(alpha = 0.35f), CircleShape),
                    )
                    Box(
                        Modifier
                            .size(156.dp)
                            .graphicsLayer { scaleX = ring; scaleY = ring }
                            .clip(CircleShape)
                            .background(colors.surface)
                            .border(1.dp, colors.divider, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            peerName.take(1).uppercase(),
                            style = MaterialTheme.typography.displayMedium,
                            color = colors.ink,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            if (incoming && !accepted) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconCallButton(
                        icon = Icons.Filled.CallEnd,
                        label = "Decline",
                        filled = true,
                        danger = true,
                        size = 84,
                        onClick = onEnd,
                    )
                    IconCallButton(
                        icon = Icons.Filled.Call,
                        label = "Accept",
                        filled = true,
                        accept = true,
                        size = 84,
                        onClick = {
                            accepted = true
                            onAccept()
                        },
                    )
                }
            } else if (showChrome) {
                if (sallieCaption.isNotBlank()) {
                    Text(
                        "Sallie: " + sallieCaption,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (onVideo) Color.White.copy(alpha = 0.92f) else colors.ink,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = Spacing.x2),
                    )
                }
                Text(
                    "Peer-to-peer media is encrypted end to end.",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (onVideo) Color.White.copy(alpha = 0.8f) else colors.muted,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(Spacing.x4))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(32.dp))
                        .background(if (onVideo) Color.Black.copy(alpha = 0.62f) else colors.surface)
                        .padding(horizontal = Spacing.x3, vertical = Spacing.x3),
                ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconCallButton(
                        icon = if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        label = if (muted) "Unmute" else "Mute",
                        active = muted,
                        onVideo = onVideo,
                        onClick = {
                            muted = !muted
                            engineState.value?.setMuted(muted)
                        },
                    )
                    if (video) {
                        IconCallButton(
                            icon = if (videoOn) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            label = if (videoOn) "Video off" else "Video on",
                            active = !videoOn,
                            onVideo = onVideo,
                            onClick = {
                                videoOn = !videoOn
                                engineState.value?.setVideoEnabled(videoOn)
                            },
                        )
                        IconCallButton(
                            icon = Icons.Filled.FlipCameraAndroid,
                            label = "Flip camera",
                            onClick = { engineState.value?.switchCamera() },
                        )
                    }
                    IconCallButton(
                        icon = if (speaker) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                        label = if (speaker) "Speaker on" else "Earpiece",
                        active = speaker,
                        onVideo = onVideo,
                        onClick = {
                            speaker = !speaker
                            engineState.value?.setSpeaker(speaker)
                        },
                    )
                    IconCallButton(
                        icon = Icons.Filled.AutoAwesome,
                        label = if (sallieOn) "Sallie on" else "Sallie",
                        active = sallieOn,
                        onVideo = onVideo,
                        onClick = {
                            sallieOn = !sallieOn
                            if (sallieOn) {
                                if (accepted && engineState.value != null) startSallieListening()
                            } else {
                                sallieSpeaking.value = false
                                runCatching { recog?.cancel() }
                                tts?.stop()
                            }
                        },
                    )
                    IconCallButton(
                        icon = Icons.Filled.CallEnd,
                        label = "End",
                        filled = true,
                        danger = true,
                        onVideo = onVideo,
                        onClick = onEnd,
                    )
                }
                }
            }
        }
    }
}

@Composable
private fun IconCallButton(
    icon: ImageVector,
    label: String,
    filled: Boolean = false,
    danger: Boolean = false,
    accept: Boolean = false,
    active: Boolean = false,
    onVideo: Boolean = false,
    size: Int = 76,
    onClick: () -> Unit,
) {
    val colors = Studio.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(size.dp)
                .clip(CircleShape)
                .background(
                    when {
                        danger -> Color(0xFFE53935)
                        accept -> Color(0xFF2E7D32)
                        filled -> colors.ink
                        active -> colors.ink
                        else -> colors.surface.copy(alpha = 0.85f)
                    },
                )
                .bounceClick(scaleTo = 0.92f, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = when {
                    danger || accept -> Color.White
                    filled || active -> colors.inverse
                    else -> colors.ink
                },
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(Spacing.x1))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (onVideo) Color.White.copy(alpha = 0.85f) else colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

private fun format(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}
