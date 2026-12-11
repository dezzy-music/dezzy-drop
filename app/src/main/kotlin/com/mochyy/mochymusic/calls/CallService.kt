// CallService.kt: the foreground service of voice and video calls (type phoneCall, plus microphone while talking and camera while the camera is on). It runs in two cases:
//  - the person turned on "Receive calls": a quiet notice, and the call messages keep arriving while Dezzy is closed;
//  - a call is going on (ringing, calling, talking): the notice becomes the call's, with Answer / Decline / Hang up.
// When neither is true any more, it stops.

package com.mochyy.mochymusic.calls

import com.mochyy.mochymusic.social.SocialFeatures

import android.Manifest
import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class CallService : Service() {
    @Inject lateinit var manager: CallManager
    @Inject lateinit var settings: CallSettings

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching: Job? = null
    private var foreground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!SocialFeatures.Enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Android wants startForeground soon after startForegroundService: the first notice is built from what is true now
        val ok = goForeground(manager.ui.value.state != CallState.IDLE && manager.ui.value.state != CallState.ENDED, noticeFor(manager.ui.value, receiving = true), manager.ui.value.cameraOn)
        if (!ok) {
            stopSelf()
            return START_NOT_STICKY
        }
        manager.setServiceRunning(true)
        if (watching == null) watch()
        return START_NOT_STICKY
    }

    private fun watch() {
        watching = scope.launch {
            combine(manager.ui, settings.receive) { ui, receive -> ui to receive }.collect { (ui, receive) ->
                val inCall = ui.state != CallState.IDLE && ui.state != CallState.ENDED
                when {
                    inCall -> goForeground(true, noticeFor(ui, receive), ui.cameraOn)
                    receive -> goForeground(false, noticeFor(ui, true))
                    else -> {
                        // nothing to do any more: the notice goes away and the service ends
                        ServiceCompat.stopForeground(this@CallService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        foreground = false
                        stopSelf()
                    }
                }
            }
        }
    }

    private fun noticeFor(ui: CallUi, receiving: Boolean): Notification {
        val peer = ui.peer
        val callId = ui.callId
        return when {
            peer != null && callId != null && ui.state == CallState.INCOMING -> CallNotifications.incoming(this, callId, manager.nameOf(peer), ui.video)
            peer != null && callId != null && ui.state != CallState.IDLE && ui.state != CallState.ENDED ->
                CallNotifications.ongoing(this, callId, manager.nameOf(peer), ui.connectedAtWall)
            else -> CallNotifications.listening(this).also { if (!receiving) Timber.tag("Calls").d("service without a reason to stay") }
        }
    }

    /** Puts (or updates) the notice as the service's. False when Android does not let this service run now. */
    private fun goForeground(inCall: Boolean, notification: Notification, camera: Boolean = false): Boolean {
        var base = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) base = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        var type = base
        // the microphone type only while talking, and only with the permission: asking for it without it would stop the service
        val withMic = inCall && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (withMic) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        // the camera type only while the camera is on, and only with its permission, for the same reason
        val withCamera = inCall && camera && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (withCamera) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        // if Android refuses, step back: without the camera, then phone call only
        val attempts = buildList {
            add(type)
            if (withCamera) add(type and ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA.inv())
            if (withMic || withCamera) add(base)
        }.distinct()
        var firstError: Throwable? = null
        for (attempt in attempts) {
            val result = runCatching { ServiceCompat.startForeground(this, CallNotifications.ServiceNoticeId, notification, attempt) }
            if (result.isSuccess) {
                foreground = true
                return true
            }
            if (firstError == null) firstError = result.exceptionOrNull()
        }
        Timber.tag("Calls").w("The call service could not go to the foreground: ${firstError?.javaClass?.simpleName}")
        return foreground
    }

    override fun onDestroy() {
        manager.setServiceRunning(false)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Starts the service (from the screen, a ringing call or the switch). Never throws: Android may refuse in the background. */
        fun start(context: Context) {
            if (!SocialFeatures.Enabled) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, CallService::class.java)) }
                .onFailure { Timber.tag("Calls").i("call service not started: ${it.javaClass.simpleName}") }
        }
    }
}

/** Decline / Hang up buttons of the call notice. */
@AndroidEntryPoint
class CallActionReceiver : BroadcastReceiver() {
    @Inject lateinit var manager: CallManager

    override fun onReceive(context: Context, intent: Intent) {
        if (!SocialFeatures.Enabled) return
        when (intent.action) {
            CallNotifications.ActionDecline -> manager.decline()
            CallNotifications.ActionHangUp -> manager.hangUp()
        }
    }
}

/**
 * After a restart the service comes back only when "Receive calls" was on. On Android 15 and newer the system does not let a
 * phone-call service start from here; then it starts the next time Dezzy is opened (the app does it when it sees the switch on).
 */
class CallBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!SocialFeatures.Enabled) return
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val on = runCatching { context.dataStore[CallReceiveKey] == true }.getOrDefault(false)
        if (on) CallService.start(context)
    }
}
