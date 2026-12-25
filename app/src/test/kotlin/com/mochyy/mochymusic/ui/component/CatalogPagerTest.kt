package com.mochyy.mochymusic.ui.component

import com.mochyy.mochymusic.audiobook.ArchiveDuration
import com.mochyy.mochymusic.podcast.parseFyydSearchPage
import com.mochyy.mochymusic.radio.RadioCatalogCursor
import com.mochyy.mochymusic.radio.RadioSearchBranch
import com.mochyy.mochymusic.radio.RadioStation
import com.mochyy.mochymusic.radio.mergeRadioSearchBranches
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CatalogPagerTest {

    private suspend fun awaitIdle(controller: PagedCatalogController<*, *>) {
        repeat(200) {
            val s = controller.state.value
            if (!s.loadingInitial && !s.loadingMore) return
            delay(5)
        }
        error("Catalog controller did not settle in time: ${controller.state.value}")
    }

    @Test
    fun deduplicatesAcrossAndWithinPages() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val controller = PagedCatalogController<String, Int>(scope, itemId = { it })
            controller.resetAndLoad("all", 1) { page ->
                when (page) {
                    1 -> CatalogPageResult(listOf("a", "b", "a", "c"), nextCursor = 2)
                    2 -> CatalogPageResult(listOf("b", "d", "c", "e"), nextCursor = null)
                    else -> error("Unexpected page $page")
                }
            }
            awaitIdle(controller)
            assertEquals(listOf("a", "b", "c"), controller.state.value.items)
            assertTrue(controller.state.value.hasMore)

            controller.loadNext()
            awaitIdle(controller)
            assertEquals(listOf("a", "b", "c", "d", "e"), controller.state.value.items)
            assertFalse(controller.state.value.hasMore)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun stopsAtEndOfListAndIgnoresExtraLoadNext() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var fetchCalls = 0
            val controller = PagedCatalogController<String, Int>(scope, itemId = { it })
            controller.resetAndLoad("all", 1) { page ->
                fetchCalls++
                when (page) {
                    1 -> CatalogPageResult(listOf("1", "2"), nextCursor = 2)
                    2 -> CatalogPageResult(listOf("3"), nextCursor = null)
                    else -> error("Should not fetch page $page")
                }
            }
            awaitIdle(controller)
            controller.loadNext()
            awaitIdle(controller)
            assertEquals(listOf("1", "2", "3"), controller.state.value.items)
            assertFalse(controller.state.value.hasMore)
            assertNull(controller.state.value.nextCursor)

            controller.loadNext()
            awaitIdle(controller)
            assertEquals(2, fetchCalls)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun page3FailurePreservesLoadedItemsAndRetryResumesPage3() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val requestedPages = mutableListOf<Int>()
            var failPage3 = true
            val controller = PagedCatalogController<String, Int>(scope, itemId = { it })
            controller.resetAndLoad("catalog", 1) { page ->
                requestedPages.add(page)
                when (page) {
                    1 -> CatalogPageResult(listOf("p1a", "p1b"), nextCursor = 2)
                    2 -> CatalogPageResult(listOf("p2a", "p2b"), nextCursor = 3)
                    3 -> if (failPage3) throw IOException("Page 3 error") else CatalogPageResult(listOf("p3a"), nextCursor = null)
                    else -> error("Unexpected page $page")
                }
            }
            awaitIdle(controller)
            controller.loadNext() // page 2
            awaitIdle(controller)
            controller.loadNext() // page 3 fails
            awaitIdle(controller)

            val failed = controller.state.value
            assertTrue(failed.error)
            assertFalse(failed.loadingMore)
            assertTrue(failed.hasMore)
            assertEquals(3, failed.nextCursor)
            assertEquals(listOf("p1a", "p1b", "p2a", "p2b"), failed.items)

            failPage3 = false
            controller.retry()
            awaitIdle(controller)

            val recovered = controller.state.value
            assertFalse(recovered.error)
            assertFalse(recovered.hasMore)
            assertEquals(listOf("p1a", "p1b", "p2a", "p2b", "p3a"), recovered.items)
            assertEquals(listOf(1, 2, 3, 3), requestedPages)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun filterChangeMidFlightCancelsPreviousLoadAndDropsStaleResults() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val filterAGate = CompletableDeferred<Unit>()
            val filterACancelled = CompletableDeferred<Boolean>()
            val controller = PagedCatalogController<String, Int>(scope, itemId = { it })

            controller.resetAndLoad("filterA", 1) {
                try {
                    filterAGate.await()
                    CatalogPageResult(listOf("staleA"), nextCursor = 2)
                } catch (t: Throwable) {
                    filterACancelled.complete(true)
                    throw t
                }
            }

            // Give filterA coroutine a moment to suspend on gate, then switch to filterB
            delay(20)
            controller.resetAndLoad("filterB", 1) {
                CatalogPageResult(listOf("freshB1", "freshB2"), nextCursor = null)
            }
            awaitIdle(controller)
            filterAGate.complete(Unit)

            assertTrue(filterACancelled.await())
            assertEquals("filterB", controller.state.value.filterKey)
            assertEquals(listOf("freshB1", "freshB2"), controller.state.value.items)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun durationFilterAdvancesPastEmptyPageUpToLimit() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val pageDurations = mapOf(
                1 to listOf("long1" to 20_000_000L, "long2" to 25_000_000L), // none < 1h
                2 to listOf("short1" to 1_800_000L, "long3" to 9_000_000L),  // short1 matches Short
                3 to listOf("short2" to 2_400_000L),
            )
            val fetchedPages = mutableListOf<Int>()
            val controller = PagedCatalogController<String, Int>(
                scope = scope,
                itemId = { it },
                maxConsecutiveEmptyPages = 5,
            )
            controller.resetAndLoad("short", 1) { page ->
                fetchedPages.add(page)
                val raw = pageDurations[page].orEmpty()
                val matches = raw.filter { (_, ms) -> ArchiveDuration.Short.includes(ms) }.map { it.first }
                val next = if (page < 3) page + 1 else null
                CatalogPageResult(matches, nextCursor = next)
            }
            awaitIdle(controller)
            assertEquals(listOf(1, 2), fetchedPages)
            assertEquals(listOf("short1"), controller.state.value.items)
            assertTrue(controller.state.value.hasMore)
            assertEquals(3, controller.state.value.nextCursor)

            // Also verify maxTotalEmptyPages pauses without losing the cursor, and continueLoading() resets totalEmptyPages:
            val cappedOnTotal = PagedCatalogController<String, Int>(
                scope = scope,
                itemId = { it },
                maxConsecutiveEmptyPages = 10,
                maxTotalEmptyPages = 5,
            )
            var emptyFetchCount = 0
            cappedOnTotal.resetAndLoad("empty", 1) { page ->
                emptyFetchCount++
                val items = if (page == 6) listOf("found_on_6") else emptyList()
                CatalogPageResult(items, nextCursor = page + 1)
            }
            awaitIdle(cappedOnTotal)
            assertEquals(5, emptyFetchCount)
            assertTrue(cappedOnTotal.state.value.items.isEmpty())
            assertTrue(cappedOnTotal.state.value.hasMore)
            assertTrue(cappedOnTotal.state.value.stoppedForEmptyLimit)
            assertEquals(6, cappedOnTotal.state.value.nextCursor)

            // User taps "Seguir buscando": resets totalEmptyPages and finds page 6
            cappedOnTotal.continueLoading()
            awaitIdle(cappedOnTotal)
            assertEquals(6, emptyFetchCount)
            assertEquals(listOf("found_on_6"), cappedOnTotal.state.value.items)
            assertTrue(cappedOnTotal.state.value.hasMore)
            assertFalse(cappedOnTotal.state.value.stoppedForEmptyLimit)
            assertEquals(7, cappedOnTotal.state.value.nextCursor)

            // And if a match appears within total cap, continueLoading() finds it!
            val findsLater = PagedCatalogController<String, Int>(
                scope = scope,
                itemId = { it },
                maxConsecutiveEmptyPages = 2,
                maxTotalEmptyPages = 6,
            )
            findsLater.resetAndLoad("find5", 1) { page ->
                val items = if (page == 4) listOf("match_p4") else emptyList()
                CatalogPageResult(items, nextCursor = page + 1)
            }
            awaitIdle(findsLater)
            assertTrue(findsLater.state.value.items.isEmpty())
            assertTrue(findsLater.state.value.hasMore)
            assertTrue(findsLater.state.value.stoppedForEmptyLimit)

            findsLater.continueLoading()
            awaitIdle(findsLater)
            assertEquals(listOf("match_p4"), findsLater.state.value.items)
            assertTrue(findsLater.state.value.hasMore)
            assertFalse(findsLater.state.value.stoppedForEmptyLimit)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun moduleSourcesWithoutPaginationAreRequestedOnlyOnce() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            data class FakeSource(val id: String, val isModule: Boolean)
            val sources = listOf(
                FakeSource("mod_1", isModule = true),
                FakeSource("local", isModule = false),
                FakeSource("mod_2", isModule = true),
            )
            var mod1Calls = 0
            var mod2Calls = 0
            var builtinCalls = 0

            val controller = PagedCatalogController<String, Int>(scope, itemId = { it })
            controller.resetAndLoad("sources", 1) { page ->
                val eligible = pageSources(sources, isFirstPage = page == 1) { it.isModule }
                val items = eligible.flatMap { src ->
                    when (src.id) {
                        "mod_1" -> {
                            mod1Calls++
                            listOf("m1_a", "m1_b")
                        }
                        "mod_2" -> {
                            mod2Calls++
                            listOf("m2_a")
                        }
                        else -> {
                            builtinCalls++
                            listOf("builtin_p${page}_1", "builtin_p${page}_2")
                        }
                    }
                }
                CatalogPageResult(items, nextCursor = if (page < 3) page + 1 else null)
            }
            awaitIdle(controller)
            controller.loadNext() // page 2
            awaitIdle(controller)
            controller.loadNext() // page 3
            awaitIdle(controller)

            assertEquals(1, mod1Calls)
            assertEquals(1, mod2Calls)
            assertEquals(3, builtinCalls)
            assertEquals(
                listOf(
                    "m1_a", "m1_b", "builtin_p1_1", "builtin_p1_2", "m2_a",
                    "builtin_p2_1", "builtin_p2_2",
                    "builtin_p3_1", "builtin_p3_2",
                ),
                controller.state.value.items,
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun radioSearchBranchesPaginateIndependentlyUntilAllThreeFinish() {
        fun st(id: String, clicks: Int) = RadioStation(
            id = id,
            name = "Station $id",
            lastCheckOk = 1,
            clicks = clicks,
        )

        // Page 1: name finishes (<2 items), state & tag still have more (2 items each for pageSize=2)
        val p1 = mergeRadioSearchBranches(
            name = RadioSearchBranch(listOf(st("n1", 10)), rawCount = 1),
            state = RadioSearchBranch(listOf(st("s1", 30), st("n1", 10)), rawCount = 2),
            tag = RadioSearchBranch(listOf(st("t1", 20), st("t2", 5)), rawCount = 2),
            prevCursor = RadioCatalogCursor(),
            pageSize = 2,
        )
        assertEquals(listOf("s1", "t1", "n1", "t2"), p1.stations.map { it.id })
        val c1 = p1.nextCursor
        assertNotNull(c1)
        assertTrue(c1!!.nameDone)
        assertFalse(c1.stateDone)
        assertFalse(c1.tagDone)
        assertEquals(2, c1.stateOffset)
        assertEquals(2, c1.tagOffset)

        // Page 2: state finishes (0 raw), tag still has more (2 raw)
        val p2 = mergeRadioSearchBranches(
            name = null,
            state = RadioSearchBranch(emptyList(), rawCount = 0),
            tag = RadioSearchBranch(listOf(st("t3", 15), st("t4", 12)), rawCount = 2),
            prevCursor = c1,
            pageSize = 2,
        )
        val c2 = p2.nextCursor
        assertNotNull(c2)
        assertTrue(c2!!.nameDone)
        assertTrue(c2.stateDone)
        assertFalse(c2.tagDone)
        assertEquals(4, c2.tagOffset)

        // Page 3: tag finishes (1 raw) -> nextCursor becomes null
        val p3 = mergeRadioSearchBranches(
            name = null,
            state = null,
            tag = RadioSearchBranch(listOf(st("t5", 1)), rawCount = 1),
            prevCursor = c2,
            pageSize = 2,
        )
        assertEquals(listOf("t5"), p3.stations.map { it.id })
        assertNull(p3.nextCursor)
    }

    @Test
    fun partialFailureKeepsModuleItemsAndRetriesSamePage() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            data class FakeSource(val id: String, val isModule: Boolean)
            val sources = listOf(
                FakeSource("mod_1", isModule = true),
                FakeSource("builtin", isModule = false),
            )
            var failBuiltin = true
            val pageCalls = mutableListOf<Int>()
            val controller = PagedCatalogController<String, Int>(scope, itemId = { it })

            controller.resetAndLoad("partial", 1) { page ->
                pageCalls.add(page)
                val eligible = pageSources(sources, isFirstPage = page == 1) { it.isModule }
                val outcome = sectionPagedMerge<FakeSource, FakeSource, String>(
                    sources = eligible,
                    runAll = { srcs, runBuiltin, runModule ->
                        val results = srcs.map { s ->
                            runCatching {
                                if (s.isModule) runModule(s) else runBuiltin()
                            }
                        }
                        if (results.all { it.isFailure }) throw results.first().exceptionOrNull()!!
                        results.flatMap { it.getOrDefault(emptyList()) }
                    },
                    builtin = {
                        if (failBuiltin) throw IOException("Built-in timeout")
                        when (page) {
                            1 -> listOf("b_p1_1", "b_p1_2")
                            2 -> listOf("b_p2_1")
                            else -> emptyList()
                        }
                    },
                    module = { listOf("m_1", "m_2") },
                )
                val next = if (outcome.builtinError != null) page else if (page == 1) 2 else null
                CatalogPageResult(
                    items = outcome.items,
                    nextCursor = next,
                    partialError = outcome.builtinError,
                )
            }
            awaitIdle(controller)

            // Module succeeded while built-in failed: module items are kept, error is surfaced, cursor stays on page 1
            val partialState = controller.state.value
            assertEquals(listOf("m_1", "m_2"), partialState.items)
            assertTrue(partialState.error)
            assertTrue(partialState.hasMore)
            assertEquals(1, partialState.nextCursor)

            // Retry repeats page 1 and appends built-in items without duplicating module items
            failBuiltin = false
            controller.retry()
            awaitIdle(controller)

            val afterRetry = controller.state.value
            assertFalse(afterRetry.error)
            assertEquals(listOf("m_1", "m_2", "b_p1_1", "b_p1_2"), afterRetry.items)
            assertTrue(afterRetry.hasMore)
            assertEquals(2, afterRetry.nextCursor)
            assertEquals(listOf(1, 1), pageCalls)

            // Page 2 proceeds normally without hitting module again
            controller.loadNext()
            awaitIdle(controller)
            assertEquals(listOf("m_1", "m_2", "b_p1_1", "b_p1_2", "b_p2_1"), controller.state.value.items)
            assertFalse(controller.state.value.hasMore)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun fyydSearchParsesNextPageAndEndOfResults() {
        val page0 = """
            {
              "data": [
                {"title": "Show A", "author": "Host", "imgURL": "https://example.org/a.jpg", "xmlURL": "https://example.org/a.xml"}
              ],
              "meta": {"paging": {"count": 50, "page": 0, "next_page": 1, "last_page": 2}}
            }
        """.trimIndent()
        val parsed0 = parseFyydSearchPage(page0)
        assertEquals(1, parsed0.results.size)
        assertEquals(1, parsed0.nextPage)

        val pageLast = """
            {
              "data": [
                {"title": "Show B", "author": "Host", "imgURL": "https://example.org/b.jpg", "xmlURL": "https://example.org/b.xml"}
              ],
              "meta": {"paging": {"count": 50, "page": 2, "next_page": null, "last_page": 2}}
            }
        """.trimIndent()
        val parsedLast = parseFyydSearchPage(pageLast)
        assertEquals(1, parsedLast.results.size)
        assertNull(parsedLast.nextPage)
    }
}
