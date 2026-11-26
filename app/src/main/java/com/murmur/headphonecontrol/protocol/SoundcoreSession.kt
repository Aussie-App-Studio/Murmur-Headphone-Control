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
 * Anker Soundcore SPP control session over an [MdrTransport].
 */
class SoundcoreSession(
    private val transport: MdrTransport
) : HeadphoneSession {

    override val protocolVersion: MdrProtocolVersion = MdrProtocolVersion.SOUNDCORE

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val stateLock = Any()
    private val decoder = SoundcoreStreamDecoder()

    private var readerJob: Job? = null
    private var initialSyncWaiter: CompletableDeferred<Unit>? = null

    private var currentState: HeadphoneState = defaultSoundcoreState(
        address = "",
        deviceName = "Soundcore Headphones"
    )

    private val _stateUpdates = MutableSharedFlow<HeadphoneState>(extraBufferCapacity = 16)
    override val stateUpdates: SharedFlow<HeadphoneState> = _stateUpdates.asSharedFlow()

    private val _disconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val disconnected: SharedFlow<Unit> = _disconnected.asSharedFlow()

    override val isConnected: Boolean
        get() = transport.isConnected && readerJob?.isActive == true

    override suspend fun connectAndSync(address: String, deviceName: String): HeadphoneState {
        stopReader()
        transport.connect(address)
        decoder.clear()

        val initial = defaultSoundcoreState(
            address = address,
            deviceName = deviceName.ifBlank { "Soundcore Headphones" }
        )
        val syncWaiter = CompletableDeferred<Unit>()
        synchronized(stateLock) {
            currentState = initial
            initialSyncWaiter = syncWaiter
        }

        startReader()
        writeBytes(SoundcoreCodec.getState())

        withTimeoutOrNull(SYNC_TIMEOUT_MS) {
            syncWaiter.await()
        }

        return synchronized(stateLock) {
            initialSyncWaiter = null
            currentState = enforceSoundcoreDefaults(currentState)
            currentState
        }
    }

    override suspend fun pollBattery() {
        if (!isConnected) return
        writeBytes(SoundcoreCodec.getBattery())
    }

    override suspend fun setNoiseControl(state: NoiseControlState) {
        if (!isConnected) throw IOException("Soundcore session not connected")
        writeBytes(SoundcoreCodec.setSoundMode(state))
        val updated = synchronized(stateLock) {
            val next = enforceSoundcoreDefaults(
                currentState.copy(
                    noiseControl = currentState.noiseControl.copy(mode = state.mode)
                )
            )
            currentState = next
            next
        }
        _stateUpdates.tryEmit(updated)
    }

    override suspend fun setEqCustom(clearBass: Int, bands: List<Int>) {
        if (!isConnected) throw IOException("Soundcore session not connected")
        val normalizedBands = (0 until SOUNDCORE_BAND_COUNT).map { idx ->
            bands.getOrElse(idx) { 0 }.coerceIn(-6, 6)
        }
        writeBytes(SoundcoreCodec.setCustomEq(normalizedBands))
        val updated = synchronized(stateLock) {
            val next = enforceSoundcoreDefaults(
                currentState.copy(
                    equalizer = currentState.equalizer.copy(
                        presetCode = EqualizerPreset.MANUAL.wireByte.toInt() and 0xFF,
                        clearBass = 0,
                        bands = normalizedBands,
                        availablePresetCodes = SoundcoreCodec.supportedPresetCodes,
                        bandCount = SOUNDCORE_BAND_COUNT,
                        stepCount = SOUNDCORE_STEP_COUNT,
                        hasClearBass = false
                    )
                )
            )
            currentState = next
            next
        }
        _stateUpdates.tryEmit(updated)
    }

    override suspend fun setEqPreset(preset: EqualizerPreset) {
        if (!isConnected) throw IOException("Soundcore session not connected")
        val bands = SoundcoreCodec.presetBands(preset)
        writeBytes(SoundcoreCodec.setPresetEq(preset))
        val updated = synchronized(stateLock) {
            val next = enforceSoundcoreDefaults(
                currentState.copy(
                    equalizer = currentState.equalizer.copy(
                        presetCode = preset.wireByte.toInt() and 0xFF,
                        clearBass = 0,
                        bands = bands,
                        availablePresetCodes = SoundcoreCodec.supportedPresetCodes,
                        bandCount = SOUNDCORE_BAND_COUNT,
                        stepCount = SOUNDCORE_STEP_COUNT,
                        hasClearBass = false
                    )
                )
            )
            currentState = next
            next
        }
        _stateUpdates.tryEmit(updated)
    }

    override fun close() {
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
                    val packets = decoder.feed(buf, count)
                    for (packet in packets) {
                        handlePacket(packet)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Transport closed or failed
            } finally {
                synchronized(stateLock) {
                    initialSyncWaiter?.complete(Unit)
                    initialSyncWaiter = null
                }
                _disconnected.tryEmit(Unit)
            }
        }
    }

    private fun stopReader() {
        readerJob?.cancel()
        readerJob = null
        synchronized(stateLock) {
            initialSyncWaiter?.cancel()
            initialSyncWaiter = null
        }
    }

    private suspend fun writeBytes(bytes: ByteArray) {
        if (!transport.isConnected) throw IOException("Transport not connected")
        writeMutex.withLock {
            transport.write(bytes)
        }
    }

    private fun handlePacket(packet: SoundcorePacket) {
        var syncCompletedNow = false
        val updatedState: HeadphoneState? = synchronized(stateLock) {
            val prev = currentState
            val applied = enforceSoundcoreDefaults(SoundcoreCodec.applyPacket(prev, packet))
            currentState = applied

            if (packet.group == SoundcoreCodec.GROUP_INFO && packet.command == SoundcoreCodec.CMD_GET_STATE) {
                val waiter = initialSyncWaiter
                if (waiter != null && !waiter.isCompleted) {
                    waiter.complete(Unit)
                    syncCompletedNow = true
                }
            }

            if (!syncCompletedNow && applied != prev) applied else null
        }

        if (updatedState != null) {
            _stateUpdates.tryEmit(updatedState)
        }
    }

    private fun enforceSoundcoreDefaults(state: HeadphoneState): HeadphoneState {
        val hasDualBattery = state.battery.isDualBattery
        return state.copy(
            protocolVersion = MdrProtocolVersion.SOUNDCORE,
            customCapabilities = HeadphoneCapabilities.soundcore(hasDualBattery = hasDualBattery),
            equalizer = state.equalizer.copy(
                availablePresetCodes = state.equalizer.availablePresetCodes.ifEmpty {
                    SoundcoreCodec.supportedPresetCodes
                },
                bandCount = SOUNDCORE_BAND_COUNT,
                stepCount = SOUNDCORE_STEP_COUNT,
                hasClearBass = false
            )
        )
    }

    companion object {
        private const val SYNC_TIMEOUT_MS = 1500L
        private const val SOUNDCORE_BAND_COUNT = 8
        private const val SOUNDCORE_STEP_COUNT = 13

        private fun defaultSoundcoreState(address: String, deviceName: String): HeadphoneState =
            HeadphoneState(
                modelName = deviceName,
                firmwareVersion = "Soundcore SPP",
                bluetoothAddress = address,
                protocolVersion = MdrProtocolVersion.SOUNDCORE,
                equalizer = EqualizerState(
                    presetCode = EqualizerPreset.OFF.wireByte.toInt() and 0xFF,
                    clearBass = 0,
                    bands = List(SOUNDCORE_BAND_COUNT) { 0 },
                    availablePresetCodes = SoundcoreCodec.supportedPresetCodes,
                    bandCount = SOUNDCORE_BAND_COUNT,
                    stepCount = SOUNDCORE_STEP_COUNT,
                    hasClearBass = false
                ),
                customCapabilities = HeadphoneCapabilities.soundcore()
            )
    }
}

