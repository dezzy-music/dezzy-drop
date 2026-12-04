// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.error

object PlayerDiagnostics {
    fun recordPoTokenEvent(event: String, detail: String? = null) = Unit
    fun log(tag: String, message: String) = Unit
    fun logWarning(tag: String, message: String, error: Throwable? = null) = Unit
}

enum class StreamDenialKind {
    NONE,
    FORBIDDEN,
    UNPLAYABLE,
    LOGIN_REQUIRED,
    AGE_RESTRICTED,
    GEO_RESTRICTED,
    TOKEN_REJECTED,
    URL_EXPIRED,
    UNKNOWN,
}

object StreamDenialClassifier {
    fun classify(code: Int?, message: String? = null): StreamDenialKind = StreamDenialKind.NONE
    fun clientOf(url: String): String? = null
    fun expiresInSeconds(url: String, nowSeconds: Long): Long? = null
    fun itagOf(url: String): String? = null
}
