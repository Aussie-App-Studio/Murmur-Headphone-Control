package com.murmur.headphonecontrol.protocol

/**
 * Alias for multi-model Sony MDR Protocol V2 codec.
 */
typealias SonyV2Codec = Wh1000Xm5Codec

/**
 * Pure-function Sony MDR Protocol V2 payload builders and parsers
 * (Table 1: 0x0C, Table 2: 0x0E) across Sony over-ear and earbud models.
 */
object Wh1000Xm5Codec {
    /** Verified SPP / Serial HPC RFCOMM Service UUID for Sony V2 headphones. */
    const val SERVICE_UUID_V2 = "956C7B26-D49A-4BA8-B03F-B17D393CB6E2"

    // Table 1 command opcodes
    private const val T1_CONNECT_GET_PROTOCOL = 0x00
    private const val T1_CONNECT_RET_PROTOCOL = 0x01
    private const val T1_CONNECT_GET_DEVICE_INFO = 0x04
    private const val T1_CONNECT_RET_DEVICE_INFO = 0x05
    private const val T1_CONNECT_GET_SUPPORT = 0x06
    private const val T1_CONNECT_RET_SUPPORT = 0x07
    private const val T1_COMMON_GET_STATUS = 0x12
    private const val T1_COMMON_RET_STATUS = 0x13
    private const val T1_COMMON_NTFY_STATUS = 0x15
    private const val T1_POWER_GET_STATUS = 0x22
    private const val T1_POWER_RET_STATUS = 0x23
    private const val T1_POWER_SET_STATUS = 0x24
    private const val T1_POWER_NTFY_STATUS = 0x25
    private const val T1_POWER_GET_PARAM = 0x26
    private const val T1_POWER_RET_PARAM = 0x27
    private const val T1_POWER_SET_PARAM = 0x28
    private const val T1_POWER_NTFY_PARAM = 0x29
    private const val T1_EQ_GET_CAPABILITY = 0x50
    private const val T1_EQ_RET_CAPABILITY = 0x51
    private const val T1_EQ_GET_PARAM = 0x56
    private const val T1_EQ_RET_PARAM = 0x57
    private const val T1_EQ_SET_PARAM = 0x58
    private const val T1_EQ_NTFY_PARAM = 0x59
    private const val T1_NC_GET_PARAM = 0x66
    private const val T1_NC_RET_PARAM = 0x67
    private const val T1_NC_SET_PARAM = 0x68
    private const val T1_NC_NTFY_PARAM = 0x69
    private const val T1_ALERT_SET_STATUS = 0x94
    private const val T1_ALERT_SET_PARAM = 0x98
    private const val T1_ALERT_NTFY_PARAM = 0x99
    private const val T1_GS_GET_CAPABILITY = 0xD0
    private const val T1_GS_RET_CAPABILITY = 0xD1
    private const val T1_GS_GET_PARAM = 0xD6
    private const val T1_GS_RET_PARAM = 0xD7
    private const val T1_GS_SET_PARAM = 0xD8
    private const val T1_GS_NTFY_PARAM = 0xD9
    private const val T1_AUDIO_GET_PARAM = 0xE6
    private const val T1_AUDIO_RET_PARAM = 0xE7
    private const val T1_AUDIO_SET_PARAM = 0xE8
    private const val T1_AUDIO_NTFY_PARAM = 0xE9
    private const val T1_SYS_GET_CAPABILITY = 0xF0
    private const val T1_SYS_RET_CAPABILITY = 0xF1
    private const val T1_SYS_GET_PARAM = 0xF6
    private const val T1_SYS_RET_PARAM = 0xF7
    private const val T1_SYS_SET_PARAM = 0xF8
    private const val T1_SYS_NTFY_PARAM = 0xF9
    private const val T1_SYS_GET_EXT_PARAM = 0xFA
    private const val T1_SYS_RET_EXT_PARAM = 0xFB
    private const val T1_SYS_SET_EXT_PARAM = 0xFC
    private const val T1_SYS_NTFY_EXT_PARAM = 0xFD

