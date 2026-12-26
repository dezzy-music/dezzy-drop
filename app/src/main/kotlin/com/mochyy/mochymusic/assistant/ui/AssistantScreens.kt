/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.assistant.AssistantSession
import com.mochyy.mochymusic.assistant.AssistantStore
import com.mochyy.mochymusic.assistant.actions.ActionGroup
import com.mochyy.mochymusic.assistant.actions.ActionNames
import com.mochyy.mochymusic.assistant.ear.HandsFreeService
import com.mochyy.mochymusic.assistant.ear.PackState
import com.mochyy.mochymusic.assistant.ear.VoicePacks
import com.mochyy.mochymusic.assistant.ear.VoskEar
import com.mochyy.mochymusic.assistant.phrases.PhraseShelf
import com.mochyy.mochymusic.assistant.phrases.Phrasebook
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.SettingsSection
import com.mochyy.mochymusic.ui.screens.settings.linkItem
import com.mochyy.mochymusic.ui.screens.settings.switchItem
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun Note(text: String) = Text(
    text,
    color = AppThemeState.palette.secondary,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 18.dp),
)

@Composable
internal fun BigPill(text: String, modifier: Modifier = Modifier, strong: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val palette = AppThemeState.palette
    Box(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(50))
            .background(if (strong && enabled) MaterialTheme.colorScheme.primary else palette.chip)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = when { !enabled -> palette.faint; strong -> MaterialTheme.colorScheme.onPrimary; else -> palette.primary },
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun SmallPill(text: String, strong: Boolean = false, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(if (strong) MaterialTheme.colorScheme.primary else AppThemeState.palette.chip)
        .clickable(onClick = onClick).padding(horizontal = 14.dp),
    contentAlignment = Alignment.Center,
) {
    Text(text, color = if (strong) MaterialTheme.colorScheme.onPrimary else AppThemeState.palette.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

/** a card in the accent colour with a small line and a big one, the top of these pages */
@Composable
internal fun AccentCard(small: String, big: @Composable () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    val fore = MaterialTheme.colorScheme.onPrimary
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.primary).padding(20.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(small, color = fore.copy(alpha = 0.75f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            big()
        }
        trailing()
    }
    Spacer(Modifier.height(18.dp))
}

@Composable
internal fun Field(value: String, hint: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, max: Int = 80) {
    val palette = AppThemeState.palette
    BasicTextField(
        value = value,
        onValueChange = { onChange(it.take(max)) },
        singleLine = true,
        textStyle = TextStyle(color = palette.primary, fontSize = 16.sp),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(palette.field).padding(horizontal = 18.dp, vertical = 15.dp)) {
                if (value.isEmpty()) Text(hint, color = palette.placeholder, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                inner()
            }
        },
    )
}

internal fun languageName(context: android.content.Context, code: String): String =
    Locale(code).getDisplayLanguage(context.resources.configuration.locales[0]).replaceFirstChar { it.titlecase() }

@Composable
fun AssistantScreen(navController: NavController) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    val packs by VoicePacks.states.collectAsState()
    LaunchedEffect(Unit) { AssistantStore.load(context); VoicePacks.look(context); PhraseShelf.refresh(context) }

    fun handsFree(on: Boolean) {
        AssistantStore.change(context) { it.copy(handsFree = on) }
        if (!on) HandsFreeService.stop(context)
        // without a voice there's nothing to hear its name with
        else if (VoicePacks.current(context) == null) navController.navigate("assistant/voices")
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { given -> if (given) handsFree(true) }

    SubSettingsScaffold(title = stringResource(R.string.asst_title), onBack = { navController.navigateUp() }) {
        AccentCard(
            small = stringResource(R.string.asst_called),
            big = { Text(state.name, color = MaterialTheme.colorScheme.onPrimary, fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onPrimary).clickable { navController.navigate("assistant/name") },
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.edit), stringResource(R.string.asst_name_title), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp)) }
        }
        BigPill(stringResource(R.string.asst_try), Modifier.fillMaxWidth()) { AssistantSession.listen(context) }
        Spacer(Modifier.height(18.dp))
        SettingsSection(
            null,
            listOf(
                switchItem(
                    "Hands-free", stringResource(R.string.asst_hands_free), painterResource(R.drawable.mic), state.handsFree,
                    { on -> if (on && !AssistantSession.mayListen(context)) ask.launch(Manifest.permission.RECORD_AUDIO) else handsFree(on) },
                    description = stringResource(
                        if (state.handsFree && packs.isNotEmpty() && VoicePacks.current(context) == null) R.string.asst_needs_pack else R.string.asst_hands_free_desc,
                    ),
                ),
                linkItem("Voice", stringResource(R.string.asst_voices), painterResource(R.drawable.translate), languageName(context, PhraseShelf.spoken(context, state)), { navController.navigate("assistant/voices") }),
                linkItem("What you can say", stringResource(R.string.asst_what_to_say), painterResource(R.drawable.sparks), onClick = { navController.navigate("assistant/say") }),
            ),
        )
        SettingsSection(
            null,
            listOf(
                linkItem("What you taught it", stringResource(R.string.asst_taught), painterResource(R.drawable.edit), state.taught.size.toString(), { navController.navigate("assistant/taught") }),
                linkItem("Help it learn", stringResource(R.string.asst_help), painterResource(R.drawable.heart), stringResource(if (state.share) R.string.asst_on else R.string.asst_off), { navController.navigate("assistant/help") }),
                linkItem("What it didn't understand", stringResource(R.string.asst_missed), painterResource(R.drawable.info), state.missed.size.toString(), { navController.navigate("assistant/missed") }),
                switchItem(
                    "Answer out loud", stringResource(R.string.asst_talk_back), painterResource(R.drawable.volume_up), state.talkBack,
                    { on -> AssistantStore.change(context) { it.copy(talkBack = on) } }, description = stringResource(R.string.asst_talk_back_desc),
                ),
                switchItem(
                    "Only inside the phone", stringResource(R.string.asst_ear_inside), painterResource(R.drawable.security), state.onlyPhone,
                    { on -> AssistantStore.change(context) { it.copy(onlyPhone = on, earChosen = true) } }, description = stringResource(R.string.asst_ear_inside_desc),
                ),
            ),
        )
        Note(stringResource(if (state.onlyPhone) R.string.asst_footer_inside else R.string.asst_footer_phone))
    }
}

