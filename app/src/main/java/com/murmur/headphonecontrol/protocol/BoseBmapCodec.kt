package com.murmur.headphonecontrol.protocol

/** Classic Bluetooth SPP RFCOMM Service UUID used by Bose BMAP headphones. */
const val SERVICE_UUID_SPP = "00001101-0000-1000-8000-00805F9B34FB"

/**
 * Decoded Bose BMAP (Bose Mobile Application Protocol) frame:
 * `[block, func, op, payloadLength, ...payload]`.
 */
data class BoseBmapFrame(
    val block: Int,
    val func: Int,
    val op: Int,
    val payload: ByteArray = ByteArray(0)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BoseBmapFrame) return false
        return block == other.block &&
            func == other.func &&
            op == other.op &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = block
        result = 31 * result + func
        result = 31 * result + op
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/**
 * Pure-function codec for the Bose BMAP RFCOMM protocol.
 */
object BoseBmapCodec {
    const val SERVICE_UUID_SPP = com.murmur.headphonecontrol.protocol.SERVICE_UUID_SPP

    // BMAP Operators
    const val OP_SET = 0x00
    const val OP_GET = 0x01
    const val OP_SETGET = 0x02
    const val OP_STATUS = 0x03
    const val OP_ERROR = 0x04
    const val OP_START = 0x05
    const val OP_RESULT = 0x06

    // BMAP Blocks & Functions
    const val BLOCK_PRODUCT_INFO = 0x00
    const val FUNC_FIRMWARE_VERSION = 0x05

    const val BLOCK_SETTINGS = 0x01
    const val FUNC_DEVICE_NAME = 0x02
    const val FUNC_VOICE_PROMPTS = 0x03
    const val FUNC_AUTO_OFF = 0x04
    const val FUNC_NOISE_CONTROL = 0x06

    const val BLOCK_STATUS = 0x02
    const val FUNC_BATTERY = 0x02

    const val BLOCK_DEVICE_MANAGEMENT = 0x04
    const val FUNC_PAIRED_DEVICES = 0x04

    fun encode(frame: BoseBmapFrame): ByteArray {
        require(frame.payload.size <= 0xFF) {
            "BMAP payload exceeds 255 bytes: ${frame.payload.size}"
        }
        val out = ByteArray(4 + frame.payload.size)
        out[0] = (frame.block and 0xFF).toByte()
        out[1] = (frame.func and 0xFF).toByte()
        out[2] = (frame.op and 0xFF).toByte()
        out[3] = (frame.payload.size and 0xFF).toByte()
        frame.payload.copyInto(out, destinationOffset = 4)
        return out
    }

    // Query builders (OP_GET, empty payload)

    fun getFirmwareVersion(): ByteArray =
        encode(BoseBmapFrame(BLOCK_PRODUCT_INFO, FUNC_FIRMWARE_VERSION, OP_GET, ByteArray(0)))

    fun getDeviceName(): ByteArray =
        encode(BoseBmapFrame(BLOCK_SETTINGS, FUNC_DEVICE_NAME, OP_GET, ByteArray(0)))

    fun getVoicePrompts(): ByteArray =
        encode(BoseBmapFrame(BLOCK_SETTINGS, FUNC_VOICE_PROMPTS, OP_GET, ByteArray(0)))

    fun getAutoOff(): ByteArray =
        encode(BoseBmapFrame(BLOCK_SETTINGS, FUNC_AUTO_OFF, OP_GET, ByteArray(0)))

    fun getNoiseControl(): ByteArray =
        encode(BoseBmapFrame(BLOCK_SETTINGS, FUNC_NOISE_CONTROL, OP_GET, ByteArray(0)))

    fun getBattery(): ByteArray =
        encode(BoseBmapFrame(BLOCK_STATUS, FUNC_BATTERY, OP_GET, ByteArray(0)))

    fun getPairedDevices(): ByteArray =
        encode(BoseBmapFrame(BLOCK_DEVICE_MANAGEMENT, FUNC_PAIRED_DEVICES, OP_GET, ByteArray(0)))

    // Setter builders (OP_SETGET, no cloud auth)

    fun setNoiseControl(state: NoiseControlState): ByteArray {
        val levelByte: Byte = when (state.mode) {
            NoiseControlMode.OFF -> 0x00
            NoiseControlMode.NOISE_CANCELLING -> 0x01
            NoiseControlMode.AMBIENT_SOUND -> 0x03
        }
        return encode(
            BoseBmapFrame(
                block = BLOCK_SETTINGS,
                func = FUNC_NOISE_CONTROL,
                op = OP_SETGET,
                payload = byteArrayOf(levelByte)
            )
        )
    }

    fun setAutoOff(mode: AutoPowerOff): ByteArray {
        val minutesByte: Byte = when (mode) {
            AutoPowerOff.NEVER -> 0x00
            AutoPowerOff.AFTER_5_MIN -> 5
            AutoPowerOff.AFTER_15_MIN -> 15
            AutoPowerOff.AFTER_30_MIN -> 30
            AutoPowerOff.AFTER_1_HOUR -> 60
            AutoPowerOff.AFTER_3_HOURS -> 180.toByte()
            else -> 20
        }
        return encode(
            BoseBmapFrame(
                block = BLOCK_SETTINGS,
                func = FUNC_AUTO_OFF,
                op = OP_SETGET,
                payload = byteArrayOf(minutesByte)
            )
        )
    }

