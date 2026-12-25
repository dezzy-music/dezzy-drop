package com.mochyy.mochymusic.movies

import android.content.Context
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.ui.home.HomeExtensionChip
import com.lagradost.cloudstream3.ui.home.HomeExtensions
import com.lagradost.cloudstream3.ui.home.HomeExtensionsBridge
import com.lagradost.cloudstream3.ui.home.HomeExtensionsTexts
import com.mochyy.mochymusic.R
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** What the Dezzy Stream home needs from the included-extensions list; an empty list means nothing to show. */
internal object HomeExtensionsHost : HomeExtensionsBridge {
    private const val CHECK_TIMEOUT_MS = 6_000L

    override fun texts(context: Context) = HomeExtensionsTexts(
        all = context.getString(R.string.ext_all),
        cardTitle = context.getString(R.string.ext_card_title),
        cardBody = context.getString(R.string.ext_card_body),
        cardOk = context.getString(R.string.ext_card_ok),
        down = { name -> context.getString(R.string.ext_banner_down, name) },
    )

    override suspend fun chips(context: Context): List<HomeExtensionChip> {
        val on = IncludedExtensions.load(context).filter { IncludedExtensions.isOn(it.link) }
        if (on.isEmpty()) return emptyList()
        return coroutineScope {
            on.map { ext ->
                async {
                    val status = withTimeoutOrNull(CHECK_TIMEOUT_MS) { IncludedExtensions.check(ext.link) }
                    val folders = listOfNotNull(ext.link, status?.repository?.url).distinct()
                        .map { PluginManager.getPluginSanitizedFileName(it) }
                    HomeExtensionChip(
                        name = status?.repository?.name?.takeIf { it.isNotBlank() } ?: ext.name,
                        apiNames = HomeExtensions.apiNamesFor(folders),
                        failed = status == null || status.failed,
                    )
                }
            }.awaitAll()
        }
    }

    override fun cardPending(context: Context): Boolean =
        IncludedExtensions.load(context).isNotEmpty() && !IncludedExtensions.cardSeen(context)

    override fun markCardSeen(context: Context) = IncludedExtensions.markCardSeen(context)
}
