package com.mochyy.mochymusic.ui.screens.update

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.HideUpdateNoticeKey
import com.mochyy.mochymusic.constants.UpdateNewsSeenVersionKey
import com.mochyy.mochymusic.constants.UpdatePostponedVersionKey
import com.mochyy.mochymusic.core.updater.AppUpdate
import com.mochyy.mochymusic.core.updater.ReleaseNews
import com.mochyy.mochymusic.core.updater.getLatestRelease
import com.mochyy.mochymusic.core.updater.isNewerThanInstalled
import com.mochyy.mochymusic.core.updater.updateChannel
import com.mochyy.mochymusic.i18n.activityOrNull
import com.mochyy.mochymusic.link.isTelevision
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

/** Anything can ask for the update card here: the old sheet, the notification, settings. */
object UpdateCardController {
    private val pending = MutableStateFlow<UpdateCardRequest?>(null)
    val requests: StateFlow<UpdateCardRequest?> = pending

    // the card comes up on its own once per launch, then only when asked
    @Volatile
    var autoOfferDone = false

    fun open(request: UpdateCardRequest) {
        pending.value = request
    }

    internal fun consume() {
        pending.value = null
    }
}

/**
 * Owns the update card, the "now updated" card and the permission sheet, in every route.
 * [blocked] is true while the welcome or another full screen should have the app to itself.
 */
@Composable
fun UpdateSheetsHost(currentRoute: String?, blocked: Boolean, onOpenRoute: (String) -> Unit) {
    val context = LocalContext.current
    // the television keeps the old sheet, which works with a remote
    if (context.isTelevision()) return
    val popup = LocalZoomOutOverlayState.current
    val (noticeHidden) = rememberPreference(HideUpdateNoticeKey, defaultValue = false)
    val (postponed, setPostponed) = rememberPreference(UpdatePostponedVersionKey, defaultValue = "")
    val phase by AppUpdate.phase.collectAsState()
    val requested by UpdateCardController.requests.collectAsState()
    var shown by remember { mutableStateOf<UpdateCardRequest?>(null) }

    LaunchedEffect(requested) {
        requested?.let {
            shown = it
            UpdateCardController.consume()
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { context.activityOrNull()?.let(AppUpdate::onResume) }

    val onHome = currentRoute == Screens.Home.route
    var justUpdatedChecked by remember { mutableStateOf(false) }

    // a new version, about two seconds after Home appears
    LaunchedEffect(onHome, blocked, noticeHidden) {
        if (!onHome || blocked || noticeHidden || UpdateCardController.autoOfferDone) return@LaunchedEffect
        delay(2000)
        // no internet or nothing newer: nothing at all
        val release = getLatestRelease(updateChannel(context)).getOrNull() ?: return@LaunchedEffect
        if (!isNewerThanInstalled(release.version)) {
            UpdateCardController.autoOfferDone = true
            return@LaunchedEffect
        }
        UpdateCardController.autoOfferDone = true
        if (release.version == postponed) return@LaunchedEffect
        AppUpdate.restore(context, release)
        if (AppUpdate.phase.value !is AppUpdate.Phase.Idle) return@LaunchedEffect
        if (shown == null && !popup.isVisible) shown = UpdateCardRequest.Offer(release)
    }

    // once after updating, never on a clean install
    LaunchedEffect(onHome, blocked) {
        if (!onHome || blocked || justUpdatedChecked) return@LaunchedEffect
        delay(2500)
        justUpdatedChecked = true
        val current = BuildConfig.VERSION_NAME
        val store = context.dataStore
        val seen = store.data.first()[UpdateNewsSeenVersionKey]
        if (seen == current) return@LaunchedEffect
        store.edit { it[UpdateNewsSeenVersionKey] = current }
        val updated = withContext(Dispatchers.IO) {
            runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                info.lastUpdateTime > info.firstInstallTime
            }.getOrDefault(false)
        }
        if (updated && shown == null && !popup.isVisible && ReleaseNews.loadInstalled(context) != null) {
            shown = UpdateCardRequest.JustUpdated
        }
    }

    shown?.let { request ->
        UpdateNewsSheet(
            request = request,
            onClose = { declined ->
                if (declined && request is UpdateCardRequest.Offer) setPostponed(request.release.version)
                shown = null
            },
            onOpenRoute = onOpenRoute,
        )
    }

    if (phase is AppUpdate.Phase.NeedsPermission) {
        PermissionSheet(
            onGrant = { AppUpdate.askPermission(context) },
            onLater = AppUpdate::permissionLater,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PermissionSheet(onGrant: () -> Unit, onLater: () -> Unit) {
    val palette = AppThemeState.palette
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onLater,
        sheetState = sheetState,
        containerColor = palette.menuSurface,
        contentColor = palette.primary,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 12.dp, bottom = 20.dp)) { BrandTile(84.dp, 26.dp) }
            Text(
                stringResource(R.string.upc_perm_title),
                fontSize = 26.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.2).sp,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.upc_perm_text),
                color = palette.secondary,
                fontSize = 15.5.sp,
                lineHeight = 21.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp, start = 14.dp, end = 14.dp, bottom = 28.dp),
            )
            UpdateButton(stringResource(R.string.upc_perm_grant), onGrant)
            Box(
                Modifier.fillMaxWidth().height(52.dp).tap({ scope.launch { sheetState.hide() }.invokeOnCompletion { onLater() } }),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.upc_perm_not_now), color = palette.secondary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * The floating card for downloading, ready to install and failed, over the bottom bar and the mini player.
 * [lift] is the height of what sits at the bottom, [hidden] while the player or a video has the screen.
 */