/**
 * Wire-level Soundcore Space Q45 simulator over [MdrTransport].
 * Responds to outbound `08 EE 00 00 00` packets with inbound `09 FF 00 00 01` replies.
 */
class SimulatedSoundcoreTransport : MdrTransport {

    @Volatile
    private var connected = false
    private val rxQueue = Channel<ByteArray>(Channel.UNLIMITED)
    private var pendingReadBuffer = ByteArray(0)
    private var pendingReadOffset = 0
    private val decoder = SoundcoreStreamDecoder()

    private var batteryLevel: Int = 84
    private var isCharging: Boolean = false
    private var noiseControlMode: NoiseControlMode = NoiseControlMode.NOISE_CANCELLING
    private var eqBands: List<Int> = List(8) { 0 }

    override val isConnected: Boolean get() = connected

    override suspend fun connect(address: String) {
        decoder.clear()
        pendingReadBuffer = ByteArray(0)
        pendingReadOffset = 0
        while (rxQueue.tryReceive().isSuccess) {
            // Drain stale buffered packets or close sentinels
        }
        connected = true
    }

    override suspend fun read(buffer: ByteArray): Int {
        if (!connected) throw IOException("Simulated Soundcore transport disconnected")
        while (pendingReadOffset >= pendingReadBuffer.size) {
            val next = rxQueue.receiveCatching().getOrNull()
                ?: throw IOException("Simulated Soundcore transport closed")
            if (next.isEmpty() && !connected) {
                throw IOException("Simulated Soundcore transport closed")
            }
            pendingReadBuffer = next
            pendingReadOffset = 0
        }
        val toCopy = minOf(buffer.size, pendingReadBuffer.size - pendingReadOffset)
        pendingReadBuffer.copyInto(buffer, 0, pendingReadOffset, pendingReadOffset + toCopy)
        pendingReadOffset += toCopy
        return toCopy
    }

