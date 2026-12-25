// the profile page from the mock, the photo, the name in big type with the card number on its baseline, edit profile, then listening totals, what you've been playing, your playlists and the artists you play most, it opens out of the id card on the mochy page so the photo, name and number stay hidden untill the flying copies have landed on them

package com.mochyy.mochymusic.ui.screens.profile

import com.mochyy.mochymusic.social.SocialFeatures

import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.mochyy.mochymusic.ui.component.statusBarShade
import com.mochyy.mochymusic.ui.utils.stableStatusBars
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.ui.component.HomeCardCornerRadius
import com.mochyy.mochymusic.ui.component.HomeCardHighlight
import com.mochyy.mochymusic.ui.component.HomeCardSpacing
import com.mochyy.mochymusic.ui.component.HomeContentInset
import com.mochyy.mochymusic.ui.component.HomeCoverCard
import com.mochyy.mochymusic.ui.component.HomeSectionTitle
import com.mochyy.mochymusic.ui.component.LikedSongsThumbnail
import com.mochyy.mochymusic.ui.component.LocalMenuState
import com.mochyy.mochymusic.ui.component.LocalZoomOutOverlayState
import com.mochyy.mochymusic.ui.component.OdometerNumber
import com.mochyy.mochymusic.ui.component.PlaylistThumbnail
import com.mochyy.mochymusic.ui.component.homeCardSize
import com.mochyy.mochymusic.ui.menu.ArtistMenu
import com.mochyy.mochymusic.ui.menu.SongMenu
import com.mochyy.mochymusic.ui.screens.settings.figureSp
import com.mochyy.mochymusic.ui.screens.setup.onboarding.idCardName
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.utils.stableSystemBars
import com.mochyy.mochymusic.viewmodels.ListenTotal
import com.mochyy.mochymusic.viewmodels.UserProfileViewModel
import com.mochyy.mochymusic.i18n.appText

internal val ProfilePhotoSize = 98.dp
internal val ProfilePhotoGrey get() = ProfilePalette.let { if (it.isDark) Color(0xFF4F4F4F) else it.rowSelected }
private val ProfilePalette get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette

// both match the id card's name and number in weight and tracking so the copies flying between them are the same text at both ends only bigger or smaller
private val ProfileNameStyleCache = com.mochyy.mochymusic.ui.theme.headingTextStyle(
    TextStyle(fontWeight = FontWeight.Bold, fontSize = 60.sp, lineHeight = 1.1.em, letterSpacing = (-0.05).em),
)
internal val ProfileNameStyle: TextStyle
    get() = ProfileNameStyleCache.current().copy(color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.primary)

internal val ProfileTagStyle get() = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.SemiBold,
    fontSize = 11.sp,
    letterSpacing = (-0.05).em,
    color = if (ProfilePalette.isDark) Color(0xFFB5B5B5) else ProfilePalette.secondary,
)

internal fun profileTag(cardNumber: String) = appText(R.string.txt_profile_usr_tag, cardNumber)

private val NameTagGap = 10.dp
private val PillGrey: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.chip
private val DividerGrey: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.divider
private val ListensCardGrey: Color get() = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.card
private val FigureGrey get() = if (ProfilePalette.isDark) Color(0xFF707070) else ProfilePalette.secondary

private val EmptyStyleCache = com.mochyy.mochymusic.ui.theme.globalTextStyle(
    TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp),
)
private val EmptyStyle: TextStyle
    get() = EmptyStyleCache.current().copy(color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.faint)