    // Table 2 command opcodes
    private const val T2_CONNECT_GET_SUPPORT = 0x06
    private const val T2_CONNECT_RET_SUPPORT = 0x07
    private const val T2_PERI_GET_STATUS = 0x32
    private const val T2_PERI_RET_STATUS = 0x33
    private const val T2_PERI_SET_STATUS = 0x34
    private const val T2_PERI_NTFY_STATUS = 0x35
    private const val T2_PERI_GET_PARAM = 0x36
    private const val T2_PERI_RET_PARAM = 0x37
    private const val T2_PERI_SET_PARAM = 0x38
    private const val T2_PERI_NTFY_PARAM = 0x39
    private const val T2_PERI_SET_EXT_PARAM = 0x3C
    private const val T2_PERI_NTFY_EXT_PARAM = 0x3D
    private const val T2_VG_GET_PARAM = 0x46
    private const val T2_VG_RET_PARAM = 0x47
    private const val T2_VG_SET_PARAM = 0x48
    private const val T2_VG_NTFY_PARAM = 0x49

    // MARK: - Query Builders

    fun getProtocolInfo(): ByteArray = byteArrayOf(T1_CONNECT_GET_PROTOCOL.toByte(), 0x00)
    fun getModelName(): ByteArray = byteArrayOf(T1_CONNECT_GET_DEVICE_INFO.toByte(), 0x01)
    fun getFirmwareVersion(): ByteArray = byteArrayOf(T1_CONNECT_GET_DEVICE_INFO.toByte(), 0x02)
    fun getSeriesAndColorInfo(): ByteArray = byteArrayOf(T1_CONNECT_GET_DEVICE_INFO.toByte(), 0x03)
    fun getSupportFunctionsT1(): ByteArray = byteArrayOf(T1_CONNECT_GET_SUPPORT.toByte(), 0x00)
    fun getSupportFunctionsT2(): ByteArray = byteArrayOf(T2_CONNECT_GET_SUPPORT.toByte(), 0x00)
    fun enableAlerts(): ByteArray = byteArrayOf(T1_ALERT_SET_STATUS.toByte(), 0x00, 0x00)

    fun getBattery(): ByteArray = byteArrayOf(T1_POWER_GET_STATUS.toByte(), 0x00)
    fun getLeftRightBattery(): ByteArray = byteArrayOf(T1_POWER_GET_STATUS.toByte(), 0x01)
    fun getCradleBattery(): ByteArray = byteArrayOf(T1_POWER_GET_STATUS.toByte(), 0x02)
    fun getCodec(): ByteArray = byteArrayOf(T1_COMMON_GET_STATUS.toByte(), 0x02)
    fun getNoiseControl(subtype: Int = 0x17): ByteArray = byteArrayOf(T1_NC_GET_PARAM.toByte(), subtype.toByte())
    fun getNcAmbButtonCycle(): ByteArray = byteArrayOf(T1_NC_GET_PARAM.toByte(), 0x30)
    fun getEqCapability(): ByteArray = byteArrayOf(T1_EQ_GET_CAPABILITY.toByte(), 0x00, 0x01)
    fun getEq(): ByteArray = byteArrayOf(T1_EQ_GET_PARAM.toByte(), 0x00)
    fun getDsee(): ByteArray = byteArrayOf(T1_AUDIO_GET_PARAM.toByte(), 0x01)
    fun getConnectionPriority(): ByteArray = byteArrayOf(T1_AUDIO_GET_PARAM.toByte(), 0x00)
    fun getAutoPowerOff(subtype: Int = 0x05): ByteArray = byteArrayOf(T1_POWER_GET_PARAM.toByte(), subtype.toByte())
    fun getWearingDetection(): ByteArray = byteArrayOf(T1_SYS_GET_PARAM.toByte(), 0x01)
    fun getAssignableSettingsCapability(): ByteArray = byteArrayOf(T1_SYS_GET_CAPABILITY.toByte(), 0x03)
    fun getAssignableSettings(): ByteArray = byteArrayOf(T1_SYS_GET_PARAM.toByte(), 0x03)
    fun getVoiceAssistantCapability(): ByteArray = byteArrayOf(T1_SYS_GET_CAPABILITY.toByte(), 0x04)
    fun getVoiceAssistant(): ByteArray = byteArrayOf(T1_SYS_GET_PARAM.toByte(), 0x04)
    fun getSpeakToChat(): ByteArray = byteArrayOf(T1_SYS_GET_PARAM.toByte(), 0x0C)
    fun getSpeakToChatConfig(): ByteArray = byteArrayOf(T1_SYS_GET_EXT_PARAM.toByte(), 0x0C)
    fun getQuickAccessCapability(): ByteArray = byteArrayOf(T1_SYS_GET_CAPABILITY.toByte(), 0x0D)
    fun getQuickAccess(): ByteArray = byteArrayOf(T1_SYS_GET_PARAM.toByte(), 0x0D)
    fun getGeneralSettingCapability(slotId: Int): ByteArray =
        byteArrayOf(T1_GS_GET_CAPABILITY.toByte(), slotId.toByte(), 0x01)
    fun getGeneralSetting(slotId: Int): ByteArray =
        byteArrayOf(T1_GS_GET_PARAM.toByte(), slotId.toByte())

