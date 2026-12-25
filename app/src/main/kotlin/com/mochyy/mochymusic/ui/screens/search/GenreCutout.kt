// GenreCutout.kt

package com.mochyy.mochymusic.ui.screens.search

import android.content.Context
import android.graphics.Bitmap
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Cuts the person out of a genre's artist photo with MediaPipe (model in assets, no internet for it).
 * One photo at a time; the cut PNG is kept on disk, so each photo is only cut once.
 */
internal object GenreCutout {
    private const val MODEL = "selfie_multiclass_256x256.tflite"
    private const val MAX_FILES = 120
    private val lock = Mutex()
    private var segmenter: ImageSegmenter? = null

    /** the cut PNG's path, or null when it couldn't be cut (the card then keeps the photo inside the shape) */
    suspend fun cut(context: Context, url: String): String? = lock.withLock {
        withContext(Dispatchers.Default) {
            runCatching {
                val dir = File(context.cacheDir, "genre_cutouts").apply { mkdirs() }
                val file = File(dir, "${url.hashCode().toUInt()}.png")
                if (file.length() > 0) return@runCatching file.absolutePath

                val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(512).build()
                val photo = (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
                    ?: return@runCatching null
                val bitmap = photo.copy(Bitmap.Config.ARGB_8888, false)

                val seg = segmenter ?: ImageSegmenter.createFromOptions(
                    context,
                    ImageSegmenter.ImageSegmenterOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
                        .setRunningMode(RunningMode.IMAGE)
                        .setOutputCategoryMask(true)
                        .setOutputConfidenceMasks(false)
                        .build(),
                ).also { segmenter = it }

                val result = seg.segment(BitmapImageBuilder(bitmap).build())
                val mask = result.categoryMask().get()
                val bytes = ByteBufferExtractor.extract(mask)
                val w = mask.width
                val h = mask.height
                // category 0 is the background; anything else is the person
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val scaled = if (bitmap.width == w && bitmap.height == h) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, true)
                val pixels = IntArray(w * h)
                scaled.getPixels(pixels, 0, w, 0, 0, w, h)
                var kept = 0
                for (i in pixels.indices) {
                    if (bytes.get(i).toInt() == 0) pixels[i] = 0 else kept++
                }
                // almost nothing found (no person in the photo): keep the photo inside the shape instead
                if (kept < pixels.size / 25) return@runCatching null
                out.setPixels(pixels, 0, w, 0, 0, w, h)
                // written aside and renamed, so a cut interrupted half way never leaves a broken picture behind
                val part = File(dir, "${file.name}.part")
                part.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (!part.renameTo(file)) {
                    part.delete()
                    return@runCatching null
                }
                // the folder has a limit: the oldest cuts go first
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_FILES)?.forEach { it.delete() }
                file.absolutePath
            }.getOrNull()
        }
    }
}
