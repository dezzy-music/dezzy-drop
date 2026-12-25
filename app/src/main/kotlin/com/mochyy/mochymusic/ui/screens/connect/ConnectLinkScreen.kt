// ConnectLinkScreen.kt: linking a new device (computer or phone) to Dezzy Connect. Nothing is ever linked without a tap on Link.

package com.mochyy.mochymusic.ui.screens.connect

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DeviceForm
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.link.DesktopLink
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.screens.devices.Card
import com.mochyy.mochymusic.ui.screens.devices.CardShape
import com.mochyy.mochymusic.ui.screens.devices.CodeWithBars
import com.mochyy.mochymusic.ui.screens.devices.DeviceDanger
import com.mochyy.mochymusic.ui.screens.devices.DeviceDimBg
import com.mochyy.mochymusic.ui.screens.devices.DevicePrimary
import com.mochyy.mochymusic.ui.screens.devices.GroupLabel
import com.mochyy.mochymusic.ui.screens.devices.LinkPicture
import com.mochyy.mochymusic.ui.screens.devices.DetectedRow
import com.mochyy.mochymusic.ui.screens.devices.PairAttempt
import com.mochyy.mochymusic.ui.screens.devices.PairUi
import com.mochyy.mochymusic.ui.screens.devices.PairingCodeBlock
import com.mochyy.mochymusic.ui.screens.devices.isProblem
import com.mochyy.mochymusic.ui.screens.devices.note
import com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink
import com.mochyy.mochymusic.ui.screens.devices.showPairCode
import com.mochyy.mochymusic.link.LinkIdentity
import com.mochyy.mochymusic.link.LinkWire
import com.mochyy.mochymusic.link.discoverPeers
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.component.SkeletonRows
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.screens.devices.Muted
import com.mochyy.mochymusic.ui.screens.devices.PillButton
import com.mochyy.mochymusic.ui.screens.devices.SheetButton
import com.mochyy.mochymusic.ui.screens.devices.SheetTitle
import com.mochyy.mochymusic.ui.screens.devices.ToggleRow
import com.mochyy.mochymusic.ui.screens.listentogether.LtIconButton
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Step { Choose, Confirm, Consent, Type, ShowMine, Lose, Done }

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
    var doneGot by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }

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
        when (val s = link) {
            is DesktopLink.LinkState.Consent -> {
                if (step == Step.Confirm || step == Step.Type) step = Step.Consent
            }
            is DesktopLink.LinkState.Done -> {
                if (step == Step.Confirm || step == Step.Consent || step == Step.Type || step == Step.ShowMine) {
                    doneName = s.device
                    doneGot = s.got
                    step = Step.Done
                }
            }
            else -> Unit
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
            onClose = leave,
            onCode = { reset(); code = it; phonePath = false; step = Step.Confirm },
            onComputer = { phonePath = false; navController.navigate(ConnectRoutes.Scan) },
            onPhone = { phonePath = true; if (DezzyConnect.hasLinked(context)) step = Step.Lose else showMine() },
        )
        Step.Confirm -> ConfirmStep(
            code = code,
            failure = failure,
            connecting = connecting,
            onBack = goBack,
            onScanAgain = { reset(); navController.navigate(ConnectRoutes.Scan) },
            onLink = ::send,
        )
        Step.Consent -> {
            val consent = link as? DesktopLink.LinkState.Consent
            if (consent != null) {
                ConsentStep(
                    consent = consent,
                    onBack = goBack,
                    onSend = { opts -> DesktopLink.confirmConsent(opts) },
                )
            } else {
                ConfirmStep(
                    code = code,
                    failure = failure,
                    connecting = connecting,
                    onBack = goBack,
                    onScanAgain = { reset(); navController.navigate(ConnectRoutes.Scan) },
                    onLink = ::send,
                )
            }
        }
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
                got = doneGot,
                form = found?.form ?: if (phonePath) DeviceForm.Phone else DeviceForm.Desktop,
                known = found != null,
                phonePath = phonePath,
                cover = connectCoverUrl(found?.now) ?: cover,
                onClose = leave,
                onRadar = {
                    if (!navController.popBackStack(ConnectRoutes.Radar, inclusive = false)) navController.navigate(ConnectRoutes.Radar)
                },
                onAnother = { reset(); doneName = null; doneGot = emptyList(); step = Step.Choose },
            )
        }
    }
}

