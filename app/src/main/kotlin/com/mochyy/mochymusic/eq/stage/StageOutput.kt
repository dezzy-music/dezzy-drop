// StageOutput.kt

package com.mochyy.mochymusic.eq.stage

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.os.Build
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.playback.audio.AudioOutputs

/** where the music is playing, and whether that's a speaker (3d sound made for two ears doesn't work there) */
data class StageOutput(
    /** stays the same for one device across connections, so a choice made by hand sticks to it */
    val key: String,
    /** blank for the phone's speaker and wired headphones, the ui names those itself */
    val name: String,
    val kind: AudioOutputs.Kind,
    val guessedSpeaker: Boolean,
    val confirmedHeadphones: Boolean = false,
) {
    fun isSpeaker(settings: StageSettings): Boolean = settings.outputKinds[key] ?: guessedSpeaker

    companion object {
        val PhoneSpeaker = StageOutput("phone", "", AudioOutputs.Kind.PHONE, guessedSpeaker = true)

        // the kinds of bluetooth device that are boxes in a room rather than something on your ears
        private val SpeakerClasses = setOf(
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
        )

        fun of(context: Context, device: AudioDeviceInfo?): StageOutput {
            if (device == null) return PhoneSpeaker
            val kind = AudioOutputs.kindOf(device.type) ?: return PhoneSpeaker
            if (kind == AudioOutputs.Kind.PHONE) return PhoneSpeaker
            val name = if (kind == AudioOutputs.Kind.WIRED) "" else device.productName?.toString()?.trim().orEmpty()
            val bluetoothClass = if (kind == AudioOutputs.Kind.BLUETOOTH) deviceClass(context, device.address) else null
            val speaker = when {
                kind == AudioOutputs.Kind.HDMI -> true
                device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER -> true
                device.type == AudioDeviceInfo.TYPE_LINE_ANALOG || device.type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                    device.type == AudioDeviceInfo.TYPE_AUX_LINE -> true
                kind == AudioOutputs.Kind.BLUETOOTH -> bluetoothClass in SpeakerClasses
                else -> false
            }
            val headphones = !speaker && when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLE_HEADSET -> true
                else -> bluetoothClass == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET ||
                    bluetoothClass == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES
            }
            return StageOutput("${kind.name}:${device.type}:$name", name, kind, speaker, headphones)
        }

        // without the nearby devices permission there's no way to tell, and most bluetooth music goes to earbuds
        private fun deviceClass(context: Context, address: String?): Int? {
            if (address.isNullOrBlank()) return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            ) return null
            return runCatching {
                val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                adapter?.getRemoteDevice(address)?.bluetoothClass?.deviceClass
            }.getOrNull()
        }
    }
}
