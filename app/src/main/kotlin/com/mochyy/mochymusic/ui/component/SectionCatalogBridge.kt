/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.component

import com.mochyy.mochymusic.modules.web.SectionSource
import com.mochyy.mochymusic.modules.web.WebModule
import com.mochyy.mochymusic.modules.web.sectionResults
import kotlinx.coroutines.CancellationException

internal data class SectionPagedOutcome<T>(
    val items: List<T>,
    val builtinError: Throwable? = null,
)

/**
 * Queries [sources] for one catalog page via [sectionResults], keeping module results if the
 * built-in source fails while also preserving [builtinError] so the caller keeps the page
 * cursor and surfaces Retry instead of silently ending the catalog.
 */
internal suspend fun <T> sectionPagedResults(
    sources: List<SectionSource>,
    builtin: suspend () -> List<T>,
    module: suspend (WebModule) -> List<T>,
): SectionPagedOutcome<T> = sectionPagedMerge(
    sources = sources,
    runAll = { eligible, runBuiltin, runModule ->
        sectionResults(eligible, runBuiltin, runModule)
    },
    builtin = builtin,
    module = module,
)

internal suspend fun <S, M, T> sectionPagedMerge(
    sources: List<S>,
    runAll: suspend (List<S>, suspend () -> List<T>, suspend (M) -> List<T>) -> List<T>,
    builtin: suspend () -> List<T>,
    module: suspend (M) -> List<T>,
): SectionPagedOutcome<T> {
    var builtinError: Throwable? = null
    val items = runAll(
        sources,
        {
            try {
                builtin()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                builtinError = e
                throw e
            }
        },
        module,
    )
    return SectionPagedOutcome(items = items, builtinError = builtinError)
}