    fun setVoicePrompts(enabled: Boolean): ByteArray {
        val flag: Byte = if (enabled) 0x01 else 0x00
        return encode(
            BoseBmapFrame(
                block = BLOCK_SETTINGS,
                func = FUNC_VOICE_PROMPTS,
                op = OP_SETGET,
                payload = byteArrayOf(flag)
            )
        )
    }

    // State reduction

    fun applyFrame(state: HeadphoneState, frame: BoseBmapFrame): HeadphoneState {
        if (frame.op != OP_STATUS && frame.op != OP_RESULT) return state

        return when (frame.block to frame.func) {
            BLOCK_PRODUCT_INFO to FUNC_FIRMWARE_VERSION -> {
                val fw = frame.payload.toString(Charsets.UTF_8).trimEnd('\u0000').trim()
                if (fw.isNotBlank()) state.copy(firmwareVersion = fw) else state
            }

            BLOCK_SETTINGS to FUNC_DEVICE_NAME -> {
                val name = frame.payload.toString(Charsets.UTF_8).trimEnd('\u0000').trim('\u0000').trim()
                if (name.isNotBlank()) state.copy(modelName = name) else state
            }

            BLOCK_SETTINGS to FUNC_VOICE_PROMPTS -> {
                val raw = frame.payload.firstOrNull() ?: return state
                state.copy(voiceGuidanceEnabled = (raw.toInt() and 0xFF) != 0)
            }

            BLOCK_SETTINGS to FUNC_AUTO_OFF -> {
                val raw = frame.payload.firstOrNull() ?: return state
                val minutes = raw.toInt() and 0xFF
                val mapped = when (minutes) {
                    0 -> AutoPowerOff.NEVER
                    5 -> AutoPowerOff.AFTER_5_MIN
                    15 -> AutoPowerOff.AFTER_15_MIN
                    30 -> AutoPowerOff.AFTER_30_MIN
                    60 -> AutoPowerOff.AFTER_1_HOUR
                    180 -> AutoPowerOff.AFTER_3_HOURS
                    else -> AutoPowerOff.AFTER_30_MIN
                }
                state.copy(autoPowerOff = mapped)
            }

            BLOCK_SETTINGS to FUNC_NOISE_CONTROL -> {
                val raw = frame.payload.firstOrNull() ?: return state
                val mode = when (raw.toInt() and 0xFF) {
                    0x00 -> NoiseControlMode.OFF
                    0x01 -> NoiseControlMode.NOISE_CANCELLING
                    0x03 -> NoiseControlMode.AMBIENT_SOUND
                    else -> return state
                }
                state.copy(noiseControl = state.noiseControl.copy(mode = mode))
            }

            BLOCK_STATUS to FUNC_BATTERY -> {
                val raw = frame.payload.firstOrNull() ?: return state
                val level = (raw.toInt() and 0xFF).coerceIn(0, 100)
                state.copy(battery = state.battery.copy(level = level))
            }

            BLOCK_DEVICE_MANAGEMENT to FUNC_PAIRED_DEVICES -> {
                val devices = parsePairedDevices(frame.payload) ?: return state
                state.copy(pairedDevices = devices)
            }

            else -> state
        }
    }

    private fun parsePairedDevices(payload: ByteArray): List<PairedDevice>? {
        if (payload.isEmpty()) return emptyList()
        if (payload.size == 1 && (payload[0].toInt() and 0xFF) == 0) return emptyList()

        // Bose BMAP ListDevices commonly prepends a 1-byte connected count before N x 6-byte MACs.
        val (offset, connectedCount) = when {
            payload.size >= 7 && (payload.size - 1) % 6 == 0 -> 1 to (payload[0].toInt() and 0xFF)
            payload.size >= 6 && payload.size % 6 == 0 -> 0 to 0
            else -> return null
        }

        val count = (payload.size - offset) / 6
        val devices = ArrayList<PairedDevice>(count)
        for (i in 0 until count) {
            val base = offset + i * 6
            val mac = formatMac(payload, base)
            devices.add(
                PairedDevice(
                    address = mac,
                    name = mac,
                    isConnected = i < connectedCount,
                    isPlaying = false,
                    classOfDevice = 0
                )
            )
        }
        return devices
    }

    private fun formatMac(bytes: ByteArray, offset: Int): String = buildString(17) {
        for (i in 0 until 6) {
            if (i > 0) append(':')
            val v = bytes[offset + i].toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }

    private const val HEX_CHARS = "0123456789ABCDEF"
}

/**
 * Incremental stream decoder buffering `[block, func, op, len, ...payload]` BMAP frames
 * across arbitrary RFCOMM read chunks.
 */
class BoseBmapStreamDecoder {
    private val lock = Any()
    private val buffer = ArrayList<Byte>(256)

    fun feed(chunk: ByteArray, length: Int = chunk.size): List<BoseBmapFrame> = synchronized(lock) {
        val safeLen = length.coerceIn(0, chunk.size)
        for (i in 0 until safeLen) {
            buffer.add(chunk[i])
        }

        val frames = mutableListOf<BoseBmapFrame>()
        while (buffer.size >= 4) {
            val payloadLen = buffer[3].toInt() and 0xFF
            val totalLen = 4 + payloadLen
            if (buffer.size < totalLen) break

            val block = buffer[0].toInt() and 0xFF
            val func = buffer[1].toInt() and 0xFF
            val op = buffer[2].toInt() and 0xFF
            val payload = ByteArray(payloadLen) { idx -> buffer[4 + idx] }
            buffer.subList(0, totalLen).clear()

            frames.add(BoseBmapFrame(block = block, func = func, op = op, payload = payload))
        }
        frames
    }

    fun clear() {
        synchronized(lock) {
            buffer.clear()
        }
    }
}
