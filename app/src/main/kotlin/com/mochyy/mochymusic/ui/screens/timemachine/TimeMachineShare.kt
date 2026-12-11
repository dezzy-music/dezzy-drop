// TimeMachineShare.kt: the "This is how my month sounded" card, drawn once and sent as a picture: to a friend (chat), to my wall,
// to other apps, or saved to the gallery. "Show my name" decides whether the card says whose it is.

package com.mochyy.mochymusic.ui.screens.timemachine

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.ActionResult
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.songdna.storyPalette
import com.mochyy.mochymusic.timemachine.TimeMachineRules
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.recap.ListeningStats
import com.mochyy.mochymusic.ui.screens.recap.StatsRange
import com.mochyy.mochymusic.ui.screens.recap.newExportFile
import com.mochyy.mochymusic.ui.screens.recap.saveToGallery
import com.mochyy.mochymusic.ui.screens.recap.shareFile
import com.mochyy.mochymusic.ui.screens.social.SocialAvatar
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.SocialIconButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.screens.songdna.DnaTile
import com.mochyy.mochymusic.ui.screens.songdna.Emphasized
import com.mochyy.mochymusic.ui.screens.songdna.dnaColor
import com.mochyy.mochymusic.ui.screens.songdna.dnaReduced
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

@HiltViewModel
class TimeMachineShareViewModel @Inject constructor(
    private val repository: SocialRepository,
    private val feed: SocialFeed,
) : ViewModel() {
    /** My key; null when this phone has no social account (then the friend and wall buttons are hidden). */
    val me: StateFlow<String?> = repository.me
    val myProfile: StateFlow<SocialUser?> = repository.myProfile
    val friends: StateFlow<List<String>> = repository.friends
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles

    suspend fun upload(jpeg: ByteArray): String? = runCatching { repository.uploadShareImage(jpeg) }.getOrNull()

    suspend fun sendToFriend(peer: String, text: String): Boolean =
        runCatching { repository.sendChat(peer, text) }.getOrDefault(ActionResult.REJECTED) != ActionResult.REJECTED

    suspend fun postToWall(text: String): Boolean =
        runCatching { feed.publish(text, null) }.getOrDefault(ActionResult.REJECTED) != ActionResult.REJECTED
}