    // Table 2 queries
    fun getVoiceGuidance(): ByteArray = byteArrayOf(T2_VG_GET_PARAM.toByte(), 0x01)
    fun getPairingStatus(): ByteArray = byteArrayOf(T2_PERI_GET_STATUS.toByte(), 0x02)
    fun getPairedDevices(): ByteArray = byteArrayOf(T2_PERI_GET_PARAM.toByte(), 0x02)
    fun getSourceSwitch(): ByteArray = byteArrayOf(T2_PERI_GET_PARAM.toByte(), 0x01)

    // MARK: - Setter Builders

    fun setNoiseControl(
        state: NoiseControlState,
        dragging: Boolean = false,
        subtype: Int = 0x17
    ): ByteArray {
        val effectByte: Byte = if (state.mode == NoiseControlMode.OFF) 0x00 else 0x01
        val voiceByte: Byte = if (state.focusOnVoice) 0x01 else 0x00
        val levelByte: Byte = state.ambientLevel.coerceIn(1, 20).toByte()

        if (subtype == 0x11) {
            val ncValue: Byte = if (state.mode == NoiseControlMode.NOISE_CANCELLING) 0x02 else 0x00
            val asmAmount: Byte = if (state.mode == NoiseControlMode.AMBIENT_SOUND) levelByte else 0x00
            return byteArrayOf(
                T1_NC_SET_PARAM.toByte(),
                0x11,
                effectByte,
                0x02, // ncSettingType
                ncValue,
                0x01, // asmSettingType
                voiceByte,
                asmAmount
            )
        }

        val settledByte: Byte = if (dragging) 0x00 else 0x01
        val typeByte: Byte = if (state.mode == NoiseControlMode.AMBIENT_SOUND) 0x01 else 0x00
        return byteArrayOf(
            T1_NC_SET_PARAM.toByte(),
            0x17,
            settledByte,
            effectByte,
            typeByte,
            voiceByte,
            levelByte
        )
    }

    fun setNcAmbButtonCycle(cycle: NcAmbButtonCycle): ByteArray =
        byteArrayOf(T1_NC_SET_PARAM.toByte(), 0x30, cycle.wireValue)

    fun setEqPreset(presetCode: Int): ByteArray =
        byteArrayOf(T1_EQ_SET_PARAM.toByte(), 0x00, presetCode.toByte(), 0x00)