    override suspend fun write(bytes: ByteArray) {
        if (!connected) throw IOException("Simulated Soundcore transport disconnected")
        for (packet in decoder.feed(bytes)) {
            if (packet.isInbound) continue
            handleOutboundPacket(packet)
        }
    }

    override fun close() {
        connected = false
        rxQueue.trySend(ByteArray(0))
    }

    private fun handleOutboundPacket(packet: SoundcorePacket) {
        when (packet.group) {
            SoundcoreCodec.GROUP_INFO -> when (packet.command) {
                SoundcoreCodec.CMD_GET_STATE -> sendInbound(
                    group = SoundcoreCodec.GROUP_INFO,
                    command = SoundcoreCodec.CMD_GET_STATE,
                    payload = buildFullStatePayload()
                )

                SoundcoreCodec.CMD_GET_BATTERY -> sendInbound(
                    group = SoundcoreCodec.GROUP_INFO,
                    command = SoundcoreCodec.CMD_GET_BATTERY,
                    payload = byteArrayOf(
                        batteryLevel.toByte(),
                        if (isCharging) 0x01 else 0x00
                    )
                )
            }

            SoundcoreCodec.GROUP_ANC -> when (packet.command) {
                SoundcoreCodec.CMD_SET_SOUND_MODE -> {
                    val modeByte = packet.payload.getOrNull(0)
                    val decoded = modeByte?.let { SoundcoreCodec.decodeSoundModeByte(it) }
                    if (decoded != null) {
                        noiseControlMode = decoded
                    }
                    sendInbound(
                        group = SoundcoreCodec.GROUP_ANC,
                        command = SoundcoreCodec.CMD_SET_SOUND_MODE,
                        payload = byteArrayOf(
                            SoundcoreCodec.encodeSoundModeByte(noiseControlMode),
                            0x00,
                            if (noiseControlMode == NoiseControlMode.AMBIENT_SOUND) 0x01 else 0x00,
                            0x00
                        )
                    )
                }
            }

            SoundcoreCodec.GROUP_EQ -> when (packet.command) {
                SoundcoreCodec.CMD_SET_EQ -> {
                    val bandsOffset = when {
                        packet.payload.size >= 10 -> 2
                        packet.payload.size >= 8 -> 0
                        else -> -1
                    }
                    if (bandsOffset >= 0) {
                        eqBands = (0 until 8).map { idx ->
                            val raw = packet.payload[bandsOffset + idx].toInt() and 0xFF
                            ((raw - 120) / 10).coerceIn(-6, 6)
                        }
                    }
                    val replyPayload = ByteArray(10)
                    replyPayload[0] = 0xFE.toByte()
                    replyPayload[1] = 0xFE.toByte()
                    for (i in 0 until 8) {
                        replyPayload[2 + i] = ((eqBands[i].coerceIn(-6, 6) * 10) + 120).toByte()
                    }
                    sendInbound(
                        group = SoundcoreCodec.GROUP_EQ,
                        command = SoundcoreCodec.CMD_SET_EQ,
                        payload = replyPayload
                    )
                }
            }
        }
    }

    private fun buildFullStatePayload(): ByteArray {
        val payload = ByteArray(SoundcoreCodec.STATE_PAYLOAD_MIN_OVER_EAR_SIZE)
        payload[SoundcoreCodec.STATE_OFFSET_BATTERY_LEVEL] = batteryLevel.toByte()
        payload[SoundcoreCodec.STATE_OFFSET_BATTERY_CHARGING] = if (isCharging) 0x01 else 0x00
        payload[14] = 0xFE.toByte()
        payload[15] = 0xFE.toByte()
        for (i in 0 until 8) {
            payload[SoundcoreCodec.STATE_OFFSET_EQ_BANDS + i] =
                ((eqBands.getOrElse(i) { 0 }.coerceIn(-6, 6) * 10) + 120).toByte()
        }
        payload[SoundcoreCodec.STATE_OFFSET_SOUND_MODE] =
            SoundcoreCodec.encodeSoundModeByte(noiseControlMode)
        return payload
    }

    private fun sendInbound(group: Int, command: Int, payload: ByteArray) {
        val encoded = SoundcoreCodec.encode(
            SoundcorePacket(
                group = group,
                command = command,
                payload = payload,
                isInbound = true
            )
        )
        rxQueue.trySend(encoded)
    }
}
