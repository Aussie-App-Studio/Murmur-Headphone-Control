package com.murmur.headphonecontrol.protocol

import kotlinx.serialization.Serializable

@Serializable
enum class MdrProtocolVersion(val label: String) {
    V1("MDR V1"),
    V2("MDR V2"),
    BOSE_BMAP("Bose BMAP"),
    SOUNDCORE("Soundcore"),
    GALAXY_BUDS("Galaxy Buds"),
    AIRPODS_AAP("AirPods AAP"),
    GENERIC_BT("Bluetooth Audio")
}

@Serializable
enum class NoiseControlMode {
    NOISE_CANCELLING,
    AMBIENT_SOUND,
    OFF;

    fun nextInCycle(cycle: NcAmbButtonCycle): NoiseControlMode = when (cycle) {
        NcAmbButtonCycle.NC_AMBIENT -> if (this == NOISE_CANCELLING) AMBIENT_SOUND else NOISE_CANCELLING
        NcAmbButtonCycle.NC_OFF -> if (this == NOISE_CANCELLING) OFF else NOISE_CANCELLING
        NcAmbButtonCycle.AMBIENT_OFF -> if (this == AMBIENT_SOUND) OFF else AMBIENT_SOUND
        NcAmbButtonCycle.NC_AMBIENT_OFF -> when (this) {
            NOISE_CANCELLING -> AMBIENT_SOUND
            AMBIENT_SOUND -> OFF
            OFF -> NOISE_CANCELLING
        }
    }
}

@Serializable
data class NoiseControlState(
    val mode: NoiseControlMode = NoiseControlMode.NOISE_CANCELLING,
    val ambientLevel: Int = 10,
    val focusOnVoice: Boolean = false
)

enum class NcAmbButtonCycle(val wireValue: Byte, val label: String) {
    NC_AMBIENT_OFF(0x01, "NC -> Ambient -> Off"),
    NC_AMBIENT(0x02, "NC <-> Ambient (Skip Off)"),
    NC_OFF(0x03, "NC <-> Off"),
    AMBIENT_OFF(0x04, "Ambient <-> Off");

    companion object {
        fun fromByte(b: Byte): NcAmbButtonCycle? = entries.firstOrNull { it.wireByteMatches(b) }
        private fun NcAmbButtonCycle.wireByteMatches(b: Byte): Boolean = wireValue == b
    }
}

enum class AudioCodec(val wireByte: Byte, val label: String, val isHighDraw: Boolean) {
    UNSETTLED(0x00, "—", false),
    SBC(0x01, "SBC", false),
    AAC(0x02, "AAC", false),
    LDAC(0x10, "LDAC", true),
    APTX(0x20, "aptX", false),
    APTX_HD(0x21, "aptX HD", true),
    LC3(0x30, "LC3", false),
    OTHER(0xFF.toByte(), "Other", false);

    companion object {
        fun fromByte(b: Byte): AudioCodec = entries.firstOrNull { it.wireByte == b } ?: OTHER
    }
}

@Serializable
enum class ChargingStatus(val wireByte: Byte) {
    NOT_CHARGING(0x00),
    CHARGING(0x01),
    UNKNOWN(0x02),
    CHARGED(0x03);

    val isPluggedIn: Boolean get() = this == CHARGING || this == CHARGED

    companion object {
        fun fromByte(b: Byte): ChargingStatus = entries.firstOrNull { it.wireByte == b } ?: UNKNOWN
    }
}

@Serializable
data class BatteryUnit(
    val level: Int,
    val chargingStatus: ChargingStatus = ChargingStatus.NOT_CHARGING
) {
    val isCharging: Boolean get() = chargingStatus == ChargingStatus.CHARGING
    val isPluggedIn: Boolean get() = chargingStatus.isPluggedIn
}

data class BatteryState(
    val level: Int? = null,
    val chargingStatus: ChargingStatus = ChargingStatus.NOT_CHARGING,
    val left: BatteryUnit? = null,
    val right: BatteryUnit? = null,
    val caseBattery: BatteryUnit? = null
) {
    val isCharging: Boolean
        get() = chargingStatus == ChargingStatus.CHARGING ||
            left?.isCharging == true ||
            right?.isCharging == true

    val isDualBattery: Boolean
        get() = left != null || right != null

    val effectiveLevel: Int?
        get() = if (isDualBattery) {
            listOfNotNull(left?.level, right?.level).minOrNull() ?: level
        } else {
            level
        }
}

