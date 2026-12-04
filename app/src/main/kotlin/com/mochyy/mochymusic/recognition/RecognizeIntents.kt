// RecognizeIntents.kt

package com.mochyy.mochymusic.recognition

import android.content.Context
import android.content.Intent
import com.mochyy.mochymusic.MainActivity

// the intents the notification, the bubble and the quick settings button hand around; MainActivity reads the extras
object RecognizeIntents {
    const val ExtraId = "recognition_id"
    const val ExtraScreen = "recognition_screen"
    const val ExtraPlayVideo = "recognition_play_video"
    const val ExtraPlayQuery = "recognition_play_query"
    const val ScreenPermission = "permission"

    const val ActionStart = "com.mochyy.mochymusic.recognition.START"
    const val ActionCancel = "com.mochyy.mochymusic.recognition.CANCEL"

    private fun main(context: Context) = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun open(context: Context, historyId: Long): Intent = main(context).putExtra(ExtraId, historyId)

    // the app on the screen that asks for the microphone
    fun permission(context: Context): Intent = main(context).putExtra(ExtraScreen, ScreenPermission)

    // plays the video when there is one, otherwise searches for the words
    fun play(context: Context, videoId: String?, query: String): Intent =
        main(context).putExtra(ExtraPlayVideo, videoId).putExtra(ExtraPlayQuery, query)

    // listening again from outside the app goes through the see-through page, which is what lets the microphone start
    fun again(context: Context): Intent =
        Intent(context, RecognizeTrampolineActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun startService(context: Context): Intent =
        Intent(context, RecognitionForegroundService::class.java).setAction(ActionStart)

    fun cancelService(context: Context): Intent =
        Intent(context, RecognitionForegroundService::class.java).setAction(ActionCancel)
}