/* ---------------- shared page and pieces, in the look of the Devices sheets ---------------- */

@Composable
private fun Page(
    title: String,
    onBack: () -> Unit,
    close: Boolean = false,
    end: (@Composable () -> Unit)? = null,
    picture: @Composable () -> Unit = { LinkPicture(Modifier.fillMaxSize(), scale = 1.55f) },
    pictureHeight: Dp = 112.dp,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().background(AppThemeState.palette.page)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(top = ltTopInset() + 64.dp, bottom = 16.dp),
            ) {
                SheetTitle(title)
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.fillMaxWidth().height(pictureHeight).clip(CardShape).background(MenuRowSurface),
                    contentAlignment = Alignment.Center,
                ) { picture() }
                Spacer(Modifier.height(18.dp))
                content()
            }
            if (actions != null) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 8.dp, bottom = ltBottomInset() + 22.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = actions,
                )
            } else {
                Spacer(Modifier.height(ltBottomInset() + 8.dp))
            }
        }
        ConnectTopBar(
            // solid behind the buttons, so the page never shows through them when it scrolls
            modifier = Modifier.background(AppThemeState.palette.page),
            start = {
                LtIconButton(
                    icon = if (close) R.drawable.close else R.drawable.arrow_back,
                    description = stringResource(if (close) R.string.connect_close else R.string.connect_back),
                    onClick = onBack,
                    container = DeviceDimBg,
                    tint = DevicePrimary,
                )
            },
            end = end,
        )
    }
}

/** a card row: a round icon, what it is with a line under it, and something at the end */
@Composable
private fun LinkRow(icon: ImageVector, title: String, detail: String?, danger: Boolean = false, end: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(MenuRowSurface).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(DeviceDimBg), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = DevicePrimary, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f)) {
            ConnectText(title, size = 15.sp, weight = FontWeight.SemiBold, color = if (danger) DeviceDanger else DevicePrimary, lineHeight = 20.sp)
            if (detail != null) ConnectText(detail, size = 12.sp, weight = FontWeight.Normal, color = Muted, lineHeight = 16.sp)
        }
        end?.invoke()
    }
}

/** how the link is going: a skeleton while it looks for the other one, the reason when it failed */
@Composable
private fun LinkStatus(connecting: Boolean, failure: String?) {
    if (!connecting && failure == null) return
    Spacer(Modifier.height(20.dp))
    GroupLabel(stringResource(R.string.connect_status_label))
    if (connecting) {
        LinkRow(Icons.Rounded.Link, stringResource(R.string.connect_linking), stringResource(R.string.connect_linking_detail)) { SkeletonMark(Modifier.size(24.dp), color = DevicePrimary) }
    } else {
        LinkRow(Icons.Rounded.ErrorOutline, failure.orEmpty(), null, danger = true)
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    ConnectText(text, size = 12.sp, weight = FontWeight.Normal, color = Muted, lineHeight = 17.sp, modifier = modifier.padding(start = 2.dp, top = 8.dp))
}

/** what a link shares and what it cuts */
@Composable
private fun LinkNotes() {
    Spacer(Modifier.height(10.dp))
    Note(stringResource(R.string.connect_key_note))
    Note(stringResource(R.string.connect_other_dezzy_note))
}

/** a link code in big type over its strip, read out letter by letter */
@Composable
private fun LinkCode(code: String) {
    val plain = code.filter { it != '-' }
    Column(Modifier.clearAndSetSemantics { contentDescription = plain.toList().joinToString(" ") }) {
        CodeWithBars(text = if (plain.length > 4) plain.take(4) + " " + plain.drop(4) else plain, seed = plain, letterSpacing = 5.sp)
    }
}

/** the field a code is typed or pasted in; it takes the whole dezzy:// link too */
@Composable
private fun CodeField(code: String, onCode: (String) -> Unit, enabled: Boolean = true, onDone: () -> Unit = {}, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.connect_code_field)
    BasicTextField(
        value = code,
        onValueChange = { onCode(cleanCode(it)) },
        enabled = enabled,
        singleLine = true,
        textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = DevicePrimary, letterSpacing = 4.sp),
        cursorBrush = SolidColor(DevicePrimary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MenuRowSurface)
            .semantics { contentDescription = label }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        decorationBox = { inner ->
            if (code.isEmpty()) ConnectText(label, size = 17.sp, weight = FontWeight.SemiBold, color = Muted, maxLines = 1)
            inner()
        },
    )
}

