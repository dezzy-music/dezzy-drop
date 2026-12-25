// ListenTogetherKit.kt: the pieces every Listen together page shares (colours, covers, faces, buttons, chat helpers)

package com.mochyy.mochymusic.ui.screens.listentogether

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.listentogether.ChatMessagePayload
import com.mochyy.mochymusic.listentogether.TrackInfo
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.utils.resize
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/* ---------------- colours: the pages are dark whatever the theme, the way the sketch is ---------------- */

/** the accent and the ink that reads on top of it (contrast at least 4.5:1) */
@Immutable
internal class LtAccentColors(val color: Color, val ink: Color)

/** the peach of the sketch: used until a cover has been read, and when a cover has no colour to give */
private val PeachAccent = LtAccentColors(Color(0xFFFFC2A3), Color(0xFF3A1206))

private val LocalLtAccent = staticCompositionLocalOf { PeachAccent }

/** these read the accent of the nearest [ProvideLtAccent]; outside one they are the peach */
internal val LtAccent: Color @Composable get() = LocalLtAccent.current.color
internal val LtAccentInk: Color @Composable get() = LocalLtAccent.current.ink

private val accentCache = LruCache<String, LtAccentColors>(48)

/** the playing cover's accent, found once per cover off the main thread; the peach shows meanwhile */
@Composable
internal fun ProvideLtAccent(coverUrl: String?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var accent by remember(coverUrl) { mutableStateOf(coverUrl?.let { accentCache.get(it) } ?: PeachAccent) }
    LaunchedEffect(coverUrl) {
        if (coverUrl == null || accentCache.get(coverUrl) != null) return@LaunchedEffect
        val found = try {
            val bitmap = withContext(Dispatchers.IO) {
                context.imageLoader.execute(
                    ImageRequest.Builder(context).data(coverUrl).size(112, 112).allowHardware(false).build(),
                ).image?.toBitmap()
            }
            bitmap?.let { withContext(Dispatchers.Default) { accentFrom(it) } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        accentCache.put(coverUrl, found ?: PeachAccent)
        if (found != null) accent = found
    }
    CompositionLocalProvider(LocalLtAccent provides accent, content = content)
}

/** the cover's most vivid colour, made light enough for a dark page, with an ink that passes 4.5:1 */
private fun accentFrom(bitmap: android.graphics.Bitmap): LtAccentColors? {
    val palette = Palette.from(bitmap).maximumColorCount(16).generate()
    val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch
        ?: return null
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(swatch.rgb, hsl)
    if (hsl[1] < 0.1f) return null // a grey cover: keep the peach
    hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
    hsl[2] = 0.76f
    val accent = ColorUtils.HSLToColor(hsl)
    hsl[1] = hsl[1].coerceAtMost(0.7f)
    hsl[2] = 0.1f
    var ink = ColorUtils.HSLToColor(hsl)
    if (ColorUtils.calculateContrast(ink, accent) < 4.5) ink = android.graphics.Color.BLACK
    return LtAccentColors(Color(accent), Color(ink))
}

internal val LtGlass = Color.White.copy(alpha = 0.13f)
internal val LtSoft = Color.White.copy(alpha = 0.72f)
internal val LtField = Color(0xFF1C1C1E)

/** the six faces the sketch uses, picked by the person's id so each keeps theirs */
private val FacePairs = listOf(
    Color(0xFFE58FA6) to Color(0xFF7B2746),
    Color(0xFFF2B36B) to Color(0xFF8A4416),
    Color(0xFF8FB4F0) to Color(0xFF2C4482),
    Color(0xFFC79BE8) to Color(0xFF57307E),
)

/* ---------------- text and buttons ---------------- */

@Composable
internal fun LtText(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 15.sp,
    weight: FontWeight = FontWeight.Medium,
    color: Color = Color.White,
    maxLines: Int = Int.MAX_VALUE,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
) {
    // 12 sp is the floor for any text on these pages
    Text(
        text = text,
        modifier = modifier,
        fontFamily = InterFontFamily,
        fontSize = if (size.value < 12f) 12.sp else size,
        fontWeight = weight,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        letterSpacing = letterSpacing,
        lineHeight = lineHeight,
    )
}

@Composable
internal fun LtIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    glass: Boolean = true,
    container: Color? = null,
    tint: Color = Color.White,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
) {
    val bg = container ?: if (glass) LtGlass else Color.Transparent
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** a pill button: white filled, or the soft glass one */
@Composable
internal fun LtPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    @DrawableRes icon: Int? = null,
    height: Dp = 52.dp,
    enabled: Boolean = true,
    textColor: Color? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val fg = textColor ?: if (filled) Color.Black else Color.White
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(if (filled) Color.White else LtGlass)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(20.dp))
        LtText(text, size = 15.sp, weight = FontWeight.SemiBold, color = fg, maxLines = 1)
        trailing?.invoke()
    }
}

