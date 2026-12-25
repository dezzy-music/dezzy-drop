// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Seal's cookie flow: log in inside a WebView, read the WebView's cookie database, and write a Netscape
// cookies file for yt-dlp. The file lives in the app's private folder and its content is never logged.
package com.mochyy.mochymusic.downloader.seal

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.webkit.CookieManager
import java.io.File

object SealCookies {
    const val COOKIE_HEADER = "# Netscape HTTP Cookie File\n# Made by the Dezzy downloader WebView\n"
    const val PROFILE_ID = "cookie_profile_id"

    private data class Cookie(
        val domain: String,
        val name: String,
        val value: String,
        val path: String,
        val secure: Boolean,
        val expiry: Long,
    ) {
        // Fields cannot hold tabs or line breaks, otherwise a cookie could inject extra lines.
        private fun String.field() = filterNot { it == '\t' || it == '\n' || it == '\r' }
        fun toNetscape(): String = listOf(
            domain.field(), "TRUE", path.field().ifEmpty { "/" }, secure.toString().uppercase(), expiry.toString(),
            name.field(), value.field(),
        ).joinToString("\t")
    }

    /** Chrome stores expiry as microseconds since 1601; yt-dlp wants seconds since 1970 (0 for session). */
    private fun toUnixSeconds(chromeMicros: Long): Long =
        if (chromeMicros <= 0) 0 else (chromeMicros / 1_000_000 - 11_644_473_600L).coerceAtLeast(0)

    /** Reads what the WebView saved. Seal: getCookieListFromDatabase. */
    fun readFromWebView(context: Context): Result<String> = runCatching {
        CookieManager.getInstance().run {
            if (!hasCookies()) error("There are no cookies yet")
            flush()
        }
        val database = SQLiteDatabase.openDatabase(
            File(context.applicationContext.dataDir, "app_webview/Default/Cookies").absolutePath, null,
            SQLiteDatabase.OPEN_READONLY,
        )
        val list = ArrayList<Cookie>()
        database.use { db ->
            db.query(
                "cookies", arrayOf("host_key", "expires_utc", "path", "name", "value", "is_secure"),
                null, null, null, null, null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val hostKey = cursor.getString(0).orEmpty()
                    if (hostKey.isEmpty()) continue
                    list += Cookie(
                        domain = if (hostKey[0] != '.') ".$hostKey" else hostKey,
                        name = cursor.getString(3).orEmpty(), value = cursor.getString(4).orEmpty(),
                        path = cursor.getString(2).orEmpty(), secure = cursor.getLong(5) == 1L,
                        expiry = toUnixSeconds(cursor.getLong(1)),
                    )
                }
            }
        }
        list.fold(StringBuilder(COOKIE_HEADER)) { acc, cookie -> acc.append(cookie.toNetscape()).append('\n') }.toString()
    }

    /** Makes this profile the cookies file yt-dlp reads. */
    fun activate(context: Context, profile: CookieProfile) {
        SealEngine.cookiesFile(context).writeText(profile.content)
        SealPrefs.putInt(PROFILE_ID, profile.id)
    }

    fun clearAll(context: Context) {
        SealEngine.clearCookies(context)
        SealPrefs.putBoolean(SealKeys.COOKIES, false)
        SealPrefs.putInt(PROFILE_ID, 0)
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
    }
}