@Composable
fun UpdateFloatingCard(lift: () -> Dp, hidden: Boolean) {
    val context = LocalContext.current
    if (context.isTelevision()) return
    val palette = AppThemeState.palette
    val phase by AppUpdate.phase.collectAsState()
    val (_, setPostponed) = rememberPreference(UpdatePostponedVersionKey, defaultValue = "")
    // the last card stays while it slides away
    var last by remember { mutableStateOf<AppUpdate.Phase?>(null) }
    val showing = phase is AppUpdate.Phase.Downloading || phase is AppUpdate.Phase.Ready || phase is AppUpdate.Phase.Failed
    if (showing) last = phase

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = showing && !hidden,
            modifier = Modifier.align(Alignment.BottomCenter).offset { IntOffset(0, -lift().roundToPx()) },
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            val shape = RoundedCornerShape(28.dp)
            Column(
                Modifier
                    .padding(horizontal = 14.dp)
                    .fillMaxWidth()
                    .shadow(18.dp, shape)
                    .clip(shape)
                    .background(palette.menuSurface)
                    .border(1.dp, palette.divider, shape)
                    .padding(14.dp),
            ) {
                when (val card = last) {
                    is AppUpdate.Phase.Downloading -> DownloadingRow(card)
                    is AppUpdate.Phase.Ready -> ReadyRow(card.release.version, failed = false, onClosed = { setPostponed(card.release.version) }) {
                        context.activityOrNull()?.let(AppUpdate::install)
                    }
                    is AppUpdate.Phase.Failed -> ReadyRow(card.release.version, failed = true, onClosed = { setPostponed(card.release.version) }) {
                        AppUpdate.start(context, card.release)
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun CloseButton(onClick: () -> Unit, description: String) {
    val palette = AppThemeState.palette
    // 48 dp to touch, 40 dp to look at
    Box(Modifier.size(48.dp).tap(onClick, label = description, role = Role.Button), contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(palette.primary.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.close), contentDescription = description, tint = palette.primary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun DownloadingRow(card: AppUpdate.Phase.Downloading) {
    val palette = AppThemeState.palette
    val percent = if (card.total > 0) (card.bytes * 100 / card.total).toInt().coerceIn(0, 100) else 0
    val tabular = TextStyle(fontFeatureSettings = "tnum")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        BrandTile(50.dp, 15.dp)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.upc_downloading, marketingVersion(card.release.version)), fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            if (card.total > 0) {
                Text(
                    stringResource(R.string.upc_progress_of, (card.bytes / 1_000_000L).toInt(), (card.total / 1_000_000L).toInt()),
                    color = palette.secondary,
                    fontSize = 13.5.sp,
                    style = tabular,
                )
            }
        }
        Text("$percent%", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp, style = tabular)
        CloseButton(AppUpdate::cancel, stringResource(R.string.upc_cancel_download))
    }
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(palette.primary.copy(alpha = 0.12f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(percent / 100f).clip(RoundedCornerShape(4.dp)).background(palette.primary))
    }
}

@Composable
private fun ReadyRow(version: String, failed: Boolean, onClosed: () -> Unit, onPrimary: () -> Unit) {
    val palette = AppThemeState.palette
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        BrandTile(50.dp, 15.dp)
        Column(Modifier.weight(1f)) {
            Text(
                if (failed) stringResource(R.string.upc_failed_title) else stringResource(R.string.upc_ready_title, "${stringResource(R.string.dezzy_app_label)} ${marketingVersion(version)}"),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
            Text(
                if (failed) stringResource(R.string.upc_failed_text) else stringResource(R.string.upc_ready_text),
                color = palette.secondary,
                fontSize = 13.5.sp,
            )
        }
        CloseButton({ onClosed(); AppUpdate.dismiss() }, stringResource(R.string.upc_close))
    }
    Spacer(Modifier.height(10.dp))
    UpdateButton(
        if (failed) stringResource(R.string.upc_retry) else stringResource(R.string.upc_install),
        onPrimary,
        height = 50.dp,
    )
}