/* ---------------- 1. what to link ---------------- */

@Composable
private fun ChooseStep(onClose: () -> Unit, onComputer: () -> Unit, onCode: (String) -> Unit, onPhone: () -> Unit) {
    val context = LocalContext.current
    val sheets = LocalZoomOutOverlayState.current
    val pairs = rememberDevicesLink()
    val mine by pairs.pairing.code.collectAsStateWithLifecycle()
    val paired by pairs.host.devices.collectAsStateWithLifecycle()
    // devices only show up here while their own "add device" is open, so the list is live
    val nearby by remember { discoverPeers(context, LinkWire.PairServiceType) }.collectAsState(initial = emptyList())
    val myId = remember { LinkIdentity.id(context) }
    val detected = nearby.filter { peer -> peer.id != myId && paired.none { it.id == peer.id } }
    val detectedNow by rememberUpdatedState(detected)
    val attempt = remember { PairAttempt(pairs.host) }
    var typed by rememberSaveable { mutableStateOf("") }

    // this phone can be found by the others exactly as long as this page is open
    DisposableEffect(Unit) {
        pairs.pairing.open()
        onDispose { pairs.pairing.close() }
    }
    LaunchedEffect(Unit) {
        pairs.pairing.paired.collect { TopToaster.show(context.getString(R.string.devices_paired_with, it.name), iconRes = R.drawable.cast_connected) }
    }
    LaunchedEffect(attempt.state) {
        (attempt.state as? PairUi.Done)?.let { TopToaster.show(context.getString(R.string.devices_paired_with, it.name), iconRes = R.drawable.cast_connected) }
    }
    // six digits are a device nearby; eight letters and digits are Dezzy on a computer or another phone,
    // so six digits wait a moment in case two more are coming
    LaunchedEffect(typed) {
        if (typed.length == 6 && typed.all(Char::isDigit)) {
            delay(800)
            attempt.pair(detectedNow, typed)
        }
    }

    Page(title = stringResource(R.string.devices_add_title), onBack = onClose, close = true) {
        GroupLabel(stringResource(R.string.devices_detected))
        detected.forEach { peer ->
            DetectedRow(peer) { sheets.showPairCode(pairs, peer) }
            Spacer(Modifier.height(8.dp))
        }
        if (detected.isEmpty()) {
            Box(Modifier.fillMaxWidth().clip(CardShape).background(MenuRowSurface).padding(vertical = 10.dp)) { SkeletonRows(count = 1, color = DevicePrimary) }
            Note(stringResource(R.string.devices_looking_detail))
        }

        Spacer(Modifier.height(20.dp))
        GroupLabel(stringResource(R.string.connect_code_field))
        // a whole code only opens the check screen: nothing is linked without a tap on Link
        CodeField(typed, onCode = { value ->
            typed = value
            DesktopLink.parseCode(value)?.let(onCode)
        })
        attempt.state.note?.let { note ->
            ConnectText(
                stringResource(note), size = 12.sp, lineHeight = 17.sp,
                color = if (attempt.state.isProblem) DeviceDanger else Muted,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }
        // for a wi-fi that hides devices from each other: the tv shows its address under the code
        ConnectText(
            stringResource(R.string.tv_pair_sheet_by_address), size = 13.sp, weight = FontWeight.SemiBold, color = Muted,
            modifier = Modifier
                .padding(top = 6.dp)
                .clip(CircleShape)
                .clickable { sheets.showPairCode(pairs, null) }
                .padding(horizontal = 4.dp, vertical = 12.dp),
        )

        Spacer(Modifier.height(12.dp))
        GroupLabel(stringResource(R.string.devices_hub_from_other))
        LinkRow(Icons.Rounded.QrCodeScanner, stringResource(R.string.connect_scan_their_code), stringResource(R.string.connect_scan_body)) {
            PillButton(stringResource(R.string.connect_scan), bright = true, onClick = onComputer)
        }
        Spacer(Modifier.height(8.dp))
        LinkRow(Icons.Rounded.Smartphone, stringResource(R.string.connect_show_my_code), stringResource(R.string.connect_card_phone_sub)) {
            PillButton(stringResource(R.string.connect_show), onClick = onPhone)
        }

        Spacer(Modifier.height(20.dp))
        GroupLabel(stringResource(R.string.devices_pairing_code))
        PairingCodeBlock(mine)
        Spacer(Modifier.height(10.dp))
        Note(stringResource(R.string.devices_hub_tv_note))
    }
}

/* ---------------- 3. code read: confirm ---------------- */

@Composable
private fun ConfirmStep(
    code: String,
    failure: String?,
    connecting: Boolean,
    onBack: () -> Unit,
    onScanAgain: () -> Unit,
    onLink: () -> Unit,
) {
    Page(
        title = stringResource(R.string.connect_confirm_title),
        onBack = onBack,
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetButton(stringResource(R.string.connect_scan_again), Modifier.weight(1f), enabled = !connecting, onClick = onScanAgain)
                SheetButton(stringResource(R.string.connect_link), Modifier.weight(1f), bright = true, enabled = !connecting, onClick = onLink)
            }
        },
    ) {
        GroupLabel(stringResource(R.string.connect_code_field))
        LinkCode(code)
        Note(stringResource(R.string.connect_confirm_body))
        LinkStatus(connecting, failure)
        LinkNotes()
    }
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
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Page(
        title = stringResource(R.string.connect_type_title),
        onBack = onBack,
        end = { PillButton(stringResource(R.string.connect_scan), enabled = !connecting, onClick = onScan) },
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetButton(stringResource(R.string.connect_paste), Modifier.weight(1f), enabled = !connecting) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (text != null) onCode(text)
                }
                SheetButton(stringResource(R.string.connect_link), Modifier.weight(1f), bright = true, enabled = valid && !connecting, onClick = onLink)
            }
        },
    ) {
        GroupLabel(stringResource(R.string.connect_code_field))
        CodeField(code, onCode, enabled = !connecting, onDone = { if (valid && !connecting) onLink() }, modifier = Modifier.focusRequester(focus))
        Note(stringResource(R.string.connect_type_body))
        LinkStatus(connecting, failure)
        LinkNotes()
    }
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
        title = stringResource(R.string.connect_mine_title),
        onBack = onBack,
        end = {
            if (waiting != null) {
                val secs = (left / 1000).toInt()
                ConnectText(
                    "%d:%02d".format(secs / 60, secs % 60),
                    size = 15.sp,
                    weight = FontWeight.SemiBold,
                    color = DevicePrimary,
                    modifier = Modifier.clip(CircleShape).background(DeviceDimBg).padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        },
        actions = {
            // Idle: Android rebuilt the screen and the code that was on it is gone
            val noCode = link is DesktopLink.LinkState.Failed || link is DesktopLink.LinkState.Idle
            if (noCode) SheetButton(stringResource(R.string.connect_new_code), Modifier.fillMaxWidth(), bright = true, onClick = onAgain)
            SheetButton(stringResource(R.string.connect_write_theirs), Modifier.fillMaxWidth(), onClick = onType)
        },
    ) {
        if (waiting != null) {
            GroupLabel(stringResource(R.string.connect_code_field))
            LinkCode(waiting.code)
            Note(stringResource(R.string.connect_mine_body))
        }
        LinkStatus(link is DesktopLink.LinkState.Connecting, (link as? DesktopLink.LinkState.Failed)?.message)
    }
}

