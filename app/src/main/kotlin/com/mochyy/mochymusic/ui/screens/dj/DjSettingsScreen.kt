// DjSettingsScreen.kt: the DJ's card: name, brain (Gemini key), voice, style, how often it talks and language

package com.mochyy.mochymusic.ui.screens.dj

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.dj.DjVoice
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetHeader
import com.mochyy.mochymusic.ui.component.SheetHeaderGap
import com.mochyy.mochymusic.ui.component.SheetPillButton
import com.mochyy.mochymusic.ui.component.SheetTextField
import com.mochyy.mochymusic.ui.screens.audiolab.LabChip
import com.mochyy.mochymusic.ui.screens.audiolab.LabChips
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.ui.theme.InterFontFamily

private val Styles = listOf("radio", "party", "chill")
private val Talks = listOf("start", "blocks", "often")
private val Languages = listOf("auto", "es", "en")

/** which of the five marks are the DJ talking, for each "how often" option */
private val TalkMarks = mapOf(
    "start" to listOf(true, false, false, false, false),
    "blocks" to listOf(true, false, false, true, false),
    "often" to listOf(true, false, true, false, true),
)

@Composable
fun DjSettingsScreen(navController: NavController, viewModel: DjViewModel = hiltViewModel()) {
    ProvideDjArt { DjSettingsContent(navController, viewModel) }
}

