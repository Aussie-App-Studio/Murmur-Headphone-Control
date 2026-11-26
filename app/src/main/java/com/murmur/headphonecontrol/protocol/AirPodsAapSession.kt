package com.murmur.headphonecontrol.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * Apple AirPods [HeadphoneSession] speaking Apple Accessory Protocol (AAP)
 * over an L2CAP PSM `0x1001` [MdrTransport].
 */
class AirPodsAapSession(
    private val transport: MdrTransport
) : HeadphoneSession {

    override val protocolVersion: MdrProtocolVersion = MdrProtocolVersion.AIRPODS_AAP

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val stateLock = Any()

    private val _stateUpdates = MutableSharedFlow<HeadphoneState>(extraBufferCapacity = 32)
    override val stateUpdates: SharedFlow<HeadphoneState> = _stateUpdates.asSharedFlow()

    private val _disconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val disconnected: SharedFlow<Unit> = _disconnected.asSharedFlow()

    @Volatile
    private var closed = false
    private var readerJob: Job? = null
    private var initialSyncWaiter: CompletableDeferred<Unit>? = null
    private var sawBattery = false
    private var sawListeningMode = false
    private var sawAwareness = false
    private var sawInEar = false

    private var currentState: HeadphoneState = HeadphoneState()

    override val isConnected: Boolean
        get() = !closed && transport.isConnected && readerJob?.isActive == true

    override suspend fun connectAndSync(address: String, deviceName: String): HeadphoneState {
        stopReader()
        closed = false

        val resolvedName = deviceName.ifBlank { "AirPods" }
        val isOverEar = SonyModelCatalog.resolve(resolvedName).formFactor == HeadphoneFormFactor.OVER_EAR
        val initial = HeadphoneState(
            modelName = resolvedName,
            firmwareVersion = "AirPods AAP",
            detectedFinish = HeadphoneFinish.WARM_WHITE,
            bluetoothAddress = address,
            protocolVersion = MdrProtocolVersion.AIRPODS_AAP,
            hasTable2 = false,
            codec = AudioCodec.AAC,
            customCapabilities = HeadphoneCapabilities.airPodsAap(isOverEar)
        )

        val syncWaiter = CompletableDeferred<Unit>()
        synchronized(stateLock) {
            currentState = initial
            sawBattery = false
            sawListeningMode = false
            sawAwareness = false
            sawInEar = false
            initialSyncWaiter = syncWaiter
        }

        transport.connect(address)
        startReader()

        try {
            writeCommand(AirPodsAapCodec.handshakePacket())
            writeCommand(AirPodsAapCodec.enableNotificationsPacket())
            writeCommand(AirPodsAapCodec.enableExtendedFeaturesPacket())
        } catch (t: Throwable) {
            stopReader()
            initialSyncWaiter = null
            throw t
        }

        withTimeoutOrNull(INITIAL_SYNC_TIMEOUT_MS) {
            syncWaiter.await()
        }
        initialSyncWaiter = null

        return synchronized(stateLock) { currentState }
    }

    override suspend fun pollBattery() {
        // AirPods push unsolicited 0x04 battery frames after enableNotificationsPacket.
    }

    override suspend fun setNoiseControl(state: NoiseControlState) {
        writeCommand(AirPodsAapCodec.setListeningMode(state.mode))
        updateLocalState { curr ->
            curr.copy(noiseControl = curr.noiseControl.copy(mode = state.mode))
        }
    }

    override suspend fun setSpeakToChat(enabled: Boolean) {
        writeCommand(AirPodsAapCodec.setConversationalAwareness(enabled))
        updateLocalState { curr ->
            curr.copy(speakToChat = enabled)
        }
    }

    override suspend fun setWearingDetection(enabled: Boolean) {
        writeCommand(AirPodsAapCodec.setInEarDetection(enabled))
        updateLocalState { curr ->
            curr.copy(wearingDetection = enabled)
        }
    }

    override fun close() {
        closed = true
        initialSyncWaiter?.complete(Unit)
        initialSyncWaiter = null
        stopReader()
        transport.close()
        scope.cancel()
    }

    private fun startReader() {
        readerJob?.cancel()
        readerJob = scope.launch {
            val buf = ByteArray(1024)
            try {
                while (isActive && transport.isConnected) {
                    val count = transport.read(buf)
                    if (count <= 0) break
                    val packet = if (count == buf.size) buf.copyOf() else buf.copyOf(count)
                    handleIncomingPacket(packet)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Transport closed or read error
            } finally {
                initialSyncWaiter?.complete(Unit)
                if (!closed) {
                    _disconnected.tryEmit(Unit)
                }
            }
        }
    }

    private fun stopReader() {
        readerJob?.cancel()
        readerJob = null
    }

    private fun handleIncomingPacket(packet: ByteArray) {
        updateLocalState { curr ->
            AirPodsAapCodec.applyPacket(curr, packet)
        }
        if (packet.size >= 6 && packet[0] == 0x04.toByte() && packet[2] == 0x04.toByte()) {
            val opcode = AirPodsAapCodec.readOpcode(packet)
            val allSynced = synchronized(stateLock) {
                when (opcode) {
                    AirPodsAapCodec.OPCODE_BATTERY -> sawBattery = true
                    AirPodsAapCodec.OPCODE_SETTINGS -> if (packet.size >= 8) {
                        when (packet[6].toInt() and 0xFF) {
                            AirPodsAapCodec.SETTING_LISTENING_MODE -> sawListeningMode = true
                            AirPodsAapCodec.SETTING_CONVERSATIONAL_AWARENESS -> sawAwareness = true
                            AirPodsAapCodec.SETTING_IN_EAR_DETECTION -> sawInEar = true
                        }
                    }
                }
                sawBattery && sawListeningMode && sawAwareness && sawInEar
            }
            if (allSynced) {
                initialSyncWaiter?.complete(Unit)
            }
        }
    }

    private fun updateLocalState(transform: (HeadphoneState) -> HeadphoneState) {
        val updated = synchronized(stateLock) {
            val next = transform(currentState)
            if (next != currentState) {
                currentState = next
                next
            } else {
                null
            }
        }
        if (updated != null) {
            _stateUpdates.tryEmit(updated)
        }
    }

    private suspend fun writeCommand(bytes: ByteArray) {
        if (closed || !transport.isConnected) {
            throw IOException("AirPods AAP transport not connected")
        }
        writeMutex.withLock {
            transport.write(bytes)
        }
    }

    private companion object {
        private const val INITIAL_SYNC_TIMEOUT_MS = 800L
    }
}

/**
 * Wire-level AirPods Pro 2 simulator speaking [AirPodsAapCodec] packets over [MdrTransport].
 */
class SimulatedAirPodsTransport : MdrTransport {

    @Volatile
    private var connected = false
    private val rxQueue = Channel<ByteArray>(Channel.UNLIMITED)
    private var pendingReadBuffer = ByteArray(0)
    private var pendingReadOffset = 0

    private var notificationsEnabled = false
    private var listeningModeByte = 0x02 // Noise Cancelling
    private var conversationalAwarenessByte = 0x01
    private var inEarDetectionByte = 0x01

    override val isConnected: Boolean get() = connected

    override suspend fun connect(address: String) {
        pendingReadBuffer = ByteArray(0)
        pendingReadOffset = 0
        notificationsEnabled = false
        listeningModeByte = 0x02
        conversationalAwarenessByte = 0x01
        inEarDetectionByte = 0x01
        connected = true
    }

    override suspend fun read(buffer: ByteArray): Int {
        if (!connected) throw IOException("Simulator disconnected")
        while (pendingReadOffset >= pendingReadBuffer.size) {
            val next = rxQueue.receiveCatching().getOrNull() ?: throw IOException("Simulator closed")
            if (next.isEmpty() && !connected) throw IOException("Simulator closed")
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
        if (bytes.size < 6) return

        // Handshake packet (00 00 04 00 01 00 ...)
        if (bytes[0] == 0x00.toByte() && bytes[4] == 0x01.toByte() && bytes[5] == 0x00.toByte()) {
            return
        }

        if (bytes[0] != 0x04.toByte() || bytes[2] != 0x04.toByte()) return
        when (AirPodsAapCodec.readOpcode(bytes)) {
            AirPodsAapCodec.OPCODE_ENABLE_NOTIFICATIONS -> {
                if (!notificationsEnabled) {
                    notificationsEnabled = true
                    emitInitialStatus()
                }
            }
            AirPodsAapCodec.OPCODE_SETTINGS -> if (bytes.size >= 8) {
                val settingId = bytes[6].toInt() and 0xFF
                val valByte = bytes[7].toInt() and 0xFF
                when (settingId) {
                    AirPodsAapCodec.SETTING_LISTENING_MODE -> {
                        listeningModeByte = valByte
                        rxQueue.trySend(AirPodsAapCodec.settingPacket(settingId, valByte))
                    }
                    AirPodsAapCodec.SETTING_CONVERSATIONAL_AWARENESS -> {
                        conversationalAwarenessByte = valByte
                        rxQueue.trySend(AirPodsAapCodec.settingPacket(settingId, valByte))
                    }
                    AirPodsAapCodec.SETTING_IN_EAR_DETECTION -> {
                        inEarDetectionByte = valByte
                        rxQueue.trySend(AirPodsAapCodec.settingPacket(settingId, valByte))
                    }
                }
            }
        }
    }

    override fun close() {
        connected = false
        rxQueue.trySend(ByteArray(0))
    }

    private fun emitInitialStatus() {
        rxQueue.trySend(buildBatteryPacket())
        rxQueue.trySend(
            AirPodsAapCodec.settingPacket(
                AirPodsAapCodec.SETTING_LISTENING_MODE,
                listeningModeByte
            )
        )
        rxQueue.trySend(
            AirPodsAapCodec.settingPacket(
                AirPodsAapCodec.SETTING_CONVERSATIONAL_AWARENESS,
                conversationalAwarenessByte
            )
        )
        rxQueue.trySend(
            AirPodsAapCodec.settingPacket(
                AirPodsAapCodec.SETTING_IN_EAR_DETECTION,
                inEarDetectionByte
            )
        )
    }

    private fun buildBatteryPacket(): ByteArray = byteArrayOf(
        0x04, 0x00, 0x04, 0x00,
        0x04, 0x00,
        0x03, // 3 components: Left, Right, Case
        AirPodsAapCodec.COMPONENT_LEFT.toByte(), 0x01, 91.toByte(), 0x02, 0x01,
        AirPodsAapCodec.COMPONENT_RIGHT.toByte(), 0x01, 87.toByte(), 0x02, 0x01,
        AirPodsAapCodec.COMPONENT_CASE.toByte(), 0x01, 64.toByte(), 0x02, 0x01
    )
}