@Composable
internal fun UserProfilePage(
    state: ProfileMorphState,
    username: String,
    photo: Any?,
    cardNumber: String,
    nameStyle: TextStyle,
    navController: NavController,
    viewModel: UserProfileViewModel,
) {
    val popup = LocalZoomOutOverlayState.current
    val statusBarTop = WindowInsets.stableSystemBars.asPaddingValues().calculateTopPadding()
    val name = idCardName(username)
    val openEditor = {
        popup.showEditProfileSheet(
            currentName = username,
            currentPhoto = photo,
            onOpenSocialWelcome = if (SocialFeatures.Enabled) ({ navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Welcome) }) else null,
        )
    }

    val socialPubkey by viewModel.socialPubkey.collectAsState()
    val socialProfile by viewModel.socialProfile.collectAsState()
    val localCover = rememberLocalProfileCover().takeIf { socialPubkey == null }
    val coverImage = socialProfile?.banner ?: localCover?.image
    val coverVideo = socialProfile?.bannerVideo ?: localCover?.video
    val followersCount by viewModel.socialFollowersCount.collectAsState()
    val followingCount by viewModel.socialFollowingCount.collectAsState()
    val unreadChats by viewModel.unreadChats.collectAsState()
    val privacy by viewModel.privacy.collectAsState()
    val myPosts by viewModel.myPosts.collectAsState()

    LaunchedEffect(socialPubkey) {
        if (socialPubkey != null) viewModel.refreshSocialProfile()
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, socialPubkey) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && socialPubkey != null) {
                viewModel.refreshSocialProfile()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedTab by rememberSaveable(socialPubkey) {
        mutableIntStateOf(if (myPosts.isNotEmpty()) 0 else 1)
    }
    var userPickedTab by rememberSaveable(socialPubkey) { mutableStateOf(false) }
    LaunchedEffect(myPosts.isNotEmpty(), socialPubkey) {
        if (!userPickedTab && socialPubkey != null) {
            selectedTab = if (myPosts.isNotEmpty()) 0 else 1
        }
    }

    var showMenu by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val pageBg = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.page

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarShade(pageBg, WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding())
                .verticalScroll(rememberScrollState()),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarTop + 64.dp + ProfilePhotoSize),
            ) {
                if (!coverImage.isNullOrBlank() || !coverVideo.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(statusBarTop + 64.dp + ProfilePhotoSize / 2f),
                    ) {
                        com.mochyy.mochymusic.ui.screens.social.FadedCoverMedia(
                            pubkey = socialPubkey.orEmpty(),
                            imageUrl = coverImage,
                            videoUrl = coverVideo,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = HomeContentInset)
                        .size(ProfilePhotoSize)
                        .onPlaced { state.target.photo = it }
                        .landedOnly(state)
                        .clip(CircleShape)
                        .then(
                            if (socialPubkey != null || localCover != null) Modifier.border(4.dp, pageBg, CircleShape) else Modifier,
                        )
                        .background(ProfilePhotoGrey)
                        .clickable(onClick = openEditor),
                ) {
                    if (photo != null) {
                        AsyncImage(
                            model = photo,
                            contentDescription = stringResource(R.string.profile_picture_cd),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            NameLine(
                modifier = Modifier.padding(horizontal = HomeContentInset),
                name = {
                    Text(
                        text = name,
                        style = nameStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { state.target.nameLayout = it },
                        modifier = Modifier
                            .onPlaced { state.target.name = it }
                            .landedOnly(state),
                    )
                },
                tag = {
                    Text(
                        text = stringResource(R.string.profile_tag, cardNumber),
                        style = ProfileTagStyle,
                        maxLines = 1,
                        softWrap = false,
                        onTextLayout = { state.target.numberLayout = it },
                        modifier = Modifier
                            .onPlaced { state.target.number = it }
                            .landedOnly(state),
                    )
                },
            )
            if (!SocialFeatures.Enabled) {
                socialProfile?.about?.takeIf { it.isNotBlank() }?.let { bio ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = bio,
                        color = ProfilePalette.secondary,
                        modifier = Modifier.padding(horizontal = HomeContentInset).reveal(state, row = 0),
                    )
                }
            }
            if (SocialFeatures.Enabled && socialPubkey != null) {
                Spacer(Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    modifier = Modifier
                        .padding(horizontal = HomeContentInset)
                        .reveal(state, row = 0),
                ) {
                    ProfileStat(count = myPosts.size, label = stringResource(R.string.profile_posts_tab))
                    ProfileStat(count = followersCount, label = stringResource(R.string.profile_followers_tab))
                    ProfileStat(count = followingCount, label = stringResource(R.string.profile_following_tab))
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = HomeContentInset)
                    .reveal(state, row = 0),
            ) {
                EditProfilePill(onClick = openEditor)
                if (SocialFeatures.Enabled && socialPubkey != null && privacy.isPrivate) {
                    PrivateAccountPill()
                }
            }

            if (!SocialFeatures.Enabled || socialPubkey != null) {
                Spacer(Modifier.height(22.dp))
                ProfileTabsRow(
                    selected = if (SocialFeatures.Enabled) selectedTab else 0,
                    onSelect = {
                        userPickedTab = true
                        selectedTab = it
                    },
                    modifier = Modifier.reveal(state, row = 1),
                )
                androidx.compose.animation.AnimatedContent(
                    targetState = if (SocialFeatures.Enabled) selectedTab else 1,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (androidx.compose.animation.slideInHorizontally { dir * it / 4 } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220))) togetherWith
                            (androidx.compose.animation.slideOutHorizontally { -dir * it / 4 } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180)))
                    },
                    label = "profileTab",
                ) { tab ->
                    Column(Modifier.fillMaxWidth()) {
                        if (SocialFeatures.Enabled && tab == 0) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = HomeContentInset)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(com.mochyy.mochymusic.ui.theme.AppThemeState.palette.pillActiveBg)
                                    .clickable { navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Compose) }
                                    .padding(vertical = 12.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.add),
                                    contentDescription = null,
                                    tint = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.pillActiveText,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.social_compose_title),
                                    color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.pillActiveText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            ProfilePostsGrid(
                                posts = myPosts,
                                onOpenPost = { postId -> navController.navigate("social/post/$postId") },
                            )
                        } else {
                            Spacer(Modifier.height(24.dp))
                            ListensRow(state, viewModel, onOpenStats = { navController.navigate("stats") })
                            Spacer(Modifier.height(30.dp))
                            RecentSection(state, viewModel, navController)
                            Spacer(Modifier.height(24.dp))
                            PlaylistsSection(state, viewModel, navController)
                            Spacer(Modifier.height(24.dp))
                            ArtistsSection(state, viewModel, navController)
                        }
                    }
                }
            } else if (SocialFeatures.Enabled) {
                Spacer(Modifier.height(28.dp))
                CreateSocialProfileCard(
                    onClick = { navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Welcome) },
                    modifier = Modifier
                        .padding(horizontal = HomeContentInset)
                        .reveal(state, row = 1),
                )
                Spacer(Modifier.height(24.dp))
                Box(
                    modifier = Modifier
                        .reveal(state, row = 1)
                        .padding(horizontal = 30.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(DividerGrey),
                )
                Spacer(Modifier.height(24.dp))
                ListensRow(state, viewModel, onOpenStats = { navController.navigate("stats") })
                Spacer(Modifier.height(30.dp))
                RecentSection(state, viewModel, navController)
                Spacer(Modifier.height(24.dp))
                PlaylistsSection(state, viewModel, navController)
                Spacer(Modifier.height(24.dp))
                ArtistsSection(state, viewModel, navController)
            }
            // room to scroll the last row clear of the mini player and the nav bar
            Spacer(Modifier.height(180.dp))
        }

        if (SocialFeatures.Enabled && socialPubkey != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = statusBarTop + 12.dp, end = 16.dp),
            ) {
                com.mochyy.mochymusic.ui.screens.social.SocialIconButton(
                    icon = R.drawable.globe,
                    description = stringResource(R.string.social_feed_title),
                    onClick = { navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Feed) },
                )
                Box {
                    com.mochyy.mochymusic.ui.screens.social.SocialIconButton(
                        icon = R.drawable.social_messages,
                        description = stringResource(R.string.social_chats_title),
                        onClick = { navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Chats) },
                    )
                    if (unreadChats > 0) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(com.mochyy.mochymusic.ui.screens.social.SocialColors.Peach),
                        ) {
                            Text(
                                text = if (unreadChats > 9) "9+" else unreadChats.toString(),
                                style = com.mochyy.mochymusic.ui.screens.social.socialTextStyle(11, FontWeight.Bold, Color.Black),
                            )
                        }
                    }
                }
                Box {
                    com.mochyy.mochymusic.ui.screens.social.SocialIconButton(
                        icon = R.drawable.more_vert,
                        description = stringResource(R.string.social_more),
                        onClick = { showMenu = true },
                    )
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        containerColor = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.menuSurface,
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.social_my_card)) },
                            onClick = {
                                showMenu = false
                                navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Card)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.social_settings_title)) },
                            onClick = {
                                showMenu = false
                                navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Settings)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.social_privacy_title)) },
                            onClick = {
                                showMenu = false
                                navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Privacy)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.social_liked_title)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.favorite),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showMenu = false
                                navController.navigate(com.mochyy.mochymusic.ui.screens.social.SocialRoutes.Liked)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.social_sign_out), color = com.mochyy.mochymusic.ui.screens.social.SocialColors.Danger) },
                            onClick = {
                                showMenu = false
                                confirmSignOut = true
                            },
                        )
                    }
                }
            }
        }
    }

    if (SocialFeatures.Enabled && confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.social_sign_out_title)) },
            text = { Text(stringResource(R.string.social_sign_out_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        viewModel.signOutSocial()
                    },
                ) {
                    Text(stringResource(R.string.social_sign_out_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) {
                    Text(stringResource(R.string.social_cancel))
                }
            },
        )
    }
}

