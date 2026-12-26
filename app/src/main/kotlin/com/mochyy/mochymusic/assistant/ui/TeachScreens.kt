/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.assistant.AssistantSession
import com.mochyy.mochymusic.assistant.AssistantStore
import com.mochyy.mochymusic.assistant.Taught
import com.mochyy.mochymusic.assistant.actions.ActionNames
import com.mochyy.mochymusic.assistant.phrases.ActionBook
import com.mochyy.mochymusic.assistant.phrases.Numbers
import com.mochyy.mochymusic.assistant.phrases.PhraseShelf
import com.mochyy.mochymusic.assistant.phrases.ShareRules
import com.mochyy.mochymusic.ui.component.SettingsItem
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.settings.SettingsSection
import com.mochyy.mochymusic.ui.screens.settings.switchItem
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

@Composable
fun MissedScreen(navController: NavController) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    SubSettingsScaffold(title = stringResource(R.string.asst_missed), onBack = { navController.navigateUp() }) {
        if (state.missed.isEmpty()) {
            Note(stringResource(R.string.asst_missed_empty))
        } else {
            Note(stringResource(R.string.asst_missed_note))
            SettingsSection(null, state.missed.map { phrase ->
                SettingsItem(
                    title = { Text(phrase) }, icon = painterResource(R.drawable.mic), iconShape = CircleShape,
                    onClick = { navController.navigate(teachRoute(phrase)) },
                    trailingContent = { SmallPill(stringResource(R.string.asst_teach)) { navController.navigate(teachRoute(phrase)) } },
                )
            })
            BigPill(stringResource(R.string.asst_clear), Modifier.fillMaxWidth(), strong = false) { AssistantStore.change(context) { it.copy(missed = emptyList()) } }
        }
    }
}

@Composable
private fun meaning(phrase: Taught): String {
    val action = ActionNames.of(phrase.action)?.let { stringResource(it.label) }.orEmpty()
    return if (phrase.label.isNullOrBlank()) action else "$action · ${phrase.label}"
}

@Composable
fun TaughtScreen(navController: NavController) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    SubSettingsScaffold(title = stringResource(R.string.asst_taught), onBack = { navController.navigateUp() }) {
        Note(stringResource(if (state.taught.isEmpty()) R.string.asst_taught_empty else R.string.asst_taught_note))
        SettingsSection(null, state.taught.map { phrase ->
            SettingsItem(
                title = { Text(readable(phrase.text)) },
                descriptionText = meaning(phrase),
                icon = painterResource(ActionNames.of(phrase.action)?.icon ?: R.drawable.mic),
                iconShape = CircleShape,
                trailingContent = {
                    SmallPill(stringResource(R.string.asst_delete)) {
                        AssistantStore.change(context) { old -> old.copy(taught = old.taught - phrase) }
                        PhraseShelf.syncSoon(context)
                    }
                },
            )
        })
        BigPill(stringResource(R.string.asst_teach), Modifier.fillMaxWidth()) { navController.navigate(teachRoute("")) }
    }
}

@Composable
fun HelpLearnScreen(navController: NavController) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    SubSettingsScaffold(title = stringResource(R.string.asst_help), onBack = { navController.navigateUp() }) {
        SettingsSection(null, listOf(
            switchItem("Share", stringResource(R.string.asst_share_all), painterResource(R.drawable.heart), state.share, { on ->
                AssistantStore.change(context) { it.copy(share = on, eraseSent = if (on) false else it.eraseSent) }
                if (on) PhraseShelf.syncSoon(context)
            }, description = stringResource(if (state.share) R.string.asst_share_desc else R.string.asst_share_off_desc)),
        ))
        val sample = PhraseShelf.shareable(context, state).firstOrNull() ?: Taught(stringResource(R.string.asst_sample_phrase), "play_artist", PhraseShelf.spoken(context, state))
        SettingsSection(stringResource(R.string.asst_sent_title), listOf(
            SettingsItem(title = { Text(readable(sample.text)) }, descriptionText = stringResource(R.string.asst_sent_phrase), icon = painterResource(R.drawable.edit), iconShape = CircleShape),
            SettingsItem(title = { Text(meaning(sample)) }, descriptionText = stringResource(R.string.asst_sent_action), icon = painterResource(R.drawable.check), iconShape = CircleShape),
            SettingsItem(title = { Text(languageName(context, sample.lang)) }, descriptionText = stringResource(R.string.asst_sent_language), icon = painterResource(R.drawable.translate), iconShape = CircleShape),
            SettingsItem(title = { Text(state.code.take(8) + "…") }, descriptionText = stringResource(R.string.asst_sent_code), icon = painterResource(R.drawable.shuffle), iconShape = CircleShape),
        ))
        Note(stringResource(R.string.asst_help_note))
        if (state.sentMark.isNotEmpty() || state.eraseSent) {
            BigPill(stringResource(if (state.eraseSent) R.string.asst_erased else R.string.asst_erase_sent), Modifier.fillMaxWidth(), strong = false, enabled = !state.eraseSent) {
                AssistantStore.change(context) { it.copy(share = false, eraseSent = true) }
                PhraseShelf.syncSoon(context)
            }
        }
    }
}

