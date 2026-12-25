// the sheet that picks how a widget looks: opened by the launcher for one it is placing or editing, or from Personalizar to place a new one

package com.mochyy.mochymusic.widget.estilo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.LightCardBorderKey
import com.mochyy.mochymusic.constants.LightWarmPaperKey
import com.mochyy.mochymusic.constants.PureBlackKey
import com.mochyy.mochymusic.di.WidgetEntryPoint
import com.mochyy.mochymusic.i18n.AppLanguage
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.Bone
import com.mochyy.mochymusic.ui.component.BonesHost
import com.mochyy.mochymusic.ui.screens.audiolab.LabSegmented
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.MochyTheme
import com.mochyy.mochymusic.ui.theme.rememberUseDarkTheme
import com.mochyy.mochymusic.utils.rememberPreference
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WidgetStyleActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrapActivityContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            .takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID }
        // leaving without saving places nothing
        if (id != null) setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        val size = id?.let { WidgetSize.of(AppWidgetManager.getInstance(this).getAppWidgetInfo(it)?.provider?.className) }
        if (id != null && size == null) {
            finish()
            return
        }
        val saved = id?.let { WidgetLooks.of(this, it) }
        setContent {
            val useDarkTheme = rememberUseDarkTheme()
            val warmPaper by rememberPreference(LightWarmPaperKey, defaultValue = true)
            val cardBorder by rememberPreference(LightCardBorderKey, defaultValue = true)
            val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
            MochyTheme(
                darkTheme = useDarkTheme,
                pureBlack = pureBlackEnabled && useDarkTheme,
                warmPaper = warmPaper,
                cardBorder = cardBorder,
            ) {
                WidgetStyleSheet(
                    only = size,
                    saved = saved,
                    onDone = { look -> if (id != null) save(id, look) else pin(look) },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun save(id: Int, look: WidgetLook) {
        WidgetLooks.save(this, id, look)
        val drawer = widgetDrawer(this)
        lifecycleScope.launch {
            // the launcher shows the widget as soon as this closes, so it is drawn first
            withContext(NonCancellable) { drawer.redraw(id) }
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        }
    }

    private fun pin(look: WidgetLook) {
        val manager = AppWidgetManager.getInstance(this)
        val receiver = look.style.size.receiver
        val asked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.isRequestPinAppWidgetSupported && runCatching {
            // the launcher fills in which widget it placed, so this one has to stay open to changes
            val open = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val placed = PendingIntent.getBroadcast(
                this,
                look.style.size.ordinal,
                Intent(this, receiver).setAction(WidgetLooks.ACTION_PINNED).putExtra(WidgetLooks.EXTRA_LOOK, look.encoded()),
                PendingIntent.FLAG_UPDATE_CURRENT or open,
            )
            manager.requestPinAppWidget(ComponentName(this, receiver), null, placed)
        }.getOrDefault(false)
        if (!asked) Toast.makeText(this, R.string.wst_pin_unsupported, Toast.LENGTH_LONG).show()
    }
}

private fun widgetDrawer(context: Context) =
    EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).widgetDrawer()

/** The last song heard, standing in for whatever will be playing. Null while it is being read. */
@Composable
fun rememberWidgetSample(): WidgetFrame? {
    val context = LocalContext.current
    val line = stringResource(R.string.wst_subtitle)
    val next = stringResource(R.string.wst_preview_hint)
    val frame by produceState<WidgetFrame?>(null) {
        value = widgetDrawer(context).sample()
    }
    return frame?.copy(isPlaying = true, lyric = line, nextLyric = next)
}

/** A style just as the home screen will show it, drawn by the same painter. */
@Composable
fun WidgetPreview(look: WidgetLook, frame: WidgetFrame?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val screen = LocalDensity.current.density
    val size = look.style.size
    val name = stringResource(look.style.label)
    BoxWithConstraints(
        modifier
            .aspectRatio(size.width / size.height)
            .semantics { contentDescription = name },
    ) {
        val wide = maxWidth
        val tall = maxHeight
        val density = maxWidth.value * screen / size.width
        val art by produceState<WidgetArt?>(null, look, frame, density) {
            if (frame != null) value = withContext(Dispatchers.Default) {
                WidgetPainter(context).paint(look, frame, size.width, size.height, density)
            }
        }
        val shown = art
        if (shown == null || frame == null) {
            BonesHost(Modifier.fillMaxSize()) { Bone(wide, tall, shape = RoundedCornerShape(18.dp)) }
        } else {
            Image(shown.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            shown.bar?.let { bar ->
                Canvas(Modifier.fillMaxSize()) {
                    drawRoundRect(
                        Color(shown.barColor),
                        Offset(bar.left, bar.top),
                        Size(bar.width() * frame.level / 10_000f, bar.height()),
                        CornerRadius(bar.height() / 2f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WidgetStyleSheet(
    only: WidgetSize?,
    saved: WidgetLook?,
    onDone: (WidgetLook) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = AppThemeState.palette
    val frame = rememberWidgetSample()
    var sizeName by rememberSaveable { mutableStateOf((only ?: WidgetSize.LARGE).name) }
    val size = WidgetSize.valueOf(sizeName)
    var picked by rememberSaveable { mutableStateOf((saved ?: size.styles.first().look).encoded()) }
    val look = WidgetLook.decode(picked) ?: size.styles.first().look
    var detail by rememberSaveable { mutableStateOf(saved != null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.menuSurface,
        contentColor = palette.primary,
    ) {
        BackHandler(enabled = detail) { detail = false }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            if (detail) {
                Detail(look, frame, placing = only == null, onBack = { detail = false }, onChange = { picked = it.encoded() }) { onDone(look) }
            } else {
                Styles(
                    size = size,
                    showSizes = only == null,
                    selected = look,
                    frame = frame,
                    onSize = {
                        sizeName = it.name
                        picked = it.styles.first().look.encoded()
                    },
                    onPick = { if (it != look.style) picked = it.look.encoded() },
                    onContinue = { detail = true },
                )
            }
        }
    }
}

@Composable
private fun Styles(
    size: WidgetSize,
    showSizes: Boolean,
    selected: WidgetLook,
    frame: WidgetFrame?,
    onSize: (WidgetSize) -> Unit,
    onPick: (WidgetStyle) -> Unit,
    onContinue: () -> Unit,
) {
    val palette = AppThemeState.palette
    Text(stringResource(R.string.wst_title), color = palette.primary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    Text(stringResource(R.string.wst_subtitle), color = palette.secondary, fontSize = 14.sp)
    Spacer(Modifier.height(16.dp))
    if (showSizes) {
        LabSegmented(
            options = WidgetSize.entries.map { stringResource(it.label) },
            selectedIndex = size.ordinal,
            onSelect = { onSize(WidgetSize.entries[it]) },
        )
        Spacer(Modifier.height(16.dp))
    }
    val columns = if (size == WidgetSize.BAR) 1 else 2
    size.styles.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { style ->
                val on = style == selected.style
                val shape = RoundedCornerShape(22.dp)
                Column(
                    Modifier
                        .weight(1f)
                        .clip(shape)
                        .clickable(role = Role.RadioButton) { onPick(style) }
                        .border(BorderStroke(2.dp, if (on) palette.primary else Color.Transparent), shape)
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WidgetPreview(if (on) selected else style.look, frame, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(style.label),
                        color = if (on) palette.primary else palette.secondary,
                        fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(10.dp))
    }
    Spacer(Modifier.height(6.dp))
    WideButton(stringResource(R.string.wst_continue), onClick = onContinue)
}

@Composable
private fun Detail(
    look: WidgetLook,
    frame: WidgetFrame?,
    placing: Boolean,
    onBack: () -> Unit,
    onChange: (WidgetLook) -> Unit,
    onDone: () -> Unit,
) {
    val palette = AppThemeState.palette
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.wst_back), Modifier.size(24.dp), tint = palette.primary)
        }
        Column(Modifier.padding(start = 8.dp)) {
            Text(stringResource(look.style.label), color = palette.primary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.wst_preview_hint), color = palette.secondary, fontSize = 13.sp)
        }
    }
    Spacer(Modifier.height(16.dp))
    // something behind it, as a wallpaper would be, so a see-through background can be told apart
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Color(frame?.accent ?: 0xFF3A3A3D.toInt())),
        contentAlignment = Alignment.Center,
    ) {
        frame?.backdrop?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        WidgetPreview(
            look,
            frame,
            Modifier
                .padding(18.dp)
                .fillMaxWidth(if (look.style.size == WidgetSize.SQUARE) 0.56f else 1f),
        )
    }
    if (look.style.hasBackdrop) {
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.wst_background), color = palette.primary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            WidgetBackdrop.entries.forEach { choice ->
                val on = choice == look.backdrop
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.RadioButton) { onChange(look.copy(backdrop = choice)) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .border(2.dp, if (on) palette.primary else Color.Transparent, CircleShape)
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(
                                when (choice) {
                                    WidgetBackdrop.COVER -> Color(frame?.accent ?: 0xFF3A3A3D.toInt())
                                    WidgetBackdrop.LIGHT -> Color.White
                                    WidgetBackdrop.DARK -> Color(0xFF141416)
                                    WidgetBackdrop.CLEAR -> palette.pillTrack
                                },
                            )
                            .border(1.dp, palette.divider, CircleShape),
                    ) {
                        if (choice == WidgetBackdrop.COVER) {
                            frame?.cover?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(choice.label),
                        color = if (on) palette.primary else palette.secondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    if (look.style.hasLike) Toggle(stringResource(R.string.wst_like_button), look.like) { onChange(look.copy(like = it)) }
    if (look.style.hasProgress) Toggle(stringResource(R.string.wst_progress_bar), look.progress) { onChange(look.copy(progress = it)) }
    Spacer(Modifier.height(14.dp))
    WideButton(stringResource(if (placing) R.string.wst_add else R.string.wst_save), icon = placing, onClick = onDone)
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Switch) { onChange(!on) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), color = AppThemeState.palette.primary, fontSize = 16.sp)
        AppSwitch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun WideButton(label: String, icon: Boolean = false, onClick: () -> Unit) {
    val palette = AppThemeState.palette
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(palette.pillActiveBg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon) {
            Icon(painterResource(R.drawable.add), null, Modifier.padding(end = 8.dp).size(20.dp), tint = palette.pillActiveText)
        }
        Text(label, color = palette.pillActiveText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** The section in Personalizar, the same in both faces. */
@Composable
fun WidgetsSection() {
    val context = LocalContext.current
    val frame = rememberWidgetSample()
    Column {
        listOf(WidgetStyle.LARGE_DISC, WidgetStyle.LARGE_LYRICS).forEach { style ->
            WidgetPreview(style.look, frame, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
        }
        Text(stringResource(R.string.wst_open_desc), color = AppThemeState.palette.secondary, fontSize = 14.sp)
        Spacer(Modifier.height(14.dp))
        WideButton(stringResource(R.string.wst_open)) {
            context.startActivity(Intent(context, WidgetStyleActivity::class.java))
        }
    }
}