@Composable
internal fun TimeMachineShareView(stats: ListeningStats, tone: Int, onClose: () -> Unit, viewModel: TimeMachineShareViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val reduced = dnaReduced()
    // the sheet rises and the card settles from a 2 degree tilt; still when motion is reduced
    val rise = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) rise.animateTo(1f, tween(420, easing = Emphasized)) }
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val me by viewModel.me.collectAsState()
    val myProfile by viewModel.myProfile.collectAsState()
    val friends by viewModel.friends.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    var showName by rememberSaveable { mutableStateOf(true) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val myName = myProfile?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.timemachine_me)
    val title = periodTitle(stats.range)
    val isYear = stats.range.kind == StatsRange.Kind.Year
    val shareText = stringResource(
        R.string.timemachine_share_text,
        title,
        stringResource(
            R.string.timemachine_totals,
            androidx.compose.ui.res.pluralStringResource(R.plurals.timemachine_plays, stats.plays, stats.plays),
            durationText(stats.totalMs),
        ),
        stats.topSongs.take(3).joinToString { it.title },
    )
    val failedText = stringResource(R.string.timemachine_share_failed)
    val sentText = stringResource(R.string.timemachine_sent)
    val postedText = stringResource(R.string.timemachine_posted)
    val savedText = stringResource(R.string.timemachine_image_saved)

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
        newExportFile(context, "png", title).also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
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
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = tmTopInset() + 8.dp, bottom = 8.dp),
            ) {
                SocialIconButton(R.drawable.close, stringResource(R.string.timemachine_close), onClose)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.timemachine_share), style = socialTextStyle(20, FontWeight.Bold), modifier = Modifier.semantics { heading() })
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 30.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                ShareCard(
                    stats = stats,
                    tone = tone,
                    title = title,
                    heading = stringResource(if (isYear) R.string.timemachine_card_year else R.string.timemachine_card_month),
                    byName = if (showName) stringResource(R.string.timemachine_card_by, myName) else null,
                    modifier = Modifier
                        .aspectRatio(0.8f, matchHeightConstraintsFirst = true)
                        .graphicsLayer { rotationZ = if (reduced) 0f else 2f * (1f - rise.value) }
                        .drawWithContent {
                            layer.record { this@drawWithContent.drawContent() }
                            drawLayer(layer)
                        },
                )
            }
            // the sheet: the same cards as the actions of Dezzy
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = (1f - rise.value) * 30.dp.toPx(); alpha = rise.value }
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Color(0xFF0F0F0F))
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = tmBottomInset() + 16.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .toggleable(value = showName, role = Role.Switch, onValueChange = { showName = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.timemachine_show_name), style = socialTextStyle(16, FontWeight.Bold))
                        Text(stringResource(R.string.timemachine_show_name_desc, myName), style = socialTextStyle(13, color = Color.White.copy(alpha = 0.8f)))
                    }
                    Switch(checked = showName, onCheckedChange = null)
                }
                Spacer(Modifier.size(8.dp))
                if (SocialFeatures.Enabled && me != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DnaTile(
                            icon = R.drawable.social_messages,
                            text = stringResource(R.string.timemachine_to_friend),
                            onClick = { picking = true },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                        DnaTile(
                            icon = R.drawable.language,
                            text = stringResource(R.string.timemachine_to_wall),
                            onClick = {
                                withCard { bitmap ->
                                    val url = uploaded(bitmap)
                                    val ok = viewModel.postToWall(if (url != null) "$shareText\n$url" else shareText)
                                    if (ok) TopToaster.show(postedText) else TopToaster.error(failedText)
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DnaTile(
                        icon = R.drawable.share,
                        text = stringResource(R.string.timemachine_other_apps),
                        onClick = { withCard { bitmap -> shareFile(context, png(bitmap), "image/png") } },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    )
                    DnaTile(
                        icon = R.drawable.download,
                        text = stringResource(R.string.timemachine_save_image),
                        onClick = {
                            withCard { bitmap ->
                                if (saveToGallery(context, png(bitmap), "image/png")) TopToaster.show(savedText) else TopToaster.error(failedText)
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (SocialFeatures.Enabled && picking) {
        Dialog(onDismissRequest = { picking = false }) {
            Column(Modifier.clip(RoundedCornerShape(28.dp)).background(SocialColors.Ink).padding(vertical = 16.dp)) {
                Text(
                    stringResource(R.string.timemachine_pick_friend),
                    style = socialTextStyle(20, FontWeight.ExtraBold),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                if (friends.isEmpty()) {
                    Text(
                        stringResource(R.string.timemachine_no_friends),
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

/** The card itself: the colour of the cover, the period, the hours in giant type, the first covers and how many artists. */
@Composable
private fun ShareCard(stats: ListeningStats, tone: Int, title: String, heading: String, byName: String?, modifier: Modifier = Modifier) {
    val cardDescription = stringResource(R.string.timemachine_card_cd, "$heading, $title")
    val palette = storyPalette(tone)
    val ink = dnaColor(palette.ink)
    val (hours, minutes) = TimeMachineRules.hoursAndMinutes(stats.totalMs)
    Box(
        modifier
            .clip(RoundedCornerShape(36.dp))
            .background(Brush.verticalGradient(listOf(dnaColor(palette.top), dnaColor(palette.bottom))))
            .semantics { contentDescription = cardDescription },
    ) {
        Column(Modifier.fillMaxSize().padding(22.dp)) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = socialTextStyle(13, FontWeight.SemiBold, ink), maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Text(heading, style = socialTextStyle(18, FontWeight.ExtraBold, ink))
            Row(verticalAlignment = Alignment.Bottom) {
                val big = if (hours > 0) hours else minutes
                Text(big.toString(), style = tmGiantStyle(if (big >= 100) 96 else 120, ink), maxLines = 1)
                Text(
                    if (hours > 0) stringResource(R.string.timemachine_unit_h) else stringResource(R.string.timemachine_unit_min),
                    style = tmGiantStyle(44, ink),
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                )
            }
            Spacer(Modifier.size(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    stats.topSongs.take(3).forEach { song ->
                        AsyncImage(
                            model = song.thumbnailUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(SocialColors.Field),
                        )
                    }
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.timemachine_artists_total, stats.artistCount),
                        style = socialTextStyle(14, FontWeight.Bold, ink),
                        maxLines = 1,
                    )
                    if (byName != null) Text(byName, style = socialTextStyle(13, FontWeight.Medium, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("Dezzy", style = socialTextStyle(15, FontWeight.ExtraBold, ink))
            }
        }
    }
}
