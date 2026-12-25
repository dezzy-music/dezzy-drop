package com.mochyy.mochymusic.movies

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.lagradost.cloudstream3.plugins.SitePlugin
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.LightCardBorderKey
import com.mochyy.mochymusic.constants.LightWarmPaperKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.theme.MochyTheme
import com.mochyy.mochymusic.ui.theme.rememberUseDarkTheme
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.video.ui.components.shared.ShimmerBone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** the list of movie and series extensions: the ones that come with Dezzy and the ones added by link, each with a real on/off and a real check of whether it answers */
class StreamExtensionsActivity : ComponentActivity() {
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
                StreamBackground(null)
                MochyTheme(darkTheme = dark, pureBlack = pureBlack && dark, warmPaper = warmPaper, cardBorder = cardBorder) {
                    ExtensionsScreenContent(onBack = { finish() })
                }
            }
        }
    }
}

internal fun openStreamExtensions(context: Context) {
    context.startActivity(android.content.Intent(context, StreamExtensionsActivity::class.java))
}

/** [parts] is how many extensions of that catalogue are installed */
private class ExtRow(val link: String, val name: String, val included: IncludedExtension?, val on: Boolean, val parts: Int)

private val Accent = Color(0xFF8E8E8E)

@Composable
private fun ExtensionsScreenContent(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val included = remember { IncludedExtensions.load(context) }
    val rows = remember { mutableStateListOf<ExtRow>() }
    val status = remember { mutableStateMapOf<String, ExtensionStatus?>() }
    var cardSeen by remember { mutableStateOf(IncludedExtensions.cardSeen(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var pasted by rememberSaveable { mutableStateOf("") }
    val install by CatalogInstaller.state.collectAsState()
    var detail by remember { mutableStateOf<ExtRow?>(null) }

    fun reload() {
        val active = IncludedExtensions.active().mapNotNull { r -> movieRepositoryAddress(r.url)?.let { it to r.name } }
        val off = IncludedExtensions.turnedOff(context)
        val next = mutableListOf<ExtRow>()
        included.forEach { inc -> next += ExtRow(inc.link, inc.name, inc, active.any { it.first == inc.link }, CatalogInstaller.installedCount(context, inc.link)) }
        val own = active.filter { a -> included.none { it.link == a.first } }.map { ExtRow(it.first, it.second, null, true, CatalogInstaller.installedCount(context, it.first)) } +
            off.filter { (l, _) -> included.none { it.link == l } }.map { (l, n) -> ExtRow(l, n, null, false, 0) }
        next += own.distinctBy { it.link }
        rows.clear(); rows.addAll(next)
    }

    fun check(link: String) = scope.launch {
        status[link] = null
        status[link] = IncludedExtensions.check(link)
    }

    LaunchedEffect(Unit) {
        reload()
        rows.filter { it.on }.forEach { check(it.link) }
    }

    fun toggle(row: ExtRow, on: Boolean) = scope.launch {
        IncludedExtensions.setOn(context, row.link, row.name, on)
        reload()
        if (on) check(row.link)
        detail = detail?.let { d -> rows.firstOrNull { it.link == d.link } }
    }

    // the catalogue is in: straight to its page, once, and only while this screen is the one being looked at
    LaunchedEffect(install?.finished, install?.link) {
        val done = install?.takeIf { it.finished } ?: return@LaunchedEffect
        reload()
        check(done.link)
        if (done.installed > 0 && !done.opened) {
            delay(500)
            lifecycle.withResumed {
                CatalogInstaller.markOpened()
                pasted = ""
                openStream(context)
            }
        }
    }

    val ready = rows.any { it.on && it.parts > 0 }
    val down = rows.filter { it.on && status[it.link]?.failed == true }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.arrow_back), contentDescription = stringResource(R.string.livetv_back), tint = MaterialTheme.colorScheme.onBackground)
            }
            Text(stringResource(R.string.movies_and_series), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ready) item(key = "watch") { WideButton(stringResource(R.string.ext_watch), R.drawable.play) { openStream(context) } }
            else item(key = "add") { AddCatalog(pasted, install) { pasted = it } }
            down.forEach { r ->
                item(key = "down_" + r.link) {
                    Text(
                        stringResource(R.string.ext_banner_down, r.name), color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.5.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(14.dp),
                    )
                }
            }
            if (included.isNotEmpty() && !cardSeen) {
                item(key = "first") {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(18.dp)) {
                        Text(stringResource(R.string.ext_card_title), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.ext_card_body), fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Pill(stringResource(R.string.ext_card_ok)) { IncludedExtensions.markCardSeen(context); cardSeen = true }
                    }
                }
            }
            val incl = rows.filter { it.included != null }
            val own = rows.filter { it.included == null }
            if (incl.isNotEmpty()) {
                item(key = "h_incl") { Header(stringResource(R.string.ext_included)) }
                items(incl, key = { it.link }) { r -> ExtItem(r, status[r.link], status.containsKey(r.link), onToggle = { toggle(r, it) }) { detail = r } }
            }
            if (own.isNotEmpty()) {
                item(key = "h_own") { Header(stringResource(R.string.ext_added)) }
                items(own, key = { it.link }) { r -> ExtItem(r, status[r.link], status.containsKey(r.link), onToggle = { toggle(r, it) }) { detail = r } }
            }
            if (ready) item(key = "add") { AddCatalog(pasted, install) { pasted = it } }
            item(key = "live") {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { openLiveTv(context) }.padding(16.dp)) {
                    Text(stringResource(R.string.tv_channels), fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(stringResource(R.string.livetv_live_body), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    detail?.let { d ->
        DetailDialog(d, status[d.link], install, onDismiss = { detail = null }, onTest = { check(d.link) }, onToggle = { toggle(d, !d.on) })
    }
}

/** the wiki, the place to paste, and what the pasted link brings: three steps in one card */
@Composable
private fun AddCatalog(text: String, install: CatalogInstall?, onText: (String) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.livetv_source_title), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(stringResource(R.string.livetv_wiki_body), fontSize = 13.5.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Pill(stringResource(R.string.livetv_wiki_open)) {
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(ExtensionsWiki))) }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                if (text.isEmpty()) Text(stringResource(R.string.ext_link_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                BasicTextField(
                    value = text, onValueChange = { CatalogInstaller.forget(); onText(it) }, singleLine = true,
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface), modifier = Modifier.fillMaxWidth(),
                )
            }
            if (text.isEmpty()) Pill(stringResource(R.string.ext_paste)) {
                clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let { CatalogInstaller.forget(); onText(it.take(500)) }
            } else Box(Modifier.size(40.dp).clip(CircleShape).clickable { CatalogInstaller.forget(); onText("") }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.close), contentDescription = stringResource(R.string.ext_close), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        if (text.isNotBlank() || install?.finished == false) CatalogOffer(text, install, onlyIfMissing = false)
    }
}

