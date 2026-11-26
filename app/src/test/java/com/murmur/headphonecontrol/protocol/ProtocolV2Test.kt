package com.murmur.headphonecontrol.protocol

import com.murmur.headphonecontrol.data.PendingOfflineChanges
import com.murmur.headphonecontrol.ui.components.HeadphoneMeshBuilder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class ProtocolV2Test {

    @Test
    fun `frame codec escapes and unescapes special bytes cleanly`() {
        val payload = byteArrayOf(0x3C, 0x3D, 0x3E, 0x58, 0x00, 0xA0.toByte(), 0x3D)
        val original = MdrFrame(MdrDataType.DATA_MDR, sequence = 1, payload = payload)
        val encoded = MdrFrameCodec.encode(original)

        assertEquals(MdrFrameCodec.START_MARKER, encoded.first())
        assertEquals(MdrFrameCodec.END_MARKER, encoded.last())
        // Inner bytes must not contain raw 0x3C or 0x3E
        for (i in 1 until encoded.lastIndex) {
            assertTrue(encoded[i] != MdrFrameCodec.START_MARKER)
            assertTrue(encoded[i] != MdrFrameCodec.END_MARKER)
        }

        val decoded = MdrFrameCodec.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun `stream decoder handles split chunks and drops corrupt frames`() {
        val f1 = MdrFrameCodec.encode(MdrFrame(MdrDataType.DATA_MDR, 0, byteArrayOf(0x22, 0x00)))
        val corrupt = byteArrayOf(0x3E, 0x0C, 0x00, 0x00, 0x00, 0x00, 0x02, 0x99.toByte(), 0x3C)
        val f2 = MdrFrameCodec.encode(MdrFrame(MdrDataType.DATA_MDR_NO2, 1, byteArrayOf(0x36, 0x02)))

        val stream = byteArrayOf(0x00, 0x01) + f1 + corrupt + f2
        val decoder = MdrStreamDecoder()
        val out = mutableListOf<MdrFrame>()
        // Feed 3 bytes at a time
        var idx = 0
        while (idx < stream.size) {
            val end = minOf(stream.size, idx + 3)
            out.addAll(decoder.feed(stream.copyOfRange(idx, end)))
            idx = end
        }

        assertEquals(2, out.size)
        assertArrayEquals(byteArrayOf(0x22, 0x00), out[0].payload)
        assertArrayEquals(byteArrayOf(0x36, 0x02), out[1].payload)
    }

    @Test
    fun `protocol firewall blocks firmware update and factory reset`() {
        val blockedPayloads = listOf(
            byteArrayOf(0x36, 0x00), // firmware update
            byteArrayOf(0xC4.toByte(), 0x00), // log upload
            byteArrayOf(0xF8.toByte(), 0x09, 0x01) // factory reset
        )
        for (payload in blockedPayloads) {
            var threw = false
            try {
                MdrFrameCodec.encode(MdrFrame(MdrDataType.DATA_MDR, 0, payload))
            } catch (_: MdrProtocolException) {
                threw = true
            }
            assertTrue("Firewall should block ${payload.joinToString { "%02x".format(it) }}", threw)
        }
    }

    @Test
    fun `simulated XM5 full handshake and control roundtrip`() = runBlocking {
        val sim = SimulatedXm5Transport()
        val session = MdrArqSession(sim)
        session.connect("AA:BB:CC:11:22:33")

        var state = HeadphoneState()

        val proto = session.query(Wh1000Xm5Codec.getProtocolInfo(), 0x01)
        state = Wh1000Xm5Codec.applyTable1Message(state, proto)
        assertTrue(state.hasTable2)

        val fw = session.query(Wh1000Xm5Codec.getFirmwareVersion(), 0x05, 0x02)
        state = Wh1000Xm5Codec.applyTable1Message(state, fw)
        assertEquals("2.4.1", state.firmwareVersion)

        val batt = session.query(Wh1000Xm5Codec.getBattery(), 0x23, 0x00)
        state = Wh1000Xm5Codec.applyTable1Message(state, batt)
        assertEquals(78, state.battery.level)

        // Switch to Ambient 16 + Focus on Voice
        val ncSet = Wh1000Xm5Codec.setNoiseControl(
            NoiseControlState(NoiseControlMode.AMBIENT_SOUND, ambientLevel = 16, focusOnVoice = true),
            dragging = false
        )
        val ncNtfy = session.query(ncSet, 0x69, 0x17)
        state = Wh1000Xm5Codec.applyTable1Message(state, ncNtfy)
        assertEquals(NoiseControlMode.AMBIENT_SOUND, state.noiseControl.mode)
        assertEquals(16, state.noiseControl.ambientLevel)
        assertTrue(state.noiseControl.focusOnVoice)

        // Custom 5-band EQ + Clear Bass
        val eqNtfy = session.query(Wh1000Xm5Codec.setEqCustom(3, listOf(-2, 0, 2, 4, 1)), 0x59, 0x00)
        state = Wh1000Xm5Codec.applyTable1Message(state, eqNtfy)
        assertEquals(3, state.equalizer.clearBass)
        assertEquals(listOf(-2, 0, 2, 4, 1), state.equalizer.bands)

        // Table 2 Multipoint paired devices & audio source switch
        val pairedReply = session.query(
            Wh1000Xm5Codec.getPairedDevices(),
            0x37,
            0x02,
            table = MdrDataType.DATA_MDR_NO2
        )
        state = Wh1000Xm5Codec.applyTable2Message(state, pairedReply)
        assertEquals(3, state.pairedDevices.size)
        assertTrue(state.pairedDevices.first { it.name == "Pixel 9 Pro" }.isPlaying)

        val switchNtfy = session.query(
            Wh1000Xm5Codec.switchAudioSource("AA:11:BB:22:CC:33"),
            0x3D,
            0x01,
            table = MdrDataType.DATA_MDR_NO2
        )
        state = Wh1000Xm5Codec.applyTable2Message(state, switchNtfy)
        assertFalse(state.pairedDevices.first { it.name == "Pixel 9 Pro" }.isPlaying)
        assertTrue(state.pairedDevices.first { it.name == "MacBook Pro" }.isPlaying)

        session.close()
    }

    @Test
    fun `prioritizeSonyCandidates excludes BLE-only entries and ranks active A2DP XM5 first`() {
        val raw = listOf(
            RawBondedDevice("LE_WH-1000XM5", null, "00:11:22:33:02:5C", deviceType = 2, uuids = emptyList()),
            RawBondedDevice("Car BT", null, "00:11:22:33:00:55", deviceType = 3, uuids = listOf("0000110b-0000-1000-8000-00805f9b34fb")),
            RawBondedDevice("WH-1000XM5", "Gray Sony's", "00:11:22:33:79:3E", deviceType = 3, uuids = listOf(Wh1000Xm5Codec.SERVICE_UUID_V2)),
            RawBondedDevice("WH-1000XM5", "Black XM5s", "00:11:22:33:CC:D1", deviceType = 3, uuids = listOf(Wh1000Xm5Codec.SERVICE_UUID_V2))
        )

        val candidates = AndroidRfcommTransport.prioritizeSonyCandidates(
            bonded = raw,
            connectedAudioAddresses = setOf("00:11:22:33:CC:D1")
        )

        assertEquals(2, candidates.size)
        assertEquals("Black XM5s", candidates[0].name)
        assertTrue(candidates[0].isAudioConnected)
        assertEquals("Gray Sony's", candidates[1].name)
        assertFalse(candidates[1].isAudioConnected)
    }

    @Test
    fun `stream decoder handles concurrent feed and clear without throwing`() {
        val decoder = MdrStreamDecoder()
        val sample = MdrFrameCodec.encode(MdrFrame(MdrDataType.DATA_MDR, 0, byteArrayOf(0x22, 0x00, 0x01, 0x02)))
        val errors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()

        val feeder = Thread {
            runCatching {
                repeat(1500) {
                    decoder.feed(sample)
                }
            }.onFailure { errors.add(it) }
        }
        val clearer = Thread {
            runCatching {
                repeat(1500) {
                    decoder.clear()
                }
            }.onFailure { errors.add(it) }
        }

        feeder.start()
        clearer.start()
        feeder.join()
        clearer.join()

        assertTrue("Concurrent feed/clear threw: $errors", errors.isEmpty())
    }

    @Test
    fun `pending offline changes overlay state track labels and roundtrip json`() {
        val pending = PendingOfflineChanges(
            noiseControl = NoiseControlState(
                mode = NoiseControlMode.AMBIENT_SOUND,
                ambientLevel = 16,
                focusOnVoice = true
            ),
            eqPresetCode = EqualizerPreset.MANUAL.wireByte.toInt() and 0xFF,
            eqClearBass = 4,
            eqBands = listOf(-1, 0, 2, 3, 1),
            touchPanelEnabled = false,
            multipointEnabled = true
        )

        assertFalse(pending.isEmpty)
        assertEquals(4, pending.pendingCount)
        assertEquals(
            listOf("Noise Control", "Equalizer", "Touch Panel", "Multipoint"),
            pending.pendingLabels
        )

        val encoded = Json.encodeToString(pending)
        val decoded = Json.decodeFromString<PendingOfflineChanges>(encoded)
        assertEquals(pending, decoded)

        val base = HeadphoneState(
            noiseControl = NoiseControlState(NoiseControlMode.NOISE_CANCELLING, ambientLevel = 10, focusOnVoice = false),
            generalSettings = listOf(GeneralSetting(id = 0xD1, key = "TOUCH_PANEL_SETTING", isOn = true))
        )
        val overlaid = decoded.applyOverlay(base)

        assertEquals(NoiseControlMode.AMBIENT_SOUND, overlaid.noiseControl.mode)
        assertEquals(16, overlaid.noiseControl.ambientLevel)
        assertTrue(overlaid.noiseControl.focusOnVoice)
        assertEquals(EqualizerPreset.MANUAL.wireByte.toInt() and 0xFF, overlaid.equalizer.presetCode)
        assertEquals(4, overlaid.equalizer.clearBass)
        assertEquals(listOf(-1, 0, 2, 3, 1), overlaid.equalizer.bands)
        assertFalse(overlaid.touchPanelEnabled)
        assertTrue(overlaid.multipointEnabled)
    }

    @Test
    fun `series and color info query parses hardware colorway finish`() {
        assertArrayEquals(byteArrayOf(0x04, 0x03), Wh1000Xm5Codec.getSeriesAndColorInfo())

        val black = Wh1000Xm5Codec.applyTable1Message(HeadphoneState(), byteArrayOf(0x05, 0x03, 0x30, 0x01))
        assertEquals(0x01, black.hardwareColorCode)
        assertEquals(HeadphoneFinish.OBSIDIAN_BLACK, black.detectedFinish)

        val silver = Wh1000Xm5Codec.applyTable1Message(HeadphoneState(), byteArrayOf(0x05, 0x03, 0x30, 0x03))
        assertEquals(HeadphoneFinish.PLATINUM_SILVER, silver.detectedFinish)

        val blue = Wh1000Xm5Codec.applyTable1Message(HeadphoneState(), byteArrayOf(0x05, 0x03, 0x30, 0x05))
        assertEquals(HeadphoneFinish.MIDNIGHT_BLUE, blue.detectedFinish)

        val pink = Wh1000Xm5Codec.applyTable1Message(HeadphoneState(), byteArrayOf(0x05, 0x03, 0x30, 0x06))
        assertEquals(HeadphoneFinish.SMOKY_PINK, pink.detectedFinish)
    }

    @Test
    fun `procedural headphone mesh has valid symmetric geometry and all materials`() {
        val mesh = HeadphoneMeshBuilder.buildXm5Mesh()
        assertTrue("Expected substantial mesh vertices", mesh.vertexCount > 1500)
        assertTrue("Expected triangle index multiple of 3", mesh.indexCount > 3000 && mesh.indexCount % 3 == 0)

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        val materialsSeen = mutableSetOf<Int>()

        for (v in 0 until mesh.vertexCount) {
            val o = v * HeadphoneMeshBuilder.STRIDE_FLOATS
            val px = mesh.vertices[o]
            val py = mesh.vertices[o + 1]
            val pz = mesh.vertices[o + 2]
            val nx = mesh.vertices[o + 3]
            val ny = mesh.vertices[o + 4]
            val nz = mesh.vertices[o + 5]
            val mat = mesh.vertices[o + 6].toInt()

            assertTrue(px.isFinite() && py.isFinite() && pz.isFinite())
            val nLen = sqrt(nx * nx + ny * ny + nz * nz)
            assertTrue("Normal must be unit length, got $nLen", abs(nLen - 1f) < 0.01f)
            if (px < minX) minX = px
            if (px > maxX) maxX = px
            materialsSeen.add(mat)
        }

        for (idx in mesh.indices) {
            assertTrue("Index out of bounds: $idx >= ${mesh.vertexCount}", idx in 0 until mesh.vertexCount)
        }

        assertTrue("Mesh must be left-right symmetric in X (minX=$minX, maxX=$maxX)", abs(minX + maxX) < 0.05f)
        assertEquals(setOf(0, 1, 2, 3), materialsSeen)
    }

    @Test
    fun `noise control mode cycles strictly according to button cycle preference`() {
        assertEquals(NoiseControlMode.AMBIENT_SOUND, NoiseControlMode.NOISE_CANCELLING.nextInCycle(NcAmbButtonCycle.NC_AMBIENT))
        assertEquals(NoiseControlMode.NOISE_CANCELLING, NoiseControlMode.AMBIENT_SOUND.nextInCycle(NcAmbButtonCycle.NC_AMBIENT))
        assertEquals(NoiseControlMode.NOISE_CANCELLING, NoiseControlMode.OFF.nextInCycle(NcAmbButtonCycle.NC_AMBIENT))

        assertEquals(NoiseControlMode.OFF, NoiseControlMode.NOISE_CANCELLING.nextInCycle(NcAmbButtonCycle.NC_OFF))
        assertEquals(NoiseControlMode.NOISE_CANCELLING, NoiseControlMode.OFF.nextInCycle(NcAmbButtonCycle.NC_OFF))

        assertEquals(NoiseControlMode.OFF, NoiseControlMode.AMBIENT_SOUND.nextInCycle(NcAmbButtonCycle.AMBIENT_OFF))
        assertEquals(NoiseControlMode.AMBIENT_SOUND, NoiseControlMode.OFF.nextInCycle(NcAmbButtonCycle.AMBIENT_OFF))

        assertEquals(NoiseControlMode.AMBIENT_SOUND, NoiseControlMode.NOISE_CANCELLING.nextInCycle(NcAmbButtonCycle.NC_AMBIENT_OFF))
        assertEquals(NoiseControlMode.OFF, NoiseControlMode.AMBIENT_SOUND.nextInCycle(NcAmbButtonCycle.NC_AMBIENT_OFF))
        assertEquals(NoiseControlMode.NOISE_CANCELLING, NoiseControlMode.OFF.nextInCycle(NcAmbButtonCycle.NC_AMBIENT_OFF))
    }

    @Test
    fun `prioritizeSonyCandidates discovers multiple Sony V2 models while filtering BLE`() {
        val raw = listOf(
            RawBondedDevice("LE_WF-1000XM5", null, "00:11:22:33:01:01", deviceType = 2, uuids = emptyList()),
            RawBondedDevice("WH-CH720N", null, "00:11:22:33:01:02", deviceType = 3, uuids = listOf(Wh1000Xm5Codec.SERVICE_UUID_V2)),
            RawBondedDevice("ULT WEAR", null, "00:11:22:33:01:03", deviceType = 3, uuids = emptyList()),
            RawBondedDevice("WF-1000XM5", "My Buds", "00:11:22:33:01:04", deviceType = 3, uuids = listOf(Wh1000Xm5Codec.SERVICE_UUID_V2)),
            RawBondedDevice("LinkBuds S", null, "00:11:22:33:01:05", deviceType = 3, uuids = emptyList())
        )

        val candidates = AndroidRfcommTransport.prioritizeSonyCandidates(
            bonded = raw,
            connectedAudioAddresses = setOf("00:11:22:33:01:04")
        )

        assertEquals(4, candidates.size)
        assertEquals("My Buds", candidates[0].name)
        assertTrue(candidates[0].isAudioConnected)
    }

    @Test
    fun `simulated XM4 uses subtype 0x11 noise control roundtrip`() = runBlocking {
        val sim = SimulatedXm5Transport(SimulatedSonyProfile.WH_1000XM4)
        val session = MdrArqSession(sim)
        session.connect(sim.state.bluetoothAddress)

        var state = HeadphoneState()
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getModelName(), 0x05, 0x01))
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getSupportFunctionsT1(), 0x07, 0x00))

        assertEquals("WH-1000XM4", state.modelName)
        assertEquals(0x11, state.capabilities.ncControlSubtype)
        assertFalse(state.capabilities.supportsQuickAccess)

        val ncCmd = Wh1000Xm5Codec.setNoiseControl(
            NoiseControlState(NoiseControlMode.AMBIENT_SOUND, ambientLevel = 15, focusOnVoice = true),
            subtype = state.capabilities.ncControlSubtype
        )
        assertEquals(0x11.toByte(), ncCmd[1])
        val ntfy = session.query(ncCmd, 0x69, 0x11)
        state = Wh1000Xm5Codec.applyTable1Message(state, ntfy)
        assertEquals(NoiseControlMode.AMBIENT_SOUND, state.noiseControl.mode)
        assertEquals(15, state.noiseControl.ambientLevel)
        assertTrue(state.noiseControl.focusOnVoice)

        session.close()
    }

    @Test
    fun `CH720N capabilities gate unsupported XM5 features cleanly`() = runBlocking {
        val sim = SimulatedXm5Transport(SimulatedSonyProfile.WH_CH720N)
        val session = MdrArqSession(sim)
        session.connect(sim.state.bluetoothAddress)

        var state = HeadphoneState()
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getModelName(), 0x05, 0x01))
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getSupportFunctionsT1(), 0x07, 0x00))
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getGeneralSettingCapability(0xD2), 0xD1, 0xD2))

        val caps = state.capabilities
        assertEquals(HeadphoneFormFactor.OVER_EAR, state.formFactor)
        assertTrue(caps.supportsNoiseControl)
        assertTrue(caps.supportsEqualizer)
        assertTrue(caps.supportsMultipoint)
        assertFalse(caps.supportsSpeakToChat)
        assertFalse(caps.supportsWearingDetection)
        assertFalse(caps.supportsQuickAccess)
        assertFalse(caps.supportsTouchPanel)

        session.close()
    }

    @Test
    fun `WF-1000XM5 dual battery, case battery, and assignable settings roundtrip`() = runBlocking {
        val sim = SimulatedXm5Transport(SimulatedSonyProfile.WF_1000XM5)
        val session = MdrArqSession(sim)
        session.connect(sim.state.bluetoothAddress)

        var state = HeadphoneState()
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getModelName(), 0x05, 0x01))
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getSupportFunctionsT1(), 0x07, 0x00))

        assertEquals(HeadphoneFormFactor.EARBUDS, state.formFactor)
        assertTrue(state.capabilities.supportsDualBattery)
        assertTrue(state.capabilities.supportsCaseBattery)
        assertTrue(state.capabilities.supportsAssignableSettings)

        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getLeftRightBattery(), 0x23, 0x01))
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getCradleBattery(), 0x23, 0x02))
        assertEquals(82, state.battery.left?.level)
        assertEquals(76, state.battery.right?.level)
        assertEquals(65, state.battery.caseBattery?.level)
        assertEquals(76, state.battery.effectiveLevel)

        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getAssignableSettingsCapability(), 0xF1, 0x03))
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(Wh1000Xm5Codec.getAssignableSettings(), 0xF7, 0x03))
        assertEquals(2, state.assignableSettings.size)
        assertEquals(AssignablePreset.AMBIENT_SOUND_CONTROL, state.assignableSettings[0].preset)

        val setAssign = Wh1000Xm5Codec.setAssignableSettings(listOf(AssignablePreset.VOLUME_CONTROL, AssignablePreset.PLAYBACK_CONTROL))
        state = Wh1000Xm5Codec.applyTable1Message(state, session.query(setAssign, 0xF9, 0x03))
        assertEquals(AssignablePreset.VOLUME_CONTROL, state.assignableSettings[0].preset)
        assertEquals(AssignablePreset.PLAYBACK_CONTROL, state.assignableSettings[1].preset)

        session.close()
    }

    @Test
    fun `dynamic 10-band EQ capability and custom values parse without Clear Bass`() {
        val capPayload = byteArrayOf(0x51, 0x00, 10, 13, 0x01, 0x00, 0x00) // 10 bands, 13 steps (-6..+6), 1 preset
        var state = Wh1000Xm5Codec.applyTable1Message(HeadphoneState(), capPayload)
        assertEquals(10, state.equalizer.bandCount)
        assertEquals(13, state.equalizer.stepCount)
        assertFalse(state.equalizer.hasClearBass)
        assertEquals(6, state.equalizer.maxGain)
        assertEquals(-6, state.equalizer.minGain)

        val tenBands = listOf(-3, -1, 0, 2, 4, 3, 1, 0, -2, 2)
        val setPayload = Wh1000Xm5Codec.setEqCustom(0, tenBands, stepCount = 13, hasClearBass = false)
        assertEquals(14, setPayload.size) // op + sub + preset + count(10) + 10 bands

        val paramReply = byteArrayOf(0x57, 0x00, 0xA0.toByte(), 10) +
            tenBands.map { (it + 6).toByte() }.toByteArray()
        state = Wh1000Xm5Codec.applyTable1Message(state, paramReply)
        assertEquals(tenBands, state.equalizer.bands)
        assertFalse(state.equalizer.hasClearBass)
    }

    @Test
    fun `expanded color byte mapping covers Sony finishes`() {
        assertEquals(HeadphoneFinish.CRIMSON_RED, HeadphoneFinish.fromSonyColorByte(0x04))
        assertEquals(HeadphoneFinish.WARM_WHITE, HeadphoneFinish.fromSonyColorByte(0x07))
        assertEquals(HeadphoneFinish.FOREST_GRAY, HeadphoneFinish.fromSonyColorByte(0x08))
        assertEquals(HeadphoneFinish.CHAMPAGNE_GOLD, HeadphoneFinish.fromSonyColorByte(0x0A))
        assertEquals(HeadphoneFinish.VIOLET, HeadphoneFinish.fromSonyColorByte(0x0C))
    }

    @Test
    fun `procedural earbuds mesh has valid symmetric geometry and all materials`() {
        val mesh = HeadphoneMeshBuilder.buildEarbudsMesh()
        assertTrue("Expected substantial earbuds vertices", mesh.vertexCount > 1000)
        assertTrue("Expected triangle index multiple of 3", mesh.indexCount > 2000 && mesh.indexCount % 3 == 0)

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        val materialsSeen = mutableSetOf<Int>()

        for (v in 0 until mesh.vertexCount) {
            val o = v * HeadphoneMeshBuilder.STRIDE_FLOATS
            val px = mesh.vertices[o]
            val py = mesh.vertices[o + 1]
            val pz = mesh.vertices[o + 2]
            val nx = mesh.vertices[o + 3]
            val ny = mesh.vertices[o + 4]
            val nz = mesh.vertices[o + 5]
            val mat = mesh.vertices[o + 6].toInt()

            assertTrue(px.isFinite() && py.isFinite() && pz.isFinite())
            val nLen = sqrt(nx * nx + ny * ny + nz * nz)
            assertTrue("Normal must be unit length, got $nLen", abs(nLen - 1f) < 0.01f)
            if (px < minX) minX = px
            if (px > maxX) maxX = px
            materialsSeen.add(mat)
        }

        for (idx in mesh.indices) {
            assertTrue("Index out of bounds: $idx >= ${mesh.vertexCount}", idx in 0 until mesh.vertexCount)
        }

        assertTrue("Earbuds mesh must be left-right symmetric in X (minX=$minX, maxX=$maxX)", abs(minX + maxX) < 0.05f)
        assertEquals(setOf(0, 1, 2, 3), materialsSeen)
    }
}
