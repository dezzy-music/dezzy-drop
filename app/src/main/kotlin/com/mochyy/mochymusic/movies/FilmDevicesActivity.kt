// FilmDevicesActivity.kt

package com.mochyy.mochymusic.movies

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalDownloadUtil
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.cast.CastHub
import com.mochyy.mochymusic.constants.LightCardBorderKey
import com.mochyy.mochymusic.constants.LightWarmPaperKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.playback.DownloadUtil
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.playback.MusicService.MusicBinder
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.ui.player.menu.DeviceOutputSheet
import com.mochyy.mochymusic.ui.theme.MochyTheme
import com.mochyy.mochymusic.ui.theme.rememberUseDarkTheme
import com.mochyy.mochymusic.utils.rememberPreference
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The "Dispositivos" sheet, the same one the music player shows, standing over the film (or video) player's own screen. It is see-through,
 * so the film stays visible behind it. Choosing a tv here casts what was open; closing the sheet changes nothing on the tv.
 */
@AndroidEntryPoint
class FilmDevicesActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.mochyy.mochymusic.i18n.AppLanguage.wrapActivityContext(newBase))
    }

    @Inject lateinit var database: MusicDatabase
    @Inject lateinit var downloadUtil: DownloadUtil

    private var playerConnection by mutableStateOf<PlayerConnection?>(null)
    private var bound = false

    // made ready once per opening: a rebuilt screen (turning the phone) or a second bind must not do it again
    private var ready = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service !is MusicBinder) return
            val previous = playerConnection
            playerConnection = PlayerConnection(this@FilmDevicesActivity, service, database, lifecycleScope).also {
                it.isUiVisible.value = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
            previous?.dispose()
            // the service may have just come up for this, so the film is made ready only now that its cast handler exists
            if (!ready) {
                ready = true
                CastHub.filmSheetOpened()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            playerConnection?.dispose()
            playerConnection = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ready = savedInstanceState != null
        setContent {
            val useDarkTheme = rememberUseDarkTheme()
            val warmPaper by rememberPreference(LightWarmPaperKey, defaultValue = true)
            val cardBorder by rememberPreference(LightCardBorderKey, defaultValue = true)
            val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
            MochyTheme(
                darkTheme = useDarkTheme,
                pureBlack = pureBlackEnabled && useDarkTheme,
                warmPaper = warmPaper,
                cardBorder = cardBorder,
            ) {
                CompositionLocalProvider(
                    LocalDatabase provides database,
                    LocalPlayerConnection provides playerConnection,
                    LocalDownloadUtil provides downloadUtil,
                ) {
                    if (playerConnection != null) DeviceOutputSheet(onDismiss = { finish() })
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        playerConnection?.isUiVisible?.value = true
        bound = bindService(Intent(this, MusicService::class.java), serviceConnection, BIND_AUTO_CREATE)
    }

    override fun onStop() {
        playerConnection?.isUiVisible?.value = false
        if (bound) {
            runCatching { unbindService(serviceConnection) }
            bound = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        playerConnection?.dispose()
        playerConnection = null
        if (isFinishing) CastHub.filmSheetClosed()
        super.onDestroy()
    }
}