/** Three steps: what is said and what it does, which words change, and done. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TeachScreen(navController: NavController, start: String) {
    val context = LocalContext.current
    val state by AssistantStore.state.collectAsState()
    val rules = androidx.compose.runtime.remember { ActionBook.rules(context) }
    var phrase by rememberSaveable { mutableStateOf(start) }
    var step by rememberSaveable { mutableIntStateOf(1) }
    var picked by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    // the words that change, from one to another
    var from by rememberSaveable { mutableIntStateOf(-1) }
    var to by rememberSaveable { mutableIntStateOf(-1) }
    var fixed by rememberSaveable { mutableStateOf("") }

    val words = phrase.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val action = ActionNames.of(picked)
    val slot = rules[picked]?.huecos?.firstOrNull()
    val template = if (from < 0 || slot == null) words.joinToString(" ") else (words.take(from) + "{$slot}" + words.drop(to + 1)).joinToString(" ")
    val fixedOk = fixed.isNotBlank() && (slot != "minutos" && slot != "numero" || Numbers.parse(fixed) != null || Numbers.minutes(fixed) != null)

    fun teach() {
        val always = if (slot != null && from < 0) mapOf(slot to fixed.trim()) else emptyMap()
        AssistantStore.teach(context, Taught(ShareRules.clean(template), picked, PhraseShelf.spoken(context, state), always, always.values.firstOrNull()))
        PhraseShelf.syncSoon(context)
        step = 3
    }
    androidx.activity.compose.BackHandler(enabled = step == 2) { step = 1 }

    SubSettingsScaffold(title = stringResource(R.string.asst_teach), onBack = { if (step == 2) step = 1 else navController.navigateUp() }) {
        val fore = MaterialTheme.colorScheme.onPrimary
        AccentCard(
            small = stringResource(R.string.asst_when_i_say),
            big = {
                val style = TextStyle(color = fore, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
                when (step) {
                    1 -> BasicTextField(
                        phrase, { phrase = it.take(80).replace("\n", " ").filterNot { c -> c in "{}<>" }; from = -1; to = -1 },
                        textStyle = style, cursorBrush = SolidColor(fore), modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner ->
                            if (phrase.isEmpty()) Text(stringResource(R.string.asst_phrase_hint), style = style.copy(color = fore.copy(alpha = 0.5f)))
                            inner()
                        },
                    )
                    2 -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        words.forEachIndexed { index, word ->
                            val on = from >= 0 && index in from..to
                            Text(
                                word, style = style.copy(color = if (on) MaterialTheme.colorScheme.primary else fore),
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) fore else fore.copy(alpha = 0.14f)).clickable {
                                    // words side by side are one thing: a tap widens it, a tap on an end takes it back
                                    when {
                                        from < 0 -> { from = index; to = index }
                                        index == from - 1 -> from = index
                                        index == to + 1 -> to = index
                                        index == from && index == to -> { from = -1; to = -1 }
                                        index == from -> from++
                                        index == to -> to--
                                        else -> { from = index; to = index }
                                    }
                                }.heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    else -> Text(readable(template), style = style)
                }
            },
        )
        when (step) {
            1 -> {
                Field(search, stringResource(R.string.asst_search_action), { search = it })
                Spacer(Modifier.height(12.dp))
                val plain = com.mochyy.mochymusic.assistant.phrases.plain(search)
                val names = ActionNames.All.map { it to stringResource(it.label) }
                SettingsSection(null, names.filter { plain.isBlank() || plain in com.mochyy.mochymusic.assistant.phrases.plain(it.second) }.map { (one, label) ->
                    choiceItem(label, one.icon, one.id == picked) { picked = one.id }
                })
                BigPill(stringResource(if (slot != null) R.string.asst_next else R.string.asst_teach), Modifier.fillMaxWidth(), enabled = action != null && words.joinToString("").length >= 3) {
                    if (slot != null) step = 2 else teach()
                }
            }
            2 -> {
                Note(stringResource(R.string.asst_mark_words) + " (" + stringResource(ActionNames.slot(slot.orEmpty())) + ")")
                if (action != null) SettingsSection(null, listOf(choiceItem(stringResource(action.label), action.icon, true) { step = 1 }))
                if (from < 0) {
                    Text(stringResource(R.string.asst_always_same), color = AppThemeState.palette.primary, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                    Field(fixed, stringResource(ActionNames.slot(slot.orEmpty())), { fixed = it })
                    Spacer(Modifier.height(18.dp))
                }
                // something has to stay the same, or any sentence would be this one
                BigPill(stringResource(R.string.asst_teach), Modifier.fillMaxWidth(), enabled = if (from < 0) fixedOk else to - from + 1 < words.size) { teach() }
            }
            else -> {
                Text(stringResource(R.string.asst_knows), color = AppThemeState.palette.primary, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                if (action != null) {
                    SettingsSection(null, listOf(choiceItem(stringResource(action.label) + if (from < 0 && slot != null) " · $fixed" else "", action.icon, true, stringResource(R.string.asst_knows_desc)) {}))
                }
                SettingsSection(null, listOf(
                    switchItem("Share", stringResource(R.string.asst_share_all), painterResource(R.drawable.heart), state.share, { on ->
                        AssistantStore.change(context) { it.copy(share = on, eraseSent = if (on) false else it.eraseSent) }
                        if (on) PhraseShelf.syncSoon(context)
                    }, description = stringResource(R.string.asst_share_desc)),
                ))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigPill(stringResource(R.string.asst_try), Modifier.weight(1f), strong = false) { AssistantSession.order(context, listOf(words.joinToString(" "))) }
                    BigPill(stringResource(R.string.asst_done), Modifier.weight(1f)) { navController.navigateUp() }
                }
            }
        }
    }
}
