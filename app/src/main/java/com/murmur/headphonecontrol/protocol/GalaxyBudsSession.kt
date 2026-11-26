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
 * Samsung Galaxy Buds [HeadphoneSession] over an RFCOMM [MdrTransport].
 */
class GalaxyBudsSession(
    private val transport: MdrTransport
) : HeadphoneSession {

    override val protocolVersion: MdrProtocolVersion = MdrProtocolVersion.GALAXY_BUDS

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val stateLock = Any()
    private val decoder = GalaxyBudsStreamDecoder()

    private val _stateUpdates = MutableSharedFlow<HeadphoneState>(extraBufferCapacity = 32)
    override val stateUpdates: SharedFlow<HeadphoneState> = _stateUpdates.asSharedFlow()

    private val _disconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val disconnected: SharedFlow<Unit> = _disconnected.asSharedFlow()

    @Volatile
    private var closed = false
    private var readerJob: Job? = null
    private var initialSyncWaiter: CompletableDeferred<Unit>? = null

    private var currentState: HeadphoneState = HeadphoneState()

    override val isConnected: Boolean
        get() = !closed && transport.isConnected && readerJob?.isActive == true

    override suspend fun connectAndSync(address: String, deviceName: String): HeadphoneState {
        stopReader()
        decoder.clear()
        closed = false

        val initial = HeadphoneState(
            modelName = deviceName.ifBlank { "Galaxy Buds" },
            firmwareVersion = "Galaxy Buds",
            bluetoothAddress = address,
            protocolVersion = MdrProtocolVersion.GALAXY_BUDS,
            hasTable2 = false,
            equalizer = EqualizerState(
                presetCode = EqualizerPreset.OFF.wireByte.toInt() and 0xFF,
                availablePresetCodes = GalaxyBudsCodec.SUPPORTED_EQ_PRESET_CODES,
                bandCount = 5,
                stepCount = 21,
                hasClearBass = false
            ),
            generalSettings = listOf(
                GeneralSetting(id = 0xD1, key = "TOUCH_PANEL_SETTING", isOn = true),
                GeneralSetting(id = 0xD2, key = "MULTIPOINT_SETTING", isOn = true)
            ),
            customCapabilities = HeadphoneCapabilities.galaxyBuds()
        )
        synchronized(stateLock) {
            currentState = initial
        }

        val syncWaiter = CompletableDeferred<Unit>()
        initialSyncWaiter = syncWaiter

        transport.connect(address)
        startReader()

        withTimeoutOrNull(INITIAL_SYNC_TIMEOUT_MS) {
            syncWaiter.await()
        }
        initialSyncWaiter = null

        return synchronized(stateLock) { currentState }
    }

    override suspend fun pollBattery() {
        // Galaxy Buds report battery changes proactively via MSG_STATUS_UPDATED / MSG_EXTENDED_STATUS_UPDATED.
    }

    override suspend fun setNoiseControl(state: NoiseControlState) {
        writeCommand(GalaxyBudsCodec.setNoiseControl(state))
        updateLocalState { curr ->
            curr.copy(noiseControl = state)
        }
    }

    override suspend fun setEqPreset(preset: EqualizerPreset) {
        writeCommand(GalaxyBudsCodec.setEqualizer(preset))
        val mapped = GalaxyBudsCodec.indexToEqualizerPreset(
            GalaxyBudsCodec.equalizerPresetToIndex(preset)
        )
        updateLocalState { curr ->
            curr.copy(
                equalizer = curr.equalizer.copy(
                    presetCode = mapped.wireByte.toInt() and 0xFF,
                    availablePresetCodes = GalaxyBudsCodec.SUPPORTED_EQ_PRESET_CODES
                )
            )
        }
    }

    override suspend fun setTouchPanelEnabled(enabled: Boolean) {
        val locked = !enabled
        writeCommand(GalaxyBudsCodec.setTouchpadLock(locked))
        updateLocalState { curr ->
            curr.copy(
                generalSettings = GalaxyBudsCodec.upsertGeneralSetting(
                    curr.generalSettings,
                    id = 0xD1,
                    key = "TOUCH_PANEL_SETTING",
                    isOn = enabled
                )
            )
        }
    }

    override suspend fun setMultipointEnabled(enabled: Boolean) {
        writeCommand(GalaxyBudsCodec.setSeamlessConnection(enabled))
        updateLocalState { curr ->
            curr.copy(
                generalSettings = GalaxyBudsCodec.upsertGeneralSetting(
                    curr.generalSettings,
                    id = 0xD2,
                    key = "MULTIPOINT_SETTING",
                    isOn = enabled
                )
            )
        }
    }

    override fun close() {
        closed = true
        initialSyncWaiter?.complete(Unit)
        initialSyncWaiter = null
        stopReader()
        transport.close()
        decoder.clear()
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
                    val frames = decoder.feed(buf, count)
                    for (frame in frames) {
                        handleIncomingFrame(frame)
                    }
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

    private fun handleIncomingFrame(frame: GalaxyBudsFrame) {
        updateLocalState { curr ->
            GalaxyBudsCodec.applyFrame(curr, frame)
        }
        if (frame.msgId == GalaxyBudsCodec.MSG_EXTENDED_STATUS_UPDATED) {
            initialSyncWaiter?.complete(Unit)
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
            throw IOException("Galaxy Buds transport not connected")
        }
        writeMutex.withLock {
            transport.write(bytes)
        }
    }

    private companion object {
        private const val INITIAL_SYNC_TIMEOUT_MS = 1500L
    }
}

/**
 * Wire-level stateful Galaxy Buds2 Pro simulator speaking [GalaxyBudsCodec] frames
 * over [MdrTransport].
 */
class SimulatedGalaxyBudsTransport : MdrTransport {

    @Volatile
    private var connected = false
    private val rxQueue = Channel<ByteArray>(Channel.UNLIMITED)
    private var pendingReadBuffer = ByteArray(0)
    private var pendingReadOffset = 0
    private val decoder = GalaxyBudsStreamDecoder()

    private var leftBattery: Int = 88
    private var rightBattery: Int = 84
    private var caseBattery: Int = 72
    private var noiseControlMode: NoiseControlMode = NoiseControlMode.NOISE_CANCELLING
    private var ambientLevel: Int = 10
    private var eqPresetIndex: Int = 0
    private var touchLocked: Boolean = false
    private var seamlessConnection: Boolean = true

    override val isConnected: Boolean get() = connected

    override suspend fun connect(address: String) {
        decoder.clear()
        pendingReadBuffer = ByteArray(0)
        pendingReadOffset = 0
        leftBattery = 88
        rightBattery = 84
        caseBattery = 72
        noiseControlMode = NoiseControlMode.NOISE_CANCELLING
        ambientLevel = 10
        eqPresetIndex = 0
        touchLocked = false
        seamlessConnection = true
        connected = true
        emitExtendedStatus()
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
        for (frame in decoder.feed(bytes)) {
            handleCommand(frame)
        }
    }

    override fun close() {
        connected = false
        rxQueue.trySend(ByteArray(0))
    }

    private fun handleCommand(frame: GalaxyBudsFrame) {
        when (frame.msgId) {
            GalaxyBudsCodec.MSG_SET_NOISE_CONTROLS -> {
                val modeByte = frame.payload.getOrNull(0)?.toInt()?.and(0xFF)
                noiseControlMode = when (modeByte) {
                    0x00 -> NoiseControlMode.OFF
                    0x01 -> NoiseControlMode.NOISE_CANCELLING
                    0x02 -> NoiseControlMode.AMBIENT_SOUND
                    else -> noiseControlMode
                }
                emitResponseAck(GalaxyBudsCodec.MSG_SET_NOISE_CONTROLS)
                emitExtendedStatus()
            }
            GalaxyBudsCodec.MSG_EQUALIZER -> {
                val eqByte = frame.payload.getOrNull(0)?.toInt()?.and(0xFF)
                if (eqByte != null) {
                    eqPresetIndex = eqByte.coerceIn(0, 5)
                }
                emitResponseAck(GalaxyBudsCodec.MSG_EQUALIZER)
                emitExtendedStatus()
            }
            GalaxyBudsCodec.MSG_LOCK_TOUCHPAD -> {
                val lockByte = frame.payload.getOrNull(0)?.toInt()?.and(0xFF)
                if (lockByte != null) {
                    touchLocked = lockByte != 0
                }
                emitResponseAck(GalaxyBudsCodec.MSG_LOCK_TOUCHPAD)
                emitExtendedStatus()
            }
            GalaxyBudsCodec.MSG_SET_SEAMLESS_CONNECTION -> {
                val seamlessByte = frame.payload.getOrNull(0)?.toInt()?.and(0xFF)
                if (seamlessByte != null) {
                    seamlessConnection = seamlessByte != 0
                }
                emitResponseAck(GalaxyBudsCodec.MSG_SET_SEAMLESS_CONNECTION)
                emitExtendedStatus()
            }
        }
    }

    private fun emitResponseAck(msgId: Int) {
        val ack = GalaxyBudsCodec.encode(
            GalaxyBudsFrame(msgId = msgId, payload = byteArrayOf(0x00), isResponse = true)
        )
        rxQueue.trySend(ack)
    }

    private fun emitExtendedStatus() {
        val ncByte: Byte = when (noiseControlMode) {
            NoiseControlMode.OFF -> 0x00
            NoiseControlMode.NOISE_CANCELLING -> 0x01
            NoiseControlMode.AMBIENT_SOUND -> 0x02
        }
        val payload = byteArrayOf(
            0x0C,                                       // [0] revision
            0x00,                                       // [1] earType
            leftBattery.toByte(),                       // [2] batteryL
            rightBattery.toByte(),                      // [3] batteryR
            0x01,                                       // [4] coupled
            0x00,                                       // [5] mainConnection
            0x11,                                       // [6] wearState
            caseBattery.toByte(),                       // [7] batteryCase
            eqPresetIndex.toByte(),                     // [8] equalizer preset index
            ambientLevel.toByte(),                      // [9] ambient level
            ncByte,                                     // [10] noise control mode
            if (touchLocked) 0x01 else 0x00,            // [11] touch lock
            if (seamlessConnection) 0x01 else 0x00      // [12] seamless connection
        )
        val encoded = GalaxyBudsCodec.encode(
            GalaxyBudsFrame(
                msgId = GalaxyBudsCodec.MSG_EXTENDED_STATUS_UPDATED,
                payload = payload,
                isResponse = false
            )
        )
        rxQueue.trySend(encoded)
    }
}
