// SongDnaShare.kt: the Song DNA card drawn once and sent as a picture: to a friend, to my wall, to other apps or saved to the
// gallery. The card is the double helix over the cover's colours with your numbers; "Show my name" decides whether it says "by You".
// The sending goes through the same helpers the Time Machine share uses.

package com.mochyy.mochymusic.ui.screens.songdna

import com.mochyy.mochymusic.social.SocialFeatures

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.songdna.SongHistory
import com.mochyy.mochymusic.songdna.darkenForWhiteText
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.recap.newExportFile
import com.mochyy.mochymusic.ui.screens.recap.saveToGallery
import com.mochyy.mochymusic.ui.screens.recap.shareFile
import com.mochyy.mochymusic.ui.screens.social.SocialAvatar
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.timemachine.TimeMachineShareViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** What the card says: the song, your numbers, the related artist (null for a song with no mix) and the two colours of the card. */
internal data class DnaShareData(
    val info: DnaSongInfo,
    val plays: Int,
    val totalMs: Long,
    val partnerName: String?,
    val colorA: Color,
    val colorB: Color,
    val flask: Bitmap? = null,
)

/** The picture that "save photo" keeps: the flask over the two colours of the cover, with [line] under it. */
internal fun flaskPoster(flask: Bitmap, a: Color, b: Color, line: String): Bitmap {
    val w = 1080
    val h = 1350
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    canvas.drawColor(0xFF08070A.toInt())
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    listOf(Triple(0f, 0f, a), Triple(w.toFloat(), h.toFloat(), b)).forEach { (x, y, tone) ->
        paint.shader = android.graphics.RadialGradient(x, y, w * 1.15f, tone.copy(alpha = 0.7f).toArgb(), tone.copy(alpha = 0f).toArgb(), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }
    paint.shader = null
    val tall = 1130f
    val wide = tall * flask.width / flask.height
    canvas.drawBitmap(flask, null, android.graphics.RectF((w - wide) / 2, 40f, (w + wide) / 2, 40f + tall), paint)
    paint.color = android.graphics.Color.WHITE
    paint.textAlign = android.graphics.Paint.Align.CENTER
    paint.typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
    paint.textSize = 68f
    while (paint.measureText(line) > w - 120f && paint.textSize > 24f) paint.textSize -= 2f
    canvas.drawText(line, w / 2f, h - 90f, paint)
    return out
}

/** The data of the card; with no mix there is no second artist, so both colours are the cover's own. */
internal fun dnaShareData(info: DnaSongInfo, history: SongHistory, partner: String?, a: Color, b: Color, cover: Color): DnaShareData =
    if (partner == null) DnaShareData(info, history.plays, history.totalMs, null, cover, cover) else DnaShareData(info, history.plays, history.totalMs, partner, a, b)

@Composable
internal fun DnaShareView(data: DnaShareData, onClose: () -> Unit, viewModel: TimeMachineShareViewModel = hiltViewModel()) {
    val info = data.info
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val me by viewModel.me.collectAsState()
    val friends by viewModel.friends.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    var showName by rememberSaveable { mutableStateOf(true) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val myName = me?.let { profiles[it]?.nameOrShortKey }
    val shareText = stringResource(R.string.songdna_share_text, listOfNotNull(info.title, info.artistName).joinToString(" · "))
    val failedText = stringResource(R.string.songdna_share_failed)
    val sentText = stringResource(R.string.songdna_sent)
    val postedText = stringResource(R.string.songdna_posted)
    val savedText = stringResource(R.string.songdna_image_saved)

    // runs [block] with the card as a bitmap; one action at a time
    fun withCard(block: suspend (Bitmap) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val raw = layer.toImageBitmap().asAndroidBitmap()
                // a gpu bitmap can't be written out, so it is copied into memory first
                val bitmap = withContext(Dispatchers.Default) {
                    if (Build.VERSION.SDK_INT >= 26 && raw.config == Bitmap.Config.HARDWARE) raw.copy(Bitmap.Config.ARGB_8888, false) else raw
                }
                block(bitmap)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                TopToaster.error(failedText)
            } finally {
                busy = false
            }
        }
    }

    suspend fun png(bitmap: Bitmap) = withContext(Dispatchers.IO) {
        newExportFile(context, "png", info.title).also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    suspend fun uploaded(bitmap: Bitmap): String? {
        val bytes = withContext(Dispatchers.IO) { ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() }
        return viewModel.upload(bytes)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.94f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = dnaTopPadding() + 8.dp, bottom = 8.dp),
            ) {
                SocialIconButton(R.drawable.close, stringResource(R.string.songdna_close), onClose)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.songdna_share_title), style = socialTextStyle(20, FontWeight.Bold).copy(letterSpacing = (-0.5).sp))
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                DnaShareCard(
                    data = data,
                    name = if (showName) myName else null,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(0.8f, matchHeightConstraintsFirst = true)
                        .dnaRise(0)
                        .graphicsLayer { rotationZ = -1.5f }
                        .drawWithContent {
                            layer.record { this@drawWithContent.drawContent() }
                            drawLayer(layer)
                        },
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(Color(0xFF0B0B0C))
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = dnaBottomPadding() + 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (myName != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = showName, role = Role.Switch, onValueChange = { showName = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.songdna_show_name), style = socialTextStyle(15, FontWeight.SemiBold))
                            Text(stringResource(R.string.songdna_show_name_desc), style = socialTextStyle(12, color = Color(0xFF9A9AA0)))
                        }
                        Switch(checked = showName, onCheckedChange = null)
                    }
                }
                if (SocialFeatures.Enabled && me != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DnaTile(
                            R.drawable.social_messages,
                            stringResource(R.string.songdna_to_friend),
                            onClick = { picking = true },
                            modifier = Modifier.weight(1f),
                            enabled = !busy,
                        )
                        DnaTile(
                            R.drawable.music_note,
                            stringResource(R.string.songdna_to_wall),
                            onClick = {
                                withCard { bitmap ->
                                    val url = uploaded(bitmap)
                                    val ok = viewModel.postToWall(if (url != null) "$shareText\n$url" else shareText)
                                    if (ok) TopToaster.show(postedText) else TopToaster.error(failedText)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !busy,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DnaTile(
                        R.drawable.share,
                        stringResource(R.string.songdna_other_apps),
                        onClick = { withCard { bitmap -> shareFile(context, png(bitmap), "image/png") } },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                    )
                    DnaTile(
                        R.drawable.download,
                        stringResource(R.string.songdna_save_image),
                        onClick = {
                            withCard { bitmap ->
                                if (saveToGallery(context, png(bitmap), "image/png")) TopToaster.show(savedText) else TopToaster.error(failedText)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                    )
                }
            }
        }
    }

    if (SocialFeatures.Enabled && picking) {
        Dialog(onDismissRequest = { picking = false }) {
            Column(Modifier.clip(RoundedCornerShape(28.dp)).background(SocialColors.Ink).padding(vertical = 16.dp)) {
                Text(
                    stringResource(R.string.songdna_pick_friend),
                    style = socialTextStyle(20, FontWeight.ExtraBold),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                if (friends.isEmpty()) {
                    Text(
                        stringResource(R.string.songdna_no_friends),
                        style = socialTextStyle(15, color = SocialColors.Soft),
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(friends, key = { it }) { peer ->
                            val profile = profiles[peer]
                            val name = profile?.nameOrShortKey ?: peer.take(6)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable(role = Role.Button) {
                                        picking = false
                                        withCard { bitmap ->
                                            val url = uploaded(bitmap)
                                            val ok = viewModel.sendToFriend(peer, if (url != null) "$shareText\n$url" else shareText)
                                            if (ok) TopToaster.show(sentText) else TopToaster.error(failedText)
                                        }
                                    }
                                    .padding(horizontal = 24.dp, vertical = 6.dp),
                            ) {
                                SocialAvatar(peer, name, profile?.picture, 44.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(name, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The card (4:5): the cover's two colours, the helix, a "Song DNA" badge, the cover, the title and the real numbers; "by name" only when allowed. */
@Composable
internal fun DnaShareCard(data: DnaShareData, name: String?, modifier: Modifier = Modifier) {
    val info = data.info
    val cardDescription = stringResource(R.string.songdna_card_cd, info.title)
    // the washes are dark enough for the white text on them (4.5:1)
    val washA = dnaColor(darkenForWhiteText(data.colorA.toArgb() and 0xFFFFFF))
    val washB = dnaColor(darkenForWhiteText(data.colorB.toArgb() and 0xFFFFFF))
    Box(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF050506))
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(washA.copy(alpha = 0.9f), Color.Transparent), center = Offset(0f, 0f), radius = size.width * 1.1f))
                drawRect(Brush.radialGradient(listOf(washB.copy(alpha = 0.9f), Color.Transparent), center = Offset(size.width, size.height), radius = size.width * 1.1f))
            }
            .semantics { contentDescription = cardDescription },
    ) {
        if (data.flask != null) {
            androidx.compose.foundation.Image(
                data.flask.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.94f).aspectRatio(data.flask.width / data.flask.height.toFloat(), matchHeightConstraintsFirst = true),
            )
        } else if (data.partnerName != null) {
            DnaHelix(
                data.colorA,
                data.colorB,
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.78f).width(110.dp),
                animate = false,
                turns = 1.6f,
                rungs = 14,
                widthFraction = 0.3f,
            )
        }
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Row(
                Modifier.clip(RoundedCornerShape(17.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.biotech), contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.songdna_card_badge), style = socialTextStyle(13, FontWeight.Bold))
            }
            Spacer(Modifier.weight(1f))
            AsyncImage(
                model = info.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C1C1E)),
            )
            Text(
                info.title,
                style = socialTextStyle(30, FontWeight.ExtraBold).copy(letterSpacing = (-0.07).em, lineHeight = 29.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            val lines = listOfNotNull(
                data.partnerName?.let { stringResource(R.string.songdna_card_similar, it) },
                if (data.plays > 0) {
                    androidx.compose.ui.res.pluralStringResource(R.plurals.songdna_plays, data.plays, data.plays) + " · " + dnaDuration(data.totalMs)
                } else {
                    null
                },
            )
            lines.forEach { Text(it, style = socialTextStyle(13, FontWeight.SemiBold, Color.White.copy(alpha = 0.9f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (name != null) stringResource(R.string.songdna_card_by, name) else "",
                    style = socialTextStyle(12, FontWeight.Bold, Color.White.copy(alpha = 0.9f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(com.mochyy.mochymusic.ui.component.rememberAppMarkPainter(), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
    }
}
