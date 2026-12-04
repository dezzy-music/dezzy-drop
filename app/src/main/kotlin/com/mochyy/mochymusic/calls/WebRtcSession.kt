// WebRtcSession.kt: the WebRTC side of one call (a PeerConnection with one audio track, Unified Plan), plus the
// "Test connection" probe. The SDP and the ICE lines show IP addresses: nothing in this file logs them.

package com.mochyy.mochymusic.calls

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.CandidatePairChangeEvent
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.audio.JavaAudioDeviceModule
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RTCStatsCollectorCallback
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import timber.log.Timber
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One factory for the whole app (it is heavy to build). */
internal object RtcFactory {
    @Volatile private var factory: PeerConnectionFactory? = null

    /** The OpenGL context shared by the video codecs, the camera and the screens that draw video. It lives as long as the factory. */
    val egl: EglBase by lazy { EglBase.create() }

    fun get(context: Context): PeerConnectionFactory = factory ?: synchronized(this) {
        factory ?: build(context.applicationContext).also { factory = it }
    }

    private fun build(app: Context): PeerConnectionFactory {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
        return PeerConnectionFactory.builder()
            .setAudioDeviceModule(JavaAudioDeviceModule.builder(app).createAudioDeviceModule())
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }
}

/** The name of the data channel of "Listen together in the call". */
internal const val JUNTOS_LABEL = "dezzy-juntos"

enum class CallRoute { DIRECT, RELAY }

/** What the connection looks like now. Null fields mean "not known yet". */
data class CallStats(val rttMs: Double?, val lossPercent: Double?, val route: CallRoute?)

internal fun rtcConfig(setup: IceSetup): PeerConnection.RTCConfiguration {
    val servers = buildList {
        add(PeerConnection.IceServer.builder(setup.stun).createIceServer())
        setup.turn.forEach { t ->
            add(PeerConnection.IceServer.builder(t.url).setUsername(t.username).setPassword(t.password).createIceServer())
        }
    }
    return PeerConnection.RTCConfiguration(servers).apply {
        sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        // "hide my IP": only candidates that go through the TURN server are used
        iceTransportsType = if (setup.relayOnly) PeerConnection.IceTransportsType.RELAY else PeerConnection.IceTransportsType.ALL
        continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
    }
}

/** A bare observer: the ones below only override what they need. */
internal open class BaseObserver : PeerConnection.Observer {
    override fun onSignalingChange(newState: PeerConnection.SignalingState) {}
    override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState) {}
    override fun onIceConnectionReceivingChange(receiving: Boolean) {}
    override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState) {}
    override fun onIceCandidate(candidate: IceCandidate) {}
    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
    override fun onAddStream(stream: MediaStream) {}
    override fun onRemoveStream(stream: MediaStream) {}
    override fun onDataChannel(channel: DataChannel) {}
    override fun onRenegotiationNeeded() {}
    override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {}
    override fun onSelectedCandidatePairChanged(event: CandidatePairChangeEvent) {}
}

private suspend fun PeerConnection.makeOffer(): SessionDescription = suspendCancellableCoroutine { c ->
    createOffer(sdpResult(c), MediaConstraints())
}

private suspend fun PeerConnection.makeAnswer(): SessionDescription = suspendCancellableCoroutine { c ->
    createAnswer(sdpResult(c), MediaConstraints())
}

private fun sdpResult(c: kotlin.coroutines.Continuation<SessionDescription>) = object : SdpObserver {
    override fun onCreateSuccess(description: SessionDescription) = c.resume(description)
    override fun onCreateFailure(error: String?) = c.resumeWithException(IllegalStateException("sdp create failed"))
    override fun onSetSuccess() {}
    override fun onSetFailure(error: String?) {}
}

private suspend fun PeerConnection.setLocal(d: SessionDescription) = suspendCancellableCoroutine<Unit> { c ->
    setLocalDescription(setResult(c), d)
}

