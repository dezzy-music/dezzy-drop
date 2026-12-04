// ConnectLinkScreen.kt: linking a new device (computer or phone) to Dezzy Connect. Nothing is ever linked without a tap on Link.

package com.mochyy.mochymusic.ui.screens.connect

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DeviceForm
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.link.DesktopLink
import com.mochyy.mochymusic.ui.screens.listentogether.LtGlass
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Step { Choose, Confirm, Type, ShowMine, Lose, Done }

/** what the person typed or pasted, cleaned: a whole link or code is read as one, anything else is letters and digits */
private fun cleanCode(raw: String): String {
    if (raw.length > 8 || "://" in raw) DesktopLink.parseCode(raw)?.let { return it }
    return raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(8)
}

@Composable
fun ConnectLinkScreen(navController: NavController, entry: NavBackStackEntry) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val handle = entry.savedStateHandle
    val link by DesktopLink.state.collectAsStateWithLifecycle()
    val pending by DesktopLink.pendingCode.collectAsStateWithLifecycle()
    val devices by DezzyConnect.devices.collectAsStateWithLifecycle()
    val scanned by handle.getStateFlow<String?>(ConnectRoutes.ScannedKey, null).collectAsStateWithLifecycle()
    val typeRequest by handle.getStateFlow(ConnectRoutes.TypeKey, false).collectAsStateWithLifecycle()
    val cover = rememberSelfCover()

    var step by rememberSaveable { mutableStateOf(Step.Choose) }
    var code by rememberSaveable { mutableStateOf("") }
    var phonePath by rememberSaveable { mutableStateOf(false) }
    var before by remember { mutableStateOf<Set<String>>(emptySet()) }
    var doneName by rememberSaveable { mutableStateOf<String?>(null) }

    // the new device answers on the wi-fi after the link, so the radar stays open here
    HoldRadarOpen()

    // leaving drops any code being shown and any finished result
    DisposableEffect(Unit) {
        onDispose {
            DesktopLink.cancel()
            DesktopLink.reset()
        }
    }

    fun reset() {
        DesktopLink.cancel()
        DesktopLink.reset()
    }

    // a link opened from outside (dezzy://link?c=) or a code the scanner read: shown for confirmation, never sent
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        DesktopLink.consumePendingCode()
        reset()
        code = p
        phonePath = false
        step = Step.Confirm
    }
    LaunchedEffect(scanned) {
        val s = scanned ?: return@LaunchedEffect
        handle[ConnectRoutes.ScannedKey] = null
        val c = DesktopLink.parseCode(s) ?: return@LaunchedEffect
        reset()
        code = c
        phonePath = false
        step = Step.Confirm
    }
    LaunchedEffect(typeRequest) {
        if (!typeRequest) return@LaunchedEffect
        handle[ConnectRoutes.TypeKey] = false
        reset()
        step = Step.Type
    }
    LaunchedEffect(link) {
        val done = link as? DesktopLink.LinkState.Done ?: return@LaunchedEffect
        if (step == Step.Confirm || step == Step.Type || step == Step.ShowMine) {
            doneName = done.device
            step = Step.Done
        }
    }

    val leave = { navController.navigateUp(); Unit }
    val goBack: () -> Unit = {
        when (step) {
            Step.Choose, Step.Done -> leave()
            else -> {
                reset()
                step = Step.Choose
            }
        }
    }
    BackHandler(enabled = step != Step.Choose && step != Step.Done) { goBack() }

    fun send() {
        val c = DesktopLink.parseCode(code) ?: return
        before = devices.mapTo(HashSet()) { it.id }
        scope.launch { DesktopLink.send(context, c) }
    }

    fun showMine() {
        phonePath = true
        before = emptySet()
        DesktopLink.receive(context)
        step = Step.ShowMine
    }

    val failure = (link as? DesktopLink.LinkState.Failed)?.message
    val connecting = link is DesktopLink.LinkState.Connecting

    when (step) {
        Step.Choose -> ChooseStep(
            cover = cover,
            onClose = leave,
            onComputer = { phonePath = false; navController.navigate(ConnectRoutes.Scan) },
            onPhone = { phonePath = true; if (DezzyConnect.hasLinked(context)) step = Step.Lose else showMine() },
        )
        Step.Confirm -> ConfirmStep(
            code = code,
            cover = cover,
            failure = failure,
            connecting = connecting,
            onBack = goBack,
            onScanAgain = { reset(); navController.navigate(ConnectRoutes.Scan) },
            onLink = ::send,
        )
        Step.Type -> TypeStep(
            code = code,
            onCode = { code = cleanCode(it); if (failure != null) DesktopLink.reset() },
            failure = failure,
            connecting = connecting,
            onBack = goBack,
            onScan = { reset(); navController.navigate(ConnectRoutes.Scan) },
            onLink = ::send,
        )
        Step.ShowMine -> ShowMineStep(
            link = link,
            onBack = goBack,
            onType = { reset(); code = ""; step = Step.Type },
            onAgain = { showMine() },
        )
        Step.Lose -> LoseStep(
            devices = devices,
            onBack = goBack,
            onType = { code = ""; step = Step.Type },
            onContinue = { showMine() },
        )
        Step.Done -> {
            val found = devices.firstOrNull { it.id !in before }?.takeIf { before.isNotEmpty() || !phonePath }
            DoneStep(
                name = found?.name ?: doneName,
                form = found?.form ?: if (phonePath) DeviceForm.Phone else DeviceForm.Desktop,
                known = found != null,
                phonePath = phonePath,
                cover = connectCoverUrl(found?.now) ?: cover,
                onClose = leave,
                onRadar = {
                    if (!navController.popBackStack(ConnectRoutes.Radar, inclusive = false)) navController.navigate(ConnectRoutes.Radar)
                },
                onAnother = { reset(); doneName = null; step = Step.Choose },
            )
        }
    }
}

