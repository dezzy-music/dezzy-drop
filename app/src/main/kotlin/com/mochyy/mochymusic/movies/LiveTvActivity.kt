package com.mochyy.mochymusic.movies

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.LightCardBorderKey
import com.mochyy.mochymusic.constants.LightWarmPaperKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.ui.theme.MochyTheme
import com.mochyy.mochymusic.ui.theme.rememberUseDarkTheme
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.video.ui.components.shared.ShimmerBone
import kotlinx.coroutines.CancellationException
import java.util.Locale

/** TV channels: the first time it asks for country and language, then lists the open channels that match */
class LiveTvActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.mochyy.mochymusic.i18n.AppLanguage.wrapActivityContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.mochyy.mochymusic.ui.theme.CustomBackgroundStore.init(applicationContext)
        setContent {
            val dark = rememberUseDarkTheme()
            val warmPaper by rememberPreference(LightWarmPaperKey, defaultValue = true)
            val cardBorder by rememberPreference(LightCardBorderKey, defaultValue = true)
            val pureBlack by rememberPreference(PureBlackKey, defaultValue = false)
            LaunchedEffect(dark) {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).run {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            Box(Modifier.fillMaxSize()) {
                // the wallpaper or the plain page, the same thing Stream draws behind itself
                StreamBackground(null)
                MochyTheme(darkTheme = dark, pureBlack = pureBlack && dark, warmPaper = warmPaper, cardBorder = cardBorder) {
                    LiveTvPages(onLeave = { finish() })
                }
            }
        }
    }
}

internal fun openLiveTv(context: Context) = context.startActivity(Intent(context, LiveTvActivity::class.java))

@Composable
private fun LiveTvPages(onLeave: () -> Unit) {
    val context = LocalContext.current
    var choice by remember { mutableStateOf(LiveTv.choice(context)) }
    var picking by rememberSaveable { mutableStateOf(choice == null) }
    val current = choice
    if (picking || current == null) {
        val back = { if (current == null) onLeave() else picking = false }
        BackHandler(onBack = back)
        PickPage(current, onBack = back) {
            LiveTv.save(context, it)
            choice = it
            picking = false
        }
    } else {
        ChannelsPage(current, onBack = onLeave, onChange = { picking = true })
    }
}

