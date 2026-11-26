package com.murmur.headphonecontrol.protocol

/**
 * Pure-function Sony MDR Protocol V1 payload builders and parsers
 * (Table 1: 0x0C only; used by WH-1000XM3, WH-1000XM2, MDR-1000X, WH-H900N, WF-1000XM3, etc.).
 */
object SonyV1Codec {
    /** Classic SPP RFCOMM Service UUID for Sony MDR V1 headphones. */
    const val SERVICE_UUID_V1 = "96CC203E-5068-46AD-B32D-E316F5E069BA"

    // V1 Table 1 command opcodes
    private const val V1_CONNECT_GET_PROTOCOL = 0x00
    private const val V1_CONNECT_RET_PROTOCOL = 0x01
    private const val V1_CONNECT_GET_DEVICE_INFO = 0x04
    private const val V1_CONNECT_RET_DEVICE_INFO = 0x05
    private const val V1_CONNECT_GET_SUPPORT = 0x06
    private const val V1_CONNECT_RET_SUPPORT = 0x07

    private const val V1_COMMON_GET_BATTERY = 0x10
    private const val V1_COMMON_RET_BATTERY = 0x11
    private const val V1_COMMON_NTFY_BATTERY = 0x12
    private const val V1_COMMON_GET_AUDIO_CODEC = 0x14
    private const val V1_COMMON_RET_AUDIO_CODEC = 0x15
    private const val V1_COMMON_NTFY_AUDIO_CODEC = 0x16
    private const val V1_COMMON_SET_POWER_OFF = 0x22

    private const val V1_EQ_GET_CAPABILITY = 0x50
    private const val V1_EQ_RET_CAPABILITY = 0x51
    private const val V1_EQ_GET_PARAM = 0x56
    private const val V1_EQ_RET_PARAM = 0x57
    private const val V1_EQ_SET_PARAM = 0x58
    private const val V1_EQ_NTFY_PARAM = 0x59

    private const val V1_NC_GET_PARAM = 0x66
    private const val V1_NC_RET_PARAM = 0x67
    private const val V1_NC_SET_PARAM = 0x68
    private const val V1_NC_NTFY_PARAM = 0x69

    private const val V1_AUDIO_GET_PARAM = 0x76
    private const val V1_AUDIO_RET_PARAM = 0x77
    private const val V1_AUDIO_SET_PARAM = 0x78
    private const val V1_AUDIO_NTFY_PARAM = 0x79

    private const val V1_SYS_GET_CAPABILITY = 0xA0
    private const val V1_SYS_RET_CAPABILITY = 0xA1
    private const val V1_SYS_GET_PARAM = 0xA6
    private const val V1_SYS_RET_PARAM = 0xA7
    private const val V1_SYS_SET_PARAM = 0xA8
    private const val V1_SYS_NTFY_PARAM = 0xA9

    private const val V1_VG_GET_PARAM = 0xB6
    private const val V1_VG_RET_PARAM = 0xB7
    private const val V1_VG_SET_PARAM = 0xB8
    private const val V1_VG_NTFY_PARAM = 0xB9

    // MARK: - Query Builders

    fun getProtocolInfo(): ByteArray = byteArrayOf(V1_CONNECT_GET_PROTOCOL.toByte(), 0x00)
    fun getModelName(): ByteArray = byteArrayOf(V1_CONNECT_GET_DEVICE_INFO.toByte(), 0x01)
    fun getFirmwareVersion(): ByteArray = byteArrayOf(V1_CONNECT_GET_DEVICE_INFO.toByte(), 0x02)
    fun getSeriesAndColorInfo(): ByteArray = byteArrayOf(V1_CONNECT_GET_DEVICE_INFO.toByte(), 0x03)
    fun getSupportFunctions(): ByteArray = byteArrayOf(V1_CONNECT_GET_SUPPORT.toByte(), 0x00)

    fun getBattery(): ByteArray = byteArrayOf(V1_COMMON_GET_BATTERY.toByte(), 0x00)
    fun getLeftRightBattery(): ByteArray = byteArrayOf(V1_COMMON_GET_BATTERY.toByte(), 0x01)
    fun getCradleBattery(): ByteArray = byteArrayOf(V1_COMMON_GET_BATTERY.toByte(), 0x02)
    fun getCodec(): ByteArray = byteArrayOf(V1_COMMON_GET_AUDIO_CODEC.toByte(), 0x00)

