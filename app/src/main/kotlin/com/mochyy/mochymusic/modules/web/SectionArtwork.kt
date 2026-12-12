package com.mochyy.mochymusic.modules.web

import android.graphics.BitmapFactory
import android.net.Uri
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.mochyy.mochymusic.utils.await
import okhttp3.Request
import java.util.concurrent.TimeUnit

internal const val SectionArtworkScheme = "dezzy-section-art"

internal fun sectionArtwork(url: String?): String? = sectionMedia(url)?.let { safe ->
    Uri.Builder().scheme(SectionArtworkScheme).authority("image")
        .appendQueryParameter("url", safe).build().toString()
}

internal class SectionArtworkFetcher(private val url: String) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val bytes = artworkHttp.newCall(Request.Builder().url(url).build()).await().use { response ->
            if (!response.isSuccessful) return null
            response.peekBody(SectionResponseLimit.toLong() + 1).use { body ->
                if (body.contentLength() > SectionResponseLimit) return null
                body.bytes()
            }
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val largest = maxOf(options.outWidth, options.outHeight)
        if (largest !in 1..8192) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = maxOf(1, Integer.highestOneBit(largest / 512))
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        return ImageFetchResult(image.asImage(), isSampled = options.inSampleSize > 1, dataSource = DataSource.NETWORK)
    }

    class Factory : Fetcher.Factory<coil3.Uri> {
        override fun create(data: coil3.Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != SectionArtworkScheme) return null
            val url = Uri.parse(data.toString()).getQueryParameter("url")
            return sectionMedia(url)?.let(::SectionArtworkFetcher)
        }
    }

    companion object {
        private val artworkHttp by lazy { sectionMediaHttp.newBuilder().callTimeout(8, TimeUnit.SECONDS).build() }
    }
}
