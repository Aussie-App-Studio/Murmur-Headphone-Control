package com.murmur.headphonecontrol.protocol

const val SERVICE_UUID_PREFIX = "0cf12d31-fac3-4553-bd80-d6832e7b"
const val DEFAULT_SERVICE_UUID = "0cf12d31-fac3-4553-bd80-d6832e7b3028"

data class SoundcorePacket(
    val group: Int,
    val command: Int,
    val payload: ByteArray,
    val isInbound: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SoundcorePacket) return false
        return group == other.group &&
            command == other.command &&
            isInbound == other.isInbound &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = group
        result = 31 * result + command
        result = 31 * result + isInbound.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/**
 * Pure-function Anker Soundcore SPP/RFCOMM packet codec and state reducer.
 *
 * Frame layout:
 * `header(5) + group(1) + command(1) + lenLo(1) + lenHi(1) + payload(N) + checksum(1)`
 * where `len = 10 + N` (little-endian 16-bit) and `checksum = sum(bytes[0 until len - 1]) & 0xFF`.
 */
object SoundcoreCodec {
    const val SERVICE_UUID_PREFIX = com.murmur.headphonecontrol.protocol.SERVICE_UUID_PREFIX
    const val DEFAULT_SERVICE_UUID = com.murmur.headphonecontrol.protocol.DEFAULT_SERVICE_UUID

    val OUTBOUND_HEADER = byteArrayOf(0x08, 0xEE.toByte(), 0x00, 0x00, 0x00)
    val INBOUND_HEADER = byteArrayOf(0x09, 0xFF.toByte(), 0x00, 0x00, 0x01)

    const val GROUP_INFO = 0x01
    const val GROUP_EQ = 0x02
    const val GROUP_ANC = 0x06

    const val CMD_GET_STATE = 0x01
    const val CMD_GET_BATTERY = 0x03
    const val CMD_BATTERY_NOTIFY = 0x04

    const val CMD_EQ_STATE = 0x01
    const val CMD_SET_EQ = 0x81

    const val CMD_ANC_STATE = 0x01
    const val CMD_SET_SOUND_MODE = 0x81

    const val MIN_FRAME_SIZE = 10
    const val MAX_FRAME_SIZE = 2048

    // Full state sync (0x01, 0x01) payload offsets for over-ear Soundcore models (Q30/Q45/Space One)
    const val STATE_OFFSET_BATTERY_LEVEL = 0
    const val STATE_OFFSET_BATTERY_CHARGING = 1
    const val STATE_OFFSET_EQ_BANDS = 16
    const val STATE_OFFSET_SOUND_MODE = 37
    const val STATE_PAYLOAD_MIN_OVER_EAR_SIZE = 45

    private const val EQ_BAND_COUNT = 8
    private const val EQ_STEP_COUNT = 13
    private const val EQ_MIN_DB = -6
    private const val EQ_MAX_DB = 6
    private const val EQ_ZERO_WIRE = 120
    private const val EQ_UNITS_PER_DB = 10

    val supportedPresetCodes: List<Int> = listOf(
        EqualizerPreset.OFF,
        EqualizerPreset.BASS_BOOST,
        EqualizerPreset.TREBLE_BOOST,
        EqualizerPreset.VOCAL,
        EqualizerPreset.BRIGHT,
        EqualizerPreset.EXCITED,
        EqualizerPreset.MELLOW,
        EqualizerPreset.RELAXED,
        EqualizerPreset.SPEECH,
        EqualizerPreset.MANUAL
    ).map { it.wireByte.toInt() and 0xFF }

    fun checksum(bytes: ByteArray, length: Int = bytes.size): Byte {
        var sum = 0
        for (i in 0 until length) {
            sum += bytes[i].toInt() and 0xFF
        }
        return (sum and 0xFF).toByte()
    }