enum class EqualizerPreset(val wireByte: Byte, val label: String) {
    OFF(0x00, "Off"),
    BRIGHT(0x10, "Bright"),
    EXCITED(0x11, "Excited"),
    MELLOW(0x12, "Mellow"),
    RELAXED(0x13, "Relaxed"),
    VOCAL(0x14, "Vocal"),
    TREBLE_BOOST(0x15, "Treble Boost"),
    BASS_BOOST(0x16, "Bass Boost"),
    SPEECH(0x17, "Speech"),
    MANUAL(0xA0.toByte(), "Manual"),
    CUSTOM_1(0xA1.toByte(), "Custom 1"),
    CUSTOM_2(0xA2.toByte(), "Custom 2");

    val isCustomizable: Boolean
        get() = this == MANUAL || this == CUSTOM_1 || this == CUSTOM_2

    companion object {
        fun fromByte(b: Byte): EqualizerPreset? = entries.firstOrNull { it.wireByte == b }
    }
}

@Serializable
data class EqualizerState(
    val presetCode: Int = EqualizerPreset.OFF.wireByte.toInt() and 0xFF,
    val clearBass: Int = 0,
    val bands: List<Int> = listOf(0, 0, 0, 0, 0),
    val availablePresetCodes: List<Int> = emptyList(),
    val bandCount: Int = 5,
    val stepCount: Int = 21,
    val hasClearBass: Boolean = true
) {
    val preset: EqualizerPreset?
        get() = EqualizerPreset.fromByte(presetCode.toByte())

    val maxGain: Int
        get() = (stepCount / 2).coerceAtLeast(1)

    val minGain: Int
        get() = -maxGain
}

enum class ConnectionPriority(val wireByte: Byte, val label: String) {
    SOUND_QUALITY(0x00, "Prioritize Sound Quality"),
    STABLE_CONNECTION(0x01, "Prioritize Stable Connection");

    companion object {
        fun fromByte(b: Byte): ConnectionPriority = entries.firstOrNull { it.wireByte == b } ?: SOUND_QUALITY
    }
}

enum class SpeakToChatSensitivity(val wireByte: Byte, val label: String) {
    AUTO(0x00, "Auto"),
    HIGH(0x01, "High"),
    LOW(0x02, "Low");

    companion object {
        fun fromByte(b: Byte): SpeakToChatSensitivity = entries.firstOrNull { it.wireByte == b } ?: AUTO
    }
}

enum class SpeakToChatTimeout(val wireByte: Byte, val label: String) {
    SHORT_5S(0x00, "Short (~5s)"),
    STANDARD_15S(0x01, "Standard (~15s)"),
    LONG_30S(0x02, "Long (~30s)"),
    NEVER(0x03, "Don't end automatically");

    companion object {
        fun fromByte(b: Byte): SpeakToChatTimeout = entries.firstOrNull { it.wireByte == b } ?: STANDARD_15S
    }
}

enum class AutoPowerOff(val wireByte: Byte, val label: String) {
    AFTER_5_MIN(0x00, "After 5 minutes"),
    AFTER_30_MIN(0x01, "After 30 minutes"),
    AFTER_1_HOUR(0x02, "After 1 hour"),
    AFTER_3_HOURS(0x03, "After 3 hours"),
    AFTER_15_MIN(0x04, "After 15 minutes"),
    WHEN_REMOVED(0x10, "When headphones are removed"),
    NEVER(0x11, "Do not turn off");

    companion object {
        fun fromByte(b: Byte): AutoPowerOff? = entries.firstOrNull { it.wireByte == b }
    }
}

enum class VoiceAssistant(val wireByte: Byte, val label: String) {
    DEVICE_DEFAULT(0x30, "Phone Voice Assistant"),
    GOOGLE_ASSISTANT(0x31, "Google Assistant"),
    ALEXA(0x32, "Amazon Alexa"),
    TENCENT(0x33, "Tencent Xiaowei"),
    SONY(0x34, "Sony Voice Assistant"),
    SET_ELSEWHERE(0x3F, "Configured on another device"),
    OFF(0xFF.toByte(), "Off");

