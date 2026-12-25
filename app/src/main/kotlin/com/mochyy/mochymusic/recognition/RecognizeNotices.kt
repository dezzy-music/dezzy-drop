// RecognizeNotices.kt: the notification channels everything in the recognizer shares

package com.mochyy.mochymusic.recognition

import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import com.mochyy.mochymusic.R

internal object RecognizeNotices {
    const val ListeningChannel = "recognition"
    const val ResultChannel = "recognition_result"

    fun ensureChannels(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ListeningChannel, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.recognize_channel_listening))
                .setShowBadge(false)
                .build(),
        )
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(ResultChannel, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.recognize_channel_result))
                .build(),
        )
    }
}