/* ---------------- insets ---------------- */

@Composable
internal fun ltTopInset(): Dp = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()

/** the bottom the app already keeps clear for the system bar and the mini player */
@Composable
internal fun ltBottomInset(): Dp = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()

/* ---------------- covers: one tiny copy scaled up instead of a live blur ---------------- */

@Composable
internal fun rememberCoverRequest(url: String?, px: Int, fixed: Int? = null): ImageRequest? {
    val context = LocalContext.current
    return remember(url, px, fixed, context) {
        url?.let {
            ImageRequest.Builder(context).data(it.resize(px, px)).apply { if (fixed != null) size(fixed, fixed) }.build()
        }
    }
}

/** the cover over the whole top of a page, melting into its tiny blurred copy and then into black */
@Composable
internal fun CoverHero(url: String?, height: Dp, modifier: Modifier = Modifier) {
    val sharp = rememberCoverRequest(url, 720)
    val tiny = rememberCoverRequest(url, 64, fixed = 24)
    Box(modifier.fillMaxWidth().height(height)) {
        if (sharp != null && tiny != null) {
            AsyncImage(sharp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            AsyncImage(
                model = tiny,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(0f to Color.Transparent, 0.42f to Color.Transparent, 0.78f to Color.Black),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        } else {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF3A1226), Color.Black))))
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.24f to Color.Transparent,
                    0.45f to Color.Black.copy(alpha = 0.12f),
                    0.76f to Color.Black.copy(alpha = 0.62f),
                    1f to Color.Black,
                ),
            ),
        )
    }
}

/** the page's colours taken from the cover: its 24 px copy scaled up behind a dark wash */
@Composable
internal fun CoverWash(url: String?, modifier: Modifier = Modifier) {
    val tiny = rememberCoverRequest(url, 64, fixed = 24)
    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (tiny != null) {
            AsyncImage(tiny, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.62f), Color.Black.copy(alpha = 0.86f))),
            ),
        )
    }
}

