// RecognizeTrampolineActivity.kt

package com.mochyy.mochymusic.recognition

import android.app.Activity
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import timber.log.Timber

// see-through page: android 14 won't let the microphone service start from the background, but it will once a page of ours is on screen
class RecognizeTrampolineActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!MusicRecognitionService.hasRecordPermission(this)) {
            startActivity(RecognizeIntents.permission(this))
        } else {
            runCatching { ContextCompat.startForegroundService(this, RecognizeIntents.startService(this)) }
                .onFailure { Timber.tag("Recognize").w(it, "couldn't start listening") }
        }
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
