// SocialGroupScreens.kt: "New group" (social-llamadas-boceto 1): a cover from songs, a name and friends with a check. Groups are NIP-17 chats with
// several people; only friends can join, up to 25 people. The group chat itself is SocialChatScreen.

package com.mochyy.mochymusic.ui.screens.social

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.p2p.nostr.NostrEvent
import com.mochyy.mochymusic.social.GroupRules
import com.mochyy.mochymusic.social.ListeningStatus
import com.mochyy.mochymusic.social.SocialFeed
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SocialNewGroupViewModel @Inject constructor(
    private val repository: SocialRepository,
    private val feed: SocialFeed,
    private val database: MusicDatabase,
) : ViewModel() {
    val friends: StateFlow<List<String>> = repository.friends
    val profiles: StateFlow<Map<String, SocialUser>> = repository.profiles
    val statuses: StateFlow<Map<String, ListeningStatus>> = feed.statuses
    val covers = MutableStateFlow<List<String>>(emptyList())

    init {
        repository.start()
        viewModelScope.launch { covers.value = recentCovers(database) }
        viewModelScope.launch { runCatching { repository.loadProfiles(repository.friends.value) } }
        viewModelScope.launch { runCatching { feed.refreshStatuses() } }
    }

    /** The id of the new group, or null when it could not be made. */
    suspend fun create(name: String, cover: String, members: Collection<String>): String? = repository.createGroup(name, cover, members)
}

@Composable
fun SocialNewGroupScreen(navController: NavController, viewModel: SocialNewGroupViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val friends by viewModel.friends.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val covers by viewModel.covers.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    // null = the person did not choose: the first song cover is used
    var chosenCover by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf(emptyList<String>()) }
    var creating by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    val cover = chosenCover ?: covers.firstOrNull().orEmpty()
    val everyone = picked.filter { it in friends }
    // I count too: 25 people in all
    val total = everyone.size + 1
    val canCreate = name.isNotBlank() && total >= GroupRules.MIN_MEMBERS && !creating
    val now = NostrEvent.now()

    Column(Modifier.fillMaxSize().background(SocialColors.Ink).imePadding()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SocialIconButton(R.drawable.arrow_back, stringResource(R.string.social_back), { navController.popBackStack() })
            Text(stringResource(R.string.social_group_new), style = socialTextStyle(20, FontWeight.Bold), modifier = Modifier.semantics { heading() })
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item(key = "top") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    // tapping the big cover goes to the next one (the first choice is "no cover")
                    val changeCd = stringResource(R.string.social_group_cover_change)
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(40.dp))
                            .clickable(role = Role.Button) {
                                val options = listOf("") + covers
                                chosenCover = options[(options.indexOf(cover) + 1) % options.size]
                            }
                            .semantics { contentDescription = changeCd },
                    ) {
                        GroupCover(cover, name.ifBlank { "group" }, name.ifBlank { stringResource(R.string.social_group_default_name) }, 128.dp, 40.dp)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.align(Alignment.BottomEnd).size(40.dp).clip(CircleShape).background(Color.White),
                        ) {
                            Icon(painterResource(R.drawable.image), contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    TextField(
                        value = name,
                        onValueChange = { name = it.replace("\n", " ").take(GroupRules.NAME_MAX) },
                        singleLine = true,
                        placeholder = {
                            Text(stringResource(R.string.social_group_name_hint), style = socialTextStyle(28, FontWeight.ExtraBold, SocialColors.Soft), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        },
                        textStyle = socialTextStyle(28, FontWeight.ExtraBold).copy(textAlign = TextAlign.Center),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = SocialColors.Peach,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.social_group_name_help), style = socialTextStyle(13, color = SocialColors.Soft))
                    Spacer(Modifier.height(10.dp))
                    CoverChips(covers, cover, { chosenCover = it })
                }
            }
            item(key = "label") {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.social_group_friends_title),
                        style = socialTextStyle(14, FontWeight.Bold, SocialColors.Soft),
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    Text(
                        stringResource(R.string.social_group_count, total, GroupRules.MAX_MEMBERS),
                        style = socialTextStyle(14, FontWeight.Bold, SocialColors.Peach),
                    )
                }
            }
            if (friends.isEmpty()) {
                item(key = "empty") {
                    Text(stringResource(R.string.social_friends_empty), style = socialTextStyle(15, color = SocialColors.Soft), modifier = Modifier.padding(vertical = 8.dp))
                }
            }
            items(friends, key = { "friend-$it" }) { key ->
                val on = key in picked
                val listening = statuses[key]?.takeIf { it.isLive(now) }?.let { stringResource(R.string.social_listening_now, it.text) }
                FriendPickRow(key, profiles[key], listening, on) {
                    if (on) {
                        picked = picked - key
                        problem = null
                    } else if (total < GroupRules.MAX_MEMBERS) {
                        picked = picked + key
                        problem = null
                    } else {
                        problem = R.string.social_group_limit
                    }
                }
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ltBottomInset() + 12.dp),
        ) {
            SocialButton(
                stringResource(R.string.social_group_create, total),
                onClick = {
                    creating = true
                    problem = null
                    scope.launch {
                        val id = viewModel.create(name, cover, everyone)
                        if (id != null) {
                            navController.navigate(SocialRoutes.group(id)) { popUpTo(SocialRoutes.GroupNew) { inclusive = true } }
                        } else {
                            creating = false
                            problem = R.string.social_group_failed
                        }
                    }
                },
                enabled = canCreate,
                icon = R.drawable.group,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            val note = problem ?: if (total < GroupRules.MIN_MEMBERS) R.string.social_group_need_more else R.string.social_group_only_friends
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics { if (problem != null) liveRegion = LiveRegionMode.Polite },
            ) {
                if (problem == null) {
                    Icon(painterResource(R.drawable.lock), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.size(6.dp))
                }
                Text(
                    if (note == R.string.social_group_limit) context.getString(note, GroupRules.MAX_MEMBERS) else stringResource(note),
                    style = socialTextStyle(13, color = if (problem != null) SocialColors.Peach else SocialColors.Soft),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
