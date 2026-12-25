package com.mochyy.mochymusic.movies

import android.content.Context
import android.content.Intent
import com.lagradost.cloudstream3.MainActivity as CloudStreamActivity

// clear top: a Stream left open behind starts again, that is when it loads extensions installed meanwhile
internal fun openStream(context: Context) =
    context.startActivity(Intent(context, CloudStreamActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))

/** the CloudStream community's own list; opened in the browser, nothing of it comes with the app */
internal const val ExtensionsWiki = "https://cloudstream.miraheze.org/wiki/List_of_extensions"