    fun encode(packet: SoundcorePacket): ByteArray {
        val header = if (packet.isInbound) INBOUND_HEADER else OUTBOUND_HEADER
        val totalLen = MIN_FRAME_SIZE + packet.payload.size
        val out = ByteArray(totalLen)
        header.copyInto(out, destinationOffset = 0)
        out[5] = (packet.group and 0xFF).toByte()
        out[6] = (packet.command and 0xFF).toByte()
        out[7] = (totalLen and 0xFF).toByte()
        out[8] = ((totalLen ushr 8) and 0xFF).toByte()
        packet.payload.copyInto(out, destinationOffset = 9)
        out[totalLen - 1] = checksum(out, totalLen - 1)
        return out
    }

    fun decode(bytes: ByteArray): SoundcorePacket? {
        if (bytes.size < MIN_FRAME_SIZE) return null
        val isInbound = when {
            matchesHeader(bytes, 0, INBOUND_HEADER) -> true
            matchesHeader(bytes, 0, OUTBOUND_HEADER) -> false
            else -> return null
        }

        val totalLen = (bytes[7].toInt() and 0xFF) or ((bytes[8].toInt() and 0xFF) shl 8)
        if (totalLen < MIN_FRAME_SIZE || bytes.size != totalLen) return null

        val expectedChecksum = checksum(bytes, totalLen - 1)
        if (bytes[totalLen - 1] != expectedChecksum) return null

        val group = bytes[5].toInt() and 0xFF
        val command = bytes[6].toInt() and 0xFF
        val payload = bytes.copyOfRange(9, totalLen - 1)
        return SoundcorePacket(
            group = group,
            command = command,
            payload = payload,
            isInbound = isInbound
        )
    }

    // MARK: - Query & Setter Builders

    fun getState(): ByteArray = encode(
        SoundcorePacket(
            group = GROUP_INFO,
            command = CMD_GET_STATE,
            payload = ByteArray(0)
        )
    )

    fun getBattery(): ByteArray = encode(
        SoundcorePacket(
            group = GROUP_INFO,
            command = CMD_GET_BATTERY,
            payload = ByteArray(0)
        )
    )

    fun setSoundMode(state: NoiseControlState): ByteArray {
        val payload = when (state.mode) {
            NoiseControlMode.NOISE_CANCELLING -> byteArrayOf(0x00, 0x00, 0x00, 0x00)
            NoiseControlMode.AMBIENT_SOUND -> byteArrayOf(0x01, 0x00, 0x01, 0x00)
            NoiseControlMode.OFF -> byteArrayOf(0x02, 0x00, 0x00, 0x00)
        }
        return encode(
            SoundcorePacket(
                group = GROUP_ANC,
                command = CMD_SET_SOUND_MODE,
                payload = payload
            )
        )
    }

    fun setCustomEq(bands: List<Int>): ByteArray {
        val payload = ByteArray(2 + EQ_BAND_COUNT)
        payload[0] = 0xFE.toByte()
        payload[1] = 0xFE.toByte()
        for (i in 0 until EQ_BAND_COUNT) {
            val db = bands.getOrElse(i) { 0 }.coerceIn(EQ_MIN_DB, EQ_MAX_DB)
            payload[2 + i] = (db * EQ_UNITS_PER_DB + EQ_ZERO_WIRE).coerceIn(60, 180).toByte()
        }
        return encode(
            SoundcorePacket(
                group = GROUP_EQ,
                command = CMD_SET_EQ,
                payload = payload
            )
        )
    }

    fun setPresetEq(preset: EqualizerPreset): ByteArray = setCustomEq(presetBands(preset))

    fun presetBands(preset: EqualizerPreset): List<Int> = when (preset) {
        EqualizerPreset.OFF -> listOf(0, 0, 0, 0, 0, 0, 0, 0)
        EqualizerPreset.BRIGHT -> listOf(-1, 0, 0, 1, 2, 3, 4, 4)
        EqualizerPreset.EXCITED -> listOf(3, 2, 0, -1, 0, 2, 3, 4)
        EqualizerPreset.MELLOW -> listOf(2, 1, 0, 0, -1, -1, -2, -2)
        EqualizerPreset.RELAXED -> listOf(1, 1, 0, 0, 0, -1, -1, -2)
        EqualizerPreset.VOCAL -> listOf(-2, -1, 1, 3, 3, 2, 0, -1)
        EqualizerPreset.TREBLE_BOOST -> listOf(-1, -1, 0, 0, 1, 2, 4, 5)
        EqualizerPreset.BASS_BOOST -> listOf(5, 4, 3, 1, 0, 0, 0, 0)
        EqualizerPreset.SPEECH -> listOf(-3, -2, 0, 2, 3, 2, 0, -2)
        EqualizerPreset.MANUAL,
        EqualizerPreset.CUSTOM_1,
        EqualizerPreset.CUSTOM_2 -> listOf(0, 0, 0, 0, 0, 0, 0, 0)
    }

