package com.mochyy.mochymusic.movies

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** which live channel the tv is showing, so its page on the phone doesn't play it too */
object LiveOnTv {
    private val _url = MutableStateFlow<String?>(null)
    val url: StateFlow<String?> = _url.asStateFlow()

    /** channels are asked for as the phone's own player does, some turn down anything else */
    val headers: Map<String, String> = System.getProperty("http.agent")?.let { mapOf("User-Agent" to it) } ?: emptyMap()

    @Volatile private var release: (() -> Unit)? = null

    fun show(url: String, release: () -> Unit) {
        this.release = release
        _url.value = url
    }

    /** only its own channel: another one may have taken the tv already */
    fun clear(url: String) {
        _url.compareAndSet(url, null)
    }

    /** the tv lets go of the channel, which then goes on on the phone */
    fun backToPhone() {
        release?.invoke()
    }
}
