// DjModelsScreen.kt: the catalogue of 3D characters for the DJ: look, download, put on

package com.mochyy.mochymusic.ui.screens.dj

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.dj.DjModel
import com.mochyy.mochymusic.dj.DjModelError
import com.mochyy.mochymusic.dj.DjModels
import com.mochyy.mochymusic.podcast.PodcastSearchField
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioBackdrop
import com.mochyy.mochymusic.radio.RadioCard
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.RadioPill
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val InUse = Color(0xFFFF8A5B)
private val OnInUse = Color(0xFF25100A)

private const val GroupAll = "todos"
private const val GroupMine = "mios"
private val Groups = listOf(GroupAll, GroupMine, "s1", "s2", "s3", "navidad", "halloween", "otros")

@Composable
private fun groupLabel(group: String): String = when (group) {
    GroupAll -> stringResource(R.string.dj_models_all)
    GroupMine -> stringResource(R.string.dj_models_mine)
    "s1" -> stringResource(R.string.dj_models_series, 1)
    "s2" -> stringResource(R.string.dj_models_series, 2)
    "s3" -> stringResource(R.string.dj_models_series, 3)
    "navidad" -> stringResource(R.string.dj_models_xmas)
    "halloween" -> stringResource(R.string.dj_models_halloween)
    else -> stringResource(R.string.dj_models_more)
}

/** the catalogue, empty while it is being read */
@Composable
internal fun rememberDjModels(): List<DjModel> {
    val context = LocalContext.current.applicationContext
    val models by produceState(emptyList<DjModel>()) {
        value = withContext(Dispatchers.IO) {
            DjModels.load(context)
            runCatching { DjModels.catalogue(context) }.getOrDefault(emptyList())
        }
    }
    return models
}

