// GenreArt.kt

package com.mochyy.mochymusic.ui.screens.search

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.RemoteFocus
import kotlin.math.max
import kotlin.math.roundToInt

/** a genre's drawing, its height for a 174 wide card, and its border colour */
data class GenreArt(
    @DrawableRes val image: Int,
    val height: Int,
    val accent: Color,
)

private fun art(@DrawableRes image: Int, height: Int, argb: Long) = GenreArt(image, height, Color(argb))

// direct R.drawable references on purpose: the release build shrinks resources, getIdentifier would lose them
private val GenreArtByParams: Map<String, GenreArt> = mapOf(
    "ggMPOg1uX0NvNGNhWThMYWRh" to art(R.drawable.genre_focus, 166, 0xFF5B8DFF),
    "ggMPOg1uX1MxaFQ3Z0JMZkN4" to art(R.drawable.genre_sleep, 80, 0xFF5B8DFF),
    "ggMPOg1uXzIxYkNac21YZ2Z0" to art(R.drawable.genre_workout, 166, 0xFF4CC98A),
    "ggMPOg1uX2lRZUZiMnNrQnJW" to art(R.drawable.genre_energize, 200, 0xFFFFD64A),
    "ggMPOg1uXzJ1VXU5WElxcVdV" to art(R.drawable.genre_party, 166, 0xFFFF8552),
    "ggMPOg1uX3NmUVV4Vzl3WGQ0" to art(R.drawable.genre_gaming, 166, 0xFFA56BE8),
    "ggMPOg1uX1hOSERQSk00VWpo" to art(R.drawable.genre_hanukkah, 200, 0xFF5B8DFF),
    "ggMPOg1uXzdRM1lUOVVPUlQy" to art(R.drawable.genre_christmas, 200, 0xFFE0263C),
    "ggMPOg1uX044Z2o5WERLckpU" to art(R.drawable.genre_commute, 166, 0xFFFF8552),
    "ggMPOg1uXzZQbDB5eThLRTQ3" to art(R.drawable.genre_feelgood, 166, 0xFFFFD64A),
    "ggMPOg1uX1JOQWZFeDByc2Jm" to art(R.drawable.genre_chill, 80, 0xFF1FA5A3),
    "ggMPOg1uX2VvQjdBS0lqVFNa" to art(R.drawable.genre_romance, 166, 0xFFFF62A4),
    "ggMPOg1uX3NISTh4UmtWcFgz" to art(R.drawable.genre_sad, 200, 0xFF5B8DFF),
    "ggMPOg1uX0UzWGxlRE5jMDVk" to art(R.drawable.genre_african, 200, 0xFFFF8552),
    "ggMPOg1uX3VOQWxsblVZTFNE" to art(R.drawable.genre_arabic, 200, 0xFF1FA5A3),
    "ggMPOg1uX1dDQ09wbmxyaW9o" to art(R.drawable.genre_bachata, 200, 0xFFFF62A4),
    "ggMPOg1uX2NXUkgxdW0zUHJp" to art(R.drawable.genre_blues, 166, 0xFF5B8DFF),
    "ggMPOg1uX0JrcUJGUHhxaTFV" to art(R.drawable.genre_bollywood, 200, 0xFFFF62A4),
    "ggMPOg1uX3Vmb2NXbUdLcHNU" to art(R.drawable.genre_brazilian, 200, 0xFF4CC98A),
    "ggMPOg1uX1N4VmduTmdUR3dm" to art(R.drawable.genre_classical, 200, 0xFFFFD64A),
    "ggMPOg1uX1RXcFlyZEpRb1d3" to art(R.drawable.genre_country, 166, 0xFFFF8552),
    "ggMPOg1uX3E1VnpSRHhLVElG" to art(R.drawable.genre_gospel, 200, 0xFFA56BE8),
    "ggMPOg1uX3hRRFdlaEhHU09k" to art(R.drawable.genre_cumbia, 166, 0xFFFFD64A),
    "ggMPOg1uX1NPTld3SDN3WGs4" to art(R.drawable.genre_electronic, 254, 0xFFFF62A4),
    "ggMPOg1uXzBtMVRWVXBlaG5L" to art(R.drawable.genre_decades, 166, 0xFFFF62A4),
    "ggMPOg1uXzMyY3J2SGM0bVh5" to art(R.drawable.genre_family, 200, 0xFF1FA5A3),
    "ggMPOg1uXzBTRFBmQ3N4b0R6" to art(R.drawable.genre_folk, 200, 0xFF4CC98A),
    "ggMPOg1uX1dQbVA1YnNWRGVG" to art(R.drawable.genre_brazilianfunk, 166, 0xFF4CC98A),
    "ggMPOg1uXzdzb2Rub29zaGdl" to art(R.drawable.genre_hiphop, 166, 0xFFA56BE8),
    "ggMPOg1uX01FNHhEakNnOG5w" to art(R.drawable.genre_hiphop_es, 200, 0xFFFF8552),
    "ggMPOg1uX21NWWpBbU01SDgy" to art(R.drawable.genre_indie, 254, 0xFFA56BE8),
    "ggMPOg1uX3lPcDFRaE9wM1BS" to art(R.drawable.genre_jazz, 80, 0xFFFFD64A),
    "ggMPOg1uX0JrbjBDOFFPSzJW" to art(R.drawable.genre_kpop, 200, 0xFFFF62A4),
    "ggMPOg1uXzdlSXhKZ0hMV1Z4" to art(R.drawable.genre_metal, 200, 0xFF5B8DFF),
    "ggMPOg1uX3hpQVd6c3FNa0xn" to art(R.drawable.genre_mexicana, 200, 0xFFFF8552),
    "ggMPOg1uX3d4cnZHdWxmd2ZP" to art(R.drawable.genre_pop, 254, 0xFFFFD64A),
    "ggMPOg1uXzAwSjVITDBZckJR" to art(R.drawable.genre_jpop, 254, 0xFFFF62A4),
    "ggMPOg1uX1FXZWMwYTdTRlRh" to art(R.drawable.genre_poplatino, 166, 0xFFFF62A4),
    "ggMPOg1uX2JxQ2hxc2J5UFhR" to art(R.drawable.genre_rnb, 80, 0xFF1FA5A3),
    "ggMPOg1uX1JUc2lFcDFuUUth" to art(R.drawable.genre_reggae, 200, 0xFF4CC98A),
    "ggMPOg1uX0xRR3hPZDlIWjd6" to art(R.drawable.genre_rock, 200, 0xFFE0263C),
    "ggMPOg1uX3hpdkdmYmRoQnI1" to art(R.drawable.genre_rock_es, 200, 0xFFFFD64A),
    "ggMPOg1uX2tWZXBsRm05cHNR" to art(R.drawable.genre_soundtracks, 166, 0xFF5B8DFF),
    "ggMPOg1uX1lIbXdTNG5FQWVo" to art(R.drawable.genre_tropical, 166, 0xFF1FA5A3),
    "ggMPOg1uX1QwVTdCWEFFREJL" to art(R.drawable.genre_vallenato, 200, 0xFFE0263C),
)