/* ---------------- shared page and pieces ---------------- */

@Composable
private fun Page(
    background: @Composable () -> Unit,
    start: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    end: (@Composable () -> Unit)? = null,
    center: (@Composable () -> Unit)? = null,
    actions: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        background()
        Column(Modifier.fillMaxSize().imePadding()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = ltTopInset() + 72.dp),
                content = content,
            )
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = ltBottomInset() + 22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
        ConnectTopBar(start = start, center = center, end = end)
    }
}

private fun gradient(vararg c: Long) = Brush.verticalGradient(c.map { Color(it) })

@Composable
private fun Backdrop(brush: Brush) {
    Box(Modifier.fillMaxSize().background(brush))
}

/** the eight boxes of a code; [cursor] is the one being typed */
@Composable
private fun CodeCells(text: String, cursor: Int? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(8) { i ->
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(0.78f)
                    .clip(shape)
                    .background(if (i < text.length) LtGlass else Color.White.copy(alpha = 0.07f))
                    .then(if (i == cursor) Modifier.border(2.dp, Color.White, shape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                ConnectText(text.getOrNull(i)?.toString().orEmpty(), size = 22.sp, weight = FontWeight.ExtraBold, align = TextAlign.Center)
            }
        }
    }
}

/** the QR of a link code, drawn module by module (decoration for the "is this your computer" check) */
@Composable
private fun QrPicture(text: String, modifier: Modifier = Modifier) {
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

@Composable
private fun ErrorLine(message: String?) {
    if (message != null) {
        ConnectText(message, size = 14.sp, color = Color(0xFFFFB4A8), lineHeight = 19.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

/* ---------------- 1. what to link ---------------- */

@Composable
private fun ChooseStep(cover: String?, onClose: () -> Unit, onComputer: () -> Unit, onPhone: () -> Unit) {
    Page(
        background = { ConnectBackdrop(cover, vignette = 0.7f) },
        start = { ConnectBack(onClose, close = true) },
        content = {
            ConnectTitle(stringResource(R.string.connect_choose_title))
            Spacer(Modifier.height(22.dp))
            ChooseCard(
                title = stringResource(R.string.connect_card_computer),
                sub = stringResource(R.string.connect_card_computer_sub),
                brush = Brush.linearGradient(listOf(Color(0xFFFFC2A3), Color(0xFFE2673F))),
                ink = Color(0xFF2B0D04),
                onClick = onComputer,
            ) {
                ConnectDeviceArt(DeviceForm.Desktop, cover, 110.dp)
                ConnectDeviceArt(DeviceForm.Laptop, null, 96.dp)
            }
            Spacer(Modifier.height(12.dp))
            ChooseCard(
                title = stringResource(R.string.connect_card_phone),
                sub = stringResource(R.string.connect_card_phone_sub),
                brush = Brush.linearGradient(listOf(Color(0xFF6A3350), Color(0xFF2B1428))),
                ink = Color.White,
                onClick = onPhone,
            ) {
                ConnectDeviceArt(DeviceForm.Phone, cover, 58.dp, modifier = Modifier.graphicsLayer { rotationZ = -9f })
                ConnectDeviceArt(DeviceForm.Phone, null, 58.dp, modifier = Modifier.graphicsLayer { rotationZ = 8f })
            }
            Spacer(Modifier.height(16.dp))
        },
    )
}

@Composable
private fun ChooseCard(
    title: String,
    sub: String,
    brush: Brush,
    ink: Color,
    onClick: () -> Unit,
    art: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 240.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(brush)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(22.dp),
    ) {
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) { art() }
        Spacer(Modifier.height(12.dp))
        ConnectText(title, size = 32.sp, weight = FontWeight.ExtraBold, color = ink, lineHeight = 36.sp)
        ConnectText(sub, size = 15.sp, color = ink.copy(alpha = 0.85f), lineHeight = 20.sp)
    }
}

/* ---------------- 3. code read: confirm ---------------- */

@Composable
private fun ConfirmStep(
    code: String,
    cover: String?,
    failure: String?,
    connecting: Boolean,
    onBack: () -> Unit,
    onScanAgain: () -> Unit,
    onLink: () -> Unit,
) {
    Page(
        background = { ConnectBackdrop(cover, vignette = 0.8f) },
        start = { ConnectBack(onBack) },
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConnectButton(stringResource(R.string.connect_scan_again), onScanAgain, Modifier.weight(1f), enabled = !connecting)
                ConnectButton(
                    stringResource(if (connecting) R.string.connect_linking else R.string.connect_link),
                    onLink, Modifier.weight(1f), filled = true, enabled = !connecting,
                )
            }
        },
        content = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box {
                    ConnectDeviceArt(
                        DeviceForm.Laptop, null, 250.dp, lit = true,
                        screen = {
                            Box(Modifier.matchParentSize().background(Color(0xFFFFE9DF)).padding(10.dp)) {
                                QrPicture("dezzy://link?c=$code", Modifier.matchParentSize())
                            }
                        },
                    )
                    Box(
                        Modifier.align(Alignment.BottomEnd).offset(x = 8.dp, y = 6.dp).size(54.dp).clip(CircleShape).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Check, null, tint = Color.Black, modifier = Modifier.size(30.dp)) }
                }
            }
            Spacer(Modifier.height(18.dp))
            ConnectTitle(stringResource(R.string.connect_confirm_title), stringResource(R.string.connect_confirm_body))
            Spacer(Modifier.height(18.dp))
            CodeCells(code, modifier = Modifier.semantics { contentDescription = code.toList().joinToString(" ") })
            ConnectText(stringResource(R.string.connect_key_note), size = 13.sp, color = Color.White.copy(alpha = 0.75f), lineHeight = 18.sp, modifier = Modifier.padding(top = 14.dp))
            ConnectText(stringResource(R.string.connect_other_dezzy_note), size = 13.sp, color = Color.White.copy(alpha = 0.75f), lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
            ErrorLine(failure)
        },
    )
}

