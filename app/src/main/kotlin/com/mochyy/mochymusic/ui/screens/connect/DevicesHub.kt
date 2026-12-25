// DevicesHub.kt: every device this phone can use, whoever found it (Dezzy Connect, the paired devices or the tvs), as one list with one set of actions

package com.mochyy.mochymusic.ui.screens.connect

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DeviceForm
import com.mochyy.mochymusic.connect.DezzyConnect
import com.mochyy.mochymusic.connect.DezzyConnectSession
import com.mochyy.mochymusic.link.DeviceKind
import com.mochyy.mochymusic.link.phone.PairedDevice
import com.mochyy.mochymusic.playback.CastConnectionHandler
import com.mochyy.mochymusic.ui.screens.devices.DevicesLink
import com.mochyy.mochymusic.ui.screens.devices.rememberDevicesLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** one device; the same one can be known in more than one way, and then it is still one */
@Immutable
internal data class HubDevice(
    val key: String,
    val name: String,
    val form: DeviceForm,
    val connect: DezzyConnect.Device? = null,
    val paired: PairedDevice? = null,
    /** the paired device answers right now */
    val pairedLive: Boolean = false,
    val tv: CastConnectionHandler.CastTarget? = null,
    /** the music of this phone plays there, or this phone controls it */
    val active: Boolean = false,
) {
    val ready: Boolean get() = active || connect?.available == true || pairedLive || tv != null

    /** a device found in a second way changes its key, so an open screen still knows it by the old one */
    fun answersTo(id: String) = key == id || connect?.id == id || paired?.let { "link:${it.id}" } == id || tv?.let { "cast:${it.id}" } == id

    /** how it is reached, by its brand */
    val via: String
        get() = when {
            connect != null || paired != null -> "Dezzy"
            tv?.id?.startsWith("roku:") == true -> "Roku"
            tv?.id?.startsWith("dlna:") == true -> "DLNA"
            else -> "Chromecast"
        }
}

private val DeviceKind.form: DeviceForm
    get() = when (this) {
        DeviceKind.Phone -> DeviceForm.Phone
        DeviceKind.Tv -> DeviceForm.Tv
        DeviceKind.Desktop -> DeviceForm.Desktop
        DeviceKind.Tablet, DeviceKind.Car -> DeviceForm.Tablet
    }

private fun DeviceForm.sameSort(other: DeviceForm): Boolean {
    fun computer(form: DeviceForm) = form == DeviceForm.Desktop || form == DeviceForm.Laptop
    return this == other || computer(this) && computer(other)
}

/**
 * Joins the three lists. The same id is the same device; else the same name on the same sort of device is,
 * as long as only one has it (two phones of the same model stay two).
 */
internal fun mergeDevices(
    connect: List<DezzyConnect.Device>,
    paired: List<PairedDevice>,
    around: Set<String>,
    tvs: List<CastConnectionHandler.CastTarget>,
    connectActive: Set<String>,
    steering: String?,
    castingTo: String?,
): List<HubDevice> {
    val out = connect.mapTo(ArrayList()) { HubDevice(it.id, it.name, it.form, connect = it, active = it.id in connectActive) }
    fun named(name: String, form: DeviceForm, free: (HubDevice) -> Boolean) =
        out.indices.filter { i -> out[i].name.trim().equals(name.trim(), ignoreCase = true) && out[i].form.sameSort(form) && free(out[i]) }
            .singleOrNull() ?: -1

    for (device in paired) {
        val form = device.kind.form
        val live = device.id in around
        val active = device.id == steering
        val twins = paired.count { it.name.trim().equals(device.name.trim(), ignoreCase = true) && it.kind == device.kind }
        val at = out.indexOfFirst { it.connect?.id == device.id }.takeIf { it >= 0 }
            ?: if (twins == 1) named(device.name, form) { it.paired == null } else -1
        if (at >= 0) {
            out[at] = out[at].copy(paired = device, pairedLive = live, active = out[at].active || active)
        } else {
            out += HubDevice("link:${device.id}", device.name, form, paired = device, pairedLive = live, active = active)
        }
    }
    for (tv in tvs) {
        // a computer with Dezzy also offers itself as a receiver, under the same id
        val active = castingTo != null && tv.name == castingTo
        val same = out.indexOfFirst { it.connect?.id == tv.id }
        if (same >= 0) {
            if (active) out[same] = out[same].copy(active = true)
            continue
        }
        val at = named(tv.name, DeviceForm.Tv) { it.tv == null }
        if (at >= 0) {
            out[at] = out[at].copy(tv = tv, active = out[at].active || active)
        } else {
            out += HubDevice("cast:${tv.id}", tv.name, DeviceForm.Tv, tv = tv, active = active)
        }
    }
    // the tv playing now is shown even when the network has gone quiet about it
    if (castingTo != null && out.none { it.active && it.tv != null || it.connect != null && it.name == castingTo }) {
        out += HubDevice("cast:$castingTo", castingTo, DeviceForm.Tv, tv = CastConnectionHandler.CastTarget("", castingTo, null), active = true)
    }
    return out.distinctBy { it.key }.sortedWith(compareBy({ !it.active }, { !it.ready }, { it.name.lowercase() }))
}

private var tvLooks = 0

/** Looks for tvs while this is on show. Two screens can ask at once, so passing from one to the other does not stop it. */
@Composable
internal fun HoldTvDiscovery(cast: CastConnectionHandler?) {
    DisposableEffect(cast) {
        if (cast != null && tvLooks++ == 0) cast.startDiscovery()
        onDispose { if (cast != null && --tvLooks == 0) cast.stopDiscovery() }
    }
}