/** Hidden until the flying copy of this part has landed on it. */
private fun Modifier.landedOnly(state: ProfileMorphState): Modifier = graphicsLayer {
    alpha = if (state.isOpen) 1f else 0f
}

/** The name with the card number on its baseline beside it, or tucked under it when there isn't room. */
@Composable
private fun NameLine(
    name: @Composable () -> Unit,
    tag: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf(name, tag), modifier = modifier) { (nameMeasurables, tagMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val namePlaceable = nameMeasurables.first().measure(loose)
        val tagPlaceable = tagMeasurables.first().measure(loose)
        val gap = NameTagGap.roundToPx()
        val nameBaseline = namePlaceable[FirstBaseline].takeIf { it != AlignmentLine.Unspecified } ?: namePlaceable.height
        val tagBaseline = tagPlaceable[FirstBaseline].takeIf { it != AlignmentLine.Unspecified } ?: tagPlaceable.height

        if (namePlaceable.width + gap + tagPlaceable.width <= constraints.maxWidth) {
            val nameY = (tagBaseline - nameBaseline).coerceAtLeast(0)
            val tagY = nameY + nameBaseline - tagBaseline
            val height = maxOf(nameY + namePlaceable.height, tagY + tagPlaceable.height)
            layout(constraints.maxWidth, height) {
                namePlaceable.place(0, nameY)
                tagPlaceable.place(namePlaceable.width + gap, tagY)
            }
        } else {
            layout(constraints.maxWidth, namePlaceable.height + tagPlaceable.height) {
                namePlaceable.place(0, 0)
                tagPlaceable.place(0, namePlaceable.height)
            }
        }
    }
}

