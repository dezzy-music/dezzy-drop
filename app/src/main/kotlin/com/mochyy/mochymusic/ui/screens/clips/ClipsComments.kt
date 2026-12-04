// ClipsComments.kt: the comments sheet over a clip. Loops clips: reading is public on Loops, writing needs the Loops account
// (without it, a pill asks to sign in). Friends' clips: comments are kind 1 notes with NIP-10 tags like the wall's, and sealed
// with the clip's key when the clip is friends-only.

package com.mochyy.mochymusic.ui.screens.clips

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.clips.ClipCodec
import com.mochyy.mochymusic.clips.ClipsFriendsRepository
import com.mochyy.mochymusic.clips.FriendClip
import com.mochyy.mochymusic.clips.loops.LoopsApi
import com.mochyy.mochymusic.clips.loops.LoopsAuth
import com.mochyy.mochymusic.clips.loops.LoopsException
import com.mochyy.mochymusic.clips.loops.LoopsVideo
import com.mochyy.mochymusic.ui.screens.recognize.PillButton
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** what the sheet is about */
sealed interface CommentsTarget {
    data class Loops(val video: LoopsVideo) : CommentsTarget
    data class Friend(val clip: FriendClip) : CommentsTarget
}

data class CommentRow(val id: String, val name: String, val handle: String?, val avatarUrl: String?, val pubkey: String?, val text: String)

data class CommentsUi(
    val rows: List<CommentRow> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** Loops answered "not found": the video has comments turned off */
    val disabled: Boolean = false,
    val hasMore: Boolean = false,
    val sending: Boolean = false,
    /** Loops: signed in to Loops. Friends: always true here (the tab only shows with an account). */
    val canWrite: Boolean = false,
    val sendFailed: Boolean = false,
)

