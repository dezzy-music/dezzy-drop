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
import com.mochyy.mochymusic.utils.AppIcons
import com.mochyy.mochymusic.utils.AppMarkKind

@Composable
fun rememberAppMarkPainter(videoHeader: Boolean = false): Painter {
    val context = LocalContext.current
    val version by AppIcons.markChangeFlow(context).collectAsState(initial = 0L)
    val mark = remember(version, videoHeader) { AppIcons.brandMark(context, sizePx = 192) }
    val bmp = mark.bitmap
    return if (bmp != null) {
        remember(bmp) { BitmapPainter(bmp.asImageBitmap()) }
    } else {
        painterResource(mark.resId)
    }
}

@Composable
fun rememberAppTabPainters(): Pair<Painter, Painter> {
    val context = LocalContext.current
    val version by AppIcons.markChangeFlow(context).collectAsState(initial = 0L)
    val mark = remember(version) { AppIcons.brandMark(context, sizePx = 192) }
    val bmp = mark.bitmap
    if (bmp != null) {
        val painter = remember(bmp) { BitmapPainter(bmp.asImageBitmap()) }
        return painter to painter
    }
    return when (mark.kind) {
        AppMarkKind.Star -> painterResource(R.drawable.small_icon_star) to painterResource(R.drawable.nav_star_filled)
        AppMarkKind.Anime -> painterResource(R.drawable.small_icon_anime) to painterResource(R.drawable.small_icon_anime)
        AppMarkKind.DPlay, AppMarkKind.CustomSvg -> painterResource(R.drawable.nav_d_outline) to painterResource(R.drawable.nav_d_filled)
    }
}