@Composable
private fun EditProfilePill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.profile_edit_button),
        style = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.5.sp,
            letterSpacing = (-0.03).em,
            color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.primary,
        ),
        modifier = modifier
            .clip(CircleShape)
            .background(PillGrey)
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp),
    )
}

// ---- Total listens ----------------------------------------------------------------------------

@Composable
private fun ListensRow(state: ProfileMorphState, viewModel: UserProfileViewModel, onOpenStats: () -> Unit) {
    val totals by viewModel.listens.collectAsState()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // the next card peeks in from the right, so it's clear the row scrolls
        val cardWidth = (maxWidth - HomeContentInset - 66.dp).coerceIn(240.dp, 380.dp)
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = HomeContentInset),
        ) {
            (totals ?: ListenTotal.Placeholder).forEachIndexed { index, total ->
                ListensCard(
                    total = total,
                    width = cardWidth,
                    onClick = onOpenStats,
                    modifier = Modifier.reveal(state, row = 2, order = index),
                )
            }
        }
    }
}

@Composable
private fun ListensCard(total: ListenTotal, width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (timeValue, timeUnit) = total.timeFigure()
    Column(
        modifier = modifier
            .width(width)
            .clip(RoundedCornerShape(18.dp))
            .background(ListensCardGrey)
            .clickable(onClick = onClick)
            .padding(start = 22.dp, end = 16.dp, top = 18.dp, bottom = 14.dp),
    ) {
        Row {
            Text(
                text = stringResource(R.string.profile_total_listens),
                style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = (-0.04).em, color = com.mochyy.mochymusic.ui.theme.AppThemeState.palette.primary),
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = total.label,
                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, color = if (ProfilePalette.isDark) Color(0xFF8A8A8A) else ProfilePalette.secondary),
                modifier = Modifier.alignByBaseline(),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row {
            ListensFigure(total.songs.toString(), pluralStringResource(R.plurals.profile_unit_songs, total.songs), Modifier.weight(1f))
            ListensFigure(timeValue, timeUnit, Modifier.weight(1f))
        }
    }
}

