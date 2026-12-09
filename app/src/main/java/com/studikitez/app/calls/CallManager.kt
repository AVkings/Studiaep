package com.studikitez.app.calls

import android.content.Context
import android.media.AudioManager
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.studikitez.app.Graph
import com.studikitez.app.data.CallInvite
import com.studikitez.app.data.CallRoom
import com.studikitez.app.data.IceServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RendererCommon
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

data class CallParticipant(
  val uid: String,
  val name: String,
  val renderer: SurfaceViewRenderer? = null,
)

data class CallState(
  val status: String = "connecting",
  val participants: List<CallParticipant> = emptyList(),
  val local: SurfaceViewRenderer? = null,
  val muted: Boolean = false,
  val cameraOn: Boolean = true,
  val speaker: Boolean = true,
  val error: String? = null,
  val startedAt: Long = 0L,
)

/**
 * WebRTC calls over Firestore signalling. 1:1 and up to 4 people (mesh).
 *
 * To avoid offer glare every pair is negotiated by exactly one side: the
 * participant whose uid sorts first sends the offer, the other waits. The
 * roster (participants array) and per-peer signals live in the existing
 * `calls` collection so the website can reuse the same rooms.
 */
class CallManager(
  private val context: Context,
  private val invite: CallInvite,
  private val selfUid: String,
  private val selfName: String,
  private val video: Boolean,
) {
  private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _state = MutableStateFlow(
    CallState(
      status = if (invite.incoming) "ringing" else "connecting",
      cameraOn = video,
    )
  )
  val state: StateFlow<CallState> = _state.asStateFlow()

  private val eglBase = EglBase.create()
  private var factory: PeerConnectionFactory? = null
  private var audioSource: AudioSource? = null
  private var audioTrack: AudioTrack? = null
  private var videoSource: VideoSource? = null
  private var videoTrack: VideoTrack? = null
  private var capturer: VideoCapturer? = null
  private var helper: SurfaceTextureHelper? = null
  private var localRenderer: SurfaceViewRenderer? = null
  private var audioManager: AudioManager? = null

  private class Peer(val uid: String, val name: String) {
    var pc: PeerConnection? = null
    var renderer: SurfaceViewRenderer? = null
    var offering = false
  }

  private val peers = HashMap<String, Peer>()
  private val processed = HashSet<String>()
  private var room: CallRoom? = null
  private var roomReg: ListenerRegistration? = null
  private var signalReg: ListenerRegistration? = null
  private var ticker: Job? = null
  private var accepted = !invite.incoming
  private var started = false
  private var closed = false
  private var iceServers: List<IceServer> = emptyList()

  fun start() {
    if (started || closed) return
    started = true
    initFactory()
    audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    listenRoom()
    listenSignals()
    if (!invite.incoming) {
      setupMedia()
      scope.launch {
        iceServers = runCatching { Graph.api.turn() }.getOrDefault(emptyList())
        markConnected()
      }
    } else {
      loadIce()
    }
    ticker = scope.launch {
      while (!closed) {
        val status = _state.value.status
        if (status == "active" && _state.value.startedAt == 0L) {
          _state.value = _state.value.copy(startedAt = System.currentTimeMillis())
        }
        delay(1000)
      }
    }
  }

  fun accept() {
    if (closed || accepted) return
    accepted = true
    scope.launch {
      runCatching { Graph.repo.joinCall(invite.callId, selfUid, selfName) }
      setupMedia()
      _state.value = _state.value.copy(status = "active", startedAt = System.currentTimeMillis())
      syncPeers()
    }
  }

  fun decline() {
    Graph.scope.launch { Graph.repo.endCall(invite.callId) }
    close()
  }

  fun end() {
    val current = peers.keys.toList()
    Graph.scope.launch {
      runCatching {
        current.forEach { uid -> sendSignalBlocking(uid, "bye") }
        Graph.repo.endCall(invite.callId)
      }
    }
    close()
  }

  fun toggleMute() {
    val next = !_state.value.muted
    audioTrack?.setEnabled(!next)
    _state.value = _state.value.copy(muted = next)
  }

  fun toggleCamera() {
    val next = !_state.value.cameraOn
    videoTrack?.setEnabled(next)
    _state.value = _state.value.copy(cameraOn = next)
  }

  fun toggleSpeaker() {
    val next = !_state.value.speaker
    audioManager?.let { am ->
      am.isSpeakerphoneOn = next
      am.mode = AudioManager.MODE_IN_COMMUNICATION
    }
    _state.value = _state.value.copy(speaker = next)
  }

  fun switchCamera() {
    val source = videoSource ?: return
    val current = capturedFront
    val next = !current
    val enumerator: CameraEnumerator = Camera2Enumerator(context)
    val name = enumerator.deviceNames.firstOrNull {
      if (next) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
    } ?: return
    runCatching {
      capturer?.stopCapture()
      capturer?.dispose()
      val fresh = enumerator.createCapturer(name, null)
      capturer = fresh
      fresh.initialize(helper, context, source.capturerObserver)
      source.capturerObserver.onCapturerStarted(true)
      fresh.startCapture(1280, 720, 30)
      capturedFront = next
      localRenderer?.setMirror(next)
    }
  }

  fun close() {
    if (closed) return
    closed = true
    roomReg?.remove()
    signalReg?.remove()
    ticker?.cancel()
    peers.values.forEach { peer ->
      runCatching { peer.pc?.close() }
      runCatching { peer.pc?.dispose() }
      runCatching { peer.renderer?.release() }
    }
    peers.clear()
    runCatching { capturer?.stopCapture() }
    runCatching { capturer?.dispose() }
    runCatching { helper?.dispose() }
    runCatching { videoTrack?.dispose() }
    runCatching { videoSource?.dispose() }
    runCatching { audioTrack?.dispose() }
    runCatching { audioSource?.dispose() }
    runCatching { localRenderer?.release() }
    runCatching { factory?.dispose() }
    runCatching { eglBase.release() }
    runCatching { audioManager?.isSpeakerphoneOn = false }
    scope.cancel()
    _state.value = _state.value.copy(status = "ended")
  }

  // ---------------- media ----------------

  private fun initFactory() {
    if (factory != null) return
    PeerConnectionFactory.initialize(
      PeerConnectionFactory.InitializationOptions.builder(context)
        .setEnableInternalTracer(false)
        .createInitializationOptions()
    )
    val encoder = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
    val decoder = DefaultVideoDecoderFactory(eglBase.eglBaseContext)
    factory = PeerConnectionFactory.builder()
      .setVideoEncoderFactory(encoder)
      .setVideoDecoderFactory(decoder)
      .createPeerConnectionFactory()
  }

  private var capturedFront = true

  private fun setupMedia() {
    val f = factory ?: return
    if (audioTrack != null) return
    val constraints = MediaConstraints()
    audioSource = f.createAudioSource(constraints)
    audioTrack = f.createAudioTrack("audio0", audioSource).apply { setEnabled(true) }

    localRenderer = createRenderer().also { renderer ->
      renderer.setMirror(true)
      _state.value = _state.value.copy(local = renderer)
    }

    if (video) {
      val source = f.createVideoSource(false)
      videoSource = source
      videoTrack = f.createVideoTrack("video0", source).apply {
        setEnabled(true)
        addSink(localRenderer)
      }
      val enumerator: CameraEnumerator = Camera2Enumerator(context)
      val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
        ?: enumerator.deviceNames.firstOrNull()
      if (name != null) {
        val cap = enumerator.createCapturer(name, null)
        capturer = cap
        val thread = SurfaceTextureHelper.create("sk-capture", eglBase.eglBaseContext)
        helper = thread
        cap.initialize(thread, context, source.capturerObserver)
        source.capturerObserver.onCapturerStarted(true)
        cap.startCapture(1280, 720, 30)
      }
    }

    audioManager?.let { am ->
      am.mode = AudioManager.MODE_IN_COMMUNICATION
      am.isSpeakerphoneOn = _state.value.speaker
    }
  }

  private fun createRenderer(): SurfaceViewRenderer =
    SurfaceViewRenderer(context).apply {
      init(eglBase.eglBaseContext, null)
      setEnableHardwareScaler(true)
      setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
    }

  // ---------------- room / roster ----------------

  private fun listenRoom() {
    roomReg = db.collection("calls").document(invite.callId).addSnapshotListener { snap, _ ->
      if (snap == null || !snap.exists() || closed) return@addSnapshotListener
      val participants = (snap.get("participants") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
      val rawNames = snap.get("names") as? Map<*, *> ?: emptyMap<Any, Any>()
      val r = CallRoom(
        callId = snap.id,
        from = (snap.get("from") as? String).orEmpty(),
        video = snap.get("video") as? Boolean ?: false,
        status = (snap.get("status") as? String).orEmpty(),
        participants = participants,
        names = rawNames.entries.associate { (k, v) -> k.toString() to v.toString() },
      )
      room = r
      if (r.status == "ended") {
        _state.value = _state.value.copy(status = "ended")
        close()
        return@addSnapshotListener
      }
      if (accepted) {
        if (_state.value.status != "active" && r.status == "active") {
          _state.value = _state.value.copy(status = "active")
        }
        syncPeers()
      }
    }
  }

  private suspend fun markConnected() {
    runCatching { Graph.repo.joinCall(invite.callId, selfUid, selfName, activate = false) }
    _state.value = _state.value.copy(status = "ringing")
  }

  private fun syncPeers() {
    val r = room ?: return
    val others = r.participants.filter { it.isNotBlank() && it != selfUid }
    val removed = peers.keys - others.toSet()
    removed.forEach { uid ->
      val peer = peers.remove(uid) ?: return@forEach
      runCatching { peer.pc?.close() }
      runCatching { peer.pc?.dispose() }
      runCatching { peer.renderer?.release() }
    }
    val entries = others.map { uid ->
      CallParticipant(uid, r.names[uid] ?: "Learner", peers[uid]?.renderer)
    }
    _state.value = _state.value.copy(participants = entries)
    others.forEach { uid -> ensurePeer(uid, r.names[uid] ?: "Learner") }
  }

  private fun ensurePeer(uid: String, name: String): Peer {
    peers[uid]?.let { return it }
    val f = factory ?: initFactory().let { factory!! }
    val peer = Peer(uid, name)
    peer.renderer = if (video) createRenderer() else null
    val ice = buildIceServers()
    val config = PeerConnection.RTCConfiguration(ice).apply {
      sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
      bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
      iceTransportsType = PeerConnection.IceTransportsType.ALL
    }
    val pc = f.createPeerConnection(config, peerObserver(peer))
    peer.pc = pc
    audioTrack?.let { runCatching { pc?.addTrack(it, listOf("sk-stream")) } }
    videoTrack?.let { runCatching { pc?.addTrack(it, listOf("sk-stream")) } }
    peers[uid] = peer
    if (accepted) {
      _state.value = _state.value.copy(
        participants = _state.value.participants.map {
          if (it.uid == uid) it.copy(renderer = peer.renderer) else it
        } + if (_state.value.participants.none { it.uid == uid }) {
          listOf(CallParticipant(uid, name, peer.renderer))
        } else emptyList()
      )
      // The smaller uid offers. This keeps exactly one offer per pair.
      if (selfUid < uid) offer(peer)
    }
    return peer
  }

  private fun buildIceServers(): List<PeerConnection.IceServer> {
    val list = iceServers.ifEmpty {
      listOf(IceServer(listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302")))
    }
    return list.map { server ->
      val builder = PeerConnection.IceServer.builder(server.urls)
      if (server.username.isNotBlank()) builder.setUsername(server.username)
      if (server.credential.isNotBlank()) builder.setPassword(server.credential)
      builder.createIceServer()
    }
  }

  fun loadIce() {
    scope.launch {
      iceServers = runCatching { Graph.api.turn() }.getOrDefault(emptyList())
    }
  }

  private fun offer(peer: Peer) {
    if (peer.offering) return
    val pc = peer.pc ?: return
    peer.offering = true
    pc.createOffer(object : SdpObserver {
      override fun onCreateSuccess(desc: SessionDescription?) {
        if (desc == null) return
        pc.setLocalDescription(object : SdpObserver {
          override fun onSetSuccess() {
            sendSignal(peer.uid, "offer", desc.description, null)
          }
          override fun onSetFailure(error: String?) { fail(error) }
          override fun onCreateSuccess(desc: SessionDescription?) {}
          override fun onCreateFailure(error: String?) {}
        }, desc)
      }
      override fun onSetSuccess() {}
      override fun onCreateFailure(error: String?) { fail(error) }
      override fun onSetFailure(error: String?) { fail(error) }
    }, MediaConstraints())
  }

  private fun peerObserver(peer: Peer): PeerConnection.Observer = object : PeerConnection.Observer {
    override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}
    override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
      if (newState == PeerConnection.IceConnectionState.FAILED) {
        _state.value = _state.value.copy(error = "Connection dropped. Try calling again.")
      }
    }
    override fun onIceConnectionReceivingChange(receiving: Boolean) {}
    override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}
    override fun onIceCandidate(candidate: IceCandidate?) {
      if (candidate == null) return
      sendSignal(peer.uid, "candidate", null, candidate)
    }
    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
    override fun onAddStream(stream: MediaStream?) {
      stream?.videoTracks?.firstOrNull()?.addSink(peer.renderer)
    }
    override fun onRemoveStream(stream: MediaStream?) {}
    override fun onDataChannel(channel: org.webrtc.DataChannel?) {}
    override fun onRenegotiationNeeded() {}
    override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
      val track = receiver?.track()
      if (track is VideoTrack) track.addSink(peer.renderer)
    }
    override fun onTrack(transceiver: RtpTransceiver?) {
      if (transceiver?.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO) {
        val track = transceiver.receiver?.track()
        if (track is VideoTrack) track.addSink(peer.renderer)
      }
    }
  }

  // ---------------- signalling ----------------

  private fun listenSignals() {
    signalReg = db.collection("calls").document(invite.callId).collection("signals")
      .whereEqualTo("to", selfUid)
      .addSnapshotListener { snap, _ ->
        if (snap == null || closed) return@addSnapshotListener
        snap.documents.forEach { doc ->
          if (!processed.add(doc.id)) return@forEach
          val from = (doc.get("from") as? String).orEmpty()
          val type = (doc.get("type") as? String).orEmpty()
          if (from.isBlank() || from == selfUid) return@forEach
          val peer = peers[from] ?: ensurePeer(from, room?.names?.get(from) ?: "Learner")
          when (type) {
            "offer" -> {
              val sdp = (doc.get("sdp") as? String).orEmpty()
              if (sdp.isNotBlank()) answer(peer, sdp)
            }
            "answer" -> {
              val sdp = (doc.get("sdp") as? String).orEmpty()
              if (sdp.isNotBlank()) {
                val desc = SessionDescription(SessionDescription.Type.ANSWER, sdp)
                peer.pc?.setRemoteDescription(simpleObserver(), desc)
              }
            }
            "candidate" -> {
              val sdp = (doc.get("sdp") as? String).orEmpty()
              val mid = (doc.get("mid") as? String).orEmpty().ifBlank { null }
              val index = (doc.get("index") as? Number)?.toInt() ?: 0
              if (sdp.isNotBlank()) peer.pc?.addIceCandidate(IceCandidate(mid, index, sdp))
            }
            "bye" -> {
              peers.remove(from)?.let { p ->
                runCatching { p.pc?.close() }
                runCatching { p.pc?.dispose() }
                runCatching { p.renderer?.release() }
                _state.value = _state.value.copy(participants = _state.value.participants.filter { it.uid != from })
              }
            }
          }
        }
      }
  }

  private fun answer(peer: Peer, sdp: String) {
    val pc = peer.pc ?: return
    val desc = SessionDescription(SessionDescription.Type.OFFER, sdp)
    pc.setRemoteDescription(object : SdpObserver {
      override fun onSetSuccess() {
        pc.createAnswer(object : SdpObserver {
          override fun onCreateSuccess(answer: SessionDescription?) {
            if (answer == null) return
            pc.setLocalDescription(object : SdpObserver {
              override fun onSetSuccess() { sendSignal(peer.uid, "answer", answer.description, null) }
              override fun onSetFailure(error: String?) { fail(error) }
              override fun onCreateSuccess(desc: SessionDescription?) {}
              override fun onCreateFailure(error: String?) {}
            }, answer)
          }
          override fun onSetSuccess() {}
          override fun onCreateFailure(error: String?) { fail(error) }
          override fun onSetFailure(error: String?) { fail(error) }
        }, MediaConstraints())
      }
      override fun onSetFailure(error: String?) { fail(error) }
      override fun onCreateSuccess(desc: SessionDescription?) {}
      override fun onCreateFailure(error: String?) {}
    }, desc)
  }

  private fun simpleObserver(): SdpObserver = object : SdpObserver {
    override fun onCreateSuccess(desc: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String?) {}
    override fun onSetFailure(error: String?) {}
  }

  private fun sendSignal(to: String, type: String, sdp: String?, candidate: IceCandidate?) {
    if (closed) return
    val doc = HashMap<String, Any>()
    doc["from"] = selfUid
    doc["to"] = to
    doc["type"] = type
    doc["at"] = System.currentTimeMillis()
    if (sdp != null) doc["sdp"] = sdp
    if (candidate != null) {
      doc["sdp"] = candidate.sdp
      doc["mid"] = candidate.sdpMid.orEmpty()
      doc["index"] = candidate.sdpMLineIndex
    }
    runCatching {
      db.collection("calls").document(invite.callId).collection("signals").add(doc)
    }
  }

  private suspend fun sendSignalBlocking(to: String, type: String) {
    runCatching {
      db.collection("calls").document(invite.callId).collection("signals")
        .add(mapOf("from" to selfUid, "to" to to, "type" to type, "at" to System.currentTimeMillis()))
        .await()
    }
  }

  private fun fail(message: String?) {
    _state.value = _state.value.copy(error = message ?: "Call negotiation failed")
  }

  // Wait until the callee accepts before offering, so the mic/camera indicator
  // never appears while the phone is only ringing.
  private fun accepted(): Boolean = accepted
}
