// GenreArt.kt

package com.mochyy.mochymusic.ui.screens.search

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import com.valentinilk.shimmer.shimmer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

/** a genre's drawing, its height for a 174 wide card, and its colour */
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

// the accents, one step deeper: white text has to be readable on them
private val DeepAccents = mapOf(
    Color(0xFF5B8DFF) to Color(0xFF3E6FE0),
    Color(0xFF4CC98A) to Color(0xFF2E9E5B),
    Color(0xFFFFD64A) to Color(0xFFB8860B),
    Color(0xFFFF8552) to Color(0xFFE07A1F),
    Color(0xFFA56BE8) to Color(0xFF7A4DE0),
    Color(0xFFFF62A4) to Color(0xFFE8437A),
    Color(0xFF1FA5A3) to Color(0xFF1F9E98),
    Color(0xFFE0263C) to Color(0xFFD9412E),
)

/** the genre's own colour, deep enough for white text */
internal fun genreColor(params: String?, title: String?): Color =
    genreArt(params, title).accent.let { DeepAccents[it] ?: it }

/** the photo asked at the card's size (not the full picture), kept in the app's memory and disk cache; the preload uses the same request */
internal fun genreCoverRequest(context: Context, url: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .size(420, 280)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .build()

/** a genre's card: its photo washed in the genre's colour, solid behind the name and clear on the right */
@Composable
fun GenreTile(
    title: String,
    art: GenreArt,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverUrl: String? = null,
    // the Dezzy face is rounder and its names are lighter
    firma: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.97f else 1f, tween(100), label = "genreTilePress")
    val color = DeepAccents[art.accent] ?: art.accent

    Box(
        modifier = modifier
            // read in the draw phase: no recomposition per frame
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            // a minimum, so big text makes the card taller instead of cutting the name
            .heightIn(min = 104.dp)
            .clip(RoundedCornerShape(if (firma) 28.dp else 20.dp))
            .background(color)
            .clickable(
                interactionSource = interaction,
                indication = RemoteFocus,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        if (coverUrl == null) {
            // still loading: the flat colour shining softly, never a made-up picture
            Box(Modifier.matchParentSize().shimmer().background(Color.White.copy(alpha = 0.12f)))
        } else {
            val context = LocalContext.current
            AsyncImage(
                model = remember(coverUrl) { genreCoverRequest(context, coverUrl) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier.matchParentSize().drawWithCache {
                    val wash = Brush.linearGradient(
                        0.18f to color,
                        0.55f to color.copy(alpha = 0.69f),
                        1f to color.copy(alpha = 0.19f),
                        start = Offset.Zero,
                        end = Offset(size.width, size.width * 0.18f),
                    )
                    onDrawBehind { drawRect(wash) }
                },
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                lineHeight = 20.sp,
                fontWeight = if (firma) FontWeight.Medium else FontWeight.ExtraBold,
                letterSpacing = (-0.2).sp,
            ),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 13.dp, bottom = 13.dp),
        )
    }
}