    // MARK: - State Reducer

    fun applyPacket(state: HeadphoneState, packet: SoundcorePacket): HeadphoneState {
        val payload = packet.payload
        return when (packet.group) {
            GROUP_INFO -> when (packet.command) {
                CMD_GET_STATE -> applyFullStateSync(state, payload)
                CMD_GET_BATTERY, CMD_BATTERY_NOTIFY -> applyBatteryUpdate(state, payload)
                else -> state
            }

            GROUP_ANC -> when (packet.command) {
                CMD_ANC_STATE, CMD_SET_SOUND_MODE -> applySoundModeUpdate(state, payload)
                else -> state
            }

            GROUP_EQ -> when (packet.command) {
                CMD_EQ_STATE, CMD_SET_EQ -> applyEqUpdate(state, payload)
                else -> state
            }

            else -> state
        }
    }

    private fun applyFullStateSync(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        var next = state
        if (payload.isNotEmpty()) {
            next = applyBatteryUpdate(next, payload)
        }
        if (payload.size >= STATE_OFFSET_EQ_BANDS + EQ_BAND_COUNT) {
            val bands = parseEqBands(payload, STATE_OFFSET_EQ_BANDS)
            next = next.copy(
                equalizer = updatedEqualizer(next.equalizer, bands)
            )
        }
        if (payload.size >= STATE_OFFSET_SOUND_MODE + 1) {
            val mode = decodeSoundModeByte(payload[STATE_OFFSET_SOUND_MODE])
            if (mode != null) {
                next = next.copy(
                    noiseControl = next.noiseControl.copy(mode = mode)
                )
            }
        }
        return next
    }

    private fun applyBatteryUpdate(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        if (payload.isEmpty()) return state
        val rawLevel = payload[STATE_OFFSET_BATTERY_LEVEL].toInt() and 0xFF
        val level = if (rawLevel in 0..5) rawLevel * 20 else rawLevel.coerceIn(0, 100)
        val chargingStatus = if (payload.size >= 2 && (payload[STATE_OFFSET_BATTERY_CHARGING].toInt() and 0xFF) != 0) {
            ChargingStatus.CHARGING
        } else {
            ChargingStatus.NOT_CHARGING
        }
        return state.copy(
            battery = state.battery.copy(
                level = level,
                chargingStatus = chargingStatus
            )
        )
    }

    private fun applySoundModeUpdate(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        if (payload.isEmpty()) return state
        val mode = decodeSoundModeByte(payload[0]) ?: return state
        return state.copy(
            noiseControl = state.noiseControl.copy(mode = mode)
        )
    }

    private fun applyEqUpdate(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        val bandsOffset = when {
            payload.size >= 2 + EQ_BAND_COUNT -> 2
            payload.size >= EQ_BAND_COUNT -> 0
            else -> return state
        }
        val bands = parseEqBands(payload, bandsOffset)
        return state.copy(
            equalizer = updatedEqualizer(state.equalizer, bands)
        )
    }

    private fun parseEqBands(payload: ByteArray, offset: Int): List<Int> =
        (0 until EQ_BAND_COUNT).map { idx ->
            val raw = payload[offset + idx].toInt() and 0xFF
            ((raw - EQ_ZERO_WIRE) / EQ_UNITS_PER_DB).coerceIn(EQ_MIN_DB, EQ_MAX_DB)
        }

