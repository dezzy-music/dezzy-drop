package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChromecastQueuePolicyTest {

    @Test
    fun queuesOnlyEligibleSongsInsidePreloadWindow() {
        val state = ChromecastQueuePolicy.State(currentItemId = 1, currentMediaId = "songA")

        // Eligible: Chromecast, new engine ON, 18s left, Song -> Song
        assertTrue(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 162_000L,
                nextMediaId = "songB",
                state = state,
            ),
        )

        // Cached current song -> Online next song is also eligible
        assertTrue(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.CACHED_SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 160_000L,
                nextMediaId = "songB",
                state = state,
            ),
        )

        // Too early (> 20s left)
        assertFalse(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 159_999L,
                nextMediaId = "songB",
                state = state,
            ),
        )

        // Safety switch OFF or non-Chromecast (Roku / DLNA)
        assertFalse(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = false,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 165_000L,
                nextMediaId = "songB",
                state = state,
            ),
        )
        assertFalse(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = false,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 165_000L,
                nextMediaId = "songB",
                state = state,
            ),
        )
    }

    @Test
    fun excludesRepeatOneRadioPodcastAudiobookAndVideo() {
        val state = ChromecastQueuePolicy.State(currentItemId = 1, currentMediaId = "songA")

        // Repeat one
        assertFalse(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = ChromecastQueuePolicy.REPEAT_MODE_ONE,
                durationMs = 180_000L,
                positionMs = 170_000L,
                nextMediaId = "songB",
                state = state,
            ),
        )

        // Radio, Podcast, Audiobook
        for (kind in listOf(
            ChromecastQueuePolicy.SourceKind.RADIO,
            ChromecastQueuePolicy.SourceKind.PODCAST,
            ChromecastQueuePolicy.SourceKind.AUDIOBOOK,
            ChromecastQueuePolicy.SourceKind.LOCAL_FILE,
        )) {
            assertFalse(
                ChromecastQueuePolicy.canQueueNext(
                    isChromecast = true,
                    newEngineEnabled = true,
                    hasExternal = false,
                    tvStyleIsVideo = false,
                    currentSource = kind,
                    nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                    repeatMode = 0,
                    durationMs = 180_000L,
                    positionMs = 170_000L,
                    nextMediaId = "songB",
                    state = state,
                ),
            )
            assertFalse(
                ChromecastQueuePolicy.canQueueNext(
                    isChromecast = true,
                    newEngineEnabled = true,
                    hasExternal = false,
                    tvStyleIsVideo = false,
                    currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                    nextSource = kind,
                    repeatMode = 0,
                    durationMs = 180_000L,
                    positionMs = 170_000L,
                    nextMediaId = "nextItem",
                    state = state,
                ),
            )
        }

        // External video/film or Video TV style
        assertFalse(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = true,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 170_000L,
                nextMediaId = "songB",
                state = state,
            ),
        )
        assertFalse(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = true,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 170_000L,
                nextMediaId = "songB",
                state = state,
            ),
        )
    }

    @Test
    fun skipClearsQueuedItemAndAllowsFreshQueue() {
        var state = ChromecastQueuePolicy.State(currentItemId = 1, currentMediaId = "songA")
        state = ChromecastQueuePolicy.markQueueInsertSent(state, "songB")
        val (withId, _) = ChromecastQueuePolicy.onMediaStatus(
            state = state,
            tvCurrentItemId = 1,
            tvCurrentMediaId = "songA",
            queueItems = listOf(1 to "songA", 2 to "songB"),
        )
        assertEquals(2, withId.queuedItemId)

        val afterSkip = ChromecastQueuePolicy.onFreshLoad(withId, "songC")
        assertEquals(-1, afterSkip.currentItemId)
        assertEquals("songC", afterSkip.currentMediaId)
        assertEquals(-1, afterSkip.queuedItemId)
        assertNull(afterSkip.queuedMediaId)
        assertFalse(afterSkip.queueInsertPending)

        assertTrue(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 170_000L,
                nextMediaId = "songD",
                state = afterSkip,
            ),
        )
    }

    @Test
    fun queueChangeCancelsPreviousQueuedItemAndKeepsWhenUnchanged() {
        var state = ChromecastQueuePolicy.State(currentItemId = 1, currentMediaId = "songA")
        state = ChromecastQueuePolicy.markQueueInsertSent(state, "songB")
        val (withId, _) = ChromecastQueuePolicy.onMediaStatus(
            state = state,
            tvCurrentItemId = 1,
            tvCurrentMediaId = "songA",
            queueItems = listOf(1 to "songA", 2 to "songB"),
        )

        // Same next song -> keep queued
        val (unchanged, noneAction) = ChromecastQueuePolicy.onQueueOrModeChanged(
            state = withId,
            nextMediaId = "songB",
            repeatMode = 0,
            tvStyleIsVideo = false,
        )
        assertEquals(ChromecastQueuePolicy.QueueAction.None, noneAction)
        assertEquals("songB", unchanged.queuedMediaId)

        // Next song changed -> cancel songB (itemId 2)
        val (cleared, cancelAction) = ChromecastQueuePolicy.onQueueOrModeChanged(
            state = withId,
            nextMediaId = "songC",
            repeatMode = 0,
            tvStyleIsVideo = false,
        )
        assertEquals(ChromecastQueuePolicy.QueueAction.CancelQueued(2, "songB"), cancelAction)
        assertFalse(cleared.hasQueuedOrPending)
    }

    @Test
    fun repeatOneOrVideoStyleCancelsQueuedItem() {
        var state = ChromecastQueuePolicy.State(currentItemId = 1, currentMediaId = "songA")
        state = ChromecastQueuePolicy.markQueueInsertSent(state, "songB")
        val (withId, _) = ChromecastQueuePolicy.onMediaStatus(
            state = state,
            tvCurrentItemId = 1,
            tvCurrentMediaId = "songA",
            queueItems = listOf(1 to "songA", 2 to "songB"),
        )

        val (afterRepeatOne, repeatAction) = ChromecastQueuePolicy.onQueueOrModeChanged(
            state = withId,
            nextMediaId = "songB",
            repeatMode = ChromecastQueuePolicy.REPEAT_MODE_ONE,
            tvStyleIsVideo = false,
        )
        assertEquals(ChromecastQueuePolicy.QueueAction.CancelQueued(2, "songB"), repeatAction)
        assertFalse(afterRepeatOne.hasQueuedOrPending)

        val (afterVideo, videoAction) = ChromecastQueuePolicy.onQueueOrModeChanged(
            state = withId,
            nextMediaId = "songB",
            repeatMode = 0,
            tvStyleIsVideo = true,
        )
        assertEquals(ChromecastQueuePolicy.QueueAction.CancelQueued(2, "songB"), videoAction)
        assertFalse(afterVideo.hasQueuedOrPending)
    }

    @Test
    fun tvAutoAdvanceTriggersSilentPhoneSyncByItemId() {
        var state = ChromecastQueuePolicy.State(currentItemId = 1, currentMediaId = "songA")
        state = ChromecastQueuePolicy.markQueueInsertSent(state, "songB")

        // Receiver registers itemId=2 while still playing itemId=1
        val (registered, firstAction) = ChromecastQueuePolicy.onMediaStatus(
            state = state,
            tvCurrentItemId = 1,
            tvCurrentMediaId = "songA",
            queueItems = listOf(1 to "songA", 2 to "songB"),
        )
        assertEquals(ChromecastQueuePolicy.QueueAction.None, firstAction)
        assertEquals(2, registered.queuedItemId)
        assertFalse(registered.queueInsertPending)

        // Same song must not be double-queued
        assertFalse(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 175_000L,
                nextMediaId = "songB",
                state = registered,
            ),
        )

        // TV auto-advances to itemId=2
        val (advanced, advanceAction) = ChromecastQueuePolicy.onMediaStatus(
            state = registered,
            tvCurrentItemId = 2,
            tvCurrentMediaId = "songB",
            queueItems = listOf(2 to "songB"),
        )
        assertEquals(ChromecastQueuePolicy.QueueAction.AdvancePhoneSilently(2, "songB"), advanceAction)
        assertEquals(2, advanced.currentItemId)
        assertEquals("songB", advanced.currentMediaId)
        assertFalse(advanced.hasQueuedOrPending)
    }

    @Test
    fun tvAutoAdvanceTriggersSilentPhoneSyncByMediaIdWhenItemIdMissing() {
        var state = ChromecastQueuePolicy.State(currentItemId = -1, currentMediaId = "songA")
        state = ChromecastQueuePolicy.markQueueInsertSent(state, "songB")

        val (advanced, action) = ChromecastQueuePolicy.onMediaStatus(
            state = state,
            tvCurrentItemId = -1,
            tvCurrentMediaId = "songB",
            queueItems = emptyList(),
        )
        assertEquals(ChromecastQueuePolicy.QueueAction.AdvancePhoneSilently(-1, "songB"), action)
        assertEquals("songB", advanced.currentMediaId)
        assertFalse(advanced.hasQueuedOrPending)
    }

    @Test
    fun failedQueueInsertPreventsRetryAndFallsBackToLoadOnFinish() {
        var state = ChromecastQueuePolicy.State(currentItemId = 1, currentMediaId = "songA")
        state = ChromecastQueuePolicy.markQueueInsertSent(state, "songB")
        state = ChromecastQueuePolicy.markQueueInsertFailed(state, "songB")

        assertFalse(state.hasQueuedOrPending)
        assertEquals("songB", state.failedMediaId)

        // Does not retry the same failed song
        assertFalse(
            ChromecastQueuePolicy.canQueueNext(
                isChromecast = true,
                newEngineEnabled = true,
                hasExternal = false,
                tvStyleIsVideo = false,
                currentSource = ChromecastQueuePolicy.SourceKind.SONG,
                nextSource = ChromecastQueuePolicy.SourceKind.SONG,
                repeatMode = 0,
                durationMs = 180_000L,
                positionMs = 175_000L,
                nextMediaId = "songB",
                state = state,
            ),
        )

        val (afterFinish, fallback) = ChromecastQueuePolicy.onTrackFinished(state)
        assertEquals(ChromecastQueuePolicy.QueueAction.FallbackLoad, fallback)
        assertFalse(afterFinish.hasQueuedOrPending)
    }
}
