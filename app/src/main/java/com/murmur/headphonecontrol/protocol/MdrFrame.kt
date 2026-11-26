/*
 * Sony MDR V2 Frame Codec & Protocol Firewall.
 *
 * Framing and alternating-bit ARQ semantics adapted from Sony Device Center
 * (MIT License, Copyright (c) 2020 Nir Harel, Mor Gal, Sem Visscher, jimzrt,
 * guilhermealbm, and other contributors) into pure Kotlin.
 */
package com.murmur.headphonecontrol.protocol

enum class MdrDataType(val wireByte: Byte) {
    ACK(0x01),
    DATA_MDR(0x0C),
    DATA_MDR_NO2(0x0E);

    companion object {
        fun fromByte(value: Byte): MdrDataType? = entries.firstOrNull { it.wireByte == value }
    }
}

data class MdrFrame(
    val type: MdrDataType,
    val sequence: Int,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MdrFrame) return false
        return type == other.type && sequence == other.sequence && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = type.hashCode()
        result = 31 * result + sequence
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

class MdrProtocolException(message: String) : Exception(message)

/**
 * Hard-blocks any firmware update, log upload, or factory-reset opcodes at the
 * framing layer so they can never be transmitted to the headphones.
 */
object ProtocolFirewall {
    private val blockedT1Opcodes = setOf(
        // Firmware update family (UPDT_*)
        0x30, 0x31, 0x32, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38, 0x39,
        // Log / telemetry commands
        0xC4
    )

    fun verifyAllowed(type: MdrDataType, payload: ByteArray) {
        if (type == MdrDataType.ACK) return
        if (payload.isEmpty()) throw MdrProtocolException("Blocked empty MDR payload")

        val opcode = payload[0].toInt() and 0xFF
        if (type == MdrDataType.DATA_MDR) {
            if (opcode in blockedT1Opcodes) {
                throw MdrProtocolException("ProtocolFirewall blocked prohibited T1 opcode 0x${opcode.toString(16)}")
            }
            // Block SYSTEM_SET_PARAM 0xF8 subtype 0x09 (settings/factory reset)
            if (opcode == 0xF8 && payload.size >= 2 && (payload[1].toInt() and 0xFF) == 0x09) {
                throw MdrProtocolException("ProtocolFirewall blocked factory/settings reset command")
            }
        }
    }
}

object MdrFrameCodec {
    const val START_MARKER: Byte = 0x3E
    const val END_MARKER: Byte = 0x3C
    const val ESCAPE_MARKER: Byte = 0x3D
    const val MAX_FRAME_SIZE: Int = 2048
    private const val MIN_BODY_SIZE: Int = 7 // type(1) + seq(1) + len(4) + checksum(1)

    fun escape(data: ByteArray): ByteArray {
        val out = ArrayList<Byte>(data.size + 4)
        for (b in data) {
            when (b) {
                END_MARKER -> {
                    out.add(ESCAPE_MARKER)
                    out.add(0x2C)
                }
                ESCAPE_MARKER -> {
                    out.add(ESCAPE_MARKER)
                    out.add(0x2D)
                }
                START_MARKER -> {
                    out.add(ESCAPE_MARKER)
                    out.add(0x2E)
                }
                else -> out.add(b)
            }
        }
        return out.toByteArray()
    }

    fun unescape(data: ByteArray): ByteArray {
        val out = ArrayList<Byte>(data.size)
        var i = 0
        while (i < data.size) {
            val b = data[i]
            if (b == ESCAPE_MARKER) {
                if (i + 1 >= data.size) {
                    throw MdrProtocolException("Truncated escape sequence")
                }
                i++
                when (data[i]) {
                    0x2C.toByte() -> out.add(END_MARKER)
                    0x2D.toByte() -> out.add(ESCAPE_MARKER)
                    0x2E.toByte() -> out.add(START_MARKER)
                    else -> throw MdrProtocolException("Unexpected escaped byte 0x${(data[i].toInt() and 0xFF).toString(16)}")
                }
            } else {
                out.add(b)
            }
            i++
        }
        return out.toByteArray()
    }

    fun checksum(unescapedBody: ByteArray, length: Int = unescapedBody.size): Byte {
        var acc = 0
        for (i in 0 until length) {
            acc = (acc + (unescapedBody[i].toInt() and 0xFF)) and 0xFF
        }
        return acc.toByte()
    }