/* ---------------- 4. write the code ---------------- */

@Composable
private fun TypeStep(
    code: String,
    onCode: (String) -> Unit,
    failure: String?,
    connecting: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onLink: () -> Unit,
) {
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    val valid = DesktopLink.parseCode(code) != null
    val label = stringResource(R.string.connect_code_field)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Page(
        background = {
            Backdrop(gradient(0xFF4A1A3A, 0xFF2A1026, 0xFF120810))
        },
        start = { ConnectBack(onBack) },
        end = {
            Row(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(LtGlass)
                    .clickable(role = Role.Button, onClick = onScan)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.QrCodeScanner, null, tint = Color.White, modifier = Modifier.size(20.dp))
                ConnectText(stringResource(R.string.connect_scan), size = 15.sp, weight = FontWeight.SemiBold)
            }
        },
        content = {
            ConnectTitle(stringResource(R.string.connect_type_title), stringResource(R.string.connect_type_body))
            Spacer(Modifier.height(22.dp))
            Box {
                CodeCells(code, cursor = if (code.length < 8) code.length else null)
                // one real field behind the boxes: the system keyboard, paste and accessibility all work on it
                BasicTextField(
                    value = code,
                    onValueChange = onCode,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (valid && !connecting) onLink() }),
                    modifier = Modifier.matchParentSize().alpha(0f).focusRequester(focus).semantics { contentDescription = label },
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConnectButton(
                    stringResource(R.string.connect_paste),
                    {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                        if (text != null) onCode(text)
                    },
                    Modifier.weight(1f), icon = Icons.Rounded.ContentPaste,
                )
                ConnectButton(
                    stringResource(if (connecting) R.string.connect_linking else R.string.connect_link),
                    onLink, Modifier.weight(1f), filled = true, enabled = valid && !connecting,
                )
            }
            ConnectText(stringResource(R.string.connect_key_note), size = 13.sp, color = Color.White.copy(alpha = 0.75f), lineHeight = 18.sp, modifier = Modifier.padding(top = 16.dp))
            ConnectText(stringResource(R.string.connect_other_dezzy_note), size = 13.sp, color = Color.White.copy(alpha = 0.75f), lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
            ErrorLine(failure)
        },
    )
}

