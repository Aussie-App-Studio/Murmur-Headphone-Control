package com.murmur.headphonecontrol.protocol

/**
 * Decoded Samsung Galaxy Buds RFCOMM frame.
 */
data class GalaxyBudsFrame(
    val msgId: Int,
    val payload: ByteArray,
    val isResponse: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GalaxyBudsFrame) return false
        return msgId == other.msgId &&
            isResponse == other.isResponse &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = msgId
        result = 31 * result + isResponse.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/**
 * Pure-function Samsung Galaxy Buds RFCOMM frame codec, CRC-16/XMODEM,
 * command builders, and state reducer.
 *
 * Frame layout: `[0xFD, lenLo, lenHi, msgId, ...payload, crcLo, crcHi, 0xDD]`
 * where `len = 1 (msgId) + payload.size + 2 (crc)` in bits 0..9 (mask `0x3FF`)
 * and bit 12 (`0x1000`) marks inbound/response frames.
 */
object GalaxyBudsCodec {
    const val SERVICE_UUID_GALAXY_BUDS = "2E73A4AD-332D-41FC-90E2-16BEF06523F2"
    const val SERVICE_UUID_SPP = "00001101-0000-1000-8000-00805F9B34FB"

    const val SOM: Byte = 0xFD.toByte()
    const val EOM: Byte = 0xDD.toByte()

    const val MSG_STATUS_UPDATED = 0x60
    const val MSG_EXTENDED_STATUS_UPDATED = 0x61
    const val MSG_SET_NOISE_CONTROLS = 0x79
    const val MSG_EQUALIZER = 0x86
    const val MSG_LOCK_TOUCHPAD = 0x90
    const val MSG_SET_SEAMLESS_CONNECTION = 0xAF

    private const val LENGTH_MASK = 0x3FF
    private const val RESPONSE_FLAG = 0x1000
    private const val MIN_INNER_LENGTH = 3 // msgId (1) + crc16 (2)
    private const val MIN_FRAME_SIZE = 7   // SOM (1) + len (2) + msgId (1) + crc16 (2) + EOM (1)

    internal val SUPPORTED_EQ_PRESET_CODES: List<Int> = listOf(
        EqualizerPreset.OFF,
        EqualizerPreset.BASS_BOOST,
        EqualizerPreset.MELLOW,
        EqualizerPreset.VOCAL,
        EqualizerPreset.BRIGHT,
        EqualizerPreset.TREBLE_BOOST
    ).map { it.wireByte.toInt() and 0xFF }