private suspend fun PeerConnection.setRemote(d: SessionDescription) = suspendCancellableCoroutine<Unit> { c ->
    setRemoteDescription(setResult(c), d)
}

private fun setResult(c: kotlin.coroutines.Continuation<Unit>) = object : SdpObserver {
    override fun onCreateSuccess(description: SessionDescription) {}
    override fun onCreateFailure(error: String?) {}
    override fun onSetSuccess() = c.resume(Unit)
    override fun onSetFailure(error: String?) = c.resumeWithException(IllegalStateException("sdp set failed"))
}

class WebRtcSession(
    context: Context,
    setup: IceSetup,
    private val onLocalIce: (IceCandidateData) -> Unit,
    private val onConnected: () -> Unit,
    private val onFailed: () -> Unit,
    /** The other person's video track appeared (a track) or went away (null). */
    private val onRemoteVideo: (VideoTrack?) -> Unit = {},
    /** A text message of "Listen together in the call" came over the data channel. */
    private val onJuntosMessage: (String) -> Unit = {},
    /** The data channel of "Listen together" opened (true) or closed (false). Only Dezzy opens it. */
    private val onJuntosChannel: (Boolean) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val factory = RtcFactory.get(context)
    private val iceBuffer = SessionIceBuffer()
    private val audioSource = factory.createAudioSource(MediaConstraints())
    private val audioTrack: AudioTrack = factory.createAudioTrack("dezzy-audio", audioSource)
    @Volatile private var closed = false

    // camera: made the first time it is turned on, kept (stopped) while it is off, released in close()
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var cameraHelper: SurfaceTextureHelper? = null
    private var capturing = false
    private var cameraWanted = false
    private var cameraPaused = false
    private var hd = true

    /** True when the camera in use looks at the person (so the screen mirrors it). */
    @Volatile var frontCamera = true
        private set
    private var prevLost = 0.0
    private var prevReceived = 0.0

    // the data channel of "Listen together in the call" (made by the caller, received by the one who answers)
    private var juntosChannel: DataChannel? = null
    @Volatile private var juntosOpen = false

    private val pc: PeerConnection = factory.createPeerConnection(
        rtcConfig(setup),
        object : BaseObserver() {
            override fun onIceCandidate(candidate: IceCandidate) {
                onLocalIce(IceCandidateData(candidate.sdp, candidate.sdpMid, candidate.sdpMLineIndex))
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
                when (newState) {
                    PeerConnection.PeerConnectionState.CONNECTED -> onConnected()
                    PeerConnection.PeerConnectionState.FAILED -> onFailed()
                    else -> Unit
                }
            }

            override fun onDataChannel(channel: DataChannel) {
                attachJuntos(channel)
            }

            override fun onTrack(transceiver: RtpTransceiver) {
                (transceiver.receiver.track() as? VideoTrack)?.let { onRemoteVideo(it) }
            }

            override fun onRemoveTrack(receiver: RtpReceiver) {
                if (receiver.track() is VideoTrack) onRemoteVideo(null)
            }
        },
    ) ?: throw IllegalStateException("peer connection not created")

    init {
        pc.addTrack(audioTrack, listOf("dezzy-stream"))
    }

    /** The caller's side: the offer to send ([withVideo]: the first one of a video call, with the camera on). Also used for a 25055 offer. */
    suspend fun createOffer(withVideo: Boolean = false): String {
        if (withVideo) setCamera(true)
        // only the very first offer (the caller's) makes the data channel; later offers and the one who answers never do
        if (juntosChannel == null && pc.remoteDescription == null) {
            pc.createDataChannel(JUNTOS_LABEL, DataChannel.Init().apply { ordered = true })?.let { attachJuntos(it) }
        }
        val offer = pc.makeOffer()
        pc.setLocal(offer)
        return offer.description
    }

    /** The caller got the answer. */
    suspend fun applyAnswer(sdp: String) {
        pc.setRemote(SessionDescription(SessionDescription.Type.ANSWER, sdp))
        drainBuffer(emptyList())
    }

    /** The callee's side: reads the offer (plus what arrived while it rang) and gives the answer to send. */
    suspend fun createAnswer(offerSdp: String, early: List<IceCandidateData>, withVideo: Boolean = false): String {
        pc.setRemote(SessionDescription(SessionDescription.Type.OFFER, offerSdp))
        drainBuffer(early)
        // "answer with voice only": the video line of the offer is answered as inactive (nothing sent, nothing received)
        if (withVideo) setCamera(true) else pc.transceivers.filter { it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO }
            .forEach { it.setDirection(RtpTransceiver.RtpTransceiverDirection.INACTIVE) }
        val answer = pc.makeAnswer()
        pc.setLocal(answer)
        return answer.description
    }

    /** The other side sent a new offer in the middle of the call (25055): the answer to send. */
    suspend fun answerRenegotiation(offerSdp: String, rollback: Boolean = false): String {
        // both sides offered at once and theirs wins: my own offer is taken back first
        if (rollback) pc.setLocal(SessionDescription(SessionDescription.Type.ROLLBACK, ""))
        pc.setRemote(SessionDescription(SessionDescription.Type.OFFER, offerSdp))
        val answer = pc.makeAnswer()
        pc.setLocal(answer)
        return answer.description
    }

    private fun drainBuffer(early: List<IceCandidateData>) {
        val waiting = iceBuffer.remoteDescriptionSet()
        (early + waiting).forEach { add(it) }
    }

    /** A candidate from the other phone: applied now, or kept until the remote description is set. */
    fun addRemoteIce(candidate: IceCandidateData) {
        iceBuffer.offer(candidate)?.let { add(it) }
    }

    private fun add(c: IceCandidateData) {
        if (closed) return
        runCatching { pc.addIceCandidate(IceCandidate(c.sdpMid, c.sdpMLineIndex, c.candidate)) }
    }

    fun setMuted(muted: Boolean) {
        audioTrack.setEnabled(!muted)
    }

    // ───────────────────────────── Listen together (data channel) ─────────────────────────────

    private fun attachJuntos(channel: DataChannel) {
        if (closed || juntosChannel != null || channel.label() != JUNTOS_LABEL) return
        juntosChannel = channel
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}

            override fun onStateChange() {
                val open = channel.state() == DataChannel.State.OPEN
                juntosOpen = open
                onJuntosChannel(open)
            }

            override fun onMessage(buffer: DataChannel.Buffer) {
                val size = buffer.data.remaining()
                if (buffer.binary || size > JuntosCodec.MAX_BYTES) return
                val bytes = ByteArray(size)
                buffer.data.get(bytes)
                onJuntosMessage(String(bytes, Charsets.UTF_8))
            }
        })
        if (channel.state() == DataChannel.State.OPEN) {
            juntosOpen = true
            onJuntosChannel(true)
        }
    }

    /** Sends one message to the other phone. False when the channel is not open (or the message is too big). */
    fun sendJuntos(text: String): Boolean {
        val channel = juntosChannel ?: return false
        if (closed || !juntosOpen) return false
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size > JuntosCodec.MAX_BYTES) return false
        return runCatching { channel.send(DataChannel.Buffer(java.nio.ByteBuffer.wrap(bytes), false)) }.getOrDefault(false)
    }

    // ───────────────────────────── Camera ─────────────────────────────

    /** My own video while the camera is on, null when it is off. */
    @Synchronized
    fun localTrack(): VideoTrack? = if (cameraWanted) videoTrack else null

    private fun videoTransceiver(): RtpTransceiver? =
        pc.transceivers.firstOrNull { it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO }

    /**
     * Camera on or off. This only changes what the connection sends: a 25055 offer has to follow (the manager does it).
     * The CAMERA permission must already be granted. Returns false when there is no camera or it could not be made ready.
     */
    @Synchronized
    fun setCamera(on: Boolean): Boolean {
        if (closed) return false
        if (!on) {
            cameraWanted = false
            stopCapture()
            videoTransceiver()?.let {
                it.sender.setTrack(null, false)
                it.setDirection(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY)
            }
            return true
        }
        val track = videoTrack ?: makeCamera() ?: return false
        cameraWanted = true
        track.setEnabled(!cameraPaused)
        val transceiver = videoTransceiver()
        if (transceiver != null) {
            transceiver.sender.setTrack(track, false)
            transceiver.setDirection(RtpTransceiver.RtpTransceiverDirection.SEND_RECV)
        } else {
            pc.addTrack(track, listOf("dezzy-stream"))
        }
        if (!cameraPaused) startCapture()
        return true
    }

    /** The front camera by default (Camera2 when the phone supports it, the old Camera1 otherwise). */
    private fun makeCamera(): VideoTrack? {
        val enumerator = if (Camera2Enumerator.isSupported(appContext)) Camera2Enumerator(appContext) else Camera1Enumerator(true)
        val names = enumerator.deviceNames
        val name = names.firstOrNull { enumerator.isFrontFacing(it) } ?: names.firstOrNull() ?: return null
        val camera = runCatching { enumerator.createCapturer(name, null) }.getOrNull() ?: return null
        val helper = SurfaceTextureHelper.create("dezzy-camera", RtcFactory.egl.eglBaseContext)
        val source = factory.createVideoSource(false)
        camera.initialize(helper, appContext, source.capturerObserver)
        frontCamera = enumerator.isFrontFacing(name)
        capturer = camera
        cameraHelper = helper
        videoSource = source
        return factory.createVideoTrack("dezzy-video", source).also { videoTrack = it }
    }

    private fun startCapture() {
        val camera = capturer ?: return
        if (capturing) return
        runCatching {
            if (hd) camera.startCapture(1280, 720, 30) else camera.startCapture(640, 480, 30)
            capturing = true
        }
    }

    private fun stopCapture() {
        if (!capturing) return
        capturing = false
        runCatching { capturer?.stopCapture() }
    }

    /** Front or back camera. [done] says whether the one in use now is the front one. */
    fun switchCamera(done: (Boolean) -> Unit) {
        val camera = capturer ?: return
        if (!capturing) return
        camera.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                frontCamera = isFrontCamera
                done(isFrontCamera)
            }

            override fun onCameraSwitchError(errorDescription: String?) {}
        })
    }

    /** The app went to the background (true) or came back: the camera stops and the track goes black, the voice carries on. */
    @Synchronized
    fun setCameraPaused(paused: Boolean) {
        if (closed || cameraPaused == paused) return
        cameraPaused = paused
        if (!cameraWanted) return
        if (paused) {
            stopCapture()
            videoTrack?.setEnabled(false)
        } else {
            videoTrack?.setEnabled(true)
            startCapture()
        }
    }

    /** 720p normally, 480p when the connection is poor. */
    @Synchronized
    fun setHd(on: Boolean) {
        if (hd == on) return
        hd = on
        if (capturing) runCatching { capturer?.changeCaptureFormat(if (on) 1280 else 640, if (on) 720 else 480, 30) }
    }

    /** True when the other side answered my video line as "I do not take it" (voice only). False while unknown. */
    fun videoRefused(): Boolean {
        val direction = videoTransceiver()?.currentDirection ?: return false
        return direction != RtpTransceiver.RtpTransceiverDirection.SEND_ONLY && direction != RtpTransceiver.RtpTransceiverDirection.SEND_RECV
    }

    /** Round trip, packets lost since the last look, and whether the call goes through a TURN server. */
    suspend fun stats(): CallStats? = withTimeoutOrNull(2_000) {
        if (closed) return@withTimeoutOrNull null
        suspendCancellableCoroutine<CallStats?> { c ->
            runCatching {
                pc.getStats(
                    RTCStatsCollectorCallback { report ->
                        val all = report.statsMap
                        var rtt: Double? = null
                        var route: CallRoute? = null
                        all.values.firstOrNull { s ->
                            s.type == "candidate-pair" && s.members["state"] == "succeeded" && s.members["nominated"] == true
                        }?.let { pair ->
                            rtt = (pair.members["currentRoundTripTime"] as? Number)?.toDouble()?.times(1000)
                            fun typeOf(key: String) = all[pair.members[key] as? String]?.members?.get("candidateType") as? String
                            route = if (typeOf("localCandidateId") == "relay" || typeOf("remoteCandidateId") == "relay") CallRoute.RELAY else CallRoute.DIRECT
                        }
                        var lost = 0.0
                        var received = 0.0
                        all.values.filter { it.type == "inbound-rtp" && (it.members["kind"] ?: it.members["mediaType"]) == "audio" }.forEach {
                            lost += (it.members["packetsLost"] as? Number)?.toDouble() ?: 0.0
                            received += (it.members["packetsReceived"] as? Number)?.toDouble() ?: 0.0
                        }
                        val dLost = (lost - prevLost).coerceAtLeast(0.0)
                        val dReceived = (received - prevReceived).coerceAtLeast(0.0)
                        prevLost = lost
                        prevReceived = received
                        val loss = if (dLost + dReceived > 0) dLost * 100 / (dLost + dReceived) else null
                        if (c.isActive) c.resume(CallStats(rtt, loss, route))
                    },
                )
            }.onFailure { if (c.isActive) c.resume(null) }
        }
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { audioTrack.setEnabled(false) }
        stopCapture()
        juntosOpen = false
        runCatching { juntosChannel?.unregisterObserver() }
        runCatching { juntosChannel?.close() }
        runCatching { juntosChannel?.dispose() }
        juntosChannel = null
        runCatching { pc.close() }
        runCatching { pc.dispose() }
        runCatching { audioTrack.dispose() }
        runCatching { audioSource.dispose() }
        // the camera and what it feeds
        runCatching { capturer?.dispose() }
        runCatching { cameraHelper?.dispose() }
        runCatching { videoTrack?.dispose() }
        runCatching { videoSource?.dispose() }
        capturer = null
        cameraHelper = null
        videoTrack = null
        videoSource = null
    }
}

