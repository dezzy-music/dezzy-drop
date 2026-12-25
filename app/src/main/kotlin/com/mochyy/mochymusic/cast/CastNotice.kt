// CastNotice.kt: the small standing notification that says which device the song is sounding on, with "Change" and "Disconnect". The music
// notification keeps its own controls; this one only exists while something is being cast and goes away by itself.

package com.mochyy.mochymusic.cast

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.movies.FilmDevicesActivity
import com.mochyy.mochymusic.playback.CastConnectionHandler
import com.mochyy.mochymusic.playback.MusicService
import com.mochyy.mochymusic.utils.AppIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

internal object CastNotice {
    const val ActionDisconnect = "com.mochyy.mochymusic.cast.DISCONNECT"
    private const val Channel = "cast_now"
    private const val Id = 7314

    private data class Shown(val name: String, val reconnecting: Boolean, val failed: Boolean)

    fun follow(service: MusicService, scope: CoroutineScope, handler: CastConnectionHandler) {
        // one left over from an app that was killed says something that is no longer true
        hide(service)
        scope.launch {
            combine(handler.isCasting, handler.isReconnecting, handler.castDeviceName, handler.castFailed) { casting, again, name, failed ->
                if (casting || again) Shown(name.orEmpty(), again, failed) else null
            }.distinctUntilChanged().collect { if (it == null) hide(service) else show(service, it) }
        }
    }

    fun hide(context: Context) = NotificationManagerCompat.from(context).cancel(Id)

    private fun show(context: Context, shown: Shown) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(Channel, context.getString(R.string.dispositivos_btn_desc), NotificationManager.IMPORTANCE_LOW)
                    .apply { setShowBadge(false) },
            )
        }
        val name = shown.name.ifBlank { context.getString(R.string.ps_device_cast_device) }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val change = PendingIntent.getActivity(
            context, 0, Intent(context, FilmDevicesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags,
        )
        val stop = PendingIntent.getService(context, 0, Intent(context, MusicService::class.java).setAction(ActionDisconnect), flags)
        val text = when {
            shown.reconnecting -> context.getString(R.string.cast_reconnecting, name)
            shown.failed -> context.getString(R.string.cast_tv_external_failed, name)
            else -> context.getString(R.string.dispositivos_notice_text)
        }
        val builder = NotificationCompat.Builder(context, Channel)
        AppIcons.applySmallIcon(builder, context)
        builder.setContentTitle(context.getString(R.string.dispositivos_notice_title, name))
            .setContentText(text)
            .setContentIntent(change)
            .addAction(R.drawable.cast, context.getString(R.string.dispositivos_notice_change), change)
            .addAction(R.drawable.close, context.getString(R.string.disconnect), stop)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
        // the permission can be taken away between the check and here
        runCatching { manager.notify(Id, builder.build()) }
    }
}
