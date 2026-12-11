// CallManager.kt: joins the three parts of a voice call: the messages over Nostr (CallSignal), the rules of the call (CallMachine,
// pure) and WebRTC (WebRtcSession). One call at a time. Nothing here logs keys, SDP, ICE candidates or IP addresses.

package com.mochyy.mochymusic.calls

import com.mochyy.mochymusic.social.SocialFeatures

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.LinkPlayer
import com.mochyy.mochymusic.p2p.nostr.GiftWrap
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.p2p.nostr.NostrFilter
import com.mochyy.mochymusic.p2p.nostr.NostrKeys
import com.mochyy.mochymusic.p2p.nostr.RelayPool
import com.mochyy.mochymusic.social.CallLog
import com.mochyy.mochymusic.social.CallOutcome
import com.mochyy.mochymusic.social.SocialIdentity
import com.mochyy.mochymusic.social.SocialRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.core.app.NotificationManagerCompat
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** How long to wait for the other phone to open the "listen together" data channel before showing it as unavailable. */
private const val JUNTOS_WAIT_MS = 5_000L

/** What the call screens and notices show. */
data class CallUi(
    val state: CallState = CallState.IDLE,
    val callId: String? = null,
    val peer: String? = null,
    val outgoing: Boolean = false,
    /** [SystemClock.elapsedRealtime] when the call connected (the timer counts from here). */
    val connectedAtElapsed: Long? = null,
    /** The same moment as wall-clock time, for the notice's chronometer. */
    val connectedAtWall: Long? = null,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val quality: CallQuality? = null,
    val route: CallRoute? = null,
    val end: CallEnd? = null,
    /** A video call: it began as one, or the camera is on, or the other person sends video. */
    val video: Boolean = false,
    val cameraOn: Boolean = false,
    /** The other person is sending video (when false in a video call their avatar shows instead). */
    val remoteVideoOn: Boolean = false,
    /** The camera in use looks at the person (mirrored on screen). */
    val frontCamera: Boolean = true,
    /** "Listen together in the call". */
    val juntos: JuntosUi = JuntosUi(),
) {
    val active: Boolean get() = state != CallState.IDLE
}

enum class StartResult { OK, BUSY, NOT_ALLOWED, NO_MIC, FAILED }