    companion object {
        fun fromByte(b: Byte): VoiceAssistant = entries.firstOrNull { it.wireByte == b } ?: OFF
    }
}

enum class AssignablePreset(val wireByte: Byte, val label: String) {
    AMBIENT_SOUND_CONTROL(0x00, "Ambient Sound Control"),
    VOLUME_CONTROL(0x10, "Volume Control"),
    PLAYBACK_CONTROL(0x20, "Playback Control"),
    VOICE_RECOGNITION(0x30, "Voice Recognition"),
    GOOGLE_ASSISTANT(0x31, "Google Assistant"),
    ALEXA(0x32, "Amazon Alexa"),
    TENCENT(0x33, "Tencent Xiaowei"),
    NO_FUNCTION(0xFF.toByte(), "None");

    companion object {
        fun fromByte(b: Byte): AssignablePreset =
            entries.firstOrNull { it.wireByte == b } ?: NO_FUNCTION
    }
}

data class AssignableSetting(
    val keySide: Int,
    val preset: AssignablePreset,
    val availablePresets: List<AssignablePreset> = emptyList()
) {
    val sideLabel: String
        get() = when (keySide) {
            0 -> "Left"
            1 -> "Right"
            else -> "Button ${keySide + 1}"
        }
}

data class QuickAccessService(val wireByte: Byte) {
    val label: String
        get() = when (wireByte.toInt() and 0xFF) {
            0x00 -> "Off"
            0x01 -> "Spotify Tap"
            else -> "Service ${wireByte.toInt() and 0xFF}"
        }
}

data class GeneralSetting(
    val id: Int,
    val key: String,
    val summaryKey: String = "",
    val isOn: Boolean = false
)

data class PairedDevice(
    val address: String,
    val name: String,
    val isConnected: Boolean,
    val isPlaying: Boolean,
    val classOfDevice: Int
)

data class HeadsetAlert(
    val messageType: Int,
    val needsAnswer: Boolean
) {
    val message: String
        get() = when (messageType) {
            0x00 -> "Headphones will briefly reconnect to change connection mode."
            0x01 -> "Headphones will briefly reconnect to update button assignment."
            0x06, 0x07 -> "Headphones will briefly reconnect to change Multipoint."
            0x08, 0x2B -> "Battery life will be shorter with this sound setting."
            0x0A, 0x0B -> "Touch sensor control panel will be turned off."
            0x0C, 0x0D -> "Touch sensor control panel will be turned on."
            0x16, 0x17, 0x18 -> "Voice assistant setting will be updated."
            0x1C, 0x2A -> "LDAC is unavailable with this connection setting."
            0x70, 0x72 -> "With two devices connected, LDAC runs at a lower bitrate."
            0x71 -> "Prioritizing sound quality with two devices connected may reduce stability."
            else -> "Headphones request confirmation (0x${messageType.toString(16).uppercase()})."
        }
}

@Serializable
enum class HeadphoneFinish(
    val label: String,
    val shellRgb: Long,
    val cushionRgb: Long,
    val metalRgb: Long
) {
    OBSIDIAN_BLACK("Black", 0xFF23262B, 0xFF16181C, 0xFF7A7E87),
    PLATINUM_SILVER("Silver", 0xFFD8D2C9, 0xFFC7C0B6, 0xFFB8B1A7),
    MIDNIGHT_BLUE("Blue", 0xFF1E3048, 0xFF152234, 0xFF607898),
    SMOKY_PINK("Pink", 0xFFCCA9A7, 0xFFBA9694, 0xFFD4B9B0),
    WARM_WHITE("White", 0xFFECEAE4, 0xFFDAD6CE, 0xFFB8B4AC),
    FOREST_GRAY("Forest Gray", 0xFF4F5A54, 0xFF39413D, 0xFF8D9690),
    CRIMSON_RED("Red", 0xFF8F242C, 0xFF66181E, 0xFFC0767B),
    CHAMPAGNE_GOLD("Champagne Gold", 0xFFCDBBA5, 0xFFB2A08A, 0xFFD9C7B2),
    VIOLET("Violet", 0xFF6D5D7E, 0xFF51445E, 0xFFA294B2);

    companion object {
        fun fromSonyColorByte(code: Int): HeadphoneFinish = when (code and 0xFF) {
            0x01 -> OBSIDIAN_BLACK
            0x02, 0x03, 0x09, 0x0B -> PLATINUM_SILVER
            0x04 -> CRIMSON_RED
            0x05 -> MIDNIGHT_BLUE
            0x06 -> SMOKY_PINK
            0x07 -> WARM_WHITE
            0x08 -> FOREST_GRAY
            0x0A -> CHAMPAGNE_GOLD
            0x0C -> VIOLET
            else -> OBSIDIAN_BLACK
        }
    }
}