    fun setEqCustom(
        clearBass: Int,
        bands: List<Int>,
        presetCode: Int = EqualizerPreset.MANUAL.wireByte.toInt() and 0xFF,
        stepCount: Int = 21,
        hasClearBass: Boolean = true
    ): ByteArray {
        val zeroOffset = stepCount / 2
        val maxGain = zeroOffset.coerceAtLeast(1)
        val clamped = if (hasClearBass) {
            listOf(clearBass) + bands
        } else {
            bands
        }
        val out = ByteArray(4 + clamped.size)
        out[0] = T1_EQ_SET_PARAM.toByte()
        out[1] = 0x00
        out[2] = presetCode.toByte()
        out[3] = clamped.size.toByte()
        for (i in clamped.indices) {
            out[4 + i] = (clamped[i].coerceIn(-maxGain, maxGain) + zeroOffset).toByte()
        }
        return out
    }

    fun setDsee(enabled: Boolean): ByteArray =
        byteArrayOf(T1_AUDIO_SET_PARAM.toByte(), 0x01, if (enabled) 0x01 else 0x00)

    fun setConnectionPriority(priority: ConnectionPriority): ByteArray =
        byteArrayOf(T1_AUDIO_SET_PARAM.toByte(), 0x00, priority.wireByte)

    fun setSpeakToChat(enabled: Boolean): ByteArray =
        byteArrayOf(T1_SYS_SET_PARAM.toByte(), 0x0C, if (enabled) 0x00 else 0x01, 0x01)

    fun setSpeakToChatConfig(sensitivity: SpeakToChatSensitivity, timeout: SpeakToChatTimeout): ByteArray =
        byteArrayOf(T1_SYS_SET_EXT_PARAM.toByte(), 0x0C, sensitivity.wireByte, timeout.wireByte)

    fun setWearingDetection(enabled: Boolean): ByteArray =
        byteArrayOf(T1_SYS_SET_PARAM.toByte(), 0x01, if (enabled) 0x00 else 0x01)

    fun setAutoPowerOff(mode: AutoPowerOff, lastTimerByte: Byte, subtype: Int = 0x05): ByteArray =
        byteArrayOf(T1_POWER_SET_PARAM.toByte(), subtype.toByte(), mode.wireByte, lastTimerByte)

    fun setAssignableSettings(presets: List<AssignablePreset>): ByteArray {
        val out = ByteArray(3 + presets.size)
        out[0] = T1_SYS_SET_PARAM.toByte()
        out[1] = 0x03
        out[2] = presets.size.toByte()
        for (i in presets.indices) {
            out[3 + i] = presets[i].wireByte
        }
        return out
    }

    fun setVoiceAssistant(assistant: VoiceAssistant): ByteArray =
        byteArrayOf(T1_SYS_SET_PARAM.toByte(), 0x04, assistant.wireByte)

    fun setQuickAccess(doubleTap: QuickAccessService, tripleTap: QuickAccessService): ByteArray =
        byteArrayOf(T1_SYS_SET_PARAM.toByte(), 0x0D, 0x02, doubleTap.wireByte, tripleTap.wireByte)

    fun setGeneralSetting(slotId: Int, enabled: Boolean): ByteArray =
        byteArrayOf(T1_GS_SET_PARAM.toByte(), slotId.toByte(), 0x00, if (enabled) 0x00 else 0x01)

    fun respondToAlert(messageType: Int, accept: Boolean): ByteArray =
        byteArrayOf(T1_ALERT_SET_PARAM.toByte(), 0x00, messageType.toByte(), if (accept) 0x01 else 0x00)

    fun powerOffHeadphones(): ByteArray =
        byteArrayOf(T1_POWER_SET_STATUS.toByte(), 0x03, 0x01)

    // Table 2 setters
    fun setVoiceGuidance(enabled: Boolean, languageCode: Int): ByteArray =
        byteArrayOf(T2_VG_SET_PARAM.toByte(), 0x01, if (enabled) 0x00 else 0x01, languageCode.toByte())

    fun setPairingMode(enabled: Boolean): ByteArray =
        byteArrayOf(T2_PERI_SET_STATUS.toByte(), 0x02, if (enabled) 0x01 else 0x00, 0x00)

