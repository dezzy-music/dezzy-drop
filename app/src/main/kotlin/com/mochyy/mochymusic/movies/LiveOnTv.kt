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

    /** false while the tv is still opening it */
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    /** a channel the tv couldn't open, and why (a text's id) */
    class Failure(val url: String, val text: Int)

    private val _failure = MutableStateFlow<Failure?>(null)
    val failure: StateFlow<Failure?> = _failure.asStateFlow()

    /** the channel whose page is on screen */
    @Volatile var watching: String? = null

    @Volatile private var release: (() -> Unit)? = null

    fun show(url: String, release: () -> Unit) {
        this.release = release
        _playing.value = false
        _failure.value = null
        _url.value = url
    }

    fun nowPlaying(url: String) {
        if (_url.value == url) _playing.value = true
    }

    /** true when the channel's own page is there to say it, else it has to be told another way */
    fun fail(url: String, text: Int): Boolean {
        if (watching != url) return false
        _failure.value = Failure(url, text)
        return true
    }

    fun forgetFailure() {
        _failure.value = null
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