@Serializable
enum class HeadphoneFinishOverride(val label: String) {
    AUTO("Auto (From Headphones)"),
    OBSIDIAN_BLACK(HeadphoneFinish.OBSIDIAN_BLACK.label),
    PLATINUM_SILVER(HeadphoneFinish.PLATINUM_SILVER.label),
    MIDNIGHT_BLUE(HeadphoneFinish.MIDNIGHT_BLUE.label),
    SMOKY_PINK(HeadphoneFinish.SMOKY_PINK.label),
    WARM_WHITE(HeadphoneFinish.WARM_WHITE.label),
    FOREST_GRAY(HeadphoneFinish.FOREST_GRAY.label),
    CRIMSON_RED(HeadphoneFinish.CRIMSON_RED.label),
    CHAMPAGNE_GOLD(HeadphoneFinish.CHAMPAGNE_GOLD.label),
    VIOLET(HeadphoneFinish.VIOLET.label);

    fun resolve(detected: HeadphoneFinish): HeadphoneFinish = when (this) {
        AUTO -> detected
        OBSIDIAN_BLACK -> HeadphoneFinish.OBSIDIAN_BLACK
        PLATINUM_SILVER -> HeadphoneFinish.PLATINUM_SILVER
        MIDNIGHT_BLUE -> HeadphoneFinish.MIDNIGHT_BLUE
        SMOKY_PINK -> HeadphoneFinish.SMOKY_PINK
        WARM_WHITE -> HeadphoneFinish.WARM_WHITE
        FOREST_GRAY -> HeadphoneFinish.FOREST_GRAY
        CRIMSON_RED -> HeadphoneFinish.CRIMSON_RED
        CHAMPAGNE_GOLD -> HeadphoneFinish.CHAMPAGNE_GOLD
        VIOLET -> HeadphoneFinish.VIOLET
    }
}