/** A big grey number with its unit. Long numbers step down a size so the unit keeps its room. */
@Composable
private fun ListensFigure(value: String, unit: String, modifier: Modifier = Modifier) {
    val k = when {
        value.length >= 5 -> 0.7f
        value.length == 4 -> 0.8f
        value.length == 3 -> 0.9f
        else -> 1f
    }
    Row(verticalAlignment = Alignment.Bottom, modifier = modifier) {
        OdometerNumber(
            value = value,
            fontSize = figureSp(46f * k),
            fontWeight = FontWeight.Bold,
            fontFamily = InterFontFamily,
            color = FigureGrey,
            letterSpacing = (-2).sp,
        )
        Text(
            text = unit,
            style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = figureSp(19f * k), letterSpacing = (-0.6).sp, color = FigureGrey),
            maxLines = 1,
            modifier = Modifier.padding(start = 4.dp, bottom = (7 * k).dp),
        )
    }
}

/** "26 Hours", or "42 Mins" while it's still under an hour. */
@Composable
private fun ListenTotal.timeFigure(): Pair<String, String> {
    val minutes = playTimeMs / 60_000L
    if (minutes < 60) return minutes.toString() to pluralStringResource(R.plurals.profile_unit_minutes, minutes.toInt())
    val hours = minutes / 60
    return hours.toString() to pluralStringResource(R.plurals.profile_unit_hours, hours.toInt())
}

// ---- Rows of covers ---------------------------------------------------------------------------

/** A titled row of covers, the same cards and spacing as Home. */
@Composable
private fun <T> ProfileSection(
    title: String,
    state: ProfileMorphState,
    row: Int,
    items: List<T>?,
    key: (T) -> Any,
    emptyText: String,
    card: @Composable (item: T, order: Int) -> Unit,
) {
    HomeSectionTitle(title = title, modifier = Modifier.reveal(state, row))
    when {
        // not loaded yet: hold the row's height so nothing under it jumps when it arrives
        items == null -> Spacer(Modifier.height(homeCardSize() + 44.dp))
        items.isEmpty() -> Text(
            text = emptyText,
            style = EmptyStyle,
            modifier = Modifier
                .reveal(state, row, order = 1)
                .padding(horizontal = HomeContentInset, vertical = 6.dp),
        )
        else -> LazyRow(
            contentPadding = PaddingValues(horizontal = HomeContentInset),
            horizontalArrangement = Arrangement.spacedBy(HomeCardSpacing),
        ) {
            itemsIndexed(items, key = { _, item -> key(item) }) { index, item -> card(item, index) }
        }
    }
}

