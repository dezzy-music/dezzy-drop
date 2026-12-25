// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Seal does not handle Pinterest still images; yt-dlp has no extractor for them. This is the old Dezzy
// downloader's still-image support, kept so Pinterest photos keep working.
package com.mochyy.mochymusic.downloader.seal

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.net.URI

data class SealPin(val title: String, val imageUrl: String)

object SealPins {
    private val watermark = Regex("""watermark|download_addr""", RegexOption.IGNORE_CASE)

    fun isPinterest(url: String): Boolean {
        val host = SealUrls.host(url)
        return host == "pinterest.com" || host.endsWith(".pinterest.com") || host == "pin.it"
    }

    /** Returns the original image of a photo Pin, or null for video Pins and other pages (yt-dlp handles those). */
    suspend fun inspect(url: String): SealPin? = withContext(Dispatchers.IO) {
        runCatching {
            val page = Jsoup.connect(url).timeout(10_000).maxBodySize(2_000_000).get()
            val pageHost = SealUrls.host(page.location())
            if (!(pageHost == "pinterest.com" || pageHost.endsWith(".pinterest.com")) ||
                !URI(page.location()).path.startsWith("/pin/")) return@runCatching null
            val type = page.selectFirst("meta[property=og:type]")?.attr("content").orEmpty()
            // Video Pins often also have an og:image poster.
            if ("video" in type || page.selectFirst("meta[property^=og:video]") != null ||
                page.data().contains("\"video_list\"")) return@runCatching null
            val image = page.selectFirst("meta[property=og:image]")?.attr("content") ?: return@runCatching null
            val imageHost = SealUrls.host(image)
            if (!(imageHost == "pinimg.com" || imageHost.endsWith(".pinimg.com")) || watermark.containsMatchIn(image)) {
                return@runCatching null
            }
            val original = image.replace(Regex("/(?:236|474|564|736)x/"), "/originals/")
            SealPin(page.selectFirst("meta[property=og:title]")?.attr("content").orEmpty().ifBlank { "Pinterest" }, original)
        }.getOrNull()
    }
}
