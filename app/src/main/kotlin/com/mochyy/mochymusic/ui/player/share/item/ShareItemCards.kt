// ShareItemCards.kt: the card every kind of share draws (glass, corners and letters like the song's), the picture behind it, and the pieces both are made of

package com.mochyy.mochymusic.ui.player.share.item

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.PlayerCoverStyle
import com.mochyy.mochymusic.ui.component.rememberAppMarkPainter
import com.mochyy.mochymusic.ui.player.customize.DiscCover
import com.mochyy.mochymusic.ui.player.pieces.PieceSource
import com.mochyy.mochymusic.ui.player.pieces.PlayerDesigns
import com.mochyy.mochymusic.ui.player.share.ShareBackground
import com.mochyy.mochymusic.ui.player.styles.PlayerDesignPreview
import com.mochyy.mochymusic.ui.screens.audiobook.BookCover
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlin.math.min

internal val ItemCardWidth = 280.dp
private val CardCorner = 26.dp

private fun inkOf(look: CardLook): Color = if (look == CardLook.Light) Color(0xFF141414) else Color.White

private fun text(size: Float, weight: FontWeight, color: Color, tracking: Float = -0.4f) =
    TextStyle(fontFamily = InterFontFamily, fontWeight = weight, fontSize = size.sp, letterSpacing = tracking.sp, color = color)

// ---------------------------------------------------------------------------------------------
// the picture: the background, and the card fitted into what is left
// ---------------------------------------------------------------------------------------------

/** The whole picture of one format: the background and the card in the middle. The same code draws the preview and the export. */
@Composable
internal fun ShareItemPicture(session: ItemShareSession, modifier: Modifier = Modifier, cardModifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().clipToBounds()) {
        ItemBackdrop(session)
        FitInside(Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 28.dp)) {
            ShareItemCard(session, cardModifier)
        }
    }
}