@Composable
fun VoicesScreen(navController: NavController) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    val packs by VoicePacks.states.collectAsState()
    LaunchedEffect(Unit) { VoicePacks.look(context) }
    val spoken = PhraseShelf.spoken(context, state)
    SubSettingsScaffold(title = stringResource(R.string.asst_voices), onBack = { navController.navigateUp() }) {
        Note(stringResource(R.string.asst_voice_note))
        // yours first, then the ones it already knows orders in
        val list = remember(Unit) { VoicePacks.All.sortedBy { if (it.lang == spoken) 0 else if (it.lang in PhraseShelf.Built) 1 else 2 } }
        SettingsSection(null, list.map { pack ->
            val has = packs[pack.lang] ?: PackState.None
            SettingsItem(
                title = { Text(languageName(context, pack.lang)) },
                descriptionText = when (has) {
                    is PackState.Loading -> "${(has.share * 100).toInt()}% · " + stringResource(R.string.asst_size, pack.megabytes)
                    PackState.Failed -> stringResource(R.string.asst_failed_net)
                    else -> stringResource(R.string.asst_size, pack.megabytes)
                },
                icon = painterResource(if (pack.lang == spoken) R.drawable.check else R.drawable.translate),
                iconShape = CircleShape,
                onClick = {
                    AssistantStore.change(context) { it.copy(lang = pack.lang, nameHeard = if (pack.lang == spoken) it.nameHeard else emptyList()) }
                    HandsFreeService.stop(context)
                    PhraseShelf.renew()
                },
                trailingContent = {
                    when (has) {
                        PackState.Ready -> SmallPill(stringResource(R.string.asst_delete)) { VoicePacks.delete(context, pack.lang) }
                        is PackState.Loading -> SmallPill(stringResource(R.string.asst_cancel)) { VoicePacks.cancel(context, pack.lang) }
                        else -> SmallPill(stringResource(R.string.asst_download), strong = true) { VoicePacks.download(context, pack) }
                    }
                },
            )
        })
        Note(stringResource(R.string.asst_voice_credit))
    }
}

