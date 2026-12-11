// SocialAccountScreens.kt: social/welcome, social/key and social/restore (sketches 1, 2 and 3 of social-boceto)

package com.mochyy.mochymusic.ui.screens.social

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.p2p.crypto.Bech32
import com.mochyy.mochymusic.p2p.crypto.Bip39
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset

internal object SocialRoutes {
    const val Welcome = "social/welcome"
    const val Key = "social/key"
    const val Restore = "social/restore"
    const val Me = "social/me"
    const val Edit = "social/edit"
    const val User = "social/user/{pubkey}"
    fun user(pubkey: String) = "social/user/$pubkey"

    // part 2: card, friends, requests, settings
    const val Card = "social/card"
    const val CardOf = "social/card/{pubkey}"
    fun cardOf(pubkey: String) = "social/card/$pubkey"
    const val Scan = "social/scan"
    const val ScannedKey = "social_scanned"
    const val Friends = "social/friends"
    const val Add = "social/add"
    const val Requests = "social/requests"
    const val Chats = "social/chats"
    const val Chat = "social/chat/{pubkey}"
    const val Liked = "social/liked"
    fun chat(pubkey: String) = "social/chat/$pubkey"
    const val GroupNew = "social/group/new"
    const val Group = "social/group/{id}"
    fun group(id: String) = "social/group/$id"
    const val Settings = "social/settings"
    const val Privacy = "social/privacy"
    const val Blocked = "social/blocked"
    const val Muted = "social/muted"
    const val Notifications = "social/notifications"
    const val Report = "social/report/{pubkey}"
    fun report(pubkey: String) = "social/report/$pubkey"

    // part 3: wall, comments, compose, activity
    const val Feed = "social/feed"
    const val Post = "social/post/{id}"
    fun post(id: String) = "social/post/$id"
    const val Compose = "social/compose"
    const val ComposeWithSong = "social/compose?song=true"
    const val Activity = "social/activity"

    // part 4: near you and the map
    const val Nearby = "social/nearby"
    const val Map = "social/map"
}

/** Goes to my profile and forgets the welcome / key / restore screens behind. */
internal fun NavController.openMyProfileClearingWelcome() {
    navigate(SocialRoutes.Me) {
        popUpTo(SocialRoutes.Welcome) { inclusive = true }
        launchSingleTop = true
    }
}

// ───────────────────────────── 1. Welcome ─────────────────────────────