/** looks up [link] and offers its whole catalogue with one button; the same place then shows how the install goes */
@Composable
private fun CatalogOffer(link: String, install: CatalogInstall?, onlyIfMissing: Boolean) {
    val context = LocalContext.current
    var found by remember(link) { mutableStateOf<CatalogPreview?>(null) }
    var failed by remember(link) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(link, attempt) {
        failed = false
        if (link.isBlank()) return@LaunchedEffect
        if (!onlyIfMissing) delay(600) // typing by hand should not look up every letter
        val result = try {
            CatalogInstaller.preview(link)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        found = result
        failed = result == null
    }

    if (install?.finished == false) {
        InstallProgress(install)
        return
    }
    val catalog = found
    when {
        failed -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(if (onlyIfMissing) R.string.ext_catalog_failed else R.string.ext_link_invalid), fontSize = 13.5.sp, color = MaterialTheme.colorScheme.error)
            Pill(stringResource(R.string.livetv_retry)) { attempt++ }
        }
        catalog == null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ShimmerBone(Modifier.fillMaxWidth(0.6f).height(18.dp), CircleShape)
            ShimmerBone(Modifier.fillMaxWidth(0.4f).height(12.dp), CircleShape, 60)
            ShimmerBone(Modifier.fillMaxWidth().height(52.dp), CircleShape, 120)
        }
        catalog.plugins.isEmpty() -> Text(stringResource(R.string.ext_catalog_empty), fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> {
            val have = remember(catalog, install) { CatalogInstaller.installedCount(context, catalog.repository.url) }
            if (onlyIfMissing && have >= catalog.plugins.size) return
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!onlyIfMissing) {
                    Text(catalog.repository.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        (listOf(pluralStringResource(R.plurals.ext_plugins_count, catalog.plugins.size, catalog.plugins.size)) + catalog.languages.take(6).joinToString(", ")).filter { it.isNotEmpty() }.joinToString(" · "),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    catalog.repository.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, fontSize = 13.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (catalog.adultLeftOut) Text(stringResource(R.string.ext_adult_left_out), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (install?.link == catalog.repository.url && install.installed < install.total) Text(
                    if (install.installed == 0) stringResource(R.string.ext_install_failed) else stringResource(R.string.ext_install_some, install.installed, install.total),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(4.dp))
                val activity = LocalActivity.current
                if (have >= catalog.plugins.size) WideButton(stringResource(R.string.ext_watch), R.drawable.play) { openStream(context) }
                else WideButton(stringResource(R.string.ext_install_all, catalog.plugins.size), R.drawable.download) { activity?.let { CatalogInstaller.start(it, catalog) } }
            }
        }
    }
}

