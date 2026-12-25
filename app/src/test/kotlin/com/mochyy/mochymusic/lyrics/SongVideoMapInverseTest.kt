package com.mochyy.mochymusic.lyrics

import com.mochyy.mochymusic.ui.player.VideoTimeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongVideoMapInverseTest {
    // the video has a 12 s intro, then at song 100 s a 5 s skit more
    private val map = SongVideoMap(
        listOf(
            SongVideoMap.Run(0L, 100_000L, 12_000L),
            SongVideoMap.Run(100_000L, 400_000L, 17_000L),
        ),
    )

    @Test
    fun songToVideoAndBackRoundTrips() {
        for (song in listOf(0L, 5_000L, 50_000L, 99_000L, 150_000L, 300_000L)) {
            assertEquals(song, map.songMsAt(map.videoMsAt(song)))
        }
    }

    @Test
    fun anIntroGoesToTheStartOfTheSong() {
        assertEquals(0L, map.songMsAt(0L))
        assertEquals(0L, map.songMsAt(11_999L))
        assertEquals(0L, map.songMsAt(12_000L))
    }

    @Test
    fun aSkitGoesToWhereTheSongPicksUp() {
        // video 112_000..117_000 is the skit: the song has nothing of its own there
        val back = map.songMsAt(114_000L)
        assertTrue(back in 95_000L..105_000L)
    }

    @Test
    fun videoTimelineConvertsBothWays() {
        val audio = VideoTimeline(map, false, 0L)
        assertEquals(62_000L, audio.videoMsAtSong(50_000L))
        assertEquals(50_000L, audio.songMsAtVideo(62_000L))
        val same = VideoTimeline.same(300L)
        assertEquals(40_000L, same.videoMsAtSong(40_000L))
        assertEquals(40_000L, same.songMsAtVideo(40_000L))
        // a lyric line written at 41_000 shows at 40_700 once the 300 ms offset is applied
        assertEquals(40_700L, same.videoMsAtLyric(41_000L))
        val lyric = VideoTimeline(map, true, 0L)
        assertEquals(62_000L, lyric.videoMsAtLyric(50_000L))
    }
}