    fun switchAudioSource(macAddress: String): ByteArray =
        byteArrayOf(T2_PERI_SET_EXT_PARAM.toByte(), 0x01) + asciiMacBytes(macAddress)

    enum class DeviceAction(val wireByte: Byte) {
        DISCONNECT(0x00),
        CONNECT(0x01),
        UNPAIR(0x02)
    }

    fun performDeviceAction(action: DeviceAction, macAddress: String): ByteArray =
        byteArrayOf(T2_PERI_SET_EXT_PARAM.toByte(), 0x02, action.wireByte) + asciiMacBytes(macAddress)

    fun setSourceSwitch(enabled: Boolean): ByteArray =
        byteArrayOf(T2_PERI_SET_PARAM.toByte(), 0x01, if (enabled) 0x01 else 0x00)

    private fun asciiMacBytes(address: String): ByteArray {
        val normalized = address.uppercase().replace("-", ":").take(17).padEnd(17, '0')
        return normalized.toByteArray(Charsets.US_ASCII)
    }

    // MARK: - Parsers

    fun applyTable1Message(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        if (payload.size < 2) return state
        val op = payload[0].toInt() and 0xFF
        val sub = payload[1].toInt() and 0xFF
        val r = ByteCursor(payload, 2)

        return when {
            op == T1_CONNECT_RET_PROTOCOL -> {
                if (r.remaining >= 6) {
                    r.skip(4) // 4-byte protocol version
                    r.u8()
                    val t2 = r.u8() == 0x00
                    state.copy(hasTable2 = t2)
                } else state
            }
            op == T1_CONNECT_RET_DEVICE_INFO && sub == 0x01 -> {
                val name = r.lpString() ?: return state
                state.copy(modelName = name)
            }
            op == T1_CONNECT_RET_DEVICE_INFO && sub == 0x02 -> {
                val fw = r.lpString() ?: return state
                state.copy(firmwareVersion = fw)
            }
            op == T1_CONNECT_RET_DEVICE_INFO && sub == 0x03 -> {
                r.u8() ?: return state // series identifier
                val color = r.u8() ?: return state
                state.copy(
                    hardwareColorCode = color,
                    detectedFinish = HeadphoneFinish.fromSonyColorByte(color)
                )
            }
            op == T1_CONNECT_RET_SUPPORT -> {
                val funcs = r.supportFunctionsV2() ?: return state
                state.copy(t1Functions = funcs)
            }
            (op == T1_COMMON_RET_STATUS || op == T1_COMMON_NTFY_STATUS) && sub == 0x02 -> {
                val code = r.u8Byte() ?: return state
                state.copy(codec = AudioCodec.fromByte(code))
            }
            (op == T1_POWER_RET_STATUS || op == T1_POWER_NTFY_STATUS) && sub == 0x00 -> {
                val lvl = r.u8() ?: return state
                val chg = r.u8Byte() ?: 0x00
                state.copy(
                    battery = state.battery.copy(
                        level = lvl.coerceIn(0, 100),
                        chargingStatus = ChargingStatus.fromByte(chg)
                    )
                )
            }
            (op == T1_POWER_RET_STATUS || op == T1_POWER_NTFY_STATUS) && sub == 0x01 -> {
                val leftLvl = r.u8() ?: return state
                val leftChg = r.u8Byte() ?: 0x00
                val rightLvl = r.u8() ?: return state
                val rightChg = r.u8Byte() ?: 0x00
                val leftUnit = if (leftLvl in 0..100) {
                    BatteryUnit(leftLvl, ChargingStatus.fromByte(leftChg))
                } else null
                val rightUnit = if (rightLvl in 0..100) {
                    BatteryUnit(rightLvl, ChargingStatus.fromByte(rightChg))
                } else null
                val combined = state.battery.copy(left = leftUnit, right = rightUnit)
                val effective = combined.effectiveLevel
                val overallChg = when {
                    leftUnit?.isCharging == true || rightUnit?.isCharging == true -> ChargingStatus.CHARGING
                    leftUnit?.chargingStatus == ChargingStatus.CHARGED && rightUnit?.chargingStatus == ChargingStatus.CHARGED -> ChargingStatus.CHARGED
                    else -> ChargingStatus.NOT_CHARGING
                }
                state.copy(
                    battery = combined.copy(
                        level = effective,
                        chargingStatus = overallChg
                    )
                )
            }
            (op == T1_POWER_RET_STATUS || op == T1_POWER_NTFY_STATUS) && sub == 0x02 -> {
                val caseLvl = r.u8() ?: return state
                val caseChg = r.u8Byte() ?: 0x00
                val caseUnit = if (caseLvl in 0..100) {
                    BatteryUnit(caseLvl, ChargingStatus.fromByte(caseChg))
                } else null
                state.copy(battery = state.battery.copy(caseBattery = caseUnit))
            }
            (op == T1_POWER_RET_PARAM || op == T1_POWER_NTFY_PARAM) && (sub == 0x04 || sub == 0x05) -> {
                val modeByte = r.u8Byte() ?: return state
                val lastTimer = r.u8Byte() ?: 0x00
                val mode = AutoPowerOff.fromByte(modeByte) ?: state.autoPowerOff
                state.copy(autoPowerOff = mode, autoPowerOffLastTimerByte = lastTimer)
            }
            op == T1_EQ_RET_CAPABILITY && sub == 0x00 -> {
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
            (op == T1_EQ_RET_PARAM || op == T1_EQ_NTFY_PARAM) && sub == 0x00 -> {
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
            (op == T1_NC_RET_PARAM || op == T1_NC_NTFY_PARAM) && sub == 0x17 -> {
                if (r.remaining < 5) return state
                r.u8() // change status
                val on = r.u8() == 0x01
                val ambient = r.u8() == 0x01
                val voice = r.u8() == 0x01
                val level = (r.u8() ?: 1).coerceIn(0, 20)
                val mode = when {
                    !on -> NoiseControlMode.OFF
                    ambient -> NoiseControlMode.AMBIENT_SOUND
                    else -> NoiseControlMode.NOISE_CANCELLING
                }
                state.copy(
                    noiseControl = NoiseControlState(
                        mode = mode,
                        ambientLevel = if (level == 0) state.noiseControl.ambientLevel.coerceAtLeast(1) else level,
                        focusOnVoice = voice
                    )
                )
            }
            (op == T1_NC_RET_PARAM || op == T1_NC_NTFY_PARAM) && sub == 0x11 -> {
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
            (op == T1_NC_RET_PARAM || op == T1_NC_NTFY_PARAM) && sub == 0x30 -> {
                val cycleByte = r.u8Byte() ?: return state
                val cycle = NcAmbButtonCycle.fromByte(cycleByte) ?: return state
                state.copy(ncAmbButtonCycle = cycle)
            }
            op == T1_ALERT_NTFY_PARAM && sub == 0x00 -> {
                val msgType = r.u8() ?: return state
                val action = r.u8() ?: 0
                state.copy(pendingAlert = HeadsetAlert(messageType = msgType, needsAnswer = action == 0x01))
            }
            op == T1_GS_RET_CAPABILITY -> {
                if (r.remaining < 3) return state
                r.u8() // setting type
                r.u8() // string format
                val key = r.lpString() ?: return state
                val summary = r.lpString() ?: ""
                val updated = state.generalSettings.toMutableList()
                val idx = updated.indexOfFirst { it.id == sub }
                if (idx >= 0) {
                    updated[idx] = updated[idx].copy(key = key, summaryKey = summary)
                } else {
                    updated.add(GeneralSetting(id = sub, key = key, summaryKey = summary, isOn = false))
                    updated.sortBy { it.id }
                }
                state.copy(generalSettings = updated)
            }
            op == T1_GS_RET_PARAM || op == T1_GS_NTFY_PARAM -> {
                if (r.remaining < 2) return state
                r.u8() // setting type
                val isOn = r.u8() == 0x00
                val updated = state.generalSettings.map {
                    if (it.id == sub) it.copy(isOn = isOn) else it
                }
                state.copy(generalSettings = updated)
            }
            (op == T1_AUDIO_RET_PARAM || op == T1_AUDIO_NTFY_PARAM) && sub == 0x00 -> {
                val b = r.u8Byte() ?: return state
                state.copy(connectionPriority = ConnectionPriority.fromByte(b))
            }
            (op == T1_AUDIO_RET_PARAM || op == T1_AUDIO_NTFY_PARAM) && sub == 0x01 -> {
                val on = r.u8() == 0x01
                state.copy(dseeExtreme = on)
            }
            op == T1_SYS_RET_CAPABILITY && sub == 0x03 -> {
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
            op == T1_SYS_RET_CAPABILITY && sub == 0x04 -> {
                r.u8() ?: return state // key type
                val count = r.u8() ?: return state
                val opts = mutableListOf<VoiceAssistant>()
                repeat(count) {
                    val b = r.u8Byte() ?: return@repeat
                    opts.add(VoiceAssistant.fromByte(b))
                }
                state.copy(voiceAssistantOptions = opts.distinct())
            }
            op == T1_SYS_RET_CAPABILITY && sub == 0x0D -> {
                r.u8() ?: return state
                r.u8() ?: return state
                val n = r.u8() ?: return state
                var dbl = state.quickAccessDoubleOptions
                var trp = state.quickAccessTripleOptions
                repeat(n) {
                    val action = r.u8() ?: return@repeat
                    r.u8() // default
                    val count = r.u8() ?: return@repeat
                    val opts = (0 until count).mapNotNull { r.u8Byte()?.let(::QuickAccessService) }
                    if (action == 0x01) dbl = opts
                    if (action == 0x02) trp = opts
                }
                state.copy(quickAccessDoubleOptions = dbl, quickAccessTripleOptions = trp)
            }
            (op == T1_SYS_RET_PARAM || op == T1_SYS_NTFY_PARAM) && sub == 0x01 -> {
                val on = r.u8() == 0x00
                state.copy(wearingDetection = on)
            }
            (op == T1_SYS_RET_PARAM || op == T1_SYS_NTFY_PARAM) && sub == 0x03 -> {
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
            (op == T1_SYS_RET_PARAM || op == T1_SYS_NTFY_PARAM) && sub == 0x04 -> {
                val b = r.u8Byte() ?: return state
                state.copy(voiceAssistant = VoiceAssistant.fromByte(b))
            }
            (op == T1_SYS_RET_PARAM || op == T1_SYS_NTFY_PARAM) && sub == 0x0C -> {
                val on = r.u8() == 0x00
                state.copy(speakToChat = on)
            }
            (op == T1_SYS_RET_EXT_PARAM || op == T1_SYS_NTFY_EXT_PARAM) && sub == 0x0C -> {
                val sens = r.u8Byte()?.let { SpeakToChatSensitivity.fromByte(it) } ?: state.speakToChatSensitivity
                val timeout = r.u8Byte()?.let { SpeakToChatTimeout.fromByte(it) } ?: state.speakToChatTimeout
                state.copy(speakToChatSensitivity = sens, speakToChatTimeout = timeout)
            }
            (op == T1_SYS_RET_PARAM || op == T1_SYS_NTFY_PARAM) && sub == 0x0D -> {
                val count = r.u8() ?: return state
                val dbl = if (count >= 1) r.u8Byte()?.let(::QuickAccessService) ?: state.quickAccessDoubleTap else state.quickAccessDoubleTap
                val trp = if (count >= 2) r.u8Byte()?.let(::QuickAccessService) ?: state.quickAccessTripleTap else state.quickAccessTripleTap
                state.copy(quickAccessDoubleTap = dbl, quickAccessTripleTap = trp)
            }
            else -> state
        }
    }

    fun applyTable2Message(state: HeadphoneState, payload: ByteArray): HeadphoneState {
        if (payload.size < 2) return state
        val op = payload[0].toInt() and 0xFF
        val sub = payload[1].toInt() and 0xFF
        val r = ByteCursor(payload, 2)

        return when {
            op == T2_CONNECT_RET_SUPPORT -> {
                val funcs = r.supportFunctionsV2() ?: return state
                state.copy(t2Functions = funcs)
            }
            (op == T2_VG_RET_PARAM || op == T2_VG_NTFY_PARAM) && sub == 0x01 -> {
                val on = r.u8() == 0x00
                val lang = if (r.remaining > 0) r.u8() ?: state.voiceGuidanceLanguageCode else state.voiceGuidanceLanguageCode
                state.copy(voiceGuidanceEnabled = on, voiceGuidanceLanguageCode = lang)
            }
            (op == T2_PERI_RET_STATUS || op == T2_PERI_NTFY_STATUS) && (sub == 0x00 || sub == 0x02) -> {
                val pairing = r.u8() == 0x01
                state.copy(pairingMode = pairing)
            }
            (op == T2_PERI_RET_PARAM || op == T2_PERI_NTFY_PARAM) && sub == 0x02 -> {
                val n = r.u8() ?: return state
                val raw = mutableListOf<Triple<String, Int, Pair<Int, String>>>()
                repeat(n) {
                    val addr = r.ascii(17) ?: return state
                    val status = r.u8() ?: return state
                    val cod = r.u24() ?: return state
                    val name = r.lpString() ?: return state
                    raw.add(Triple(addr, status, cod to name))
                }
                val playingIdx = r.u8() ?: 0
                val devices = raw.map { (addr, status, codName) ->
                    PairedDevice(
                        address = addr,
                        name = codName.second,
                        isConnected = status != 0,
                        isPlaying = status != 0 && status == playingIdx,
                        classOfDevice = codName.first
                    )
                }
                state.copy(pairedDevices = devices)
            }
            (op == T2_PERI_RET_PARAM || op == T2_PERI_NTFY_PARAM) && sub == 0x01 -> {
                val enabled = (r.u8() ?: 0) != 0
                state.copy(sourceSwitchEnabled = enabled)
            }
            op == T2_PERI_NTFY_EXT_PARAM && sub == 0x01 -> {
                r.u8() ?: return state // result
                val target = r.ascii(17) ?: return state
                val updated = state.pairedDevices.map {
                    it.copy(isPlaying = it.address.equals(target, ignoreCase = true))
                }
                state.copy(pairedDevices = updated)
            }
            else -> state
        }
    }
}

private class ByteCursor(private val bytes: ByteArray, private var offset: Int = 0) {
    val remaining: Int get() = bytes.size - offset

    fun skip(n: Int) {
        offset = (offset + n).coerceAtMost(bytes.size)
    }

    fun u8(): Int? {
        if (offset >= bytes.size) return null
        return bytes[offset++].toInt() and 0xFF
    }

    fun u8Byte(): Byte? {
        if (offset >= bytes.size) return null
        return bytes[offset++]
    }

    fun u24(): Int? {
        if (offset + 3 > bytes.size) return null
        val v = ((bytes[offset].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            (bytes[offset + 2].toInt() and 0xFF)
        offset += 3
        return v
    }

    fun ascii(n: Int): String? {
        if (offset + n > bytes.size) return null
        val s = String(bytes, offset, n, Charsets.US_ASCII)
        offset += n
        return s
    }

    fun lpString(): String? {
        val len = u8() ?: return null
        if (offset + len > bytes.size) return null
        val s = String(bytes, offset, len, Charsets.UTF_8)
        offset += len
        return s
    }

    fun supportFunctionsV2(): Set<Int>? {
        val n = u8() ?: return null
        val out = HashSet<Int>(n)
        repeat(n) {
            val fn = u8() ?: return null
            u8() // priority byte
            out.add(fn)
        }
        return out
    }
}
