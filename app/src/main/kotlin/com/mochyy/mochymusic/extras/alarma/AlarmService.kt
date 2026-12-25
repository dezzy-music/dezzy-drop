// AlarmService.kt: what rings when the alarm time comes. It is a foreground service so Android lets it start from the background.
// 1) it opens the wake-up screen over the lock screen, 2) it plays the chosen list through Dezzy's own player with the volume
// rising slowly, 3) if the music has not started after 15 seconds (no network, a song that fails, no list) the system alarm tone
// plays instead, always. The DJ greeting is spoken only with the person's own voice keys; without them it is text on the screen.

package com.mochyy.mochymusic.extras.alarma

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.di.ListensEntryPoint
import com.mochyy.mochymusic.dj.DjVoice
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.extras.clima.ClimaNow
import com.mochyy.mochymusic.extras.clima.sentence
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.queues.ListQueue
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File

class AlarmService : Service() {
    companion object {
        const val ACTION_STOP = "com.mochyy.mochymusic.extras.alarma.STOP"
        private const val CHANNEL = "dezzy_alarm"
        private const val NOTIFICATION_ID = 7403
        private const val MUSIC_WAIT_MS = 15_000L
        private const val MAX_RING_MS = 15 * 60_000L

        private val _ringing = MutableStateFlow(false)
        val ringing: StateFlow<Boolean> = _ringing.asStateFlow()

        private val _progress = MutableStateFlow(0f)

        /** 0 to 1: how far the volume has risen, so the screen can rise like a sunrise. */
        val progress: StateFlow<Float> = _progress.asStateFlow()

        private val _greeting = MutableStateFlow("")
        val greeting: StateFlow<String> = _greeting.asStateFlow()

        fun stop(context: Context) {
            context.startService(Intent(context, AlarmService::class.java).setAction(ACTION_STOP))
        }
    }

    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private var music: MusicService? = null
    private var startedMusic = false
    private var musicPlaying = false
    private var fallback: MediaPlayer? = null
    private var voice: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var connection: ServiceConnection? = null
    private var running = false
    private var rampStart = 0L
    private var rampMs = 5 * 60_000L

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) musicPlaying = true
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            Timber.tag("Alarm").w("The alarm song failed: ${error.errorCodeName}")
            startFallback()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finish()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        running = true
        _ringing.value = true
        _progress.value = 0f
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.extras_alarm_title), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
        )
        val screen = PendingIntent.getActivity(
            this, 0, Intent(this, AlarmRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val note: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.timer).setContentTitle(getString(R.string.extras_alarm_title))
            .setContentText(getString(R.string.extras_alarm_swipe)).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX).setOngoing(true)
            .setContentIntent(screen).setFullScreenIntent(screen, true).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, note)
        }
        runCatching { startActivity(Intent(this, AlarmRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        scope.launch { ring(AlarmStore.load(this@AlarmService)) }
        return START_NOT_STICKY
    }

    private suspend fun ring(c: AlarmConfig) {
        rampMs = c.rampMinutes * 60_000L
        rampStart = System.currentTimeMillis()
        // the safety net starts counting now, whatever else happens
        scope.launch {
            delay(MUSIC_WAIT_MS)
            if (!musicPlaying) startFallback()
        }
        scope.launch {
            delay(MAX_RING_MS)
            finish()
        }
        scope.launch { greet(c) }
        if (c.listId.isEmpty()) {
            startFallback()
        } else {
            runCatching { startMusic(c) }.onFailure {
                Timber.tag("Alarm").w("Could not start the list: ${it.javaClass.simpleName}")
                startFallback()
            }
        }
        // the volume rises a little each second
        while (scope.isActive && running) {
            val p = ((System.currentTimeMillis() - rampStart).toFloat() / rampMs).coerceIn(0f, 1f)
            _progress.value = p
            val volume = 0.05f + 0.95f * p
            if (startedMusic) runCatching { music?.player?.volume = volume }
            runCatching { fallback?.setVolume(volume, volume) }
            delay(1000)
        }
    }

    private suspend fun startMusic(c: AlarmConfig) {
        val db = EntryPointAccessors.fromApplication(applicationContext, ListensEntryPoint::class.java).musicDatabase()
        val songs = withContext(Dispatchers.IO) {
            if (c.listId == "liked") db.likedSongsByRowIdAsc().first() else db.playlistSongs(c.listId).first().map { it.song }
        }
        val items = songs.shuffled().take(30).map { it.toMediaItem() }
        if (items.isEmpty()) {
            startFallback()
            return
        }
        val service = withTimeoutOrNull(8000) { bindMusic() }
        if (service == null) {
            startFallback()
            return
        }
        music = service
        service.player.addListener(listener)
        service.player.volume = 0.05f
        startedMusic = true
        service.playQueue(ListQueue(title = c.listName.ifEmpty { null }, items = items))
    }

    private suspend fun bindMusic(): MusicService {
        val ready = MutableStateFlow<MusicService?>(null)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                ready.value = (binder as? MusicService.MusicBinder)?.service
            }
            override fun onServiceDisconnected(name: ComponentName?) { ready.value = null }
        }
        connection = conn
        bindService(Intent(this, MusicService::class.java), conn, Context.BIND_AUTO_CREATE)
        return ready.filterNotNull().first()
    }

    private fun startFallback() {
        if (fallback != null || !running) return
        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        fallback = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(this@AlarmService, uri!!)
                isLooping = true
                setVolume(0.3f, 0.3f)
                prepare()
                start()
            }
        }.onFailure { Timber.tag("Alarm").w("The system tone did not start: ${it.javaClass.simpleName}") }.getOrNull()
        // a phone that cannot play the tone at all still shakes
        vibrator = getSystemService(Vibrator::class.java)?.also {
            runCatching { it.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0)) }
        }
    }

    private suspend fun greet(c: AlarmConfig) {
        val weather = if (c.weather) ClimaNow.current(this) else null
        val text = buildString {
            append(getString(R.string.extras_alarm_greeting))
            if (weather != null) append(' ').append(weather.sentence(this@AlarmService)).append('.')
        }
        _greeting.value = text
        if (!c.djVoice || !DjVoice.hasAllKeys(this)) return
        val out = File(cacheDir, "alarm-greeting.mp3")
        val made = withTimeoutOrNull(10_000) { withContext(Dispatchers.IO) { DjVoice.synthesize(this@AlarmService, text, out) } }
        val file = made?.getOrNull() ?: return
        voice = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(file.absolutePath)
                prepare()
                start()
            }
        }.getOrNull()
    }

    private fun finish() {
        running = false
        _ringing.value = false
        scope.coroutineContext[Job]?.cancel()
        runCatching { fallback?.stop() }
        runCatching { fallback?.release() }
        runCatching { voice?.release() }
        runCatching { vibrator?.cancel() }
        fallback = null
        voice = null
        music?.let { m ->
            runCatching { m.player.removeListener(listener) }
            if (startedMusic) runCatching {
                m.player.pause()
                m.player.volume = m.playerVolume.value
            }
        }
        connection?.let { runCatching { unbindService(it) } }
        connection = null
        music = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running) finish()
        super.onDestroy()
    }
}
