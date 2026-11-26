package com.murmur.headphonecontrol.protocol

/**
 * Pure-function Apple Accessory Protocol (AAP) over Classic Bluetooth L2CAP (PSM `0x1001`)
 * packet builders and state reducer for AirPods / AirPods Pro / AirPods Max.
 */
object AirPodsAapCodec {
    const val L2CAP_PSM_AAP = 0x1001
    const val SERVICE_UUID_AAP = "74EC2172-0BAD-4D01-8F77-997B2BE0722A"

    internal const val OPCODE_BATTERY = 0x0004
    internal const val OPCODE_EAR_DETECTION = 0x0006
    internal const val OPCODE_SETTINGS = 0x0009
    internal const val OPCODE_ENABLE_NOTIFICATIONS = 0x000F
    internal const val OPCODE_EXTENDED_FEATURES = 0x004D

    internal const val COMPONENT_SINGLE = 0x01
    internal const val COMPONENT_RIGHT = 0x02
    internal const val COMPONENT_LEFT = 0x04
    internal const val COMPONENT_CASE = 0x08

    internal const val SETTING_IN_EAR_DETECTION = 0x0A
    internal const val SETTING_LISTENING_MODE = 0x0D
    internal const val SETTING_CONVERSATIONAL_AWARENESS = 0x28

    // MARK: - Packet Builders

    fun handshakePacket(): ByteArray = byteArrayOf(
        0x00, 0x00, 0x04, 0x00,
        0x01, 0x00, 0x02, 0x00,
        0x00, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00
    )

    fun enableNotificationsPacket(): ByteArray = byteArrayOf(
        0x04, 0x00, 0x04, 0x00,
        0x0F, 0x00,
        0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()
    )

    fun enableExtendedFeaturesPacket(): ByteArray = byteArrayOf(
        0x04, 0x00, 0x04, 0x00,
        0x4D, 0x00,
        0xFF.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
    )

    fun setListeningMode(mode: NoiseControlMode): ByteArray {
        val modeByte = when (mode) {
            NoiseControlMode.OFF -> 0x01
            NoiseControlMode.NOISE_CANCELLING -> 0x02
            NoiseControlMode.AMBIENT_SOUND -> 0x03
        }
        return settingPacket(SETTING_LISTENING_MODE, modeByte)
    }

    fun setConversationalAwareness(enabled: Boolean): ByteArray =
        settingPacket(SETTING_CONVERSATIONAL_AWARENESS, if (enabled) 0x01 else 0x02)

    fun setInEarDetection(enabled: Boolean): ByteArray =
        settingPacket(SETTING_IN_EAR_DETECTION, if (enabled) 0x01 else 0x02)

    internal fun settingPacket(settingId: Int, valueByte: Int): ByteArray = byteArrayOf(
        0x04, 0x00, 0x04, 0x00,
        0x09, 0x00,
        (settingId and 0xFF).toByte(),
        (valueByte and 0xFF).toByte(),
        0x00, 0x00, 0x00
    )

    internal fun readOpcode(packet: ByteArray): Int =
        (packet[4].toInt() and 0xFF) or ((packet[5].toInt() and 0xFF) shl 8)

    // MARK: - State Reducer

    fun applyPacket(state: HeadphoneState, packet: ByteArray): HeadphoneState {
        if (packet.size < 6) return state
        if (packet[0] != 0x04.toByte() || packet[2] != 0x04.toByte()) return state

        return when (readOpcode(packet)) {
            OPCODE_BATTERY -> applyBatteryPacket(state, packet)
            OPCODE_SETTINGS -> applySettingsPacket(state, packet)
            OPCODE_EAR_DETECTION -> state
            else -> state
        }
    }

    private fun applyBatteryPacket(state: HeadphoneState, packet: ByteArray): HeadphoneState {
        if (packet.size < 7) return state
        val count = packet[6].toInt() and 0xFF

        var singleLevel = state.battery.level
        var singleChargingStatus = state.battery.chargingStatus
        var left = state.battery.left
        var right = state.battery.right
        var caseBattery = state.battery.caseBattery

        for (i in 0 until count) {
            val off = 7 + i * 5
            if (off + 4 >= packet.size) break

            val compType = packet[off].toInt() and 0xFF
            val lvl = packet[off + 2].toInt() and 0xFF
            val statusByte = packet[off + 3].toInt() and 0xFF

            val chg = when (statusByte) {
                0x01 -> ChargingStatus.CHARGING
                else -> ChargingStatus.NOT_CHARGING
            }
            val unit = if (statusByte != 0x04 && lvl in 0..100) {
                BatteryUnit(level = lvl, chargingStatus = chg)
            } else {
                null
            }

            when (compType) {
                COMPONENT_SINGLE -> {
                    singleLevel = unit?.level
                    singleChargingStatus = unit?.chargingStatus ?: ChargingStatus.NOT_CHARGING
                }
                COMPONENT_RIGHT -> right = unit
                COMPONENT_LEFT -> left = unit
                COMPONENT_CASE -> caseBattery = unit
            }
        }

        val combined = BatteryState(
            level = singleLevel,
            chargingStatus = singleChargingStatus,
            left = left,
            right = right,
            caseBattery = caseBattery
        )
        val normalized = if (combined.isDualBattery) {
            combined.copy(level = combined.effectiveLevel)
        } else {
            combined
        }
        return state.copy(battery = normalized)
    }

    private fun applySettingsPacket(state: HeadphoneState, packet: ByteArray): HeadphoneState {
        if (packet.size < 8) return state
        val settingId = packet[6].toInt() and 0xFF
        val valByte = packet[7].toInt() and 0xFF

        return when (settingId) {
            SETTING_LISTENING_MODE -> {
                val mode = when (valByte) {
                    0x01 -> NoiseControlMode.OFF
                    0x02 -> NoiseControlMode.NOISE_CANCELLING
                    0x03 -> NoiseControlMode.AMBIENT_SOUND
                    0x04 -> NoiseControlMode.NOISE_CANCELLING // Adaptive
                    else -> state.noiseControl.mode
                }
                state.copy(noiseControl = state.noiseControl.copy(mode = mode))
            }
            SETTING_CONVERSATIONAL_AWARENESS -> state.copy(speakToChat = (valByte == 0x01))
            SETTING_IN_EAR_DETECTION -> state.copy(wearingDetection = (valByte == 0x01))
            else -> state
        }
    }
}
