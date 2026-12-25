package com.mochyy.mochymusic.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.HideUpdateNoticeKey
import com.mochyy.mochymusic.constants.UpdateWifiOnlyKey
import com.mochyy.mochymusic.core.updater.GithubRelease
import com.mochyy.mochymusic.core.updater.getAllReleases
import com.mochyy.mochymusic.core.updater.getLatestRelease
import com.mochyy.mochymusic.core.updater.isNewerThanInstalled
import com.mochyy.mochymusic.core.updater.saveUpdateNotificationsSetting
import com.mochyy.mochymusic.core.updater.updateChannel
import com.mochyy.mochymusic.ui.component.Bone
import com.mochyy.mochymusic.ui.component.BonesHost
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.screens.update.BrandTile
import com.mochyy.mochymusic.ui.screens.update.UpdateCardController
import com.mochyy.mochymusic.ui.screens.update.UpdateCardRequest
import com.mochyy.mochymusic.ui.screens.update.marketingVersion
import com.mochyy.mochymusic.ui.screens.update.tap
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch

// the page the "App updates" row in app behaviour opens
const val AppUpdatesRoute = "app_updates"

private sealed interface UpdatesStatus {
    data object Checking : UpdatesStatus
    data object Latest : UpdatesStatus
    data class Available(val release: GithubRelease) : UpdatesStatus
    data object Offline : UpdatesStatus
}

// settings > app behaviour > app updates: look for a new version yourself, and read what each one brought
@Composable
fun AppUpdatesScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = AppThemeState.palette
    var status by remember { mutableStateOf<UpdatesStatus>(UpdatesStatus.Checking) }
    var earlier by remember { mutableStateOf<List<GithubRelease>>(emptyList()) }
    var showEarlier by remember { mutableStateOf(false) }
    val (noticeHidden, setNoticeHidden) = rememberPreference(HideUpdateNoticeKey, defaultValue = false)
    val (wifiOnly, setWifiOnly) = rememberPreference(UpdateWifiOnlyKey, defaultValue = true)

    suspend fun check(force: Boolean) {
        status = UpdatesStatus.Checking
        val channel = updateChannel(context)
        getLatestRelease(channel, force).fold(
            onSuccess = { release ->
                status = if (release != null && isNewerThanInstalled(release.version)) UpdatesStatus.Available(release) else UpdatesStatus.Latest
            },
            onFailure = { status = UpdatesStatus.Offline },
        )
        getAllReleases(channel).onSuccess { earlier = it }
    }
    LaunchedEffect(Unit) { check(force = false) }

    SubSettingsScaffold(
        title = stringResource(R.string.upc_settings_title),
        onBack = { navController.navigateUp() },
    ) {
        Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            BrandTile(84.dp, 26.dp)
            Column {
                Text(
                    marketingVersion(BuildConfig.VERSION_NAME),
                    fontSize = 44.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-1.8).sp,
                )
                Spacer(Modifier.height(8.dp))
                when (val now = status) {
                    UpdatesStatus.Checking -> BonesHost { Bone(190.dp, 16.dp, shape = RoundedCornerShape(8.dp)) }
                    UpdatesStatus.Latest -> StatusText(stringResource(R.string.upc_status_latest))
                    UpdatesStatus.Offline -> StatusText(stringResource(R.string.upc_status_offline))
                    is UpdatesStatus.Available -> StatusText(stringResource(R.string.upc_status_available, marketingVersion(now.release.version)))
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        val available = status as? UpdatesStatus.Available
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(CircleShape)
                .background(palette.menuRowSurface)
                .tap({
                    if (available != null) {
                        UpdateCardController.open(UpdateCardRequest.Offer(available.release))
                    } else if (status !is UpdatesStatus.Checking) {
                        scope.launch { check(force = true) }
                    }
                }),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (available == null) {
                Icon(painterResource(R.drawable.refresh), contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                if (available != null) stringResource(R.string.upc_see_news) else stringResource(R.string.upc_check_now),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(22.dp))

        SettingsSection(
            title = null,
            items = listOf(
                switchItem(
                    key = "Update notice on open",
                    title = stringResource(R.string.upc_notify_open),
                    icon = painterResource(R.drawable.update),
                    checked = !noticeHidden,
                    description = stringResource(R.string.upc_notify_open_desc),
                    // the launch check's notification reads its own switch, so it follows this one
                    onCheckedChange = { on ->
                        setNoticeHidden(!on)
                        saveUpdateNotificationsSetting(context, on)
                    },
                ),
                switchItem(
                    key = "Update on Wi-Fi only",
                    title = stringResource(R.string.upc_wifi_only),
                    icon = painterResource(R.drawable.download),
                    checked = wifiOnly,
                    description = stringResource(R.string.upc_wifi_only_desc),
                    onCheckedChange = setWifiOnly,
                ),
                linkItem(
                    key = "What is new in this version",
                    title = stringResource(R.string.upc_this_version),
                    value = "${stringResource(R.string.dezzy_app_label)} ${marketingVersion(BuildConfig.VERSION_NAME)}",
                    icon = painterResource(R.drawable.sparks),
                    onClick = { UpdateCardController.open(UpdateCardRequest.Installed) },
                ),
                linkItem(
                    key = "Earlier versions",
                    title = stringResource(R.string.upc_past_versions),
                    value = stringResource(R.string.upc_past_versions_desc),
                    icon = painterResource(R.drawable.history),
                    onClick = { showEarlier = !showEarlier },
                ),
            ),
        )
        if (showEarlier) {
            if (earlier.isEmpty()) {
                Text(
                    stringResource(R.string.upc_no_past),
                    color = palette.secondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 18.dp),
                )
            } else {
                SettingsSection(
                    title = stringResource(R.string.upc_past_versions),
                    items = earlier.map { release ->
                        linkItem(
                            key = release.tag.ifBlank { release.version },
                            title = release.title.ifBlank { release.version },
                            value = release.publishedAt.take(10).ifBlank { null },
                            icon = painterResource(R.drawable.update),
                            onClick = { UpdateCardController.open(UpdateCardRequest.Past(release)) },
                        )
                    },
                )
            }
        }
        Spacer(Modifier.height(140.dp))
    }
}

@Composable
private fun StatusText(text: String) {
    Text(text, color = AppThemeState.palette.secondary, fontSize = 15.sp)
}
