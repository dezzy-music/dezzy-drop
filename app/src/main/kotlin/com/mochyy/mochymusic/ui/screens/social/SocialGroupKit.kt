// SocialGroupKit.kt: the pieces of group chats shared by the "New group" screen and the group chat (social-llamadas-boceto 1, 2 and 8):
// the cover, the cover chooser, the friend rows with a check, the header chip, the "playing in the group" card and the group sheets.

package com.mochyy.mochymusic.ui.screens.social

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.social.ChatGroup
import com.mochyy.mochymusic.social.ChatMessage
import com.mochyy.mochymusic.social.GroupCodec
import com.mochyy.mochymusic.social.GroupRules
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import kotlinx.coroutines.flow.first

/** The name to show for [key]: the profile name, or a short form of the key. */
internal fun nameOfKey(context: Context, profiles: Map<String, SocialUser>, key: String): String =
    profiles[key]?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.social_user_short, key.take(6))

/** Covers to choose from: the pictures of the songs played lately and of my lists (https links, no repeats, at most 8). */
internal suspend fun recentCovers(database: MusicDatabase): List<String> {
    val songs = runCatching { database.recentlyPlayedSongs(limit = 12).first().mapNotNull { it.thumbnailUrl } }.getOrDefault(emptyList())
    val lists = runCatching { database.recentlyPlayedPlaylists(limit = 6).first().mapNotNull { it.thumbnailUrl } }.getOrDefault(emptyList())
    return (songs + lists).filter { GroupRules.cleanCover(it).isNotEmpty() }.distinct().take(8)
}

/** The system line of a change of the group: "Leo created the group". */
internal fun groupEventText(context: Context, message: ChatMessage, profiles: Map<String, SocialUser>): String {
    val event = message.event ?: return ""
    val who = if (message.fromMe) "" else nameOfKey(context, profiles, message.sender)
    val targets = event.who.joinToString(", ") { nameOfKey(context, profiles, it) }
    val mine = message.fromMe
    return when (event.type) {
        GroupCodec.CREATED -> if (mine) context.getString(R.string.social_group_ev_created_me) else context.getString(R.string.social_group_ev_created, who)
        GroupCodec.RENAMED -> if (mine) context.getString(R.string.social_group_ev_renamed_me, event.name) else context.getString(R.string.social_group_ev_renamed, who, event.name)
        GroupCodec.ADDED -> if (mine) context.getString(R.string.social_group_ev_added_me, targets) else context.getString(R.string.social_group_ev_added, who, targets)
        else -> context.getString(R.string.social_group_ev_left, if (mine) context.getString(R.string.social_you) else who)
    }
}

/** The cover of a group: its song picture, or colours made from the id with a group icon. */
@Composable
internal fun GroupCover(cover: String, id: String, name: String, size: Dp, radius: Dp, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.social_group_cover_cd, name)
    val url = GroupRules.coverUrl(cover)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(fallbackBrush(id))
            .semantics { contentDescription = label },
    ) {
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(painterResource(R.drawable.group), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.45f))
        }
    }
}

/** A row of covers to choose from (48 dp each, the chosen one has a peach ring). The first one is "no cover". */
@Composable
internal fun CoverChips(covers: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        (listOf("") + covers).forEach { cover ->
            val on = cover == selected
            val shape = RoundedCornerShape(16.dp)
            val cd = stringResource(if (cover.isEmpty()) R.string.social_group_cover_none else R.string.social_group_cover_pick_cd)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(shape)
                    .background(SocialColors.Glass)
                    .then(if (on) Modifier.border(3.dp, SocialColors.Peach, shape) else Modifier)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(cover) })
                    .semantics { contentDescription = cd },
            ) {
                val url = GroupRules.coverUrl(cover)
                if (url != null) {
                    AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(painterResource(R.drawable.close), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** A friend with a round check on the right; what they are listening to now goes under the name. */
@Composable
internal fun FriendPickRow(pubkey: String, user: SocialUser?, listening: String?, checked: Boolean, onToggle: () -> Unit) {
    val state = stringResource(if (checked) R.string.social_group_selected else R.string.social_group_not_selected)
    PersonRow(
        pubkey = pubkey,
        user = user,
        note = listening ?: stringResource(R.string.social_group_friend),
        onClick = onToggle,
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (checked) SocialColors.Peach.copy(alpha = 0.10f) else Color.Transparent)
            .semantics { stateDescription = state }
            .padding(horizontal = 8.dp),
        trailing = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .then(if (checked) Modifier.background(SocialColors.Peach) else Modifier.border(2.dp, Color.White.copy(alpha = 0.4f), CircleShape)),
            ) {
                if (checked) Icon(painterResource(R.drawable.check), contentDescription = null, tint = Color(0xFF3A1206), modifier = Modifier.size(18.dp))
            }
        },
    )
}