@HiltViewModel
class ClipsCommentsViewModel @Inject constructor(
    private val api: LoopsApi,
    private val auth: LoopsAuth,
    private val friends: ClipsFriendsRepository,
) : ViewModel() {
    private val _ui = MutableStateFlow(CommentsUi())
    val ui: StateFlow<CommentsUi> = _ui.asStateFlow()

    private var target: CommentsTarget? = null
    private var cursor: String? = null

    init {
        viewModelScope.launch {
            auth.load()
            auth.session.collect { s -> if (target is CommentsTarget.Loops) _ui.update { it.copy(canWrite = s != null) } }
        }
    }

    fun open(next: CommentsTarget) {
        if (next == target) return
        target = next
        cursor = null
        _ui.value = CommentsUi(canWrite = next is CommentsTarget.Friend || auth.session.value != null)
        load(first = true)
    }

    fun loadMore() {
        if (_ui.value.loading || !_ui.value.hasMore) return
        load(first = false)
    }

    fun retry() = load(first = true)

    private fun load(first: Boolean) {
        val current = target ?: return
        if (first) cursor = null
        _ui.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            when (current) {
                is CommentsTarget.Loops -> {
                    val result = api.comments(current.video.id, cursor)
                    val page = result.getOrNull()
                    if (target != current) return@launch
                    if (page == null) {
                        val gone = (result.exceptionOrNull() as? LoopsException)?.kind == LoopsException.Kind.NotFound
                        _ui.update { it.copy(loading = false, failed = !gone, disabled = gone) }
                        return@launch
                    }
                    cursor = page.nextCursor
                    val rows = page.comments.map { CommentRow(it.id, it.displayName.ifBlank { it.username }, it.username.takeIf { u -> u.isNotBlank() }?.let { u -> "@$u" }, it.avatarUrl, null, it.text) }
                    _ui.update { it.copy(loading = false, rows = if (first) rows else (it.rows + rows).distinctBy { r -> r.id }, hasMore = page.nextCursor != null) }
                }
                is CommentsTarget.Friend -> {
                    val list = friends.comments(current.clip)
                    if (target != current) return@launch
                    _ui.update { it.copy(loading = false, rows = list.map { c -> friendRow(c.id, c.author, c.text) }, hasMore = false) }
                }
            }
        }
    }

    private fun friendRow(id: String, author: String, text: String): CommentRow {
        val profile = friends.profiles.value[author]
        return CommentRow(id, profile?.nameOrShortKey ?: author.take(6), profile?.handle, profile?.picture, author, text)
    }

    fun send(text: String, onSent: () -> Unit) {
        val current = target ?: return
        if (text.isBlank() || _ui.value.sending) return
        _ui.update { it.copy(sending = true, sendFailed = false) }
        viewModelScope.launch {
            val ok = when (current) {
                is CommentsTarget.Loops -> api.postComment(current.video.id, text.trim()).isSuccess
                is CommentsTarget.Friend -> friends.comment(current.clip, text)?.also { c ->
                    _ui.update { it.copy(rows = it.rows + friendRow(c.id, c.author, c.text)) }
                } != null
            }
            _ui.update { it.copy(sending = false, sendFailed = !ok) }
            if (ok) {
                onSent()
                if (current is CommentsTarget.Loops) load(first = true)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommentsSheet(
    target: CommentsTarget,
    onDismiss: () -> Unit,
    onSignIn: () -> Unit,
    viewModel: ClipsCommentsViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsState()
    LaunchedEffect(target) { viewModel.open(target) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF1C1C1E), contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            val total = when (target) {
                is CommentsTarget.Loops -> target.video.comments.toInt()
                is CommentsTarget.Friend -> ui.rows.size
            }
            Text(
                pluralStringResource(R.plurals.clips_comments_title, total, total),
                color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 420.dp)) {
                when {
                    ui.disabled -> CommentsNote(R.string.clips_comments_off)
                    ui.failed && ui.rows.isEmpty() -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.clips_comments_failed), color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp)
                        Spacer(Modifier.size(12.dp))
                        PillButton(stringResource(R.string.clips_retry), viewModel::retry, container = Color.White, content = Color.Black)
                    }
                    ui.loading && ui.rows.isEmpty() -> CircularProgressIndicator(color = Color(0xFFFFC2A3), modifier = Modifier.align(Alignment.Center))
                    ui.rows.isEmpty() -> CommentsNote(R.string.clips_comments_none)
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(ui.rows, key = { it.id }) { row -> CommentLine(row) }
                        if (ui.hasMore) {
                            item {
                                LaunchedEffect(ui.rows.size) { viewModel.loadMore() }
                                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = Color(0xFFFFC2A3), modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
            if (ui.disabled) {
                Spacer(Modifier.size(12.dp))
            } else if (!ui.canWrite) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.10f)).padding(start = 18.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.clips_comments_signin_pill), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    PillButton(stringResource(R.string.clips_comments_signin), onSignIn, container = Color.White, content = Color.Black)
                }
            } else {
                CommentInput(sending = ui.sending, failed = ui.sendFailed, onSend = viewModel::send)
            }
            Spacer(Modifier.size(16.dp))
        }
    }
}

@Composable
private fun CommentsNote(message: Int) {
    Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(message), color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp)
    }
}

@Composable
private fun CommentLine(row: CommentRow) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Text(row.name.trim().firstOrNull()?.uppercase() ?: "?", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (row.avatarUrl != null) {
                AsyncImage(model = row.avatarUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.name, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(row.text, color = Color.White, fontSize = 16.sp)
            row.handle?.let { Text(it, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun CommentInput(sending: Boolean, failed: Boolean, onSend: (String, () -> Unit) -> Unit) {
    var text by remember { mutableStateOf("") }
    val label = stringResource(R.string.clips_comments_send)
    Column {
        if (failed) {
            Text(stringResource(R.string.clips_comments_send_failed), color = Color(0xFFFF6B7A), fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = text,
                onValueChange = { text = it.take(ClipCodec.COMMENT_MAX) },
                placeholder = { Text(stringResource(R.string.clips_comments_hint), color = Color.White.copy(alpha = 0.55f), fontSize = 15.sp) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.10f), unfocusedContainerColor = Color.White.copy(alpha = 0.10f),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend(text) { text = "" } }),
                maxLines = 3,
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (text.isBlank() || sending) Color.White.copy(alpha = 0.25f) else Color.White)
                    .clickable(enabled = text.isNotBlank() && !sending, role = Role.Button) { onSend(text) { text = "" } }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                if (sending) {
                    CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.AutoMirrored.Rounded.Send, null, tint = Color.Black, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}
