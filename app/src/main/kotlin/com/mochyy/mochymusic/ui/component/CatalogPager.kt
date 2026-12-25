/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.component

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal fun <S> pageSources(
    sources: List<S>,
    isFirstPage: Boolean,
    isModuleSource: (S) -> Boolean,
): List<S> = sources.filter { isFirstPage || !isModuleSource(it) }

internal data class CatalogPageResult<Item, Cursor>(
    val items: List<Item>,
    val nextCursor: Cursor?,
    val totalCount: Int? = null,
    val reachedDepthLimit: Boolean = false,
    val partialError: Throwable? = null,
)

internal data class PagedCatalogState<Item, Cursor>(
    val items: List<Item> = emptyList(),
    val nextCursor: Cursor? = null,
    val hasMore: Boolean = false,
    val loadingInitial: Boolean = true,
    val loadingMore: Boolean = false,
    val error: Boolean = false,
    val lastError: Throwable? = null,
    val totalCount: Int? = null,
    val reachedDepthLimit: Boolean = false,
    val stoppedForEmptyLimit: Boolean = false,
    val filterKey: Any? = null,
)

/**
 * Pure Kotlin paginated catalog controller.
 * - Cancels in-flight loads when filters change.
 * - Deduplicates items by [itemId].
 * - Preserves already loaded items when a later page (or partial built-in page) fails so [retry] resumes from that cursor.
 * - Advances across consecutive empty filtered pages up to [maxConsecutiveEmptyPages] per batch and [maxTotalEmptyPages] total.
 */