/** the list and what can be done with a device of it, the same way for every kind */
internal class DevicesHub(
    val link: DevicesLink,
    val cast: CastConnectionHandler?,
    private val scope: CoroutineScope,
) {
    var devices: List<HubDevice> by mutableStateOf(emptyList())
        internal set
    var hasMusic: Boolean = false
        internal set

    /** the tv tapped last, so its row can say how it is going */
    var tapped by mutableStateOf<String?>(null)
        private set

    fun find(id: String) = devices.firstOrNull { it.answersTo(id) }

    // a tv lets go first: that puts its second back on this phone's player, which is the one handed over
    private suspend fun releaseTv() {
        val cast = cast ?: return
        if (!cast.isCasting.value) return
        cast.disconnect()
        withTimeoutOrNull(5_000L) { cast.isCasting.first { !it } }
    }

    private fun stopSteering() {
        if (link.remote.target.value != null) link.remote.stop()
    }

    /** the music of this phone goes on over there; false when this device can not take it now */
    fun put(device: HubDevice): Boolean {
        val connect = device.connect
        val paired = device.paired
        val tv = device.tv
        when {
            device.active -> return false
            connect?.available == true -> {
                if (!hasMusic) return false
                stopSteering()
                scope.launch { releaseTv(); DezzyConnectSession.moveTo(connect.id) }
            }
            device.pairedLive && paired?.remoteControl == true -> scope.launch {
                releaseTv()
                link.remote.start(paired, handOver = false)
                if (hasMusic) link.remote.handOver()
            }
            tv != null && cast != null -> {
                tapped = device.key
                stopSteering()
                cast.connectTo(tv.id)
            }
            else -> return false
        }
        return true
    }

    /** this phone becomes the control: of what plays there when something does, else of its own music sent there */
    fun control(device: HubDevice): Boolean {
        val connect = device.connect
        if (!device.active && connect?.available == true && connect.now != null) {
            stopSteering()
            scope.launch { releaseTv(); DezzyConnectSession.joinRemote(connect.id) }
            return true
        }
        if (connect?.available != true && device.pairedLive && device.paired?.remoteControl == true) {
            steerOnly(device)
            return true
        }
        return put(device)
    }

    /** this phone becomes the remote of a paired device and leaves what plays there alone */
    fun steerOnly(device: HubDevice) {
        val paired = device.paired ?: return
        scope.launch { releaseTv(); link.remote.start(paired, handOver = false) }
    }

    /** the song carries on here from the same second */
    fun backHere(device: HubDevice) {
        if (device.paired?.let { link.remote.isSteering(it.id) } == true) link.remote.stop()
        if (cast?.isCasting?.value == true && cast.castDeviceName.value == device.name) cast.disconnect(keepPlaying = true)
        if (device.connect != null && DezzyConnectSession.role.value != null) DezzyConnectSession.dropPeer()
    }
}

@Composable
internal fun rememberDevicesHub(): DevicesHub {
    val link = rememberDevicesLink()
    val cast = LocalPlayerConnection.current?.service?.castConnectionHandler
    val scope = rememberCoroutineScope()
    val hub = remember(link, cast) { DevicesHub(link, cast, scope) }

    val connect by DezzyConnect.devices.collectAsState()
    val members by DezzyConnectSession.members.collectAsState()
    val centre by DezzyConnectSession.hub.collectAsState()
    val paired by link.host.devices.collectAsState()
    val live by link.host.live.collectAsState()
    val target by link.remote.target.collectAsState()
    val tvs by remember(cast) { cast?.targets ?: MutableStateFlow(emptyList()) }.collectAsState()
    val casting by remember(cast) { cast?.isCasting ?: MutableStateFlow(false) }.collectAsState()
    val castName by remember(cast) { cast?.castDeviceName ?: MutableStateFlow(null) }.collectAsState()

    // a paired device drops to "not around" on its own, so the list looks at the clock while on screen
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            link.host.checkPeersNow()
            while (true) {
                now = System.currentTimeMillis()
                delay(15_000)
            }
        }
    }
    HoldTvDiscovery(cast)

    val around = remember(live, now) { link.host.liveDevices(maxOf(now, System.currentTimeMillis())).mapTo(HashSet()) { it.id } }
    val list = remember(connect, members, centre, paired, around, target, tvs, casting, castName) {
        val active = members.mapTo(HashSet()) { it.id }.apply { centre?.let { add(it.id) } }
        mergeDevices(connect, paired, around, tvs, active, target?.id, castName.takeIf { casting })
    }
    hub.hasMusic = rememberHasMusic()
    if (hub.devices != list) hub.devices = list
    return hub
}

/** what a device is doing, in a few words */
@Composable
internal fun hubStatus(hub: DevicesHub, device: HubDevice, withBrand: Boolean = true): String {
    val cast = hub.cast
    val connecting by remember(cast) { cast?.isConnecting ?: MutableStateFlow(false) }.collectAsState()
    val failed by remember(cast) { cast?.castFailed ?: MutableStateFlow(false) }.collectAsState()
    val seen = device.paired?.lastSeenAt ?: 0L
    val state = when {
        !device.active && device.tv != null && hub.tapped == device.key && connecting -> return stringResource(R.string.cast_connecting)
        device.tv != null && hub.tapped == device.key && failed -> return stringResource(R.string.cast_tv_external_failed, device.name)
        device.active -> stringResource(R.string.devices_hub_here)
        device.connect?.available == true -> deviceStatus(device.connect)
        device.ready -> stringResource(R.string.connect_status_ready)
        seen > 0L -> return stringResource(
            R.string.tv_link_status_seen,
            DateUtils.getRelativeTimeSpanString(seen, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
        )
        else -> return stringResource(R.string.connect_status_asleep)
    }
    return if (withBrand) "$state · ${device.via}" else state
}