private val GenreArtOther: List<GenreArt> = listOf(
    art(R.drawable.genre_other_1, 166, 0xFFA56BE8),
    art(R.drawable.genre_other_2, 166, 0xFF1FA5A3),
    art(R.drawable.genre_other_3, 166, 0xFFFF8552),
    art(R.drawable.genre_other_4, 166, 0xFFFF62A4),
)

private fun normalizeGenreParams(params: String?): String? =
    params?.replace("%3D", "")?.replace("%3d", "")?.trimEnd('=')?.takeIf { it.isNotEmpty() && it != "null" }

/** the drawing for these params, or null when they aren't one of the known genres */
fun genreArtOrNull(params: String?): GenreArt? = normalizeGenreParams(params)?.let { GenreArtByParams[it] }

fun genreArt(params: String?, title: String? = null): GenreArt =
    genreArtOrNull(params)
        ?: GenreArtOther[Math.floorMod((normalizeGenreParams(params) ?: title).orEmpty().hashCode(), GenreArtOther.size)]

private val GenreTileBackground = Color(0xFF232326)
private val GenreTileShape = RoundedCornerShape(22.dp)
private val GenreTitleShadow = Shadow(color = GenreTileBackground, offset = Offset(0f, 2f), blurRadius = 8f)

@Composable
fun GenreTile(
    title: String,
    art: GenreArt,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Int = art.height,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.97f else 1f, tween(100), label = "genreTilePress")
    val ratio = height / 174f
    val short = art.height <= 80

    Box(
        modifier = modifier
            // read in the draw phase: no recomposition per frame
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            // the minimum height comes from the width, so big text makes the card taller instead of cutting the title
            .layout { measurable, constraints ->
                val minH = max(constraints.minHeight, (constraints.maxWidth * ratio).roundToInt())
                val placeable = measurable.measure(constraints.copy(minHeight = minH))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .clip(GenreTileShape)
            .background(GenreTileBackground)
            .border(1.5.dp, art.accent, GenreTileShape)
            .clickable(
                interactionSource = interaction,
                indication = RemoteFocus,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        AsyncImage(
            model = art.image,
            contentDescription = null,
            // a card that grew zooms its drawing a bit, so it never shows a cut edge
            contentScale = ContentScale.Crop,
            alignment = if (short) Alignment.BottomEnd else Alignment.BottomCenter,
            modifier = Modifier.matchParentSize(),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 19.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.4).sp,
                shadow = GenreTitleShadow,
            ),
            color = Color.White,
            maxLines = if (short) 2 else 3,
            overflow = TextOverflow.Ellipsis,
            modifier = if (short) {
                Modifier.align(Alignment.CenterStart).fillMaxWidth(0.58f).padding(horizontal = 15.dp)
            } else {
                Modifier.align(Alignment.TopStart).padding(15.dp)
            },
        )
    }
}