/* ---------------- 7. before changing: what would be lost ---------------- */

@Composable
private fun LoseStep(devices: List<DezzyConnect.Device>, onBack: () -> Unit, onType: () -> Unit, onContinue: () -> Unit) {
    Page(
        title = if (devices.isNotEmpty()) pluralStringResource(R.plurals.connect_lose_title, devices.size, devices.size) else stringResource(R.string.connect_lose_title_generic),
        onBack = onBack,
        actions = {
            SheetButton(stringResource(R.string.connect_write_theirs), Modifier.fillMaxWidth(), bright = true, onClick = onType)
            SheetButton(stringResource(R.string.connect_lose_continue), Modifier.fillMaxWidth(), onClick = onContinue)
        },
    ) {
        // the ones that would be lost, with their real names
        devices.forEach { d ->
            LinkRow(formIcon(d.form), d.name, deviceTypeName(d.form))
            Spacer(Modifier.height(8.dp))
        }
        Note(stringResource(R.string.connect_lose_body))
    }
}

private fun formIcon(form: DeviceForm): ImageVector = when (form) {
    DeviceForm.Desktop, DeviceForm.Laptop -> Icons.Rounded.Computer
    DeviceForm.Phone -> Icons.Rounded.Smartphone
    DeviceForm.Tablet -> Icons.Rounded.TabletAndroid
    DeviceForm.Tv -> Icons.Rounded.Tv
}

