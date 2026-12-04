// ListenTogetherMenuItem.kt: the "Suggest to the room" row for song menus; it exists only for a guest who is in a room

package com.mochyy.mochymusic.ui.screens.listentogether

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.di.ListenTogetherEntryPoint
import dagger.hilt.android.EntryPointAccessors
import com.mochyy.mochymusic.listentogether.ListenTogetherClient
import com.mochyy.mochymusic.listentogether.RoomRole
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.ui.component.Material3MenuItemData

/** the one client, taken from Hilt so it is never a null that was read too early; this does not open a connection */
@Composable
internal fun rememberListenTogetherClient(): ListenTogetherClient {
    val app = LocalContext.current.applicationContext
    return remember(app) { EntryPointAccessors.fromApplication(app, ListenTogetherEntryPoint::class.java).listenTogetherClient() }
}

/** null when there is no room (or you host it: the host just adds the song to the queue) */
@Composable
fun suggestToRoomMenuItem(metadata: MediaMetadata, onDismiss: () -> Unit): Material3MenuItemData? {
    val client = rememberListenTogetherClient()
    val role by client.role.collectAsState()
    val room by client.roomState.collectAsState()
    if (room == null || role != RoomRole.GUEST) return null
    return Material3MenuItemData(
        title = { Text(text = stringResource(R.string.lt_suggest_to_room)) },
        icon = { Icon(painter = painterResource(R.drawable.group_add), contentDescription = null) },
        onClick = {
            onDismiss()
            client.suggestTrack(metadata.toTrackInfo())
        },
    )
}