// the card at its own size, shrunk only when it would not fit in the room it has
@Composable
private fun FitInside(modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints(0, Constraints.Infinity, 0, Constraints.Infinity))
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val scale = min(1f, min(w.toFloat() / placeable.width.coerceAtLeast(1), h.toFloat() / placeable.height.coerceAtLeast(1)))
        layout(w, h) {
            placeable.placeWithLayer((w - placeable.width) / 2, (h - placeable.height) / 2) {
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

/** [content] drawn at a size of [designWidth] by [designHeight] (or as tall as it needs) and shrunk to the room it is given. */
@Composable
internal fun FitScaled(designWidth: Dp, designHeight: Dp?, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val dw = designWidth.roundToPx()
        val child = measurables.first().measure(
            if (designHeight != null) Constraints.fixed(dw, designHeight.roundToPx()) else Constraints(dw, dw, 0, Constraints.Infinity),
        )
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else child.width.toFloat()
        val maxH = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else child.height.toFloat()
        val scale = min(maxW / child.width.coerceAtLeast(1), maxH / child.height.coerceAtLeast(1))
        layout((child.width * scale).toInt(), (child.height * scale).toInt()) {
            child.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

/** What is behind the card: clouds of the cover, a colour, your own picture, or nothing at all. Drawn from bitmaps already read, so an export is never blank. */
@Composable
internal fun ItemBackdrop(session: ItemShareSession, modifier: Modifier = Modifier.fillMaxSize()) {
    val background = session.background ?: return
    val scale = session.backgroundScale
    val shift = session.backgroundOffset
    Canvas(modifier.clipToBounds()) {
        when (background) {
            is ShareBackground.Solid -> drawRect(background.color)
            is ShareBackground.Picture -> {
                drawRect(Color.Black)
                (if (background.blur) session.pictureBlur else session.picture)?.let { drawCropped(it, background.opacity, scale, shift) }
            }
            ShareBackground.FromMusic -> {
                val first = session.palette.firstOrNull() ?: Color(0xFF2A2A2E)
                val second = session.palette.getOrNull(1) ?: first
                drawRect(first)
                session.coverBlur?.let { drawCropped(it, 1f, scale, shift) }
                drawRect(Color.Black.copy(alpha = 0.22f))
                drawCircle(
                    Brush.radialGradient(listOf(second.copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width * 0.15f, size.height * 0.18f), radius = size.maxDimension * 0.6f),
                    radius = size.maxDimension * 0.6f,
                    center = Offset(size.width * 0.15f, size.height * 0.18f),
                )
            }
        }
    }
}

// a bitmap filling the area (cropped), zoomed in by [zoom] and moved by [shift], a share of the area's size
internal fun DrawScope.drawCropped(image: ImageBitmap, alpha: Float, zoom: Float = 1f, shift: Offset = Offset.Zero) {
    val imageRatio = image.width.toFloat() / image.height.coerceAtLeast(1)
    val areaRatio = size.width / size.height.coerceAtLeast(1f)
    var sw: Float
    var sh: Float
    if (imageRatio > areaRatio) {
        sh = image.height.toFloat()
        sw = sh * areaRatio
    } else {
        sw = image.width.toFloat()
        sh = sw / areaRatio
    }
    sw /= zoom.coerceAtLeast(1f)
    sh /= zoom.coerceAtLeast(1f)
    val sx = ((image.width - sw) / 2f - shift.x * sw).coerceIn(0f, (image.width - sw).coerceAtLeast(0f))
    val sy = ((image.height - sh) / 2f - shift.y * sh).coerceIn(0f, (image.height - sh).coerceAtLeast(0f))
    drawImage(
        image,
        srcOffset = IntOffset(sx.toInt(), sy.toInt()),
        srcSize = IntSize(sw.toInt().coerceAtLeast(1), sh.toInt().coerceAtLeast(1)),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Medium,
    )
}

// ---------------------------------------------------------------------------------------------
// the card
// ---------------------------------------------------------------------------------------------

@Composable
internal fun ShareItemCard(session: ItemShareSession, modifier: Modifier = Modifier) {
    val look = session.look
    val ink = inkOf(look)
    val shape = RoundedCornerShape(CardCorner)
    val frost = session.frost
    val blurred = session.coverBlur
    Column(
        modifier
            .requiredWidth(ItemCardWidth)
            .clip(shape)
            .drawBehind {
                when (look) {
                    CardLook.Glass -> drawRect(Color.Black.copy(alpha = 0.22f))
                    CardLook.Light -> drawRect(Color.White.copy(alpha = 0.9f))
                    CardLook.Dark -> drawRect(Color(0xFF0C0C0E).copy(alpha = 0.6f))
                }
                if (blurred != null) {
                    drawCropped(blurred, frost * (if (look == CardLook.Glass) 0.75f else 0.3f))
                }
                if (look == CardLook.Glass) drawRect(Color.White.copy(alpha = 0.08f))
            }
            .border(1.dp, ink.copy(alpha = 0.16f), shape)
            .padding(16.dp),
    ) {
        CardBody(session, ink)
        AnimatedVisibility(
            visible = session.withRows && session.hasRows,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            ItemRows(session.item, ink)
        }
        Spacer(Modifier.height(14.dp))
        CardFooter(session, ink)
    }
}

@Composable
private fun ColumnScope.CardBody(session: ItemShareSession, ink: Color) {
    val item = session.item
    when (item.kind) {
        ShareKind.ALBUM -> {
            AlbumHero(session, ink)
            Titles(item.title, item.subtitle, ink, label = null)
        }
        ShareKind.ARTIST -> {
            Pic(session.cover, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)), ink)
            Titles(item.title, item.subtitle, ink, label = null)
        }
        ShareKind.PLAYLIST -> {
            PlaylistCollage(session, ink)
            Titles(item.title, item.subtitle, ink, label = null)
        }
        ShareKind.ROULETTE -> {
            Pic(session.cover, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)), ink)
            Titles(item.title, item.subtitle, ink, label = stringResource(R.string.share_item_roulette_line))
        }
        ShareKind.RADIO -> {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Disc(session, 200.dp)
                LiveTag(Modifier.align(Alignment.TopStart))
            }
            Titles(item.title, item.detail ?: item.subtitle, ink, label = stringResource(R.string.share_item_listening))
        }
        ShareKind.TV -> {
            TvScreen(session, ink)
            Titles(item.title, item.detail ?: item.subtitle, ink, label = stringResource(R.string.share_item_watching))
        }
        ShareKind.PODCAST -> {
            PodcastDoor(session, ink)
            Waves(item.title, ink)
            Titles(item.title, item.subtitle, ink, label = stringResource(R.string.share_item_podcast_line))
        }
        ShareKind.AUDIOBOOK -> {
            BookSideways(session, ink)
            Titles(item.title, item.subtitle, ink, label = stringResource(R.string.share_item_listening))
        }
        ShareKind.MOVIE -> MovieTicket(session, ink)
        ShareKind.VIDEO -> {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp))) {
                Pic(session.cover, Modifier.fillMaxSize(), ink)
                PlayDot(Modifier.align(Alignment.Center))
                item.badge?.let { Badge(it, Modifier.align(Alignment.BottomEnd).padding(8.dp)) }
            }
            Titles(item.title, item.subtitle, ink, label = stringResource(R.string.share_item_watch_line))
        }
        ShareKind.CLIP -> {
            Box(Modifier.align(Alignment.CenterHorizontally).width(170.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(16.dp))) {
                Pic(session.cover, Modifier.fillMaxSize(), ink)
                PlayDot(Modifier.align(Alignment.Center))
                item.badge?.let { Badge(it, Modifier.align(Alignment.BottomEnd).padding(8.dp)) }
            }
            Titles(item.title, item.subtitle, ink, label = stringResource(R.string.share_item_watch_line))
        }
        ShareKind.MUSIC_MAP -> {
            Globe(session, ink)
            Titles(item.title, item.subtitle, ink, label = stringResource(R.string.share_item_map_line))
        }
        ShareKind.RECOGNIZED -> {
            Box(Modifier.fillMaxWidth().aspectRatio(1.25f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val base = size.height * 0.30f
                    for (i in 1..4) drawCircle(ink.copy(alpha = 0.34f / i), radius = base + i * size.height * 0.055f, center = c, style = Stroke(1.6.dp.toPx()))
                }
                Pic(session.cover, Modifier.fillMaxHeight(0.6f).aspectRatio(1f).clip(CircleShape), ink)
            }
            Titles(item.title, item.subtitle, ink, label = stringResource(R.string.share_item_found))
        }
        ShareKind.ROOM -> RoomBody(session, ink)
        ShareKind.PROFILE -> {
            Pic(session.cover, Modifier.align(Alignment.CenterHorizontally).size(76.dp).clip(CircleShape), ink)
            Spacer(Modifier.height(8.dp))
            Text(item.title, style = text(20f, FontWeight.Bold, ink), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
            item.subtitle?.let { Text(it, style = text(12f, FontWeight.SemiBold, ink.copy(alpha = 0.72f), -0.2f), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth()) }
            Spacer(Modifier.height(12.dp))
            session.link?.let { ShareQr(it, Modifier.align(Alignment.CenterHorizontally).size(190.dp)) }
        }
        ShareKind.POST -> PostBody(session, ink)
        ShareKind.PLAYER -> PlayerDesignBody(item, ink)
    }
}

