// ItemShareSheets.kt: the share's window and its four sheets (what to share, the preview, the card's look, where to send), made of the same parts as the song's

package com.mochyy.mochymusic.ui.player.share.item

import android.util.Log
import android.view.View
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.ServiceLinkResolver
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetHost
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.SheetPillButton
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.component.TopToaster
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.player.share.ColourBackgroundControls
import com.mochyy.mochymusic.ui.player.share.PictureBackgroundControls
import com.mochyy.mochymusic.ui.player.share.ShareBackground
import com.mochyy.mochymusic.ui.player.share.ShareHint
import com.mochyy.mochymusic.ui.player.share.ShareTitle
import com.mochyy.mochymusic.ui.player.share.song.ChoiceTile
import com.mochyy.mochymusic.ui.player.share.song.EdgeToEdgeDialogWindow
import com.mochyy.mochymusic.ui.player.share.song.GoBackButton
import com.mochyy.mochymusic.ui.player.share.song.ShareSwitchRow
import com.mochyy.mochymusic.ui.player.share.song.export.ShareApp
import com.mochyy.mochymusic.ui.player.share.song.export.ShareTheme
import com.mochyy.mochymusic.ui.player.share.song.export.installedPackage
import com.mochyy.mochymusic.ui.screens.audiolab.LabSlider
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val Tag = "ItemShare"

@Composable
internal fun ItemShareDialog(item: ShareItem, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            // the sheets handle back themselves, one sheet at a time
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        EdgeToEdgeDialogWindow()
        val context = LocalContext.current
        val session = remember { ItemShareSession(item) }
        val sheets = remember { PopupSheetState() }
        LaunchedEffect(Unit) {
            val first = sheets.showKindPage(session)
            snapshotFlow { first.isClosing }.first { it }
            snapshotFlow { sheets.isVisible }.first { !it }
            onDismiss()
        }
        LaunchedEffect(session) { session.loadPictures(context) }
        DisposableEffect(session) { onDispose { session.release() } }
        Box(Modifier.fillMaxSize()) {
            PopupSheetHost(states = listOf(sheets)) {}
            // never drawn by the window: the export draws its frames from here by hand
            AndroidView(
                factory = { FrameLayout(it).apply { visibility = View.INVISIBLE }.also { host -> session.offscreenHost = host } },
                modifier = Modifier.size(1.dp),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 1. "Share ...": the card, or just the link
// ---------------------------------------------------------------------------------------------

internal fun PopupSheetState.showKindPage(session: ItemShareSession): PopupSheetHandle {
    val popup = this
    return showWithHandle(buttonBar = { GoBackButton(popup::dismiss) }) {
    val context = LocalContext.current
    val item = session.item
    ShareTitle(stringResource(R.string.share_item_title, stringResource(kindNoun(item.kind))))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 20.dp)) {
        ChoiceTile(
            title = stringResource(R.string.share_item_card),
            subtitle = stringResource(R.string.share_item_card_hint),
            onClick = { popup.showEditor(session) },
        ) {
            if (session.loaded) {
                FitScaled(ItemCardWidth, null, Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true)) { ShareItemCard(session) }
            } else {
                SkeletonMark(Modifier.fillMaxSize(), color = Color.White)
            }
        }
        val link = remember(item) { ShareLinks.of(item, false) }
        ChoiceTile(
            title = stringResource(R.string.share_item_link_only),
            subtitle = stringResource(if (link != null) R.string.share_item_link_only_hint else R.string.share_item_link_only_none),
            onClick = {
                if (link != null && ServiceLinkResolver.copyToClipboard(context, item.title, link)) {
                    TopToaster.show(context.getString(R.string.song_share_link_copied), thumbnail = item.imageUrl)
                } else {
                    runCatching { sendPlainText(context, session) }
                }
                popup.dismissAll()
            },
        ) {
            Icon(
                painterResource(R.drawable.link),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.Center).size(40.dp),
            )
        }
    }
    }
}

// ---------------------------------------------------------------------------------------------
// 2. "Share": the preview you move, pull, tap
// ---------------------------------------------------------------------------------------------

