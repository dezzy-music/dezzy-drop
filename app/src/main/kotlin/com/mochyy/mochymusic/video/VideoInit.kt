// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video

import android.content.Context
import android.util.Log
import com.mochyy.mochymusic.video.innertube.YouTube
import com.mochyy.mochymusic.video.innertube.ChannelBrowseCache
import com.mochyy.mochymusic.video.platform.memory.DeviceTier
import com.mochyy.mochymusic.video.utils.cipher.CipherDeobfuscator
import com.mochyy.mochymusic.video.utils.cipher.PipePipeNsigDecoder
import com.mochyy.mochymusic.video.utils.potoken.VisitorIdentityStore
import com.mochyy.mochymusic.video.utils.potoken.WebPoTokenSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object VideoInit {
    private const val TAG = "VideoInit"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var appContext: Context
        private set

    fun start(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (DeviceTier(ctx).isSmallHeap) {
            YouTube.limitChannelBrowseChars(ChannelBrowseCache.SMALL_HEAP_MAX_CHARS)
        }
        scope.launch {
            runCatching { CipherDeobfuscator.initialize(ctx) }
                .onFailure { Log.w(TAG, "CipherDeobfuscator init failed: ${it.message}") }
            runCatching { PipePipeNsigDecoder.initialize(ctx) }
                .onFailure { Log.w(TAG, "PipePipeNsigDecoder init failed: ${it.message}") }
            runCatching {
                val store = VisitorIdentityStore(ctx)
                YouTube.onVisitorDataChanged = store::save
                WebPoTokenSession.bindIdentityStore(store)
                store.restore()?.let { YouTube.visitorData = it }
            }.onFailure { Log.w(TAG, "VisitorIdentityStore restore failed: ${it.message}") }
        }
    }
}