@Composable
fun NameScreen(navController: NavController) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    var name by rememberSaveable { mutableStateOf(AssistantStore.load(context).name) }
    val scope = rememberCoroutineScope()
    var hearing by remember { mutableIntStateOf(-1) }
    var heard by remember { mutableStateOf(listOf<String>()) }
    var trouble by remember { mutableStateOf(false) }
    val pack = VoicePacks.current(context)
    fun save() {
        val clean = name.trim().ifEmpty { "Dezzy" }
        if (clean != state.name) AssistantStore.change(context) { it.copy(name = clean, nameHeard = emptyList()) }
    }
    fun hear(turn: Int) {
        if (hearing >= 0 || pack == null) return
        save()
        hearing = turn
        trouble = false
        HandsFreeService.stop(context)
        scope.launch {
            try {
                val text = VoskEar.hear(context, pack, {}, {}).trim().lowercase()
                // a name is short; a long sentence is somebody talking behind
                if (text.isEmpty() || text.count { it == ' ' } > 2) trouble = true
                else {
                    heard = heard + text
                    AssistantStore.change(context) { old -> old.copy(nameHeard = (old.nameHeard + text).distinct().takeLast(6)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                trouble = true
            } finally {
                hearing = -1
            }
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { given -> if (given) hear(heard.size) }

    SubSettingsScaffold(title = stringResource(R.string.asst_name_title), onBack = { save(); navController.navigateUp() }) {
        val fore = MaterialTheme.colorScheme.onPrimary
        AccentCard(
            small = stringResource(R.string.asst_name_hero),
            big = {
                BasicTextField(
                    name, { name = it.take(20).filter { c -> c.isLetter() || c == ' ' } },
                    singleLine = true,
                    textStyle = TextStyle(color = fore, fontSize = 38.sp, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(fore),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { save() } }
        Text(stringResource(R.string.asst_say_three), color = AppThemeState.palette.primary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp))
        Text(
            stringResource(when { pack == null -> R.string.asst_voice_hint; trouble -> R.string.asst_say_again; hearing >= 0 -> R.string.asst_listening; else -> R.string.asst_say_three_hint }),
            color = AppThemeState.palette.secondary, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 12.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (turn in 0 until 3) {
                val done = turn < heard.size
                val on = hearing >= 0 && turn == heard.size
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(if (on) MaterialTheme.colorScheme.primary else AppThemeState.palette.card)
                        .clickable(enabled = pack != null && turn == heard.size && hearing < 0) {
                            if (AssistantSession.mayListen(context)) hear(turn) else ask.launch(Manifest.permission.RECORD_AUDIO)
                        }.padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        painterResource(if (done) R.drawable.check else R.drawable.mic), stringResource(R.string.asst_say_three),
                        tint = if (on) MaterialTheme.colorScheme.onPrimary else if (done) MaterialTheme.colorScheme.primary else AppThemeState.palette.primary, modifier = Modifier.size(26.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${turn + 1}", color = if (on) MaterialTheme.colorScheme.onPrimary else AppThemeState.palette.secondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (pack == null) {
            BigPill(stringResource(R.string.asst_voices), Modifier.fillMaxWidth()) { navController.navigate("assistant/voices") }
            Spacer(Modifier.height(18.dp))
        }
        SettingsSection(stringResource(R.string.asst_sensitivity), listOf(R.string.asst_low, R.string.asst_normal, R.string.asst_high).mapIndexed { index, label ->
            choiceItem(stringResource(label), R.drawable.mic, state.sensitivity == index) { AssistantStore.change(context) { it.copy(sensitivity = index) }; HandsFreeService.stop(context) }
        })
        Note(stringResource(R.string.asst_name_note))
    }
}

/** a row to pick one of several, with a mark on the picked one */
@Composable
internal fun choiceItem(title: String, @DrawableRes icon: Int, picked: Boolean, description: String? = null, onClick: () -> Unit) = SettingsItem(
    title = { Text(title) },
    descriptionText = description,
    icon = painterResource(icon),
    iconShape = CircleShape,
    onClick = onClick,
    trailingContent = { if (picked) Icon(painterResource(R.drawable.check), stringResource(R.string.asst_on), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp)) },
)

/** the first way of saying something, as it would be written for a person */
@Composable
private fun example(book: Phrasebook, action: String): String? {
    var line = book.phrases[action]?.firstOrNull() ?: return null
    book.groups.forEach { (name, words) -> line = line.replace("<$name>", words.firstOrNull().orEmpty()) }
    return readable(line)
}

/** «artist» instead of {artista} */
@Composable
internal fun readable(phrase: String): String {
    var text = phrase
    for (match in Regex("\\{([a-z]+)\\}").findAll(phrase)) text = text.replace(match.value, "«" + stringResource(ActionNames.slot(match.groupValues[1])) + "»")
    return text.replace(Regex("\\s+"), " ").trim().replaceFirstChar { it.titlecase() }
}

@Composable
fun WhatToSayScreen(navController: NavController) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    var group by rememberSaveable { mutableStateOf(ActionGroup.MUSIC) }
    val spoken = PhraseShelf.spoken(context, state).takeIf { it in PhraseShelf.Built } ?: "en"
    val book by produceState<Phrasebook?>(null, spoken, state.booksAt) { value = PhraseShelf.examples(context, spoken) }
    SubSettingsScaffold(title = stringResource(R.string.asst_what_to_say), onBack = { navController.navigateUp() }) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionGroup.entries.forEach { one -> SmallPill(stringResource(one.title), strong = one == group) { group = one } }
        }
        Spacer(Modifier.height(16.dp))
        val ready = book
        if (ready != null) {
            SettingsSection(null, ActionNames.All.filter { it.group == group }.mapNotNull { action ->
                val line = example(ready, action.id) ?: return@mapNotNull null
                SettingsItem(title = { Text(line) }, descriptionText = stringResource(action.label), icon = painterResource(action.icon), iconShape = CircleShape)
            })
        }
        Note(stringResource(R.string.asst_say_note))
    }
}
