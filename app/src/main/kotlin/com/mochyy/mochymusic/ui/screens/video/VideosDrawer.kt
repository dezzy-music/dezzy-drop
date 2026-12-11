package com.mochyy.mochymusic.ui.screens.video

import androidx.compose.foundation.layout.fillMaxSize
import com.mochyy.mochymusic.ui.component.GlassPillBackground
import com.mochyy.mochymusic.ui.component.GlassState
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.video.data.local.PlaylistRepository
import com.mochyy.mochymusic.video.data.model.Channel
import com.mochyy.mochymusic.video.ui.components.layout.navigation.DOWNLOADS_ROUTE
import com.mochyy.mochymusic.video.ui.theme.newBadgeColor

@Composable
internal fun VideosDrawerContent(
    glass: GlassState,
    currentRoute: String,
    currentPlaylistId: String?,
    subscribedChannels: List<Channel>,
    newUploadChannelIds: Set<String>,
    onNavigateRoute: (String) -> Unit,
    onOpenShorts: () -> Unit,
    onOpenChannel: (String) -> Unit,
) {
    val palette = LocalAppPalette.current
    val isHome = currentRoute == "home"
    val isShorts = currentRoute.startsWith("shorts")
    val isSubscriptions = currentRoute == "subscriptions"
    val isHistory = currentRoute == "history"
    val isPlaylists = currentRoute == "playlists"
    val isLikes = currentRoute.startsWith("playlist/") && currentPlaylistId == PlaylistRepository.LIKED_VIDEOS_ID
    val isWatchLater = currentRoute.startsWith("playlist/") && currentPlaylistId == PlaylistRepository.WATCH_LATER_ID
    val isDownloads = currentRoute == DOWNLOADS_ROUTE
    val isNotes = currentRoute == "notes"
    val isSettings = currentRoute.startsWith("settings")

    val appBarHeight = com.mochyy.mochymusic.LocalAppBarHeight.current
    val tint = if (palette.isDark) Color(0xCF121112) else Color(0xDCF5F2F3)
    ModalDrawerSheet(
        modifier = Modifier.width(296.dp),
        drawerContainerColor = Color.Transparent,
        drawerContentColor = palette.primary,
        drawerShape = RoundedCornerShape(topEnd = 30.dp, bottomEnd = 30.dp),
    ) {
        Box(Modifier.fillMaxSize()) {
            GlassPillBackground(
                state = glass,
                blurRadius = { 30f },
                tint = tint,
                fallbackBlur = true,
                modifier = Modifier.matchParentSize(),
            )
            Column(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp + appBarHeight),
            ) {
                DrawerBrandHeader()

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DrawerNavPill(
                        iconRes = R.drawable.home_filled,
                        label = stringResource(R.string.videos_drawer_home),
                        selected = isHome,
                        onClick = { onNavigateRoute("home") },
                    )
                    DrawerNavPill(
                        iconRes = R.drawable.vid_ic_shorts,
                        label = stringResource(R.string.videos_drawer_shorts),
                        selected = isShorts,
                        onClick = onOpenShorts,
                    )
                    DrawerNavPill(
                        iconRes = R.drawable.vid_ic_widget_subscriptions,
                        label = stringResource(R.string.videos_drawer_subscriptions),
                        selected = isSubscriptions,
                        onClick = { onNavigateRoute("subscriptions") },
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    DrawerSectionLabel(stringResource(R.string.videos_drawer_channels))

                    subscribedChannels.take(8).forEach { channel ->
                        DrawerChannelRow(
                            channel = channel,
                            hasNewUpload = channel.id in newUploadChannelIds,
                            onClick = { onOpenChannel(channel.id) },
                        )
                    }

                    DrawerNavPill(
                        iconRes = R.drawable.vid_ic_widget_subscriptions,
                        label = stringResource(R.string.videos_drawer_see_all),
                        selected = false,
                        onClick = { onNavigateRoute("subscriptions") },
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    DrawerSectionLabel(stringResource(R.string.videos_drawer_library))

                    DrawerNavPill(
                        iconRes = R.drawable.history,
                        label = stringResource(R.string.videos_drawer_history),
                        selected = isHistory,
                        onClick = { onNavigateRoute("history") },
                    )
                    DrawerNavPill(
                        iconRes = R.drawable.playlist_play,
                        label = stringResource(R.string.videos_drawer_playlists),
                        selected = isPlaylists,
                        onClick = { onNavigateRoute("playlists") },
                    )
                    DrawerNavPill(
                        iconRes = R.drawable.vid_ic_like,
                        label = stringResource(R.string.videos_drawer_likes),
                        selected = isLikes,
                        onClick = { onNavigateRoute("playlist/${PlaylistRepository.LIKED_VIDEOS_ID}") },
                    )
                    DrawerNavPill(
                        iconRes = R.drawable.vid_ic_widget_watch_later,
                        label = stringResource(R.string.videos_drawer_watch_later),
                        selected = isWatchLater,
                        onClick = { onNavigateRoute("playlist/${PlaylistRepository.WATCH_LATER_ID}") },
                    )
                    DrawerNavPill(
                        iconRes = R.drawable.download,
                        label = stringResource(R.string.videos_drawer_downloads),
                        selected = isDownloads,
                        onClick = { onNavigateRoute(DOWNLOADS_ROUTE) },
                    )
                    DrawerNavPill(
                        iconRes = R.drawable.edit,
                        label = stringResource(R.string.videos_drawer_notes),
                        selected = isNotes,
                        onClick = { onNavigateRoute("notes") },
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                DrawerNavPill(
                    iconRes = R.drawable.settings,
                    label = stringResource(R.string.videos_drawer_settings),
                    selected = isSettings,
                    onClick = { onNavigateRoute("settings") },
                )
            }
        }
    }
}

@Composable
private fun DrawerBrandHeader() {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.nav_d_filled),
            contentDescription = null,
            tint = palette.primary,
            modifier = Modifier.size(30.dp),
        )
        Column {
            Text(
                text = stringResource(R.string.vid_app_name_uppercase),
                color = palette.primary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
            Text(
                text = stringResource(R.string.videos_drawer_subtitle),
                color = palette.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        color = palette.faint,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

@Composable
private fun DrawerNavPill(
    @DrawableRes iconRes: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = if (selected) colorScheme.onSurface else Color.Transparent
    val contentColor = if (selected) colorScheme.surface else palette.primary

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(50))
                .background(containerColor)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DrawerChannelRow(
    channel: Channel,
    hasNewUpload: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val pillBg = palette.menuRowSurface
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(pillBg)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AsyncImage(
            model = channel.thumbnailUrl,
            contentDescription = channel.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(30.dp).clip(CircleShape).background(palette.tile),
        )
        Text(
            text = channel.name,
            color = palette.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (hasNewUpload) {
            Box(
                modifier = Modifier.size(8.dp).clip(CircleShape).background(newBadgeColor(pillBg)),
            )
        }
    }
}