    fun encode(frame: MdrFrame): ByteArray {
        ProtocolFirewall.verifyAllowed(frame.type, frame.payload)

        val payloadLen = frame.payload.size
        val body = ByteArray(6 + payloadLen + 1)
        body[0] = frame.type.wireByte
        body[1] = (frame.sequence and 0x01).toByte()
        body[2] = ((payloadLen ushr 24) and 0xFF).toByte()
        body[3] = ((payloadLen ushr 16) and 0xFF).toByte()
        body[4] = ((payloadLen ushr 8) and 0xFF).toByte()
        body[5] = (payloadLen and 0xFF).toByte()
        frame.payload.copyInto(body, destinationOffset = 6)
        body[6 + payloadLen] = checksum(body, 6 + payloadLen)

        val escaped = escape(body)
        if (escaped.size + 2 > MAX_FRAME_SIZE) {
            throw MdrProtocolException("Encoded frame exceeds MAX_FRAME_SIZE ($MAX_FRAME_SIZE)")
        }

        val result = ByteArray(escaped.size + 2)
        result[0] = START_MARKER
        escaped.copyInto(result, destinationOffset = 1)
        result[result.lastIndex] = END_MARKER
        return result
    }

    fun decodeBody(escapedBody: ByteArray): MdrFrame {
        val unescaped = unescape(escapedBody)
        if (unescaped.size < MIN_BODY_SIZE) {
            throw MdrProtocolException("Frame smaller than minimum size")
        }

        val dataSize = ((unescaped[2].toInt() and 0xFF) shl 24) or
            ((unescaped[3].toInt() and 0xFF) shl 16) or
            ((unescaped[4].toInt() and 0xFF) shl 8) or
            (unescaped[5].toInt() and 0xFF)

        if (dataSize < 0 || unescaped.size < 6 + dataSize + 1) {
            throw MdrProtocolException("Declared payload size ($dataSize) exceeds frame bytes (${unescaped.size})")
        }

        val expectedChecksum = unescaped[6 + dataSize]
        val actualChecksum = checksum(unescaped, 6 + dataSize)
        if (expectedChecksum != actualChecksum) {
            throw MdrProtocolException("Checksum mismatch")
        }

        val dataType = MdrDataType.fromByte(unescaped[0])
            ?: throw MdrProtocolException("Unsupported data type 0x${(unescaped[0].toInt() and 0xFF).toString(16)}")

        val seq = unescaped[1].toInt() and 0xFF
        val payload = unescaped.copyOfRange(6, 6 + dataSize)
        return MdrFrame(type = dataType, sequence = seq, payload = payload)
    }

    fun decode(frameBytes: ByteArray): MdrFrame {
        if (frameBytes.size < 2 || frameBytes.first() != START_MARKER || frameBytes.last() != END_MARKER) {
            throw MdrProtocolException("Invalid frame delimiters")
        }
        return decodeBody(frameBytes.copyOfRange(1, frameBytes.size - 1))
    }
}

/**
 * Incremental stream parser that reassembles complete MDR frames from arbitrary
 * RFCOMM read chunks and drops corrupt frames without crashing.
 */
class MdrStreamDecoder {
    private val lock = Any()
    private val buffer = ArrayList<Byte>(512)

    fun feed(chunk: ByteArray, length: Int = chunk.size): List<MdrFrame> = synchronized(lock) {
        for (i in 0 until length) {
            buffer.add(chunk[i])
        }
        val frames = mutableListOf<MdrFrame>()

        while (true) {
            val startIdx = buffer.indexOf(MdrFrameCodec.START_MARKER)
            if (startIdx < 0) {
                buffer.clear()
                break
            }
            if (startIdx > 0) {
                buffer.subList(0, startIdx).clear()
            }

            var nestedStart = -1
            var endIdx = -1
            for (i in 1 until buffer.size) {
                val b = buffer[i]
                if (b == MdrFrameCodec.START_MARKER) {
                    nestedStart = i
                    break
                }
                if (b == MdrFrameCodec.END_MARKER) {
                    endIdx = i
                    break
                }
            }

            if (nestedStart > 0) {
                buffer.subList(0, nestedStart).clear()
                continue
            }

            if (endIdx < 0) {
                if (buffer.size > MdrFrameCodec.MAX_FRAME_SIZE * 2) {
                    buffer.removeAt(0)
                }
                break
            }

            val body = ByteArray(endIdx - 1) { idx -> buffer[idx + 1] }
            buffer.subList(0, endIdx + 1).clear()

            try {
                frames.add(MdrFrameCodec.decodeBody(body))
            } catch (_: MdrProtocolException) {
                // Ignore corrupt frame and keep scanning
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
