package com.mochyy.mochymusic.ui.screens.search

import org.junit.Assert.assertEquals
import org.junit.Test

class GenreArtTest {

    @Test
    fun unknownParamsPickAStableFallback() {
        assertEquals(genreArt("zzz", "Foo"), genreArt("zzz", "Foo"))
        assertEquals(null, genreArtOrNull("zzz"))
    }
}
