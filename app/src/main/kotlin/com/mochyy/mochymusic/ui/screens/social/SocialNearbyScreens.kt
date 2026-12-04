// SocialNearbyScreens.kt: "Cerca de ti" (a radar and the people near you) and the map of zones (social2-boceto 6 and 7).
// Off until the person turns "Aparecer cerca" on. Only a geohash zone is ever shared, and the map draws no third-party map.

package com.mochyy.mochymusic.ui.screens.social

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.ChatSong
import com.mochyy.mochymusic.social.FollowState
import com.mochyy.mochymusic.social.Geohash
import com.mochyy.mochymusic.social.MapZone
import com.mochyy.mochymusic.social.NearbyManager
import com.mochyy.mochymusic.social.NearbyPerson
import com.mochyy.mochymusic.social.NearbyRules
import com.mochyy.mochymusic.social.NearbyState
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.social.SongRank
import com.mochyy.mochymusic.social.TurnOnResult
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject
import kotlin.math.min

@HiltViewModel
class SocialNearbyViewModel @Inject constructor(
    private val manager: NearbyManager,
    private val repository: SocialRepository,
) : ViewModel() {
    val state: StateFlow<NearbyState> = manager.state
    val people: StateFlow<List<NearbyPerson>> = manager.people
    val ranking: StateFlow<List<SongRank>> = manager.ranking
    val zones: StateFlow<List<MapZone>> = manager.zones
    val me: StateFlow<String?> = repository.me
    val myProfile: StateFlow<SocialUser?> = repository.myProfile
    val offline: StateFlow<Boolean> = repository.offline
    val isPrivate: StateFlow<Boolean> =
        repository.privacy.map { it.isPrivate }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        repository.start()
    }

    fun hasPermission(): Boolean = manager.hasPermission()

    fun refresh() {
        viewModelScope.launch { runCatching { manager.refresh() } }
    }

    fun turnOn(onResult: (TurnOnResult) -> Unit) {
        viewModelScope.launch { onResult(runCatching { manager.turnOn() }.getOrDefault(TurnOnResult.NO_LOCATION)) }
    }

    fun turnOff() = manager.turnOff()
}

private val RadarTop = Color(0xFF123029)
private val RadarBottom = Color(0xFF0B1815)
private val CardColor = Color(0xFF1C1C1E)

// ───────────────────────────── Near you ─────────────────────────────

