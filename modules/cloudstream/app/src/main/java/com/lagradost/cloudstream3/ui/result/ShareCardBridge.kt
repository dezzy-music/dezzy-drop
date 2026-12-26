package com.lagradost.cloudstream3.ui.result

import android.content.Context

/** What the host's share card may know about a film or series: never the address, the source's name or any header. */
class ShareCardInfo(
    val title: String,
    val year: String?,
    val duration: String?,
    val rating: String?,
    /** a poster that loads without headers, or null */
    val poster: String?,
)

/**
 * Set by the host. With no bridge (or when it says no) the share button keeps sending the text link it always did.
 */
object ShareCardBridge {
    @Volatile
    var open: ((Context, ShareCardInfo) -> Boolean)? = null
}
