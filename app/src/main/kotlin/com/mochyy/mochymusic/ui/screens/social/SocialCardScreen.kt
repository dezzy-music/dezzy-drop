// SocialCardScreen.kt: "Mi tarjeta" (perfil-boceto 6 and 7, social-boceto 5). It leans with the phone, a shine runs over it, a tap flips it
// to the QR that adds you. Three looks (Graffiti, Cover, Holographic) are kept in the settings. Also used for "See their card".

package com.mochyy.mochymusic.ui.screens.social

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.constants.SocialCardStyleKey
import com.mochyy.mochymusic.p2p.crypto.Bech32
import com.mochyy.mochymusic.p2p.crypto.isHex64
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.component.rememberDeviceTilt
import com.mochyy.mochymusic.ui.screens.listentogether.DezzyGirl
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import com.mochyy.mochymusic.utils.rememberPreference
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal enum class CardStyle(val key: String, val label: Int) {
    GRAFFITI("graffiti", R.string.social_card_graffiti),
    COVER("cover", R.string.social_card_cover),
    HOLO("holo", R.string.social_card_holo),
    ;

    companion object {
        fun from(key: String) = entries.firstOrNull { it.key == key } ?: GRAFFITI
    }
}

@HiltViewModel
class SocialCardViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    repository: SocialRepository,
) : ViewModel() {
    /** The key in the route, or null for my own card. */
    private val argKey: String? = savedStateHandle.get<String>("pubkey")?.lowercase()
    val isMe: Boolean = argKey == null
    val valid: Boolean = argKey == null || argKey.isHex64()

    /** The person on the card; a bare one (only the key) while their profile has not arrived. */
    val user: Flow<SocialUser?> =
        if (argKey != null) repository.observeProfile(argKey).map { it ?: SocialUser(argKey) }
        else repository.myProfile

    init {
        if (valid) repository.start()
    }
}

@Composable
fun SocialCardScreen(navController: NavController, viewModel: SocialCardViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val user by viewModel.user.collectAsStateWithLifecycle(null)
    var styleKey by rememberPreference(SocialCardStyleKey, CardStyle.GRAFFITI.key)
    // other people's cards always use the cover look: their own choice is not published
    val style = if (viewModel.isMe) CardStyle.from(styleKey) else CardStyle.COVER
    var flipped by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }
    val link = user?.let { socialLink(it.npub) }

    // a card scanned from here opens that person's profile, where Add lives
    val handle = remember { navController.currentBackStackEntry?.savedStateHandle }
    val scanned by (handle?.getStateFlow<String?>(SocialRoutes.ScannedKey, null) ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) })
        .collectAsStateWithLifecycle()
    LaunchedEffect(scanned) {
        scanned?.let { text ->
            handle?.set(SocialRoutes.ScannedKey, null)
            Bech32.parsePublicKey(text)?.let { navController.navigate(SocialRoutes.user(it)) }
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF1B0A0C))) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SocialIconButton(R.drawable.close, stringResource(R.string.social_close), { navController.popBackStack() })
            SocialHeading(
                stringResource(if (viewModel.isMe) R.string.social_my_card else R.string.social_their_card),
                Modifier.weight(1f).padding(horizontal = 12.dp),
                size = 20,
            )
            if (link != null) SocialIconButton(R.drawable.share, stringResource(R.string.social_share), {
                user?.let { shown ->
                    ItemShare.open(
                        ShareItem(
                            kind = ShareKind.PROFILE,
                            title = shown.name.ifBlank { shown.username },
                            subtitle = shown.username.takeIf { it.isNotBlank() }?.let { "@$it" },
                            imageUrl = shown.picture,
                            open = mapOf("pk" to shown.pubkey),
                            code = null,
                            text = link,
                        ),
                    )
                }
            })
        }
        val shown = user
        if (!viewModel.valid || shown == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.social_invalid_user), style = socialTextStyle(16), modifier = Modifier.padding(24.dp))
            }
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                val cardWidth = minOf(maxWidth, maxHeight * 0.66f)
                SocialCard(shown, style, flipped, onFlip = { flipped = !flipped }, modifier = Modifier.width(cardWidth))
            }
            Text(
                stringResource(if (flipped) R.string.social_card_tap_front else R.string.social_card_tilt_hint),
                style = socialTextStyle(13, color = SocialColors.Soft),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (viewModel.isMe) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    CardStyle.entries.forEach { option ->
                        val selected = option == style
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (selected) Color.White else SocialColors.Glass)
                                .selectable(selected = selected, role = Role.RadioButton) { styleKey = option.key },
                        ) {
                            Text(
                                stringResource(option.label),
                                style = socialTextStyle(14, FontWeight.Bold, if (selected) Color.Black else Color.White),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = ltBottomInset() + 16.dp),
            ) {
                SocialButton(
                    text = stringResource(if (copied) R.string.social_link_copied else R.string.social_copy_link),
                    onClick = {
                        link?.let {
                            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            manager.setPrimaryClip(ClipData.newPlainText("Dezzy", it))
                            copied = true
                        }
                    },
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
                SocialButton(
                    text = stringResource(R.string.social_scan),
                    onClick = { navController.navigate(SocialRoutes.Scan) },
                    icon = R.drawable.social_qr,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun animationsOn(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

/** The card itself: leans with the phone, turns over on a tap, and a shine moves across it. */
@Composable
private fun SocialCard(user: SocialUser, style: CardStyle, flipped: Boolean, onFlip: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tilt = rememberDeviceTilt()
    val density = LocalDensity.current.density
    val turn by animateFloatAsState(if (flipped) 180f else 0f, tween(500), label = "cardTurn")
    val showBack by remember { derivedStateOf { turn > 90f } }
    val running = remember { animationsOn(context) }
    val shine = if (running) {
        rememberInfiniteTransition(label = "cardShine").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(3_600, easing = LinearEasing), RepeatMode.Restart),
            label = "cardShine",
        )
    } else {
        remember { mutableFloatStateOf(0.35f) }
    }
    val name = user.nameOrShortKey
    val description = stringResource(R.string.social_card_cd, name)
    val flipLabel = stringResource(R.string.social_card_flip)

    Box(
        modifier = modifier
            .aspectRatio(0.66f)
            .graphicsLayer {
                rotationX = tilt.rotationX
                rotationY = tilt.rotationY + turn
                cameraDistance = 14f * density
            }
            .clip(RoundedCornerShape(28.dp))
            .clickable(role = Role.Button, onClickLabel = flipLabel, onClick = onFlip)
            .semantics { contentDescription = description }
            .drawWithContent {
                drawContent()
                // the shine: a soft diagonal band that runs across, and slides a little more as the phone leans
                val travel = shine.value * 2.4f - 0.7f + tilt.rotationY / 60f
                val start = Offset(size.width * travel, 0f)
                val end = Offset(size.width * (travel + 0.5f), size.height * 0.6f)
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent,
                        0.5f to Color.White.copy(alpha = 0.22f),
                        1f to Color.Transparent,
                        start = start,
                        end = end,
                    ),
                    size = Size(size.width, size.height),
                )
            },
    ) {
        if (!showBack) CardFront(user, style) else CardBack(user, Modifier.graphicsLayer { rotationY = 180f })
    }
}

