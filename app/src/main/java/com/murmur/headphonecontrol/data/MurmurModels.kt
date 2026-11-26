package com.murmur.headphonecontrol.data

import com.murmur.headphonecontrol.protocol.AutoPowerOff
import com.murmur.headphonecontrol.protocol.BatteryBaseline
import com.murmur.headphonecontrol.protocol.BatteryState
import com.murmur.headphonecontrol.protocol.BatteryUnit
import com.murmur.headphonecontrol.protocol.ChargingStatus
import com.murmur.headphonecontrol.protocol.ConnectionPriority
import com.murmur.headphonecontrol.protocol.EqualizerState
import com.murmur.headphonecontrol.protocol.GeneralSetting
import com.murmur.headphonecontrol.protocol.HeadphoneFinish
import com.murmur.headphonecontrol.protocol.HeadphoneState
import com.murmur.headphonecontrol.protocol.MdrProtocolVersion
import com.murmur.headphonecontrol.protocol.NcAmbButtonCycle
import com.murmur.headphonecontrol.protocol.NoiseControlMode
import com.murmur.headphonecontrol.protocol.NoiseControlState
import com.murmur.headphonecontrol.protocol.QuickAccessService
import com.murmur.headphonecontrol.protocol.SpeakToChatSensitivity
import com.murmur.headphonecontrol.protocol.SpeakToChatTimeout
import com.murmur.headphonecontrol.protocol.VoiceAssistant
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class AppThemeMode(val label: String) {
    LIGHT("Light"),
    STUDIO_DARK("Dark"),
    MATERIAL_YOU("Material You")
}

@Serializable
enum class HeadphoneAge(
    val label: String,
    val subtitle: String,
    val capacityMultiplier: Double
) {
    NEW_UNDER_1Y("New (< 1 year)", "~30h ANC · ~40h Off", 1.00),
    MODERATE_1_2Y("Moderate (1–2 years)", "~27.5h ANC · ~37h Off", 0.92),
    DAILY_2_3Y("Daily Driver (2–3 years)", "~25.5h ANC · ~34h Off", 0.85),
    HEAVY_3Y_PLUS("Well-Loved (3+ years)", "~23.5h ANC · ~31h Off", 0.78);

    fun subtitleFor(baseline: BatteryBaseline): String {
        val ancH = (baseline.ancHours * capacityMultiplier).roundToInt().coerceAtLeast(1)
        val offH = (baseline.offHours * capacityMultiplier).roundToInt().coerceAtLeast(1)
        return "~${ancH}h ANC · ~${offH}h Off"
    }
}

@Serializable
data class CustomEqProfile(
    val id: String,
    val name: String,
    val clearBass: Int,
    val bands: List<Int>
) {
    companion object {
        val defaultProfiles = listOf(
            CustomEqProfile("sony_balanced", "Balanced Clarity", clearBass = -1, bands = listOf(-3, 0, 2, 3, 2)),
            CustomEqProfile("warm_studio", "Warm Studio", clearBass = 2, bands = listOf(-1, 1, 2, 1, 1)),
            CustomEqProfile("podcast_vocal", "Podcast & Vocal", clearBass = -4, bands = listOf(-3, 2, 4, 3, 0)),
            CustomEqProfile("sub_bass", "Sub-Bass Punch", clearBass = 6, bands = listOf(-2, 0, 1, 2, 3))
        )
        val defaultXm5Profiles: List<CustomEqProfile> get() = defaultProfiles
    }
}

@Serializable
data class AmbientScene(
    val id: String,
    val name: String,
    val level: Int,
    val focusOnVoice: Boolean
) {
    companion object {
        val defaults = listOf(
            AmbientScene("street", "Street 10", level = 10, focusOnVoice = false),
            AmbientScene("office", "Office 14", level = 14, focusOnVoice = false),
            AmbientScene("convo", "Conversation 20", level = 20, focusOnVoice = true)
        )
    }
}