/** a card's place in the mosaic: which one it is and its height for a 174 wide card */
internal data class GenreSlot(val index: Int, val height: Int)

/**
 * Splits a section's cards into blocks, so a lazy list only composes a few at a time. Inside a block
 * each next card goes to the shortest column, and the shorter columns grow a little (up to
 * [maxStretch]) so every block ends level and no gap shows between two of them.
 * Returns blocks -> columns -> slots, in reading order inside each column.
 */
internal fun genreBlocks(
    heights: List<Int>,
    columns: Int,
    gap: Int = 10,
    minBlock: Int = 6,
    maxBlock: Int = 12,
    maxStretch: Float = 1.5f,
): List<List<List<GenreSlot>>> {
    if (heights.isEmpty() || columns < 1) return emptyList()

    fun place(from: Int, count: Int): List<List<Int>> {
        val totals = IntArray(columns)
        val cols = List(columns) { mutableListOf<Int>() }
        for (i in from until from + count) {
            val target = totals.indices.minByOrNull { totals[it] } ?: 0
            cols[target].add(i)
            totals[target] += heights[i] + gap
        }
        return cols
    }

    fun total(column: List<Int>) = column.sumOf { heights[it] + gap }

    fun spread(cols: List<List<Int>>) = cols.maxOf(::total) - cols.minOf(::total)

    val blocks = mutableListOf<List<List<GenreSlot>>>()
    var start = 0
    while (start < heights.size) {
        val left = heights.size - start
        val count =
            if (left <= maxBlock) {
                left
            } else {
                // never leaves a last block too small to fill its columns
                (minBlock..maxBlock)
                    .filter { left - it >= columns * 2 }
                    .ifEmpty { listOf(minBlock) }
                    .minByOrNull { spread(place(start, it)) } ?: minBlock
            }
        val cols = place(start, count)
        val tallest = cols.maxOf(::total)
        blocks +=
            cols.map { col ->
                val own = col.sumOf { heights[it] }
                val stretch = if (own == 0) 1f else ((tallest - col.size * gap).toFloat() / own).coerceIn(1f, maxStretch)
                col.map { GenreSlot(it, (heights[it] * stretch).roundToInt()) }
            }
        start += count
    }
    return blocks
}