    fun getNoiseControl(subtype: Int = 0x02): ByteArray = byteArrayOf(V1_NC_GET_PARAM.toByte(), subtype.toByte())
    fun getEqCapability(): ByteArray = byteArrayOf(V1_EQ_GET_CAPABILITY.toByte(), 0x01, 0x01)
    fun getEq(): ByteArray = byteArrayOf(V1_EQ_GET_PARAM.toByte(), 0x01)

    fun getConnectionPriority(): ByteArray = byteArrayOf(V1_AUDIO_GET_PARAM.toByte(), 0x01)
    fun getDsee(): ByteArray = byteArrayOf(V1_AUDIO_GET_PARAM.toByte(), 0x02)

    fun getAutoPowerOff(): ByteArray = byteArrayOf(V1_SYS_GET_PARAM.toByte(), 0x01)
    fun getWearingDetection(): ByteArray = byteArrayOf(V1_SYS_GET_PARAM.toByte(), 0x02)
    fun getAssignableSettingsCapability(): ByteArray = byteArrayOf(V1_SYS_GET_CAPABILITY.toByte(), 0x03)
    fun getAssignableSettings(): ByteArray = byteArrayOf(V1_SYS_GET_PARAM.toByte(), 0x03)
    fun getVoiceGuidance(): ByteArray = byteArrayOf(V1_VG_GET_PARAM.toByte(), 0x01)

    // MARK: - Setter Builders

    fun setNoiseControl(state: NoiseControlState, subtype: Int = 0x02): ByteArray {
        val effectByte: Byte = if (state.mode == NoiseControlMode.OFF) 0x00 else 0x01
        if (subtype == 0x01) {
            val ncOnByte: Byte = if (state.mode == NoiseControlMode.NOISE_CANCELLING) 0x01 else 0x00
            return byteArrayOf(V1_NC_SET_PARAM.toByte(), 0x01, effectByte, ncOnByte)
        }
        val ncValue: Byte = if (state.mode == NoiseControlMode.NOISE_CANCELLING) 0x02 else 0x00
        val voiceByte: Byte = if (state.focusOnVoice) 0x01 else 0x00
        val asmAmount: Byte = if (state.mode == NoiseControlMode.AMBIENT_SOUND) {
            state.ambientLevel.coerceIn(1, 20).toByte()
        } else {
            0x00
        }
        return byteArrayOf(
            V1_NC_SET_PARAM.toByte(),
            0x02,
            effectByte,
            0x02, // ncSettingType
            ncValue,
            0x01, // asmSettingType
            voiceByte,
            asmAmount
        )
    }

    fun setEqPreset(presetCode: Int): ByteArray =
        byteArrayOf(V1_EQ_SET_PARAM.toByte(), 0x01, presetCode.toByte(), 0x00)

    fun setEqCustom(
        clearBass: Int,
        bands: List<Int>,
        presetCode: Int = EqualizerPreset.MANUAL.wireByte.toInt() and 0xFF,
        stepCount: Int = 21,
        hasClearBass: Boolean = true
    ): ByteArray {
        val zeroOffset = stepCount / 2
        val maxGain = zeroOffset.coerceAtLeast(1)
        val values = if (hasClearBass) listOf(clearBass) + bands else bands
        val out = ByteArray(4 + values.size)
        out[0] = V1_EQ_SET_PARAM.toByte()
        out[1] = 0x01
        out[2] = presetCode.toByte()
        out[3] = values.size.toByte()
        for (i in values.indices) {
            out[4 + i] = (values[i].coerceIn(-maxGain, maxGain) + zeroOffset).toByte()
        }
        return out
    }

    fun setConnectionPriority(priority: ConnectionPriority): ByteArray =
        byteArrayOf(V1_AUDIO_SET_PARAM.toByte(), 0x01, priority.wireByte)

    fun setDsee(enabled: Boolean): ByteArray =
        byteArrayOf(V1_AUDIO_SET_PARAM.toByte(), 0x02, if (enabled) 0x01 else 0x00)