    /**
     * Computes CRC-16/XMODEM (polynomial `0x1021`, initial value `0x0000`, unreflected).
     */
    fun crc16Xmodem(
        bytes: ByteArray,
        offset: Int = 0,
        length: Int = bytes.size - offset
    ): Int {
        require(offset >= 0 && length >= 0 && offset + length <= bytes.size) {
            "Invalid CRC slice: offset=$offset, length=$length, size=${bytes.size}"
        }
        var crc = 0x0000
        val end = offset + length
        for (i in offset until end) {
            crc = crc xor ((bytes[i].toInt() and 0xFF) shl 8)
            for (bit in 0 until 8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc and 0xFFFF
    }

    fun encode(frame: GalaxyBudsFrame): ByteArray {
        val innerLen = 1 + frame.payload.size + 2
        require(innerLen in MIN_INNER_LENGTH..LENGTH_MASK) {
            "Payload too large for 10-bit Galaxy Buds frame length ($innerLen)"
        }
        val lengthField = (innerLen and LENGTH_MASK) or if (frame.isResponse) RESPONSE_FLAG else 0
        val out = ByteArray(4 + innerLen)
        out[0] = SOM
        out[1] = (lengthField and 0xFF).toByte()
        out[2] = ((lengthField ushr 8) and 0xFF).toByte()
        out[3] = (frame.msgId and 0xFF).toByte()
        frame.payload.copyInto(out, destinationOffset = 4)

        val crc = crc16Xmodem(out, offset = 3, length = 1 + frame.payload.size)
        val crcOffset = 4 + frame.payload.size
        out[crcOffset] = (crc and 0xFF).toByte()
        out[crcOffset + 1] = ((crc ushr 8) and 0xFF).toByte()
        out[crcOffset + 2] = EOM
        return out
    }

    fun decode(frameBytes: ByteArray): GalaxyBudsFrame? {
        if (frameBytes.size < MIN_FRAME_SIZE) return null
        if (frameBytes[0] != SOM) return null

        val rawLen = (frameBytes[1].toInt() and 0xFF) or ((frameBytes[2].toInt() and 0xFF) shl 8)
        val length = rawLen and LENGTH_MASK
        val isResponse = (rawLen and RESPONSE_FLAG) != 0

        if (length < MIN_INNER_LENGTH || frameBytes.size != 4 + length) return null
        if (frameBytes[3 + length] != EOM) return null

        val crcOffset = 1 + length
        val actualCrc = (frameBytes[crcOffset].toInt() and 0xFF) or
            ((frameBytes[crcOffset + 1].toInt() and 0xFF) shl 8)
        val expectedCrc = crc16Xmodem(frameBytes, offset = 3, length = length - 2)
        if (actualCrc != expectedCrc) return null

        val msgId = frameBytes[3].toInt() and 0xFF
        val payload = frameBytes.copyOfRange(4, crcOffset)
        return GalaxyBudsFrame(msgId = msgId, payload = payload, isResponse = isResponse)
    }

    // MARK: - Command Frame Builders

    fun setNoiseControl(state: NoiseControlState): ByteArray {
        val modeByte: Byte = when (state.mode) {
            NoiseControlMode.OFF -> 0x00
            NoiseControlMode.NOISE_CANCELLING -> 0x01
            NoiseControlMode.AMBIENT_SOUND -> 0x02
        }
        return encode(GalaxyBudsFrame(MSG_SET_NOISE_CONTROLS, byteArrayOf(modeByte)))
    }

    fun setEqualizer(preset: EqualizerPreset): ByteArray {
        val eqByte: Byte = equalizerPresetToIndex(preset).toByte()
        return encode(GalaxyBudsFrame(MSG_EQUALIZER, byteArrayOf(eqByte)))
    }

    fun setTouchpadLock(locked: Boolean): ByteArray =
        encode(GalaxyBudsFrame(MSG_LOCK_TOUCHPAD, byteArrayOf(if (locked) 0x01 else 0x00)))

    fun setSeamlessConnection(enabled: Boolean): ByteArray =
        encode(GalaxyBudsFrame(MSG_SET_SEAMLESS_CONNECTION, byteArrayOf(if (enabled) 0x01 else 0x00)))

    // MARK: - State Reducer

    fun applyFrame(state: HeadphoneState, frame: GalaxyBudsFrame): HeadphoneState = when (frame.msgId) {
        MSG_STATUS_UPDATED -> applyStatusUpdated(state, frame.payload)
        MSG_EXTENDED_STATUS_UPDATED -> applyExtendedStatusUpdated(state, frame.payload)
        else -> state
    }

    internal fun equalizerPresetToIndex(preset: EqualizerPreset): Int = when (preset) {
        EqualizerPreset.OFF -> 0x00
        EqualizerPreset.BASS_BOOST -> 0x01
        EqualizerPreset.MELLOW, EqualizerPreset.RELAXED -> 0x02
        EqualizerPreset.VOCAL, EqualizerPreset.EXCITED -> 0x03
        EqualizerPreset.BRIGHT -> 0x04
        EqualizerPreset.TREBLE_BOOST -> 0x05
        else -> 0x00
    }

    internal fun indexToEqualizerPreset(index: Int): EqualizerPreset = when (index and 0xFF) {
        0x01 -> EqualizerPreset.BASS_BOOST
        0x02 -> EqualizerPreset.MELLOW
        0x03 -> EqualizerPreset.VOCAL
        0x04 -> EqualizerPreset.BRIGHT
        0x05 -> EqualizerPreset.TREBLE_BOOST
        else -> EqualizerPreset.OFF
    }

    internal fun upsertGeneralSetting(
        settings: List<GeneralSetting>,
        id: Int,
        key: String,
        isOn: Boolean
    ): List<GeneralSetting> {
        val updated = settings.toMutableList()
        val existingIdx = updated.indexOfFirst { it.key == key }
        val entry = GeneralSetting(id = id, key = key, isOn = isOn)
        if (existingIdx >= 0) {
            updated[existingIdx] = entry
        } else {
            updated.add(entry)
        }
        return updated
    }

    private fun applyStatusUpdated(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        if (payload.size < 2) return state
        val left = parseBatteryUnit(payload[1])
        val right = if (payload.size > 2) parseBatteryUnit(payload[2]) else state.battery.right
        val caseUnit = if (payload.size > 7) parseBatteryUnit(payload[7]) else state.battery.caseBattery

        val updatedBattery = state.battery.copy(
            level = null,
            left = left,
            right = right,
            caseBattery = caseUnit
        )
        return state.copy(
            battery = updatedBattery.copy(level = updatedBattery.effectiveLevel)
        )
    }

    private fun applyExtendedStatusUpdated(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        val left = if (payload.size > 2) parseBatteryUnit(payload[2]) else state.battery.left
        val right = if (payload.size > 3) parseBatteryUnit(payload[3]) else state.battery.right
        val caseUnit = if (payload.size > 7) parseBatteryUnit(payload[7]) else state.battery.caseBattery

        val updatedBattery = state.battery.copy(
            level = null,
            left = left,
            right = right,
            caseBattery = caseUnit
        ).let { it.copy(level = it.effectiveLevel) }

        val eqState = if (payload.size > 8) {
            val preset = indexToEqualizerPreset(payload[8].toInt() and 0xFF)
            state.equalizer.copy(
                presetCode = preset.wireByte.toInt() and 0xFF,
                availablePresetCodes = SUPPORTED_EQ_PRESET_CODES
            )
        } else {
            state.equalizer
        }

        val ambientLevel = if (payload.size > 9) {
            val raw = payload[9].toInt() and 0xFF
            if (raw > 0) raw.coerceIn(1, 20) else state.noiseControl.ambientLevel
        } else {
            state.noiseControl.ambientLevel
        }

        val ncByte = payload.getOrNull(10)?.let { (it.toInt() and 0xFF).takeIf { m -> m in 0..2 } }
            ?: payload.getOrNull(11)?.let { (it.toInt() and 0xFF).takeIf { m -> m in 0..2 } }
        val ncMode = when (ncByte) {
            0x00 -> NoiseControlMode.OFF
            0x01 -> NoiseControlMode.NOISE_CANCELLING
            0x02 -> NoiseControlMode.AMBIENT_SOUND
            else -> state.noiseControl.mode
        }

        var settings = state.generalSettings
        if (payload.size > 11) {
            val locked = (payload[11].toInt() and 0xFF) != 0
            settings = upsertGeneralSetting(settings, id = 0xD1, key = "TOUCH_PANEL_SETTING", isOn = !locked)
        }
        if (payload.size > 12) {
            val seamlessEnabled = (payload[12].toInt() and 0xFF) != 0
            settings = upsertGeneralSetting(settings, id = 0xD2, key = "MULTIPOINT_SETTING", isOn = seamlessEnabled)
        }

        return state.copy(
            battery = updatedBattery,
            noiseControl = state.noiseControl.copy(mode = ncMode, ambientLevel = ambientLevel),
            equalizer = eqState,
            generalSettings = settings
        )
    }

    private fun parseBatteryUnit(rawByte: Byte): BatteryUnit? {
        val value = rawByte.toInt() and 0xFF
        return if (value in 0..100) BatteryUnit(level = value) else null
    }
}

/**
 * Incremental stream parser that syncs on `0xFD`, reads the 2-byte little-endian
 * frame header (`length = rawLen and 0x3FF`), verifies `0xDD` at `3 + length` and
 * CRC-16/XMODEM, and emits complete [GalaxyBudsFrame]s from arbitrary RFCOMM chunks.
 */
class GalaxyBudsStreamDecoder {
    private val lock = Any()
    private val buffer = ArrayList<Byte>(512)

    fun feed(chunk: ByteArray, length: Int = chunk.size): List<GalaxyBudsFrame> = synchronized(lock) {
        for (i in 0 until length) {
            buffer.add(chunk[i])
        }
        val frames = mutableListOf<GalaxyBudsFrame>()

        while (true) {
            val startIdx = buffer.indexOf(GalaxyBudsCodec.SOM)
            if (startIdx < 0) {
                buffer.clear()
                break
            }
            if (startIdx > 0) {
                buffer.subList(0, startIdx).clear()
            }

            if (buffer.size < 3) break

            val rawLen = (buffer[1].toInt() and 0xFF) or ((buffer[2].toInt() and 0xFF) shl 8)
            val frameLen = rawLen and 0x3FF
            if (frameLen < 3) {
                // Corrupt header or false SOM sync byte; skip and resync
                buffer.removeAt(0)
                continue
            }

            val totalSize = 4 + frameLen
            if (buffer.size < totalSize) break

            if (buffer[3 + frameLen] != GalaxyBudsCodec.EOM) {
                // EOM mismatch; skip false SOM and resync
                buffer.removeAt(0)
                continue
            }

            val candidate = ByteArray(totalSize) { idx -> buffer[idx] }
            val decoded = GalaxyBudsCodec.decode(candidate)
            if (decoded != null) {
                frames.add(decoded)
                buffer.subList(0, totalSize).clear()
            } else {
                // CRC failure; advance past false SOM and resync
                buffer.removeAt(0)
            }
        }
        frames
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
        }
    }
}
