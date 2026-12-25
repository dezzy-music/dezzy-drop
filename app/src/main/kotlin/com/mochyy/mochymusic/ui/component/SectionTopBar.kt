/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.component

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.mochyy.mochymusic.ui.screens.songdna.dnaBottomPadding
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.modules.graph.Slot
import com.mochyy.mochymusic.modules.web.SectionSourcesButton
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.profiles.rememberProfilePopupAnchor
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.utils.rememberPreference
import com.mochyy.mochymusic.viewmodels.HomeViewModel
import kotlinx.coroutines.launch

internal sealed interface SectionDrawerEntry {
    data class Nav(
        @DrawableRes val iconRes: Int,
        val label: String,
        val selected: Boolean = false,
        val onClick: () -> Unit,
    ) : SectionDrawerEntry

    data class SectionLabel(val label: String) : SectionDrawerEntry

    data class Sources(val slot: Slot) : SectionDrawerEntry

    data class SpacerGap(val height: Dp = 8.dp) : SectionDrawerEntry
}

@Composable
internal fun SectionDrawerScaffold(
    entries: List<SectionDrawerEntry>,
    modifier: Modifier = Modifier,
    gesturesEnabled: Boolean = true,
    footerEntry: SectionDrawerEntry.Nav? = null,
    drawerState: DrawerState = rememberDrawerState(DrawerValue.Closed),
    content: @Composable (openDrawer: () -> Unit, closeDrawer: () -> Unit) -> Unit,
) {
    val drawerGlass = remember { GlassState() }
    val outerScenes = LocalSceneGlass.current
    val sceneGlass = remember(outerScenes) { outerScenes + drawerGlass }
    val scope = rememberCoroutineScope()
    val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }
    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = gesturesEnabled,
        scrimColor = Color.Black.copy(alpha = 0.60f),
        modifier = modifier,
        drawerContent = {
            SectionDrawerContent(
                glass = drawerGlass,
                entries = entries,
                footerEntry = footerEntry,
                closeDrawer = closeDrawer,
            )
        },
    ) {
        Box(modifier = Modifier.fillMaxSize().glassRoot(drawerGlass)) {
            androidx.compose.runtime.CompositionLocalProvider(
                LocalSceneGlass provides sceneGlass,
            ) { content(openDrawer, closeDrawer) }
            BackHandler(enabled = drawerState.isOpen) {
                closeDrawer()
            }
        }
    }
}

@Composable
internal fun SectionTopBar(
    anchorId: String,
    navController: NavController,
    onOpenMenu: () -> Unit,
    onLogoClick: () -> Unit,
    onSearchClick: () -> Unit,
    searchDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val menuState = LocalMenuState.current
    val context = LocalContext.current
    val profilePicUri by rememberPreference(ProfilePicUriKey, defaultValue = "")
    val localProfileImageUrl = remember(profilePicUri) {
        val raw = profilePicUri.trim()
        when {
            raw.isEmpty() -> null
            raw.startsWith("content://") || raw.startsWith("file://") ||
                raw.startsWith("http://") || raw.startsWith("https://") -> raw
            else -> "file://$raw"
        }
    }
    val homeEntry = remember(navController) {
        runCatching { navController.getBackStackEntry(Screens.Home.route) }.getOrNull()
    }
    val accountImageUrl = if (homeEntry != null) {
        hiltViewModel<HomeViewModel>(homeEntry).accountImageUrl.collectAsState().value
    } else {
        val cookie by rememberPreference(InnerTubeCookieKey, defaultValue = "")
        produceState<String?>(initialValue = null, cookie) {
            value = if (cookie.isNotEmpty()) {
                CatalogBackend.accountInfo().getOrNull()?.thumbnailUrl
            } else {
                null
            }
        }.value
    }
    val resolvedAvatar = localProfileImageUrl ?: accountImageUrl
    val avatarRequest = remember(resolvedAvatar, context) {
        resolvedAvatar?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(true)
                .build()
        }
    }
    val (profileAnchorMod, openProfilePopup) = rememberProfilePopupAnchor(
        anchorId = anchorId,
        navController = navController,
        popupSheets = menuState,
        showEditHome = false,
    )
    val scrollTopLabel = stringResource(R.string.section_scroll_top)
    val profileLabel = stringResource(R.string.profile_label)
    val palette = LocalAppPalette.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onOpenMenu,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Menu,
                contentDescription = stringResource(R.string.section_menu),
                tint = tint,
                modifier = Modifier.size(24.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onLogoClick)
                .semantics { contentDescription = scrollTopLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberAppMarkPainter(videoHeader = true),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(28.dp),
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        IconButton(
            onClick = onSearchClick,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.search_outline),
                contentDescription = searchDescription,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = openProfilePopup)
                .semantics { contentDescription = profileLabel },
            contentAlignment = Alignment.Center,
        ) {
            if (avatarRequest != null) {
                AsyncImage(
                    model = avatarRequest,
                    placeholder = painterResource(R.drawable.person),
                    error = painterResource(R.drawable.person),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = profileAnchorMod
                        .size(30.dp)
                        .clip(CircleShape),
                )
            } else {
                Box(
                    modifier = profileAnchorMod
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(palette.pillTrack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.person),
                        contentDescription = null,
                        tint = tint.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionDrawerContent(
    glass: GlassState,
    entries: List<SectionDrawerEntry>,
    footerEntry: SectionDrawerEntry.Nav?,
    closeDrawer: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val appBarHeight = dnaBottomPadding()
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
                modifier = Modifier
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp + appBarHeight),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        painter = rememberAppMarkPainter(videoHeader = true),
                        contentDescription = "Dezzy",
                        tint = palette.primary,
                        modifier = Modifier.size(30.dp),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    entries.forEach { entry ->
                        when (entry) {
                            is SectionDrawerEntry.Nav -> SectionDrawerNavPill(
                                iconRes = entry.iconRes,
                                label = entry.label,
                                selected = entry.selected,
                                onClick = {
                                    closeDrawer()
                                    entry.onClick()
                                },
                            )
                            is SectionDrawerEntry.SectionLabel -> Text(
                                text = entry.label,
                                color = palette.faint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                            )
                            is SectionDrawerEntry.Sources -> SectionDrawerSourcesRow(entry.slot)
                            is SectionDrawerEntry.SpacerGap -> Spacer(modifier = Modifier.height(entry.height))
                        }
                    }
                }

                if (footerEntry != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    SectionDrawerNavPill(
                        iconRes = footerEntry.iconRes,
                        label = footerEntry.label,
                        selected = footerEntry.selected,
                        onClick = {
                            closeDrawer()
                            footerEntry.onClick()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionDrawerNavPill(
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
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick)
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
private fun SectionDrawerSourcesRow(slot: Slot) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.tune),
            contentDescription = null,
            tint = palette.primary,
            modifier = Modifier.size(22.dp),
        )
        CompositionLocalProvider(LocalContentColor provides palette.primary) {
            SectionSourcesButton(slot)
        }
    }
}