// the label over the title, the title, and the small line under it
@Composable
private fun Titles(title: String, subtitle: String?, ink: Color, label: String?) {
    Spacer(Modifier.height(12.dp))
    if (label != null) Text(label, style = text(11f, FontWeight.SemiBold, ink.copy(alpha = 0.7f), -0.1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(title, style = text(19f, FontWeight.Bold, ink, -0.7f).copy(lineHeight = 22.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (!subtitle.isNullOrBlank()) {
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = text(12f, FontWeight.SemiBold, ink.copy(alpha = 0.72f), -0.2f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ItemRows(item: ShareItem, ink: Color) {
    val numbered = item.kind == ShareKind.MUSIC_MAP
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.16f)))
        item.rows.take(8).forEachIndexed { index, row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (numbered) Text("${index + 1}", style = text(11f, FontWeight.Bold, ink.copy(alpha = 0.6f)), modifier = Modifier.width(18.dp))
                Text(row.left, style = text(12f, FontWeight.SemiBold, ink, -0.2f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (row.right.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(row.right, style = text(11f, FontWeight.Medium, ink.copy(alpha = 0.6f), -0.1f), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.CardFooter(session: ItemShareSession, ink: Color) {
    val link = session.link
    val bigQr = session.item.kind == ShareKind.ROOM || session.item.kind == ShareKind.PROFILE
    // the code's size comes from how many squares it has, so every square is wide enough for a camera to read in the picture
    val matrix = rememberQrMatrix(if (bigQr) null else link)
    val side = matrix?.let { qrSide(it.width) }
    // beside the name when it fits there, on a row of its own when it doesn't
    val beside = side != null && side <= QrBesideMax
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(rememberAppMarkPainter(), contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.share_item_footer), style = text(12f, FontWeight.Bold, ink), modifier = Modifier.weight(1f))
        if (beside && matrix != null) ShareQr(matrix, Modifier.size(side!!))
    }
    if (!beside && matrix != null && side != null) {
        Spacer(Modifier.height(10.dp))
        ShareQr(matrix, Modifier.align(Alignment.CenterHorizontally).size(side))
    }
}

// ---------------------------------------------------------------------------------------------
// the heroes
// ---------------------------------------------------------------------------------------------

@Composable
private fun Pic(bitmap: ImageBitmap?, modifier: Modifier, ink: Color, scale: ContentScale = ContentScale.Crop) {
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, contentScale = scale, modifier = modifier)
    } else {
        Spacer(modifier.background(ink.copy(alpha = 0.14f)))
    }
}

// a record with the picture on its label; drawn flat, which every phone can draw and export
@Composable
private fun Disc(session: ItemShareSession, size: Dp, modifier: Modifier = Modifier) {
    DiscCover(
        style = PlayerCoverStyle.DISC_SMALL_LABEL,
        artworkUrl = null,
        discName = "",
        realistic = false,
        editMode = false,
        rotationProvider = { 0f },
        modifier = modifier.size(size),
        cacheSurface = false,
        labelFraction = 0.526f,
        labelContent = { Pic(session.cover, Modifier.fillMaxSize(), Color.White) },
    )
}

@Composable
private fun AlbumHero(session: ItemShareSession, ink: Color) {
    Box(Modifier.fillMaxWidth().height(200.dp)) {
        Disc(session, 190.dp, Modifier.align(Alignment.CenterEnd))
        Pic(session.cover, Modifier.size(190.dp).clip(RoundedCornerShape(14.dp)), ink)
    }
}

@Composable
private fun PlaylistCollage(session: ItemShareSession, ink: Color) {
    val pictures = listOf(session.cover) + session.images
    val shape = RoundedCornerShape(20.dp)
    if (pictures.count { it != null } < 4) {
        Pic(session.cover, Modifier.fillMaxWidth().aspectRatio(1f).clip(shape), ink)
        return
    }
    Column(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (row in 0..1) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (column in 0..1) Pic(pictures.getOrNull(row * 2 + column), Modifier.weight(1f).fillMaxHeight(), ink)
            }
        }
    }
}

@Composable
private fun LiveTag(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Box(Modifier.size(6.dp).background(Color(0xFFFF4D4D), CircleShape))
        Spacer(Modifier.width(5.dp))
        Text(stringResource(R.string.share_item_live), style = text(10f, FontWeight.Bold, Color.White, 0f))
    }
}

@Composable
private fun Badge(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        style = text(10f, FontWeight.Bold, Color.White, 0f),
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun PlayDot(modifier: Modifier = Modifier) {
    Box(modifier.size(46.dp).background(Color.White.copy(alpha = 0.92f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.play), contentDescription = null, tint = Color(0xFF141414), modifier = Modifier.size(22.dp))
    }
}

// a television: the channel's logo on its screen, in a dark frame
@Composable
private fun TvScreen(session: ItemShareSession, ink: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF111114))
            .padding(6.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(Color(0xFF26262B)),
        contentAlignment = Alignment.Center,
    ) {
        Pic(session.cover, Modifier.fillMaxSize().padding(22.dp), Color.White, ContentScale.Fit)
        LiveTag(Modifier.align(Alignment.TopStart).padding(8.dp))
    }
}

// the show's picture in a plain door frame in the genre's colour
@Composable
private fun ColumnScope.PodcastDoor(session: ItemShareSession, ink: Color) {
    val tone = session.palette.firstOrNull() ?: Color(0xFF5A5A5E)
    Box(
        Modifier
            .align(Alignment.CenterHorizontally)
            .width(170.dp)
            .aspectRatio(0.8f)
            .clip(RoundedCornerShape(topStart = 85.dp, topEnd = 85.dp, bottomStart = 8.dp, bottomEnd = 8.dp))
            .background(tone)
            .padding(7.dp)
            .clip(RoundedCornerShape(topStart = 78.dp, topEnd = 78.dp, bottomStart = 4.dp, bottomEnd = 4.dp)),
    ) {
        Pic(session.cover, Modifier.fillMaxSize(), ink)
    }
}

// sound waves under the door; the same title always draws the same ones
@Composable
private fun Waves(seed: String, ink: Color) {
    val heights = remember(seed) {
        var state = seed.hashCode().toLong() xor 0x5DEECE66DL
        List(44) {
            state = (state * 25214903917L + 11L) and 0xFFFFFFFFFFFFL
            0.2f + 0.8f * ((state shr 16) % 100) / 100f
        }
    }
    Canvas(Modifier.fillMaxWidth().padding(top = 12.dp).height(28.dp)) {
        val step = size.width / heights.size
        heights.forEachIndexed { i, h ->
            val bar = size.height * h
            drawRoundRect(
                ink.copy(alpha = 0.7f),
                topLeft = Offset(i * step + step * 0.2f, (size.height - bar) / 2f),
                size = Size(step * 0.6f, bar),
                cornerRadius = CornerRadius(step * 0.3f),
            )
        }
    }
}

// a book seen from the side: its cover with the edge of its pages
@Composable
private fun ColumnScope.BookSideways(session: ItemShareSession, ink: Color) {
    val item = session.item
    Row(Modifier.align(Alignment.CenterHorizontally).height(210.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.fillMaxHeight().aspectRatio(2f / 3f)) {
            val cover = session.cover
            if (cover != null) {
                Image(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp)))
            } else {
                // no picture: the cloth cover with the title and the author, which needs no download
                BookCover(title = item.title, author = item.subtitle.orEmpty(), coverUrl = null, width = 140.dp)
            }
        }
        Canvas(Modifier.width(9.dp).fillMaxHeight(0.97f)) {
            drawRect(Color(0xFFEDE6D6))
            var y = 2f
            while (y < size.height) {
                drawLine(Color(0xFFB9AE96), Offset(0f, y), Offset(size.width, y), strokeWidth = 0.6f)
                y += 3.2f
            }
            drawRect(Color.Black.copy(alpha = 0.12f), topLeft = Offset(size.width * 0.7f, 0f), size = Size(size.width * 0.3f, size.height))
        }
    }
}