@Composable
private fun CardFront(user: SocialUser, style: CardStyle) {
    Box(Modifier.fillMaxSize()) {
        when (style) {
            CardStyle.GRAFFITI -> {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF5A1A2A), Color(0xFF220A12)))))
                Image(
                    painterResource(R.drawable.dezzy_graffiti),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.55f,
                    modifier = Modifier.fillMaxSize(),
                )
                DezzyGirl(Modifier.fillMaxWidth().padding(top = 44.dp))
            }
            CardStyle.COVER -> CoverMedia(user.pubkey, user.banner, null, Modifier.fillMaxSize())
            CardStyle.HOLO -> Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(Color(0xFFD9B8FF), Color(0xFFB8E6FF), Color(0xFFC9FFD9), Color(0xFFFFE0C2))),
                ),
            )
        }
        Box(Modifier.fillMaxSize().background(coverFade(0.45f)))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(14.dp),
        ) {
            SocialAvatar(user.pubkey, user.nameOrShortKey, user.picture, 44.dp)
            Spacer(Modifier.weight(1f))
            if (user.isPrivate) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(SocialColors.Peach).padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Icon(painterResource(R.drawable.lock), contentDescription = null, tint = Color(0xFF3A1A0A), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.size(5.dp))
                    Text(stringResource(R.string.social_private), style = socialTextStyle(13, FontWeight.Bold, Color(0xFF3A1A0A)))
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            SocialHeading(user.nameOrShortKey, size = 32)
            Text(
                listOfNotNull(user.handle, user.fingerprint).joinToString("  "),
                style = socialTextStyle(12, color = SocialColors.Soft),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CardBack(user: SocialUser, modifier: Modifier = Modifier) {
    val qrDescription = stringResource(R.string.social_card_qr_cd, user.nameOrShortKey)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxSize().background(Color(0xFFFFE6DA)).padding(20.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp)) {
            QrCode(socialLink(user.npub), Modifier.fillMaxSize().semantics { contentDescription = qrDescription })
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.social_card_scan_me),
            style = socialTextStyle(18, FontWeight.ExtraBold, Color(0xFF2B0D04)),
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(if (user.isPrivate) R.string.social_card_scan_private else R.string.social_card_scan_public),
            style = socialTextStyle(13, color = Color(0xFF6B4636)),
            textAlign = TextAlign.Center,
        )
    }
}

/** A QR drawn module by module (same encoder the Connect screen uses). */
@Composable
private fun QrCode(text: String, modifier: Modifier = Modifier) {
    val matrix = remember(text) {
        runCatching { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0)) }.getOrNull()
    }
    Canvas(modifier) {
        val m = matrix ?: return@Canvas
        val cell = size.minDimension / m.width
        for (y in 0 until m.height) for (x in 0 until m.width) {
            if (m.get(x, y)) drawRect(Color(0xFF2B0D04), Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}