@Serializable
data class SettingsVaultSnapshot(
    val savedAtMs: Long,
    val noiseMode: NoiseControlMode,
    val ambientLevel: Int,
    val focusOnVoice: Boolean,
    val ncAmbButtonCycleWire: Int,
    val eqPresetCode: Int,
    val eqClearBass: Int,
    val eqBands: List<Int>,
    val dseeExtreme: Boolean,
    val connectionPriorityWire: Int,
    val speakToChat: Boolean,
    val speakToChatSensitivityWire: Int,
    val speakToChatTimeoutWire: Int,
    val wearingDetection: Boolean,
    val touchPanelEnabled: Boolean,
    val autoPowerOffWire: Int,
    val voiceAssistantWire: Int,
    val quickAccessDoubleWire: Int,
    val quickAccessTripleWire: Int,
    val multipointEnabled: Boolean,
    val voiceGuidanceEnabled: Boolean
) {
    fun diffsFrom(state: HeadphoneState): List<String> {
        val caps = state.capabilities
        val diffs = mutableListOf<String>()
        if (caps.supportsNoiseControl && state.noiseControl.mode != noiseMode) diffs.add("Noise Control")
        if (caps.supportsEqualizer && (state.equalizer.presetCode != eqPresetCode ||
                (eqPresetCode == 0xA0 && (state.equalizer.clearBass != eqClearBass || state.equalizer.bands != eqBands)))
        ) diffs.add("Equalizer")
        if (caps.supportsDsee && state.dseeExtreme != dseeExtreme) diffs.add("DSEE Extreme")
        if (caps.supportsSpeakToChat && state.speakToChat != speakToChat) diffs.add("Speak-to-Chat")
        if (caps.supportsWearingDetection && state.wearingDetection != wearingDetection) diffs.add("Wearing Detection")
        if (caps.supportsTouchPanel && state.touchPanelEnabled != touchPanelEnabled) diffs.add("Touch Panel")
        if (caps.supportsAutoPowerOff && (state.autoPowerOff.wireByte.toInt() and 0xFF) != autoPowerOffWire) diffs.add("Auto Power-Off")
        if (caps.supportsNcAmbButtonCycle && (state.ncAmbButtonCycle.wireValue.toInt() and 0xFF) != ncAmbButtonCycleWire) diffs.add("NC/AMB Button")
        if (caps.supportsConnectionPriority && (state.connectionPriority.wireByte.toInt() and 0xFF) != connectionPriorityWire) diffs.add("Connection Priority")
        if (caps.supportsMultipoint && state.multipointEnabled != multipointEnabled) diffs.add("Multipoint")
        return diffs
    }

    companion object {
        fun fromState(state: HeadphoneState, nowMs: Long): SettingsVaultSnapshot = SettingsVaultSnapshot(
            savedAtMs = nowMs,
            noiseMode = state.noiseControl.mode,
            ambientLevel = state.noiseControl.ambientLevel,
            focusOnVoice = state.noiseControl.focusOnVoice,
            ncAmbButtonCycleWire = state.ncAmbButtonCycle.wireValue.toInt() and 0xFF,
            eqPresetCode = state.equalizer.presetCode,
            eqClearBass = state.equalizer.clearBass,
            eqBands = state.equalizer.bands,
            dseeExtreme = state.dseeExtreme,
            connectionPriorityWire = state.connectionPriority.wireByte.toInt() and 0xFF,
            speakToChat = state.speakToChat,
            speakToChatSensitivityWire = state.speakToChatSensitivity.wireByte.toInt() and 0xFF,
            speakToChatTimeoutWire = state.speakToChatTimeout.wireByte.toInt() and 0xFF,
            wearingDetection = state.wearingDetection,
            touchPanelEnabled = state.touchPanelEnabled,
            autoPowerOffWire = state.autoPowerOff.wireByte.toInt() and 0xFF,
            voiceAssistantWire = state.voiceAssistant.wireByte.toInt() and 0xFF,
            quickAccessDoubleWire = state.quickAccessDoubleTap.wireByte.toInt() and 0xFF,
            quickAccessTripleWire = state.quickAccessTripleTap.wireByte.toInt() and 0xFF,
            multipointEnabled = state.multipointEnabled,
            voiceGuidanceEnabled = state.voiceGuidanceEnabled
        )
    }
}