// a cinema ticket: the poster, a dotted line with a notch at each end, and the lines under it
@Composable
private fun ColumnScope.MovieTicket(session: ItemShareSession, ink: Color) {
    val item = session.item
    val poster = session.cover
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithTicketNotches(ink),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.78f).clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))) {
            if (poster != null) {
                Pic(poster, Modifier.fillMaxSize(), ink)
            } else {
                // no poster: the title is printed on a poster of the picture's colours
                val first = session.palette.firstOrNull() ?: Color(0xFF5A3A2A)
                val second = session.palette.getOrNull(1) ?: first
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(first, second))), contentAlignment = Alignment.Center) {
                    Text(item.title, style = text(30f, FontWeight.Bold, Color.White, -1.2f).copy(lineHeight = 32.sp), textAlign = TextAlign.Center, maxLines = 4, modifier = Modifier.padding(16.dp))
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (poster != null) {
            Text(item.title, style = text(18f, FontWeight.Bold, ink, -0.6f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(stringResource(R.string.share_item_recommend), style = text(11f, FontWeight.SemiBold, ink.copy(alpha = 0.7f), -0.1f))
        item.detail?.takeIf { it.isNotBlank() }?.let { Text(it, style = text(12f, FontWeight.SemiBold, ink.copy(alpha = 0.72f), -0.2f), maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

// the dotted tear line across the ticket and its two round bites out of the sides
private fun Modifier.drawWithTicketNotches(ink: Color): Modifier = this.then(
    Modifier.drawWithContent {
        drawContent()
        val y = size.width / 0.78f
        val r = 7.dp.toPx()
        val dash = 5.dp.toPx()
        var x = r * 2f
        while (x < size.width - r * 2f) {
            drawLine(ink.copy(alpha = 0.5f), Offset(x, y + 8.dp.toPx()), Offset(x + dash * 0.6f, y + 8.dp.toPx()), strokeWidth = 1.2.dp.toPx(), cap = StrokeCap.Round)
            x += dash * 1.4f
        }
        drawCircle(Color.Black, r, Offset(0f, y + 8.dp.toPx()), blendMode = BlendMode.Clear)
        drawCircle(Color.Black, r, Offset(size.width, y + 8.dp.toPx()), blendMode = BlendMode.Clear)
    },
)

// the globe of dots turned to the country, whose own dots are lit
@Composable
private fun Globe(session: ItemShareSession, ink: Color) {
    val globe = session.globe
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val radius = size.minDimension / 2f
        val centre = Offset(size.width / 2f, size.height / 2f)
        drawCircle(ink.copy(alpha = 0.07f), radius, centre)
        if (globe != null) {
            drawDots(globe.base, centre, radius, ink.copy(alpha = 0.42f), 1.7.dp.toPx())
            drawDots(globe.hot, centre, radius, Color(0xFF3DDC84), 2.6.dp.toPx())
        }
        drawCircle(ink.copy(alpha = 0.2f), radius, centre, style = Stroke(1.dp.toPx()))
    }
}

private fun DrawScope.drawDots(points: FloatArray, centre: Offset, radius: Float, color: Color, dot: Float) {
    if (points.isEmpty()) return
    val out = ArrayList<Offset>(points.size / 2)
    var i = 0
    while (i + 1 < points.size) {
        out.add(Offset(centre.x + points[i] * radius * 0.96f, centre.y + points[i + 1] * radius * 0.96f))
        i += 2
    }
    drawPoints(out, PointMode.Points, color, strokeWidth = dot, cap = StrokeCap.Round)
}

// the room: the code big, the people who are in, and a big QR to scan and come in
@Composable
private fun ColumnScope.RoomBody(session: ItemShareSession, ink: Color) {
    val item = session.item
    val faces = (listOf(session.cover) + session.images).take(3)
    Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
        faces.forEach { Pic(it, Modifier.size(34.dp).clip(CircleShape).border(2.dp, ink.copy(alpha = 0.4f), CircleShape), ink) }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        item.code ?: item.title,
        style = text(38f, FontWeight.Bold, ink, 2f),
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(stringResource(R.string.share_item_room_line), style = text(12f, FontWeight.SemiBold, ink.copy(alpha = 0.72f), -0.2f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    item.subtitle?.let { Text(it, style = text(11f, FontWeight.Medium, ink.copy(alpha = 0.6f), -0.1f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth()) }
    Spacer(Modifier.height(12.dp))
    session.link?.let { ShareQr(it, Modifier.align(Alignment.CenterHorizontally).size(200.dp)) }
}

// a player design: the design itself drawn small with an example song, what it is made of and who each piece comes from; never the song that plays
@Composable
private fun PlayerDesignBody(item: ShareItem, ink: Color) {
    val design = remember(item) { PlayerDesigns.fromLink(item.open["s"], item.open["p"], item.open["n"], item.title) }
    if (design == null) {
        Titles(item.title, null, ink, label = null)
        return
    }
    val origins = remember(design) { PlayerDesigns.originsOf(design.pieces) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // the real design at a phone's size, shrunk into the card
        Box(Modifier.width(112.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, ink.copy(alpha = 0.2f), RoundedCornerShape(16.dp))) {
            FitScaled(360.dp, 640.dp, Modifier.fillMaxWidth()) { PlayerDesignPreview(design.style, design.pieces, Modifier.fillMaxSize()) }
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.pe_made_of), style = text(11f, FontWeight.SemiBold, ink.copy(alpha = 0.7f), -0.1f), maxLines = 1)
            Text(design.style.displayName, style = text(13f, FontWeight.Bold, ink, -0.3f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            origins.forEach { (slot, source) ->
                val where = stringResource(if (source == PieceSource.DEZZY) R.string.pe_tag_dezzy else R.string.pe_tag_mochy)
                Text(
                    stringResource(R.string.pe_origin_item, stringResource(slot.labelRes), where),
                    style = text(11f, FontWeight.SemiBold, ink.copy(alpha = 0.8f), -0.1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    Titles(design.name, stringResource(R.string.pe_share_note), ink, label = null)
}

// a community post: who wrote it, what they wrote (six lines at most) and the song with it
@Composable
private fun PostBody(session: ItemShareSession, ink: Color) {
    val item = session.item
    Row(verticalAlignment = Alignment.CenterVertically) {
        Pic(session.cover, Modifier.size(26.dp).clip(CircleShape), ink)
        Spacer(Modifier.width(8.dp))
        Text(item.title, style = text(13f, FontWeight.Bold, ink, -0.3f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(10.dp))
    Text(item.detail.orEmpty(), style = text(18f, FontWeight.Bold, ink, -0.6f).copy(lineHeight = 22.sp), maxLines = 6, overflow = TextOverflow.Ellipsis)
    if (!item.subtitle.isNullOrBlank()) {
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ink.copy(alpha = 0.08f)).padding(8.dp),
        ) {
            Pic(session.images.firstOrNull(), Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)), ink)
            Spacer(Modifier.width(8.dp))
            Text(item.subtitle, style = text(12f, FontWeight.SemiBold, ink, -0.2f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// the QR, black on white with room round it so any camera reads it
// ---------------------------------------------------------------------------------------------

/** the white border a camera needs round a code, in squares (the QR standard asks for four) */
private const val QrQuietSquares = 4

/** how wide each square is drawn: 2.5 dp is 7 px or more in a story picture and still 4 px in the wide one, where a phone camera reads it */
private val QrSquare = 2.5.dp

/** the widest a code can be and still sit beside the name */
private val QrBesideMax = 96.dp

/** the side of the code, border included, for a code of [squares] squares across; never under 64 dp */
internal fun qrSide(squares: Int): Dp = maxOf(64.dp, QrSquare * (squares + QrQuietSquares * 2))

@Composable
internal fun rememberQrMatrix(content: String?): BitMatrix? = remember(content) {
    if (content == null) null else runCatching {
        QRCodeWriter().encode(
            content, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L),
        )
    }.getOrNull()
}

/** black on white with its own size worked out from the link, for the places where the code sits at a fixed size ([modifier]) */
@Composable
internal fun ShareQr(content: String, modifier: Modifier = Modifier) {
    ShareQr(rememberQrMatrix(content), modifier)
}

@Composable
internal fun ShareQr(matrix: BitMatrix?, modifier: Modifier = Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(8.dp)).background(Color.White)) {
        val m = matrix ?: return@Canvas
        // the border is four squares wide, the same as the squares themselves
        val cell = size.minDimension / (m.width + QrQuietSquares * 2)
        val quiet = cell * QrQuietSquares
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m.get(x, y)) drawRect(Color.Black, Offset(quiet + x * cell, quiet + y * cell), Size(cell + 0.6f, cell + 0.6f))
        }
    }
}