data class HeadphoneCapabilities(
    val supportsSingleBattery: Boolean,
    val supportsDualBattery: Boolean,
    val supportsCaseBattery: Boolean,
    val supportsPowerOff: Boolean,
    val supportsAutoPowerOff: Boolean,
    val autoPowerOffSubtype: Int,
    val supportsCodec: Boolean,
    val supportsEqualizer: Boolean,
    val supportsNoiseControl: Boolean,
    val ncControlSubtype: Int,
    val supportsNcAmbButtonCycle: Boolean,
    val supportsConnectionPriority: Boolean,
    val supportsDsee: Boolean,
    val supportsWearingDetection: Boolean,
    val supportsAssignableSettings: Boolean,
    val supportsVoiceAssistant: Boolean,
    val supportsSpeakToChat: Boolean,
    val supportsQuickAccess: Boolean,
    val supportsTouchPanel: Boolean,
    val supportsMultipoint: Boolean,
    val supportsPairedDevices: Boolean,
    val supportsVoiceGuidance: Boolean
) {
    companion object {
        fun from(
            protocolVersion: MdrProtocolVersion,
            t1Functions: Set<Int>,
            t2Functions: Set<Int>,
            hasTable2: Boolean,
            generalSettings: List<GeneralSetting>,
            pairedDevices: List<PairedDevice>,
            assignableSettings: List<AssignableSetting>
        ): HeadphoneCapabilities {
            if (protocolVersion == MdrProtocolVersion.V1) {
                return fromV1(t1Functions, assignableSettings)
            }
            val assumeDefault = t1Functions.isEmpty()
            val ncInT1 = t1Functions.any { it in 0x61..0x68 || it in 0x6B..0x6F }
            val ncSubtype = if (assumeDefault || 0x68 in t1Functions || t1Functions.any { it in 0x6B..0x6D }) {
                0x17
            } else {
                0x11
            }
            val apoSubtype = if (0x26 in t1Functions && 0x25 !in t1Functions) 0x04 else 0x05

            return HeadphoneCapabilities(
                supportsSingleBattery = assumeDefault || 0x20 in t1Functions,
                supportsDualBattery = 0x21 in t1Functions,
                supportsCaseBattery = 0x22 in t1Functions,
                supportsPowerOff = assumeDefault || 0x23 in t1Functions,
                supportsAutoPowerOff = assumeDefault || 0x25 in t1Functions || 0x26 in t1Functions,
                autoPowerOffSubtype = apoSubtype,
                supportsCodec = assumeDefault || 0x12 in t1Functions,
                supportsEqualizer = assumeDefault || 0x50 in t1Functions || 0x51 in t1Functions,
                supportsNoiseControl = assumeDefault || ncInT1,
                ncControlSubtype = ncSubtype,
                supportsNcAmbButtonCycle = assumeDefault || 0x69 in t1Functions,
                supportsConnectionPriority = assumeDefault || 0xE1 in t1Functions,
                supportsDsee = assumeDefault || 0xE2 in t1Functions,
                supportsWearingDetection = assumeDefault || 0xF1 in t1Functions,
                supportsAssignableSettings = 0xF3 in t1Functions || assignableSettings.isNotEmpty(),
                supportsVoiceAssistant = assumeDefault || 0xF4 in t1Functions,
                supportsSpeakToChat = assumeDefault || 0xFC in t1Functions,
                supportsQuickAccess = assumeDefault || 0xFD in t1Functions,
                supportsTouchPanel = generalSettings.any { it.key == "TOUCH_PANEL_SETTING" } || assumeDefault,
                supportsMultipoint = generalSettings.any { it.key == "MULTIPOINT_SETTING" } || assumeDefault,
                supportsPairedDevices = (hasTable2 && (t2Functions.isEmpty() || 0x31 in t2Functions || 0x32 in t2Functions || 0x33 in t2Functions)) || pairedDevices.isNotEmpty(),
                supportsVoiceGuidance = hasTable2 && (t2Functions.isEmpty() || 0x41 in t2Functions)
            )
        }

        private fun fromV1(
            t1Functions: Set<Int>,
            assignableSettings: List<AssignableSetting>
        ): HeadphoneCapabilities {
            val assumeDefault = t1Functions.isEmpty()
            val ncInT1 = 0x31 in t1Functions || 0x32 in t1Functions || 0x33 in t1Functions
            val ncSubtype = if (assumeDefault || 0x32 in t1Functions || 0x33 in t1Functions) 0x02 else 0x01
            return HeadphoneCapabilities(
                supportsSingleBattery = assumeDefault || 0x21 in t1Functions,
                supportsDualBattery = 0x22 in t1Functions,
                supportsCaseBattery = 0x23 in t1Functions,
                supportsPowerOff = assumeDefault || 0x24 in t1Functions,
                supportsAutoPowerOff = assumeDefault || 0x25 in t1Functions,
                autoPowerOffSubtype = 0x01,
                supportsCodec = assumeDefault || 0x13 in t1Functions,
                supportsEqualizer = assumeDefault || 0x51 in t1Functions || 0x53 in t1Functions,
                supportsNoiseControl = assumeDefault || ncInT1,
                ncControlSubtype = ncSubtype,
                supportsNcAmbButtonCycle = false,
                supportsConnectionPriority = assumeDefault || 0x82 in t1Functions,
                supportsDsee = assumeDefault || 0x72 in t1Functions,
                supportsWearingDetection = assumeDefault || 0xD2 in t1Functions,
                supportsAssignableSettings = 0xB1 in t1Functions || assignableSettings.isNotEmpty(),
                supportsVoiceAssistant = false,
                supportsSpeakToChat = false,
                supportsQuickAccess = false,
                supportsTouchPanel = false,
                supportsMultipoint = false,
                supportsPairedDevices = false,
                supportsVoiceGuidance = assumeDefault || 0xC1 in t1Functions
            )
        }

        fun boseBmap() = HeadphoneCapabilities(
            supportsSingleBattery = true,
            supportsDualBattery = false,
            supportsCaseBattery = false,
            supportsPowerOff = false,
            supportsAutoPowerOff = true,
            autoPowerOffSubtype = 0,
            supportsCodec = true,
            supportsEqualizer = false,
            supportsNoiseControl = true,
            ncControlSubtype = 0,
            supportsNcAmbButtonCycle = false,
            supportsConnectionPriority = false,
            supportsDsee = false,
            supportsWearingDetection = false,
            supportsAssignableSettings = false,
            supportsVoiceAssistant = false,
            supportsSpeakToChat = false,
            supportsQuickAccess = false,
            supportsTouchPanel = false,
            supportsMultipoint = true,
            supportsPairedDevices = true,
            supportsVoiceGuidance = true
        )

        fun soundcore(hasDualBattery: Boolean = false) = HeadphoneCapabilities(
            supportsSingleBattery = !hasDualBattery,
            supportsDualBattery = hasDualBattery,
            supportsCaseBattery = false,
            supportsPowerOff = false,
            supportsAutoPowerOff = false,
            autoPowerOffSubtype = 0,
            supportsCodec = true,
            supportsEqualizer = true,
            supportsNoiseControl = true,
            ncControlSubtype = 0,
            supportsNcAmbButtonCycle = false,
            supportsConnectionPriority = false,
            supportsDsee = false,
            supportsWearingDetection = false,
            supportsAssignableSettings = false,
            supportsVoiceAssistant = false,
            supportsSpeakToChat = false,
            supportsQuickAccess = false,
            supportsTouchPanel = false,
            supportsMultipoint = false,
            supportsPairedDevices = false,
            supportsVoiceGuidance = false
        )

        fun galaxyBuds() = HeadphoneCapabilities(
            supportsSingleBattery = false,
            supportsDualBattery = true,
            supportsCaseBattery = true,
            supportsPowerOff = false,
            supportsAutoPowerOff = false,
            autoPowerOffSubtype = 0,
            supportsCodec = true,
            supportsEqualizer = true,
            supportsNoiseControl = true,
            ncControlSubtype = 0,
            supportsNcAmbButtonCycle = false,
            supportsConnectionPriority = false,
            supportsDsee = false,
            supportsWearingDetection = false,
            supportsAssignableSettings = false,
            supportsVoiceAssistant = false,
            supportsSpeakToChat = false,
            supportsQuickAccess = false,
            supportsTouchPanel = true,
            supportsMultipoint = true,
            supportsPairedDevices = false,
            supportsVoiceGuidance = false
        )

        fun airPodsAap(isOverEar: Boolean = false) = HeadphoneCapabilities(
            supportsSingleBattery = isOverEar,
            supportsDualBattery = !isOverEar,
            supportsCaseBattery = !isOverEar,
            supportsPowerOff = false,
            supportsAutoPowerOff = false,
            autoPowerOffSubtype = 0,
            supportsCodec = true,
            supportsEqualizer = false,
            supportsNoiseControl = true,
            ncControlSubtype = 0,
            supportsNcAmbButtonCycle = false,
            supportsConnectionPriority = false,
            supportsDsee = false,
            supportsWearingDetection = true,
            supportsAssignableSettings = false,
            supportsVoiceAssistant = false,
            supportsSpeakToChat = true,
            supportsQuickAccess = false,
            supportsTouchPanel = false,
            supportsMultipoint = false,
            supportsPairedDevices = false,
            supportsVoiceGuidance = false
        )

        fun genericBluetooth() = HeadphoneCapabilities(
            supportsSingleBattery = true,
            supportsDualBattery = false,
            supportsCaseBattery = false,
            supportsPowerOff = false,
            supportsAutoPowerOff = false,
            autoPowerOffSubtype = 0,
            supportsCodec = true,
            supportsEqualizer = false,
            supportsNoiseControl = false,
            ncControlSubtype = 0,
            supportsNcAmbButtonCycle = false,
            supportsConnectionPriority = false,
            supportsDsee = false,
            supportsWearingDetection = false,
            supportsAssignableSettings = false,
            supportsVoiceAssistant = false,
            supportsSpeakToChat = false,
            supportsQuickAccess = false,
            supportsTouchPanel = false,
            supportsMultipoint = false,
            supportsPairedDevices = false,
            supportsVoiceGuidance = false
        )
    }
}