/** What "Test connection" found, in the simplest words: [DIRECT] (the phone's own address), [STUN], [TURN] or [NONE]. */
enum class ProbeResult {
    DIRECT, STUN, TURN, NONE;

    companion object {
        /** From the candidate types found ("host", "srflx", "prflx", "relay"). A TURN one wins, then STUN, then the phone's own address. */
        fun of(types: Set<String>): ProbeResult = when {
            "relay" in types -> TURN
            "srflx" in types || "prflx" in types -> STUN
            "host" in types -> DIRECT
            else -> NONE
        }
    }
}

/** Gathers candidates without calling anybody (a connection with only a data channel), for at most [timeoutMs]. */
internal suspend fun probeConnection(context: Context, setup: IceSetup, timeoutMs: Long = 10_000): ProbeResult {
    val types = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    val complete = java.util.concurrent.atomic.AtomicBoolean(false)
    val pc = RtcFactory.get(context).createPeerConnection(
        rtcConfig(setup).apply { continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE },
        object : BaseObserver() {
            override fun onIceCandidate(candidate: IceCandidate) {
                IceCandidateData(candidate.sdp, candidate.sdpMid, candidate.sdpMLineIndex).type?.let { types.add(it) }
            }

            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState) {
                if (newState == PeerConnection.IceGatheringState.COMPLETE) complete.set(true)
            }
        },
    ) ?: return ProbeResult.NONE
    return try {
        pc.createDataChannel("probe", DataChannel.Init())
        pc.setLocal(pc.makeOffer())
        withTimeoutOrNull(timeoutMs) {
            while (!complete.get()) delay(150)
        }
        ProbeResult.of(types)
    } catch (e: Exception) {
        Timber.tag("Calls").w("Connection test failed: ${e.javaClass.simpleName}")
        ProbeResult.of(types)
    } finally {
        runCatching { pc.close() }
        runCatching { pc.dispose() }
    }
}