    fun setAutoPowerOff(mode: AutoPowerOff, lastTimerByte: Byte): ByteArray =
        byteArrayOf(V1_SYS_SET_PARAM.toByte(), 0x01, mode.wireByte, lastTimerByte)

    fun setWearingDetection(enabled: Boolean): ByteArray =
        byteArrayOf(V1_SYS_SET_PARAM.toByte(), 0x02, if (enabled) 0x00 else 0x01)

    fun setAssignableSettings(presets: List<AssignablePreset>): ByteArray {
        val out = ByteArray(3 + presets.size)
        out[0] = V1_SYS_SET_PARAM.toByte()
        out[1] = 0x03
        out[2] = presets.size.toByte()
        for (i in presets.indices) {
            out[3 + i] = presets[i].wireByte
        }
        return out
    }

    fun setVoiceGuidance(enabled: Boolean, languageCode: Int): ByteArray =
        byteArrayOf(V1_VG_SET_PARAM.toByte(), 0x01, if (enabled) 0x00 else 0x01, languageCode.toByte())

    fun powerOffHeadphones(): ByteArray =
        byteArrayOf(V1_COMMON_SET_POWER_OFF.toByte(), 0x00, 0x01)

    // MARK: - Parser

    fun applyTable1Message(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        if (payload.size < 2) return state
        val op = payload[0].toInt() and 0xFF
        val sub = payload[1].toInt() and 0xFF
        val r = V1ByteCursor(payload, 2)

        return when {
            op == V1_CONNECT_RET_PROTOCOL -> {
                state.copy(protocolVersion = MdrProtocolVersion.V1, hasTable2 = false)
            }
            op == V1_CONNECT_RET_DEVICE_INFO && sub == 0x01 -> {
                val name = r.lpString() ?: return state
                state.copy(modelName = name)
            }
            op == V1_CONNECT_RET_DEVICE_INFO && sub == 0x02 -> {
                val fw = r.lpString() ?: return state
                state.copy(firmwareVersion = fw)
            }
            op == V1_CONNECT_RET_DEVICE_INFO && sub == 0x03 -> {
                r.u8() ?: return state // series identifier
                val color = r.u8() ?: return state
                state.copy(
                    hardwareColorCode = color,
                    detectedFinish = HeadphoneFinish.fromSonyColorByte(color)
                )
            }
            op == V1_CONNECT_RET_SUPPORT -> {
                val count = r.u8() ?: return state
                val funcs = HashSet<Int>(count)
                repeat(count) {
                    val fn = r.u8() ?: return state
                    funcs.add(fn)
                }
                state.copy(t1Functions = funcs)
            }
            (op == V1_COMMON_RET_BATTERY || op == V1_COMMON_NTFY_BATTERY) && sub == 0x00 -> {
                val lvl = r.u8() ?: return state
                val chg = r.u8Byte() ?: 0x00
                state.copy(
                    battery = state.battery.copy(
                        level = lvl.coerceIn(0, 100),
                        chargingStatus = ChargingStatus.fromByte(chg)
                    )
                )
            }
            (op == V1_COMMON_RET_BATTERY || op == V1_COMMON_NTFY_BATTERY) && sub == 0x01 -> {
                val leftLvl = r.u8() ?: return state
                val leftChg = r.u8Byte() ?: 0x00
                val rightLvl = r.u8() ?: return state
                val rightChg = r.u8Byte() ?: 0x00
                val leftUnit = if (leftLvl in 0..100) BatteryUnit(leftLvl, ChargingStatus.fromByte(leftChg)) else null
                val rightUnit = if (rightLvl in 0..100) BatteryUnit(rightLvl, ChargingStatus.fromByte(rightChg)) else null
                val combined = state.battery.copy(left = leftUnit, right = rightUnit)
                val overallChg = when {
                    leftUnit?.isCharging == true || rightUnit?.isCharging == true -> ChargingStatus.CHARGING
                    leftUnit?.chargingStatus == ChargingStatus.CHARGED && rightUnit?.chargingStatus == ChargingStatus.CHARGED -> ChargingStatus.CHARGED
                    else -> ChargingStatus.NOT_CHARGING
                }
                state.copy(
                    battery = combined.copy(
                        level = combined.effectiveLevel,
                        chargingStatus = overallChg
                    )
                )
            }
            (op == V1_COMMON_RET_BATTERY || op == V1_COMMON_NTFY_BATTERY) && sub == 0x02 -> {
                val caseLvl = r.u8() ?: return state
                val caseChg = r.u8Byte() ?: 0x00
                val caseUnit = if (caseLvl in 0..100) BatteryUnit(caseLvl, ChargingStatus.fromByte(caseChg)) else null
                state.copy(battery = state.battery.copy(caseBattery = caseUnit))
            }
            (op == V1_COMMON_RET_AUDIO_CODEC || op == V1_COMMON_NTFY_AUDIO_CODEC) && sub == 0x00 -> {
                val code = r.u8Byte() ?: return state
                state.copy(codec = AudioCodec.fromByte(code))
            }
            op == V1_EQ_RET_CAPABILITY && sub == 0x01 -> {
                if (r.remaining < 3) return state
                val bandCountRaw = r.u8() ?: return state
                val stepCount = (r.u8() ?: 21).coerceAtLeast(3)
                val presetCount = r.u8() ?: return state
                val presets = mutableListOf<Int>()
                repeat(presetCount) {
                    val id = r.u8() ?: return@repeat
                    r.lpString()
                    presets.add(id)
                }
                val hasClearBass = bandCountRaw == 6 || bandCountRaw == 11
                val actualBandCount = (if (hasClearBass) bandCountRaw - 1 else bandCountRaw).coerceAtLeast(1)
                val resizedBands = if (state.equalizer.bands.size == actualBandCount) {
                    state.equalizer.bands
                } else {
                    List(actualBandCount) { idx -> state.equalizer.bands.getOrElse(idx) { 0 } }
                }
                state.copy(
                    equalizer = state.equalizer.copy(
                        availablePresetCodes = presets,
                        bandCount = actualBandCount,
                        stepCount = stepCount,
                        hasClearBass = hasClearBass,
                        bands = resizedBands
                    )
                )
            }
            (op == V1_EQ_RET_PARAM || op == V1_EQ_NTFY_PARAM) && sub == 0x01 -> {
                val preset = r.u8() ?: return state
                val count = r.u8() ?: return state
                val zeroOffset = state.equalizer.stepCount / 2
                if (count >= 1 && r.remaining >= count) {
                    val hasCb = when (count) {
                        6, 11 -> true
                        5, 10 -> false
                        else -> state.equalizer.hasClearBass && count > 1
                    }
                    val cb = if (hasCb) (r.u8() ?: zeroOffset) - zeroOffset else 0
                    val actualBandsCount = if (hasCb) count - 1 else count
                    val bands = List(actualBandsCount) { (r.u8() ?: zeroOffset) - zeroOffset }
                    state.copy(
                        equalizer = state.equalizer.copy(
                            presetCode = preset,
                            clearBass = cb,
                            bands = bands,
                            bandCount = actualBandsCount,
                            hasClearBass = hasCb
                        )
                    )
                } else {
                    state.copy(equalizer = state.equalizer.copy(presetCode = preset))
                }
            }
            (op == V1_NC_RET_PARAM || op == V1_NC_NTFY_PARAM) && sub == 0x01 -> {
                val effect = r.u8() == 0x01
                val ncOn = (r.u8() ?: 0) != 0
                val mode = when {
                    !effect -> NoiseControlMode.OFF
                    ncOn -> NoiseControlMode.NOISE_CANCELLING
                    else -> NoiseControlMode.AMBIENT_SOUND
                }
                state.copy(noiseControl = state.noiseControl.copy(mode = mode))
            }
            (op == V1_NC_RET_PARAM || op == V1_NC_NTFY_PARAM) && sub == 0x02 -> {
                if (r.remaining < 6) return state
                val effect = r.u8() == 0x01
                r.u8() // ncSettingType
                val ncValue = r.u8() ?: 0
                r.u8() // asmSettingType
                val asmId = r.u8() ?: 0
                val asmAmount = (r.u8() ?: 0).coerceIn(0, 20)
                val mode = when {
                    !effect -> NoiseControlMode.OFF
                    ncValue != 0 && asmAmount == 0 -> NoiseControlMode.NOISE_CANCELLING
                    else -> NoiseControlMode.AMBIENT_SOUND
                }
                state.copy(
                    noiseControl = NoiseControlState(
                        mode = mode,
                        ambientLevel = if (asmAmount == 0) state.noiseControl.ambientLevel.coerceAtLeast(1) else asmAmount,
                        focusOnVoice = asmId == 0x01
                    )
                )
            }
            (op == V1_AUDIO_RET_PARAM || op == V1_AUDIO_NTFY_PARAM) && sub == 0x01 -> {
                val b = r.u8Byte() ?: return state
                state.copy(connectionPriority = ConnectionPriority.fromByte(b))
            }
            (op == V1_AUDIO_RET_PARAM || op == V1_AUDIO_NTFY_PARAM) && sub == 0x02 -> {
                val on = r.u8() == 0x01
                state.copy(dseeExtreme = on)
            }
            (op == V1_SYS_RET_PARAM || op == V1_SYS_NTFY_PARAM) && sub == 0x01 -> {
                val modeByte = r.u8Byte() ?: return state
                val lastTimer = r.u8Byte() ?: 0x00
                val mode = AutoPowerOff.fromByte(modeByte) ?: state.autoPowerOff
                state.copy(autoPowerOff = mode, autoPowerOffLastTimerByte = lastTimer)
            }
            (op == V1_SYS_RET_PARAM || op == V1_SYS_NTFY_PARAM) && sub == 0x02 -> {
                val on = r.u8() == 0x00
                state.copy(wearingDetection = on)
            }
            op == V1_SYS_RET_CAPABILITY && sub == 0x03 -> {
                val keyCount = r.u8() ?: return state
                val updated = state.assignableSettings.toMutableList()
                for (idx in 0 until keyCount) {
                    val keySide = r.u8() ?: break
                    val defaultPreset = r.u8Byte()?.let { AssignablePreset.fromByte(it) } ?: AssignablePreset.NO_FUNCTION
                    val optCount = r.u8() ?: break
                    val opts = (0 until optCount).mapNotNull {
                        r.u8Byte()?.let { AssignablePreset.fromByte(it) }
                    }.distinct()
                    val existingIdx = updated.indexOfFirst { it.keySide == keySide }
                    if (existingIdx >= 0) {
                        updated[existingIdx] = updated[existingIdx].copy(availablePresets = opts)
                    } else if (idx < updated.size) {
                        updated[idx] = updated[idx].copy(keySide = keySide, availablePresets = opts)
                    } else {
                        updated.add(AssignableSetting(keySide = keySide, preset = defaultPreset, availablePresets = opts))
                    }
                }
                state.copy(assignableSettings = updated.sortedBy { it.keySide })
            }
            (op == V1_SYS_RET_PARAM || op == V1_SYS_NTFY_PARAM) && sub == 0x03 -> {
                val count = r.u8() ?: return state
                val updated = state.assignableSettings.toMutableList()
                for (idx in 0 until count) {
                    val presetByte = r.u8Byte() ?: break
                    val preset = AssignablePreset.fromByte(presetByte)
                    if (idx < updated.size) {
                        updated[idx] = updated[idx].copy(preset = preset)
                    } else {
                        updated.add(AssignableSetting(keySide = idx, preset = preset))
                    }
                }
                state.copy(assignableSettings = updated)
            }
            (op == V1_VG_RET_PARAM || op == V1_VG_NTFY_PARAM) && sub == 0x01 -> {
                val on = r.u8() == 0x00
                val lang = if (r.remaining > 0) r.u8() ?: state.voiceGuidanceLanguageCode else state.voiceGuidanceLanguageCode
                state.copy(voiceGuidanceEnabled = on, voiceGuidanceLanguageCode = lang)
            }
            else -> state
        }
    }
}

private class V1ByteCursor(private val bytes: ByteArray, private var offset: Int = 0) {
    val remaining: Int get() = bytes.size - offset

    fun u8(): Int? {
        if (offset >= bytes.size) return null
        return bytes[offset++].toInt() and 0xFF
    }

    fun u8Byte(): Byte? {
        if (offset >= bytes.size) return null
        return bytes[offset++]
    }

    fun lpString(): String? {
        val len = u8() ?: return null
        if (offset + len > bytes.size) return null
        val s = String(bytes, offset, len, Charsets.UTF_8)
        offset += len
        return s
    }
}
