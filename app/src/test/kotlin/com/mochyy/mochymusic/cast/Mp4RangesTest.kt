package com.mochyy.mochymusic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Mp4RangesTest {
    private fun box(type: String, size: Int) = ByteArray(size).also { b ->
        for (n in 0..3) b[n] = (size shr (24 - 8 * n)).toByte()
        type.toByteArray().copyInto(b, 4)
    }

    @Test
    fun readsTheStartAndTheIndex() {
        val ranges = Mp4Ranges.of(box("ftyp", 24) + box("moov", 700) + box("sidx", 500) + box("moof", 300))!!
        assertEquals(0L..723L, ranges.init)
        assertEquals(724L..1223L, ranges.index)
    }

    @Test
    fun anIndexCutShortStillCounts() {
        assertEquals(724L..1223L, Mp4Ranges.of(box("ftyp", 24) + box("moov", 700) + box("sidx", 500).copyOf(40))!!.index)
    }

    @Test
    fun withoutAnIndexThereIsNothing() {
        assertNull(Mp4Ranges.of(box("ftyp", 24) + box("moov", 700) + box("moof", 300)))
        assertNull(Mp4Ranges.of("<html>no</html>".toByteArray()))
        assertNull(Mp4Ranges.of(ByteArray(0)))
    }
}
