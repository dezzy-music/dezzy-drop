// SocialFriendsScreens.kt: Friends list, Add someone (search, QR, link), Requests, Blocked / Muted lists, the scanner and the Home card
// (social-boceto 6, 8, 10 and cuentas-boceto 1, 6)

package com.mochyy.mochymusic.ui.screens.social

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.p2p.crypto.Bech32
import com.mochyy.mochymusic.social.FollowState
import com.mochyy.mochymusic.ui.screens.connect.ConnectScanScreen

/** What a scanned QR or a pasted text means for the social network: a person's key (as `npub`), or null. */
internal fun parseSocialPerson(text: String): String? {
    val trimmed = text.trim()
    val fromLink = runCatching { Uri.parse(trimmed).getQueryParameter("npub") }.getOrNull()
    return Bech32.parsePublicKey(fromLink ?: trimmed)?.let { Bech32.npub(it) }
}

// ───────────────────────────── Scanner ─────────────────────────────

/** Reuses Connect's camera reader, but accepts a Dezzy social card (link or npub) and hands it back to Add. */
@Composable
fun SocialScanScreen(navController: NavController) {
    ConnectScanScreen(
        navController = navController,
        title = stringResource(R.string.social_scan_title),
        accept = ::parseSocialPerson,
        resultKey = SocialRoutes.ScannedKey,
        prompt = stringResource(R.string.social_scan_prompt),
        hint = stringResource(R.string.social_scan_hint),
    )
}

// ───────────────────────────── Friends ─────────────────────────────

@Composable
fun SocialFriendsScreen(navController: NavController, viewModel: SocialNetworkViewModel = hiltViewModel()) {
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val incoming by viewModel.incoming.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()

    SocialPage(
        title = stringResource(R.string.social_friends_title),
        onBack = { navController.popBackStack() },
        trailing = {
            SocialIconButton(R.drawable.search_outline, stringResource(R.string.social_search_people), { navController.navigate(SocialRoutes.Add) })
            SocialIconButton(R.drawable.add, stringResource(R.string.social_add_someone), { navController.navigate(SocialRoutes.Add) })
        },
    ) {
        OfflineBanner(offline)
        // the first request waits on top, with a tick and an X (all of them are in Requests)
        incoming.firstOrNull()?.let { request ->
            val user = profiles[request.pubkey]
            val name = user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_user_short, request.pubkey.take(6))
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF3B2A5C))
                    .clickable { navController.navigate(SocialRoutes.Requests) }
                    .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            ) {
                SocialAvatar(request.pubkey, name, user?.picture, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(name, style = socialTextStyle(16, FontWeight.Bold))
                    Text(stringResource(R.string.social_wants_to_add_short), style = socialTextStyle(13, color = SocialColors.Soft))
                }
                SocialRoundIcon(R.drawable.close, stringResource(R.string.social_reject), { viewModel.reject(request.pubkey) })
                SocialRoundIcon(R.drawable.check, stringResource(R.string.social_accept), { viewModel.approve(request.pubkey) }, enabled = request.pubkey !in busy)
            }
            if (incoming.size > 1) {
                SocialTextButton(
                    pluralStringResource(R.plurals.social_requests_more, incoming.size - 1, incoming.size - 1),
                    { navController.navigate(SocialRoutes.Requests) },
                )
            }
        }
        SocialSectionLabel(stringResource(R.string.social_friends_all))
        if (friends.isEmpty()) {
            Text(stringResource(R.string.social_friends_empty), style = socialTextStyle(15, color = SocialColors.Soft), modifier = Modifier.padding(vertical = 8.dp))
            SocialButton(stringResource(R.string.social_add_someone), { navController.navigate(SocialRoutes.Add) }, icon = R.drawable.add, modifier = Modifier.fillMaxWidth())
        }
        friends.forEach { key ->
            PersonRow(key, profiles[key], onClick = { navController.navigate(SocialRoutes.user(key)) })
        }
        notice?.let { NoticeLine(it) }
    }
}