    private fun updatedEqualizer(current: EqualizerState, bands: List<Int>): EqualizerState {
        val currentPreset = current.preset
        val resolvedPreset = when {
            currentPreset != null && presetBands(currentPreset) == bands -> currentPreset
            bands.all { it == 0 } -> EqualizerPreset.OFF
            else -> EqualizerPreset.entries.firstOrNull { preset ->
                !preset.isCustomizable && presetBands(preset) == bands
            } ?: EqualizerPreset.MANUAL
        }
        return current.copy(
            presetCode = resolvedPreset.wireByte.toInt() and 0xFF,
            clearBass = 0,
            bands = bands,
            availablePresetCodes = current.availablePresetCodes.ifEmpty { supportedPresetCodes },
            bandCount = EQ_BAND_COUNT,
            stepCount = EQ_STEP_COUNT,
            hasClearBass = false
        )
    }

    internal fun decodeSoundModeByte(b: Byte): NoiseControlMode? = when (b.toInt() and 0xFF) {
        0x00 -> NoiseControlMode.NOISE_CANCELLING
        0x01 -> NoiseControlMode.AMBIENT_SOUND
        0x02 -> NoiseControlMode.OFF
        else -> null
    }

    internal fun encodeSoundModeByte(mode: NoiseControlMode): Byte = when (mode) {
        NoiseControlMode.NOISE_CANCELLING -> 0x00
        NoiseControlMode.AMBIENT_SOUND -> 0x01
        NoiseControlMode.OFF -> 0x02
    }

    internal fun matchesHeader(bytes: ByteArray, offset: Int, header: ByteArray): Boolean {
        if (offset + header.size > bytes.size) return false
        for (i in header.indices) {
            if (bytes[offset + i] != header[i]) return false
        }
        return true
    }

    internal fun matchesHeader(bytes: List<Byte>, offset: Int, header: ByteArray): Boolean {
        if (offset + header.size > bytes.size) return false
        for (i in header.indices) {
            if (bytes[offset + i] != header[i]) return false
        }
        return true
    }
}

/**
 * Incremental stream decoder for Soundcore RFCOMM packets.
 * Syncs on `09 FF 00 00 01` (inbound) or `08 EE 00 00 00` (outbound),
 * validates declared little-endian length and checksum, and emits valid [SoundcorePacket]s.
 */
class SoundcoreStreamDecoder {
    private val lock = Any()
    private val buffer = ArrayList<Byte>(512)

    fun feed(chunk: ByteArray, length: Int = chunk.size): List<SoundcorePacket> = synchronized(lock) {
        for (i in 0 until length) {
            buffer.add(chunk[i])
        }
        val packets = mutableListOf<SoundcorePacket>()

        while (true) {
            val headerIndex = findNextHeaderIndex()
            if (headerIndex < 0) {
                val keepCount = minOf(buffer.size, HEADER_SIZE - 1)
                val dropCount = buffer.size - keepCount
                if (dropCount > 0) {
                    buffer.subList(0, dropCount).clear()
                }
                break
            }

            if (headerIndex > 0) {
                buffer.subList(0, headerIndex).clear()
            }

            if (buffer.size < SoundcoreCodec.MIN_FRAME_SIZE) {
                break
            }

            val totalLen = (buffer[7].toInt() and 0xFF) or ((buffer[8].toInt() and 0xFF) shl 8)
            if (totalLen < SoundcoreCodec.MIN_FRAME_SIZE || totalLen > SoundcoreCodec.MAX_FRAME_SIZE) {
                buffer.removeAt(0)
                continue
            }

            if (buffer.size < totalLen) {
                break
            }

            val candidate = ByteArray(totalLen) { idx -> buffer[idx] }
            val packet = SoundcoreCodec.decode(candidate)
            if (packet != null) {
                packets.add(packet)
                buffer.subList(0, totalLen).clear()
            } else {
                buffer.removeAt(0)
            }
        }
        packets
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
        }
    }

    private fun findNextHeaderIndex(): Int {
        val limit = buffer.size - HEADER_SIZE
        if (limit < 0) return -1
        for (i in 0..limit) {
            if (SoundcoreCodec.matchesHeader(buffer, i, SoundcoreCodec.INBOUND_HEADER) ||
                SoundcoreCodec.matchesHeader(buffer, i, SoundcoreCodec.OUTBOUND_HEADER)
            ) {
                return i
            }
        }
        return -1
    }

    companion object {
        private const val HEADER_SIZE = 5
    }
}
