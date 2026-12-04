/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// SocialFeedKit.kt: the pieces the wall, comments and activity screens share: the post card, the three-dots menu,
// playing a song by its id and the "write something" bar (social2-boceto 3 and 4).

package com.mochyy.mochymusic.ui.screens.social

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.social.FeedItem
import com.mochyy.mochymusic.social.PostCodec
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.utils.reportException
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LikedColor = Color(0xFFFF7A8A)

/** Plays a shared song: the app looks it up by its id and starts it (the same way the chat does). */
internal fun CoroutineScope.playSong(song: ChatSong, player: PlayerConnection?) {
    if (player == null) return
    launch(Dispatchers.IO) {
        YouTube.queue(listOf(song.videoId), null).onSuccess { queue ->
            withContext(Dispatchers.Main) {
                player.playQueue(YouTubeQueue(WatchEndpoint(videoId = queue.firstOrNull()?.id), queue.firstOrNull()?.toMediaMetadata()))
            }
        }.onFailure { reportException(it) }
    }
}

internal fun nameOf(user: SocialUser?, pubkey: String, context: Context): String =
    user?.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.social_user_short, pubkey.take(6))

/** A plain 48 dp touch target with an icon and, when given, a count next to it. */
@Composable
internal fun PostAction(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    tint: Color = SocialColors.Soft,
    count: Int? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        if (count != null) Text(count.toString(), style = socialTextStyle(14, FontWeight.SemiBold, tint))
    }
}

/**
 * One post: who, when, the text, the song with its play button, and like / comment / share.
 * TalkBack reads the top part as "Name, time ago, text, song" in one go; the buttons stay apart.
 */
@Composable
internal fun PostCard(
    item: FeedItem,
    user: SocialUser?,
    onOpen: (() -> Unit)?,
    onLike: () -> Unit,
    onComment: () -> Unit,
    onShare: () -> Unit,
    onPlay: (ChatSong) -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val post = item.post
    val context = LocalContext.current
    val name = nameOf(user, post.author, context)
    val time = relativeTime(post.createdAt)
    val songLabel = post.song?.let { stringResource(R.string.social_chat_preview_song, it.title.ifBlank { it.videoId }) }
    val cd = listOfNotNull(name, time, post.text.takeIf { it.isNotBlank() }, songLabel).joinToString(", ")
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier)
                    .semantics(mergeDescendants = true) { contentDescription = cd }
                    .padding(top = 6.dp, bottom = 6.dp, end = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SocialAvatar(post.author, name, user?.picture, 40.dp)
                    Column {
                        Text(name, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(time, style = socialTextStyle(13, color = SocialColors.Soft))
                    }
                }
                if (post.text.isNotBlank()) {
                    Text(post.text, style = socialTextStyle(16), modifier = Modifier.padding(top = 10.dp))
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onMenu)
                    .semantics { contentDescription = context.getString(R.string.social_post_menu_cd) },
            ) {
                Icon(painterResource(R.drawable.more_vert), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        post.song?.let { song ->
            Box(Modifier.padding(end = 8.dp, top = 2.dp, bottom = 4.dp)) { SongCard(song, onClick = { onPlay(song) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PostAction(
                icon = if (item.liked) R.drawable.favorite else R.drawable.favorite_border,
                description = stringResource(if (item.liked) R.string.social_post_unlike_cd else R.string.social_post_like_cd, item.likes),
                onClick = onLike,
                tint = if (item.liked) LikedColor else SocialColors.Soft,
                count = item.likes,
            )
            PostAction(R.drawable.chat_msg, stringResource(R.string.social_post_comments_cd, item.comments), onComment, count = item.comments)
            PostAction(R.drawable.share, stringResource(R.string.social_post_share_cd), onShare)
        }
    }
}

/** What Android's share sheet gets: the text of the post and a link to the song. */
internal fun sharePost(context: Context, item: FeedItem) = shareText(context, PostCodec.shareText(item.post))

/** The three-dots menu of a post: mine can be deleted; somebody else's can be opened, muted, blocked or reported. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostMenuSheet(
    name: String,
    mine: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onProfile: () -> Unit,
    onMute: () -> Unit,
    onBlock: () -> Unit,
    onReport: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = Color(0xFF1A1A1C),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = ltBottomInset() + 16.dp)) {
            fun item(action: () -> Unit) = { onDismiss(); action() }
            if (mine) {
                SettingRow(stringResource(R.string.social_post_delete), icon = R.drawable.delete, danger = true, onClick = item(onDelete))
            } else {
                Text(name, style = socialTextStyle(17, FontWeight.Bold), modifier = Modifier.padding(bottom = 8.dp))
                SettingRow(stringResource(R.string.social_chat_view_profile), icon = R.drawable.person, onClick = item(onProfile))
                SettingRow(
                    title = stringResource(R.string.social_menu_mute),
                    description = stringResource(R.string.social_menu_mute_desc),
                    icon = R.drawable.volume_off,
                    onClick = item(onMute),
                )
                SettingRow(stringResource(R.string.social_block), icon = R.drawable.social_block, danger = true, onClick = item(onBlock))
                SettingRow(stringResource(R.string.social_report_title), icon = R.drawable.social_flag, danger = true, onClick = item(onReport))
            }
        }
    }
}

/** The sheet that says what blocking really does (the same points as in the chat). */
@Composable
internal fun BlockSheet(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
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
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** The sheet that says what deleting a post really does. */
@Composable
internal fun DeletePostSheet(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmSheet(
        icon = R.drawable.delete,
        title = stringResource(R.string.social_post_delete_title),
        points = listOf(
            R.drawable.check to stringResource(R.string.social_post_delete_1),
            R.drawable.globe to stringResource(R.string.social_post_delete_2),
        ),
        confirm = stringResource(R.string.social_post_delete),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** A text box with a 48 dp round send button, kept above the keyboard. Used for comments. */
@Composable
internal fun SendBar(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    sendDescription: String,
    onSend: () -> Unit,
    leading: @Composable () -> Unit = {},
) {
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = if (imeOpen) 8.dp else ltBottomInset() + 8.dp),
    ) {
        leading()
        TextField(
            value = value,
            onValueChange = onValueChange,
            maxLines = 4,
            placeholder = { Text(hint, style = socialTextStyle(15, color = SocialColors.Soft)) },
            textStyle = socialTextStyle(16),
            shape = RoundedCornerShape(24.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SocialColors.Field,
                unfocusedContainerColor = SocialColors.Field,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = Color.White,
            ),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
        )
        val enabled = value.isNotBlank()
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (enabled) 1f else 0.4f))
                .clickable(enabled = enabled, role = Role.Button, onClick = onSend)
                .semantics { contentDescription = sendDescription },
        ) {
            Icon(painterResource(R.drawable.send_chat), contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
        }
    }
}