/* ---------------- 6. show my code (phone with phone) ---------------- */

@Composable
private fun ShowMineStep(link: DesktopLink.LinkState, onBack: () -> Unit, onType: () -> Unit, onAgain: () -> Unit) {
    val context = LocalContext.current
    // nobody can capture the screen while the code is on it, and a screen that was already protected stays so
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val already = window != null && (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (!already) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (!already) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val waiting = link as? DesktopLink.LinkState.Waiting
    val left by produceState(0L, waiting?.expiresAt) {
        while (waiting != null) {
            value = (waiting.expiresAt - System.currentTimeMillis()).coerceAtLeast(0)
            delay(1_000)
        }
    }
    Page(
        background = { Backdrop(gradient(0xFF0F2C36, 0xFF0A1B22, 0xFF050D11)) },
        start = { ConnectBack(onBack) },
        end = {
            if (waiting != null) {
                val secs = (left / 1000).toInt()
                Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(LtGlass).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    ConnectText("%d:%02d".format(secs / 60, secs % 60), size = 15.sp, weight = FontWeight.SemiBold)
                }
            }
        },
        actions = {
            // Idle: Android rebuilt the screen and the code that was on it is gone
            val noCode = link is DesktopLink.LinkState.Failed || link is DesktopLink.LinkState.Idle
            if (noCode) ConnectButton(stringResource(R.string.connect_new_code), onAgain, Modifier.fillMaxWidth(), filled = true)
            ConnectButton(stringResource(R.string.connect_write_theirs), onType, Modifier.fillMaxWidth())
        },
        content = {
            val shown = waiting?.code?.split('-').orEmpty()
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ConnectDeviceArt(
                    DeviceForm.Phone, null, 180.dp, lit = true,
                    screen = {
                        Column(Modifier.matchParentSize().background(Color(0xFFFFE9DF)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            // the code, big, as plain text: no QR here
                            for (line in shown) ConnectText(line, size = 44.sp, weight = FontWeight.ExtraBold, color = Color(0xFF2B0D04), lineHeight = 50.sp, maxLines = 1)
                        }
                    },
                )
            }
            Spacer(Modifier.height(20.dp))
            ConnectTitle(
                stringResource(if (link is DesktopLink.LinkState.Connecting) R.string.connect_linking else R.string.connect_mine_title),
                stringResource(R.string.connect_mine_body),
                size = 42,
            )
            ErrorLine((link as? DesktopLink.LinkState.Failed)?.message)
        },
    )
}

