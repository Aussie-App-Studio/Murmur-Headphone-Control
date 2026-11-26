package com.murmur.headphonecontrol.protocol

import kotlinx.coroutines.channels.Channel
import java.io.ByteArrayOutputStream
import java.io.IOException

enum class SimulatedSonyProfile(val label: String) {
    WH_1000XM5("WH-1000XM5"),
    WH_1000XM4("WH-1000XM4"),
    WH_CH720N("WH-CH720N"),
    WF_1000XM5("WF-1000XM5"),
    WH_1000XM3("WH-1000XM3 (V1)"),
    WF_1000XM3("WF-1000XM3 (V1)"),
    BOSE_QC_ULTRA("Bose QC Ultra"),
    SOUNDCORE_Q45("Soundcore Q45"),
    GALAXY_BUDS2_PRO("Galaxy Buds2 Pro"),
    AIRPODS_PRO_2("AirPods Pro 2")
}

/**
 * Wire-level stateful Sony MDR V1/V2 simulator that sits beneath [MdrFrameCodec]
 * and speaks real framed MDR packets + 1-bit ARQ ACKs across multiple Sony models.
 */
class SimulatedXm5Transport(
    val profile: SimulatedSonyProfile = SimulatedSonyProfile.WH_1000XM5
) : MdrTransport {

    @Volatile
    private var connected = false
    private val rxQueue = Channel<ByteArray>(Channel.UNLIMITED)
    private var pendingReadBuffer = ByteArray(0)
    private var pendingReadOffset = 0
    private val decoder = MdrStreamDecoder()
    private var simTxSeq = 0

    var state = initialStateFor(profile)
        private set

    override val isConnected: Boolean get() = connected

    override suspend fun connect(address: String) {
        decoder.clear()
        pendingReadBuffer = ByteArray(0)
        pendingReadOffset = 0
        simTxSeq = 0
        connected = true
    }

    override suspend fun read(buffer: ByteArray): Int {
        if (!connected) throw IOException("Simulator disconnected")
        while (pendingReadOffset >= pendingReadBuffer.size) {
            val next = rxQueue.receiveCatching().getOrNull() ?: throw IOException("Simulator closed")
            pendingReadBuffer = next
            pendingReadOffset = 0
        }
        val toCopy = minOf(buffer.size, pendingReadBuffer.size - pendingReadOffset)
        pendingReadBuffer.copyInto(buffer, 0, pendingReadOffset, pendingReadOffset + toCopy)
        pendingReadOffset += toCopy
        return toCopy
    }

    override suspend fun write(bytes: ByteArray) {
        if (!connected) throw IOException("Simulator disconnected")
        for (frame in decoder.feed(bytes)) {
            if (frame.type == MdrDataType.ACK) {
                simTxSeq = frame.sequence and 0x01
                continue
            }
            val ack = MdrFrame(MdrDataType.ACK, 1 - (frame.sequence and 0x01), ByteArray(0))
            rxQueue.trySend(MdrFrameCodec.encode(ack))
            if (state.protocolVersion == MdrProtocolVersion.V1) {
                handleV1Command(frame.type, frame.payload)
            } else {
                handleV2Command(frame.type, frame.payload)
            }
        }
    }

    override fun close() {
        connected = false
        rxQueue.trySend(ByteArray(0))
    }

    // MARK: - Debug Simulation Triggers

    fun simulateBatteryDrop(deltaPercent: Int = 5) {
        val ntfyOp: Byte = if (state.protocolVersion == MdrProtocolVersion.V1) 0x12 else 0x25
        if (state.battery.isDualBattery) {
            val l = ((state.battery.left?.level ?: 82) - deltaPercent).coerceIn(1, 100)
            val r = ((state.battery.right?.level ?: 76) - deltaPercent).coerceIn(1, 100)
            val leftUnit = BatteryUnit(l, ChargingStatus.NOT_CHARGING)
            val rightUnit = BatteryUnit(r, ChargingStatus.NOT_CHARGING)
            state = state.copy(
                battery = state.battery.copy(
                    level = minOf(l, r),
                    chargingStatus = ChargingStatus.NOT_CHARGING,
                    left = leftUnit,
                    right = rightUnit
                )
            )
            emitTable1(byteArrayOf(ntfyOp, 0x01, l.toByte(), 0x00, r.toByte(), 0x00))
        } else {
            val current = state.battery.level ?: 78
            val next = (current - deltaPercent).coerceIn(1, 100)
            state = state.copy(battery = state.battery.copy(level = next, chargingStatus = ChargingStatus.NOT_CHARGING))
            emitTable1(byteArrayOf(ntfyOp, 0x00, next.toByte(), 0x00))
        }
    }

    fun simulateChargingToggle() {
        val ntfyOp: Byte = if (state.protocolVersion == MdrProtocolVersion.V1) 0x12 else 0x25
        val charging = !state.battery.isCharging
        val status = if (charging) ChargingStatus.CHARGING else ChargingStatus.NOT_CHARGING
        if (state.battery.isDualBattery) {
            val l = state.battery.left?.level ?: 82
            val r = state.battery.right?.level ?: 76
            val cLvl = state.battery.caseBattery?.level ?: 65
            state = state.copy(
                battery = BatteryState(
                    level = minOf(l, r),
                    chargingStatus = status,
                    left = BatteryUnit(l, status),
                    right = BatteryUnit(r, status),
                    caseBattery = BatteryUnit(cLvl, status)
                )
            )
            emitTable1(byteArrayOf(ntfyOp, 0x01, l.toByte(), status.wireByte, r.toByte(), status.wireByte))
            emitTable1(byteArrayOf(ntfyOp, 0x02, cLvl.toByte(), status.wireByte))
        } else {
            val lvl = state.battery.level ?: 78
            state = state.copy(battery = BatteryState(lvl, status))
            emitTable1(byteArrayOf(ntfyOp, 0x00, lvl.toByte(), status.wireByte))
        }
    }

    fun simulateExternalSettingsReset() {
        state = state.copy(
            noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
            equalizer = state.equalizer.copy(presetCode = 0x00, clearBass = 0, bands = List(state.equalizer.bandCount) { 0 }),
            dseeExtreme = false,
            speakToChat = false,
            wearingDetection = true
        )
        if (state.protocolVersion == MdrProtocolVersion.V1) {
            emitTable1(buildV1NoiseControlReply(0x69, state.noiseControl))
            emitTable1(buildEqReply(0x59, 0x01, state.equalizer))
            emitTable1(byteArrayOf(0x79, 0x02, 0x00))
        } else {
            emitTable1(buildNoiseControlReply(0x69, state.noiseControl))
            emitTable1(buildEqReply(0x59, 0x00, state.equalizer))
            emitTable1(byteArrayOf(0xE9.toByte(), 0x01, 0x00))
        }
    }

    // MARK: - V1 Command Handler

    private fun handleV1Command(table: MdrDataType, p: ByteArray) {
        if (table != MdrDataType.DATA_MDR || p.size < 2) return
        val op = p[0].toInt() and 0xFF
        val sub = p[1].toInt() and 0xFF

        when {
            op == 0x00 -> emitTable1(byteArrayOf(0x01, 0x00, 0x01, 0x00))
            op == 0x04 && sub == 0x01 -> emitTable1(lpStringReply(0x05, 0x01, state.modelName))
            op == 0x04 && sub == 0x02 -> emitTable1(lpStringReply(0x05, 0x02, state.firmwareVersion))
            op == 0x04 && sub == 0x03 -> emitTable1(
                byteArrayOf(0x05, 0x03, 0x20, (state.hardwareColorCode ?: 0x01).toByte())
            )
            op == 0x06 -> emitTable1(buildSupportV1())
            op == 0x10 && sub == 0x00 -> emitTable1(
                byteArrayOf(0x11, 0x00, (state.battery.level ?: 72).toByte(), state.battery.chargingStatus.wireByte)
            )
            op == 0x10 && sub == 0x01 -> {
                val l = state.battery.left ?: BatteryUnit(80, ChargingStatus.NOT_CHARGING)
                val r = state.battery.right ?: BatteryUnit(68, ChargingStatus.NOT_CHARGING)
                emitTable1(byteArrayOf(0x11, 0x01, l.level.toByte(), l.chargingStatus.wireByte, r.level.toByte(), r.chargingStatus.wireByte))
            }
            op == 0x10 && sub == 0x02 -> {
                val c = state.battery.caseBattery ?: BatteryUnit(90, ChargingStatus.NOT_CHARGING)
                emitTable1(byteArrayOf(0x11, 0x02, c.level.toByte(), c.chargingStatus.wireByte))
            }
            op == 0x14 && sub == 0x00 -> emitTable1(byteArrayOf(0x15, 0x00, state.codec.wireByte))
            op == 0x22 && sub == 0x00 -> close()
            op == 0x50 && sub == 0x01 -> emitTable1(buildEqCapability(sub = 0x01))
            op == 0x56 && sub == 0x01 -> emitTable1(buildEqReply(0x57, 0x01, state.equalizer))
            op == 0x58 && sub == 0x01 && p.size >= 4 -> {
                val preset = p[2].toInt() and 0xFF
                val count = p[3].toInt() and 0xFF
                val zeroOffset = state.equalizer.stepCount / 2
                if (count >= 1 && p.size >= 4 + count) {
                    if (state.equalizer.hasClearBass) {
                        val cb = (p[4].toInt() and 0xFF) - zeroOffset
                        val bands = List(count - 1) { idx -> (p[5 + idx].toInt() and 0xFF) - zeroOffset }
                        state = state.copy(equalizer = state.equalizer.copy(presetCode = preset, clearBass = cb, bands = bands))
                    } else {
                        val bands = List(count) { idx -> (p[4 + idx].toInt() and 0xFF) - zeroOffset }
                        state = state.copy(equalizer = state.equalizer.copy(presetCode = preset, clearBass = 0, bands = bands))
                    }
                } else {
                    state = state.copy(equalizer = state.equalizer.copy(presetCode = preset))
                }
                emitTable1(buildEqReply(0x59, 0x01, state.equalizer))
            }
            op == 0x66 && sub == 0x02 -> emitTable1(buildV1NoiseControlReply(0x67, state.noiseControl))
            op == 0x68 && sub == 0x02 && p.size >= 8 -> {
                val effect = p[2] == 0x01.toByte()
                val ncValue = p[4].toInt() and 0xFF
                val voice = p[6] == 0x01.toByte()
                val asmAmount = (p[7].toInt() and 0xFF).coerceIn(0, 20)
                val mode = when {
                    !effect -> NoiseControlMode.OFF
                    ncValue != 0 && asmAmount == 0 -> NoiseControlMode.NOISE_CANCELLING
                    else -> NoiseControlMode.AMBIENT_SOUND
                }
                val lvl = if (asmAmount == 0) state.noiseControl.ambientLevel else asmAmount
                state = state.copy(noiseControl = NoiseControlState(mode, lvl, voice))
                emitTable1(buildV1NoiseControlReply(0x69, state.noiseControl))
            }
            op == 0x76 && sub == 0x01 -> emitTable1(byteArrayOf(0x77, 0x01, state.connectionPriority.wireByte))
            op == 0x78 && sub == 0x01 && p.size >= 3 -> {
                val prio = ConnectionPriority.fromByte(p[2])
                val nextCodec = if (prio == ConnectionPriority.SOUND_QUALITY) AudioCodec.LDAC else AudioCodec.AAC
                state = state.copy(connectionPriority = prio, codec = nextCodec)
                emitTable1(byteArrayOf(0x79, 0x01, prio.wireByte))
                emitTable1(byteArrayOf(0x16, 0x00, nextCodec.wireByte))
            }
            op == 0x76 && sub == 0x02 -> emitTable1(byteArrayOf(0x77, 0x02, if (state.dseeExtreme) 0x01 else 0x00))
            op == 0x78 && sub == 0x02 && p.size >= 3 -> {
                val on = p[2] == 0x01.toByte()
                state = state.copy(dseeExtreme = on)
                emitTable1(byteArrayOf(0x79, 0x02, if (on) 0x01 else 0x00))
            }
            op == 0xA0 && sub == 0x03 -> emitTable1(buildAssignableCapability(op = 0xA1))
            op == 0xA6 && sub == 0x01 -> emitTable1(
                byteArrayOf(0xA7.toByte(), 0x01, state.autoPowerOff.wireByte, state.autoPowerOffLastTimerByte)
            )
            op == 0xA8 && sub == 0x01 && p.size >= 4 -> {
                val mode = AutoPowerOff.fromByte(p[2]) ?: state.autoPowerOff
                state = state.copy(autoPowerOff = mode, autoPowerOffLastTimerByte = p[3])
                emitTable1(byteArrayOf(0xA9.toByte(), 0x01, mode.wireByte, p[3]))
            }
            op == 0xA6 && sub == 0x02 -> emitTable1(
                byteArrayOf(0xA7.toByte(), 0x02, if (state.wearingDetection) 0x00 else 0x01)
            )
            op == 0xA8 && sub == 0x02 && p.size >= 3 -> {
                val on = p[2] == 0x00.toByte()
                state = state.copy(wearingDetection = on)
                emitTable1(byteArrayOf(0xA9.toByte(), 0x02, p[2]))
            }
            op == 0xA6 && sub == 0x03 -> emitTable1(buildAssignableParam(0xA7))
            op == 0xA8 && sub == 0x03 && p.size >= 3 -> {
                val count = p[2].toInt() and 0xFF
                val updated = state.assignableSettings.mapIndexed { idx, setting ->
                    if (idx < count && 3 + idx < p.size) {
                        setting.copy(preset = AssignablePreset.fromByte(p[3 + idx]))
                    } else setting
                }
                state = state.copy(assignableSettings = updated)
                emitTable1(buildAssignableParam(0xA9))
            }
            op == 0xB6 && sub == 0x01 -> emitTable1(
                byteArrayOf(0xB7.toByte(), 0x01, if (state.voiceGuidanceEnabled) 0x00 else 0x01, state.voiceGuidanceLanguageCode.toByte())
            )
            op == 0xB8 && sub == 0x01 && p.size >= 3 -> {
                val on = p[2] == 0x00.toByte()
                state = state.copy(voiceGuidanceEnabled = on)
                emitTable1(byteArrayOf(0xB9.toByte(), 0x01, p[2], state.voiceGuidanceLanguageCode.toByte()))
            }
        }
    }

    // MARK: - V2 Command Handler

    private fun handleV2Command(table: MdrDataType, p: ByteArray) {
        if (p.size < 2) return
        val op = p[0].toInt() and 0xFF
        val sub = p[1].toInt() and 0xFF

        if (table == MdrDataType.DATA_MDR) {
            when {
                op == 0x00 -> emitTable1(byteArrayOf(0x01, 0x00, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00))
                op == 0x04 && sub == 0x01 -> emitTable1(lpStringReply(0x05, 0x01, state.modelName))
                op == 0x04 && sub == 0x02 -> emitTable1(lpStringReply(0x05, 0x02, state.firmwareVersion))
                op == 0x04 && sub == 0x03 -> emitTable1(
                    byteArrayOf(0x05, 0x03, 0x30, (state.hardwareColorCode ?: 0x01).toByte())
                )
                op == 0x06 -> emitTable1(buildSupportT1())
                op == 0x12 && sub == 0x02 -> emitTable1(byteArrayOf(0x13, 0x02, state.codec.wireByte))
                op == 0x22 && sub == 0x00 -> emitTable1(
                    byteArrayOf(0x23, 0x00, (state.battery.level ?: 78).toByte(), state.battery.chargingStatus.wireByte)
                )
                op == 0x22 && sub == 0x01 -> {
                    val l = state.battery.left ?: BatteryUnit(82, ChargingStatus.NOT_CHARGING)
                    val r = state.battery.right ?: BatteryUnit(76, ChargingStatus.NOT_CHARGING)
                    emitTable1(byteArrayOf(0x23, 0x01, l.level.toByte(), l.chargingStatus.wireByte, r.level.toByte(), r.chargingStatus.wireByte))
                }
                op == 0x22 && sub == 0x02 -> {
                    val c = state.battery.caseBattery ?: BatteryUnit(65, ChargingStatus.NOT_CHARGING)
                    emitTable1(byteArrayOf(0x23, 0x02, c.level.toByte(), c.chargingStatus.wireByte))
                }
                op == 0x24 && sub == 0x03 -> close()
                op == 0x26 && (sub == 0x04 || sub == 0x05) -> emitTable1(
                    byteArrayOf(0x27, sub.toByte(), state.autoPowerOff.wireByte, state.autoPowerOffLastTimerByte)
                )
                op == 0x28 && (sub == 0x04 || sub == 0x05) && p.size >= 4 -> {
                    val mode = AutoPowerOff.fromByte(p[2]) ?: state.autoPowerOff
                    state = state.copy(autoPowerOff = mode, autoPowerOffLastTimerByte = p[3])
                    emitTable1(byteArrayOf(0x29, sub.toByte(), mode.wireByte, p[3]))
                }
                op == 0x50 && sub == 0x00 -> emitTable1(buildEqCapability(sub = 0x00))
                op == 0x56 && sub == 0x00 -> emitTable1(buildEqReply(0x57, 0x00, state.equalizer))
                op == 0x58 && sub == 0x00 && p.size >= 4 -> {
                    val preset = p[2].toInt() and 0xFF
                    val count = p[3].toInt() and 0xFF
                    val zeroOffset = state.equalizer.stepCount / 2
                    if (count >= 1 && p.size >= 4 + count) {
                        if (state.equalizer.hasClearBass) {
                            val cb = (p[4].toInt() and 0xFF) - zeroOffset
                            val bands = List(count - 1) { idx -> (p[5 + idx].toInt() and 0xFF) - zeroOffset }
                            state = state.copy(equalizer = state.equalizer.copy(presetCode = preset, clearBass = cb, bands = bands))
                        } else {
                            val bands = List(count) { idx -> (p[4 + idx].toInt() and 0xFF) - zeroOffset }
                            state = state.copy(equalizer = state.equalizer.copy(presetCode = preset, clearBass = 0, bands = bands))
                        }
                    } else {
                        state = state.copy(equalizer = state.equalizer.copy(presetCode = preset))
                    }
                    emitTable1(buildEqReply(0x59, 0x00, state.equalizer))
                }
                op == 0x66 && (sub == 0x17 || sub == 0x11) -> emitTable1(buildNoiseControlReply(0x67, state.noiseControl, sub))
                op == 0x68 && sub == 0x17 && p.size >= 7 -> {
                    val on = p[3] == 0x01.toByte()
                    val ambient = p[4] == 0x01.toByte()
                    val voice = p[5] == 0x01.toByte()
                    val lvl = (p[6].toInt() and 0xFF).coerceIn(1, 20)
                    val mode = when {
                        !on -> NoiseControlMode.OFF
                        ambient -> NoiseControlMode.AMBIENT_SOUND
                        else -> NoiseControlMode.NOISE_CANCELLING
                    }
                    state = state.copy(noiseControl = NoiseControlState(mode, lvl, voice))
                    emitTable1(buildNoiseControlReply(0x69, state.noiseControl, 0x17))
                }
                op == 0x68 && sub == 0x11 && p.size >= 8 -> {
                    val effect = p[2] == 0x01.toByte()
                    val ncValue = p[4].toInt() and 0xFF
                    val voice = p[6] == 0x01.toByte()
                    val asmAmount = (p[7].toInt() and 0xFF).coerceIn(0, 20)
                    val mode = when {
                        !effect -> NoiseControlMode.OFF
                        ncValue != 0 && asmAmount == 0 -> NoiseControlMode.NOISE_CANCELLING
                        else -> NoiseControlMode.AMBIENT_SOUND
                    }
                    val lvl = if (asmAmount == 0) state.noiseControl.ambientLevel else asmAmount
                    state = state.copy(noiseControl = NoiseControlState(mode, lvl, voice))
                    emitTable1(buildNoiseControlReply(0x69, state.noiseControl, 0x11))
                }
                op == 0x66 && sub == 0x30 -> emitTable1(byteArrayOf(0x67, 0x30, state.ncAmbButtonCycle.wireValue))
                op == 0x68 && sub == 0x30 && p.size >= 3 -> {
                    val cycle = NcAmbButtonCycle.fromByte(p[2]) ?: state.ncAmbButtonCycle
                    state = state.copy(ncAmbButtonCycle = cycle)
                    emitTable1(byteArrayOf(0x69, 0x30, cycle.wireValue))
                }
                op == 0xD0 -> {
                    val slot = state.generalSettings.firstOrNull { it.id == sub } ?: return
                    val out = ByteArrayOutputStream()
                    out.write(0xD1); out.write(sub); out.write(0x00); out.write(0x01)
                    writeLpString(out, slot.key)
                    writeLpString(out, slot.summaryKey)
                    emitTable1(out.toByteArray())
                }
                op == 0xD6 -> {
                    val slot = state.generalSettings.firstOrNull { it.id == sub } ?: return
                    emitTable1(byteArrayOf(0xD7.toByte(), sub.toByte(), 0x00, if (slot.isOn) 0x00 else 0x01))
                }
                op == 0xD8 && p.size >= 4 -> {
                    val on = p[3] == 0x00.toByte()
                    state = state.copy(
                        generalSettings = state.generalSettings.map {
                            if (it.id == sub) it.copy(isOn = on) else it
                        }
                    )
                    emitTable1(byteArrayOf(0xD9.toByte(), sub.toByte(), 0x00, p[3]))
                }
                op == 0xE6 && sub == 0x00 -> emitTable1(byteArrayOf(0xE7.toByte(), 0x00, state.connectionPriority.wireByte))
                op == 0xE8 && sub == 0x00 && p.size >= 3 -> {
                    val prio = ConnectionPriority.fromByte(p[2])
                    val nextCodec = if (prio == ConnectionPriority.SOUND_QUALITY) AudioCodec.LDAC else AudioCodec.AAC
                    state = state.copy(connectionPriority = prio, codec = nextCodec)
                    emitTable1(byteArrayOf(0xE9.toByte(), 0x00, prio.wireByte))
                    emitTable1(byteArrayOf(0x15, 0x02, nextCodec.wireByte))
                }
                op == 0xE6 && sub == 0x01 -> emitTable1(byteArrayOf(0xE7.toByte(), 0x01, if (state.dseeExtreme) 0x01 else 0x00))
                op == 0xE8 && sub == 0x01 && p.size >= 3 -> {
                    val on = p[2] == 0x01.toByte()
                    state = state.copy(dseeExtreme = on)
                    emitTable1(byteArrayOf(0xE9.toByte(), 0x01, if (on) 0x01 else 0x00))
                }
                op == 0xF0 && sub == 0x03 -> emitTable1(buildAssignableCapability(op = 0xF1))
                op == 0xF0 && sub == 0x04 -> emitTable1(byteArrayOf(0xF1.toByte(), 0x04, 0x00, 0x04, 0x30, 0x31, 0x32, 0xFF.toByte()))
                op == 0xF0 && sub == 0x0D -> emitTable1(byteArrayOf(0xF1.toByte(), 0x0D, 0x00, 0x00, 0x02, 0x01, 0x00, 0x02, 0x00, 0x01, 0x02, 0x00, 0x02, 0x00, 0x01))
                op == 0xF6 && sub == 0x01 -> emitTable1(byteArrayOf(0xF7.toByte(), 0x01, if (state.wearingDetection) 0x00 else 0x01))
                op == 0xF8 && sub == 0x01 && p.size >= 3 -> {
                    val on = p[2] == 0x00.toByte()
                    state = state.copy(wearingDetection = on)
                    emitTable1(byteArrayOf(0xF9.toByte(), 0x01, p[2]))
                }
                op == 0xF6 && sub == 0x03 -> emitTable1(buildAssignableParam(0xF7))
                op == 0xF8 && sub == 0x03 && p.size >= 3 -> {
                    val count = p[2].toInt() and 0xFF
                    val updated = state.assignableSettings.mapIndexed { idx, setting ->
                        if (idx < count && 3 + idx < p.size) {
                            setting.copy(preset = AssignablePreset.fromByte(p[3 + idx]))
                        } else setting
                    }
                    state = state.copy(assignableSettings = updated)
                    emitTable1(buildAssignableParam(0xF9))
                }
                op == 0xF6 && sub == 0x04 -> emitTable1(byteArrayOf(0xF7.toByte(), 0x04, state.voiceAssistant.wireByte))
                op == 0xF8 && sub == 0x04 && p.size >= 3 -> {
                    val va = VoiceAssistant.fromByte(p[2])
                    state = state.copy(voiceAssistant = va)
                    emitTable1(byteArrayOf(0xF9.toByte(), 0x04, va.wireByte))
                }
                op == 0xF6 && sub == 0x0C -> emitTable1(byteArrayOf(0xF7.toByte(), 0x0C, if (state.speakToChat) 0x00 else 0x01))
                op == 0xF8 && sub == 0x0C && p.size >= 3 -> {
                    val on = p[2] == 0x00.toByte()
                    state = state.copy(speakToChat = on)
                    emitTable1(byteArrayOf(0xF9.toByte(), 0x0C, p[2]))
                }
                op == 0xFA && sub == 0x0C -> emitTable1(byteArrayOf(0xFB.toByte(), 0x0C, state.speakToChatSensitivity.wireByte, state.speakToChatTimeout.wireByte))
                op == 0xFC && sub == 0x0C && p.size >= 4 -> {
                    val sens = SpeakToChatSensitivity.fromByte(p[2])
                    val timeout = SpeakToChatTimeout.fromByte(p[3])
                    state = state.copy(speakToChatSensitivity = sens, speakToChatTimeout = timeout)
                    emitTable1(byteArrayOf(0xFD.toByte(), 0x0C, sens.wireByte, timeout.wireByte))
                }
                op == 0xF6 && sub == 0x0D -> emitTable1(byteArrayOf(0xF7.toByte(), 0x0D, 0x02, state.quickAccessDoubleTap.wireByte, state.quickAccessTripleTap.wireByte))
                op == 0xF8 && sub == 0x0D && p.size >= 5 -> {
                    state = state.copy(
                        quickAccessDoubleTap = QuickAccessService(p[3]),
                        quickAccessTripleTap = QuickAccessService(p[4])
                    )
                    emitTable1(byteArrayOf(0xF9.toByte(), 0x0D, 0x02, p[3], p[4]))
                }
            }
        } else if (table == MdrDataType.DATA_MDR_NO2) {
            when {
                op == 0x06 -> emitTable2(buildSupportT2())
                op == 0x46 && sub == 0x01 -> emitTable2(byteArrayOf(0x47, 0x01, if (state.voiceGuidanceEnabled) 0x00 else 0x01, state.voiceGuidanceLanguageCode.toByte()))
                op == 0x48 && sub == 0x01 && p.size >= 3 -> {
                    val on = p[2] == 0x00.toByte()
                    state = state.copy(voiceGuidanceEnabled = on)
                    emitTable2(byteArrayOf(0x49, 0x01, p[2], state.voiceGuidanceLanguageCode.toByte()))
                }
                op == 0x32 && sub == 0x02 -> emitTable2(byteArrayOf(0x33, 0x02, if (state.pairingMode) 0x01 else 0x00))
                op == 0x34 && sub == 0x02 && p.size >= 3 -> {
                    val on = p[2] == 0x01.toByte()
                    state = state.copy(pairingMode = on)
                    emitTable2(byteArrayOf(0x35, 0x02, p[2]))
                }
                op == 0x36 && sub == 0x01 -> emitTable2(byteArrayOf(0x37, 0x01, if (state.sourceSwitchEnabled) 0x01 else 0x00))
                op == 0x38 && sub == 0x01 && p.size >= 3 -> {
                    val on = p[2] != 0x00.toByte()
                    state = state.copy(sourceSwitchEnabled = on)
                    emitTable2(byteArrayOf(0x39, 0x01, p[2]))
                }
                op == 0x36 && sub == 0x02 -> emitTable2(buildPairedDevicesReply(0x37))
                op == 0x3C && sub == 0x01 && p.size >= 19 -> {
                    val targetMac = String(p, 2, 17, Charsets.US_ASCII)
                    state = state.copy(
                        pairedDevices = state.pairedDevices.map {
                            it.copy(isPlaying = it.address.equals(targetMac, ignoreCase = true) && it.isConnected)
                        }
                    )
                    emitTable2(byteArrayOf(0x3D, 0x01, 0x00) + p.copyOfRange(2, 19))
                }
                op == 0x3C && sub == 0x02 && p.size >= 20 -> {
                    val action = p[2].toInt() and 0xFF
                    val targetMac = String(p, 3, 17, Charsets.US_ASCII)
                    val updated = when (action) {
                        0x00 -> state.pairedDevices.map { if (it.address.equals(targetMac, true)) it.copy(isConnected = false, isPlaying = false) else it }
                        0x01 -> state.pairedDevices.map { if (it.address.equals(targetMac, true)) it.copy(isConnected = true) else it }
                        0x02 -> state.pairedDevices.filterNot { it.address.equals(targetMac, true) }
                        else -> state.pairedDevices
                    }
                    state = state.copy(pairedDevices = updated)
                    emitTable2(buildPairedDevicesReply(0x39))
                }
            }
        }
    }

    private fun emitTable1(payload: ByteArray) {
        val frame = MdrFrame(MdrDataType.DATA_MDR, simTxSeq, payload)
        simTxSeq = 1 - (simTxSeq and 0x01)
        rxQueue.trySend(MdrFrameCodec.encode(frame))
    }

    private fun emitTable2(payload: ByteArray) {
        val frame = MdrFrame(MdrDataType.DATA_MDR_NO2, simTxSeq, payload)
        simTxSeq = 1 - (simTxSeq and 0x01)
        rxQueue.trySend(MdrFrameCodec.encode(frame))
    }

    private fun lpStringReply(op: Int, sub: Int, text: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(op); out.write(sub)
        writeLpString(out, text)
        return out.toByteArray()
    }

    private fun writeLpString(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        out.write(bytes.size.coerceAtMost(255))
        out.write(bytes, 0, bytes.size.coerceAtMost(255))
    }

    private fun buildSupportV1(): ByteArray {
        val ids = state.t1Functions.sorted()
        val out = ByteArrayOutputStream()
        out.write(0x07); out.write(0x00); out.write(ids.size)
        ids.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun buildSupportT1(): ByteArray {
        val ids = state.t1Functions.sorted()
        val out = ByteArrayOutputStream()
        out.write(0x07); out.write(0x00); out.write(ids.size)
        ids.forEach { out.write(it); out.write(0x00) }
        return out.toByteArray()
    }

    private fun buildSupportT2(): ByteArray {
        val ids = state.t2Functions.sorted()
        val out = ByteArrayOutputStream()
        out.write(0x07); out.write(0x00); out.write(ids.size)
        ids.forEach { out.write(it); out.write(0x00) }
        return out.toByteArray()
    }

    private fun buildEqCapability(sub: Int): ByteArray {
        val presets = state.equalizer.availablePresetCodes
        val rawBandCount = if (state.equalizer.hasClearBass) state.equalizer.bandCount + 1 else state.equalizer.bandCount
        val out = ByteArrayOutputStream()
        out.write(0x51); out.write(sub); out.write(rawBandCount); out.write(state.equalizer.stepCount); out.write(presets.size)
        presets.forEach {
            out.write(it)
            out.write(0)
        }
        return out.toByteArray()
    }

    private fun buildEqReply(op: Int, sub: Int, eq: EqualizerState): ByteArray {
        val zeroOffset = eq.stepCount / 2
        val maxVal = eq.stepCount - 1
        val out = ByteArrayOutputStream()
        val total = (if (eq.hasClearBass) 1 else 0) + eq.bands.size
        out.write(op); out.write(sub); out.write(eq.presetCode); out.write(total)
        if (eq.hasClearBass) {
            out.write((eq.clearBass + zeroOffset).coerceIn(0, maxVal))
        }
        eq.bands.forEach { out.write((it + zeroOffset).coerceIn(0, maxVal)) }
        return out.toByteArray()
    }

    private fun buildV1NoiseControlReply(op: Int, nc: NoiseControlState): ByteArray {
        val effect = if (nc.mode == NoiseControlMode.OFF) 0x00 else 0x01
        val ncVal = if (nc.mode == NoiseControlMode.NOISE_CANCELLING) 0x02 else 0x00
        val asmAmt = if (nc.mode == NoiseControlMode.AMBIENT_SOUND) nc.ambientLevel.coerceIn(1, 20) else 0x00
        return byteArrayOf(
            op.toByte(),
            0x02,
            effect.toByte(),
            0x02,
            ncVal.toByte(),
            0x01,
            if (nc.focusOnVoice) 0x01 else 0x00,
            asmAmt.toByte()
        )
    }

    private fun buildNoiseControlReply(
        op: Int,
        nc: NoiseControlState,
        subtype: Int = state.capabilities.ncControlSubtype
    ): ByteArray {
        if (subtype == 0x11) {
            val effect = if (nc.mode == NoiseControlMode.OFF) 0x00 else 0x01
            val ncVal = if (nc.mode == NoiseControlMode.NOISE_CANCELLING) 0x02 else 0x00
            val asmAmt = if (nc.mode == NoiseControlMode.AMBIENT_SOUND) nc.ambientLevel.coerceIn(1, 20) else 0x00
            return byteArrayOf(
                op.toByte(),
                0x11,
                effect.toByte(),
                0x02,
                ncVal.toByte(),
                0x01,
                if (nc.focusOnVoice) 0x01 else 0x00,
                asmAmt.toByte()
            )
        }
        return byteArrayOf(
            op.toByte(),
            0x17,
            0x01,
            if (nc.mode == NoiseControlMode.OFF) 0x00 else 0x01,
            if (nc.mode == NoiseControlMode.AMBIENT_SOUND) 0x01 else 0x00,
            if (nc.focusOnVoice) 0x01 else 0x00,
            nc.ambientLevel.coerceIn(1, 20).toByte()
        )
    }

    private fun buildAssignableCapability(op: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(op); out.write(0x03); out.write(state.assignableSettings.size)
        state.assignableSettings.forEach { setting ->
            val opts = setting.availablePresets.ifEmpty {
                listOf(
                    AssignablePreset.AMBIENT_SOUND_CONTROL,
                    AssignablePreset.PLAYBACK_CONTROL,
                    AssignablePreset.VOLUME_CONTROL,
                    AssignablePreset.NO_FUNCTION
                )
            }
            out.write(setting.keySide)
            out.write(setting.preset.wireByte.toInt() and 0xFF)
            out.write(opts.size)
            opts.forEach { out.write(it.wireByte.toInt() and 0xFF) }
        }
        return out.toByteArray()
    }

    private fun buildAssignableParam(op: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(op); out.write(0x03); out.write(state.assignableSettings.size)
        state.assignableSettings.forEach { out.write(it.preset.wireByte.toInt() and 0xFF) }
        return out.toByteArray()
    }

    private fun buildPairedDevicesReply(op: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(op); out.write(0x02); out.write(state.pairedDevices.size)
        var playingIdx = 0
        state.pairedDevices.forEachIndexed { idx, dev ->
            val status = if (dev.isConnected) idx + 1 else 0
            if (dev.isPlaying) playingIdx = status
            val mac = dev.address.uppercase().take(17).padEnd(17, '0').toByteArray(Charsets.US_ASCII)
            out.write(mac)
            out.write(status)
            out.write((dev.classOfDevice ushr 16) and 0xFF)
            out.write((dev.classOfDevice ushr 8) and 0xFF)
            out.write(dev.classOfDevice and 0xFF)
            writeLpString(out, dev.name)
        }
        out.write(playingIdx)
        return out.toByteArray()
    }

    companion object {
        private val defaultEqPresets = listOf(
            0x00, 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0xA0, 0xA1, 0xA2
        )

        private val defaultPairedDevices = listOf(
            PairedDevice("11:22:33:44:55:66", "Pixel 9 Pro", isConnected = true, isPlaying = true, classOfDevice = 0x0204),
            PairedDevice("AA:11:BB:22:CC:33", "MacBook Pro", isConnected = true, isPlaying = false, classOfDevice = 0x010C),
            PairedDevice("99:88:77:66:55:44", "Work ThinkPad", isConnected = false, isPlaying = false, classOfDevice = 0x010C)
        )

        fun initialStateFor(profile: SimulatedSonyProfile): HeadphoneState = when (profile) {
            SimulatedSonyProfile.WH_1000XM5 -> HeadphoneState(
                modelName = "WH-1000XM5",
                firmwareVersion = "2.4.1",
                hardwareColorCode = 0x01,
                detectedFinish = HeadphoneFinish.OBSIDIAN_BLACK,
                bluetoothAddress = "AA:BB:CC:11:22:33",
                protocolVersion = MdrProtocolVersion.V2,
                hasTable2 = true,
                t1Functions = setOf(0x12, 0x20, 0x23, 0x25, 0x50, 0x6B, 0x69, 0xD1, 0xD2, 0xE1, 0xE2, 0xF1, 0xF4, 0xFC, 0xFD),
                t2Functions = setOf(0x31, 0x32, 0x41),
                battery = BatteryState(level = 78, chargingStatus = ChargingStatus.NOT_CHARGING),
                codec = AudioCodec.LDAC,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                equalizer = EqualizerState(availablePresetCodes = defaultEqPresets),
                generalSettings = listOf(
                    GeneralSetting(id = 0xD1, key = "TOUCH_PANEL_SETTING", isOn = true),
                    GeneralSetting(id = 0xD2, key = "MULTIPOINT_SETTING", summaryKey = "MULTIPOINT_SETTING_SUMMARY_LDAC_AVAILABLE", isOn = true)
                ),
                pairedDevices = defaultPairedDevices
            )

            SimulatedSonyProfile.WH_1000XM4 -> HeadphoneState(
                modelName = "WH-1000XM4",
                firmwareVersion = "2.5.0",
                hardwareColorCode = 0x03,
                detectedFinish = HeadphoneFinish.PLATINUM_SILVER,
                bluetoothAddress = "AA:BB:CC:11:22:44",
                protocolVersion = MdrProtocolVersion.V2,
                hasTable2 = true,
                t1Functions = setOf(0x12, 0x20, 0x23, 0x25, 0x50, 0x61, 0x69, 0xD1, 0xD2, 0xE1, 0xE2, 0xF1, 0xF4, 0xFC),
                t2Functions = setOf(0x31, 0x32, 0x41),
                battery = BatteryState(level = 64, chargingStatus = ChargingStatus.NOT_CHARGING),
                codec = AudioCodec.LDAC,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 12, false),
                equalizer = EqualizerState(availablePresetCodes = defaultEqPresets),
                generalSettings = listOf(
                    GeneralSetting(id = 0xD1, key = "TOUCH_PANEL_SETTING", isOn = true),
                    GeneralSetting(id = 0xD2, key = "MULTIPOINT_SETTING", isOn = true)
                ),
                pairedDevices = defaultPairedDevices
            )

            SimulatedSonyProfile.WH_CH720N -> HeadphoneState(
                modelName = "WH-CH720N",
                firmwareVersion = "1.0.9",
                hardwareColorCode = 0x05,
                detectedFinish = HeadphoneFinish.MIDNIGHT_BLUE,
                bluetoothAddress = "AA:BB:CC:11:22:72",
                protocolVersion = MdrProtocolVersion.V2,
                hasTable2 = true,
                t1Functions = setOf(0x12, 0x20, 0x23, 0x25, 0x50, 0x68, 0x69, 0xD2, 0xE1, 0xE2, 0xF4),
                t2Functions = setOf(0x31, 0x32, 0x41),
                battery = BatteryState(level = 85, chargingStatus = ChargingStatus.NOT_CHARGING),
                codec = AudioCodec.AAC,
                connectionPriority = ConnectionPriority.STABLE_CONNECTION,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                equalizer = EqualizerState(availablePresetCodes = defaultEqPresets),
                generalSettings = listOf(
                    GeneralSetting(id = 0xD2, key = "MULTIPOINT_SETTING", isOn = true)
                ),
                pairedDevices = defaultPairedDevices
            )

            SimulatedSonyProfile.WF_1000XM5 -> HeadphoneState(
                modelName = "WF-1000XM5",
                firmwareVersion = "3.3.1",
                hardwareColorCode = 0x0A,
                detectedFinish = HeadphoneFinish.CHAMPAGNE_GOLD,
                bluetoothAddress = "AA:BB:CC:11:22:55",
                protocolVersion = MdrProtocolVersion.V2,
                hasTable2 = true,
                t1Functions = setOf(0x12, 0x21, 0x22, 0x23, 0x25, 0x50, 0x6B, 0x69, 0xD2, 0xE1, 0xE2, 0xF1, 0xF3, 0xFC, 0xFD),
                t2Functions = setOf(0x31, 0x32, 0x41),
                battery = BatteryState(
                    level = 76,
                    chargingStatus = ChargingStatus.NOT_CHARGING,
                    left = BatteryUnit(82, ChargingStatus.NOT_CHARGING),
                    right = BatteryUnit(76, ChargingStatus.NOT_CHARGING),
                    caseBattery = BatteryUnit(65, ChargingStatus.NOT_CHARGING)
                ),
                codec = AudioCodec.LDAC,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                equalizer = EqualizerState(availablePresetCodes = defaultEqPresets),
                assignableSettings = listOf(
                    AssignableSetting(
                        keySide = 0,
                        preset = AssignablePreset.AMBIENT_SOUND_CONTROL,
                        availablePresets = listOf(
                            AssignablePreset.AMBIENT_SOUND_CONTROL,
                            AssignablePreset.PLAYBACK_CONTROL,
                            AssignablePreset.VOLUME_CONTROL,
                            AssignablePreset.NO_FUNCTION
                        )
                    ),
                    AssignableSetting(
                        keySide = 1,
                        preset = AssignablePreset.PLAYBACK_CONTROL,
                        availablePresets = listOf(
                            AssignablePreset.PLAYBACK_CONTROL,
                            AssignablePreset.AMBIENT_SOUND_CONTROL,
                            AssignablePreset.VOLUME_CONTROL,
                            AssignablePreset.NO_FUNCTION
                        )
                    )
                ),
                quickAccessDoubleTap = QuickAccessService(0x01),
                quickAccessTripleTap = QuickAccessService(0x00),
                quickAccessDoubleOptions = listOf(QuickAccessService(0x00), QuickAccessService(0x01)),
                quickAccessTripleOptions = listOf(QuickAccessService(0x00), QuickAccessService(0x01)),
                generalSettings = listOf(
                    GeneralSetting(id = 0xD2, key = "MULTIPOINT_SETTING", isOn = true)
                ),
                pairedDevices = defaultPairedDevices
            )

            SimulatedSonyProfile.WH_1000XM3 -> HeadphoneState(
                modelName = "WH-1000XM3",
                firmwareVersion = "4.5.2",
                hardwareColorCode = 0x01,
                detectedFinish = HeadphoneFinish.OBSIDIAN_BLACK,
                bluetoothAddress = "AA:BB:CC:11:22:30",
                protocolVersion = MdrProtocolVersion.V1,
                hasTable2 = false,
                t1Functions = setOf(0x13, 0x21, 0x24, 0x25, 0x32, 0x51, 0x72, 0x82, 0xC1, 0xD2),
                battery = BatteryState(level = 72, chargingStatus = ChargingStatus.NOT_CHARGING),
                codec = AudioCodec.LDAC,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                equalizer = EqualizerState(availablePresetCodes = defaultEqPresets),
                autoPowerOff = AutoPowerOff.AFTER_5_MIN
            )

            SimulatedSonyProfile.WF_1000XM3 -> HeadphoneState(
                modelName = "WF-1000XM3",
                firmwareVersion = "3.1.2",
                hardwareColorCode = 0x03,
                detectedFinish = HeadphoneFinish.PLATINUM_SILVER,
                bluetoothAddress = "AA:BB:CC:11:22:31",
                protocolVersion = MdrProtocolVersion.V1,
                hasTable2 = false,
                t1Functions = setOf(0x13, 0x22, 0x23, 0x24, 0x25, 0x32, 0x51, 0x72, 0x82, 0xB1, 0xC1, 0xD2),
                battery = BatteryState(
                    level = 68,
                    chargingStatus = ChargingStatus.NOT_CHARGING,
                    left = BatteryUnit(80, ChargingStatus.NOT_CHARGING),
                    right = BatteryUnit(68, ChargingStatus.NOT_CHARGING),
                    caseBattery = BatteryUnit(90, ChargingStatus.NOT_CHARGING)
                ),
                codec = AudioCodec.AAC,
                connectionPriority = ConnectionPriority.STABLE_CONNECTION,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                equalizer = EqualizerState(availablePresetCodes = defaultEqPresets),
                assignableSettings = listOf(
                    AssignableSetting(
                        keySide = 0,
                        preset = AssignablePreset.AMBIENT_SOUND_CONTROL,
                        availablePresets = listOf(
                            AssignablePreset.AMBIENT_SOUND_CONTROL,
                            AssignablePreset.PLAYBACK_CONTROL,
                            AssignablePreset.VOLUME_CONTROL,
                            AssignablePreset.NO_FUNCTION
                        )
                    ),
                    AssignableSetting(
                        keySide = 1,
                        preset = AssignablePreset.PLAYBACK_CONTROL,
                        availablePresets = listOf(
                            AssignablePreset.PLAYBACK_CONTROL,
                            AssignablePreset.AMBIENT_SOUND_CONTROL,
                            AssignablePreset.VOLUME_CONTROL,
                            AssignablePreset.NO_FUNCTION
                        )
                    )
                )
            )

            SimulatedSonyProfile.BOSE_QC_ULTRA -> HeadphoneState(
                modelName = "Bose QC Ultra",
                firmwareVersion = "1.6.7",
                detectedFinish = HeadphoneFinish.OBSIDIAN_BLACK,
                bluetoothAddress = "AA:BB:CC:22:00:01",
                protocolVersion = MdrProtocolVersion.BOSE_BMAP,
                battery = BatteryState(level = 81, chargingStatus = ChargingStatus.NOT_CHARGING),
                codec = AudioCodec.APTX_HD,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                autoPowerOff = AutoPowerOff.AFTER_30_MIN,
                customCapabilities = HeadphoneCapabilities.boseBmap()
            )

            SimulatedSonyProfile.SOUNDCORE_Q45 -> HeadphoneState(
                modelName = "Soundcore Q45",
                firmwareVersion = "01.38",
                detectedFinish = HeadphoneFinish.MIDNIGHT_BLUE,
                bluetoothAddress = "AA:BB:CC:22:00:02",
                protocolVersion = MdrProtocolVersion.SOUNDCORE,
                battery = BatteryState(level = 84, chargingStatus = ChargingStatus.NOT_CHARGING),
                codec = AudioCodec.LDAC,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                equalizer = EqualizerState(
                    bands = List(8) { 0 },
                    bandCount = 8,
                    stepCount = 13,
                    hasClearBass = false
                ),
                customCapabilities = HeadphoneCapabilities.soundcore()
            )

            SimulatedSonyProfile.GALAXY_BUDS2_PRO -> HeadphoneState(
                modelName = "Galaxy Buds2 Pro",
                firmwareVersion = "R510XXU0AXB4",
                detectedFinish = HeadphoneFinish.VIOLET,
                bluetoothAddress = "AA:BB:CC:22:00:03",
                protocolVersion = MdrProtocolVersion.GALAXY_BUDS,
                battery = BatteryState(
                    level = 84,
                    left = BatteryUnit(88, ChargingStatus.NOT_CHARGING),
                    right = BatteryUnit(84, ChargingStatus.NOT_CHARGING),
                    caseBattery = BatteryUnit(72, ChargingStatus.NOT_CHARGING)
                ),
                codec = AudioCodec.AAC,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                customCapabilities = HeadphoneCapabilities.galaxyBuds()
            )

            SimulatedSonyProfile.AIRPODS_PRO_2 -> HeadphoneState(
                modelName = "AirPods Pro 2",
                firmwareVersion = "7B21",
                detectedFinish = HeadphoneFinish.WARM_WHITE,
                bluetoothAddress = "AA:BB:CC:22:00:04",
                protocolVersion = MdrProtocolVersion.AIRPODS_AAP,
                battery = BatteryState(
                    level = 87,
                    left = BatteryUnit(91, ChargingStatus.NOT_CHARGING),
                    right = BatteryUnit(87, ChargingStatus.NOT_CHARGING),
                    caseBattery = BatteryUnit(64, ChargingStatus.NOT_CHARGING)
                ),
                codec = AudioCodec.AAC,
                noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false),
                speakToChat = true,
                wearingDetection = true,
                customCapabilities = HeadphoneCapabilities.airPodsAap(isOverEar = false)
            )
        }
    }
}