@Composable
fun DjModelsScreen(navController: NavController) {
    val context = LocalContext.current
    val sheets = LocalZoomOutOverlayState.current
    val scope = rememberCoroutineScope()
    val models = rememberDjModels()
    val state by DjModels.state.collectAsState()
    var group by rememberSaveable { mutableStateOf(GroupAll) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // what was picked here: the booth opens again as soon as that one is on
    var waiting by remember { mutableStateOf<String?>(null) }

    fun openBooth() {
        waiting = null
        if (!navController.popBackStack("dj", false)) navController.navigate("dj")
    }

    fun use(id: String) {
        DjModels.use(context, id)
        openBooth()
    }

    fun get(model: DjModel) {
        waiting = model.id
        DjModels.download(context, model)
    }

    LaunchedEffect(state.active, state.error) {
        if (state.error != null) waiting = null else if (waiting != null && waiting == state.active) openBooth()
    }
    LaunchedEffect(Unit) { DjModels.clearError() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            if (withContext(Dispatchers.IO) { DjModels.importMine(context, uri) }) openBooth()
        }
    }

    val mineName = stringResource(R.string.dj_models_own_name)
    val shown = remember(models, group, query, state.downloaded, state.active) {
        val words = query.trim()
        models.filter { model ->
            when (group) {
                GroupAll -> true
                GroupMine -> model.id == DjModels.Skull || model.id in state.downloaded
                else -> model.group == group
            } && (words.isEmpty() || model.name.contains(words, ignoreCase = true) || model.author.contains(words, ignoreCase = true))
        }
    }
    val ownFile = group == GroupMine && query.isBlank() && DjModels.Mine in state.downloaded
    val gridState = rememberLazyGridState()
    LaunchedEffect(group, query) { gridState.scrollToItem(0) }
    BackHandler(searching) {
        searching = false
        query = ""
    }

    val glow = models.firstOrNull { it.id == state.active } ?: models.firstOrNull()
    RadioBackdrop(station = null, modifier = Modifier.fillMaxSize(), artwork = glow?.photo, title = glow?.name) {
        val colors = LocalRadioColors.current
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RadioIconButton(R.drawable.arrow_back, R.string.lab_back) {
                    if (searching) {
                        searching = false
                        query = ""
                    } else navController.navigateUp()
                }
                if (searching) {
                    Box(Modifier.weight(1f)) { PodcastSearchField(query, { query = it.take(60) }, stringResource(R.string.dj_models_search)) }
                } else {
                    Text(
                        stringResource(R.string.dj_models),
                        fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = colors.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    RadioIconButton(R.drawable.search_outline, R.string.dj_models_search) { searching = true }
                }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
            ) {
                items(Groups.filter { g -> g == GroupAll || g == GroupMine || models.any { it.group == g } }, key = { it }) { g ->
                    RadioPill(groupLabel(g), selected = group == g) { group = g }
                }
            }
            state.error?.let { error ->
                RadioCard(Modifier.padding(horizontal = 20.dp).padding(bottom = 12.dp).fillMaxWidth(), RoundedCornerShape(18.dp)) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(errorText(error), color = colors.text, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                        RadioIconButton(R.drawable.close, R.string.close) { DjModels.clearError() }
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                state = gridState,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = com.mochyy.mochymusic.ui.component.barsBottomPadding() + 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(shown, key = { it.id }, contentType = { "model" }) { model ->
                    ModelCard(
                        name = model.name, author = model.author, photo = model.photo,
                        active = state.active == model.id,
                        ready = model.id == DjModels.Skull || model.id in state.downloaded,
                        progress = state.progress[model.id],
                        onOpen = { sheets.showDjModelSheet(model, ::get, ::use) },
                        onGet = { get(model) },
                        onUse = { use(model.id) },
                        onCancel = { DjModels.cancel(model.id) },
                    )
                }
                if (ownFile) item(key = DjModels.Mine) {
                    ModelCard(
                        name = mineName, author = "VRM", photo = null,
                        active = state.active == DjModels.Mine, ready = true, progress = null,
                        onOpen = { use(DjModels.Mine) }, onGet = {}, onUse = { use(DjModels.Mine) }, onCancel = {},
                    )
                }
                if (group == GroupMine && query.isBlank()) item(key = "add", span = { GridItemSpan(maxLineSpan) }) {
                    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(26.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable(role = Role.Button) { picker.launch(arrayOf("*/*")) }
                                .heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(painterResource(R.drawable.add), null, Modifier.size(22.dp), tint = colors.text)
                            Text(stringResource(R.string.dj_models_own), color = colors.text, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
                if (shown.isEmpty() && models.isNotEmpty() && query.isNotBlank()) item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.dj_models_none), color = colors.secondary, fontSize = 14.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun errorText(error: DjModelError): String = stringResource(
    when (error) {
        DjModelError.NETWORK -> R.string.dj_models_failed
        DjModelError.SPACE -> R.string.dj_models_space
        DjModelError.BROKEN -> R.string.dj_models_bad
    },
)

@Composable
private fun ModelCard(
    name: String,
    author: String,
    photo: String?,
    active: Boolean,
    ready: Boolean,
    progress: Float?,
    onOpen: () -> Unit,
    onGet: () -> Unit,
    onUse: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalRadioColors.current
    RadioCard(Modifier.fillMaxWidth(), RoundedCornerShape(26.dp)) {
        Column(Modifier.clickable(role = Role.Button, onClick = onOpen)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1.07f).background(Color(0xFF101014)), contentAlignment = Alignment.Center) {
                if (photo != null) AsyncImage(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(painterResource(R.drawable.person), null, Modifier.size(56.dp), tint = Color.White.copy(alpha = 0.7f))
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = colors.text, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(author, color = colors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                when {
                    active -> Text(
                        stringResource(R.string.dj_models_in_use), color = OnInUse, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
                        modifier = Modifier.clip(CircleShape).background(InUse).padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    progress != null -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        if (progress >= 0f) SkeletonMark(modifier = Modifier.size(32.dp), color = InUse, progress = { progress })
                        else SkeletonMark(modifier = Modifier.size(32.dp), color = InUse)
                        RadioIconButton(R.drawable.close, R.string.cancel, Modifier.padding(6.dp), tint = colors.text, onClick = onCancel)
                    }
                    ready -> RadioPill(stringResource(R.string.dj_models_use), onClick = onUse)
                    else -> {
                        val cd = stringResource(R.string.dj_models_get) + ": " + name
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(colors.pill).clickable(role = Role.Button, onClick = onGet)
                                .semantics { contentDescription = cd },
                            contentAlignment = Alignment.Center,
                        ) { Icon(painterResource(R.drawable.download), null, Modifier.size(20.dp), tint = colors.text) }
                    }
                }
            }
        }
    }
}

private fun PopupSheetState.showDjModelSheet(model: DjModel, onGet: (DjModel) -> Unit, onUse: (String) -> Unit) {
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle {
        val context = LocalContext.current
        val links = LocalUriHandler.current
        val state by DjModels.state.collectAsState()
        val progress = state.progress[model.id]
        val active = state.active == model.id
        val ready = model.id == DjModels.Skull || model.id in state.downloaded
        // it was put on while this was open: the booth is on its way
        val before = remember { state.active }
        LaunchedEffect(active) { if (active && before != model.id) sheet?.dismiss() }

        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            AsyncImage(
                model.photo, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(1.17f).clip(RoundedCornerShape(26.dp)).background(Color(0xFF101014)),
            )
            Text(
                model.name, color = LabColors.Primary, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp).semantics { heading() },
            )
            Text(stringResource(R.string.dj_models_by, model.author), color = LabColors.Secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            Text(
                listOfNotNull(stringResource(R.string.dj_models_license, model.license), sizeText(model.bytes)).joinToString(" · "),
                color = LabColors.Secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp),
            )
            state.error?.let { Text(errorText(it), color = InUse, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(16.dp))
            SheetFillButton(
                text = when {
                    progress != null && progress >= 0f -> stringResource(R.string.dj_models_getting, (progress * 100).toInt())
                    progress != null -> stringResource(R.string.dj_models_getting_some)
                    active -> stringResource(R.string.dj_models_in_use)
                    ready -> stringResource(R.string.dj_models_use)
                    else -> stringResource(R.string.dj_models_get)
                },
                progress = progress,
                enabled = progress == null && !active,
            ) {
                if (ready) {
                    sheet?.dismiss()
                    onUse(model.id)
                } else onGet(model)
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                SheetLink(R.drawable.link, stringResource(R.string.dj_models_original)) { runCatching { links.openUri(model.page) } }
                if (progress != null) SheetLink(R.drawable.close, stringResource(R.string.cancel)) { DjModels.cancel(model.id) }
                else if (ready && !active && model.id != DjModels.Skull) SheetLink(R.drawable.delete, stringResource(R.string.dj_models_delete)) { DjModels.delete(context, model.id) }
            }
        }
    }
}

/** the one button; while it downloads it fills up from the left */
@Composable
private fun SheetFillButton(text: String, progress: Float?, enabled: Boolean, onClick: () -> Unit) {
    val palette = AppThemeState.palette
    Box(
        Modifier.fillMaxWidth().height(54.dp).clip(CircleShape)
            .background(if (enabled) palette.pillActiveBg else LabColors.Chip)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (progress != null) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(InUse))
        Text(
            text, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1,
            color = if (enabled) palette.pillActiveText else LabColors.Primary,
        )
    }
}

@Composable
private fun SheetLink(icon: Int, text: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = LabColors.Secondary)
        Text(text, color = LabColors.Secondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun sizeText(bytes: Long): String? =
    if (bytes <= 0) null else String.format(Locale.getDefault(), "%.1f MB", bytes / 1_000_000.0)
