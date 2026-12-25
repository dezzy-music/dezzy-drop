// DjPortrait.kt: the DJ as she looks in her cabin, in flat layers taken from the real 3D scene. No 3D engine here: two pictures and a few small ones, about 3 MB in memory

package com.mochyy.mochymusic.ui.screens.dj

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import com.mochyy.mochymusic.dj.DjModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/** which picture: at the decks, or with the microphone in her hand. [face] is where the small face pictures go and [table] where the table starts, as shares of the picture */
internal enum class DjPortraitPose(val file: String, val faceX: Float, val faceY: Float, val table: Float) {
    DECKS("con", 0.30625f, 0.2353896f, 0.7552849f),
    MIC("loc", 0.2518518f, 0.2809634f, 0.8280836f),
}

private class DjPortraitBits(val faceX: Float, val faceY: Float, val table: Float, val room: ImageBitmap, val dj: ImageBitmap, val eyes: ImageBitmap, val mouthHalf: ImageBitmap, val mouthOpen: ImageBitmap)

/** from [folder] when the DJ in use has pictures of its own, or else the ones that come with the app */
private fun loadPortrait(context: Context, pose: DjPortraitPose, folder: File?): DjPortraitBits {
    fun read(part: String, opaque: Boolean = false): ImageBitmap {
        // the room has no see-through parts, so it takes half the memory
        val options = BitmapFactory.Options().apply { if (opaque) inPreferredConfig = Bitmap.Config.RGB_565 }
        val bitmap = (folder?.let { File(it, "${pose.file}_$part.webp").inputStream() } ?: context.assets.open("dj3d/retrato/${pose.file}_$part.webp")).use { BitmapFactory.decodeStream(it, null, options) }
        return requireNotNull(bitmap).asImageBitmap()
    }
    val place = folder?.let { JSONObject(File(it, "${pose.file}.json").readText()) }
    val face = place?.getJSONArray("cara")
    return DjPortraitBits(
        face?.getDouble(0)?.toFloat() ?: pose.faceX, face?.getDouble(1)?.toFloat() ?: pose.faceY, place?.getDouble("mesa")?.toFloat() ?: pose.table,
        read("fondo", opaque = true), read("dj"), read("ojos"), read("boca1"), read("boca2"),
    )
}

/** the same hue, bright enough for the grey room to look lit by it */
internal fun roomLight(color: Color): Color {
    val top = maxOf(color.red, color.green, color.blue)
    if (top < 0.02f) return Color(0xFF8A8A90)
    val lift = 0.86f / top
    return Color(color.red * lift, color.green * lift, color.blue * lift)
}

private const val BreathSeconds = 4.2f
private const val BlinkEvery = 3.7f
private const val BlinkSeconds = 0.13f
private const val PortraitStepNanos = 50_000_000L

/**
 * She fills the box, cut at the sides and at the bottom. She breathes, blinks and moves her mouth with [level];
 * everything that moves is read while drawing, twenty times a second, so nothing recomposes.
 * With [cutout] only the see-through DJ layer is drawn (no room), her face at 31% of the height and her body fading out near the table, for a 3D scene behind her.
 */
@Composable
internal fun DjPortrait(
    pose: DjPortraitPose,
    light: () -> Color,
    level: () -> Float,
    modifier: Modifier = Modifier,
    moving: Boolean = true,
    cutout: Boolean = false,
) {
    val context = LocalContext.current.applicationContext
    val models by DjModels.state.collectAsState()
    val bits by produceState<DjPortraitBits?>(null, pose, models.active, models.portrait) {
        value = withContext(Dispatchers.IO) {
            runCatching { loadPortrait(context, pose, DjModels.portraitFolder(context)) }
                .recoverCatching { loadPortrait(context, pose, null) }.getOrNull()
        }
    }
    val animate = rememberDjAnimate() && moving
    val clock = remember { mutableFloatStateOf(0f) }
    DjFrames(enabled = animate && bits != null, minStepNanos = PortraitStepNanos) { clock.floatValue += it }
    val currentLevel = rememberUpdatedState(level)
    Spacer(
        modifier.clipToBounds().then(if (cutout) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else Modifier).drawBehind {
            val art = bits ?: return@drawBehind
            val t = clock.floatValue
            val w = art.room.width.toFloat()
            val h = art.room.height.toFloat()
            val fill = maxOf(size.width / w, size.height / h)
            // cutout: the face box is 58% of the width, and its upper part sits at 31% of the height
            val look = size.width * 0.58f / art.eyes.width
            val lookTop = size.height * 0.31f - (h * art.faceY + art.eyes.height * 0.2f) * look
            withTransform({
                if (cutout) {
                    translate(size.width / 2f - (w * art.faceX + art.eyes.width / 2f) * look, lookTop)
                    scale(look, look, Offset.Zero)
                } else {
                    translate((size.width - w * fill) / 2f, 0f)
                    scale(fill, fill, Offset.Zero)
                }
            }) {
                if (!cutout) drawImage(art.room, colorFilter = ColorFilter.tint(light(), BlendMode.Modulate))
                val turn = 2f * PI.toFloat()
                withTransform({
                    // she stands behind the table, so she grows and leans from its edge
                    val foot = Offset(w / 2f, h * art.table)
                    rotate(0.5f * sin(turn * t / (BreathSeconds * 1.7f)), foot)
                    scale(1f, 1f + 0.005f * sin(turn * t / BreathSeconds), foot)
                }) {
                    drawImage(art.dj)
                    val face = Offset(w * art.faceX, h * art.faceY)
                    if (animate && t % BlinkEvery > BlinkEvery - BlinkSeconds) drawImage(art.eyes, face)
                    val voice = currentLevel.value()
                    if (voice > 0.42f) drawImage(art.mouthOpen, face) else if (voice > 0.12f) drawImage(art.mouthHalf, face)
                }
            }
            if (cutout) {
                // the body melts away above the table line
                val from = lookTop + h * (art.table - 0.19f) * look
                val to = lookTop + h * (art.table - 0.08f) * look
                drawRect(Brush.verticalGradient(listOf(Color.White, Color.Transparent), startY = from, endY = to), blendMode = BlendMode.DstIn)
            }
        },
    )
}