/** The chip at the top of a group chat: cover, name and who is in it. */
@Composable
internal fun GroupHeaderChip(group: ChatGroup, members: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(SocialColors.Glass)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        GroupCover(group.cover, group.id, group.name, 40.dp, 14.dp)
        Column(Modifier.weight(1f)) {
            Text(group.name, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(members, style = socialTextStyle(12, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "Playing in the group": the song some members listen to now, and a button to listen to it too. */
@Composable
internal fun GroupNowPlaying(videoId: String, song: String, names: String, onJoin: () -> Unit, modifier: Modifier = Modifier) {
    val joinCd = stringResource(R.string.social_group_now_join_cd, song)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(SocialColors.Glass)
            .padding(8.dp),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(fallbackBrush(videoId))) {
            AsyncImage(model = GroupRules.coverUrl(videoId), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.social_group_now_title), style = socialTextStyle(15, FontWeight.Bold), maxLines = 1)
            Text(stringResource(R.string.social_group_now_sub, song, names), style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .clickable(role = Role.Button, onClick = onJoin)
                .semantics { contentDescription = joinCd }
                .padding(horizontal = 16.dp),
        ) {
            Text(stringResource(R.string.social_group_now_join), style = socialTextStyle(14, FontWeight.Bold, Color.Black))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupMenuSheet(
    group: ChatGroup,
    onDismiss: () -> Unit,
    onMembers: () -> Unit,
    onRename: () -> Unit,
    onAdd: () -> Unit,
    onMute: () -> Unit,
    onLeave: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(), containerColor = SocialColors.SheetSurface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = ltBottomInset() + 16.dp)) {
            Text(group.name, style = socialTextStyle(17, FontWeight.Bold), modifier = Modifier.padding(bottom = 8.dp))
            fun item(action: () -> Unit) = { onDismiss(); action() }
            SettingRow(stringResource(R.string.social_group_menu_members), icon = R.drawable.group, onClick = item(onMembers))
            SettingRow(stringResource(R.string.social_group_menu_rename), icon = R.drawable.edit, onClick = item(onRename))
            SettingRow(stringResource(R.string.social_group_menu_add), icon = R.drawable.group_add, onClick = item(onAdd))
            SettingRow(
                title = stringResource(if (group.muted) R.string.social_group_menu_unmute else R.string.social_group_menu_mute),
                description = stringResource(R.string.social_group_menu_mute_desc),
                icon = R.drawable.volume_off,
                onClick = item(onMute),
            )
            SettingRow(stringResource(R.string.social_group_menu_leave), icon = R.drawable.logout, danger = true, onClick = item(onLeave))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupMembersSheet(group: ChatGroup, me: String?, profiles: Map<String, SocialUser>, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(), containerColor = SocialColors.SheetSurface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = ltBottomInset() + 16.dp).verticalScroll(rememberScrollState())) {
            Text(
                stringResource(R.string.social_group_members_title, group.members.size, GroupRules.MAX_MEMBERS),
                style = socialTextStyle(17, FontWeight.Bold),
                modifier = Modifier.padding(bottom = 8.dp),
            )
            group.members.forEach { key ->
                PersonRow(
                    pubkey = key,
                    user = profiles[key],
                    note = if (key == me) stringResource(R.string.social_you) else null,
                    onClick = if (key == me) null else { { onDismiss(); onOpen(key) } },
                )
            }
        }
    }
}

/** Change the name and the cover of a group. */
@Composable
internal fun GroupRenameDialog(group: ChatGroup, covers: List<String>, onDismiss: () -> Unit, onSave: (name: String, cover: String) -> Unit) {
    var name by remember { mutableStateOf(group.name) }
    var cover by remember { mutableStateOf(group.cover) }
    // the cover it has now is offered too, even when it is no longer among the recent songs
    val options = remember(covers, group.cover) { (listOf(group.cover) + covers).filter { it.isNotEmpty() }.distinct() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.social_group_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = name,
                    onValueChange = { name = it.take(GroupRules.NAME_MAX) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.social_group_name_hint)) },
                    colors = TextFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                )
                CoverChips(options, cover, { cover = it })
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onSave(name, cover) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.social_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.social_cancel)) } },
    )
}

/** Pick friends who are not in the group yet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupAddSheet(
    candidates: List<String>,
    room: Int,
    profiles: Map<String, SocialUser>,
    onDismiss: () -> Unit,
    onAdd: (List<String>) -> Unit,
) {
    var picked by remember { mutableStateOf(emptyList<String>()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = SocialColors.SheetSurface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = ltBottomInset() + 16.dp)) {
            Text(stringResource(R.string.social_group_add_title), style = socialTextStyle(17, FontWeight.Bold), modifier = Modifier.padding(bottom = 8.dp))
            if (candidates.isEmpty() || room <= 0) {
                Text(stringResource(R.string.social_group_add_none), style = socialTextStyle(15, color = SocialColors.Soft), modifier = Modifier.padding(vertical = 12.dp))
            } else {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    candidates.forEach { key ->
                        val on = key in picked
                        FriendPickRow(key, profiles[key], null, on) {
                            picked = if (on) picked - key else if (picked.size < room) picked + key else picked
                        }
                    }
                }
                SocialButton(
                    stringResource(R.string.social_group_add_action, picked.size),
                    { onDismiss(); onAdd(picked) },
                    enabled = picked.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        }
    }
}
