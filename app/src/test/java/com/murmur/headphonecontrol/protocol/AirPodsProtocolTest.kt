package com.murmur.headphonecontrol.protocol

import com.murmur.headphonecontrol.data.FallbackNotice
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AirPodsProtocolTest {

    // -------------------------------------------------------------------------
    // 1. AirPodsAapCodec packet encoding & applyPacket parsing
    // -------------------------------------------------------------------------

    @Test
    fun `codec encodes handshake notification extended features and control packets`() {
        assertArrayEquals(
            byteArrayOf(
                0x00, 0x00, 0x04, 0x00,
                0x01, 0x00, 0x02, 0x00,
                0x00, 0x00, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00
            ),
            AirPodsAapCodec.handshakePacket()
        )

        assertArrayEquals(
            byteArrayOf(
                0x04, 0x00, 0x04, 0x00,
                0x0F, 0x00,
                0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()
            ),
            AirPodsAapCodec.enableNotificationsPacket()
        )

        assertArrayEquals(
            byteArrayOf(
                0x04, 0x00, 0x04, 0x00,
                0x4D, 0x00,
                0xFF.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
            ),
            AirPodsAapCodec.enableExtendedFeaturesPacket()
        )

        assertArrayEquals(
            byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, 0x0D, 0x01, 0x00, 0x00, 0x00),
            AirPodsAapCodec.setListeningMode(NoiseControlMode.OFF)
        )
        assertArrayEquals(
            byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, 0x0D, 0x02, 0x00, 0x00, 0x00),
            AirPodsAapCodec.setListeningMode(NoiseControlMode.NOISE_CANCELLING)
        )
        assertArrayEquals(
            byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, 0x0D, 0x03, 0x00, 0x00, 0x00),
            AirPodsAapCodec.setListeningMode(NoiseControlMode.AMBIENT_SOUND)
        )

        assertArrayEquals(
            byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, 0x28, 0x01, 0x00, 0x00, 0x00),
            AirPodsAapCodec.setConversationalAwareness(true)
        )
        assertArrayEquals(
            byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, 0x28, 0x02, 0x00, 0x00, 0x00),
            AirPodsAapCodec.setConversationalAwareness(false)
        )

        assertArrayEquals(
            byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, 0x0A, 0x01, 0x00, 0x00, 0x00),
            AirPodsAapCodec.setInEarDetection(true)
        )
        assertArrayEquals(
            byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, 0x0A, 0x02, 0x00, 0x00, 0x00),
            AirPodsAapCodec.setInEarDetection(false)
        )
    }

    @Test
    fun `codec parses earbuds battery including charging and disconnected 0x04 status`() {
        val initial = HeadphoneState(
            modelName = "AirPods Pro 2",
            protocolVersion = MdrProtocolVersion.AIRPODS_AAP
        )

        // Left: 91% not charging (0x02), Right: 87% charging (0x01), Case: 64% charging (0x01)
        val allPresentPacket = byteArrayOf(
            0x04, 0x00, 0x04, 0x00,
            0x04, 0x00,
            0x03,
            AirPodsAapCodec.COMPONENT_LEFT.toByte(), 0x01, 91.toByte(), 0x02, 0x01,
            AirPodsAapCodec.COMPONENT_RIGHT.toByte(), 0x01, 87.toByte(), 0x01, 0x01,
            AirPodsAapCodec.COMPONENT_CASE.toByte(), 0x01, 64.toByte(), 0x01, 0x01
        )
        val afterAllPresent = AirPodsAapCodec.applyPacket(initial, allPresentPacket)

        assertEquals(91, afterAllPresent.battery.left?.level)
        assertEquals(ChargingStatus.NOT_CHARGING, afterAllPresent.battery.left?.chargingStatus)
        assertEquals(87, afterAllPresent.battery.right?.level)
        assertEquals(ChargingStatus.CHARGING, afterAllPresent.battery.right?.chargingStatus)
        assertEquals(64, afterAllPresent.battery.caseBattery?.level)
        assertEquals(ChargingStatus.CHARGING, afterAllPresent.battery.caseBattery?.chargingStatus)
        assertEquals(87, afterAllPresent.battery.level)
        assertTrue(afterAllPresent.battery.isDualBattery)
        assertTrue(afterAllPresent.battery.isCharging)

        // Left disconnected (status 0x04), Right: 82% not charging (0x02), Case disconnected (0x04)
        val disconnectedPacket = byteArrayOf(
            0x04, 0x00, 0x04, 0x00,
            0x04, 0x00,
            0x03,
            AirPodsAapCodec.COMPONENT_LEFT.toByte(), 0x01, 0x00, 0x04, 0x01,
            AirPodsAapCodec.COMPONENT_RIGHT.toByte(), 0x01, 82.toByte(), 0x02, 0x01,
            AirPodsAapCodec.COMPONENT_CASE.toByte(), 0x01, 0x00, 0x04, 0x01
        )
        val afterDisconnect = AirPodsAapCodec.applyPacket(afterAllPresent, disconnectedPacket)

        assertNull(afterDisconnect.battery.left)
        assertEquals(82, afterDisconnect.battery.right?.level)
        assertEquals(ChargingStatus.NOT_CHARGING, afterDisconnect.battery.right?.chargingStatus)
        assertNull(afterDisconnect.battery.caseBattery)
        assertEquals(82, afterDisconnect.battery.level)
        assertFalse(afterDisconnect.battery.isCharging)
    }

    @Test
    fun `codec parses single headset battery for AirPods Max`() {
        val initial = HeadphoneState(
            modelName = "AirPods Max",
            protocolVersion = MdrProtocolVersion.AIRPODS_AAP
        )

        val singleCharging = byteArrayOf(
            0x04, 0x00, 0x04, 0x00,
            0x04, 0x00,
            0x01,
            AirPodsAapCodec.COMPONENT_SINGLE.toByte(), 0x01, 76.toByte(), 0x01, 0x01
        )
        val chargingState = AirPodsAapCodec.applyPacket(initial, singleCharging)
        assertEquals(76, chargingState.battery.level)
        assertEquals(ChargingStatus.CHARGING, chargingState.battery.chargingStatus)
        assertFalse(chargingState.battery.isDualBattery)

        val singleNotCharging = byteArrayOf(
            0x04, 0x00, 0x04, 0x00,
            0x04, 0x00,
            0x01,
            AirPodsAapCodec.COMPONENT_SINGLE.toByte(), 0x01, 75.toByte(), 0x02, 0x01
        )
        val notChargingState = AirPodsAapCodec.applyPacket(chargingState, singleNotCharging)
        assertEquals(75, notChargingState.battery.level)
        assertEquals(ChargingStatus.NOT_CHARGING, notChargingState.battery.chargingStatus)

        val singleDisconnected = byteArrayOf(
            0x04, 0x00, 0x04, 0x00,
            0x04, 0x00,
            0x01,
            AirPodsAapCodec.COMPONENT_SINGLE.toByte(), 0x01, 0x00, 0x04, 0x01
        )
        val disconnectedState = AirPodsAapCodec.applyPacket(notChargingState, singleDisconnected)
        assertNull(disconnectedState.battery.level)
        assertEquals(ChargingStatus.NOT_CHARGING, disconnectedState.battery.chargingStatus)
    }

    @Test
    fun `codec parses listening mode conversational awareness in-ear detection and ear detection events`() {
        var state = HeadphoneState(
            modelName = "AirPods Pro 2",
            protocolVersion = MdrProtocolVersion.AIRPODS_AAP
        )

        state = AirPodsAapCodec.applyPacket(
            state,
            AirPodsAapCodec.settingPacket(AirPodsAapCodec.SETTING_LISTENING_MODE, 0x01)
        )
        assertEquals(NoiseControlMode.OFF, state.noiseControl.mode)

        state = AirPodsAapCodec.applyPacket(
            state,
            AirPodsAapCodec.settingPacket(AirPodsAapCodec.SETTING_LISTENING_MODE, 0x02)
        )
        assertEquals(NoiseControlMode.NOISE_CANCELLING, state.noiseControl.mode)

        state = AirPodsAapCodec.applyPacket(
            state,
            AirPodsAapCodec.settingPacket(AirPodsAapCodec.SETTING_LISTENING_MODE, 0x03)
        )
        assertEquals(NoiseControlMode.AMBIENT_SOUND, state.noiseControl.mode)

        // Adaptive (0x04) maps to NOISE_CANCELLING
        state = AirPodsAapCodec.applyPacket(
            state,
            AirPodsAapCodec.settingPacket(AirPodsAapCodec.SETTING_LISTENING_MODE, 0x04)
        )
        assertEquals(NoiseControlMode.NOISE_CANCELLING, state.noiseControl.mode)

        // Conversational Awareness (0x09 0x28)
        state = AirPodsAapCodec.applyPacket(
            state,
            AirPodsAapCodec.settingPacket(AirPodsAapCodec.SETTING_CONVERSATIONAL_AWARENESS, 0x01)
        )
        assertTrue(state.speakToChat)

        state = AirPodsAapCodec.applyPacket(
            state,
            AirPodsAapCodec.settingPacket(AirPodsAapCodec.SETTING_CONVERSATIONAL_AWARENESS, 0x02)
        )
        assertFalse(state.speakToChat)

        // In-Ear Detection (0x09 0x0A)
        state = AirPodsAapCodec.applyPacket(
            state,
            AirPodsAapCodec.settingPacket(AirPodsAapCodec.SETTING_IN_EAR_DETECTION, 0x02)
        )
        assertFalse(state.wearingDetection)

        state = AirPodsAapCodec.applyPacket(
            state,
            AirPodsAapCodec.settingPacket(AirPodsAapCodec.SETTING_IN_EAR_DETECTION, 0x01)
        )
        assertTrue(state.wearingDetection)

        // Ear detection notification (0x06) leaves state cleanly preserved
        val earDetectionPacket = byteArrayOf(
            0x04, 0x00, 0x04, 0x00,
            0x06, 0x00,
            0x01, 0x01
        )
        val afterEarEvent = AirPodsAapCodec.applyPacket(state, earDetectionPacket)
        assertEquals(state, afterEarEvent)
    }

    // -------------------------------------------------------------------------
    // 2. AirPodsAapSession + SimulatedAirPodsTransport roundtrip
    // -------------------------------------------------------------------------

    @Test
    fun `airpods aap session connectAndSync and control roundtrip`() = runBlocking {
        val sim = SimulatedAirPodsTransport()
        val session = AirPodsAapSession(sim)
        val updates = Channel<HeadphoneState>(Channel.UNLIMITED)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            session.stateUpdates.collect { updates.send(it) }
        }

        try {
            val synced = session.connectAndSync("AA:BB:CC:22:00:04", "AirPods Pro 2")
            assertEquals(MdrProtocolVersion.AIRPODS_AAP, session.protocolVersion)
            assertEquals(MdrProtocolVersion.AIRPODS_AAP, synced.protocolVersion)
            assertEquals("AirPods Pro 2", synced.modelName)
            assertEquals(HeadphoneFormFactor.EARBUDS, synced.formFactor)
            assertEquals(91, synced.battery.left?.level)
            assertEquals(87, synced.battery.right?.level)
            assertEquals(64, synced.battery.caseBattery?.level)
            assertEquals(87, synced.battery.effectiveLevel)
            assertEquals(NoiseControlMode.NOISE_CANCELLING, synced.noiseControl.mode)
            assertTrue(synced.speakToChat)
            assertTrue(synced.wearingDetection)
            assertEquals(HeadphoneCapabilities.airPodsAap(isOverEar = false), synced.capabilities)

            // setNoiseControl roundtrip
            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.OFF))
            val offState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.OFF }
            assertEquals(NoiseControlMode.OFF, offState.noiseControl.mode)

            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.AMBIENT_SOUND))
            val ambientState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.AMBIENT_SOUND }
            assertEquals(NoiseControlMode.AMBIENT_SOUND, ambientState.noiseControl.mode)

            session.setNoiseControl(NoiseControlState(mode = NoiseControlMode.NOISE_CANCELLING))
            val ancState = awaitState(updates) { it.noiseControl.mode == NoiseControlMode.NOISE_CANCELLING }
            assertEquals(NoiseControlMode.NOISE_CANCELLING, ancState.noiseControl.mode)

            // setSpeakToChat roundtrip
            session.setSpeakToChat(false)
            val awarenessOff = awaitState(updates) { !it.speakToChat }
            assertFalse(awarenessOff.speakToChat)

            session.setSpeakToChat(true)
            val awarenessOn = awaitState(updates) { it.speakToChat }
            assertTrue(awarenessOn.speakToChat)

            // setWearingDetection roundtrip
            session.setWearingDetection(false)
            val inEarOff = awaitState(updates) { !it.wearingDetection }
            assertFalse(inEarOff.wearingDetection)

            session.setWearingDetection(true)
            val inEarOn = awaitState(updates) { it.wearingDetection }
            assertTrue(inEarOn.wearingDetection)
        } finally {
            collector.cancel()
            session.close()
        }
    }

    // -------------------------------------------------------------------------
    // 3. AndroidRfcommTransport.prioritizeSonyCandidates AirPods detection
    // -------------------------------------------------------------------------

    @Test
    fun `prioritizeSonyCandidates detects AirPods by UUID and name while excluding LE_AirPods`() {
        val bonded = listOf(
            RawBondedDevice(
                name = "LE_AirPods",
                alias = null,
                address = "00:00:00:00:00:01",
                deviceType = 3,
                uuids = listOf(AirPodsAapCodec.SERVICE_UUID_AAP)
            ),
            RawBondedDevice(
                name = "LE_AirPods Pro",
                alias = null,
                address = "00:00:00:00:00:02",
                deviceType = 2,
                uuids = emptyList()
            ),
            RawBondedDevice(
                name = "Custom Headphones",
                alias = null,
                address = "00:00:00:00:00:10",
                deviceType = 3,
                uuids = listOf("74EC2172-0BAD-4D01-8F77-997B2BE0722A")
            ),
            RawBondedDevice(
                name = "AirPods Pro 2",
                alias = null,
                address = "00:00:00:00:00:11",
                deviceType = 3,
                uuids = emptyList()
            )
        )

        val candidates = AndroidRfcommTransport.prioritizeSonyCandidates(
            bonded = bonded,
            connectedAudioAddresses = setOf("00:00:00:00:00:11"),
            includeGenericA2dp = true
        )

        assertEquals(2, candidates.size)
        assertTrue(candidates.none { it.name.startsWith("LE_", ignoreCase = true) })

        val byName = candidates.associateBy { it.name }
        val uuidMatch = byName.getValue("Custom Headphones")
        assertEquals(MdrProtocolVersion.AIRPODS_AAP, uuidMatch.detectedProtocol)
        assertEquals(AirPodsAapCodec.SERVICE_UUID_AAP, uuidMatch.preferredServiceUuid)

        val nameMatch = byName.getValue("AirPods Pro 2")
        assertEquals(MdrProtocolVersion.AIRPODS_AAP, nameMatch.detectedProtocol)
        assertEquals(AirPodsAapCodec.SERVICE_UUID_AAP, nameMatch.preferredServiceUuid)
        assertTrue(nameMatch.isAudioConnected)
        assertEquals("AirPods Pro 2", candidates.first().name)
    }

    // -------------------------------------------------------------------------
    // 4. SonyModelCatalog.resolve for AirPods
    // -------------------------------------------------------------------------

    @Test
    fun `model catalog resolves AirPods Pro 2 as EARBUDS and AirPods Max as OVER_EAR`() {
        val airPodsPro2 = SonyModelCatalog.resolve("AirPods Pro 2")
        assertEquals("AirPods Pro", airPodsPro2.displayFamily)
        assertEquals(HeadphoneFormFactor.EARBUDS, airPodsPro2.formFactor)

        val airPodsMax = SonyModelCatalog.resolve("AirPods Max")
        assertEquals("AirPods Max", airPodsMax.displayFamily)
        assertEquals(HeadphoneFormFactor.OVER_EAR, airPodsMax.formFactor)
    }

    // -------------------------------------------------------------------------
    // 5. FallbackNotice.forFallback explicit warning reasons
    // -------------------------------------------------------------------------

    @Test
    fun `fallback notice generates explicit reasons for AIRPODS_AAP BOSE_BMAP and GENERIC_BT`() {
        val airPodsNotice = FallbackNotice.forFallback(
            deviceName = "AirPods Pro 2",
            intendedProtocol = MdrProtocolVersion.AIRPODS_AAP,
            failureDetail = "Connection refused"
        )
        assertEquals(MdrProtocolVersion.AIRPODS_AAP, airPodsNotice.intendedProtocol)
        assertTrue(airPodsNotice.canRetryControlChannel)
        assertTrue(airPodsNotice.reason.contains("0x1001"))
        assertTrue(airPodsNotice.reason.contains("L2CAP"))
        assertTrue(airPodsNotice.reason.contains("Android 16 QPR3+"))
        assertTrue(airPodsNotice.reason.contains("Connection refused"))

        val boseNotice = FallbackNotice.forFallback(
            deviceName = "Bose QC Ultra",
            intendedProtocol = MdrProtocolVersion.BOSE_BMAP,
            failureDetail = "RFCOMM busy"
        )
        assertEquals(MdrProtocolVersion.BOSE_BMAP, boseNotice.intendedProtocol)
        assertTrue(boseNotice.canRetryControlChannel)
        assertTrue(boseNotice.reason.contains("Bose BMAP"))
        assertTrue(boseNotice.reason.contains("Bose QC Ultra"))
        assertTrue(boseNotice.reason.contains("RFCOMM busy"))

        val genericNotice = FallbackNotice.forFallback(
            deviceName = "Sennheiser Momentum 4",
            intendedProtocol = MdrProtocolVersion.GENERIC_BT
        )
        assertEquals(MdrProtocolVersion.GENERIC_BT, genericNotice.intendedProtocol)
        assertFalse(genericNotice.canRetryControlChannel)
        assertTrue(genericNotice.reason.contains("Sennheiser Momentum 4"))
        assertTrue(genericNotice.reason.contains("no proprietary control driver"))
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