@Singleton
class CallManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: SocialIdentity,
    private val repository: SocialRepository,
    private val settings: CallSettings,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val audio = CallAudio(context)
    private val _ui = MutableStateFlow(CallUi())

    /** What is going on now. */
    val ui: StateFlow<CallUi> = _ui.asStateFlow()

    private var machine: CallMachine? = null
    private var machineOwner: String? = null
    private var session: WebRtcSession? = null
    private val lateIce = mutableListOf<IceCandidateData>()
    private var tickJob: Job? = null
    private var qualityJob: Job? = null
    private var started = false
    @Volatile private var who = WhoCanCall.FRIENDS

    private val appOpen = MutableStateFlow(false)
    private val serviceOn = MutableStateFlow(false)
    private var muted = false
    private var speaker = false
    private var quality: CallQuality? = null
    private var route: CallRoute? = null
    private var lastEnd: CallEnd? = null

    // video: my camera, the other person's picture, and a change of mine that still has to be sent as a 25055 offer
    private var cameraOn = false
    private var frontCamera = true
    private var usedVideo = false
    private var renegotiateAgain = false
    private val _localVideo = MutableStateFlow<VideoTrack?>(null)
    private val _remoteVideo = MutableStateFlow<VideoTrack?>(null)

    /** My own picture while the camera is on. */
    val localVideo: StateFlow<VideoTrack?> = _localVideo.asStateFlow()

    /** The other person's picture while they send one. */
    val remoteVideo: StateFlow<VideoTrack?> = _remoteVideo.asStateFlow()

    /** The OpenGL context the screens need to draw video. */
    val eglContext: EglBase.Context get() = RtcFactory.egl.eglBaseContext

    // music that was playing when the call began
    private var musicWasPlaying = false
    private var musicPaused = false

    // listen together in the call: everything about it runs on the main thread (the player lives there)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var juntosCore: JuntosCore? = null
    private var juntosPlayback: JuntosPlayback? = null
    private var juntosChannel = JuntosChannel.CHECKING
    private var juntosTrack: JuntosTrack? = null
    private var juntosPlaying = false
    private var juntosHint = false
    private var juntosUsed = false
    private var juntosProbe: Job? = null
    @Volatile private var rttMs: Double? = null

    /** Called once when the app starts. Listens for calls while the app is open, or while the "receive calls" service runs. */
    fun start() {
        if (!SocialFeatures.Enabled || started) return
        started = true
        scope.launch { settings.who.collect { who = it } }
        scope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.currentStateFlow
                .map { it.isAtLeast(Lifecycle.State.STARTED) }
                .distinctUntilChanged()
                .collect { appOpen.value = it }
        }
        // the camera rests while Dezzy is in the background (the voice carries on) and wakes when it is back
        scope.launch { appOpen.collect { open -> session?.setCameraPaused(!open) } }
        scope.launch {
            combine(identity.keys, appOpen, serviceOn) { keys, open, service -> keys to (open || service) }
                .map { (keys, on) -> if (on) keys?.publicKey else null }
                .distinctUntilChanged()
                .collectLatest { pubkey ->
                    val keys = pubkey?.let { identity.keys.value } ?: return@collectLatest
                    // the app is open and the switch is on: make sure the service that keeps the phone reachable runs
                    if (appOpen.value && !serviceOn.value && settings.receiveNow()) CallService.start(context)
                    listen(keys)
                }
        }
    }

    /** The service says it is running (it keeps the listening going with the app closed). */
    fun setServiceRunning(on: Boolean) {
        serviceOn.value = on
    }

    private fun machineFor(keys: NostrKeys): CallMachine {
        machine?.takeIf { machineOwner == keys.publicKey }?.let { return it }
        return CallMachine(keys.publicKey, { CallPolicy(repository.friends.value.toSet(), repository.blocked.value, who) }).also {
            machine = it
            machineOwner = keys.publicKey
        }
    }

    // ───────────────────────────── Listening ─────────────────────────────

    private suspend fun listen(keys: NostrKeys) {
        val me = keys.publicKey
        val own = withTimeoutOrNull(1_500) { runCatching { repository.callRelays(me) }.getOrNull() }.orEmpty()
        val relays = (RelayPool.DEFAULT_RELAYS + own).distinct()
        val filter = NostrFilter(
            kinds = listOf(GiftWrap.EPHEMERAL_KIND),
            tags = mapOf("#p" to listOf(me)),
            since = NostrEvent.now() - CallRules.MAX_AGE_SECONDS - 10,
        )
        runCatching {
            RelayPool.stream(listOf(filter), relays).collect { wrap ->
                scope.launch { handleWrap(keys, wrap) }
            }
        }.onFailure { Timber.tag("Calls").w("Call stream ended: ${it.javaClass.simpleName}") }
    }

    private suspend fun handleWrap(keys: NostrKeys, wrap: NostrEvent) {
        val inner = GiftWrap.unwrapEphemeral(wrap, keys) ?: return
        val signal = CallCodec.parse(inner) ?: return
        val effects = lock.withLock { machineFor(keys).onSignal(signal) }
        effects.forEach { perform(it) }
    }

    // ───────────────────────────── What the person does ─────────────────────────────

    fun hasMic(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun hasCamera(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /** Starts a call to a friend. The microphone (and, for [video], the camera) permission is asked by the screen before this. */
    suspend fun startCall(peer: String, video: Boolean = false): StartResult {
        if (!SocialFeatures.Enabled) return StartResult.NOT_ALLOWED
        val keys = identity.keys.value ?: return StartResult.NOT_ALLOWED
        if (peer == keys.publicKey || peer !in repository.friends.value || peer in repository.blocked.value) return StartResult.NOT_ALLOWED
        if (!hasMic()) return StartResult.NO_MIC
        val withVideo = video && hasCamera()
        val callId = UUID.randomUUID().toString()
        val ok = lock.withLock { machineFor(keys).startOutgoing(peer, callId, withVideo) }
        if (!ok) return StartResult.BUSY
        resetExtras()
        // the speaker is the default in a video call
        speaker = withVideo
        publish()
        CallService.start(context)
        startTicking()
        scope.launch {
            runCatching {
                beginAudio()
                val setup = settings.setup()
                val rtc = newSession(peer, callId, setup)
                session = rtc
                drainLateIce(rtc)
                val offer = rtc.createOffer(withVideo)
                if (withVideo) syncLocalVideo(rtc)
                send(CallKinds.OFFER, peer, callId, offer, callType = if (withVideo) CallSignal.VIDEO else CallSignal.VOICE)
            }.onFailure {
                Timber.tag("Calls").w("Could not start the call: ${it.javaClass.simpleName}")
                fail()
            }
        }
        return StartResult.OK
    }

    /** I tapped Answer (the screen already has the microphone permission). [video] false is "Answer with voice only". */
    fun answer(video: Boolean = false) {
        scope.launch {
            val keys = identity.keys.value ?: return@launch
            if (!hasMic()) return@launch
            val withVideo = video && hasCamera()
            if (withVideo) speaker = true
            val effects = lock.withLock { machineFor(keys).accept(withVideo) }
            publish()
            effects.forEach { perform(it) }
        }
    }

    fun decline() {
        scope.launch {
            val keys = identity.keys.value ?: return@launch
            val effects = lock.withLock { machineFor(keys).decline() }
            effects.forEach { perform(it) }
        }
    }

    /** "Respond with a message": one short chat message, then the call is declined. */
    fun declineWithMessage(text: String) {
        val peer = _ui.value.peer ?: return
        scope.launch { runCatching { repository.sendChat(peer, text) } }
        decline()
    }

    fun hangUp() {
        scope.launch {
            val keys = identity.keys.value ?: return@launch
            val effects = lock.withLock { machineFor(keys).hangUp() }
            effects.forEach { perform(it) }
        }
    }

    fun setMuted(on: Boolean) {
        muted = on
        session?.setMuted(on)
        publish()
    }

    fun setSpeaker(on: Boolean) {
        speaker = on
        audio.setSpeaker(on)
        updateProximity()
        publish()
    }

    /** The earpiece's proximity sensor only makes sense in a voice call held to the ear. */
    private fun updateProximity() {
        val video = cameraOn || _remoteVideo.value != null || machine?.info?.video == true
        audio.proximity(_ui.value.state == CallState.CONNECTED && !speaker && !video)
    }

    /** Camera on or off in the middle of a call (the screen already has the permission for on). Sends the change as a 25055 offer. */
    fun setCamera(on: Boolean) {
        scope.launch {
            val rtc = session ?: return@launch
            if (on && !hasCamera()) return@launch
            if (!rtc.setCamera(on)) return@launch
            syncLocalVideo(rtc)
            if (on && !speaker) setSpeaker(true)
            renegotiate()
        }
    }

    fun switchCamera() {
        session?.switchCamera { front ->
            frontCamera = front
            publish()
        }
    }

    /** Takes what the session says about my camera into the screens. */
    private fun syncLocalVideo(rtc: WebRtcSession) {
        val track = rtc.localTrack()
        cameraOn = track != null
        frontCamera = rtc.frontCamera
        if (cameraOn) usedVideo = true
        _localVideo.value = track
        publish()
        updateProximity()
    }

    private suspend fun remoteVideoChanged(track: VideoTrack?) {
        val first = track != null && !usedVideo
        _remoteVideo.value = track
        if (track != null) usedVideo = true
        publish()
        if (first && !speaker) setSpeaker(true) else updateProximity()
    }

    /** Sends a new offer (25055) after a change of mine. If one of mine is still waiting for its answer, it goes after that one. */
    private suspend fun renegotiate() {
        val keys = identity.keys.value ?: return
        val rtc = session ?: return
        val peer = _ui.value.peer ?: return
        val callId = _ui.value.callId ?: return
        if (!lock.withLock { machineFor(keys).beginRenegotiation() }) {
            renegotiateAgain = true
            return
        }
        runCatching { send(CallKinds.RENEGOTIATE, peer, callId, rtc.createOffer()) }.onFailure {
            lock.withLock { machineFor(keys).cancelRenegotiation() }
            Timber.tag("Calls").w("Could not renegotiate: ${it.javaClass.simpleName}")
        }
    }

    private suspend fun renegotiateIfPending() {
        if (!renegotiateAgain) return
        renegotiateAgain = false
        renegotiate()
    }

    // ───────────────────────────── Effects ─────────────────────────────

    private suspend fun perform(effect: CallEffect) {
        if (!SocialFeatures.Enabled) return
        when (effect) {
            is CallEffect.Ring -> {
                resetExtras()
                publish()
                CallService.start(context)
                startTicking()
                ring(effect.info)
            }
            is CallEffect.SendBusy -> send(CallKinds.REJECT, effect.peer, effect.callId, CallSignal.BUSY)
            is CallEffect.ApplyAnswer -> {
                // a stale answer in the middle of a call is ignored; only the first one decides whether the call lives
                runCatching { session?.applyAnswer(effect.sdp) }.onFailure { if (_ui.value.state != CallState.CONNECTED) fail() }
                val rtc = session
                if (rtc != null && cameraOn && rtc.videoRefused()) {
                    // they answered with voice only: my camera goes off and the call is a voice call
                    val first = _ui.value.state != CallState.CONNECTED
                    rtc.setCamera(false)
                    syncLocalVideo(rtc)
                    if (first) {
                        usedVideo = false
                        identity.keys.value?.let { k -> lock.withLock { machineFor(k).setVideo(false) } }
                    }
                }
                publish()
                renegotiateIfPending()
            }
            is CallEffect.RemoteIce -> {
                val rtc = session
                if (rtc != null) rtc.addRemoteIce(effect.candidate) else synchronized(lateIce) { lateIce.add(effect.candidate) }
            }
            is CallEffect.Renegotiate -> runCatching {
                val rtc = session ?: return
                val answer = rtc.answerRenegotiation(effect.sdp, effect.rollback)
                val info = _ui.value
                val peer = info.peer ?: return
                val callId = info.callId ?: return
                send(CallKinds.ANSWER, peer, callId, answer)
                if (effect.rollback) {
                    // my own offer was taken back: what I changed is put on again and offered after this answer
                    if (cameraOn) rtc.setCamera(true)
                    renegotiateAgain = true
                }
                renegotiateIfPending()
            }.onFailure { Timber.tag("Calls").w("Renegotiation failed") }
            is CallEffect.StartAnswer -> answerNow(effect)
            is CallEffect.Ended -> finish(effect.info, effect.reason)
        }
    }

    private suspend fun answerNow(effect: CallEffect.StartAnswer) {
        val info = effect.info
        runCatching {
            CallNotifications.clearMissed(context, info.peer)
            beginAudio()
            val rtc = newSession(info.peer, info.callId, settings.setup())
            session = rtc
            drainLateIce(rtc)
            val answer = rtc.createAnswer(effect.offerSdp, effect.earlyIce, info.video)
            if (info.video) syncLocalVideo(rtc)
            // the answer goes to the caller, and a copy to my own key so my other phones stop ringing
            send(CallKinds.ANSWER, info.peer, info.callId, answer, copyToMe = true)
        }.onFailure {
            Timber.tag("Calls").w("Could not answer: ${it.javaClass.simpleName}")
            fail()
        }
    }

    private suspend fun ring(info: CallInfo) {
        val name = nameOf(info.peer)
        CallNotifications.update(context, CallNotifications.incoming(context, info.callId, name, info.video))
        // the name may only be known after the profile arrives
        if (repository.cachedProfile(info.peer) == null) {
            scope.launch {
                runCatching { repository.loadProfiles(listOf(info.peer)) }
                if (_ui.value.state == CallState.INCOMING && _ui.value.callId == info.callId) {
                    CallNotifications.update(context, CallNotifications.incoming(context, info.callId, nameOf(info.peer), info.video))
                }
            }
        }
    }

    private fun newSession(peer: String, callId: String, setup: IceSetup): WebRtcSession =
        WebRtcSession(
            context,
            setup,
            onLocalIce = { candidate -> scope.launch { send(CallKinds.ICE, peer, callId, candidate.toJson()) } },
            onConnected = { scope.launch { connected() } },
            onFailed = { scope.launch { fail() } },
            onRemoteVideo = { track -> scope.launch { remoteVideoChanged(track) } },
            onJuntosMessage = { raw -> juntosReceived(raw) },
            onJuntosChannel = { open -> juntosChannelChanged(open) },
        ).also { it.setCameraPaused(!appOpen.value) }

    private fun drainLateIce(rtc: WebRtcSession) {
        val waiting = synchronized(lateIce) { lateIce.toList().also { lateIce.clear() } }
        waiting.forEach { rtc.addRemoteIce(it) }
    }

    private suspend fun connected() {
        val keys = identity.keys.value ?: return
        lock.withLock { machineFor(keys).onConnected() }
        publish()
        updateProximity()
        startQuality()
        // another app (not Dezzy) never opens the data channel: after a few seconds "listen together" shows as unavailable
        juntosProbe?.cancel()
        juntosProbe = scope.launch {
            delay(JUNTOS_WAIT_MS)
            if (juntosChannel == JuntosChannel.CHECKING) {
                juntosChannel = JuntosChannel.UNAVAILABLE
                publish()
            }
        }
    }

    private suspend fun fail() {
        val keys = identity.keys.value ?: return
        val effects = lock.withLock { machineFor(keys).onFailed() }
        effects.forEach { perform(it) }
    }

    // ───────────────────────────── Ending ─────────────────────────────

    private suspend fun finish(info: CallInfo, reason: CallEnd) {
        tickJob?.cancel()
        qualityJob?.cancel()
        juntosProbe?.cancel()
        // listening together ends with the call: the volume comes back, and a guest gets its own queue back
        withContext(Dispatchers.Main) {
            juntosCore?.onMessage(JuntosMessage.Stop)
            juntosEnd(resume = musicWasPlaying, hostPause = false)
        }
        val connectedAt = machine?.info?.connectedAt
        val seconds = connectedAt?.let { ((System.currentTimeMillis() - it) / 1000).toInt().coerceAtLeast(0) } ?: 0
        lastEnd = reason
        // the screens let go of the video first, then the camera and the connection are closed
        val hadVideo = _localVideo.value != null || _remoteVideo.value != null
        _localVideo.value = null
        _remoteVideo.value = null
        cameraOn = false
        publish()
        // what the other phone must hear about
        when (reason) {
            CallEnd.LOCAL_HANGUP, CallEnd.NO_ANSWER, CallEnd.FAILED -> send(CallKinds.HANGUP, info.peer, info.callId, "")
            CallEnd.DECLINED_BY_ME -> send(CallKinds.REJECT, info.peer, info.callId, "", copyToMe = true)
            else -> Unit
        }
        if (hadVideo) delay(200)
        runCatching { session?.close() }
        session = null
        // if the service is not there to clear the notice (it could not start), do it here
        if (!serviceOn.value) runCatching { NotificationManagerCompat.from(context).cancel(CallNotifications.ServiceNoticeId) }
        synchronized(lateIce) { lateIce.clear() }
        endAudio()
        val outcome = outcomeOf(info, reason, connectedAt != null)
        if (outcome != null) {
            runCatching { repository.logCall(info.peer, info.callId, CallLog(outcome, info.outgoing, seconds, video = info.video || usedVideo, juntos = juntosUsed), NostrEvent.now()) }
        }
        if (reason == CallEnd.MISSED) CallNotifications.missed(context, info.peer, nameOf(info.peer), System.currentTimeMillis(), info.video)
        scope.launch {
            delay(CallRules.ENDED_SHOWN_MS)
            val keys = identity.keys.value
            lock.withLock {
                val m = machine
                if (keys != null && m != null && m.state == CallState.ENDED && m.info?.callId == info.callId) m.reset()
            }
            if (_ui.value.callId == info.callId) {
                lastEnd = null
                _ui.value = CallUi()
            }
        }
    }

    private fun outcomeOf(info: CallInfo, reason: CallEnd, wasConnected: Boolean): CallOutcome? = when (reason) {
        CallEnd.ANSWERED_ELSEWHERE, CallEnd.DECLINED_ELSEWHERE -> null
        CallEnd.DECLINED_BY_ME, CallEnd.DECLINED_BY_PEER -> CallOutcome.DECLINED
        CallEnd.BUSY -> CallOutcome.BUSY
        CallEnd.MISSED -> CallOutcome.MISSED
        CallEnd.NO_ANSWER -> CallOutcome.NO_ANSWER
        CallEnd.LOCAL_HANGUP, CallEnd.REMOTE_HANGUP, CallEnd.FAILED ->
            if (wasConnected) CallOutcome.DONE else if (info.outgoing) CallOutcome.NO_ANSWER else CallOutcome.MISSED
    }

    // ───────────────────────────── Timers ─────────────────────────────

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                delay(1_000)
                val keys = identity.keys.value ?: continue
                val effects = lock.withLock { machineFor(keys).tick() }
                effects.forEach { perform(it) }
            }
        }
    }

    private fun startQuality() {
        qualityJob?.cancel()
        qualityJob = scope.launch {
            while (isActive) {
                delay(3_000)
                val stats = session?.stats() ?: continue
                quality = CallRules.quality(stats.rttMs, stats.lossPercent)
                rttMs = stats.rttMs
                route = stats.route ?: route
                session?.setHd(quality != CallQuality.POOR)
                publish()
            }
        }
    }

    // ───────────────────────────── Audio and music ─────────────────────────────

    private suspend fun beginAudio() {
        withContext(Dispatchers.Main) {
            audio.begin()
            val player = LinkPlayer.current()?.player
            if (player != null && !musicPaused) {
                musicWasPlaying = player.playWhenReady
                if (musicWasPlaying) player.pause()
                musicPaused = true
            }
        }
        audio.setSpeaker(speaker)
    }

    private suspend fun endAudio() {
        withContext(Dispatchers.Main) {
            audio.end()
            if (musicPaused && musicWasPlaying) LinkPlayer.current()?.player?.play()
            musicPaused = false
            musicWasPlaying = false
        }
    }

    // ───────────────────────────── Listen together in the call ─────────────────────────────

    private fun sendJuntos(message: JuntosMessage) {
        session?.sendJuntos(JuntosCodec.encode(message))
    }

    private fun juntosChannelChanged(open: Boolean) {
        mainScope.launch {
            if (open) {
                juntosProbe?.cancel()
                juntosChannel = JuntosChannel.READY
                juntosCoreOrNew()
                sendJuntos(JuntosMessage.Hello(listOf(JuntosCodec.CAP_JUNTOS)))
            } else if (juntosChannel == JuntosChannel.READY) {
                juntosChannel = JuntosChannel.UNAVAILABLE
                juntosCore?.let { c ->
                    val before = c.phase
                    c.onMessage(JuntosMessage.Stop)
                    juntosPhaseChanged(before)
                }
            }
            publish()
        }
    }

    private fun juntosCoreOrNew(): JuntosCore? {
        juntosCore?.let { return it }
        val keys = identity.keys.value ?: return null
        val peer = _ui.value.peer ?: return null
        return JuntosCore(keys.publicKey, peer).also { juntosCore = it }
    }

    private fun juntosReceived(raw: String) {
        val message = JuntosCodec.decode(raw) ?: return
        mainScope.launch {
            val core = juntosCoreOrNew() ?: return@launch
            val before = core.phase
            juntosRun(core.onMessage(message))
            juntosPhaseChanged(before)
        }
    }

    private fun juntosRun(effects: List<JuntosEffect>) {
        effects.forEach { effect ->
            when (effect) {
                is JuntosEffect.Send -> sendJuntos(effect.message)
                is JuntosEffect.Follow -> juntosPlayback?.follow(effect.state)
                is JuntosEffect.Apply -> juntosPlayback?.applyRequest(effect.action)
            }
        }
    }

    /** The phase may have changed: the player side starts or stops, and the screens hear about it. */
    private fun juntosPhaseChanged(before: JuntosPhase) {
        val after = juntosCore?.phase ?: JuntosPhase.OFF
        val wasActive = before == JuntosPhase.HOST || before == JuntosPhase.GUEST
        val isActive = after == JuntosPhase.HOST || after == JuntosPhase.GUEST
        if (!wasActive && isActive) {
            juntosUsed = true
            juntosHint = !hasHeadset()
            val playback = JuntosPlayback(
                scope = mainScope,
                isHost = after == JuntosPhase.HOST,
                sendState = { sendJuntos(it) },
                sendRequest = { juntosRun(juntosCore?.request(it).orEmpty()) },
                onTrack = { track, playing ->
                    juntosTrack = track
                    juntosPlaying = playing
                    publish()
                },
                rttMs = { rttMs },
            )
            juntosPlayback = playback
            playback.begin()
        } else if (wasActive && !isActive) {
            // switched off in the middle of the call: the call goes on without music
            juntosEnd(resume = false, hostPause = true)
        }
        publish()
    }

    private fun juntosEnd(resume: Boolean, hostPause: Boolean) {
        juntosPlayback?.end(resume, hostPause)
        juntosPlayback = null
        juntosTrack = null
        juntosPlaying = false
        juntosHint = false
    }

    private fun hasHeadset(): Boolean {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    }

    /** The switch: on invites the other person (or says yes to their invitation), off tells them it stopped. */
    fun setJuntos(on: Boolean) {
        mainScope.launch {
            val core = juntosCore ?: return@launch
            if (on && juntosChannel != JuntosChannel.READY) return@launch
            val before = core.phase
            juntosRun(if (on) core.turnOn() else core.turnOff())
            juntosPhaseChanged(before)
        }
    }

    fun acceptJuntos() {
        mainScope.launch {
            val core = juntosCore ?: return@launch
            val before = core.phase
            juntosRun(core.accept())
            juntosPhaseChanged(before)
        }
    }

    /** "Not now". */
    fun declineJuntos() {
        mainScope.launch {
            val core = juntosCore ?: return@launch
            val before = core.phase
            juntosRun(core.decline())
            juntosPhaseChanged(before)
        }
    }

    /** The mini card's play, pause and next: the host does it, a guest asks the host. */
    fun juntosControl(action: String) {
        mainScope.launch { juntosPlayback?.control(action) }
    }

    /** The headphones tip was shown. */
    fun juntosHintShown() {
        juntosHint = false
        publish()
    }

    // ───────────────────────────── Sending ─────────────────────────────

    /** Signs, wraps for [to] (and for me when [copyToMe]) and publishes on their relays plus mine. Nothing about the content is logged. */
    private suspend fun send(kind: Int, to: String, callId: String, content: String, copyToMe: Boolean = false, callType: String = CallSignal.VOICE) {
        val keys = identity.keys.value ?: return
        runCatching {
            val inner = CallCodec.build(keys, kind, to, callId, content, callType = callType)
            val wrap = withContext(Dispatchers.Default) { GiftWrap.wrapEphemeral(inner, to) }
            val theirs = (repository.callRelays(to) + RelayPool.DEFAULT_RELAYS).distinct()
            RelayPool.publish(wrap, theirs, timeoutMs = 4_000)
            if (copyToMe) {
                val mine = withContext(Dispatchers.Default) { GiftWrap.wrapEphemeral(inner, keys.publicKey) }
                RelayPool.publish(mine, (repository.callRelays(keys.publicKey) + RelayPool.DEFAULT_RELAYS).distinct(), timeoutMs = 4_000)
            }
        }.onFailure { Timber.tag("Calls").w("Could not send a call message: ${it.javaClass.simpleName}") }
    }

    // ───────────────────────────── State for the screens ─────────────────────────────

    private fun resetExtras() {
        muted = false
        speaker = false
        quality = null
        route = null
        lastEnd = null
        cameraOn = false
        frontCamera = true
        usedVideo = false
        renegotiateAgain = false
        _localVideo.value = null
        _remoteVideo.value = null
        juntosCore = null
        juntosPlayback = null
        juntosChannel = JuntosChannel.CHECKING
        juntosTrack = null
        juntosPlaying = false
        juntosHint = false
        juntosUsed = false
        rttMs = null
    }

    private fun publish() {
        val m = machine
        val info = m?.info
        val state = m?.state ?: CallState.IDLE
        if (info == null || state == CallState.IDLE) {
            _ui.value = CallUi()
            return
        }
        val connectedAt = info.connectedAt
        val elapsed = connectedAt?.let { SystemClock.elapsedRealtime() - (System.currentTimeMillis() - it) }
        _ui.value = CallUi(
            state = state,
            callId = info.callId,
            peer = info.peer,
            outgoing = info.outgoing,
            connectedAtElapsed = elapsed,
            connectedAtWall = connectedAt,
            muted = muted,
            speaker = speaker,
            quality = quality,
            route = route,
            end = if (state == CallState.ENDED) lastEnd else null,
            video = info.video || cameraOn || _remoteVideo.value != null,
            cameraOn = cameraOn,
            remoteVideoOn = _remoteVideo.value != null,
            frontCamera = frontCamera,
            juntos = JuntosUi(juntosChannel, juntosCore?.phase ?: JuntosPhase.OFF, juntosTrack, juntosPlaying, juntosHint),
        )
    }

    fun nameOf(pubkey: String): String =
        repository.cachedProfile(pubkey)?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.social_user_short, pubkey.take(6))
}

