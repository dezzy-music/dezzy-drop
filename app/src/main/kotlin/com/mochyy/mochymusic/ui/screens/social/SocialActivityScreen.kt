/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// SocialActivityScreen.kt: Activity (social2-boceto 8): friend requests, likes, comments and
// invitations to listen together, in Today / This week / Earlier.

package com.mochyy.mochymusic.ui.screens.social

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.ListenTogetherUsernameKey
import com.mochyy.mochymusic.listentogether.ListenTogetherClient
import com.mochyy.mochymusic.social.ActivityItem
import com.mochyy.mochymusic.social.ActivityRules
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialRequest
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.listentogether.LtRoutes
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

@HiltViewModel
class SocialActivityViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: SocialRepository,
    private val feed: SocialFeed,
    private val listenTogether: ListenTogetherClient,
) : ViewModel() {
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val requests: StateFlow<List<SocialRequest>> = repository.incomingRequests
    val items: StateFlow<List<ActivityItem>> = feed.activity
    val offline: StateFlow<Boolean> = repository.offline

    init {
        repository.start()
        viewModelScope.launch {
            runCatching { feed.refreshActivity(false) }
            // everything shown now counts as seen
            feed.markActivitySeen()
        }
    }

    fun accept(pubkey: String) {
        viewModelScope.launch { runCatching { repository.approve(pubkey) } }
    }

    fun reject(pubkey: String) {
        viewModelScope.launch { runCatching { repository.reject(pubkey) } }
    }

    /** Same rules as the chat: join the room, or say that another one is open. */
    suspend fun openInvite(code: String): InviteResult {
        val inRoom = listenTogether.roomState.value
        if (inRoom != null) return if (inRoom.roomCode.equals(code, ignoreCase = true)) InviteResult.OPEN_ROOM else InviteResult.OTHER_ROOM
        val name = context.dataStore.data.first()[ListenTogetherUsernameKey]?.takeIf { it.isNotBlank() }
            ?: repository.myProfile.value?.name?.takeIf { it.isNotBlank() }?.take(24)
            ?: context.getString(R.string.lt_default_name)
        listenTogether.joinRoom(code, name)
        return InviteResult.JOINING
    }
}

@Composable
fun SocialActivityScreen(navController: NavController, viewModel: SocialActivityViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val requests by viewModel.requests.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<Int?>(null) }
    // one fixed "now" per opening, so the sections do not jump while reading
    val now = remember { Instant.now().epochSecond }
    val byBucket = items.groupBy { ActivityRules.bucket(it.at, now) }

    SocialPage(title = stringResource(R.string.social_activity_title), onBack = { navController.popBackStack() }) {
        OfflineBanner(offline)
        notice?.let {
            Text(stringResource(it), style = socialTextStyle(14, FontWeight.Medium, SocialColors.Peach), modifier = Modifier.padding(vertical = 6.dp))
        }
        if (requests.isNotEmpty()) {
            SocialSectionLabel(stringResource(R.string.social_activity_requests))
            requests.forEach { request ->
                PersonRow(
                    pubkey = request.pubkey,
                    user = profiles[request.pubkey],
                    onClick = { navController.navigate(SocialRoutes.user(request.pubkey)) },
                    note = stringResource(R.string.social_wants_to_add_short),
                    trailing = {
                        SocialButton(stringResource(R.string.social_accept), { viewModel.accept(request.pubkey) })
                        SocialRoundIcon(R.drawable.close, stringResource(R.string.social_activity_reject_cd), { viewModel.reject(request.pubkey) })
                    },
                )
            }
        }
        if (items.isEmpty() && requests.isEmpty()) {
            Text(
                stringResource(R.string.social_activity_empty),
                style = socialTextStyle(16, color = SocialColors.Soft),
                modifier = Modifier.padding(vertical = 32.dp),
            )
        }
        listOf(
            ActivityRules.Bucket.TODAY to R.string.social_chat_today,
            ActivityRules.Bucket.WEEK to R.string.social_activity_week,
            ActivityRules.Bucket.EARLIER to R.string.social_activity_earlier,
        ).forEach { (bucket, title) ->
            val list = byBucket[bucket].orEmpty()
            if (list.isEmpty()) return@forEach
            SocialSectionLabel(stringResource(title))
            list.forEach { item ->
                when (item) {
                    is ActivityItem.Likes -> {
                        val group = item.group
                        val first = nameOf(profiles[group.first], group.first, context)
                        val text = if (group.others == 0) {
                            stringResource(R.string.social_activity_like_one, first)
                        } else {
                            pluralStringResource(R.plurals.social_activity_like_more, group.others, first, group.others)
                        }
                        ActivityRow(group.first, profiles[group.first], first, text, item.at, onClick = { navController.navigate(SocialRoutes.post(group.postId)) })
                    }
                    is ActivityItem.Comment -> {
                        val c = item.comment
                        val name = nameOf(profiles[c.author], c.author, context)
                        ActivityRow(
                            c.author, profiles[c.author], name,
                            stringResource(R.string.social_activity_comment, name, c.text.take(120)),
                            item.at,
                            onClick = { navController.navigate(SocialRoutes.post(c.root)) },
                        )
                    }
                    is ActivityItem.Invite -> {
                        val name = nameOf(profiles[item.peer], item.peer, context)
                        ActivityRow(
                            item.peer, profiles[item.peer], name,
                            stringResource(R.string.social_chat_invite_theirs, name),
                            item.at,
                            onClick = { navController.navigate(SocialRoutes.chat(item.peer)) },
                            trailing = {
                                SocialButton(stringResource(R.string.social_chat_invite_enter), {
                                    scope.launch {
                                        when (viewModel.openInvite(item.code)) {
                                            InviteResult.OPEN_ROOM -> navController.navigate(LtRoutes.Room)
                                            InviteResult.JOINING -> navController.navigate(LtRoutes.Entry)
                                            InviteResult.OTHER_ROOM -> notice = R.string.social_chat_other_room
                                        }
                                    }
                                })
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(
    pubkey: String,
    user: SocialUser?,
    name: String,
    text: String,
    at: Long,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val time = relativeTime(at)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
    ) {
        SocialAvatar(pubkey, name, user?.picture, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(text, style = socialTextStyle(15))
            Text(time, style = socialTextStyle(12, color = SocialColors.Soft))
        }
        trailing()
    }
}
