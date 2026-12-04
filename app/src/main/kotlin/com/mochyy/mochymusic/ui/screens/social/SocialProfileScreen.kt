// SocialProfileScreen.kt: public profile, private profile and my profile (perfil-boceto 1, 2 and 3)

package com.mochyy.mochymusic.ui.screens.social

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.FollowState
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset

@Composable
fun SocialProfileScreen(navController: NavController, viewModel: SocialProfileViewModel = hiltViewModel()) {
    val pubkey by viewModel.pubkey.collectAsStateWithLifecycle()
    val user by viewModel.user.collectAsStateWithLifecycle()
    val followState by viewModel.followState.collectAsStateWithLifecycle()
    val theyRequested by viewModel.theyRequested.collectAsStateWithLifecycle()
    val blocked by viewModel.isBlocked.collectAsStateWithLifecycle()
    val friendCount by viewModel.friendCount.collectAsStateWithLifecycle()
    val muted by viewModel.isMuted.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current

    var confirmRemove by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var askBlock by remember { mutableStateOf(false) }

    val key = pubkey.orEmpty()
    val name = user?.name?.takeIf { it.isNotBlank() }
        ?: if (viewModel.isMe) stringResource(R.string.social_you) else stringResource(R.string.social_user_short, key.take(6))
    val isPrivate = user?.isPrivate == true
    // a private account shows only the basics until we are friends
    val locked = !viewModel.isMe && isPrivate && (followState == FollowState.NONE || followState == FollowState.REQUESTED)

    Box(Modifier.fillMaxSize().background(SocialColors.Ink)) {
        if (!viewModel.valid) {
            Text(
                stringResource(R.string.social_invalid_user),
                style = socialTextStyle(16),
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        } else {
            CoverMedia(key, user?.banner, user?.bannerVideo, Modifier.fillMaxWidth().height(460.dp))
            Box(Modifier.fillMaxWidth().height(460.dp).background(coverFade(0.25f)))

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = ltTopInset() + 64.dp, bottom = ltBottomInset() + 24.dp)
                    .padding(horizontal = 24.dp),
            ) {
                OfflineBanner(offline)
                Spacer(Modifier.height(if (offline) 12.dp else 0.dp))
                Spacer(Modifier.height(150.dp))
                SocialAvatar(
                    pubkey = key,
                    name = name,
                    picture = user?.picture,
                    size = 96.dp,
                    modifier = Modifier.border(3.dp, SocialColors.Ink, CircleShape),
                )
                Spacer(Modifier.height(12.dp))
                SocialHeading(name, size = 40)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    user?.handle?.let {
                        Text(it, style = socialTextStyle(15, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    PrivacyChip(isPrivate)
                }
                user?.about?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = socialTextStyle(16))
                }
                if (viewModel.isMe) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        pluralStringResource(R.plurals.social_friends_count, friendCount, friendCount),
                        style = socialTextStyle(16, FontWeight.Bold),
                    )
                }
                Spacer(Modifier.height(20.dp))

                if (viewModel.isMe) {
                    MyActions(navController, viewModel, onSignOut = { confirmSignOut = true })
                } else if (blocked) {
                    Text(stringResource(R.string.social_blocked_note), style = socialTextStyle(15, color = SocialColors.Soft))
                } else {
                    if (locked) LockedCard(pending = followState == FollowState.REQUESTED)
                    Spacer(Modifier.height(12.dp))
                    OtherActions(viewModel, name, followState, theyRequested, isPrivate, busy, onRemove = { confirmRemove = true })
                    Spacer(Modifier.height(8.dp))
                    SocialButton(
                        text = stringResource(R.string.social_message),
                        onClick = { navController.navigate(SocialRoutes.chat(key)) },
                        primary = false,
                        icon = R.drawable.chat_msg,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                notice?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(it),
                        style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
        SocialIconButton(
            icon = R.drawable.arrow_back,
            description = stringResource(R.string.social_back),
            onClick = { navController.popBackStack() },
            modifier = Modifier.padding(top = ltTopInset() + 8.dp, start = 16.dp),
        )
        if (viewModel.valid) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.align(Alignment.TopEnd).padding(top = ltTopInset() + 8.dp, end = 16.dp),
            ) {
                if (viewModel.isMe) {
                    SocialIconButton(R.drawable.globe, stringResource(R.string.social_feed_title), { navController.navigate(SocialRoutes.Feed) })
                    SocialIconButton(R.drawable.social_qr, stringResource(R.string.social_my_card), { navController.navigate(SocialRoutes.Card) })
                    SocialIconButton(R.drawable.settings, stringResource(R.string.social_settings_title), { navController.navigate(SocialRoutes.Settings) })
                } else {
                    SocialIconButton(R.drawable.more_vert, stringResource(R.string.social_more), { showMenu = true })
                }
            }
        }
    }

    if (showMenu) {
        ProfileMenuSheet(
            name = name,
            handle = user?.handle,
            pubkey = key,
            picture = user?.picture,
            state = followState,
            muted = muted,
            blocked = blocked,
            onDismiss = { showMenu = false },
            onShare = { user?.let { shareText(context, socialLink(it.npub)) } ?: shareText(context, socialLink(com.mochyy.mochymusic.p2p.crypto.Bech32.npub(key))) },
            onCard = { navController.navigate(SocialRoutes.cardOf(key)) },
            onMute = { viewModel.mute(!muted) },
            onRemove = { confirmRemove = true },
            onBlock = { askBlock = true },
            onUnblock = { viewModel.unblock() },
            onReport = { navController.navigate(SocialRoutes.report(key)) },
        )
    }
    if (askBlock) {
        ConfirmSheet(
            icon = R.drawable.social_block,
            title = stringResource(R.string.social_block_title, name),
            points = listOf(
                R.drawable.check to stringResource(R.string.social_block_1),
                R.drawable.check to stringResource(R.string.social_block_2),
                R.drawable.check to stringResource(R.string.social_block_3),
                R.drawable.globe to stringResource(R.string.social_block_4),
                R.drawable.lock to stringResource(R.string.social_block_5),
            ),
            confirm = stringResource(R.string.social_block),
            onConfirm = {
                askBlock = false
                viewModel.block()
            },
            onDismiss = { askBlock = false },
        )
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.social_remove_friend_title, name)) },
            text = { Text(stringResource(R.string.social_remove_friend_body)) },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; viewModel.removeFriend() }) { Text(stringResource(R.string.social_remove_friend)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.social_sign_out_title)) },
            text = { Text(stringResource(R.string.social_sign_out_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    viewModel.signOut { navController.popBackStack() }
                }) { Text(stringResource(R.string.social_sign_out_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
}

@Composable
private fun PrivacyChip(isPrivate: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .heightIn(min = 28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isPrivate) SocialColors.Peach else SocialColors.Glass)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Icon(
            painterResource(if (isPrivate) R.drawable.lock else R.drawable.globe),
            contentDescription = null,
            tint = if (isPrivate) Color(0xFF3A1A0A) else Color.White,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.size(5.dp))
        Text(
            stringResource(if (isPrivate) R.string.social_private else R.string.social_public),
            style = socialTextStyle(13, FontWeight.Bold, if (isPrivate) Color(0xFF3A1A0A) else Color.White),
        )
    }
}

@Composable
private fun LockedCard(pending: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(20.dp),
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(SocialColors.Peach), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.lock), contentDescription = null, tint = Color(0xFF3A1A0A), modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.social_private_title), style = socialTextStyle(18, FontWeight.ExtraBold))
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(if (pending) R.string.social_private_body_pending else R.string.social_private_body),
            style = socialTextStyle(14, color = SocialColors.Soft),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun MyActions(navController: NavController, viewModel: SocialProfileViewModel, onSignOut: () -> Unit) {
    SocialButton(
        text = stringResource(R.string.social_edit_profile),
        onClick = { navController.navigate(SocialRoutes.Edit) },
        icon = R.drawable.edit,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    SocialButton(
        text = stringResource(R.string.social_my_friends),
        onClick = { navController.navigate(SocialRoutes.Friends) },
        primary = false,
        icon = R.drawable.group,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    SocialButton(
        text = stringResource(R.string.social_my_chats),
        onClick = { navController.navigate(SocialRoutes.Chats) },
        primary = false,
        icon = R.drawable.chat_msg,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    SocialButton(
        text = stringResource(R.string.social_nearby_title),
        onClick = { navController.navigate(SocialRoutes.Nearby) },
        primary = false,
        icon = R.drawable.location_on,
        modifier = Modifier.fillMaxWidth(),
    )
    if (!viewModel.isBackedUp()) {
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.social_key_missing_backup), style = socialTextStyle(14, color = SocialColors.Peach))
        SocialTextButton(stringResource(R.string.social_key_missing_backup_action), { navController.navigate(SocialRoutes.Key) })
    }
    Spacer(Modifier.height(24.dp))
    SocialTextButton(stringResource(R.string.social_sign_out), onSignOut, color = SocialColors.Danger)
}

@Composable
private fun OtherActions(
    viewModel: SocialProfileViewModel,
    name: String,
    state: FollowState,
    theyRequested: Boolean,
    isPrivate: Boolean,
    busy: Boolean,
    onRemove: () -> Unit,
) {
    if (theyRequested) {
        Text(stringResource(R.string.social_wants_to_add, name), style = socialTextStyle(16, FontWeight.Bold))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SocialButton(stringResource(R.string.social_accept), { viewModel.approve() }, enabled = !busy, modifier = Modifier.weight(1f))
            SocialButton(stringResource(R.string.social_reject), { viewModel.reject() }, primary = false, enabled = !busy, modifier = Modifier.weight(1f))
        }
        return
    }
    when (state) {
        FollowState.FRIENDS -> SocialButton(
            stringResource(R.string.social_friends), onRemove, primary = false, icon = R.drawable.group, modifier = Modifier.fillMaxWidth(),
        )
        FollowState.FOLLOWING -> SocialButton(
            stringResource(R.string.social_following), onRemove, primary = false, icon = R.drawable.check, modifier = Modifier.fillMaxWidth(),
        )
        FollowState.REQUESTED -> {
            Text(stringResource(R.string.social_request_sent), style = socialTextStyle(16, FontWeight.Bold))
            Spacer(Modifier.height(8.dp))
            SocialButton(
                stringResource(R.string.social_cancel_request), { viewModel.cancelRequest() }, primary = false, enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        FollowState.NONE -> SocialButton(
            stringResource(if (isPrivate) R.string.social_send_request else R.string.social_add),
            { viewModel.add() },
            enabled = !busy,
            icon = R.drawable.add,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The three dots of somebody else's profile: share, card, mute, remove, then the two that cannot be undone in red. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ProfileMenuSheet(
    name: String,
    handle: String?,
    pubkey: String,
    picture: String?,
    state: FollowState,
    muted: Boolean,
    blocked: Boolean,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onCard: () -> Unit,
    onMute: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
    onUnblock: () -> Unit,
    onReport: () -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(),
        containerColor = Color(0xFF1A1A1C),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = ltBottomInset() + 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                SocialAvatar(pubkey, name, picture, 48.dp)
                Column {
                    Text(name, style = socialTextStyle(17, FontWeight.Bold))
                    handle?.let { Text(it, style = socialTextStyle(13, color = SocialColors.Soft)) }
                }
            }
            fun item(action: () -> Unit) = { onDismiss(); action() }
            SettingRow(stringResource(R.string.social_menu_share), icon = R.drawable.share, onClick = item(onShare))
            SettingRow(stringResource(R.string.social_menu_card), icon = R.drawable.social_qr, onClick = item(onCard))
            SettingRow(
                title = stringResource(if (muted) R.string.social_menu_unmute else R.string.social_menu_mute),
                description = stringResource(R.string.social_menu_mute_desc),
                icon = R.drawable.volume_off,
                onClick = item(onMute),
            )
            if (state == FollowState.FRIENDS || state == FollowState.FOLLOWING) {
                SettingRow(stringResource(R.string.social_remove_friend), icon = R.drawable.close, onClick = { onDismiss(); onRemove() })
            }
            if (blocked) {
                SettingRow(stringResource(R.string.social_unblock), icon = R.drawable.social_block, danger = true, onClick = item(onUnblock))
            } else {
                SettingRow(stringResource(R.string.social_block), icon = R.drawable.social_block, danger = true, onClick = item(onBlock))
            }
            SettingRow(stringResource(R.string.social_report_title), icon = R.drawable.social_flag, danger = true, onClick = item(onReport))
        }
    }
}
