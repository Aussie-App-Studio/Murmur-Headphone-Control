package com.murmur.headphonecontrol.protocol

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolV1Test {

    @Test
    fun `prioritizeSonyCandidates discovers V1 models, excludes LE entries, and sets V1 preferredProtocols`() {
        val raw = listOf(
            RawBondedDevice("LE_WH-1000XM3", null, "00:11:22:33:01:00", deviceType = 2, uuids = emptyList()),
            RawBondedDevice("LE_WF-1000XM3", "LE_WF-1000XM3", "00:11:22:33:01:01", deviceType = 3, uuids = emptyList()),
            RawBondedDevice("WH-1000XM3", null, "00:11:22:33:01:02", deviceType = 3, uuids = listOf(SonyV1Codec.SERVICE_UUID_V1)),
            RawBondedDevice("WF-1000XM3", "My WF-1000XM3", "00:11:22:33:01:03", deviceType = 3, uuids = listOf(SonyV1Codec.SERVICE_UUID_V1)),
            RawBondedDevice("MDR-1000X", null, "00:11:22:33:01:04", deviceType = 1, uuids = emptyList()),
            RawBondedDevice("WH-H900N", null, "00:11:22:33:01:05", deviceType = 1, uuids = emptyList()),
            RawBondedDevice("Random Speaker", null, "00:11:22:33:01:99", deviceType = 1, uuids = listOf("0000110b-0000-1000-8000-00805f9b34fb"))
        )

        val candidates = AndroidRfcommTransport.prioritizeSonyCandidates(
            bonded = raw,
            connectedAudioAddresses = setOf("00:11:22:33:01:02")
        )

        assertEquals(4, candidates.size)
        assertTrue(candidates.none { it.name.startsWith("LE_", ignoreCase = true) })

        val xm3 = candidates[0]
        assertEquals("WH-1000XM3", xm3.name)
        assertTrue(xm3.isAudioConnected)
        assertTrue(xm3.hasV1Uuid)
        assertFalse(xm3.hasSonyServiceUuid)
        assertEquals(listOf(MdrProtocolVersion.V1), xm3.preferredProtocols)

        val wf3 = candidates.first { it.address == "00:11:22:33:01:03" }
        assertEquals("My WF-1000XM3", wf3.name)
        assertTrue(wf3.hasV1Uuid)
        assertEquals(listOf(MdrProtocolVersion.V1), wf3.preferredProtocols)

        val mdr1000x = candidates.first { it.name == "MDR-1000X" }
        assertFalse(mdr1000x.hasV1Uuid)
        assertEquals(listOf(MdrProtocolVersion.V2, MdrProtocolVersion.V1), mdr1000x.preferredProtocols)

        val h900n = candidates.first { it.name == "WH-H900N" }
        assertFalse(h900n.hasV1Uuid)
        assertEquals(listOf(MdrProtocolVersion.V2, MdrProtocolVersion.V1), h900n.preferredProtocols)
    }

    @Test
    fun `simulated WH-1000XM3 V1 full handshake and control roundtrip`() = runBlocking {
        val sim = SimulatedXm5Transport(SimulatedSonyProfile.WH_1000XM3)
        val session = MdrArqSession(sim)
        session.connect(sim.state.bluetoothAddress)

        var state = HeadphoneState(bluetoothAddress = sim.state.bluetoothAddress)

        // Protocol info -> 0x01 sets V1 and hasTable2 == false
        val protoReply = session.query(SonyV1Codec.getProtocolInfo(), 0x01)
        state = SonyV1Codec.applyTable1Message(state, protoReply)
        assertEquals(MdrProtocolVersion.V1, state.protocolVersion)
        assertFalse(state.hasTable2)

        // Device info & 1-byte support functions
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getModelName(), 0x05, 0x01))
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getFirmwareVersion(), 0x05, 0x02))
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getSeriesAndColorInfo(), 0x05, 0x03))

        val supportReply = session.query(SonyV1Codec.getSupportFunctions(), 0x07, 0x00)
        // V1 support functions encode 1 byte per function: [0x07, 0x00, count, fn1, fn2, ...]
        assertEquals(3 + (supportReply[2].toInt() and 0xFF), supportReply.size)
        state = SonyV1Codec.applyTable1Message(state, supportReply)

        assertEquals("WH-1000XM3", state.modelName)
        assertEquals("4.5.2", state.firmwareVersion)
        assertEquals(0x01, state.hardwareColorCode)
        assertEquals(HeadphoneFinish.OBSIDIAN_BLACK, state.detectedFinish)
        assertEquals(HeadphoneFormFactor.OVER_EAR, state.formFactor)

        // Capability gating for V1 over-ear
        val caps = state.capabilities
        assertTrue(caps.supportsSingleBattery)
        assertTrue(caps.supportsNoiseControl)
        assertEquals(0x02, caps.ncControlSubtype)
        assertTrue(caps.supportsEqualizer)
        assertTrue(caps.supportsDsee)
        assertTrue(caps.supportsConnectionPriority)
        assertTrue(caps.supportsAutoPowerOff)
        assertEquals(0x01, caps.autoPowerOffSubtype)
        assertTrue(caps.supportsWearingDetection)
        assertTrue(caps.supportsVoiceGuidance)

        assertFalse(caps.supportsSpeakToChat)
        assertFalse(caps.supportsQuickAccess)
        assertFalse(caps.supportsMultipoint)
        assertFalse(caps.supportsTouchPanel)
        assertFalse(caps.supportsPairedDevices)
        assertFalse(caps.supportsNcAmbButtonCycle)
        assertFalse(caps.supportsVoiceAssistant)

        // Battery (0x10 0x00 -> 0x11 0x00)
        val battCmd = SonyV1Codec.getBattery()
        assertArrayEquals(byteArrayOf(0x10, 0x00), battCmd)
        state = SonyV1Codec.applyTable1Message(state, session.query(battCmd, 0x11, 0x00))
        assertEquals(72, state.battery.level)
        assertEquals(ChargingStatus.NOT_CHARGING, state.battery.chargingStatus)

        // Codec (0x14 0x00 -> 0x15 0x00)
        val codecCmd = SonyV1Codec.getCodec()
        assertArrayEquals(byteArrayOf(0x14, 0x00), codecCmd)
        state = SonyV1Codec.applyTable1Message(state, session.query(codecCmd, 0x15, 0x00))
        assertEquals(AudioCodec.LDAC, state.codec)

        // NC/ASM 0x02 (setNoiseControl -> 0x69 0x02)
        val ncSet = SonyV1Codec.setNoiseControl(
            NoiseControlState(NoiseControlMode.AMBIENT_SOUND, ambientLevel = 14, focusOnVoice = true),
            subtype = caps.ncControlSubtype
        )
        assertEquals(0x68.toByte(), ncSet[0])
        assertEquals(0x02.toByte(), ncSet[1])
        state = SonyV1Codec.applyTable1Message(state, session.query(ncSet, 0x69, 0x02))
        assertEquals(NoiseControlMode.AMBIENT_SOUND, state.noiseControl.mode)
        assertEquals(14, state.noiseControl.ambientLevel)
        assertTrue(state.noiseControl.focusOnVoice)

        // EQ 0x01 (setEqCustom -> 0x59 0x01)
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getEqCapability(), 0x51, 0x01))
        val eqSet = SonyV1Codec.setEqCustom(clearBass = 3, bands = listOf(-2, 0, 2, 4, 1))
        assertEquals(0x58.toByte(), eqSet[0])
        assertEquals(0x01.toByte(), eqSet[1])
        state = SonyV1Codec.applyTable1Message(state, session.query(eqSet, 0x59, 0x01))
        assertEquals(EqualizerPreset.MANUAL.wireByte.toInt() and 0xFF, state.equalizer.presetCode)
        assertEquals(3, state.equalizer.clearBass)
        assertEquals(listOf(-2, 0, 2, 4, 1), state.equalizer.bands)

        // DSEE HX (0x78 0x02 -> 0x79 0x02)
        val dseeSet = SonyV1Codec.setDsee(true)
        assertArrayEquals(byteArrayOf(0x78, 0x02, 0x01), dseeSet)
        state = SonyV1Codec.applyTable1Message(state, session.query(dseeSet, 0x79, 0x02))
        assertTrue(state.dseeExtreme)

        // Connection Priority (0x78 0x01 -> 0x79 0x01)
        val prioSet = SonyV1Codec.setConnectionPriority(ConnectionPriority.STABLE_CONNECTION)
        assertArrayEquals(byteArrayOf(0x78, 0x01, 0x01), prioSet)
        state = SonyV1Codec.applyTable1Message(state, session.query(prioSet, 0x79, 0x01))
        assertEquals(ConnectionPriority.STABLE_CONNECTION, state.connectionPriority)

        // Auto Power-Off (0xA8 0x01 -> 0xA9 0x01)
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getAutoPowerOff(), 0xA7, 0x01))
        assertEquals(AutoPowerOff.AFTER_5_MIN, state.autoPowerOff)
        val apoSet = SonyV1Codec.setAutoPowerOff(AutoPowerOff.AFTER_30_MIN, state.autoPowerOffLastTimerByte)
        assertEquals(0xA8.toByte(), apoSet[0])
        assertEquals(0x01.toByte(), apoSet[1])
        state = SonyV1Codec.applyTable1Message(state, session.query(apoSet, 0xA9, 0x01))
        assertEquals(AutoPowerOff.AFTER_30_MIN, state.autoPowerOff)

        // Voice Guidance (0xB8 0x01 -> 0xB9 0x01)
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getVoiceGuidance(), 0xB7, 0x01))
        assertTrue(state.voiceGuidanceEnabled)
        val vgSet = SonyV1Codec.setVoiceGuidance(enabled = false, languageCode = state.voiceGuidanceLanguageCode)
        assertEquals(0xB8.toByte(), vgSet[0])
        assertEquals(0x01.toByte(), vgSet[1])
        state = SonyV1Codec.applyTable1Message(state, session.query(vgSet, 0xB9, 0x01))
        assertFalse(state.voiceGuidanceEnabled)

        // Power Off (0x22 0x00 0x01 closes transport)
        val powerOffCmd = SonyV1Codec.powerOffHeadphones()
        assertArrayEquals(byteArrayOf(0x22, 0x00, 0x01), powerOffCmd)
        assertTrue(sim.isConnected)
        runCatching { session.send(powerOffCmd) }
        assertFalse(sim.isConnected)

        session.close()
    }

    @Test
    fun `simulated WF-1000XM3 V1 earbuds battery and assignable settings roundtrip`() = runBlocking {
        val sim = SimulatedXm5Transport(SimulatedSonyProfile.WF_1000XM3)
        val session = MdrArqSession(sim)
        session.connect(sim.state.bluetoothAddress)

        var state = HeadphoneState(bluetoothAddress = sim.state.bluetoothAddress)

        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getProtocolInfo(), 0x01))
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getModelName(), 0x05, 0x01))
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getFirmwareVersion(), 0x05, 0x02))
        state = SonyV1Codec.applyTable1Message(state, session.query(SonyV1Codec.getSupportFunctions(), 0x07, 0x00))

        assertEquals(MdrProtocolVersion.V1, state.protocolVersion)
        assertFalse(state.hasTable2)
        assertEquals("WF-1000XM3", state.modelName)
        assertEquals(HeadphoneFormFactor.EARBUDS, state.formFactor)
        assertTrue(state.capabilities.supportsDualBattery)
        assertTrue(state.capabilities.supportsCaseBattery)
        assertTrue(state.capabilities.supportsAssignableSettings)

        // L/R battery (0x10 0x01 -> 0x11 0x01)
        val lrCmd = SonyV1Codec.getLeftRightBattery()
        assertArrayEquals(byteArrayOf(0x10, 0x01), lrCmd)
        state = SonyV1Codec.applyTable1Message(state, session.query(lrCmd, 0x11, 0x01))
        assertEquals(80, state.battery.left?.level)
        assertEquals(68, state.battery.right?.level)
        assertEquals(68, state.battery.effectiveLevel)

        // Cradle battery (0x10 0x02 -> 0x11 0x02)
        val cradleCmd = SonyV1Codec.getCradleBattery()
        assertArrayEquals(byteArrayOf(0x10, 0x02), cradleCmd)
        state = SonyV1Codec.applyTable1Message(state, session.query(cradleCmd, 0x11, 0x02))
        assertEquals(90, state.battery.caseBattery?.level)

        // Assignable settings (0xA0 0x03, 0xA6 0x03, 0xA8 0x03 -> 0xA9 0x03)
        val assignCapCmd = SonyV1Codec.getAssignableSettingsCapability()
        assertArrayEquals(byteArrayOf(0xA0.toByte(), 0x03), assignCapCmd)
        state = SonyV1Codec.applyTable1Message(state, session.query(assignCapCmd, 0xA1, 0x03))

        val assignGetCmd = SonyV1Codec.getAssignableSettings()
        assertArrayEquals(byteArrayOf(0xA6.toByte(), 0x03), assignGetCmd)
        state = SonyV1Codec.applyTable1Message(state, session.query(assignGetCmd, 0xA7, 0x03))
        assertEquals(2, state.assignableSettings.size)
        assertEquals(AssignablePreset.AMBIENT_SOUND_CONTROL, state.assignableSettings[0].preset)
        assertEquals(AssignablePreset.PLAYBACK_CONTROL, state.assignableSettings[1].preset)

        val assignSetCmd = SonyV1Codec.setAssignableSettings(
            listOf(AssignablePreset.VOLUME_CONTROL, AssignablePreset.NO_FUNCTION)
        )
        assertEquals(0xA8.toByte(), assignSetCmd[0])
        assertEquals(0x03.toByte(), assignSetCmd[1])
        state = SonyV1Codec.applyTable1Message(state, session.query(assignSetCmd, 0xA9, 0x03))
        assertEquals(AssignablePreset.VOLUME_CONTROL, state.assignableSettings[0].preset)
        assertEquals(AssignablePreset.NO_FUNCTION, state.assignableSettings[1].preset)

        session.close()
    }

    @Test
    fun `protocol firewall allows all V1 query and setter payloads`() {
        val v1Payloads = listOf(
            // Queries
            SonyV1Codec.getProtocolInfo(),
            SonyV1Codec.getModelName(),
            SonyV1Codec.getFirmwareVersion(),
            SonyV1Codec.getSeriesAndColorInfo(),
            SonyV1Codec.getSupportFunctions(),
            SonyV1Codec.getBattery(),
            SonyV1Codec.getLeftRightBattery(),
            SonyV1Codec.getCradleBattery(),
            SonyV1Codec.getCodec(),
            SonyV1Codec.getNoiseControl(0x01),
            SonyV1Codec.getNoiseControl(0x02),
            SonyV1Codec.getEqCapability(),
            SonyV1Codec.getEq(),
            SonyV1Codec.getConnectionPriority(),
            SonyV1Codec.getDsee(),
            SonyV1Codec.getAutoPowerOff(),
            SonyV1Codec.getWearingDetection(),
            SonyV1Codec.getAssignableSettingsCapability(),
            SonyV1Codec.getAssignableSettings(),
            SonyV1Codec.getVoiceGuidance(),
            // Setters
            SonyV1Codec.setNoiseControl(NoiseControlState(NoiseControlMode.NOISE_CANCELLING, 10, false), subtype = 0x01),
            SonyV1Codec.setNoiseControl(NoiseControlState(NoiseControlMode.AMBIENT_SOUND, 15, true), subtype = 0x02),
            SonyV1Codec.setEqPreset(EqualizerPreset.BRIGHT.wireByte.toInt() and 0xFF),
            SonyV1Codec.setEqCustom(clearBass = 2, bands = listOf(-1, 0, 1, 2, 3)),
            SonyV1Codec.setConnectionPriority(ConnectionPriority.SOUND_QUALITY),
            SonyV1Codec.setDsee(true),
            SonyV1Codec.setAutoPowerOff(AutoPowerOff.AFTER_30_MIN, 0x01),
            SonyV1Codec.setWearingDetection(true),
            SonyV1Codec.setAssignableSettings(listOf(AssignablePreset.AMBIENT_SOUND_CONTROL, AssignablePreset.PLAYBACK_CONTROL)),
            SonyV1Codec.setVoiceGuidance(enabled = true, languageCode = 0x01),
            SonyV1Codec.powerOffHeadphones()
        )

        for (payload in v1Payloads) {
            val encoded = MdrFrameCodec.encode(MdrFrame(MdrDataType.DATA_MDR, 0, payload))
            val decoded = MdrFrameCodec.decode(encoded)
            assertArrayEquals(payload, decoded.payload)
        }
    }
}
