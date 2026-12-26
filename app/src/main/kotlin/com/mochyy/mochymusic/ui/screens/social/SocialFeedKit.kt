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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.player.share.item.ItemShare
import com.mochyy.mochymusic.ui.player.share.item.ShareItem
import com.mochyy.mochymusic.ui.player.share.item.ShareKind
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.social.FeedItem
import com.mochyy.mochymusic.social.PostCodec
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.component.pressBounce
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.utils.reportException
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LikedColor = Color(0xFFFF7A8A)

/** Plays a shared song: the app looks it up by its id and starts it (the same way the chat does). */
internal fun CoroutineScope.playSong(song: ChatSong, player: PlayerConnection?) {
    if (player == null) return
    launch(Dispatchers.IO) {
        CatalogBackend.queue(listOf(song.videoId), null).onSuccess { queue ->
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
    val interaction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .pressBounce(interaction, pressedScale = 0.90f)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick)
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
            val compactLikeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
            Box(modifier = compactLikeTarget.modifier) {
                PostAction(
                    icon = if (item.liked) R.drawable.favorite else R.drawable.favorite_border,
                    description = stringResource(if (item.liked) R.string.social_post_unlike_cd else R.string.social_post_like_cd, item.likes),
                    onClick = { compactLikeTarget.like(item.liked, onLike) },
                    tint = if (item.liked) LikedColor else SocialColors.Soft,
                    count = item.likes,
                )
            }
            PostAction(R.drawable.social_messages, stringResource(R.string.social_post_comments_cd, item.comments), onComment, count = item.comments)
            PostAction(R.drawable.share, stringResource(R.string.social_post_share_cd), onShare)
        }
    }
}

/** Instagram-style full-width post card for the Wall and Liked screens. */
@Composable
internal fun WallPostCard(
    item: FeedItem,
    user: SocialUser?,
    onOpen: () -> Unit,
    onOpenAuthor: () -> Unit,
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
    val palette = com.mochyy.mochymusic.ui.theme.AppThemeState.palette

    Column(modifier = modifier.fillMaxWidth()) {
        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClick = onOpenAuthor),
            ) {
                SocialAvatar(post.author, name, user?.picture, 34.dp)
                Column {
                    Text(
                        text = name,
                        color = palette.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = time,
                        color = SocialColors.Soft,
                        fontSize = 12.sp,
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onMenu)
                    .semantics { contentDescription = context.getString(R.string.social_post_menu_cd) },
            ) {
                Icon(
                    painterResource(R.drawable.more_vert),
                    contentDescription = null,
                    tint = palette.ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Square media / text box
        val song = post.song
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clickable(role = Role.Button, onClick = onOpen),
        ) {
            if (song != null) {
                coil3.compose.AsyncImage(
                    model = song.thumbnail,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.card),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                        .height(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp),
                ) {
                    val playInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .pressBounce(playInteraction, pressedScale = 0.88f)
                            .clickable(interactionSource = playInteraction, indication = androidx.compose.material3.ripple(), role = Role.Button) { onPlay(song) },
                    ) {
                        Icon(
                            painterResource(R.drawable.play),
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(palette.card, Color(0xFF141416)),
                            ),
                        )
                        .padding(24.dp),
                ) {
                    Text(
                        text = post.text,
                        color = palette.ink,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 32.sp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Actions
        val heartScale = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
        val firstHeartPass = androidx.compose.runtime.remember(post.id) { androidx.compose.runtime.mutableStateOf(true) }
        androidx.compose.runtime.LaunchedEffect(item.liked) {
            if (firstHeartPass.value) {
                firstHeartPass.value = false
            } else if (item.liked) {
                heartScale.snapTo(1.28f)
                heartScale.animateTo(
                    1f,
                    androidx.compose.animation.core.spring(
                        dampingRatio = 0.45f,
                        stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
                    ),
                )
            }
        }
        val fullLikeTarget = com.mochyy.mochymusic.ui.player.rememberLikeTarget()
        val likeInteraction = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Icon(
                painter = painterResource(if (item.liked) R.drawable.favorite else R.drawable.favorite_border),
                contentDescription = stringResource(if (item.liked) R.string.social_post_unlike_cd else R.string.social_post_like_cd, item.likes),
                tint = if (item.liked) LikedColor else palette.ink,
                modifier = fullLikeTarget.modifier
                    .size(24.dp)
                    .pressBounce(likeInteraction, pressedScale = 0.85f)
                    .graphicsLayer {
                        scaleX = heartScale.value
                        scaleY = heartScale.value
                    }
                    .clickable(interactionSource = likeInteraction, indication = null, role = Role.Button, onClick = { fullLikeTarget.like(item.liked, onLike) }),
            )
            Icon(
                painter = painterResource(R.drawable.social_messages),
                contentDescription = stringResource(R.string.social_post_comments_cd, item.comments),
                tint = palette.ink,
                modifier = Modifier
                    .size(24.dp)
                    .clickable(role = Role.Button, onClick = onComment),
            )
            Icon(
                painter = painterResource(R.drawable.share),
                contentDescription = stringResource(R.string.social_post_share_cd),
                tint = palette.ink,
                modifier = Modifier
                    .size(24.dp)
                    .clickable(role = Role.Button, onClick = onShare),
            )
        }

        // Likes, caption, comments
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Text(
                text = androidx.compose.ui.res.pluralStringResource(R.plurals.social_likes_count, item.likes, item.likes),
                color = palette.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            if (song != null && post.text.isNotBlank()) {
                Text(
                    text = androidx.compose.ui.text.buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold))
                        append(name)
                        pop()
                        append(" ")
                        append(post.text)
                    },
                    color = palette.ink,
                    fontSize = 14.sp,
                )
            }
            if (item.comments > 0) {
                Text(
                    text = androidx.compose.ui.res.pluralStringResource(R.plurals.social_comments_view, item.comments, item.comments),
                    color = SocialColors.Soft,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onComment),
                )
            }
        }
    }
}

/** What Android's share sheet gets: the text of the post and a link to the song. */
internal fun sharePost(context: Context, item: FeedItem) {
    val post = item.post
    ItemShare.open(
        ShareItem(
            kind = ShareKind.POST,
            title = post.text.trim().take(160).ifBlank { post.song?.title.orEmpty() },
            subtitle = post.song?.let { listOf(it.title, it.artist).filter(String::isNotBlank).joinToString(" - ") }?.ifBlank { null },
            imageUrl = post.song?.thumbnail,
            text = PostCodec.shareText(post),
        ),
    )
}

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