@Composable
private fun InstallProgress(install: CatalogInstall) {
    val part by animateFloatAsState(if (install.total == 0) 0f else install.done / install.total.toFloat(), label = "install")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.ext_installing, install.done, install.total), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        }
        Text(stringResource(R.string.ext_installing_body), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WideButton(text: String, icon: Int, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
        Text(text, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }

@Composable
private fun Header(text: String) =
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, start = 4.dp))

@Composable
private fun Pill(text: String, onClick: () -> Unit) =
    Text(
        text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    )

/** one line of the list; [asked] tells a check that has not come back yet (null in the map) from one never started */
@Composable
private fun ExtItem(row: ExtRow, status: ExtensionStatus?, asked: Boolean, onToggle: (Boolean) -> Unit, onOpen: () -> Unit) {
    var on by remember(row.link, row.on) { mutableStateOf(row.on) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onOpen).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(row.included?.colorArgb?.let { Color(it) } ?: Accent), contentAlignment = Alignment.Center) {
            Text(row.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(row.name, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(statusLine(on, status, asked, row.parts), fontSize = 12.5.sp, color = if (on && status?.failed == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppSwitch(checked = on, onCheckedChange = { v ->
            on = v
            onToggle(v)
        })
    }
}

@Composable
private fun statusLine(on: Boolean, status: ExtensionStatus?, asked: Boolean, parts: Int): String = when {
    !on -> stringResource(R.string.ext_off)
    status?.failed != true && parts == 0 -> stringResource(R.string.ext_not_installed)
    status == null -> stringResource(if (asked) R.string.ext_checking else R.string.ext_on)
    status.failed -> stringResource(R.string.ext_no_response)
    else -> stringResource(R.string.ext_responds) + " · " + pluralStringResource(R.plurals.ext_plugins_count, parts, parts)
}

@Composable
private fun DetailDialog(row: ExtRow, status: ExtensionStatus?, install: CatalogInstall?, onDismiss: () -> Unit, onTest: () -> Unit, onToggle: () -> Unit) {
    var catalog by remember { mutableStateOf<List<SitePlugin>?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val repo = status?.repository
    val inc = row.included
    val languages = ((catalog?.mapNotNull { it.language } ?: emptyList()) + (inc?.languages ?: emptyList())).map { it.uppercase() }.distinct()
    val authors = (catalog?.flatMap { it.authors } ?: emptyList()).filter { it.isNotBlank() }.distinct().ifEmpty { listOfNotNull(inc?.author) }

    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(repo?.name ?: row.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(statusLine(row.on, status, status != null, row.parts), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            repo?.description?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurface) }
            catalog?.let { Text(pluralStringResource(R.plurals.ext_plugins_count, it.size, it.size), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (languages.isNotEmpty()) Fact(stringResource(R.string.ext_languages), languages.joinToString(", "))
            if (authors.isNotEmpty()) Fact(stringResource(R.string.ext_author), authors.take(4).joinToString(", "))
            inc?.version?.let { Fact(stringResource(R.string.ext_version), it) }
            inc?.quality?.let { Fact(stringResource(R.string.ext_quality), it) }
            if (loading && catalog == null) Text(stringResource(R.string.ext_checking), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!loading && catalog?.isEmpty() == true) Text(stringResource(R.string.ext_catalog_failed), fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            catalog?.takeIf { it.isNotEmpty() }?.let { list ->
                Text(list.take(40).joinToString(" · ") { it.name }, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            if (row.on) CatalogOffer(row.link, install, onlyIfMissing = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (row.on && catalog == null) Pill(stringResource(R.string.ext_view_catalog)) {
                    loading = true
                    scope.launch {
                        val data = status?.repository ?: IncludedExtensions.check(row.link).repository
                        catalog = if (data == null) emptyList() else IncludedExtensions.catalog(data)
                        loading = false
                    }
                }
                if (row.on) Pill(stringResource(R.string.ext_test), onTest)
                Pill(stringResource(if (row.on) R.string.ext_turn_off else R.string.ext_turn_on), onToggle)
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) =
    Text("$label: $value", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