@Composable
private fun DjSettingsContent(navController: NavController, viewModel: DjViewModel) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val connected by viewModel.geminiConnected.collectAsStateWithLifecycle()
    val voice by viewModel.voice.collectAsStateWithLifecycle()
    val sheets = LocalZoomOutOverlayState.current

    LaunchedEffect(Unit) { viewModel.load() }

    val styleLabels = listOf(R.string.dj_style_radio, R.string.dj_style_party, R.string.dj_style_chill).map { stringResource(it) }
    val styleColors = listOf(DjTints.StyleRadio, DjTints.StyleParty, DjTints.StyleChill)
    val talkLabels = listOf(R.string.dj_talk_start, R.string.dj_talk_blocks, R.string.dj_talk_often).map { stringResource(it) }
    val languageLabels = listOf(R.string.dj_lang_auto, R.string.dj_lang_es, R.string.dj_lang_en).map { stringResource(it) }
    val name = prefs.name.ifBlank { stringResource(R.string.dj_name_hint) }

    Box(Modifier.background(DjTints.Page).djGlow({ DjTints.Settings }, { DjTints.SettingsDeep })) {
        DjColumn(horizontal = 0.dp) {
            // her head at the right, cut by the edge, with the name over the fade
            Box(Modifier.fillMaxWidth().heightIn(min = 250.dp)) {
                Box(Modifier.matchParentSize().fadeBottom(0.45f)) {
                    // the model in use, melting into the page on her left
                    DjPortrait(
                        pose = DjPortraitPose.DECKS,
                        light = { roomLight(DjTints.Settings) },
                        level = { 0f },
                        modifier = Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(0.72f).fadeStart(0.45f),
                    )
                }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = SideMargin, end = SideMargin, bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { sheets.showDjNameSheet(prefs.name, viewModel::saveName) }
                        .padding(vertical = 8.dp),
                ) {
                    Text(stringResource(R.string.dj_name), fontFamily = InterFontFamily, fontSize = 13.sp, color = DjTints.Soft)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            name,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 52.sp,
                            lineHeight = 54.sp,
                            letterSpacing = (-0.04).em,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(painterResource(R.drawable.edit), null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Column(Modifier.padding(horizontal = SideMargin), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DjSettingCard(
                        icon = R.drawable.key,
                        title = stringResource(R.string.dj_brain),
                        kicker = stringResource(if (connected == true) R.string.dj_brain_on else R.string.dj_brain_off),
                        onClick = { sheets.showDjBrainSheet(viewModel) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    DjSettingCard(
                        icon = R.drawable.mic,
                        title = stringResource(R.string.dj_voice),
                        kicker = if (!voice.hasKey) stringResource(R.string.dj_voice_needs_key) else DjVoice.providerName(voice.provider),
                        onClick = { sheets.showDjVoiceSheet(viewModel, prefs.style) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                DjModelsCard { navController.navigate("dj_models") }
                DjHeading(stringResource(R.string.dj_style))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Styles.forEachIndexed { i, key ->
                        DjStyleTile(styleLabels[i], styleColors[i], prefs.style == key, { viewModel.saveStyle(key) }, Modifier.weight(1f))
                    }
                }
                DjHeading(stringResource(R.string.dj_talk))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Talks.forEachIndexed { i, key ->
                        DjTalkTile(talkLabels[i], TalkMarks.getValue(key), prefs.talk == key, { viewModel.saveTalk(key) }, Modifier.weight(1f))
                    }
                }
                DjHeading(stringResource(R.string.dj_language))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(DjTints.Card).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Languages.forEachIndexed { i, key ->
                        val selected = prefs.language == key
                        Box(
                            Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(if (selected) Color.White else Color.Transparent)
                                .selectable(selected, role = Role.RadioButton) { viewModel.saveLanguage(key) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                languageLabels[i],
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = if (selected) Color.Black else Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp),
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.dj_privacy),
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = DjTints.Soft,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
        }
        DjTopBar(
            onBack = { navController.navigateUp() },
            onSettings = null,
            modifier = Modifier.padding(horizontal = SideMargin).statusBarsPadding(),
        )
    }
}

@Composable
private fun DjHeading(text: String) {
    Text(
        text,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        color = DjTints.Soft,
        modifier = Modifier.padding(start = 4.dp, top = 10.dp),
    )
}

/** a dark card with an icon, a title and a line saying what is set; tapping it opens that part's sheet */
@Composable
private fun DjSettingCard(icon: Int, title: String, kicker: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .heightIn(min = 104.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(DjTints.Card)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(26.dp))
        Spacer(Modifier.weight(1f))
        Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
        Text(kicker, fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 17.sp, color = DjTints.Soft)
    }
}

/** three photos of the catalogue at the end of the card */
private val CardPhotos = listOf("100avatars-r1_019", "100avatars-r1_002", "100avatars-r1_003")

@Composable
private fun DjModelsCard(onClick: () -> Unit) {
    val models = rememberDjModels()
    val photos = remember(models) { (models.filter { it.id in CardPhotos } + models.drop(1)).distinct().take(3) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .heightIn(min = 104.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(DjTints.Card)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(Modifier.weight(1f).align(Alignment.CenterVertically).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.dj_models), fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
            Text(stringResource(R.string.dj_models_hint), fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 17.sp, color = DjTints.Soft)
        }
        photos.forEach { AsyncImage(it.photo, null, Modifier.width(64.dp).fillMaxHeight(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun DjStyleTile(label: String, colors: List<Color>, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .heightIn(min = 92.dp)
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .then(if (selected) Modifier.border(3.dp, Color.White, shape) else Modifier)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
    }
}

/** five marks along a line: a round one where the DJ talks, a small square where it stays quiet */
@Composable
private fun DjTalkTile(label: String, marks: List<Boolean>, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = if (selected) Color.Black else Color.White
    Column(
        modifier
            .heightIn(min = 92.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) Color.White else DjTints.Card)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.heightIn(min = 20.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            marks.forEach { talks ->
                Box(
                    Modifier
                        .size(if (talks) 13.dp else 10.dp)
                        .clip(if (talks) CircleShape else RoundedCornerShape(3.dp))
                        .background(if (talks) ink else ink.copy(alpha = 0.35f)),
                )
            }
        }
        Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = ink, modifier = Modifier.padding(top = 10.dp))
    }
}

/* ---------------- the keys, asked before the DJ opens ---------------- */

/** The DJ needs both keys, Gemini's and a voice's. This page stands in front of it until they are saved; there is no way around it. */
@Composable
internal fun DjKeyGate(onBack: () -> Unit, onEnter: () -> Unit, viewModel: DjViewModel = hiltViewModel()) {
    ProvideDjArt {
        val prefs by viewModel.prefs.collectAsStateWithLifecycle()
        val connected by viewModel.geminiConnected.collectAsStateWithLifecycle()
        val voice by viewModel.voice.collectAsStateWithLifecycle()
        val sheets = LocalZoomOutOverlayState.current
        LaunchedEffect(Unit) { viewModel.load() }
        Box(Modifier.background(DjTints.Page).djGlow({ DjTints.NoKey }, { DjTints.NoKeyDeep })) {
            DjColumn(horizontal = 0.dp) {
                DjGirlStage(pose = DjPose.IDLE, mouthLevel = { 0f }, modifier = Modifier.height(270.dp), topPad = 8.dp)
                Column(Modifier.padding(horizontal = SideMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DjTitle(stringResource(R.string.dj_nokey_title))
                    Text(
                        stringResource(R.string.dj_nokey_body),
                        fontFamily = InterFontFamily,
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        color = DjTints.Soft,
                    )
                    Row(Modifier.padding(top = 8.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DjSettingCard(
                            icon = if (connected == true) R.drawable.check else R.drawable.key,
                            title = stringResource(R.string.dj_brain),
                            kicker = stringResource(if (connected == true) R.string.dj_brain_on else R.string.dj_brain_off),
                            onClick = { sheets.showDjBrainSheet(viewModel) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        DjSettingCard(
                            icon = if (voice.hasKey) R.drawable.check else R.drawable.mic,
                            title = stringResource(R.string.dj_voice),
                            kicker = if (voice.hasKey) DjVoice.providerName(voice.provider) else stringResource(R.string.dj_voice_needs_key),
                            onClick = { sheets.showDjVoiceSheet(viewModel, prefs.style) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    if (connected == true && voice.hasKey) {
                        DjPill(stringResource(R.string.dj_gate_enter), onEnter, Modifier.fillMaxWidth())
                    }
                    Text(
                        stringResource(R.string.dj_privacy),
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = DjTints.Soft,
                    )
                }
            }
            DjTopBar(onBack = onBack, onSettings = null, modifier = Modifier.padding(horizontal = SideMargin).statusBarsPadding())
        }
    }
}

/* ---------------- sheets ---------------- */

private fun PopupSheetState.showDjNameSheet(current: String, onSave: (String) -> Unit) {
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle {
        var name by remember { mutableStateOf(current) }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            SheetHeader(icon = R.drawable.sparks, title = stringResource(R.string.dj_name), subtitle = null)
            Spacer(Modifier.height(SheetHeaderGap))
            SheetTextField(
                value = name,
                onValueChange = { if (it.length <= 32) name = it },
                placeholder = stringResource(R.string.dj_name_hint),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            Spacer(Modifier.height(14.dp))
            SheetPillButton(text = stringResource(R.string.save), onClick = {
                onSave(name)
                sheet?.dismiss()
            })
        }
    }
}

private fun PopupSheetState.showDjBrainSheet(viewModel: DjViewModel) {
    show { DjBrainSheet(viewModel) }
}

@Composable
private fun DjBrainSheet(viewModel: DjViewModel) {
    val connected by viewModel.geminiConnected.collectAsStateWithLifecycle()
    val status by viewModel.geminiStatus.collectAsStateWithLifecycle()
    var key by remember { mutableStateOf("") }
    val uri = LocalUriHandler.current
    DisposableEffect(Unit) { onDispose { viewModel.clearGeminiStatus() } }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
        SheetHeader(
            icon = R.drawable.key,
            title = stringResource(R.string.dj_brain),
            subtitle = stringResource(if (connected == true) R.string.dj_brain_on else R.string.dj_brain_off),
        )
        Spacer(Modifier.height(SheetHeaderGap))
        SheetTextField(
            value = key,
            onValueChange = { key = it },
            placeholder = stringResource(R.string.dj_key_hint),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        )
        DjKeyMessage(
            text = when {
                status.ok -> stringResource(R.string.dj_key_ok)
                status.message != null -> status.message
                connected == true -> stringResource(R.string.dj_key_saved)
                else -> null
            },
        )
        Spacer(Modifier.height(14.dp))
        SheetPillButton(
            text = stringResource(R.string.dj_key_check),
            enabled = key.isNotBlank() && !status.busy,
            onClick = { viewModel.saveGeminiKey(key) },
        )
        if (connected == true) DjSheetAction(stringResource(R.string.dj_key_remove)) { viewModel.forgetGeminiKey() }
        DjSheetAction(stringResource(R.string.dj_key_get)) { uri.openUri(DjVoice.GEMINI_KEY_URL) }
    }
}

private fun PopupSheetState.showDjVoiceSheet(viewModel: DjViewModel, style: String) {
    show { DjVoiceSheet(viewModel, style) }
}

@Composable
private fun DjVoiceSheet(viewModel: DjViewModel, style: String) {
    val saved by viewModel.voice.collectAsStateWithLifecycle()
    val status by viewModel.voiceStatus.collectAsStateWithLifecycle()
    val testing by viewModel.testing.collectAsStateWithLifecycle()
    val testError by viewModel.testError.collectAsStateWithLifecycle()
    var provider by remember { mutableStateOf(if (saved.provider == DjVoice.FREE) DjVoice.ELEVENLABS else saved.provider) }
    var key by remember { mutableStateOf("") }
    val uri = LocalUriHandler.current
    val testText = stringResource(R.string.dj_voice_test_text)
    DisposableEffect(Unit) { onDispose { viewModel.clearTestError() } }
    val keptHere = saved.provider == provider && saved.hasKey
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
        SheetHeader(icon = R.drawable.graphic_eq, title = stringResource(R.string.dj_voice), subtitle = null)
        Spacer(Modifier.height(SheetHeaderGap))
        listOf(DjVoice.ELEVENLABS, DjVoice.OPENAI).forEach { p ->
            DjProviderRow(
                name = DjVoice.providerName(p),
                detail = stringResource(if (saved.provider == p && saved.hasKey) R.string.dj_voice_in_use else R.string.dj_voice_needs_key),
                selected = provider == p,
                onClick = {
                    if (provider != p) key = ""
                    provider = p
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        SheetTextField(
            value = key,
            onValueChange = { key = it },
            placeholder = stringResource(R.string.dj_key_hint),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        )
        DjKeyMessage(
            text = when {
                status.ok -> status.message
                status.message != null -> status.message
                keptHere -> stringResource(R.string.dj_key_saved)
                else -> null
            },
        )
        Spacer(Modifier.height(10.dp))
        SheetPillButton(
            text = stringResource(R.string.dj_key_check),
            enabled = key.isNotBlank() && !status.busy,
            onClick = { viewModel.saveVoiceKey(provider, key) },
        )
        if (keptHere) DjSheetAction(stringResource(R.string.dj_key_remove)) { viewModel.useFreeVoice() }
        DjSheetAction(stringResource(R.string.dj_key_get)) { uri.openUri(DjVoice.keyUrl(provider)) }
        if (keptHere) {
            if (saved.voices.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LabChips(
                    chips = saved.voices.map { LabChip(it.id, it.name) },
                    selectedKey = saved.voiceId,
                    onSelect = { id -> saved.voices.firstOrNull { it.id == id }?.let(viewModel::pickVoice) },
                )
            }
            Spacer(Modifier.height(10.dp))
            SheetPillButton(
                text = stringResource(R.string.dj_voice_test),
                enabled = !testing,
                onClick = { viewModel.testVoice(provider, key, saved.voiceId, testText, style) },
            )
        }
        testError?.let { DjKeyMessage(stringResource(R.string.dj_voice_test_failed, it)) }
        Text(
            stringResource(R.string.dj_privacy),
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = LabColors.Secondary,
            modifier = Modifier.padding(start = 4.dp, top = 14.dp),
        )
    }
}

@Composable
private fun DjProviderRow(name: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (selected) R.drawable.radio_button_checked else R.drawable.radio_button_unchecked),
            null,
            tint = if (selected) LabColors.Primary else LabColors.Faint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(name, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = LabColors.Primary, modifier = Modifier.weight(1f))
        Text(detail, fontFamily = InterFontFamily, fontSize = 13.sp, color = LabColors.Secondary)
    }
}

@Composable
private fun DjKeyMessage(text: String?) {
    if (text == null) return
    Text(
        text,
        fontFamily = InterFontFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = LabColors.Secondary,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

/** a quiet text button under a sheet's main action */
@Composable
private fun DjSheetAction(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = LabColors.Primary)
    }
}
