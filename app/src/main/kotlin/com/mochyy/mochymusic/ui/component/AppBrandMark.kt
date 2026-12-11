// AppBrandMark.kt — reactive app mark painter (D, Star, or imported SVG)

package com.mochyy.mochymusic.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.utils.AppIconFamily
import com.mochyy.mochymusic.utils.AppIcons
import com.mochyy.mochymusic.utils.AppMarkKind

@Composable
fun rememberAppMarkPainter(videoHeader: Boolean = false): Painter {
    val context = LocalContext.current
    val version by AppIcons.markChangeFlow(context).collectAsState(initial = 0L)
    if (videoHeader) return painterResource(remember(version) { AppIcons.videoMarkRes(context) })
    val kind = remember(version) { AppIcons.activeMarkKind(context) }
    return when (kind) {
        AppMarkKind.CustomSvg -> {
            val bmp = remember(version) { AppIcons.customSvgMonoBitmap(context, sizePx = 192) }
            if (bmp != null) {
                remember(bmp) { BitmapPainter(bmp.asImageBitmap()) }
            } else {
                painterResource(R.drawable.small_icon_d)
            }
        }
        AppMarkKind.Star -> painterResource(R.drawable.small_icon_star)
        AppMarkKind.DPlay -> painterResource(R.drawable.small_icon_d)
    }
}

@Composable
fun rememberAppTabPainters(): Pair<Painter, Painter> {
    val context = LocalContext.current
    val version by AppIcons.markChangeFlow(context).collectAsState(initial = 0L)
    val customActive = remember(version) { AppIcons.isCustomSvgActive(context) }
    if (customActive) {
        val bmp = remember(version) { AppIcons.customSvgMonoBitmap(context, sizePx = 192) }
        if (bmp != null) {
            val painter = remember(bmp) { BitmapPainter(bmp.asImageBitmap()) }
            return painter to painter
        }
    }
    return when (remember(version) { AppIcons.current(context).family }) {
        AppIconFamily.Star -> painterResource(R.drawable.small_icon_star) to painterResource(R.drawable.nav_star_filled)
        AppIconFamily.Anime -> painterResource(R.drawable.small_icon_anime) to painterResource(R.drawable.small_icon_anime)
        AppIconFamily.DPlay -> painterResource(R.drawable.nav_d_outline) to painterResource(R.drawable.nav_d_filled)
    }
}
