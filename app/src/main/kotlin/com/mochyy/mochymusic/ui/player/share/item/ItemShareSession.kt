// ItemShareSession.kt: everything one open share keeps (the choices, the pictures already read as software bitmaps, the globe's dots), and how those pictures are read

package com.mochyy.mochymusic.ui.player.share.item

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.toBitmap
import com.mochyy.mochymusic.musicmap.MapShapes
import com.mochyy.mochymusic.ui.player.share.ShareBackground
import com.mochyy.mochymusic.ui.player.share.coverPalette
import com.mochyy.mochymusic.ui.utils.SoftBlurTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.sqrt

/** How the card's surface looks. */
internal enum class CardLook { Glass, Light, Dark }

/** The three pictures a card can be exported as; the numbers are the picture's size in picture units (dp at design size). */
internal enum class ShareFormat(val designWidth: Float, val designHeight: Float) {
    Story(360f, 640f),
    Square(360f, 360f),
    Wide(640f, 360f),
}

/** The globe's dots already turned to face the country: x and y pairs from -1 to 1, in front only. */
internal class GlobeDots(val base: FloatArray, val hot: FloatArray)

@Stable
internal class ItemShareSession(val item: ShareItem) {
    // null is see-through
    var background by mutableStateOf<ShareBackground?>(ShareBackground.FromMusic)
    var backgroundOffset by mutableStateOf(Offset.Zero)
    var backgroundScale by mutableFloatStateOf(1f)

    var cardOnly by mutableStateOf(false)
    var fromMoment by mutableStateOf(item.moment != null)
    var withRows by mutableStateOf(false)
    var look by mutableStateOf(CardLook.Glass)
    var frost by mutableFloatStateOf(0.6f)
    var format by mutableStateOf(ShareFormat.Story)

    // the pictures, all read before anything is drawn for export
    var loaded by mutableStateOf(false)
    var palette by mutableStateOf(listOf(Color(0xFF3A3A3C), Color(0xFF242426)))
    var cover by mutableStateOf<ImageBitmap?>(null)
    var coverBlur by mutableStateOf<ImageBitmap?>(null)
    var images by mutableStateOf<List<ImageBitmap?>>(emptyList())
    var picture by mutableStateOf<ImageBitmap?>(null)
    var pictureBlur by mutableStateOf<ImageBitmap?>(null)
    var pictureUri: Uri? = null
    var globe by mutableStateOf<GlobeDots?>(null)

    var offscreenHost: ViewGroup? = null

    val moment: ShareMoment? get() = item.moment
    val link: String? get() = ShareLinks.of(item, fromMoment && item.moment != null)
    val hasRows: Boolean get() = item.rows.isNotEmpty()

    /** drops the references to the pictures so the memory is free as soon as the share closes */
    fun release() {
        cover = null
        coverBlur = null
        images = emptyList()
        picture = null
        pictureBlur = null
        globe = null
        offscreenHost = null
    }
}

internal suspend fun ItemShareSession.loadPictures(context: Context) {
    val url = item.imageUrl
    palette = coverPalette(context, url)
    cover = readBitmap(context, url, 900)
    coverBlur = readBitmap(context, url, 192, SoftBlurTransformation())
    images = item.extraImages.take(4).map { readBitmap(context, it, 360) }
    if (item.kind == ShareKind.MUSIC_MAP) globe = runCatching { buildGlobe(context, item.countryCode) }.getOrNull()
    loaded = true
}

// your own picture, big enough for the export, and a soft blurred copy
internal suspend fun ItemShareSession.loadOwnPicture(context: Context, uri: Uri) {
    if (pictureUri == uri && picture != null) return
    pictureUri = uri
    picture = readBitmap(context, uri, 1440)
    pictureBlur = readBitmap(context, uri, 220, SoftBlurTransformation(width = 160, radius = 3))
}

// read into memory rather than onto the gpu, so the export's drawing can use them and none come out blank
private suspend fun readBitmap(context: Context, data: Any?, size: Int, blur: SoftBlurTransformation? = null): ImageBitmap? {
    if (data == null || (data is String && data.isBlank())) return null
    return withContext(Dispatchers.IO) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(data)
                .size(size)
                .allowHardware(false)
                .apply { if (blur != null) transformations(blur) }
                .build()
            context.imageLoader.execute(request).image?.toBitmap()?.asImageBitmap()
        }.getOrNull()
    }
}

// the land dots turned so the country sits in the middle; the country's own dots are kept apart to light them
private suspend fun buildGlobe(context: Context, countryCode: String?): GlobeDots = withContext(Dispatchers.Default) {
    val shapes = MapShapes.load(context)
    val code = countryCode?.uppercase().orEmpty()
    val owner = shapes.codes.indexOf(code)
    val box = shapes.shape(code)
    val lon = if (box == null) 0.0 else Math.toRadians(((if (box.east < box.west) box.west + box.east + 360f else box.west + box.east) / 2f).toDouble())
    val lat = if (box == null) 0.35 else Math.toRadians(((box.south + box.north) / 2f).toDouble())
    // the point facing us, and the two directions across the globe from it
    val cx = (Math.cos(lat) * Math.cos(lon)).toFloat()
    val cy = (Math.cos(lat) * Math.sin(lon)).toFloat()
    val cz = Math.sin(lat).toFloat()
    var ex = -cy
    var ey = cx
    val eLen = max(sqrt(ex * ex + ey * ey), 1e-6f)
    ex /= eLen
    ey /= eLen
    val nx = cy * 0f - cz * ey
    val ny = cz * ex - cx * 0f
    val nz = cx * ey - cy * ex
    val base = ArrayList<Float>()
    val hot = ArrayList<Float>()
    val v = shapes.vectors
    for (i in 0 until shapes.size) {
        val x = v[i * 3]
        val y = v[i * 3 + 1]
        val z = v[i * 3 + 2]
        if (x * cx + y * cy + z * cz <= 0.02f) continue
        val px = x * ex + y * ey
        val py = x * nx + y * ny + z * nz
        val target = if (shapes.owner[i] == owner && owner >= 0) hot else base
        target.add(px)
        target.add(-py)
    }
    GlobeDots(base.toFloatArray(), hot.toFloatArray())
}
