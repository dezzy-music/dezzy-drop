package com.mochyy.mochymusic.modules

import android.media.AudioDeviceInfo
import com.mochyy.mochymusic.module.MochyModule
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.modules.web.WebModuleManifest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal data class ModulePermissions(val allowDownloads: Boolean = true, val checkValidLossless: Boolean = false) {
    companion object {
        fun from(manifest: WebModuleManifest) =
            ModulePermissions(manifest.allowDownloads.flag() ?: true, manifest.checkValidLossless.flag() ?: false)

        private fun JsonElement?.flag(): Boolean? = when ((this as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()) {
            "1", "true" -> true
            "0", "false" -> false
            else -> null
        }
    }
}

internal interface PermissionedModule {
    val access: ModuleAccess
    fun invalidateStream(url: String): Boolean = false
}

internal val MochyModule.moduleAccess: ModuleAccess? get() = (this as? PermissionedModule)?.access

internal fun MochyModule.permitsSavingAudio(): Boolean = moduleAccess?.let {
    it.current.allowDownloads && !it.waitingForOutput
} ?: true

internal class ModuleAccess(initial: ModulePermissions, private val output: () -> LosslessOutput) {
    private val _permissions = MutableStateFlow(initial)
    val permissions = _permissions.asStateFlow()
    var current: ModulePermissions
        get() = _permissions.value
        set(value) { _permissions.value = value }

    val waitingForOutput: Boolean get() = current.checkValidLossless && !output().qualifies
    val onlyBitChord = MutableStateFlow(false)

    fun blockedResult(): ResolveResult.Unavailable = ResolveResult.Unavailable(OutputBlocked)

    companion object {
        const val OutputBlocked = "module_lossless_output_required"
    }
}

internal data class LosslessOutput(
    val type: Int? = null,
    val codec: String? = null,
    val needsPermission: Boolean = false,
    val casting: Boolean = false,
    val bluetoothConnected: Boolean = false,
) {
    val qualifies: Boolean
        get() = !casting && when (type) {
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_AUX_LINE,
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC,
            AudioDeviceInfo.TYPE_DOCK, AudioDeviceInfo.TYPE_DOCK_ANALOG -> true
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> !needsPermission && codec?.trim()?.lowercase()?.let {
                it == "ldac" || it == "aptx lossless" || Lhdc.matches(it)
            } == true
            else -> false
        }

    private companion object {
        val Lhdc = Regex("lhdc(?:[ _-]*v?[0-9]+(?:\\.[0-9]+)?)?")
    }
}
