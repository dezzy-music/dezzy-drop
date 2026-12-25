package com.mochyy.mochymusic.cast

import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal class CastLocks(context: Context, private val scope: CoroutineScope) {
    private val cpu = runCatching {
        context.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mochy:cast-cpu")
            ?.apply { setReferenceCounted(false) }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private val wifi = runCatching {
        context.applicationContext.getSystemService(WifiManager::class.java)
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "mochy:cast-wifi")
            ?.apply { setReferenceCounted(false) }
    }.getOrNull()

    private var renew: Job? = null
    private var paused: Job? = null

    fun keepAwake() {
        paused?.cancel()
        paused = null
        if (renew?.isActive == true) return
        runCatching { if (wifi?.isHeld == false) wifi.acquire() }
        renew = scope.launch {
            while (isActive) {
                runCatching { cpu?.acquire(10 * 60_000L) }
                delay(5 * 60_000L)
            }
        }
    }

    fun letSleepIfPaused() {
        if (renew?.isActive != true || paused?.isActive == true) return
        paused = scope.launch {
            delay(10 * 60_000L)
            release()
        }
    }

    fun release() {
        paused?.cancel()
        paused = null
        renew?.cancel()
        renew = null
        runCatching { if (cpu?.isHeld == true) cpu.release() }
        runCatching { if (wifi?.isHeld == true) wifi.release() }
    }
}
