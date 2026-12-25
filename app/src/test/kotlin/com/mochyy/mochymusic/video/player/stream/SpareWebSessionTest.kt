// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.player.stream

import com.google.common.truth.Truth.assertThat
import com.mochyy.mochymusic.video.innertube.models.YouTubeClient
import com.mochyy.mochymusic.video.innertube.models.response.PlayerResponse
import com.mochyy.mochymusic.video.player.stream.InnerTubeVideoStreamExtractor.VideoExtractionResult
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class SpareWebSessionTest {
    private val spare = SpareWebSession()

    private fun session(
        live: Boolean? = null,
        sessionFormats: Int = 1,
    ) = VideoExtractionResult(
        videoFormats = emptyList(),
        audioFormats = emptyList(),
        playerResponse = mockk<PlayerResponse> { every { videoDetails?.isLive } returns live },
        usedClient = YouTubeClient.MWEB,
        sabrInfo = mockk { every { videoFormats } returns List(sessionFormats) { mockk() } },
    )

    @Test
    fun `the first session is the one handed back, once`() {
        val first = session()
        spare.keep(first)
        spare.keep(session())

        assertThat(spare.take()).isSameInstanceAs(first)
        assertThat(spare.take()).isNull()
    }

    @Test
    fun `a broadcast is left to the live clients`() {
        spare.keep(session(live = true))

        assertThat(spare.take()).isNull()
    }

    @Test
    fun `a session with no video to play is not kept`() {
        spare.keep(session(sessionFormats = 0))

        assertThat(spare.take()).isNull()
    }
}
