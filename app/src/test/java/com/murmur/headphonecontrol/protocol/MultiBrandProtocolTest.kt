package com.murmur.headphonecontrol.protocol

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBrandProtocolTest {

    // -------------------------------------------------------------------------
    // 1. Bose BMAP codec & session
    // -------------------------------------------------------------------------

    @Test
    fun `bose bmap codec encode and stream decoder feed across split chunks`() {
        val fwFrame = BoseBmapFrame(
            block = BoseBmapCodec.BLOCK_PRODUCT_INFO,
            func = BoseBmapCodec.FUNC_FIRMWARE_VERSION,
            op = BoseBmapCodec.OP_STATUS,
            payload = "1.6.7".toByteArray(Charsets.UTF_8)
        )
        val batteryFrame = BoseBmapFrame(
            block = BoseBmapCodec.BLOCK_STATUS,
            func = BoseBmapCodec.FUNC_BATTERY,
            op = BoseBmapCodec.OP_STATUS,
            payload = byteArrayOf(81.toByte())
        )
        val ncFrame = BoseBmapFrame(
            block = BoseBmapCodec.BLOCK_SETTINGS,
            func = BoseBmapCodec.FUNC_NOISE_CONTROL,
            op = BoseBmapCodec.OP_RESULT,
            payload = byteArrayOf(0x03)
        )

        val stream = BoseBmapCodec.encode(fwFrame) +
            BoseBmapCodec.encode(batteryFrame) +
            BoseBmapCodec.encode(ncFrame)

        val decoder = BoseBmapStreamDecoder()
        val decoded = mutableListOf<BoseBmapFrame>()
        var idx = 0
        while (idx < stream.size) {
            val end = minOf(stream.size, idx + 2)
            decoded.addAll(decoder.feed(stream.copyOfRange(idx, end)))
            idx = end
        }

        assertEquals(listOf(fwFrame, batteryFrame, ncFrame), decoded)

        var reduced = HeadphoneState()
        for (frame in decoded) {
            reduced = BoseBmapCodec.applyFrame(reduced, frame)
        }
        assertEquals("1.6.7", reduced.firmwareVersion)
        assertEquals(81, reduced.battery.level)
        assertEquals(NoiseControlMode.AMBIENT_SOUND, reduced.noiseControl.mode)
    }

    @Test
    fun `bose bmap session connectAndSync and control roundtrip`() = runBlocking {
        val sim = SimulatedBoseTransport()
        val session = BoseBmapSession(sim)
        val updates = Channel<HeadphoneState>(Channel.UNLIMITED)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            session.stateUpdates.collect { updates.send(it) }
        }

        try {
            val synced = session.connectAndSync("11:22:33:44:55:66", "Bose QC Ultra")
            assertEquals(MdrProtocolVersion.BOSE_BMAP, session.protocolVersion)
            assertEquals(MdrProtocolVersion.BOSE_BMAP, synced.protocolVersion)
            assertEquals(81, synced.battery.level)
            assertEquals("1.6.7", synced.firmwareVersion)
            assertEquals(HeadphoneCapabilities.boseBmap(), synced.capabilities)

            // setNoiseControl: OFF / AMBIENT_SOUND / NOISE_CANCELLING
            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.OFF))
            val offState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.OFF }
            assertEquals(NoiseControlMode.OFF, offState.noiseControl.mode)
            assertEquals(NoiseControlMode.OFF, sim.state.noiseControl.mode)

            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.AMBIENT_SOUND))
            val ambientState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.AMBIENT_SOUND }
            assertEquals(NoiseControlMode.AMBIENT_SOUND, ambientState.noiseControl.mode)
            assertEquals(NoiseControlMode.AMBIENT_SOUND, sim.state.noiseControl.mode)

            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.NOISE_CANCELLING))
            val ancState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.NOISE_CANCELLING }
            assertEquals(NoiseControlMode.NOISE_CANCELLING, ancState.noiseControl.mode)
            assertEquals(NoiseControlMode.NOISE_CANCELLING, sim.state.noiseControl.mode)

            // setAutoPowerOff
            session.setAutoPowerOff(AutoPowerOff.AFTER_15_MIN)
            val apo15 = awaitState(updates) { it.autoPowerOff == AutoPowerOff.AFTER_15_MIN }
            assertEquals(AutoPowerOff.AFTER_15_MIN, apo15.autoPowerOff)
            assertEquals(AutoPowerOff.AFTER_15_MIN, sim.state.autoPowerOff)

            session.setAutoPowerOff(AutoPowerOff.NEVER)
            val apoNever = awaitState(updates) { it.autoPowerOff == AutoPowerOff.NEVER }
            assertEquals(AutoPowerOff.NEVER, apoNever.autoPowerOff)
            assertEquals(AutoPowerOff.NEVER, sim.state.autoPowerOff)

            // setVoiceGuidance
            session.setVoiceGuidance(false)
            val voiceOff = awaitState(updates) { !it.voiceGuidanceEnabled }
            assertFalse(voiceOff.voiceGuidanceEnabled)
            assertFalse(sim.state.voiceGuidanceEnabled)

            session.setVoiceGuidance(true)
            val voiceOn = awaitState(updates) { it.voiceGuidanceEnabled }
            assertTrue(voiceOn.voiceGuidanceEnabled)
            assertTrue(sim.state.voiceGuidanceEnabled)
        } finally {
            collector.cancel()
            session.close()
        }
    }

    // -------------------------------------------------------------------------
    // 2. Soundcore codec & session
    // -------------------------------------------------------------------------

    @Test
    fun `soundcore codec encode stream decoder split chunks and checksum rejection`() {
        val p1 = SoundcorePacket(
            group = SoundcoreCodec.GROUP_INFO,
            command = SoundcoreCodec.CMD_GET_BATTERY,
            payload = byteArrayOf(84.toByte(), 0x00),
            isInbound = true
        )
        val corruptBytes = SoundcoreCodec.encode(
            SoundcorePacket(
                group = SoundcoreCodec.GROUP_ANC,
                command = SoundcoreCodec.CMD_SET_SOUND_MODE,
                payload = byteArrayOf(0x01, 0x00, 0x01, 0x00),
                isInbound = true
            )
        ).also { bytes ->
            // Corrupt trailing checksum byte
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0xFF).toByte()
        }
        assertNull(SoundcoreCodec.decode(corruptBytes))

        val p2 = SoundcorePacket(
            group = SoundcoreCodec.GROUP_EQ,
            command = SoundcoreCodec.CMD_SET_EQ,
            payload = byteArrayOf(
                0xFE.toByte(), 0xFE.toByte(),
                150.toByte(), 130.toByte(), 120.toByte(), 110.toByte(),
                140.toByte(), 100.toByte(), 120.toByte(), 160.toByte()
            ),
            isInbound = true
        )

        val stream = byteArrayOf(0x55, 0xAA.toByte()) +
            SoundcoreCodec.encode(p1) +
            corruptBytes +
            SoundcoreCodec.encode(p2)

        val decoder = SoundcoreStreamDecoder()
        val decoded = mutableListOf<SoundcorePacket>()
        var idx = 0
        while (idx < stream.size) {
            val end = minOf(stream.size, idx + 3)
            decoded.addAll(decoder.feed(stream.copyOfRange(idx, end)))
            idx = end
        }

        assertEquals(listOf(p1, p2), decoded)
    }

    @Test
    fun `soundcore session connectAndSync noise control and 8-band eq roundtrip`() = runBlocking {
        val sim = SimulatedSoundcoreTransport()
        val session = SoundcoreSession(sim)
        val updates = Channel<HeadphoneState>(Channel.UNLIMITED)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            session.stateUpdates.collect { updates.send(it) }
        }

        try {
            val synced = session.connectAndSync("22:33:44:55:66:77", "Soundcore Space Q45")
            assertEquals(MdrProtocolVersion.SOUNDCORE, session.protocolVersion)
            assertEquals(MdrProtocolVersion.SOUNDCORE, synced.protocolVersion)
            assertEquals(84, synced.battery.level)
            assertEquals(8, synced.equalizer.bandCount)
            assertEquals(13, synced.equalizer.stepCount)
            assertFalse(synced.equalizer.hasClearBass)
            assertEquals(8, synced.equalizer.bands.size)

            // setNoiseControl
            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.OFF))
            val offState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.OFF }
            assertEquals(NoiseControlMode.OFF, offState.noiseControl.mode)

            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.AMBIENT_SOUND))
            val ambientState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.AMBIENT_SOUND }
            assertEquals(NoiseControlMode.AMBIENT_SOUND, ambientState.noiseControl.mode)

            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.NOISE_CANCELLING))
            val ancState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.NOISE_CANCELLING }
            assertEquals(NoiseControlMode.NOISE_CANCELLING, ancState.noiseControl.mode)

            // setEqCustom 8-band roundtrip
            val customBands = listOf(4, 2, -1, 0, 3, -2, 1, 5)
            session.setEqCustom(clearBass = 0, bands = customBands)
            val eqState = awaitState(updates) { it.equalizer.bands == customBands }
            assertEquals(customBands, eqState.equalizer.bands)
            assertEquals(8, eqState.equalizer.bandCount)
            assertEquals(13, eqState.equalizer.stepCount)
            assertFalse(eqState.equalizer.hasClearBass)
            assertEquals(EqualizerPreset.MANUAL, eqState.equalizer.preset)
        } finally {
            collector.cancel()
            session.close()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Galaxy Buds codec & session
    // -------------------------------------------------------------------------

    @Test
    fun `galaxy buds codec encode stream decoder split chunks and crc16 xmodem rejection`() {
        val f1 = GalaxyBudsFrame(
            msgId = GalaxyBudsCodec.MSG_SET_NOISE_CONTROLS,
            payload = byteArrayOf(0x01),
            isResponse = false
        )
        val corruptBytes = GalaxyBudsCodec.encode(
            GalaxyBudsFrame(
                msgId = GalaxyBudsCodec.MSG_EQUALIZER,
                payload = byteArrayOf(0x02),
                isResponse = true
            )
        ).also { bytes ->
            // Corrupt payload byte without updating CRC-16/XMODEM
            bytes[4] = (bytes[4].toInt() xor 0x5A).toByte()
        }
        assertNull(GalaxyBudsCodec.decode(corruptBytes))

        val f2 = GalaxyBudsFrame(
            msgId = GalaxyBudsCodec.MSG_LOCK_TOUCHPAD,
            payload = byteArrayOf(0x01),
            isResponse = true
        )

        val stream = byteArrayOf(0x00, 0xFF.toByte()) +
            GalaxyBudsCodec.encode(f1) +
            corruptBytes +
            GalaxyBudsCodec.encode(f2)

        val decoder = GalaxyBudsStreamDecoder()
        val decoded = mutableListOf<GalaxyBudsFrame>()
        var idx = 0
        while (idx < stream.size) {
            val end = minOf(stream.size, idx + 2)
            decoded.addAll(decoder.feed(stream.copyOfRange(idx, end)))
            idx = end
        }

        assertEquals(listOf(f1, f2), decoded)
    }

    @Test
    fun `galaxy buds session connectAndSync battery and control roundtrip`() = runBlocking {
        val sim = SimulatedGalaxyBudsTransport()
        val session = GalaxyBudsSession(sim)
        val updates = Channel<HeadphoneState>(Channel.UNLIMITED)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            session.stateUpdates.collect { updates.send(it) }
        }

        try {
            val synced = session.connectAndSync("33:44:55:66:77:88", "Galaxy Buds2 Pro")
            assertEquals(MdrProtocolVersion.GALAXY_BUDS, session.protocolVersion)
            assertEquals(MdrProtocolVersion.GALAXY_BUDS, synced.protocolVersion)
            assertEquals(HeadphoneFormFactor.EARBUDS, synced.formFactor)
            assertEquals(88, synced.battery.left?.level)
            assertEquals(84, synced.battery.right?.level)
            assertEquals(72, synced.battery.caseBattery?.level)

            // setNoiseControl
            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.OFF))
            val offState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.OFF }
            assertEquals(NoiseControlMode.OFF, offState.noiseControl.mode)

            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.AMBIENT_SOUND))
            val ambientState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.AMBIENT_SOUND }
            assertEquals(NoiseControlMode.AMBIENT_SOUND, ambientState.noiseControl.mode)

            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.NOISE_CANCELLING))
            val ancState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.NOISE_CANCELLING }
            assertEquals(NoiseControlMode.NOISE_CANCELLING, ancState.noiseControl.mode)

            // setEqPreset
            session.setEqPreset(EqualizerPreset.BASS_BOOST)
            val eqBass = awaitState(updates) { it.equalizer.preset == EqualizerPreset.BASS_BOOST }
            assertEquals(EqualizerPreset.BASS_BOOST, eqBass.equalizer.preset)

            session.setEqPreset(EqualizerPreset.VOCAL)
            val eqVocal = awaitState(updates) { it.equalizer.preset == EqualizerPreset.VOCAL }
            assertEquals(EqualizerPreset.VOCAL, eqVocal.equalizer.preset)

            // setTouchPanelEnabled
            session.setTouchPanelEnabled(false)
            val touchDisabled = awaitState(updates) { !it.touchPanelEnabled }
            assertFalse(touchDisabled.touchPanelEnabled)

            session.setTouchPanelEnabled(true)
            val touchEnabled = awaitState(updates) { it.touchPanelEnabled }
            assertTrue(touchEnabled.touchPanelEnabled)

            // setMultipointEnabled
            session.setMultipointEnabled(false)
            val multipointDisabled = awaitState(updates) { !it.multipointEnabled }
            assertFalse(multipointDisabled.multipointEnabled)

            session.setMultipointEnabled(true)
            val multipointEnabled = awaitState(updates) { it.multipointEnabled }
            assertTrue(multipointEnabled.multipointEnabled)
        } finally {
            collector.cancel()
            session.close()
        }
    }

    // -------------------------------------------------------------------------
    // 4. Multi-brand discovery & ranking
    // -------------------------------------------------------------------------

    @Test
    fun `prioritizeSonyCandidates detects multi-brand protocols excludes LE and ranks properly`() {
        val dynamicSoundcoreUuid = "0cf12d31-fac3-4553-bd80-d6832e7b9999"
        val a2dpUuid = "0000110b-0000-1000-8000-00805f9b34fb"

        val bonded = listOf(
            RawBondedDevice("LE_WH-1000XM5", null, "00:00:00:00:00:01", deviceType = 2, uuids = emptyList()),
            RawBondedDevice("LE_Bose QC45", null, "00:00:00:00:00:02", deviceType = 3, uuids = emptyList()),
            RawBondedDevice("Sennheiser Momentum 4", null, "00:00:00:00:00:10", deviceType = 3, uuids = listOf(a2dpUuid)),
            RawBondedDevice("JBL Tour One M2", null, "00:00:00:00:00:11", deviceType = 3, uuids = listOf(a2dpUuid)),
            RawBondedDevice("WH-1000XM5", null, "00:00:00:00:00:20", deviceType = 3, uuids = listOf(Wh1000Xm5Codec.SERVICE_UUID_V2)),
            RawBondedDevice("Bose QC45", null, "00:00:00:00:00:21", deviceType = 3, uuids = listOf(BoseBmapCodec.SERVICE_UUID_SPP)),
            RawBondedDevice("Soundcore Space Q45", null, "00:00:00:00:00:22", deviceType = 3, uuids = listOf(dynamicSoundcoreUuid)),
            RawBondedDevice("Galaxy Buds2 Pro", null, "00:00:00:00:00:23", deviceType = 3, uuids = listOf(GalaxyBudsCodec.SERVICE_UUID_GALAXY_BUDS))
        )

        // Active audio on Bose QC45: active audio must rank first, and all proprietary protocols
        // (V2, BOSE_BMAP, SOUNDCORE, GALAXY_BUDS) must rank above GENERIC_BT (Sennheiser/JBL).
        val rankedWithProprietaryActive = AndroidRfcommTransport.prioritizeSonyCandidates(
            bonded = bonded,
            connectedAudioAddresses = setOf("00:00:00:00:00:21"),
            includeGenericA2dp = true
        )

        assertEquals(6, rankedWithProprietaryActive.size)
        assertTrue(rankedWithProprietaryActive.none { it.name.startsWith("LE_", ignoreCase = true) })

        // First candidate is active audio (Bose QC45)
        assertEquals("Bose QC45", rankedWithProprietaryActive[0].name)
        assertTrue(rankedWithProprietaryActive[0].isAudioConnected)
        assertEquals(MdrProtocolVersion.BOSE_BMAP, rankedWithProprietaryActive[0].detectedProtocol)

        // Verify detected protocols & dynamic UUID capture
        val byName = rankedWithProprietaryActive.associateBy { it.name }
        assertEquals(MdrProtocolVersion.V2, byName.getValue("WH-1000XM5").detectedProtocol)
        assertEquals(MdrProtocolVersion.BOSE_BMAP, byName.getValue("Bose QC45").detectedProtocol)
        assertEquals(MdrProtocolVersion.SOUNDCORE, byName.getValue("Soundcore Space Q45").detectedProtocol)
        assertEquals(dynamicSoundcoreUuid, byName.getValue("Soundcore Space Q45").preferredServiceUuid)
        assertEquals(MdrProtocolVersion.GALAXY_BUDS, byName.getValue("Galaxy Buds2 Pro").detectedProtocol)
        assertEquals(MdrProtocolVersion.GENERIC_BT, byName.getValue("Sennheiser Momentum 4").detectedProtocol)
        assertEquals(MdrProtocolVersion.GENERIC_BT, byName.getValue("JBL Tour One M2").detectedProtocol)

        // All proprietary protocol entries rank before GENERIC_BT entries
        val firstGenericIndex = rankedWithProprietaryActive.indexOfFirst { it.detectedProtocol == MdrProtocolVersion.GENERIC_BT }
        val lastProprietaryIndex = rankedWithProprietaryActive.indexOfLast { it.detectedProtocol != MdrProtocolVersion.GENERIC_BT }
        assertEquals(4, firstGenericIndex)
        assertEquals(3, lastProprietaryIndex)
        assertTrue(lastProprietaryIndex < firstGenericIndex)

        // When a generic A2DP device is active audio, active audio still ranks first
        val rankedWithGenericActive = AndroidRfcommTransport.prioritizeSonyCandidates(
            bonded = bonded,
            connectedAudioAddresses = setOf("00:00:00:00:00:10"),
            includeGenericA2dp = true
        )
        assertEquals("Sennheiser Momentum 4", rankedWithGenericActive[0].name)
        assertTrue(rankedWithGenericActive[0].isAudioConnected)
        assertEquals(MdrProtocolVersion.GENERIC_BT, rankedWithGenericActive[0].detectedProtocol)
        // Remaining disconnected proprietary entries still rank above disconnected JBL GENERIC_BT
        assertEquals("JBL Tour One M2", rankedWithGenericActive.last().name)
    }

    // -------------------------------------------------------------------------
    // 5. Model catalog & Generic codec mapping
    // -------------------------------------------------------------------------

    @Test
    fun `model catalog resolves multi-brand over-ear and earbuds profiles`() {
        val boseUltra = SonyModelCatalog.resolve("Bose QC Ultra")
        assertEquals("Bose QC Ultra", boseUltra.displayFamily)
        assertEquals(HeadphoneFormFactor.OVER_EAR, boseUltra.formFactor)

        val boseBuds = SonyModelCatalog.resolve("Bose QC Ultra Earbuds")
        assertEquals("Bose QC Earbuds", boseBuds.displayFamily)
        assertEquals(HeadphoneFormFactor.EARBUDS, boseBuds.formFactor)

        val soundcoreQ45 = SonyModelCatalog.resolve("Soundcore Space Q45")
        assertEquals("Soundcore Space Q45", soundcoreQ45.displayFamily)
        assertEquals(HeadphoneFormFactor.OVER_EAR, soundcoreQ45.formFactor)

        val liberty4Nc = SonyModelCatalog.resolve("Liberty 4 NC")
        assertEquals("Soundcore Earbuds", liberty4Nc.displayFamily)
        assertEquals(HeadphoneFormFactor.EARBUDS, liberty4Nc.formFactor)

        val buds2Pro = SonyModelCatalog.resolve("Galaxy Buds2 Pro")
        assertEquals("Galaxy Buds2 Pro", buds2Pro.displayFamily)
        assertEquals(HeadphoneFormFactor.EARBUDS, buds2Pro.formFactor)

        val momentum4 = SonyModelCatalog.resolve("Sennheiser Momentum 4")
        assertEquals("Sennheiser Momentum 4", momentum4.displayFamily)
        assertEquals(HeadphoneFormFactor.OVER_EAR, momentum4.formFactor)
        assertEquals(SonyModelCatalog.DEFAULT_OVER_EAR_BASELINE, momentum4.batteryBaseline)
    }

    @Test
    fun `generic bluetooth session maps android codec types 0 through 5`() {
        assertEquals(AudioCodec.SBC, GenericBluetoothSession.mapAndroidCodecType(0))
        assertEquals(AudioCodec.AAC, GenericBluetoothSession.mapAndroidCodecType(1))
        assertEquals(AudioCodec.APTX, GenericBluetoothSession.mapAndroidCodecType(2))
        assertEquals(AudioCodec.APTX_HD, GenericBluetoothSession.mapAndroidCodecType(3))
        assertEquals(AudioCodec.LDAC, GenericBluetoothSession.mapAndroidCodecType(4))
        assertEquals(AudioCodec.LC3, GenericBluetoothSession.mapAndroidCodecType(5))
        assertEquals(AudioCodec.UNSETTLED, GenericBluetoothSession.mapAndroidCodecType(null))
        assertEquals(AudioCodec.OTHER, GenericBluetoothSession.mapAndroidCodecType(99))
    }

    private suspend fun awaitState(
        updates: Channel<HeadphoneState>,
        timeoutMs: Long = 2000L,
        predicate: (HeadphoneState) -> Boolean
    ): HeadphoneState = withTimeout(timeoutMs) {
        while (true) {
            val next = updates.receive()
            if (predicate(next)) return@withTimeout next
        }
        @Suppress("UNREACHABLE_CODE")
        error("Unreachable")
    }
}
