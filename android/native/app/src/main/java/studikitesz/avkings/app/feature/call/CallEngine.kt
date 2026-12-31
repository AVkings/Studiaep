package studikitesz.avkings.app.feature.call

import android.content.Context
import android.media.AudioManager
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One call room with one peer connection per other member.
 *
 * Signalling uses the Firestore layout the rules already allow:
 *   calls/{callId}                  -> from, to, toUids, video, state
 *   calls/{callId}/signals/{id}     -> type, payload, from, to, at
 *
 * A 1:1 call has one peer. A group call passes every member in [peers], so the
 * caller opens one connection per member and the same room carries all of them.
 */
class CallEngine(
    private val context: Context,
    private val callId: String,
    private val myUid: String,
    private val video: Boolean,
    private val isCaller: Boolean,
    private val peers: List<String>,
    private val iceServers: List<PeerConnection.IceServer>,
    private val onStatus: (String) -> Unit,
    private val onEnded: () -> Unit,
) {

    private val db = FirebaseFirestore.getInstance()
    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private val connections = mutableMapOf<String, PeerConnection>()
    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private var capturer: VideoCapturer? = null
    private var textureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var audioSource: AudioSource? = null
    private var videoTrack: VideoTrack? = null
    private var audioTrack: AudioTrack? = null
    private var audioManager: AudioManager? = null

    /** Sallie answered a voice question in this call (set by the UI layer). */
    var onSallieSay: ((String) -> Unit)? = null

    private var signalListener: ListenerRegistration? = null
    private var stateListener: ListenerRegistration? = null
    private var presenceTimer: Timer? = null
    private val seenSignals = mutableSetOf<String>()
    private val pendingCandidates = mutableMapOf<String, MutableList<IceCandidate>>()
    private val remoteDescriptionSet = mutableSetOf<String>()
    private val closed = AtomicBoolean(false)
    /** Guards teardown: release() used to run 2-3x per hangup (hangUp(), the
     *  Firestore state listener and Activity.onDestroy) and disposing WebRTC
     *  objects twice crashed the process natively on the second call. */
    private val released = AtomicBoolean(false)
    private val releaseLock = Any()

    private fun peerObserver(peer: String): PeerConnection.Observer = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit

        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
            when (state) {
                PeerConnection.IceConnectionState.CONNECTED -> onStatus("Connected")
                PeerConnection.IceConnectionState.CHECKING -> onStatus("Connecting…")
                PeerConnection.IceConnectionState.FAILED -> onStatus("Connection failed")
                PeerConnection.IceConnectionState.DISCONNECTED -> onStatus("Reconnecting…")
                else -> Unit
            }
        }

        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit

        override fun onIceCandidate(candidate: IceCandidate?) {
            if (candidate != null) sendSignal("candidate", candidate.sdp, peer)
        }

        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit

        override fun onAddStream(stream: MediaStream?) = Unit
        override fun onRemoveStream(stream: MediaStream?) = Unit
        override fun onDataChannel(channel: DataChannel?) = Unit
        override fun onRenegotiationNeeded() = Unit

        override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
            val track = receiver?.track() ?: return
            if (track is VideoTrack) {
                track.addSink(remoteRenderer)
                onStatus("Connected")
            }
        }
    }

    fun attachRenderers(local: SurfaceViewRenderer?, remote: SurfaceViewRenderer?) {
        localRenderer = local
        remoteRenderer = remote
    }

    @Volatile private var renderersReady = false

    /**
     * Renderer/EGL setup — must run on the main thread (the views live
     * there). Everything else in start() (factories, codec queries, camera)
     * runs on a background thread; doing it on main froze the call UI for
     * seconds on open.
     */
    fun initRenderersOnMain() {
        if (renderersReady || closed.get()) return
        val egl = EglBase.create()
        eglBase = egl
        localRenderer?.init(egl.eglBaseContext, null)
        localRenderer?.setMirror(true)
        localRenderer?.setEnableHardwareScaler(true)
        remoteRenderer?.init(egl.eglBaseContext, null)
        remoteRenderer?.setEnableHardwareScaler(true)
        renderersReady = true
    }

    fun start() {
        if (closed.get()) return
        try {
            // Native WebRTC must be initialised once per process. The
            // holder is idempotent; calling it here covers service-started
            // calls too.
            PeerConnectionFactoryHolder.init(context)
            if (!renderersReady) initRenderersOnMain()
            val eglContext = eglBase?.eglBaseContext ?: return
            val peerFactory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(
                    DefaultVideoEncoderFactory(eglContext, true, true)
                )
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglContext))
                .createPeerConnectionFactory()
            if (peerFactory == null) {
                onStatus("Call failed: could not create WebRTC factory")
                return
            }
            factory = peerFactory

            audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION

            val source = peerFactory.createAudioSource(MediaConstraints())
            audioSource = source
            val aTrack = peerFactory.createAudioTrack("audio0", source)
            audioTrack = aTrack

            if (video) {
                setupCamera(peerFactory, eglContext)
            }

            listenForSignals()
            listenForHangup()

            if (isCaller) {
                onStatus("Ringing…")
                peers.forEach { peer -> connect(peer, offer = true) }
            } else {
                onStatus("Answering…")
                // Tell the caller (web or Android) that this phone picked up.
                sendSignal("join", "", "")
            }
            startPresence()
        } catch (t: Throwable) {
            Log.w(TAG, "Call start failed", t)
            onStatus("Call failed: ${t.message ?: "unknown error"}")
        }
    }

    /** Sets up the camera defensively — a missing or unusable camera must
     *  never crash a voice call. */
    private fun setupCamera(peerFactory: PeerConnectionFactory, eglContext: org.webrtc.EglBase.Context) {
        try {
            val enumerator = Camera2Enumerator(context)
            val name = enumerator.deviceNames.firstOrNull {
                runCatching { enumerator.isFrontFacing(it) }.getOrDefault(false)
            } ?: enumerator.deviceNames.firstOrNull()
            val camera = name?.let { runCatching { enumerator.createCapturer(it, null) }.getOrNull() }
            if (camera != null) {
                val vSource = peerFactory.createVideoSource(false)
                videoSource = vSource
                val helper = SurfaceTextureHelper.create("CallCapture", eglContext)
                textureHelper = helper
                camera.initialize(helper, context, vSource.capturerObserver)
                camera.startCapture(1280, 720, 30)
                capturer = camera
                val track = peerFactory.createVideoTrack("video0", vSource)
                videoTrack = track
                track.addSink(localRenderer)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Camera setup failed (continuing audio-only)", t)
        }
    }

    private fun connect(peer: String, offer: Boolean): PeerConnection? {
        if (peer.isBlank()) return null
        connections[peer]?.let { return it }
        val peerFactory = factory ?: return null
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val connection = peerFactory.createPeerConnection(config, peerObserver(peer)) ?: return null
        connections[peer] = connection
        audioTrack?.let { connection.addTrack(it) }
        videoTrack?.let { connection.addTrack(it) }
        if (offer) createOffer(peer)
        return connection
    }

    fun setMuted(muted: Boolean) {
        audioTrack?.setEnabled(!muted)
    }

    fun setSpeaker(on: Boolean) {
        audioManager?.isSpeakerphoneOn = on
    }

    fun setVideoEnabled(enabled: Boolean) {
        videoTrack?.setEnabled(enabled)
    }

    fun switchCamera() {
        runCatching {
            (capturer as? CameraVideoCapturer)?.switchCamera(null)
        }
    }

    fun hangUp() {
        if (!closed.compareAndSet(false, true)) return
        runCatching {
            // merge: a plain set() would wipe from/to/toUids/createdAt.
            db.collection("calls").document(callId)
                .set(
                    mapOf("state" to "ended", "endedAt" to System.currentTimeMillis()),
                    com.google.firebase.firestore.SetOptions.merge(),
                )
        }
        release()
    }

    /**
     * Idempotent, thread-safe teardown. Safe to call from the hangup button,
     * the Firestore listener and Activity.onDestroy — only the first wins.
     * Listeners are removed first so no signalling callback can touch a
     * half-disposed peer connection, and video sinks are detached before the
     * tracks/renderers they point at are disposed.
     */
    fun release() {
        if (!released.compareAndSet(false, true)) return
        closed.set(true)
        synchronized(releaseLock) {
            runCatching { presenceTimer?.cancel() }
            presenceTimer = null
            runCatching { signalListener?.remove() }
            runCatching { stateListener?.remove() }
            signalListener = null
            stateListener = null
            runCatching { capturer?.stopCapture() }
            runCatching { capturer?.dispose() }
            connections.values.forEach { connection ->
                runCatching { connection.close() }
                runCatching { connection.dispose() }
            }
            connections.clear()
            runCatching { videoTrack?.removeSink(localRenderer) }
            runCatching { videoTrack?.removeSink(remoteRenderer) }
            runCatching { remoteRenderer?.let { videoTrack?.removeSink(it) } }
            runCatching { textureHelper?.dispose() }
            runCatching { videoTrack?.dispose() }
            runCatching { audioTrack?.dispose() }
            runCatching { videoSource?.dispose() }
            runCatching { audioSource?.dispose() }
            runCatching { localRenderer?.release() }
            runCatching { remoteRenderer?.release() }
            // Never dispose the native factory during a call teardown: it was
            // the cause of process crashes on hang-up/second call. The next
            // call creates its own factory; the old one is reclaimed on exit.
            factory = null
            runCatching { eglBase?.release() }
            factory = null
            eglBase = null
            renderersReady = false
            capturer = null
            textureHelper = null
            videoTrack = null
            audioTrack = null
            videoSource = null
            audioSource = null
            pendingCandidates.clear()
            remoteDescriptionSet.clear()
            runCatching { audioManager?.mode = AudioManager.MODE_NORMAL }
        }
    }

    // ---------------------------------------------------------- signalling

    private fun signals() = db.collection("calls").document(callId).collection("signals")

    /** Broadcast Sallie's spoken answer so every participant hears + reads it. */
    fun sendSallieSay(text: String) {
        if (text.isNotBlank()) sendSignal("sallie-say", text.take(600), "")
    }

    /**
     * Presence heartbeat. The web client drops peers that are silent for ~26 s,
     * so a phone in the call must keep saying "I am still here". This is also
     * what makes the browser accept an offer from the phone and the other way.
     */
    private fun startPresence() {
        presenceTimer?.cancel()
        val timer = Timer("call-presence", true)
        presenceTimer = timer
        timer.scheduleAtFixedRate(object : TimerTask() {
            override fun run() {
                if (closed.get()) return
                sendSignal(
                    "presence",
                    "",
                    "",
                    mapOf("video" to video, "muted" to false, "camOff" to !video),
                )
            }
        }, 0, 2000)
    }

    private fun sendSignal(type: String, payload: String, to: String, extra: Map<String, Any>? = null) {
        if (closed.get()) return
        val doc = mutableMapOf<String, Any>(
            "type" to type,
            "kind" to type,
            "payload" to payload,
            "from" to myUid,
            "to" to to,
            "at" to System.currentTimeMillis(),
        )
        if (extra != null) doc["data"] = extra
        runCatching { signals().add(doc) }
    }

    /** Caller side: the other side is ready (or asks for a new offer). */
    private fun onPeerReady(peer: String, type: String) {
        if (!isCaller || peer.isBlank()) return
        val existing = connections[peer]
        if (existing == null) {
            connect(peer, offer = true)
        } else if (type == "need-offer") {
            createOffer(peer)
        }
    }

    private fun listenForSignals() {
        signalListener = signals().orderBy("at", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onStatus("Signalling error")
                    return@addSnapshotListener
                }
                snapshot?.documents?.forEach { doc ->
                    if (!seenSignals.add(doc.id)) return@forEach
                    val from = doc.getString("from").orEmpty()
                    if (from == myUid) return@forEach
                    val to = doc.getString("to").orEmpty()
                    if (to.isNotBlank() && to != myUid) return@forEach
                    val type = doc.getString("type").orEmpty().ifBlank { doc.getString("kind").orEmpty() }
                    var payload = doc.getString("payload").orEmpty()
                    if (payload.isBlank()) {
                        val data = doc.get("data")
                        if (data is Map<*, *>) payload = data["text"]?.toString().orEmpty()
                    }
                    if (from.isBlank()) return@forEach
                    when (type) {
                        "offer" -> acceptOffer(from, payload)
                        "answer" -> applyRemote(from, payload)
                        "candidate" -> addRemoteCandidate(from, payload)
                        "join", "presence", "need-offer" -> onPeerReady(from, type)
                        "sallie-say" -> if (payload.isNotBlank()) onSallieSay?.invoke(payload)
                        "bye", "hangup" -> {
                            if (closed.compareAndSet(false, true)) {
                                release()
                                onEnded()
                            }
                        }
                    }
                }
            }
    }

    private fun listenForHangup() {
        stateListener = db.collection("calls").document(callId)
            .addSnapshotListener { snapshot, _ ->
                val state = snapshot?.getString("state").orEmpty()
                if ((state == "ended" || state == "declined") && closed.compareAndSet(false, true)) {
                    release()
                    onEnded()
                }
            }
    }

    private fun createOffer(peer: String) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", video.toString()))
        }
        connections[peer]?.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null) return
                connections[peer]?.setLocalDescription(SimpleSdpObserver(), sdp)
                sendSignal("offer", sdp.description, peer)
            }
        }, constraints)
    }

    private fun acceptOffer(peer: String, payload: String) {
        val connection = connect(peer, offer = false) ?: return
        val offer = SessionDescription(SessionDescription.Type.OFFER, payload)
        connection.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteDescriptionSet.add(peer)
                flushCandidates(peer)
                connection.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(sdp: SessionDescription?) {
                        if (sdp == null) return
                        connection.setLocalDescription(SimpleSdpObserver(), sdp)
                        sendSignal("answer", sdp.description, peer)
                    }
                }, MediaConstraints())
            }
        }, offer)
    }

    private fun applyRemote(peer: String, payload: String) {
        val connection = connections[peer] ?: return
        val answer = SessionDescription(SessionDescription.Type.ANSWER, payload)
        connection.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteDescriptionSet.add(peer)
                flushCandidates(peer)
                onStatus("Connected")
            }
        }, answer)
    }

    private fun addRemoteCandidate(peer: String, payload: String) {
        val candidate = IceCandidate("0", 0, payload)
        if (remoteDescriptionSet.contains(peer)) {
            connections[peer]?.addIceCandidate(candidate)
        } else {
            pendingCandidates.getOrPut(peer) { mutableListOf() }.add(candidate)
        }
    }

    private fun flushCandidates(peer: String) {
        pendingCandidates[peer]?.forEach { connections[peer]?.addIceCandidate(it) }
        pendingCandidates[peer]?.clear()
    }

    private companion object {
        const val TAG = "CallEngine"
    }
}