@Composable
private fun RecentSection(state: ProfileMorphState, viewModel: UserProfileViewModel, navController: NavController) {
    val songs by viewModel.recentSongs.collectAsState()
    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playing by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()

    ProfileSection(
        title = stringResource(R.string.profile_listening_to),
        state = state,
        row = 3,
        items = songs,
        key = { it.id },
        emptyText = stringResource(R.string.profile_recent_empty),
    ) { song, order ->
        val active = song.id == playing?.id
        HomeCoverCard(
            title = song.title,
            subtitle = song.artists.joinToString(", ") { it.name },
            thumbnailUrl = song.thumbnailUrl,
            isActive = active,
            isPlaying = active && isPlaying,
            modifier = Modifier
                .reveal(state, row = 3, order = order)
                .combinedClickable(
                    interactionSource = null,
                    indication = HomeCardHighlight,
                    onClick = {
                        if (song.id == playing?.id) {
                            playerConnection.togglePlayPause()
                        } else {
                            playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                            SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
                        }
                    },
                ),
        )
    }
}

@Composable
private fun PlaylistsSection(state: ProfileMorphState, viewModel: UserProfileViewModel, navController: NavController) {
    val playlists by viewModel.playlists.collectAsState()
    val likedCount by viewModel.likedCount.collectAsState()
    // Liked always comes first, with its own cover; null stands for it in the row
    val entries = remember(playlists) { playlists?.let { listOf<Playlist?>(null) + it } }
    val shape = RoundedCornerShape(HomeCardCornerRadius)

    ProfileSection(
        title = stringResource(R.string.profile_your_playlists),
        state = state,
        row = 4,
        items = entries,
        key = { it?.id ?: "liked" },
        emptyText = "",
    ) { playlist, order ->
        val songCount = playlist?.songCount ?: likedCount
        HomeCoverCard(
            title = playlist?.title ?: stringResource(R.string.liked_songs),
            subtitle = pluralStringResource(R.plurals.n_song, songCount, songCount),
            thumbnailUrl = playlist?.thumbnails?.firstOrNull(),
            sharedElementKey = "playlist-${playlist?.id ?: "liked"}",
            cover = { size ->
                if (playlist == null) {
                    LikedSongsThumbnail(size = size, shape = shape)
                } else {
                    PlaylistThumbnail(
                        thumbnails = playlist.thumbnails,
                        size = size,
                        shape = shape,
                        placeHolder = {
                            Icon(
                                painter = painterResource(R.drawable.queue_music),
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(size / 3),
                            )
                        },
                    )
                }
            },
            modifier = Modifier
                .reveal(state, row = 4, order = order)
                .clickable(
                    interactionSource = null,
                    indication = HomeCardHighlight,
                    onClick = {
                        navController.navigate(if (playlist == null) "auto_playlist/liked" else "local_playlist/${playlist.id}")
                    },
                ),
        )
    }
}

@Composable
private fun ArtistsSection(state: ProfileMorphState, viewModel: UserProfileViewModel, navController: NavController) {
    val artists by viewModel.topArtists.collectAsState()
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    ProfileSection(
        title = stringResource(R.string.profile_top_artists),
        state = state,
        row = 5,
        items = artists,
        key = { it.id },
        emptyText = stringResource(R.string.profile_top_artists_empty),
    ) { artist, order ->
        HomeCoverCard(
            title = artist.title,
            subtitle = null,
            thumbnailUrl = artist.thumbnailUrl,
            circular = true,
            modifier = Modifier
                .reveal(state, row = 5, order = order)
                .combinedClickable(
                    interactionSource = null,
                    indication = HomeCardHighlight,
                    onClick = { navController.navigate("artist/${artist.id}") },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                            ArtistMenu(originalArtist = artist, coroutineScope = scope, onDismiss = menuState::dismiss)
                        }
                    },
                ),
        )
    }
}