@Composable
internal fun NoticeLine(res: Int) {
    Text(
        stringResource(res),
        style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach),
        modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

// ───────────────────────────── Add someone ─────────────────────────────

@Composable
fun SocialAddScreen(navController: NavController, viewModel: SocialNetworkViewModel = hiltViewModel()) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val searching by viewModel.searching.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val following by viewModel.following.collectAsStateWithLifecycle()
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val outgoing by viewModel.outgoing.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    // a card scanned a moment ago comes back through this screen's saved state
    val handle = remember { navController.currentBackStackEntry?.savedStateHandle }
    val scanned by (handle?.getStateFlow<String?>(SocialRoutes.ScannedKey, null) ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) })
        .collectAsStateWithLifecycle()
    LaunchedEffect(scanned) {
        scanned?.let {
            viewModel.search(it)
            handle?.set(SocialRoutes.ScannedKey, null)
        }
    }

    SocialPage(
        title = stringResource(R.string.social_add_title),
        onBack = { navController.popBackStack() },
        trailing = {
            SocialIconButton(R.drawable.social_qr, stringResource(R.string.social_my_card), { navController.navigate(SocialRoutes.Card) })
        },
    ) {
        Text(stringResource(R.string.social_add_hint), style = socialTextStyle(15, color = SocialColors.Soft), modifier = Modifier.padding(bottom = 12.dp))
        SocialButton(
            stringResource(R.string.social_scan),
            { navController.navigate(SocialRoutes.Scan) },
            icon = R.drawable.social_qr,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        SocialButton(
            stringResource(R.string.social_nearby_title),
            { navController.navigate(SocialRoutes.Nearby) },
            primary = false,
            icon = R.drawable.location_on,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        TextField(
            value = query,
            onValueChange = { viewModel.search(it) },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.social_search_hint), style = socialTextStyle(15, color = SocialColors.Soft)) },
            leadingIcon = { Icon(painterResource(R.drawable.search_outline), contentDescription = null, tint = SocialColors.Soft) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.search(query) }),
            textStyle = socialTextStyle(16),
            shape = RoundedCornerShape(26.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SocialColors.Field,
                unfocusedContainerColor = SocialColors.Field,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = Color.White,
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        )
        SocialTextButton(
            stringResource(R.string.social_paste_link),
            { clipboard.getText()?.text?.let { viewModel.search(it.trim()) } },
        )
        Spacer(Modifier.height(8.dp))
        when {
            searching -> Text(
                stringResource(R.string.social_searching),
                style = socialTextStyle(15, color = SocialColors.Soft),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            results != null && results!!.isEmpty() -> Text(
                stringResource(R.string.social_search_none),
                style = socialTextStyle(15, color = SocialColors.Soft),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        results.orEmpty().forEach { user ->
            val state = when {
                user.pubkey in friends -> FollowState.FRIENDS
                user.pubkey in following -> FollowState.FOLLOWING
                outgoing.any { it.pubkey == user.pubkey } -> FollowState.REQUESTED
                else -> FollowState.NONE
            }
            PersonRow(
                pubkey = user.pubkey,
                user = user,
                note = if (user.isPrivate) stringResource(R.string.social_private) else null,
                onClick = { navController.navigate(SocialRoutes.user(user.pubkey)) },
            ) {
                when (state) {
                    FollowState.FRIENDS -> SocialPill(stringResource(R.string.social_friends), {}, enabled = false)
                    FollowState.FOLLOWING -> SocialPill(stringResource(R.string.social_following), {}, enabled = false)
                    FollowState.REQUESTED -> SocialPill(stringResource(R.string.social_request_sent_short), {}, enabled = false)
                    FollowState.NONE -> SocialPill(
                        stringResource(if (user.isPrivate) R.string.social_send_request else R.string.social_add),
                        { viewModel.add(user.pubkey) },
                        primary = true,
                        enabled = user.pubkey !in busy,
                    )
                }
            }
        }
        notice?.let { NoticeLine(it) }
    }
}

// ───────────────────────────── Requests ─────────────────────────────

@Composable
fun SocialRequestsScreen(navController: NavController, viewModel: SocialNetworkViewModel = hiltViewModel()) {
    val incoming by viewModel.incoming.collectAsStateWithLifecycle()
    val outgoing by viewModel.outgoing.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()

    SocialPage(title = stringResource(R.string.social_requests_title), onBack = { navController.popBackStack() }) {
        if (incoming.isEmpty() && outgoing.isEmpty()) {
            Text(stringResource(R.string.social_requests_empty), style = socialTextStyle(15, color = SocialColors.Soft), modifier = Modifier.padding(top = 16.dp))
        }
        if (incoming.isNotEmpty()) {
            SocialSectionLabel(stringResource(R.string.social_requests_incoming, incoming.size))
            incoming.forEach { request ->
                PersonRow(
                    pubkey = request.pubkey,
                    user = profiles[request.pubkey],
                    note = relativeTime(request.createdAt),
                    onClick = { navController.navigate(SocialRoutes.user(request.pubkey)) },
                ) {
                    SocialPill(stringResource(R.string.social_accept), { viewModel.approve(request.pubkey) }, primary = true, enabled = request.pubkey !in busy)
                    SocialRoundIcon(R.drawable.close, stringResource(R.string.social_reject), { viewModel.reject(request.pubkey) })
                }
            }
        }
        if (outgoing.isNotEmpty()) {
            SocialSectionLabel(stringResource(R.string.social_requests_sent))
            outgoing.forEach { request ->
                PersonRow(
                    pubkey = request.pubkey,
                    user = profiles[request.pubkey],
                    note = relativeTime(request.createdAt),
                    onClick = { navController.navigate(SocialRoutes.user(request.pubkey)) },
                ) {
                    SocialPill(stringResource(R.string.social_cancel), { viewModel.cancel(request.pubkey) }, enabled = request.pubkey !in busy)
                }
            }
        }
        if (incoming.isNotEmpty()) {
            Text(
                stringResource(R.string.social_requests_silent),
                style = socialTextStyle(13, color = SocialColors.Soft),
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        notice?.let { NoticeLine(it) }
    }
}

// ───────────────────────────── Blocked and muted ─────────────────────────────

@Composable
fun SocialPeopleListScreen(navController: NavController, blocked: Boolean, viewModel: SocialNetworkViewModel = hiltViewModel()) {
    val blockedSet by viewModel.blocked.collectAsStateWithLifecycle()
    val mutedSet by viewModel.muted.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val people = (if (blocked) blockedSet else mutedSet).toList()

    SocialPage(
        title = stringResource(if (blocked) R.string.social_blocked_title else R.string.social_muted_title),
        onBack = { navController.popBackStack() },
    ) {
        if (people.isEmpty()) {
            Text(
                stringResource(if (blocked) R.string.social_blocked_empty else R.string.social_muted_empty),
                style = socialTextStyle(15, color = SocialColors.Soft),
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        people.forEach { key ->
            PersonRow(key, profiles[key], onClick = { navController.navigate(SocialRoutes.user(key)) }) {
                SocialPill(
                    stringResource(if (blocked) R.string.social_unblock else R.string.social_unmute),
                    { if (blocked) viewModel.unblock(key) else viewModel.unmute(key) },
                    enabled = key !in busy,
                )
            }
        }
        Text(
            stringResource(if (blocked) R.string.social_blocked_footer else R.string.social_muted_footer),
            style = socialTextStyle(13, color = SocialColors.Soft),
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        notice?.let { NoticeLine(it) }
    }
}

// ───────────────────────────── Home card ─────────────────────────────

/**
 * A small row for Home (social-boceto 10): it opens Friends and shows how many requests wait.
 * Nothing is drawn when there is no social account on this phone. "What your friends are listening to"
 * needs live listening data, which arrives in part 2; this row is where that strip will grow.
 */
@Composable
fun SocialHomeCard(navController: NavController, modifier: Modifier = Modifier, viewModel: SocialNetworkViewModel = hiltViewModel()) {
    val me by viewModel.me.collectAsStateWithLifecycle()
    if (me == null) return
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val incoming by viewModel.incoming.collectAsStateWithLifecycle()
    val unread by viewModel.unreadChats.collectAsStateWithLifecycle()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.08f))
            // unread messages take you to the chats, otherwise to the friends
            .clickable(role = androidx.compose.ui.semantics.Role.Button) { navController.navigate(if (unread > 0) SocialRoutes.Chats else SocialRoutes.Friends) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(painterResource(R.drawable.group), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.social_friends_title), style = socialTextStyle(15, FontWeight.Bold))
            Text(
                when {
                    unread > 0 -> pluralStringResource(R.plurals.social_chats_unread, unread, unread)
                    incoming.isNotEmpty() -> pluralStringResource(R.plurals.social_requests_waiting, incoming.size, incoming.size)
                    else -> pluralStringResource(R.plurals.social_friends_count, friends.size, friends.size)
                },
                style = socialTextStyle(13, color = if (unread > 0 || incoming.isNotEmpty()) SocialColors.Peach else SocialColors.Soft),
            )
        }
        Icon(painterResource(R.drawable.navigate_next), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(20.dp))
    }
}