@Serializable
data class CachedHeadphoneSnapshot(
    val lastSeenMs: Long,
    val modelName: String = "WH-1000XM5",
    val firmwareVersion: String = "",
    val batteryLevel: Int? = null,
    val isCharging: Boolean = false,
    val codecLabel: String = "—",
    val noiseControl: NoiseControlState = NoiseControlState(),
    val equalizer: EqualizerState = EqualizerState(),
    val dseeExtreme: Boolean = false,
    val speakToChat: Boolean = false,
    val wearingDetection: Boolean = true,
    val touchPanelEnabled: Boolean = true,
    val multipointEnabled: Boolean = true,
    val detectedFinish: HeadphoneFinish = HeadphoneFinish.OBSIDIAN_BLACK,
    val bluetoothAddress: String = "",
    val protocolVersion: MdrProtocolVersion = MdrProtocolVersion.V2,
    val hasTable2: Boolean = false,
    val leftBattery: BatteryUnit? = null,
    val rightBattery: BatteryUnit? = null,
    val caseBattery: BatteryUnit? = null
) {
    fun toHeadphoneState(): HeadphoneState = HeadphoneState(
        modelName = modelName,
        firmwareVersion = firmwareVersion,
        bluetoothAddress = bluetoothAddress,
        protocolVersion = protocolVersion,
        hasTable2 = hasTable2,
        detectedFinish = detectedFinish,
        battery = BatteryState(
            level = batteryLevel,
            chargingStatus = if (isCharging) ChargingStatus.CHARGING else ChargingStatus.NOT_CHARGING,
            left = leftBattery,
            right = rightBattery,
            caseBattery = caseBattery
        ),
        noiseControl = noiseControl,
        equalizer = equalizer,
        dseeExtreme = dseeExtreme,
        speakToChat = speakToChat,
        wearingDetection = wearingDetection,
        generalSettings = listOf(
            GeneralSetting(id = 0xD1, key = "TOUCH_PANEL_SETTING", isOn = touchPanelEnabled),
            GeneralSetting(id = 0xD2, key = "MULTIPOINT_SETTING", isOn = multipointEnabled)
        )
    )

    companion object {
        fun from(state: HeadphoneState, nowMs: Long) = CachedHeadphoneSnapshot(
            lastSeenMs = nowMs,
            modelName = state.modelName,
            firmwareVersion = state.firmwareVersion,
            batteryLevel = state.battery.effectiveLevel,
            isCharging = state.battery.isCharging,
            codecLabel = state.codec.label,
            noiseControl = state.noiseControl,
            equalizer = state.equalizer,
            dseeExtreme = state.dseeExtreme,
            speakToChat = state.speakToChat,
            wearingDetection = state.wearingDetection,
            touchPanelEnabled = state.touchPanelEnabled,
            multipointEnabled = state.multipointEnabled,
            detectedFinish = state.detectedFinish,
            bluetoothAddress = state.bluetoothAddress,
            protocolVersion = state.protocolVersion,
            hasTable2 = state.hasTable2,
            leftBattery = state.battery.left,
            rightBattery = state.battery.right,
            caseBattery = state.battery.caseBattery
        )
    }
}

