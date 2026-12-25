package com.mochyy.mochymusic.modules

import android.content.Context
import android.media.AudioDeviceInfo
import com.mochyy.mochymusic.playback.audio.AudioOutputs
import com.mochyy.mochymusic.playback.audio.BluetoothCodecWatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class ModuleAudioOutput(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val system = AudioOutputs(context)
    @Volatile private var service: AudioOutputs? = null
    @Volatile private var casting: StateFlow<Boolean>? = null
    private val watcher = BluetoothCodecWatcher(context, ::active)
    private var watching = false
    private var routeJob: Job? = null
    private var castJob: Job? = null
    private val _state = MutableStateFlow(LosslessOutput())
    val state = _state.asStateFlow()

    init {
        scope.launch { watcher.state.collect { publish() } }
        system.onRouteChanged = { refresh() }
    }

    fun bind(outputs: AudioOutputs?, remote: StateFlow<Boolean>? = null) {
        service = outputs
        casting = remote
        scope.launch {
            routeJob?.cancel()
            routeJob = outputs?.let { scope.launch { it.devices.collect { refresh() } } }
            castJob?.cancel()
            castJob = remote?.let { scope.launch { it.collect { publish() } } }
            refresh()
        }
    }

    fun watch(needed: Boolean) {
        scope.launch {
            if (watching == needed) return@launch
            watching = needed
            if (needed) {
                watcher.start()
                system.start()
            } else {
                watcher.stop()
                system.release()
            }
            publish()
        }
    }

    fun refresh() {
        watcher.refresh()
        publish()
    }

    private fun publish() { _state.value = current() }

    private fun active() = (service ?: system).confirmedActiveDevice()

    fun current(): LosslessOutput {
        val device = active()
        val codecState = watcher.state.value
        val known = codecState as? BluetoothCodecWatcher.State.Known
        val bluetooth = device?.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        val codec = known?.takeIf { !bluetooth || device.id == it.deviceId }?.codec?.name
        val needsPermission = !watcher.hasPermission() && (bluetooth || codecState is BluetoothCodecWatcher.State.NeedsPermission)
        return LosslessOutput(
            device?.type, codec, needsPermission, casting?.value == true,
            bluetoothConnected = bluetooth || codecState !is BluetoothCodecWatcher.State.None,
        )
    }
}