internal class PagedCatalogController<Item, Cursor>(
    private val scope: CoroutineScope,
    private val itemId: (Item) -> String,
    private val maxConsecutiveEmptyPages: Int = 5,
    private val maxTotalEmptyPages: Int = 25,
) {
    private val _state = MutableStateFlow(PagedCatalogState<Item, Cursor>())
    val state: StateFlow<PagedCatalogState<Item, Cursor>> = _state.asStateFlow()

    private val seenIds = LinkedHashSet<String>()
    private var activeJob: Job? = null
    private var activeFetch: (suspend (Cursor) -> CatalogPageResult<Item, Cursor>)? = null
    private var activeInitialCursor: Cursor? = null
    private var generation = 0L
    private var totalEmptyPages = 0

    fun ensureLoaded(
        filterKey: Any?,
        initialCursor: Cursor,
        fetch: suspend (Cursor) -> CatalogPageResult<Item, Cursor>,
    ) {
        val current = _state.value
        if (current.filterKey == filterKey && activeFetch != null &&
            (current.items.isNotEmpty() || current.loadingInitial || current.error || !current.hasMore || current.stoppedForEmptyLimit)
        ) {
            return
        }
        resetAndLoad(filterKey, initialCursor, fetch)
    }

    fun resetAndLoad(
        filterKey: Any?,
        initialCursor: Cursor,
        fetch: suspend (Cursor) -> CatalogPageResult<Item, Cursor>,
    ) {
        activeJob?.cancel()
        val myGen = ++generation
        seenIds.clear()
        totalEmptyPages = 0
        activeFetch = fetch
        activeInitialCursor = initialCursor
        _state.value = PagedCatalogState(
            items = emptyList(),
            nextCursor = initialCursor,
            hasMore = true,
            loadingInitial = true,
            loadingMore = false,
            error = false,
            lastError = null,
            totalCount = null,
            reachedDepthLimit = false,
            stoppedForEmptyLimit = false,
            filterKey = filterKey,
        )
        activeJob = scope.launch {
            runPageLoop(myGen, initialCursor, isInitial = true, fetch = fetch)
        }
    }

    fun loadNext() {
        val current = _state.value
        val fetch = activeFetch ?: return
        val cursor = current.nextCursor ?: return
        if (current.loadingInitial || current.loadingMore || current.error || !current.hasMore || current.stoppedForEmptyLimit) return

        val myGen = generation
        totalEmptyPages = 0
        _state.value = current.copy(loadingMore = true, error = false, lastError = null)
        activeJob = scope.launch {
            runPageLoop(myGen, cursor, isInitial = false, fetch = fetch)
        }
    }

    fun continueLoading() {
        val current = _state.value
        val fetch = activeFetch ?: return
        val cursor = current.nextCursor ?: return
        if (current.loadingInitial || current.loadingMore || current.error || !current.hasMore) return

        val myGen = generation
        totalEmptyPages = 0
        _state.value = current.copy(
            loadingInitial = current.items.isEmpty(),
            loadingMore = current.items.isNotEmpty(),
            error = false,
            lastError = null,
            stoppedForEmptyLimit = false,
        )
        activeJob = scope.launch {
            runPageLoop(myGen, cursor, isInitial = current.items.isEmpty(), fetch = fetch)
        }
    }

    fun retry() {
        val current = _state.value
        val fetch = activeFetch ?: return
        if (current.loadingInitial || current.loadingMore) return
        val cursor = current.nextCursor
        if (current.items.isEmpty() && (cursor == null || cursor == activeInitialCursor)) {
            val initial = activeInitialCursor ?: return
            resetAndLoad(current.filterKey, initial, fetch)
            return
        }
        if (cursor == null) return
        val myGen = generation
        totalEmptyPages = 0
        _state.value = current.copy(
            loadingInitial = current.items.isEmpty(),
            loadingMore = current.items.isNotEmpty(),
            error = false,
            lastError = null,
            stoppedForEmptyLimit = false,
        )
        activeJob = scope.launch {
            runPageLoop(myGen, cursor, isInitial = current.items.isEmpty(), fetch = fetch)
        }
    }

    private suspend fun runPageLoop(
        myGen: Long,
        startCursor: Cursor,
        isInitial: Boolean,
        fetch: suspend (Cursor) -> CatalogPageResult<Item, Cursor>,
    ) {
        var cursor: Cursor? = startCursor
        var attempts = 0
        val collected = mutableListOf<Item>()
        var lastTotal: Int? = _state.value.totalCount
        var depthLimit = _state.value.reachedDepthLimit
        var partialErr: Throwable? = null

        try {
            while (cursor != null && attempts < maxConsecutiveEmptyPages && totalEmptyPages < maxTotalEmptyPages) {
                attempts++
                val reply = fetch(cursor)
                if (myGen != generation) return
                lastTotal = reply.totalCount ?: lastTotal
                depthLimit = depthLimit || reply.reachedDepthLimit
                val beforeCount = collected.size
                for (item in reply.items) {
                    val id = itemId(item)
                    if (seenIds.add(id)) {
                        collected.add(item)
                    }
                }
                if (reply.partialError != null) {
                    partialErr = reply.partialError
                    break
                }
                cursor = reply.nextCursor
                if (collected.size > beforeCount) {
                    totalEmptyPages = 0
                    break
                } else {
                    totalEmptyPages++
                }
            }
            if (myGen != generation) return
            val current = _state.value
            if (partialErr != null) {
                _state.value = current.copy(
                    items = if (isInitial) collected else current.items + collected,
                    nextCursor = cursor,
                    hasMore = cursor != null,
                    loadingInitial = false,
                    loadingMore = false,
                    error = true,
                    lastError = partialErr,
                    totalCount = lastTotal,
                    reachedDepthLimit = depthLimit,
                    stoppedForEmptyLimit = false,
                )
                return
            }
            val hitBatchEmptyCap = collected.isEmpty() && cursor != null
            _state.value = current.copy(
                items = if (isInitial) collected else current.items + collected,
                nextCursor = cursor,
                hasMore = cursor != null,
                loadingInitial = false,
                loadingMore = false,
                error = false,
                lastError = null,
                totalCount = lastTotal,
                reachedDepthLimit = depthLimit,
                stoppedForEmptyLimit = hitBatchEmptyCap,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (myGen != generation) return
            val current = _state.value
            _state.value = current.copy(
                items = if (collected.isNotEmpty()) {
                    if (isInitial) collected else current.items + collected
                } else {
                    current.items
                },
                nextCursor = cursor,
                hasMore = cursor != null,
                loadingInitial = false,
                loadingMore = false,
                error = true,
                lastError = e,
                totalCount = lastTotal,
                reachedDepthLimit = depthLimit,
                stoppedForEmptyLimit = false,
            )
        }
    }
}