/** The phone's audio during a call: communication mode, audio focus, speaker or earpiece, and the proximity sensor. */
private class CallAudio(private val context: Context) {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousMode = AudioManager.MODE_NORMAL
    private var focus: AudioFocusRequest? = null
    private var proximityLock: PowerManager.WakeLock? = null
    private var active = false

    fun begin() {
        if (active) return
        active = true
        previousMode = manager.mode
        requestFocus()
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
    }

    @Suppress("DEPRECATION")
    private fun requestFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setOnAudioFocusChangeListener { }
                .build()
            focus = request
            manager.requestAudioFocus(request)
        } else {
            manager.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }
    }

    @Suppress("DEPRECATION")
    fun setSpeaker(on: Boolean) {
        if (!active) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (on) {
                manager.availableCommunicationDevices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { manager.setCommunicationDevice(it) }
            } else {
                // the phone chooses: a headset or Bluetooth when there is one, the earpiece otherwise
                manager.clearCommunicationDevice()
            }
        } else {
            manager.isSpeakerphoneOn = on
        }
    }

    /** With the earpiece, the screen goes off near the face (the proximity sensor), as in any phone call. */
    @Suppress("WakelockTimeout")
    fun proximity(on: Boolean) {
        runCatching {
            if (on) {
                if (proximityLock == null) {
                    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                    if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                        proximityLock = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "dezzy:call-proximity")
                    }
                }
                proximityLock?.takeIf { !it.isHeld }?.acquire()
            } else {
                proximityLock?.takeIf { it.isHeld }?.release()
            }
        }
    }

    @Suppress("DEPRECATION")
    fun end() {
        proximity(false)
        if (!active) return
        active = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) manager.clearCommunicationDevice() else manager.isSpeakerphoneOn = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focus?.let { manager.abandonAudioFocusRequest(it) } else manager.abandonAudioFocus(null)
            focus = null
            manager.mode = AudioManager.MODE_NORMAL
        }
    }
}
