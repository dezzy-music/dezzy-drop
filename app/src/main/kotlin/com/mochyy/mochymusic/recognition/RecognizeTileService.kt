// RecognizeTileService.kt

package com.mochyy.mochymusic.recognition

import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.mochyy.mochymusic.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

// the quick settings button: lit while listening, a tap while lit cancels
@AndroidEntryPoint
class RecognizeTileService : TileService() {
    @Inject
    lateinit var controller: RecognitionController

    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        scope?.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main).also { s ->
            s.launch { controller.state.collect { render(it) } }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (controller.isBusy) {
            controller.cancel()
            return
        }
        unlockAndRun { openTrampoline() }
    }

    private fun render(ui: RecognizeUi) {
        val tile = qsTile ?: return
        val busy = ui is RecognizeUi.Listening || ui is RecognizeUi.Processing
        tile.state = if (busy) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.recognize_tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (busy) getString(R.string.recognize_listening) else null
        }
        tile.updateTile()
    }

    private fun openTrampoline() {
        val intent = RecognizeIntents.again(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