/** what most people around that country also look for, so the first chips are not a random part of the world */
private val NearbyCountries = listOf("MX", "US", "ES", "CO", "AR", "BR", "IN", "FR", "DE", "RU", "EG", "SA", "AZ", "CN")
private val ChipLanguages = listOf("es", "en", "pt", "hi", "ar", "fr", "de", "ru", "az", "zh")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickPage(before: LiveTvChoice?, onBack: () -> Unit, onDone: (LiveTvChoice) -> Unit) {
    val context = LocalContext.current
    var country by rememberSaveable { mutableStateOf(before?.country?.takeIf { it.isNotEmpty() } ?: LiveTv.phoneCountry(context)) }
    var language by rememberSaveable { mutableStateOf(before?.language?.takeIf { it.isNotEmpty() } ?: LiveTv.phoneLanguage()) }
    var listing by remember { mutableStateOf<String?>(null) }
    // the picked one is always on show, even when it came from the full list
    val countries = remember(country) { (listOf(country) + NearbyCountries).distinct().take(6) }
    val languages = remember(language) { (listOf(language) + ChipLanguages).distinct().take(6) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(bottom = 12.dp)) {
        RoundButton(R.drawable.arrow_back, stringResource(R.string.livetv_back), Modifier.padding(start = 8.dp, top = 6.dp), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.livetv_pick_title), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.livetv_pick_body), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Label(stringResource(R.string.livetv_country))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                countries.forEach { Chip(LiveTv.countryName(it), it == country) { country = it } }
                Chip(stringResource(R.string.livetv_other), false) { listing = "country" }
            }
            Label(stringResource(R.string.livetv_language))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                languages.forEach { Chip(LiveTv.languageName(it), it == language) { language = it } }
                Chip(stringResource(R.string.livetv_other), false) { listing = "language" }
            }
            Spacer(Modifier.height(24.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.livetv_continue), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                    .clickable(role = Role.Button) { onDone(LiveTvChoice(country, language)) }.padding(vertical = 15.dp),
            )
            Text(
                stringResource(R.string.livetv_see_all), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).clip(CircleShape).clickable(role = Role.Button) { onDone(LiveTvChoice("", "")) }.padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }
    }

    listing?.let { kind ->
        val options = remember(kind) {
            val byCountry = kind == "country"
            (if (byCountry) Locale.getISOCountries() else Locale.getISOLanguages()).map { code ->
                code to if (byCountry) LiveTv.countryName(code) else LiveTv.languageName(code)
            }.sortedWith(compareBy(java.text.Collator.getInstance()) { it.second })
        }
        Dialog(onDismissRequest = { listing = null }) {
            var query by remember { mutableStateOf("") }
            val found = remember(query) { options.filter { it.second.contains(query.trim(), ignoreCase = true) } }
            Column(Modifier.fillMaxWidth().height(460.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
                SearchField(query) { query = it }
                LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
                    items(found, key = { it.first }) { (code, name) ->
                        Text(
                            name, fontSize = 15.5.sp, color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                                if (kind == "country") country = code else language = code
                                listing = null
                            }.padding(horizontal = 12.dp, vertical = 13.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelsPage(choice: LiveTvChoice, onBack: () -> Unit, onChange: () -> Unit) {
    val context = LocalContext.current
    var lists by remember(choice) { mutableStateOf<LiveTvLists?>(null) }
    var failed by remember(choice) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val hasStream = remember { IncludedExtensions.active().isNotEmpty() }

    LaunchedEffect(choice, attempt) {
        failed = false
        try {
            lists = LiveTv.load(context, choice)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    BackHandler(enabled = searching) { searching = false; query = "" }

    val wanted = query.trim()
    val own = remember(lists, wanted) { lists?.own.orEmpty().filter { it.name.contains(wanted, ignoreCase = true) } }
    val others = remember(lists, wanted) { lists?.sameLanguage.orEmpty().filter { it.name.contains(wanted, ignoreCase = true) } }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(R.drawable.arrow_back, stringResource(R.string.livetv_back), onClick = onBack)
            Text(
                stringResource(R.string.tv_channels), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            RoundButton(if (searching) R.drawable.close else R.drawable.search_outline, stringResource(R.string.livetv_search)) {
                searching = !searching
                query = ""
            }
        }
        if (searching) SearchField(query, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) { query = it }
        val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp + foot), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "filter") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(
                        if (choice.everything) stringResource(R.string.livetv_everything) else LiveTv.countryName(choice.country) + " · " + LiveTv.languageName(choice.language),
                        true, Modifier.weight(1f, fill = false), onChange,
                    )
                    Chip(stringResource(R.string.livetv_change), false, onClick = onChange)
                }
            }
            if (hasStream) item(key = "stream") {
                PlainRow(R.drawable.play, stringResource(R.string.movies_and_series), null) { openStream(context) }
            }
            when {
                failed && lists == null -> item(key = "failed") {
                    Note(stringResource(R.string.livetv_failed), stringResource(R.string.livetv_retry)) { attempt++ }
                }
                lists == null -> items(7, key = { "bone$it" }) { ChannelBone(it) }
                else -> {
                    if (own.isEmpty() && others.isEmpty()) item(key = "none") {
                        Note(stringResource(R.string.livetv_none), stringResource(R.string.livetv_change), onChange)
                    }
                    channels("own", if (choice.everything) R.string.livetv_everything else R.string.livetv_from_country, null, own)
                    channels("others", R.string.livetv_same_language, LiveTv.languageName(choice.language), others)
                }
            }
            item(key = "source") {
                PlainRow(R.drawable.add, stringResource(R.string.livetv_source_title), stringResource(R.string.livetv_source_body)) { openStreamExtensions(context) }
            }
            item(key = "about") {
                Text(stringResource(R.string.livetv_about), fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
            }
        }
    }
}

private fun LazyListScope.channels(id: String, title: Int, word: String?, list: List<LiveChannel>) {
    if (list.isEmpty()) return
    item(key = "h_$id") {
        Text(
            if (word == null) stringResource(title) else stringResource(title, word),
            fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(top = 12.dp, start = 4.dp),
        )
    }
    items(list, key = { id + it.url }) { channel ->
        val context = LocalContext.current
        Card(onClick = { openLiveChannel(context, channel) }) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(LogoGround), contentAlignment = Alignment.Center) {
                Text(channel.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                channel.logo?.let { AsyncImage(it, null, Modifier.fillMaxSize().background(LogoGround).padding(6.dp), contentScale = ContentScale.Fit) }
            }
            Texts(channel.name, listOfNotNull(channel.groupRes?.let { stringResource(it) }, channel.quality).joinToString(" · ").ifEmpty { null })
            Icon(
                painterResource(R.drawable.share), stringResource(R.string.share), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                // the card has the name, the kind and the logo only, never the channel's address or the list's
                modifier = Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button) {
                    com.mochyy.mochymusic.ui.player.share.item.ItemShareActivity.open(
                        context,
                        com.mochyy.mochymusic.ui.player.share.item.ShareItem(
                            kind = com.mochyy.mochymusic.ui.player.share.item.ShareKind.TV,
                            title = channel.name,
                            detail = channel.groupRes?.let(context::getString),
                            imageUrl = channel.logo?.takeIf { it.startsWith("https://") && '?' !in it && '#' !in it && '@' !in it },
                            text = channel.name,
                        ),
                    )
                }.padding(8.dp),
            )
            Icon(painterResource(R.drawable.play), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

// channel logos are drawn for dark or light ground alike, a mid grey keeps both kinds visible
private val LogoGround = Color(0xFF55585E)

@Composable
private fun Card(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) =
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )

@Composable
private fun RowScope.Texts(title: String, body: String?) =
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        body?.let { Text(it, fontSize = 12.5.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

@Composable
private fun PlainRow(icon: Int, title: String, body: String?, onClick: () -> Unit) = Card(onClick) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
    }
    Texts(title, body)
}

@Composable
private fun ChannelBone(index: Int) = Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
    ShimmerBone(Modifier.size(48.dp), RoundedCornerShape(14.dp), index * 60)
    Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShimmerBone(Modifier.width(170.dp).height(14.dp), CircleShape, index * 60)
        ShimmerBone(Modifier.width(90.dp).height(11.dp), CircleShape, index * 60)
    }
}

@Composable
private fun Note(text: String, action: String, onClick: () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, fontSize = 14.5.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Chip(action, true, onClick = onClick)
    }

@Composable
private fun Label(text: String) =
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 26.dp, bottom = 10.dp))

@Composable
private fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Text(
        text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
    )

@Composable
private fun RoundButton(icon: Int, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.size(46.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = label, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(24.dp))
    }

@Composable
private fun SearchField(value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) =
    Box(modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 18.dp, vertical = 14.dp)) {
        if (value.isEmpty()) Text(stringResource(R.string.livetv_search), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        BasicTextField(
            value, onChange, singleLine = true, textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface), modifier = Modifier.fillMaxWidth(),
        )
    }