/* ---------------- 7. before changing: what would be lost ---------------- */

@Composable
private fun LoseStep(devices: List<DezzyConnect.Device>, onBack: () -> Unit, onType: () -> Unit, onContinue: () -> Unit) {
    Page(
        background = { Backdrop(gradient(0xFF123222, 0xFF0A1A12, 0xFF000000)) },
        start = { ConnectBack(onBack) },
        actions = {
            ConnectButton(stringResource(R.string.connect_write_theirs), onType, Modifier.fillMaxWidth(), filled = true)
            ConnectButton(stringResource(R.string.connect_lose_continue), onContinue, Modifier.fillMaxWidth())
        },
        content = {
            // the ones that would be lost, as the real objects with their real names
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom) {
                devices.forEach { d ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 150.dp)) {
                        ConnectDeviceArt(d.form, connectCoverUrl(d.now), if (d.form == DeviceForm.Phone) 50.dp else 110.dp, dimmed = true)
                        Spacer(Modifier.height(6.dp))
                        ConnectText(d.name, size = 14.sp, weight = FontWeight.SemiBold, maxLines = 2, align = TextAlign.Center, lineHeight = 18.sp)
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            ConnectTitle(
                if (devices.isNotEmpty()) pluralStringResource(R.plurals.connect_lose_title, devices.size, devices.size) else stringResource(R.string.connect_lose_title_generic),
                stringResource(R.string.connect_lose_body),
                size = 38,
            )
        },
    )
}

/* ---------------- 5. done ---------------- */

@Composable
private fun DoneStep(
    name: String?,
    form: DeviceForm,
    known: Boolean,
    phonePath: Boolean,
    cover: String?,
    onClose: () -> Unit,
    onRadar: () -> Unit,
    onAnother: () -> Unit,
) {
    Page(
        background = { ConnectBackdrop(cover, vignette = 0.8f) },
        start = { ConnectBack(onClose, close = true) },
        actions = {
            ConnectButton(stringResource(R.string.connect_see_radar), onRadar, Modifier.fillMaxWidth(), filled = true)
            ConnectButton(stringResource(if (phonePath) R.string.connect_link_another_phone else R.string.connect_link_another_computer), onAnother, Modifier.fillMaxWidth())
        },
        content = {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val ratio = deviceArtRatio(form)
                ConnectDeviceArt(form, cover, minOf(maxWidth * 0.74f, 250.dp / ratio), lit = true)
            }
            Spacer(Modifier.height(20.dp))
            // the real name and type arrive when it answers on the wi-fi; until then it only says it is linked
            val title = name ?: stringResource(if (phonePath) R.string.connect_done_phone else R.string.connect_done_computer)
            val sub = if (known) stringResource(R.string.connect_linked_as, deviceTypeName(form)) else if (name != null) null else stringResource(R.string.connect_done_waiting)
            ConnectTitle(title, sub, size = 56)
        },
    )
}