@Composable
private fun ProfileStat(count: Int, label: String) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    Column {
        Text(
            text = count.toString(),
            style = TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = palette.primary,
            ),
        )
        Text(
            text = label,
            style = TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                color = palette.secondary,
            ),
        )
    }
}

@Composable
private fun PrivateAccountPill() {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(PillGrey)
            .padding(horizontal = 13.dp, vertical = 8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.lock),
            contentDescription = null,
            tint = palette.primary,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = stringResource(R.string.profile_private_pill),
            style = TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.5.sp,
                letterSpacing = (-0.03).em,
                color = palette.primary,
            ),
        )
    }
}

@Composable
private fun ProfileTabsRow(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    val icons = if (SocialFeatures.Enabled) listOf(R.drawable.grid_view, R.drawable.star) else listOf(R.drawable.star)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            icons.forEachIndexed { index, iconRes ->
                val isSelected = selected == index
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (SocialFeatures.Enabled) Modifier.clickable { onSelect(index) } else Modifier)
                        .padding(top = 10.dp),
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = if (isSelected) palette.primary else palette.faint,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (isSelected) palette.primary else Color.Transparent),
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(DividerGrey),
        )
    }
}

@Composable
private fun ProfilePostsGrid(
    posts: List<com.mochyy.mochymusic.social.SocialPost>,
    onOpenPost: (String) -> Unit,
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    if (posts.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HomeContentInset, vertical = 48.dp),
        ) {
            Text(
                text = stringResource(R.string.profile_posts_empty),
                style = EmptyStyle,
            )
        }
        return
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        posts.chunked(3).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                row.forEach { post ->
                    val thumb = post.song?.thumbnail
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .background(palette.card)
                            .clickable { onOpenPost(post.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!thumb.isNullOrBlank()) {
                            AsyncImage(
                                model = thumb,
                                contentDescription = post.song.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = post.text,
                                style = TextStyle(
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = palette.primary,
                                ),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
                repeat(3 - row.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CreateSocialProfileCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.profile_create_social),
            style = TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = palette.primary,
            ),
        )
        Icon(
            painter = painterResource(R.drawable.chevron_right_px),
            contentDescription = null,
            tint = palette.secondary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
fun UserProfileScreenRoute(
    navController: NavController,
    viewModel: UserProfileViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel(),
) {
    val (localUsername) = com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.UsernameKey, "")
    val (profilePicUri) = com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.ProfilePicUriKey, "")
    val (cardNumber) = com.mochyy.mochymusic.utils.rememberPreference(com.mochyy.mochymusic.constants.ProfileCardNumberKey, "")
    val photo: Any? = remember(profilePicUri) {
        profilePicUri.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else "file://$it" }
    }
    val morphScope = rememberCoroutineScope()
    val state = remember { ProfileMorphState(startOpen = true, scope = morphScope) }
    val statusBarTop = WindowInsets.stableSystemBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(com.mochyy.mochymusic.ui.theme.AppThemeState.palette.page),
    ) {
        UserProfilePage(
            state = state,
            username = localUsername,
            photo = photo,
            cardNumber = cardNumber.ifBlank { "0000000000" },
            nameStyle = ProfileNameStyle,
            navController = navController,
            viewModel = viewModel,
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = statusBarTop + 12.dp, start = 16.dp),
        ) {
            com.mochyy.mochymusic.ui.screens.social.SocialIconButton(
                icon = R.drawable.arrow_back,
                description = stringResource(R.string.social_back),
                onClick = { navController.popBackStack() },
            )
        }
    }
}