/** SdpObserver with empty defaults, so call sites stay short. */
open class SimpleSdpObserver : SdpObserver {
    override fun onCreateSuccess(sdp: SessionDescription?) = Unit
    override fun onSetSuccess() = Unit
    override fun onCreateFailure(error: String?) = Unit
    override fun onSetFailure(error: String?) = Unit
}

/** Builds ICE servers from the /api/calls/turn payload. */
fun iceServersFrom(json: org.json.JSONObject): List<PeerConnection.IceServer> {
    val out = mutableListOf<PeerConnection.IceServer>()
    val list = json.optJSONArray("iceServers")
    if (list != null) {
        for (i in 0 until list.length()) {
            val entry = list.optJSONObject(i) ?: continue
            val urls = entry.optJSONArray("urls")
            val first = if (urls != null && urls.length() > 0) urls.optString(0) else entry.optString("url")
            if (first.isBlank()) continue
            val builder = PeerConnection.IceServer.builder(first)
            val user = entry.optString("username")
            val pass = entry.optString("credential")
            if (user.isNotBlank() && pass.isNotBlank()) builder.setUsername(user).setPassword(pass)
            out.add(builder.createIceServer())
        }
    }
    if (out.isEmpty()) {
        out.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        out.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer())
    }
    return out
}