/* ---------------- 3b. desktop consent toggles ---------------- */

@Composable
private fun ConsentStep(
    consent: DesktopLink.LinkState.Consent,
    onBack: () -> Unit,
    onSend: (DesktopLink.LinkOptions) -> Unit,
) {
    var shareYoutube by rememberSaveable { mutableStateOf(false) }
    var shareStream by rememberSaveable { mutableStateOf(false) }
    var shareLibrary by rememberSaveable { mutableStateOf(false) }
    // la copia de todo el celular viene encendida y bien visible; se puede apagar aquí
    var shareBackup by rememberSaveable { mutableStateOf(true) }

    Page(
        title = consent.deviceName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.connect_consent_title),
        onBack = onBack,
        actions = {
            SheetButton(stringResource(R.string.connect_consent_send), Modifier.fillMaxWidth(), bright = true) {
                onSend(
                    DesktopLink.LinkOptions(
                        shareYoutube = consent.hasYoutube && shareYoutube,
                        shareStream = shareStream,
                        shareLibrary = shareLibrary,
                        shareBackup = shareBackup,
                    ),
                )
            }
        },
    ) {
        Card {
            if (consent.hasYoutube) {
                ToggleRow(
                    icon = null,
                    title = stringResource(R.string.connect_consent_youtube),
                    detail = stringResource(R.string.connect_consent_youtube_sub),
                    checked = shareYoutube,
                    onChange = { shareYoutube = it },
                )
            }
            ToggleRow(
                icon = null,
                title = stringResource(R.string.connect_consent_stream),
                detail = stringResource(R.string.connect_consent_stream_sub, consent.repoCount),
                checked = shareStream,
                onChange = { shareStream = it },
            )
            ToggleRow(
                icon = null,
                title = stringResource(R.string.connect_consent_library),
                detail = stringResource(R.string.connect_consent_library_sub, consent.libraryCount),
                checked = shareLibrary,
                onChange = { shareLibrary = it },
            )
            ToggleRow(
                icon = null,
                title = stringResource(R.string.copia_toggle_title),
                detail = stringResource(R.string.copia_toggle_sub),
                checked = shareBackup,
                onChange = { shareBackup = it },
            )
        }
        Note(stringResource(R.string.connect_consent_body))
    }
}

/* ---------------- 5. done ---------------- */

@Composable
private fun DoneStep(
    name: String?,
    got: List<String>,
    form: DeviceForm,
    known: Boolean,
    phonePath: Boolean,
    cover: String?,
    onClose: () -> Unit,
    onRadar: () -> Unit,
    onAnother: () -> Unit,
) {
    // the real name and type arrive when it answers on the wi-fi; until then it only says it is linked
    val linked = stringResource(if (phonePath) R.string.connect_done_phone else R.string.connect_done_computer)
    Page(
        title = name ?: linked,
        onBack = onClose,
        close = true,
        pictureHeight = 210.dp,
        picture = { ConnectDeviceArt(form, cover, minOf(240.dp, 170.dp / deviceArtRatio(form)), lit = true) },
        actions = {
            SheetButton(stringResource(R.string.connect_see_radar), Modifier.fillMaxWidth(), bright = true, onClick = onRadar)
            SheetButton(stringResource(if (phonePath) R.string.connect_link_another_phone else R.string.connect_link_another_computer), Modifier.fillMaxWidth(), onClick = onAnother)
        },
    ) {
        GroupLabel(stringResource(R.string.connect_status_label))
        LinkRow(
            Icons.Rounded.Check,
            if (known) stringResource(R.string.connect_linked_as, deviceTypeName(form)) else linked,
            if (known || name != null) null else stringResource(R.string.connect_done_waiting),
        )
        if (got.isNotEmpty()) {
            val labels = got.map { key ->
                when (key) {
                    "connect" -> stringResource(R.string.connect_got_connect)
                    "youtube" -> stringResource(R.string.connect_got_youtube)
                    "stream" -> stringResource(R.string.connect_got_stream)
                    "library" -> stringResource(R.string.connect_got_library)
                    else -> key
                }
            }.joinToString(", ")
            Note(stringResource(R.string.connect_done_got, labels))
        }
    }
}
