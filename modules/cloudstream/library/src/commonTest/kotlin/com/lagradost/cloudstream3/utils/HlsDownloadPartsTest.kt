package com.lagradost.cloudstream3.utils

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

class HlsDownloadPartsTest {
    @Test fun readsInitAndMediaByteRanges() {
        val (parts, init) = M3u8Helper2.downloadParts("https://example.test/v/index.m3u8", """
            #EXTM3U
            #EXT-X-MAP:URI="media.mp4",BYTERANGE="128@0"
            #EXTINF:5.0,
            #EXT-X-BYTERANGE:1024@128
            media.mp4
            #EXTINF:5.0,
            #EXT-X-BYTERANGE:900
            media.mp4
            #EXT-X-ENDLIST
        """.trimIndent())
        assertEquals(M3u8Helper2.TsLink("https://example.test/v/media.mp4", null, 0L..127L), init)
        assertEquals(listOf(128L..1151L, 1152L..2051L), parts.map { it.range })
    }

    @Test fun removesForeignPrefixOnlyWhenTsHeadersLineUp() {
        val clean = ByteArray(188 * 7).apply {
            for (offset in indices step 188) {
                this[offset] = 0x47
                this[offset + 3] = 0x10
            }
        }
        val foreign = ByteArray(70).apply { this[6] = 0x47 }
        assertSame(clean, M3u8Helper2.stripTsPrefix(clean))
        assertSame(foreign, M3u8Helper2.stripTsPrefix(foreign))
        assertContentEquals(clean, M3u8Helper2.stripTsPrefix(foreign + clean))
    }
}

