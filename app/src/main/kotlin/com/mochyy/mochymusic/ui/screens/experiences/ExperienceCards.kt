/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.screens.experiences

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AppFace
import com.mochyy.mochymusic.constants.AppFaceKey
import com.mochyy.mochymusic.ui.component.containerTransformSource
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.utils.rememberEnumPreference

/** Colours, type and corners of this tab; the two faces of the app only differ here. */
@Immutable
internal data class ExperienceLook(
    val mochy: Boolean,
    val dark: Boolean,
    val card: Color,
    val accent: Color,
    val onAccent: Color,
    val primary: Color,
    val secondary: Color,
    val line: Color,
    val corner: Dp,
)

@Composable
internal fun rememberExperienceLook(): ExperienceLook {
    val palette = LocalAppPalette.current
    val scheme = MaterialTheme.colorScheme
    val face by rememberEnumPreference(AppFaceKey, AppFace.DEZZY)
    val mochy = face == AppFace.DEZZY
    return ExperienceLook(
        mochy = mochy,
        dark = palette.isDark,
        card = LookTheme.cardFill(if (mochy || palette.pureBlack) palette.card else scheme.surfaceContainer),
        accent = if (mochy) palette.row else scheme.primaryContainer,
        onAccent = if (mochy) palette.primary else scheme.onPrimaryContainer,
        primary = palette.primary,
        secondary = palette.secondary,
        line = palette.primary.copy(alpha = 0.08f),
        corner = if (mochy) 28.dp else 24.dp,
    )
}

/** One photo of each 3D world for dark backgrounds and one for light ones. */
internal enum class ExperienceScene(@DrawableRes val dark: Int, @DrawableRes val light: Int, val height: Int) {
    Tunnel(R.drawable.exp_tunel_oscuro, R.drawable.exp_tunel_claro, 258),
    Month(R.drawable.exp_mes_oscuro, R.drawable.exp_mes_claro, 124),
    Dna(R.drawable.exp_adn_oscuro, R.drawable.exp_adn_claro, 132),
    Turntable(R.drawable.exp_plato_oscuro, R.drawable.exp_plato_claro, 204),
    Globe(R.drawable.exp_globo_oscuro, R.drawable.exp_globo_claro, 214),
    Radio(R.drawable.exp_aparato_oscuro, R.drawable.exp_aparato_claro, 214),
    Shelf(R.drawable.exp_estante_oscuro, R.drawable.exp_estante_claro, 214),
    Doors(R.drawable.exp_calle_oscuro, R.drawable.exp_calle_claro, 214),
}

/** Extra strip every photo carries above and below its card, so the drift never shows an edge. */
private const val SceneBleed = 12

/** The photos lag a little behind the finger; read while drawing, so scrolling never recomposes the cards. */
internal fun Modifier.sceneDrift(list: LazyListState, itemKey: String, still: Boolean): Modifier =
    if (still) {
        this
    } else {
        graphicsLayer {
            val info = list.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == itemKey } ?: return@graphicsLayer
            val half = (info.viewportEndOffset - info.viewportStartOffset) / 2f
            if (half <= 0f) return@graphicsLayer
            val centre = item.offset + item.size / 2f - info.viewportStartOffset
            translationY = ((centre - half) / half).coerceIn(-1f, 1f) * -9.dp.toPx()
        }
    }

@Composable
private fun ScenePhoto(@DrawableRes photo: Int, height: Int, scale: Float, drift: Modifier) {
    AsyncImage(
        model = photo,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        alignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .offset(y = (-SceneBleed * scale).dp)
            .height(((height + SceneBleed * 2) * scale).dp)
            .then(drift),
    )
}

@Composable
internal fun ExperienceHeading(text: String, look: ExperienceLook) {
    Text(
        text = text,
        fontSize = if (look.mochy) 20.sp else 18.sp,
        fontWeight = if (look.mochy) FontWeight.Bold else FontWeight.SemiBold,
        letterSpacing = if (look.mochy) (-0.04).em else LocalTextStyle.current.letterSpacing,
        color = look.primary,
        modifier = Modifier
            .padding(start = 2.dp, end = 2.dp, top = 16.dp, bottom = 1.dp)
            .semantics { heading() },
    )
}