@Composable
fun SocialWelcomeScreen(navController: NavController, viewModel: SocialAccountViewModel = hiltViewModel()) {
    val state by viewModel.welcome.collectAsStateWithLifecycle()
    var editingName by remember { mutableStateOf(false) }

    // someone who already has a key never needs this screen
    LaunchedEffect(Unit) {
        if (viewModel.alreadyHasKey()) navController.openMyProfileClearingWelcome()
    }

    Box(Modifier.fillMaxSize().background(SocialColors.Ink)) {
        Image(
            painter = painterResource(R.drawable.dezzy_girl_base),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().alpha(0.9f),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x55601E4A), 0.38f to Color.Transparent, 0.62f to SocialColors.Ink, 1f to SocialColors.Ink),
            ),
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screenH = maxHeight
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = ltTopInset() + 64.dp, bottom = ltBottomInset() + 16.dp)
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.height(screenH * 0.40f))
                SocialHeading(stringResource(R.string.social_welcome_title), size = 46)
                Spacer(Modifier.height(18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(SocialColors.Glass)
                        .clickable(role = Role.Button) { editingName = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    SocialAvatar(pubkey = "", name = state.name.ifBlank { "?" }, picture = state.photo, size = 48.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            state.name.ifBlank { stringResource(R.string.social_name_fallback) },
                            style = socialTextStyle(17, FontWeight.Bold),
                            maxLines = 1,
                        )
                        Text(stringResource(R.string.social_welcome_you_look), style = socialTextStyle(13, color = SocialColors.Soft))
                    }
                    Icon(
                        painterResource(R.drawable.edit),
                        contentDescription = stringResource(R.string.social_welcome_edit_name),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.social_welcome_public_note), style = socialTextStyle(14, color = SocialColors.Soft))
                Spacer(Modifier.height(20.dp))
                if (state.failed) {
                    Text(
                        stringResource(R.string.social_welcome_error),
                        style = socialTextStyle(14, FontWeight.Medium, SocialColors.Danger),
                        modifier = Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                SocialButton(
                    text = stringResource(R.string.social_welcome_create),
                    onClick = { viewModel.create { navController.navigate(SocialRoutes.Key) } },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                SocialTextButton(stringResource(R.string.social_welcome_have), { navController.navigate(SocialRoutes.Restore) })
            }
        }
        SocialIconButton(
            icon = R.drawable.arrow_back,
            description = stringResource(R.string.social_back),
            onClick = { navController.popBackStack() },
            modifier = Modifier.padding(top = ltTopInset() + 8.dp, start = 16.dp),
        )
    }

    if (editingName) {
        var draft by remember { mutableStateOf(state.name) }
        AlertDialog(
            onDismissRequest = { editingName = false },
            title = { Text(stringResource(R.string.social_welcome_name_dialog)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(com.mochyy.mochymusic.social.SocialUser.NAME_MAX) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.setName(draft.trim()); editingName = false }) { Text(stringResource(R.string.social_save)) }
            },
            dismissButton = { TextButton(onClick = { editingName = false }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
}

// ───────────────────────────── 2. Your key ─────────────────────────────

@Composable
fun SocialKeyScreen(navController: NavController, viewModel: SocialAccountViewModel = hiltViewModel()) {
    SecureScreenEffect()
    val context = LocalContext.current
    // read once; they never change while this screen is open
    val words = remember { viewModel.words() }
    var shown by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    fun leave() {
        if (!navController.popBackStack(SocialRoutes.Me, inclusive = false)) navController.openMyProfileClearingWelcome()
    }
    BackHandler { leave() }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to Color(0xFF4A150F), 0.5f to Color(0xFF220A0B), 1f to SocialColors.Ink),
        ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = ltTopInset() + 64.dp, bottom = ltBottomInset() + 16.dp)
                .padding(horizontal = 24.dp),
        ) {
            SocialHeading(stringResource(R.string.social_key_title), size = 46)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.social_key_body), style = socialTextStyle(16, color = SocialColors.Soft))
            Spacer(Modifier.height(20.dp))
            if (words.isEmpty()) {
                Text(stringResource(R.string.social_key_missing), style = socialTextStyle(16))
            } else {
                words.chunked(3).forEachIndexed { row, chunk ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        chunk.forEachIndexed { col, word ->
                            val number = row * 3 + col + 1
                            WordCell(number, if (shown) word else "••••", Modifier.weight(1f), description = if (shown) {
                                stringResource(R.string.social_key_word_cd, number, word)
                            } else {
                                stringResource(R.string.social_key_word_hidden_cd, number)
                            })
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.social_key_warning), style = socialTextStyle(14, color = SocialColors.Soft))
                Spacer(Modifier.height(16.dp))
                SocialButton(
                    text = stringResource(if (shown) R.string.social_key_hide else R.string.social_key_show),
                    onClick = { shown = !shown },
                    primary = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                SocialButton(
                    text = stringResource(R.string.social_key_copy_words),
                    onClick = { SensitiveClipboard.copy(context, words.joinToString(" ")); copied = true },
                    primary = false,
                    icon = R.drawable.content_copy,
                    modifier = Modifier.fillMaxWidth(),
                )
                SocialTextButton(
                    stringResource(R.string.social_key_copy_nsec),
                    { viewModel.nsec()?.let { SensitiveClipboard.copy(context, it); copied = true } },
                )
                if (copied) {
                    Text(
                        stringResource(R.string.social_key_copied),
                        style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
                        modifier = Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            SocialButton(
                text = stringResource(R.string.social_key_saved),
                onClick = { viewModel.markBackedUp(); leave() },
                modifier = Modifier.fillMaxWidth(),
            )
            SocialTextButton(stringResource(R.string.social_key_later), { leave() })
        }
        SocialIconButton(
            icon = R.drawable.arrow_back,
            description = stringResource(R.string.social_back),
            onClick = { leave() },
            modifier = Modifier.padding(top = ltTopInset() + 8.dp, start = 16.dp),
        )
    }
}

@Composable
private fun WordCell(number: Int, text: String, modifier: Modifier, description: String, lit: Boolean = false, placeholder: Boolean = false) {
    Column(
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (lit) SocialColors.Peach else if (placeholder) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.28f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(number.toString(), style = socialTextStyle(12, color = if (lit) Color(0xFF5A2A12) else SocialColors.Soft))
        Text(
            text,
            style = socialTextStyle(17, FontWeight.Bold, if (lit) Color(0xFF3A1A0A) else Color.White),
            maxLines = 1,
        )
    }
}

// ───────────────────────────── 3. Restore ─────────────────────────────

@Composable
fun SocialRestoreScreen(navController: NavController, viewModel: SocialAccountViewModel = hiltViewModel()) {
    SecureScreenEffect()
    val state by viewModel.restore.collectAsStateWithLifecycle()
    val known by viewModel.wordSet.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var input by remember { mutableStateOf("") }

    val typed = remember(input) { Bip39.normalize(input) }
    val isNsec = remember(input) { Bech32.parsePrivateKey(input.trim()) != null }
    val ready = isNsec || (typed.size == 12 && known.isNotEmpty() && typed.all { it in known })

    Box(Modifier.fillMaxSize().background(SocialColors.Ink)) {
        Image(
            painter = painterResource(R.drawable.dezzy_girl_eyes_closed),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().alpha(0.55f),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color(0x44601E4A), 0.22f to Color.Transparent, 0.4f to SocialColors.Ink, 1f to SocialColors.Ink),
            ),
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screenH = maxHeight
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = ltTopInset() + 64.dp, bottom = ltBottomInset() + 16.dp)
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.height(screenH * 0.22f))
                SocialHeading(stringResource(R.string.social_restore_title), size = 46)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.social_restore_hint), style = socialTextStyle(15, color = SocialColors.Soft))
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(400) },
                    label = { Text(stringResource(R.string.social_restore_field)) },
                    minLines = 2,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                if (isNsec) {
                    Text(
                        stringResource(R.string.social_restore_nsec),
                        style = socialTextStyle(15, FontWeight.Bold, SocialColors.Peach),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                } else {
                    (0 until 12).chunked(3).forEach { rowIndexes ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                            rowIndexes.forEach { i ->
                                val word = typed.getOrNull(i)
                                val ok = word != null && word in known
                                WordCell(
                                    number = i + 1,
                                    text = word.orEmpty(),
                                    modifier = Modifier.weight(1f),
                                    description = when {
                                        word == null -> stringResource(R.string.social_restore_word_empty_cd, i + 1)
                                        ok -> stringResource(R.string.social_restore_word_ok_cd, i + 1, word)
                                        else -> stringResource(R.string.social_restore_word_bad_cd, i + 1, word)
                                    },
                                    lit = ok,
                                    placeholder = word == null,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                SocialButton(
                    text = stringResource(R.string.social_restore_paste),
                    onClick = { clipboard.getText()?.text?.let { input = it.take(400) } },
                    primary = false,
                    icon = R.drawable.content_copy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                if (state.invalid || state.failed) {
                    Text(
                        stringResource(if (state.invalid) R.string.social_restore_invalid else R.string.social_restore_failed),
                        style = socialTextStyle(14, FontWeight.Medium, SocialColors.Danger),
                        modifier = Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                SocialButton(
                    text = stringResource(R.string.social_restore_button),
                    onClick = { viewModel.restore(input) { navController.openMyProfileClearingWelcome() } },
                    enabled = ready && !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        SocialIconButton(
            icon = R.drawable.arrow_back,
            description = stringResource(R.string.social_back),
            onClick = { navController.popBackStack() },
            modifier = Modifier.padding(top = ltTopInset() + 8.dp, start = 16.dp),
        )
    }
}