internal fun PopupSheetState.showEditor(session: ItemShareSession) {
    val popup = this
    show(buttonBar = { SheetPillButton(text = stringResource(R.string.song_share_share_button), onClick = { popup.showSendPage(session) }) }) {
        ShareTitle(stringResource(R.string.song_share_editor_title))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            ShareHint(stringResource(if (session.cardOnly) R.string.song_share_editor_hint_card_only else R.string.song_share_editor_hint))
            EditorPreview(session, popup)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 20.dp)) {
                ShareSwitchRow(
                    title = stringResource(R.string.song_share_card_only),
                    hint = stringResource(R.string.song_share_card_only_hint),
                    checked = session.cardOnly,
                    enabled = true,
                    onCheckedChange = { session.cardOnly = it },
                )
                session.moment?.let { moment ->
                    ShareSwitchRow(
                        title = stringResource(R.string.share_item_from_moment, moment.label),
                        hint = stringResource(R.string.share_item_from_moment_hint),
                        checked = session.fromMoment,
                        enabled = true,
                        onCheckedChange = { session.fromMoment = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorPreview(session: ItemShareSession, popup: PopupSheetState) {
    val previewHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp
    if (!session.loaded) {
        SkeletonMark(Modifier.fillMaxWidth().height(previewHeight).clip(RoundedCornerShape(24.dp)), color = Color.White)
        return
    }
    // tap the card for its look, pull it down for its rows and up to close them
    val cardGestures = Modifier
        .pointerInput(session) { detectTapGestures { popup.showStyleSheet(session) } }
        .pointerInput(session) {
            var pulled = 0f
            detectVerticalDragGestures(
                onDragStart = { pulled = 0f },
                onDragEnd = {
                    if (session.hasRows) {
                        if (pulled > 36f) session.withRows = true else if (pulled < -36f) session.withRows = false
                    }
                    pulled = 0f
                },
                onDragCancel = { pulled = 0f },
                onVerticalDrag = { _, dy -> pulled += dy },
            )
        }
    if (session.cardOnly) {
        Box(Modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.25f)).padding(18.dp)) {
            FitScaled(ItemCardWidth, null, Modifier.heightIn(max = previewHeight - 36.dp)) { ShareItemCard(session, cardGestures) }
        }
        return
    }
    val format = session.format
    Box {
        FitScaled(
            format.designWidth.dp,
            format.designHeight.dp,
            Modifier
                .heightIn(max = previewHeight)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .pointerInput(session) {
                    // dragging or pinching moves what is behind the card
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (session.background != null) {
                            session.backgroundScale = (session.backgroundScale * zoom).coerceIn(1f, 3f)
                            val next = session.backgroundOffset + Offset(pan.x / size.width, pan.y / size.height)
                            session.backgroundOffset = Offset(next.x.coerceIn(-0.5f, 0.5f), next.y.coerceIn(-0.5f, 0.5f))
                        }
                    }
                },
        ) { ShareItemPicture(session, cardModifier = cardGestures) }
        Text(
            stringResource(R.string.song_share_edit_background),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(remember { MutableInteractionSource() }, indication = RemoteFocus) { popup.showBackgroundSheet(session) }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// "Edit background"
// ---------------------------------------------------------------------------------------------

private fun PopupSheetState.showBackgroundSheet(session: ItemShareSession) {
    val popup = this
    show(buttonBar = { SheetPillButton(text = stringResource(R.string.song_share_ok), onClick = popup::dismiss) }) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val chosen = session.background
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                session.background = ShareBackground.Picture(uri)
                scope.launch { session.loadOwnPicture(context, uri) }
            }
        }
        val pick = { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        ShareTitle(stringResource(R.string.song_share_edit_background))
        ChipRow {
            Chip(stringResource(R.string.song_share_card_bg_blurred), chosen == ShareBackground.FromMusic) { session.background = ShareBackground.FromMusic }
            Chip(stringResource(R.string.song_share_card_bg_colour), chosen is ShareBackground.Solid) {
                if (chosen !is ShareBackground.Solid) session.background = ShareBackground.Solid(session.palette.firstOrNull() ?: Color(0xFF2C2C2E))
            }
            Chip(stringResource(R.string.share_item_bg_transparent), chosen == null) { session.background = null }
            Chip(stringResource(R.string.share_item_bg_picture), chosen is ShareBackground.Picture) {
                if (chosen !is ShareBackground.Picture) {
                    val uri = session.pictureUri
                    if (uri != null) session.background = ShareBackground.Picture(uri) else pick()
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.padding(bottom = 20.dp)) {
            when (chosen) {
                is ShareBackground.Solid -> ColourBackgroundControls(chosen.color, session.palette) { session.background = ShareBackground.Solid(it) }
                is ShareBackground.Picture -> PictureBackgroundControls(chosen, onChange = { session.background = it }, onPickAnother = pick)
                else -> Unit
            }
            if (chosen == null) ShareHint(stringResource(R.string.share_item_bg_transparent_hint))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 3. "Customize card"
// ---------------------------------------------------------------------------------------------

private fun PopupSheetState.showStyleSheet(session: ItemShareSession) {
    val popup = this
    show(buttonBar = { SheetPillButton(text = stringResource(R.string.song_share_ok), onClick = popup::dismiss) }) {
        val previewHeight = (LocalConfiguration.current.screenHeightDp * 0.36f).dp
        ShareTitle(stringResource(R.string.song_share_card_title))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            FitScaled(ItemCardWidth, null, Modifier.heightIn(max = previewHeight)) { ShareItemCard(session) }
        }
        Spacer(Modifier.height(14.dp))
        Caption(stringResource(R.string.share_item_card))
        ChipRow {
            Chip(stringResource(R.string.share_item_short), !session.withRows) { session.withRows = false }
            Chip(stringResource(rowsLabel(session.item.kind)), session.withRows, enabled = session.hasRows) { session.withRows = true }
        }
        Spacer(Modifier.height(12.dp))
        Caption(stringResource(R.string.song_share_card_colour))
        ChipRow {
            Chip(stringResource(R.string.share_item_look_glass), session.look == CardLook.Glass) { session.look = CardLook.Glass }
            Chip(stringResource(R.string.share_item_look_light), session.look == CardLook.Light) { session.look = CardLook.Light }
            Chip(stringResource(R.string.share_item_look_dark), session.look == CardLook.Dark) { session.look = CardLook.Dark }
        }
        Spacer(Modifier.height(12.dp))
        LabSlider(
            label = stringResource(R.string.song_share_card_blur),
            valueText = "${(session.frost * 100).toInt()}%",
            value = session.frost,
            onValueChange = { session.frost = it },
            valueRange = 0f..1f,
        )
        Spacer(Modifier.height(20.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// 4. "Share to": the format, the apps, and export
// ---------------------------------------------------------------------------------------------

@Stable
private class SendState(val session: ItemShareSession) {
    var working by mutableStateOf(false)
    var scope: CoroutineScope? = null
    var context: android.content.Context? = null
    var theme: ShareTheme? = null

    // one export at a time; a failure says so and sends the text that was always sent, and never closes the app
    fun start(then: suspend (android.content.Context, java.io.File) -> Unit) {
        if (working) return
        val scope = scope ?: return
        val context = context ?: return
        val theme = theme ?: return
        working = true
        scope.launch {
            try {
                // the pictures may still be loading: wait for them, but never longer than 8 s
                var waited = 0
                while (!session.loaded && waited < 8_000) {
                    kotlinx.coroutines.delay(100)
                    waited += 100
                }
                val file = exportItemPicture(context, session, theme)
                then(context, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(Tag, "The share picture failed", e)
                runCatching {
                    TopToaster.show(context.getString(R.string.share_item_failed_text), thumbnail = session.item.imageUrl)
                    sendPlainText(context, session)
                }
            } finally {
                working = false
            }
        }
    }
}

private fun PopupSheetState.showSendPage(session: ItemShareSession) {
    val send = SendState(session)
    show(buttonBar = { SendButton(send) }) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val colors = MaterialTheme.colorScheme
        val typography = MaterialTheme.typography
        androidx.compose.runtime.SideEffect {
            send.scope = scope
            send.context = context
            send.theme = ShareTheme(colors, typography)
        }
        val previewHeight = (LocalConfiguration.current.screenHeightDp * 0.3f).dp
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = sheetHandleRoom())) {
            Text(
                stringResource(R.string.song_share_send_title),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 30.sp,
                letterSpacing = (-1.4).sp,
                color = Color.White,
            )
            Spacer(Modifier.height(14.dp))
            val format = session.format
            if (!session.loaded) {
                SkeletonMark(Modifier.fillMaxWidth().height(previewHeight).clip(RoundedCornerShape(20.dp)), color = Color.White)
            } else if (session.cardOnly) {
                FitScaled(ItemCardWidth, null, Modifier.heightIn(max = previewHeight)) { ShareItemCard(session) }
            } else {
                FitScaled(format.designWidth.dp, format.designHeight.dp, Modifier.heightIn(max = previewHeight).clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.25f))) {
                    ShareItemPicture(session)
                }
            }
            Spacer(Modifier.height(14.dp))
            if (!session.cardOnly) {
                ChipRow {
                    Chip(stringResource(R.string.share_item_format_story), format == ShareFormat.Story) { session.format = ShareFormat.Story }
                    Chip(stringResource(R.string.share_item_format_square), format == ShareFormat.Square) { session.format = ShareFormat.Square }
                    Chip(stringResource(R.string.share_item_format_wide), format == ShareFormat.Wide) { session.format = ShareFormat.Wide }
                }
                Spacer(Modifier.height(14.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                ShareApp.entries.filter { it != ShareApp.Facebook }.forEach { app ->
                    AppTile(app, enabled = !send.working) {
                        send.start { ctx, file ->
                            if (!sendToApp(ctx, session, file, app)) TopToaster.show(ctx.getString(R.string.song_share_app_missing), thumbnail = session.item.imageUrl)
                        }
                    }
                }
                IconTile(R.drawable.download, stringResource(R.string.share_item_save), enabled = !send.working) {
                    send.start { ctx, file ->
                        val saved = saveToPictures(ctx, file)
                        TopToaster.show(ctx.getString(if (saved) R.string.song_share_saved else R.string.share_item_save_failed), thumbnail = session.item.imageUrl)
                    }
                }
                IconTile(R.drawable.more_horiz, stringResource(R.string.share_item_more), enabled = !send.working) {
                    send.start { ctx, file -> sendWithChooser(ctx, session, file) }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SendButton(send: SendState) {
    SheetPillButton(
        text = stringResource(if (send.working) R.string.share_item_preparing else R.string.song_share_export_button),
        enabled = !send.working,
        onClick = {
            send.start { ctx, file ->
                saveToPictures(ctx, file)
                sendWithChooser(ctx, send.session, file)
            }
        },
    )
}

// the app's own icon from the phone; a missing app shows greyed out and says so
@Composable
private fun AppTile(app: ShareApp, enabled: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val target by produceState<String?>(null, app) { value = withContext(Dispatchers.IO) { app.installedPackage(context) } }
    val icon by produceState<ImageBitmap?>(null, target) {
        val name = target ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { context.packageManager.getApplicationIcon(name).toBitmap(144, 144).asImageBitmap() }.getOrNull()
        }
    }
    val installed = target != null
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(64.dp)
            .graphicsLayer { alpha = if (installed && enabled) 1f else 0.4f }
            .clickable(remember { MutableInteractionSource() }, indication = RemoteFocus, enabled = installed && enabled, onClick = onClick),
    ) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            icon?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.height(6.dp))
        TileLabel(stringResource(if (installed) app.label else R.string.song_share_app_missing))
    }
}

@Composable
private fun IconTile(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(64.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clickable(remember { MutableInteractionSource() }, indication = RemoteFocus, enabled = enabled, onClick = onClick),
    ) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(MenuRowSurface), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(6.dp))
        TileLabel(label)
    }
}

@Composable
private fun TileLabel(text: String) {
    Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Color.White, textAlign = TextAlign.Center, maxLines = 1)
}

// ---------------------------------------------------------------------------------------------
// small parts
// ---------------------------------------------------------------------------------------------

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun Chip(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        color = if (selected) Color(0xFF111111) else Color.White,
        modifier = Modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(CircleShape)
            .background(if (selected) Color.White.copy(alpha = 0.92f) else MenuRowSurface)
            .clickable(remember { MutableInteractionSource() }, indication = RemoteFocus, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun Caption(text: String) {
    Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 8.dp))
}

private fun kindNoun(kind: ShareKind): Int = when (kind) {
    ShareKind.ALBUM -> R.string.share_item_kind_album
    ShareKind.ARTIST -> R.string.share_item_kind_artist
    ShareKind.PLAYLIST -> R.string.share_item_kind_playlist
    ShareKind.ROULETTE -> R.string.share_item_kind_roulette
    ShareKind.RADIO -> R.string.share_item_kind_radio
    ShareKind.TV -> R.string.share_item_kind_tv
    ShareKind.PODCAST -> R.string.share_item_kind_podcast
    ShareKind.AUDIOBOOK -> R.string.share_item_kind_audiobook
    ShareKind.MOVIE -> R.string.share_item_kind_movie
    ShareKind.VIDEO -> R.string.share_item_kind_video
    ShareKind.CLIP -> R.string.share_item_kind_clip
    ShareKind.MUSIC_MAP -> R.string.share_item_kind_map
    ShareKind.RECOGNIZED -> R.string.share_item_kind_found
    ShareKind.ROOM -> R.string.share_item_kind_room
    ShareKind.PROFILE -> R.string.share_item_kind_profile
    ShareKind.POST -> R.string.share_item_kind_post
    ShareKind.PLAYER -> R.string.pe_kind_player
}

// the name of the card with its rows changes with what the rows are
private fun rowsLabel(kind: ShareKind): Int = when (kind) {
    ShareKind.RADIO -> R.string.share_item_rows_songs
    ShareKind.TV -> R.string.share_item_rows_schedule
    ShareKind.PODCAST, ShareKind.AUDIOBOOK -> R.string.share_item_rows_chapters
    ShareKind.MUSIC_MAP -> R.string.share_item_rows_top5
    ShareKind.ALBUM, ShareKind.PLAYLIST -> R.string.share_item_rows_first5
    else -> R.string.share_item_rows_more
}