data class HeadphoneState(
    val modelName: String = "WH-1000XM5",
    val firmwareVersion: String = "",
    val hardwareColorCode: Int? = null,
    val detectedFinish: HeadphoneFinish = HeadphoneFinish.OBSIDIAN_BLACK,
    val bluetoothAddress: String = "",
    val protocolVersion: MdrProtocolVersion = MdrProtocolVersion.V2,
    val hasTable2: Boolean = false,
    val t1Functions: Set<Int> = emptySet(),
    val t2Functions: Set<Int> = emptySet(),

    val battery: BatteryState = BatteryState(),
    val codec: AudioCodec = AudioCodec.UNSETTLED,

    val noiseControl: NoiseControlState = NoiseControlState(),
    val ncAmbButtonCycle: NcAmbButtonCycle = NcAmbButtonCycle.NC_AMBIENT_OFF,

    val equalizer: EqualizerState = EqualizerState(),
    val dseeExtreme: Boolean = false,
    val connectionPriority: ConnectionPriority = ConnectionPriority.SOUND_QUALITY,

    val speakToChat: Boolean = false,
    val speakToChatSensitivity: SpeakToChatSensitivity = SpeakToChatSensitivity.AUTO,
    val speakToChatTimeout: SpeakToChatTimeout = SpeakToChatTimeout.STANDARD_15S,

    val wearingDetection: Boolean = true,
    val autoPowerOff: AutoPowerOff = AutoPowerOff.WHEN_REMOVED,
    val autoPowerOffLastTimerByte: Byte = 0x00,

    val voiceAssistant: VoiceAssistant = VoiceAssistant.DEVICE_DEFAULT,
    val voiceAssistantOptions: List<VoiceAssistant> = listOf(
        VoiceAssistant.DEVICE_DEFAULT,
        VoiceAssistant.GOOGLE_ASSISTANT,
        VoiceAssistant.ALEXA,
        VoiceAssistant.OFF
    ),
    val assignableSettings: List<AssignableSetting> = emptyList(),
    val quickAccessDoubleTap: QuickAccessService = QuickAccessService(0x00),
    val quickAccessTripleTap: QuickAccessService = QuickAccessService(0x00),
    val quickAccessDoubleOptions: List<QuickAccessService> = emptyList(),
    val quickAccessTripleOptions: List<QuickAccessService> = emptyList(),

    val voiceGuidanceEnabled: Boolean = true,
    val voiceGuidanceLanguageCode: Int = 0x01,

    val generalSettings: List<GeneralSetting> = emptyList(),
    val pairedDevices: List<PairedDevice> = emptyList(),
    val pairingMode: Boolean = false,
    val sourceSwitchEnabled: Boolean = true,
    val pendingAlert: HeadsetAlert? = null,
    val customCapabilities: HeadphoneCapabilities? = null
) {
    val touchPanelEnabled: Boolean
        get() = generalSettings.firstOrNull { it.key == "TOUCH_PANEL_SETTING" }?.isOn ?: true

    val multipointEnabled: Boolean
        get() = generalSettings.firstOrNull { it.key == "MULTIPOINT_SETTING" }?.isOn ?: true

    val touchPanelSettingId: Int?
        get() = generalSettings.firstOrNull { it.key == "TOUCH_PANEL_SETTING" }?.id

    val multipointSettingId: Int?
        get() = generalSettings.firstOrNull { it.key == "MULTIPOINT_SETTING" }?.id

    val capabilities: HeadphoneCapabilities
        get() = customCapabilities ?: HeadphoneCapabilities.from(
            protocolVersion = protocolVersion,
            t1Functions = t1Functions,
            t2Functions = t2Functions,
            hasTable2 = hasTable2,
            generalSettings = generalSettings,
            pairedDevices = pairedDevices,
            assignableSettings = assignableSettings
        )

    val deviceProfile: SonyDeviceProfile
        get() = SonyModelCatalog.resolve(modelName, hasDualBattery = battery.isDualBattery)

    val formFactor: HeadphoneFormFactor
        get() = deviceProfile.formFactor
}
