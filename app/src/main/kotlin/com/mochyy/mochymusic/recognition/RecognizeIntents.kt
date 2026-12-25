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
    const val ScreenParty = "party"

    const val ActionStart = "com.mochyy.mochymusic.recognition.START"
    const val ActionPhone = "com.mochyy.mochymusic.recognition.PHONE"
    const val ExtraConsent = "recognition_consent"
    const val ActionCancel = "com.mochyy.mochymusic.recognition.CANCEL"

    private fun main(context: Context) = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun open(context: Context, historyId: Long): Intent = main(context).putExtra(ExtraId, historyId)

    // the app on the screen that asks for the microphone
    fun permission(context: Context): Intent = main(context).putExtra(ExtraScreen, ScreenPermission)

    // the app on the party mode's list
    fun party(context: Context): Intent = main(context).putExtra(ExtraScreen, ScreenParty)

    // plays the video when there is one, otherwise searches for the words
    fun play(context: Context, videoId: String?, query: String): Intent =
        main(context).putExtra(ExtraPlayVideo, videoId).putExtra(ExtraPlayQuery, query)

    // listening again from outside the app goes through the see-through page, which is what lets the microphone start
    fun again(context: Context): Intent =
        Intent(context, RecognizeTrampolineActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun startService(context: Context): Intent =
        Intent(context, RecognitionForegroundService::class.java).setAction(ActionStart)

    // listens to the other apps of this phone; [consent] is what android's own question gave back when the user said yes
    fun phoneService(context: Context, consent: Intent): Intent =
        Intent(context, RecognitionForegroundService::class.java).setAction(ActionPhone).putExtra(ExtraConsent, consent)

    fun cancelService(context: Context): Intent =
        Intent(context, RecognitionForegroundService::class.java).setAction(ActionCancel)
}
