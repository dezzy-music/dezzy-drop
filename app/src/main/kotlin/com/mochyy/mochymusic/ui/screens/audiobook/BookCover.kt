package com.mochyy.mochymusic.ui.screens.audiobook

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlin.math.absoluteValue

private data class ClothPalette(val bg: Color, val ink: Color)

private val ClassicClothPalettes = listOf(
    ClothPalette(Color(0xFF6E2620), Color(0xFFE9C98B)), // Quijote crimson & gold
    ClothPalette(Color(0xFF2C4436), Color(0xFFE6D7B0)), // Leyendas forest & cream
    ClothPalette(Color(0xFF22304A), Color(0xFFE8D9BC)), // Marianela navy & parchment
    ClothPalette(Color(0xFF5B3A5E), Color(0xFFEBD6C2)), // Regenta plum & ivory
    ClothPalette(Color(0xFF8A5A22), Color(0xFFF1E3C4)), // Lazarillo ochre & linen
    ClothPalette(Color(0xFF1F4E57), Color(0xFFEFD9A8)), // Noches teal & sand
)

private val BookShape = RoundedCornerShape(
    topStart = 3.dp,
    bottomStart = 3.dp,
    topEnd = 6.dp,
    bottomEnd = 6.dp,
)

private val SpineBrush = Brush.horizontalGradient(
    0.00f to Color.Black.copy(alpha = 0.35f),
    0.05f to Color.White.copy(alpha = 0.10f),
    0.09f to Color.Black.copy(alpha = 0.08f),
    0.14f to Color.Transparent,
)

@Composable
fun BookCover(
    title: String,
    author: String,
    coverUrl: String?,
    width: Dp,
    modifier: Modifier = Modifier,
    progress: Float? = null,
) {
    val palette = remember(title) {
        val idx = title.hashCode().absoluteValue % ClassicClothPalettes.size
        ClassicClothPalettes[idx]
    }
    var imageFailed by remember(coverUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .width(width)
            .aspectRatio(2f / 3f)
            .shadow(elevation = 10.dp, shape = BookShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(BookShape)
            .background(palette.bg)
    ) {
        if (!coverUrl.isNullOrBlank() && !imageFailed) {
            AsyncImage(
                model = coverUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            TypographicClothCover(
                title = title,
                author = author,
                palette = palette,
                width = width,
            )
        }

        // Book spine & subtle inner border
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SpineBrush)
                .border(0.5.dp, Color.White.copy(alpha = 0.06f), BookShape)
        )

        // White reading progress bar at the bottom
        if (progress != null && progress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(progress.coerceIn(0.03f, 1f))
                    .height(3.dp)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun TypographicClothCover(
    title: String,
    author: String,
    palette: ClothPalette,
    width: Dp,
) {
    val titleSize = remember(width, title) {
        val factor = if (title.length < 12) 0.145f else 0.112f
        (width.value * factor).coerceIn(8.5f, 22f).sp
    }
    val authorSize = remember(width) {
        (width.value * 0.072f).coerceIn(6.5f, 13f).sp
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val hPadStart = maxWidth * 0.16f
        val hPadEnd = maxWidth * 0.10f
        val vPad = maxHeight * 0.09f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = hPadStart, end = hPadEnd, top = vPad, bottom = vPad)
                .border(1.dp, palette.ink.copy(alpha = 0.55f))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    color = palette.ink,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Normal,
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.12f,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height((width.value * 0.07f).dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.32f)
                        .height(1.dp)
                        .background(palette.ink.copy(alpha = 0.6f))
                )
                Spacer(Modifier.height((width.value * 0.07f).dp))
                Text(
                    text = author,
                    color = palette.ink.copy(alpha = 0.85f),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = authorSize,
                    lineHeight = authorSize * 1.2f,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Fits a 2:3 book cover centered inside the MiniPlayer's square thumbnail box.
 */
@Composable
fun MiniBookThumbnail(
    title: String,
    author: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF26262A)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight(0.86f)
                .aspectRatio(2f / 3f)
        ) {
            BookCover(
                title = title,
                author = author,
                coverUrl = coverUrl,
                width = 30.dp,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
