// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.datasource

import androidx.media3.datasource.DataSource

object GoogleVideoRequestPolicy {
    fun applyHeaders(builder: okhttp3.Request.Builder) = builder
    val defaultHeaders: Map<String, String> = emptyMap()
    fun headers(clientName: String? = null): Map<String, String> = emptyMap()
    fun userAgent(clientName: String? = null, vararg extra: Any?): String = "Mozilla/5.0"
}

class RefusedStreamRetryDataSource(
    private val upstream: DataSource,
) : DataSource by upstream {
    class Factory(private val upstreamFactory: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = upstreamFactory.createDataSource()
    }
}

object StreamHostFallback {
    fun fallbackUrl(url: String): String? = null
    fun markUnreachable(host: String) = Unit
}

class UnreachableHostRetryDataSource(
    private val upstream: DataSource,
) : DataSource by upstream {
    class Factory(private val upstreamFactory: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = upstreamFactory.createDataSource()
    }
}