/** Title and line of text of a card, always at its bottom left. */
@Composable
private fun BoxScope.CardText(
    title: String,
    subtitle: String,
    look: ExperienceLook,
    primary: Color = look.primary,
    secondary: Color = look.secondary,
    badge: String? = null,
) {
    Column(
        Modifier
            .align(Alignment.BottomStart)
            .padding(start = 16.dp, end = 14.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                fontSize = if (look.mochy) 18.sp else 17.sp,
                lineHeight = if (look.mochy) 21.sp else 20.sp,
                fontWeight = if (look.mochy) FontWeight.Bold else FontWeight.SemiBold,
                letterSpacing = if (look.mochy) (-0.045).em else LocalTextStyle.current.letterSpacing,
                color = primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (badge != null) {
                Text(
                    text = badge,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (look.dark) Color(0xFF16161A) else Color.White,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(start = 7.dp)
                        .background(look.primary, RoundedCornerShape(7.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = subtitle,
            fontSize = 12.5.sp,
            lineHeight = 16.sp,
            fontWeight = if (look.mochy) FontWeight.SemiBold else FontWeight.Medium,
            color = secondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun ExperienceCardFrame(
    look: ExperienceLook,
    height: Dp,
    fill: Color,
    transformKey: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(look.corner)
    val press = remember { MutableInteractionSource() }
    ExperienceSurface(
        modifier = modifier
            .pressBounce(press, 0.97f)
            .containerTransformSource(transformKey, cornerRadius = look.corner)
            .fillMaxWidth()
            .height(height)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .clickable(press, ripple(), enabled = enabled, role = Role.Button, onClick = onClick),
        shape = shape,
        surface = fill,
    ) {
        Box(Modifier.fillMaxSize(), content = content)
    }
}

/** A card with one of the 3D worlds inside. [scale] is how much wider than a 360 dp phone the screen is. */
@Composable
internal fun ExperienceSceneCard(
    scene: ExperienceScene,
    title: String,
    subtitle: String,
    look: ExperienceLook,
    scale: Float,
    drift: Modifier,
    transformKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    enabled: Boolean = true,
    height: Dp = (scene.height * scale).dp,
) {
    ExperienceCardFrame(look, height, look.card, transformKey, enabled, onClick, modifier) {
        ScenePhoto(if (look.dark) scene.dark else scene.light, scene.height, scale, drift)
        CardText(title, subtitle, look, badge = badge)
    }
}

/** The year in review, with the covers of the two songs played the most. */
@Composable
internal fun ExperienceYearCard(
    title: String,
    subtitle: String,
    covers: List<String>,
    look: ExperienceLook,
    scale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExperienceCardFrame(look, (124 * scale).dp, look.accent, null, true, onClick, modifier) {
        covers.take(2).asReversed().let { shown ->
            shown.forEachIndexed { index, url ->
                val front = index == shown.lastIndex
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = if (front) 12.dp else 13.dp, end = if (front && shown.size > 1) 40.dp else 14.dp)
                        .rotate(if (front) -8f else 10f)
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(look.card),
                )
            }
        }
        CardText(title, subtitle, look, look.onAccent, look.onAccent.copy(alpha = 0.8f))
    }
}

/** The big DJ card: the stage behind and the DJ in front, drifting on their own. */
@Composable
internal fun ExperienceDjCard(
    look: ExperienceLook,
    scale: Float,
    drift: Modifier,
    transformKey: String?,
    onClick: () -> Unit,
) {
    ExperienceCardFrame(look, (196 * scale).dp, DjWine, transformKey, true, onClick, Modifier) {
        AsyncImage(
            model = R.drawable.exp_dj_fondo,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        ScenePhoto(R.drawable.exp_dj_personaje, 196, scale, drift)
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = (120 * scale).dp, bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.exp_ot_dj_title),
                fontSize = 23.sp,
                lineHeight = 27.sp,
                fontWeight = if (look.mochy) FontWeight.Bold else FontWeight.SemiBold,
                letterSpacing = if (look.mochy) (-0.045).em else LocalTextStyle.current.letterSpacing,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.exp_ot_dj_subtitle),
                fontSize = 13.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
            Spacer(Modifier.height(13.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(start = 15.dp, end = 20.dp),
            ) {
                Icon(painterResource(R.drawable.play), null, tint = DjButtonText, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(R.string.exp_ot_dj_start),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DjButtonText,
                    maxLines = 1,
                )
            }
        }
    }
}

private val DjWine = Color(0xFF5B2830)
private val DjButtonText = Color(0xFF8C3641)

/** One row of the last list. */
@Composable
internal fun ExperienceToolRow(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    look: ExperienceLook,
    divider: Boolean,
    onClick: () -> Unit,
) {
    if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(look.line))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            Modifier.size(40.dp).background(look.accent, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), null, tint = look.onAccent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                lineHeight = 19.sp,
                fontWeight = if (look.mochy) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = if (look.mochy) (-0.03).em else LocalTextStyle.current.letterSpacing,
                color = look.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                color = look.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Icon(painterResource(R.drawable.navigate_next), null, tint = look.secondary, modifier = Modifier.size(20.dp))
    }
}
