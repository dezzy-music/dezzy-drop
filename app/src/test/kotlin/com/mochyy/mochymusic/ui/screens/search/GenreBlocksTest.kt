package com.mochyy.mochymusic.ui.screens.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreBlocksTest {

    @Test
    fun nextCardGoesToTheShortestColumn() {
        val blocks = genreBlocks(listOf(200, 80, 80, 80), columns = 2, gap = 0)
        assertEquals(listOf(listOf(0), listOf(1, 2, 3)), blocks.single().map { col -> col.map { it.index } })
    }

    @Test
    fun everyCardAppearsOnceAndInOrderInsideItsColumn() {
        val heights = List(40) { listOf(80, 166, 200, 254)[it % 4] }
        val blocks = genreBlocks(heights, columns = 3)
        val all = blocks.flatMap { block -> block.flatten().map { it.index } }
        assertEquals((0 until 40).toList(), all.sorted())
        blocks.forEach { block -> block.forEach { col -> assertEquals(col.sortedBy { it.index }, col) } }
    }

    @Test
    fun longSectionsAreCutIntoBlocks() {
        val blocks = genreBlocks(List(30) { 166 }, columns = 2)
        assertTrue(blocks.size > 1)
        assertTrue(blocks.all { b -> b.sumOf { it.size } <= 12 })
    }

    @Test
    fun realSectionsEndLevelInEveryBlock() {
        // the two sections youtube music sends today, in its order
        val moods = listOf(166, 80, 166, 200, 166, 166, 200, 200, 166, 166, 80, 166, 200)
        val genres = listOf(
            200, 200, 200, 166, 200, 200, 200, 166, 200, 166, 254, 166, 200, 200, 166, 166,
            200, 254, 80, 200, 200, 200, 254, 254, 166, 80, 200, 200, 200, 166, 166, 200,
        )
        for (columns in 2..3) {
            for (section in listOf(moods, genres)) {
                genreBlocks(section, columns).forEach { block ->
                    val totals = block.map { col -> col.sumOf { it.height + 10 } }
                    assertTrue("$columns: $totals", totals.max() - totals.min() <= 3)
                }
            }
        }
    }

    @Test
    fun emptyInputGivesNoBlocks() {
        assertTrue(genreBlocks(emptyList(), columns = 2).isEmpty())
    }

    @Test
    fun unknownParamsPickAStableFallback() {
        assertEquals(genreArt("zzz", "Foo"), genreArt("zzz", "Foo"))
        assertEquals(null, genreArtOrNull("zzz"))
    }
}