@Composable
fun SocialNearbyScreen(
    navController: NavController,
    viewModel: SocialNearbyViewModel = hiltViewModel(),
    network: SocialNetworkViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val people by viewModel.people.collectAsStateWithLifecycle()
    val me by viewModel.me.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val isPrivate by viewModel.isPrivate.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val profiles by network.profiles.collectAsStateWithLifecycle()
    val friends by network.friends.collectAsStateWithLifecycle()
    val following by network.following.collectAsStateWithLifecycle()
    val outgoing by network.outgoing.collectAsStateWithLifecycle()
    val busy by network.busy.collectAsStateWithLifecycle()
    val notice by network.notice.collectAsStateWithLifecycle()

    var permission by remember { mutableStateOf(viewModel.hasPermission()) }
    var denied by remember { mutableStateOf(false) }
    var explaining by remember { mutableStateOf(false) }
    var turnOnNotice by remember { mutableStateOf<Int?>(null) }
    var now by remember { mutableStateOf(Instant.now().epochSecond) }

    fun handle(result: TurnOnResult) {
        turnOnNotice = if (result == TurnOnResult.PRIVATE_ACCOUNT) R.string.social_nearby_private else null
        if (result == TurnOnResult.NO_PERMISSION) denied = true
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permission = granted
        denied = !granted
        if (granted) viewModel.turnOn(::handle)
    }

    // the permission may have been changed in the phone's settings, and the list is looked up again when the screen comes back
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permission = viewModel.hasPermission()
                if (permission) denied = false
                viewModel.refresh()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.on) {
        while (state.on) {
            now = Instant.now().epochSecond
            delay(30_000)
        }
    }

    val left = (state.expiresAt - now).coerceAtLeast(0L)
    val showNoPermission = !permission && (state.on || denied)

    SocialPage(
        title = stringResource(R.string.social_nearby_title),
        onBack = { navController.popBackStack() },
        trailing = {
            SocialIconButton(R.drawable.social_layers, stringResource(R.string.social_nearby_layers_cd), { navController.navigate(SocialRoutes.Map) })
        },
    ) {
        OfflineBanner(offline)
        val myName = myProfile?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_you)
        Radar(
            mePubkey = me.orEmpty(),
            myName = myName,
            myPicture = myProfile?.picture,
            myZone = state.zone,
            people = if (state.on) people else emptyList(),
            profiles = profiles,
            active = state.on,
            onOpen = { navController.navigate(SocialRoutes.user(it)) },
        )
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(CardColor).padding(horizontal = 16.dp, vertical = 6.dp)) {
            SettingToggle(
                title = stringResource(R.string.social_nearby_switch),
                description = if (state.on) {
                    stringResource(R.string.social_nearby_switch_on, left / 3600, (left % 3600) / 60)
                } else {
                    stringResource(R.string.social_nearby_switch_off)
                },
                checked = state.on,
                onChange = { on ->
                    if (on) {
                        turnOnNotice = null
                        explaining = true
                    } else {
                        viewModel.turnOff()
                    }
                },
                enabled = me != null && !isPrivate,
            )
        }
        Spacer(Modifier.height(8.dp))
        val info: Int? = when {
            me == null -> R.string.social_nearby_no_account
            isPrivate -> R.string.social_nearby_private
            else -> turnOnNotice
        }
        if (info != null) NearbyText(info)
        if (me == null) {
            Spacer(Modifier.height(8.dp))
            SocialButton(stringResource(R.string.social_nearby_create), { navController.navigate(SocialRoutes.Welcome) }, modifier = Modifier.fillMaxWidth())
        } else if (!isPrivate) {
            when {
                showNoPermission -> {
                    NearbyText(R.string.social_nearby_no_permission)
                    Spacer(Modifier.height(8.dp))
                    SocialButton(
                        stringResource(R.string.social_nearby_allow),
                        { launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SocialTextButton(
                        stringResource(R.string.social_nearby_open_settings),
                        {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                    )
                }
                !state.on && state.noLocation -> {
                    NearbyText(R.string.social_nearby_no_location)
                    SocialTextButton(stringResource(R.string.social_nearby_try_again), { explaining = true })
                }
                !state.on -> NearbyText(R.string.social_nearby_off_text)
                state.noLocation && state.zone == null -> {
                    NearbyText(R.string.social_nearby_no_location)
                    SocialTextButton(stringResource(R.string.social_nearby_try_again), { viewModel.refresh() })
                }
                state.locating || !state.searched -> NearbyText(R.string.social_nearby_searching)
                people.isEmpty() -> {
                    NearbyText(R.string.social_nearby_nobody)
                    SocialTextButton(stringResource(R.string.social_nearby_refresh), { viewModel.refresh() })
                }
                else -> {
                    val myZone = state.zone
                    people.forEach { person ->
                        val user = profiles[person.pubkey]
                        val name = nameOf(user, person.pubkey, context)
                        val distance = if (person.km >= Geohash.FAR_KM) {
                            stringResource(R.string.social_nearby_dist_far)
                        } else {
                            stringResource(R.string.social_nearby_dist, person.km)
                        }
                        val note = person.song?.let { stringResource(R.string.social_nearby_note_song, distance, it.title) } ?: distance
                        val follow = when {
                            person.pubkey in friends -> FollowState.FRIENDS
                            person.pubkey in following -> FollowState.FOLLOWING
                            outgoing.any { it.pubkey == person.pubkey } -> FollowState.REQUESTED
                            else -> FollowState.NONE
                        }
                        val label = stringResource(
                            when (follow) {
                                FollowState.FRIENDS -> R.string.social_message
                                FollowState.FOLLOWING -> R.string.social_following
                                FollowState.REQUESTED -> R.string.social_request_sent_short
                                FollowState.NONE -> if (user?.isPrivate == true) R.string.social_send_request else R.string.social_add
                            },
                        )
                        val action: (() -> Unit)? = when (follow) {
                            FollowState.FRIENDS -> ({ navController.navigate(SocialRoutes.chat(person.pubkey)) })
                            FollowState.NONE -> if (person.pubkey in busy) null else ({ network.add(person.pubkey) })
                            else -> null
                        }
                        val spoken = stringResource(R.string.social_nearby_row_cd, name, note, label)
                        PersonRow(
                            pubkey = person.pubkey,
                            user = user,
                            note = note,
                            onClick = { navController.navigate(SocialRoutes.user(person.pubkey)) },
                        ) {
                            Box(
                                Modifier.clearAndSetSemantics {
                                    contentDescription = spoken
                                    if (action != null) onClick(label = label) { action(); true }
                                },
                            ) {
                                SocialPill(label, { action?.invoke() }, primary = follow == FollowState.NONE, enabled = action != null)
                            }
                        }
                    }
                    if (myZone != null) SocialTextButton(stringResource(R.string.social_nearby_refresh), { viewModel.refresh() })
                }
            }
        }
        notice?.let { NoticeLine(it) }
    }

    if (explaining) {
        ConfirmSheet(
            icon = R.drawable.location_on,
            title = stringResource(R.string.social_nearby_sheet_title),
            points = listOf(
                R.drawable.location_on to stringResource(R.string.social_nearby_sheet_location),
                R.drawable.group to stringResource(R.string.social_nearby_sheet_zone),
                R.drawable.music_note to stringResource(R.string.social_nearby_sheet_song),
                R.drawable.globe to stringResource(R.string.social_nearby_sheet_public),
                R.drawable.check to stringResource(R.string.social_nearby_sheet_24h),
            ),
            confirm = stringResource(R.string.social_nearby_sheet_confirm),
            onConfirm = {
                explaining = false
                if (viewModel.hasPermission()) {
                    permission = true
                    viewModel.turnOn(::handle)
                } else {
                    launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            },
            onDismiss = { explaining = false },
        )
    }
}

@Composable
private fun NearbyText(res: Int) {
    Text(
        stringResource(res),
        style = socialTextStyle(15, color = SocialColors.Soft),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** My photo in the middle, and the people around it: direction and distance are the approximate ones of their zones. */
@Composable
private fun Radar(
    mePubkey: String,
    myName: String,
    myPicture: String?,
    myZone: String?,
    people: List<NearbyPerson>,
    profiles: Map<String, SocialUser>,
    active: Boolean,
    onOpen: (String) -> Unit,
) {
    val context = LocalContext.current
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(32.dp))
            .background(Brush.verticalGradient(listOf(RadarTop, RadarBottom))),
    ) {
        val half = maxWidth / 2
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            val c = center
            val r = size.minDimension / 2
            listOf(0.3f, 0.55f, 0.8f).forEach { drawCircle(Color.White.copy(alpha = 0.10f), r * it, c, style = Stroke(1.dp.toPx())) }
            if (active) {
                val reach = r * 0.8f
                drawArc(
                    color = SocialColors.Peach.copy(alpha = 0.16f),
                    startAngle = -70f,
                    sweepAngle = 40f,
                    useCenter = true,
                    topLeft = Offset(c.x - reach, c.y - reach),
                    size = Size(reach * 2, reach * 2),
                )
            }
        }
        if (active && myZone != null) {
            people.take(RADAR_MAX).forEach { person ->
                val (x, y) = NearbyRules.radarPoint(person, myZone)
                val name = nameOf(profiles[person.pubkey], person.pubkey, context)
                SocialAvatar(
                    person.pubkey, name, profiles[person.pubkey]?.picture, 48.dp,
                    Modifier
                        .align(Alignment.Center)
                        .offset(x = half * x, y = half * y)
                        .clickable(role = Role.Button) { onOpen(person.pubkey) },
                )
            }
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .size(84.dp)
                .border(3.dp, SocialColors.Peach, CircleShape)
                .padding(4.dp),
        ) {
            SocialAvatar(mePubkey, myName, myPicture, 70.dp)
        }
    }
}

private const val RADAR_MAX = 8

// ───────────────────────────── Map ─────────────────────────────

@Composable
fun SocialMapScreen(navController: NavController, viewModel: SocialNearbyViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val zones by viewModel.zones.collectAsStateWithLifecycle()
    val ranking by viewModel.ranking.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current
    LaunchedEffect(Unit) { viewModel.refresh() }

    Box(Modifier.fillMaxSize().background(Color(0xFF0F1117))) {
        MapBackdrop(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp),
            ) {
                SocialIconButton(R.drawable.arrow_back, stringResource(R.string.social_back), { navController.popBackStack() })
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.Black.copy(alpha = 0.38f))
                        .padding(horizontal = 16.dp),
                ) {
                    Icon(painterResource(R.drawable.location_on), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.social_map_city), style = socialTextStyle(15, FontWeight.SemiBold))
                }
                Spacer(Modifier.weight(1f))
                SocialIconButton(
                    R.drawable.social_layers,
                    stringResource(R.string.social_map_layers_cd),
                    { if (!navController.popBackStack(SocialRoutes.Nearby, inclusive = false)) navController.navigate(SocialRoutes.Nearby) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val myZone = state.zone
                when {
                    !state.on -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xE61A1A1C)).padding(20.dp),
                    ) {
                        Text(stringResource(R.string.social_map_off), style = socialTextStyle(15), textAlign = TextAlign.Center)
                        SocialButton(
                            stringResource(R.string.social_map_open_nearby),
                            { if (!navController.popBackStack(SocialRoutes.Nearby, inclusive = false)) navController.navigate(SocialRoutes.Nearby) },
                        )
                    }
                    myZone == null || zones.isEmpty() -> Text(
                        stringResource(if (state.noLocation) R.string.social_nearby_no_location else R.string.social_nearby_searching),
                        style = socialTextStyle(15, color = SocialColors.Soft),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    else -> ZoneGrid(myZone, zones) { song -> scope.playSong(song, player) }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 330.dp)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Color(0xF2141416))
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(width = 40.dp, height = 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)))
                SocialHeading(stringResource(R.string.social_map_sheet_title), Modifier.padding(top = 12.dp, bottom = 4.dp), size = 22)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = ltBottomInset() + 16.dp)) {
                    if (ranking.isEmpty() || !state.on) {
                        Text(stringResource(R.string.social_map_empty), style = socialTextStyle(15, color = SocialColors.Soft), modifier = Modifier.padding(vertical = 12.dp))
                    }
                    if (state.on) {
                        ranking.forEachIndexed { index, rank ->
                            RankRow(index + 1, rank) { scope.playSong(rank.song, player) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RankRow(position: Int, rank: SongRank, onPlay: () -> Unit) {
    val people = pluralStringResource(R.plurals.social_map_people, rank.people, rank.people)
    val line = stringResource(R.string.social_map_song_line, rank.song.artist, people)
    val spoken = stringResource(R.string.social_map_rank_cd, rank.song.title, rank.song.artist, people)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onPlay)
            .semantics { contentDescription = spoken }
            .padding(vertical = 4.dp),
    ) {
        Text(position.toString(), style = socialTextStyle(20, FontWeight.ExtraBold), modifier = Modifier.width(24.dp))
        Cover(rank.song, 48.dp, RoundedCornerShape(8.dp))
        Column(Modifier.weight(1f)) {
            Text(rank.song.title, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Cover(song: ChatSong, size: Dp, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(shape).background(fallbackBrush(song.videoId))) {
        if (song.thumbnail != null) {
            AsyncImage(model = song.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** The nine zones around mine (5 characters each), north on top. Where music plays, the cover of the most played song floats on it. */
@Composable
private fun ZoneGrid(myZone: String, zones: List<MapZone>, onPlay: (ChatSong) -> Unit) {
    val byCell = remember(zones) { zones.associateBy { it.cell } }
    val grid = remember(myZone) { NearbyRules.grid(myZone) }
    val mapCd = stringResource(R.string.social_map_cd)
    BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value).dp
        val cell = side / 3
        Column(Modifier.size(side).semantics { contentDescription = mapCd }) {
            grid.forEach { row ->
                Row {
                    row.forEach { code ->
                        ZoneCell(code?.let { byCell[it] }, cell, onPlay)
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoneCell(zone: MapZone?, size: Dp, onPlay: (ChatSong) -> Unit) {
    val people = zone?.people ?: 0
    val peopleText = pluralStringResource(R.plurals.social_map_people, people, people)
    val spoken = when {
        zone == null -> null
        zone.top != null -> stringResource(R.string.social_map_bubble_cd, zone.top.title, peopleText)
        people > 0 -> stringResource(R.string.social_map_zone_cd, peopleText)
        zone.mine -> stringResource(R.string.social_map_you)
        else -> null
    }
    Box(Modifier.size(size).padding(3.dp)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = if (people > 0) 0.10f else 0.04f))
                .then(if (zone?.mine == true) Modifier.border(2.dp, SocialColors.Peach, RoundedCornerShape(18.dp)) else Modifier)
                .semantics { if (spoken != null && zone?.top == null) contentDescription = spoken },
            contentAlignment = Alignment.Center,
        ) {
            val top = zone?.top
            if (top != null) {
                val bubble = min(size.value - 20f, 64f).dp
                Box(
                    Modifier
                        .size(bubble)
                        .clip(CircleShape)
                        .border(2.dp, Color.White, CircleShape)
                        .clickable(role = Role.Button) { onPlay(top) }
                        .semantics { contentDescription = spoken.orEmpty() },
                ) {
                    Cover(top, bubble, CircleShape)
                }
            } else if (people > 0) {
                Text(people.toString(), style = socialTextStyle(16, FontWeight.Bold))
            } else if (zone?.mine == true) {
                Icon(painterResource(R.drawable.location_on), contentDescription = null, tint = SocialColors.Peach, modifier = Modifier.size(24.dp))
            }
            if (top != null && people > 0) {
                Text(
                    people.toString(),
                    style = socialTextStyle(12, FontWeight.Bold, Color.Black),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
        }
    }
}

/** Not a real map: soft streets and a bit of water, only to give the zones a place to sit. */
@Composable
private fun MapBackdrop(modifier: Modifier) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val street = Color(0xFF1B2030)
        val w = size.width
        val h = size.height
        fun road(x1: Float, y1: Float, x2: Float, y2: Float, width: Float) =
            drawLine(street, Offset(w * x1, h * y1), Offset(w * x2, h * y2), strokeWidth = width.dp.toPx(), cap = StrokeCap.Round)
        road(0.18f, -0.02f, 0.30f, 1.02f, 14f)
        road(0.72f, -0.02f, 0.62f, 1.02f, 10f)
        road(-0.02f, 0.30f, 1.02f, 0.36f, 16f)
        road(-0.02f, 0.62f, 1.02f, 0.52f, 10f)
        road(0.05f, 0.05f, 0.95f, 0.85f, 7f)
        road(0.95f, 0.08f, 0.35f, 0.95f, 6f)
        val water = Path().apply {
            moveTo(0f, h * 0.70f)
            cubicTo(w * 0.30f, h * 0.62f, w * 0.60f, h * 0.80f, w, h * 0.68f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(water, Color(0xFF0E2433))
    }
}