/** a square (or round) cover at a fixed size */
@Composable
internal fun CoverArt(url: String?, size: Dp, shape: Shape, modifier: Modifier = Modifier) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val request = rememberCoverRequest(url, px)
    Box(modifier.size(size).clip(shape).background(Color.White.copy(alpha = 0.08f))) {
        if (request != null) AsyncImage(request, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** a cover filling whatever box it is given */
@Composable
internal fun CoverFill(url: String?, modifier: Modifier = Modifier) {
    val request = rememberCoverRequest(url, 400)
    Box(modifier.background(Color.White.copy(alpha = 0.08f))) {
        if (request != null) AsyncImage(request, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/* ---------------- faces ---------------- */

internal fun faceInitial(name: String): String =
    name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"

@Composable
internal fun Face(name: String, id: String, size: Dp, modifier: Modifier = Modifier, ring: Color? = null) {
    val pair = FacePairs[(id.hashCode() and Int.MAX_VALUE) % FacePairs.size]
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(pair.first, pair.second))),
        contentAlignment = Alignment.Center,
    ) {
        LtText(faceInitial(name), size = (size.value * 0.4f).sp, weight = FontWeight.ExtraBold)
        if (ring != null) {
            Box(Modifier.fillMaxSize().drawBehind { drawCircle(ring, radius = this.size.minDimension / 2f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx())) })
        }
    }
}

/** overlapping faces, the first on top of nothing and each next one tucked under the one before */
@Composable
internal fun Faces(people: List<Pair<String, String>>, size: Dp, modifier: Modifier = Modifier) {
    Row(modifier) {
        people.forEachIndexed { index, (name, id) ->
            Face(name, id, size, Modifier.offset(x = -(size * 0.27f) * index).drawBehind {
                drawCircle(Color.Black.copy(alpha = 0.55f), radius = this.size.minDimension / 2f + 2.dp.toPx())
            })
        }
    }
}

/** the width the overlapped faces really take, for the layouts that sit beside them */
internal fun facesWidth(count: Int, size: Dp): Dp = if (count <= 0) 0.dp else size + (size * 0.73f) * (count - 1)

/* ---------------- little animations ---------------- */

/** three bars that dance; only composed on the page being shown, so nothing runs behind it */
@Composable
internal fun EqBars(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "eq")
    val a = transition.animateFloat(0.4f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b = transition.animateFloat(1f, 0.4f, infiniteRepeatable(tween(680, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val c = transition.animateFloat(0.5f, 1f, infiniteRepeatable(tween(400, easing = LinearEasing), RepeatMode.Reverse), label = "c")
    Box(
        modifier
            .size(width = 13.dp, height = 14.dp)
            .drawBehind {
                val w = 3.dp.toPx()
                val gap = 2.dp.toPx()
                listOf(a.value, b.value, c.value).forEachIndexed { i, f ->
                    val h = size.height * f
                    drawRect(color, topLeft = Offset(i * (w + gap), size.height - h), size = Size(w, h))
                }
            },
    )
}

/* ---------------- chat helpers ---------------- */

internal fun formatMs(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}

internal fun MediaMetadata.toTrackInfo() = TrackInfo(
    id = id,
    title = title,
    artist = artists.joinToString(", ") { it.name },
    album = album?.title,
    duration = duration * 1000L,
    thumbnail = thumbnailUrl,
)

/** a song in a chat message, the same JSON OpenTune sends: {"type":"song","id","title","artist","thumbnail"} */
internal fun songMessageJson(track: TrackInfo): String = JsonObject(
    mapOf(
        "type" to JsonPrimitive("song"),
        "id" to JsonPrimitive(track.id),
        "title" to JsonPrimitive(track.title),
        "artist" to JsonPrimitive(track.artist),
        "thumbnail" to JsonPrimitive(track.thumbnail.orEmpty()),
    ),
).toString()

private val ChatJson = Json { ignoreUnknownKeys = true }

/** the song a chat message carries, or null when it is plain text */
internal fun parseSharedSong(message: String): TrackInfo? {
    if (!message.startsWith("{") || !message.contains("song")) return null
    return try {
        val obj = ChatJson.parseToJsonElement(message).jsonObject
        if (obj["type"]?.jsonPrimitive?.contentOrNull != "song") return null
        val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (id.isBlank()) return null
        TrackInfo(
            id = id,
            title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            artist = obj["artist"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            thumbnail = obj["thumbnail"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
        )
    } catch (e: Exception) {
        null
    }
}

/** the short text a reply quotes: the words, the song's title, or a label for a voice note */
internal fun chatPreview(message: ChatMessagePayload): String = when {
    message.type == "audio" -> "🎤"
    else -> parseSharedSong(message.message)?.title ?: message.message.take(120)
}

/** the screen-reader name for something with a visible label that is also an icon */
internal fun Modifier.described(text: String): Modifier = semantics { contentDescription = text }

internal fun Modifier.glassBg(shape: Shape): Modifier = this.clip(shape).background(LtGlass)