@Serializable
data class PendingOfflineChanges(
    val noiseControl: NoiseControlState? = null,
    val eqPresetCode: Int? = null,
    val eqClearBass: Int? = null,
    val eqBands: List<Int>? = null,
    val dseeExtreme: Boolean? = null,
    val connectionPriorityWire: Int? = null,
    val speakToChat: Boolean? = null,
    val speakToChatSensitivityWire: Int? = null,
    val speakToChatTimeoutWire: Int? = null,
    val wearingDetection: Boolean? = null,
    val touchPanelEnabled: Boolean? = null,
    val autoPowerOffWire: Int? = null,
    val ncAmbButtonCycleWire: Int? = null,
    val voiceAssistantWire: Int? = null,
    val quickAccessDoubleWire: Int? = null,
    val quickAccessTripleWire: Int? = null,
    val multipointEnabled: Boolean? = null,
    val voiceGuidanceEnabled: Boolean? = null
) {
    val pendingLabels: List<String>
        get() = buildList {
            if (noiseControl != null) add("Noise Control")
            if (eqPresetCode != null || eqClearBass != null || eqBands != null) add("Equalizer")
            if (dseeExtreme != null) add("DSEE Extreme")
            if (connectionPriorityWire != null) add("Connection Priority")
            if (speakToChat != null || speakToChatSensitivityWire != null || speakToChatTimeoutWire != null) add("Speak-to-Chat")
            if (wearingDetection != null) add("Wear Detection")
            if (touchPanelEnabled != null) add("Touch Panel")
            if (autoPowerOffWire != null) add("Auto Power-Off")
            if (ncAmbButtonCycleWire != null) add("NC/AMB Button")
            if (voiceAssistantWire != null) add("Voice Assistant")
            if (quickAccessDoubleWire != null || quickAccessTripleWire != null) add("Quick Access")
            if (multipointEnabled != null) add("Multipoint")
            if (voiceGuidanceEnabled != null) add("Voice Guidance")
        }

    val pendingCount: Int get() = pendingLabels.size
    val isEmpty: Boolean get() = pendingCount == 0

    fun applyOverlay(base: HeadphoneState): HeadphoneState {
        if (isEmpty) return base
        val updatedGs = base.generalSettings.toMutableList()
        fun setGs(key: String, defaultId: Int, on: Boolean) {
            val idx = updatedGs.indexOfFirst { it.key == key }
            if (idx >= 0) updatedGs[idx] = updatedGs[idx].copy(isOn = on)
            else updatedGs.add(GeneralSetting(id = defaultId, key = key, isOn = on))
        }
        touchPanelEnabled?.let { setGs("TOUCH_PANEL_SETTING", 0xD1, it) }
        multipointEnabled?.let { setGs("MULTIPOINT_SETTING", 0xD2, it) }

        return base.copy(
            noiseControl = noiseControl ?: base.noiseControl,
            equalizer = base.equalizer.copy(
                presetCode = eqPresetCode ?: base.equalizer.presetCode,
                clearBass = eqClearBass ?: base.equalizer.clearBass,
                bands = eqBands ?: base.equalizer.bands
            ),
            dseeExtreme = dseeExtreme ?: base.dseeExtreme,
            connectionPriority = connectionPriorityWire?.let { ConnectionPriority.fromByte(it.toByte()) } ?: base.connectionPriority,
            speakToChat = speakToChat ?: base.speakToChat,
            speakToChatSensitivity = speakToChatSensitivityWire?.let { SpeakToChatSensitivity.fromByte(it.toByte()) } ?: base.speakToChatSensitivity,
            speakToChatTimeout = speakToChatTimeoutWire?.let { SpeakToChatTimeout.fromByte(it.toByte()) } ?: base.speakToChatTimeout,
            wearingDetection = wearingDetection ?: base.wearingDetection,
            autoPowerOff = autoPowerOffWire?.let { AutoPowerOff.fromByte(it.toByte()) } ?: base.autoPowerOff,
            ncAmbButtonCycle = ncAmbButtonCycleWire?.let { NcAmbButtonCycle.fromByte(it.toByte()) } ?: base.ncAmbButtonCycle,
            voiceAssistant = voiceAssistantWire?.let { VoiceAssistant.fromByte(it.toByte()) } ?: base.voiceAssistant,
            quickAccessDoubleTap = quickAccessDoubleWire?.let { QuickAccessService(it.toByte()) } ?: base.quickAccessDoubleTap,
            quickAccessTripleTap = quickAccessTripleWire?.let { QuickAccessService(it.toByte()) } ?: base.quickAccessTripleTap,
            voiceGuidanceEnabled = voiceGuidanceEnabled ?: base.voiceGuidanceEnabled,
            generalSettings = updatedGs
        )
    }
}

data class BatterySample(
    val timestampMs: Long,
    val level: Int,
    val isCharging: Boolean,
    val ncActive: Boolean,
    val highPowerDsp: Boolean,
    val deviceAddress: String = ""
)

data class BatteryProjection(
    val remainingMinutes: Int?,
    val estimatedEmptyAtMs: Long?,
    val drainRatePerHour: Double,
    val isCalibrated: Boolean,
    val validTransitions: Int,
    val calibrationProgress: Float
)
