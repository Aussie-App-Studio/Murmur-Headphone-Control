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
 * [HeadphoneSession] implementation for Bose headphones speaking the BMAP RFCOMM protocol.
 */
class BoseBmapSession(
    private val transport: MdrTransport
) : HeadphoneSession {

    override val protocolVersion: MdrProtocolVersion = MdrProtocolVersion.BOSE_BMAP

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val stateLock = Any()
    private val waiterLock = Any()
    private val decoder = BoseBmapStreamDecoder()
    private val responseWaiters = mutableListOf<PendingWaiter>()

    private var readerJob: Job? = null

    @Volatile
    private var synced = false

    private var currentState: HeadphoneState = HeadphoneState(
        modelName = "Bose Headphones",
        protocolVersion = MdrProtocolVersion.BOSE_BMAP,
        customCapabilities = HeadphoneCapabilities.boseBmap()
    )

    private val _stateUpdates = MutableSharedFlow<HeadphoneState>(extraBufferCapacity = 32)
    override val stateUpdates: SharedFlow<HeadphoneState> = _stateUpdates.asSharedFlow()

    private val _disconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val disconnected: SharedFlow<Unit> = _disconnected.asSharedFlow()

    private data class PendingWaiter(
        val block: Int,
        val func: Int,
        val deferred: CompletableDeferred<BoseBmapFrame>
    )

    override val isConnected: Boolean
        get() = transport.isConnected && readerJob?.isActive == true

    override suspend fun connectAndSync(address: String, deviceName: String): HeadphoneState {
        stopReader()
        decoder.clear()
        synced = false

        synchronized(stateLock) {
            currentState = HeadphoneState(
                modelName = deviceName.ifBlank { "Bose Headphones" },
                bluetoothAddress = address,
                protocolVersion = MdrProtocolVersion.BOSE_BMAP,
                customCapabilities = HeadphoneCapabilities.boseBmap()
            )
        }

        transport.connect(address)
        startReader()

        runCatching {
            queryAndAwait(
                BoseBmapCodec.BLOCK_SETTINGS,
                BoseBmapCodec.FUNC_DEVICE_NAME,
                BoseBmapCodec.getDeviceName()
            )
        }
        runCatching {
            queryAndAwait(
                BoseBmapCodec.BLOCK_PRODUCT_INFO,
                BoseBmapCodec.FUNC_FIRMWARE_VERSION,
                BoseBmapCodec.getFirmwareVersion()
            )
        }
        runCatching {
            queryAndAwait(
                BoseBmapCodec.BLOCK_STATUS,
                BoseBmapCodec.FUNC_BATTERY,
                BoseBmapCodec.getBattery()
            )
        }
        runCatching {
            queryAndAwait(
                BoseBmapCodec.BLOCK_SETTINGS,
                BoseBmapCodec.FUNC_NOISE_CONTROL,
                BoseBmapCodec.getNoiseControl()
            )
        }
        runCatching {
            queryAndAwait(
                BoseBmapCodec.BLOCK_SETTINGS,
                BoseBmapCodec.FUNC_AUTO_OFF,
                BoseBmapCodec.getAutoOff()
            )
        }
        runCatching {
            queryAndAwait(
                BoseBmapCodec.BLOCK_SETTINGS,
                BoseBmapCodec.FUNC_VOICE_PROMPTS,
                BoseBmapCodec.getVoicePrompts()
            )
        }
        runCatching {
            queryAndAwait(
                BoseBmapCodec.BLOCK_DEVICE_MANAGEMENT,
                BoseBmapCodec.FUNC_PAIRED_DEVICES,
                BoseBmapCodec.getPairedDevices()
            )
        }

        val finalState = synchronized(stateLock) {
            currentState = currentState.copy(
                bluetoothAddress = address,
                protocolVersion = MdrProtocolVersion.BOSE_BMAP,
                customCapabilities = HeadphoneCapabilities.boseBmap()
            )
            currentState
        }
        synced = true
        return finalState
    }

    override suspend fun pollBattery() {
        if (!isConnected) return
        runCatching {
            queryAndAwait(
                BoseBmapCodec.BLOCK_STATUS,
                BoseBmapCodec.FUNC_BATTERY,
                BoseBmapCodec.getBattery()
            )
        }
    }

    override suspend fun setNoiseControl(state: NoiseControlState) {
        if (!transport.isConnected) throw IOException("Transport not connected")
        queryAndAwait(
            BoseBmapCodec.BLOCK_SETTINGS,
            BoseBmapCodec.FUNC_NOISE_CONTROL,
            BoseBmapCodec.setNoiseControl(state),
            timeoutMs = SET_TIMEOUT_MS
        )
    }

    override suspend fun setAutoPowerOff(mode: AutoPowerOff) {
        if (!transport.isConnected) throw IOException("Transport not connected")
        queryAndAwait(
            BoseBmapCodec.BLOCK_SETTINGS,
            BoseBmapCodec.FUNC_AUTO_OFF,
            BoseBmapCodec.setAutoOff(mode),
            timeoutMs = SET_TIMEOUT_MS
        )
    }

    override suspend fun setVoiceGuidance(enabled: Boolean) {
        if (!transport.isConnected) throw IOException("Transport not connected")
        queryAndAwait(
            BoseBmapCodec.BLOCK_SETTINGS,
            BoseBmapCodec.FUNC_VOICE_PROMPTS,
            BoseBmapCodec.setVoicePrompts(enabled),
            timeoutMs = SET_TIMEOUT_MS
        )
    }

    override fun close() {
        synced = false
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
                        handleFrame(frame)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Transport closed or read failed
            } finally {
                synced = false
                failAllPending(IOException("Bluetooth link closed"))
                _disconnected.tryEmit(Unit)
            }
        }
    }

    private fun stopReader() {
        readerJob?.cancel()
        readerJob = null
        failAllPending(IOException("Disconnected"))
    }

    private fun handleFrame(frame: BoseBmapFrame) {
        if (frame.op == BoseBmapCodec.OP_STATUS || frame.op == BoseBmapCodec.OP_RESULT) {
            var changed = false
            val next = synchronized(stateLock) {
                val updated = BoseBmapCodec.applyFrame(currentState, frame)
                if (updated != currentState) {
                    currentState = updated
                    changed = true
                }
                updated
            }
            if (synced && changed) {
                _stateUpdates.tryEmit(next)
            }
        }

        if (frame.op == BoseBmapCodec.OP_STATUS ||
            frame.op == BoseBmapCodec.OP_RESULT ||
            frame.op == BoseBmapCodec.OP_ERROR
        ) {
            val matched = synchronized(waiterLock) {
                val idx = responseWaiters.indexOfFirst { it.block == frame.block && it.func == frame.func }
                if (idx >= 0) responseWaiters.removeAt(idx) else null
            }
            matched?.deferred?.complete(frame)
        }
    }

    private suspend fun queryAndAwait(
        block: Int,
        func: Int,
        encodedCommand: ByteArray,
        timeoutMs: Long = SYNC_TIMEOUT_MS
    ): BoseBmapFrame? {
        if (!transport.isConnected) throw IOException("Transport not connected")
        val waiter = PendingWaiter(block, func, CompletableDeferred())
        synchronized(waiterLock) {
            responseWaiters.add(waiter)
        }
        return try {
            writeMutex.withLock {
                transport.write(encodedCommand)
            }
            withTimeoutOrNull(timeoutMs) {
                waiter.deferred.await()
            }
        } finally {
            synchronized(waiterLock) {
                responseWaiters.remove(waiter)
            }
        }
    }

    private fun failAllPending(cause: Throwable) {
        synchronized(waiterLock) {
            responseWaiters.forEach { it.deferred.completeExceptionally(cause) }
            responseWaiters.clear()
        }
    }

    companion object {
        private const val SYNC_TIMEOUT_MS = 750L
        private const val SET_TIMEOUT_MS = 1000L
    }
}

/**
 * Stateful Bose QC Ultra simulator over [BoseBmapCodec] / [BoseBmapStreamDecoder]
 * for unit tests and local dev simulation.
 */
class SimulatedBoseTransport : MdrTransport {

    @Volatile
    private var connected = false
    private var rxQueue = Channel<ByteArray>(Channel.UNLIMITED)
    private var pendingReadBuffer = ByteArray(0)
    private var pendingReadOffset = 0
    private val decoder = BoseBmapStreamDecoder()

    var state: HeadphoneState = initialState()
        private set

    override val isConnected: Boolean get() = connected

    override suspend fun connect(address: String) {
        decoder.clear()
        rxQueue.close()
        rxQueue = Channel(Channel.UNLIMITED)
        pendingReadBuffer = ByteArray(0)
        pendingReadOffset = 0
        state = state.copy(bluetoothAddress = address)
        connected = true
    }

    override suspend fun read(buffer: ByteArray): Int {
        if (!connected) throw IOException("Simulator disconnected")
        while (pendingReadOffset >= pendingReadBuffer.size) {
            val next = rxQueue.receiveCatching().getOrNull() ?: throw IOException("Simulator closed")
            if (!connected) throw IOException("Simulator disconnected")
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
        rxQueue.close()
    }

    fun simulateBatteryDrop(deltaPercent: Int = 5) {
        val current = state.battery.level ?: 81
        val next = (current - deltaPercent).coerceIn(1, 100)
        state = state.copy(battery = state.battery.copy(level = next))
        emitStatus(
            BoseBmapCodec.BLOCK_STATUS,
            BoseBmapCodec.FUNC_BATTERY,
            byteArrayOf(next.toByte())
        )
    }

    private fun handleCommand(frame: BoseBmapFrame) {
        val key = frame.block to frame.func
        when (frame.op) {
            BoseBmapCodec.OP_GET -> handleGet(key)
            BoseBmapCodec.OP_SET, BoseBmapCodec.OP_SETGET -> handleSet(key, frame.payload, replyStatus = frame.op == BoseBmapCodec.OP_SETGET)
        }
    }

    private fun handleGet(key: Pair<Int, Int>) {
        when (key) {
            BoseBmapCodec.BLOCK_PRODUCT_INFO to BoseBmapCodec.FUNC_FIRMWARE_VERSION ->
                emitStatus(key.first, key.second, state.firmwareVersion.toByteArray(Charsets.UTF_8))

            BoseBmapCodec.BLOCK_SETTINGS to BoseBmapCodec.FUNC_DEVICE_NAME ->
                emitStatus(key.first, key.second, state.modelName.toByteArray(Charsets.UTF_8))

            BoseBmapCodec.BLOCK_SETTINGS to BoseBmapCodec.FUNC_VOICE_PROMPTS ->
                emitStatus(key.first, key.second, byteArrayOf(if (state.voiceGuidanceEnabled) 0x01 else 0x00))

            BoseBmapCodec.BLOCK_SETTINGS to BoseBmapCodec.FUNC_AUTO_OFF ->
                emitStatus(key.first, key.second, byteArrayOf(autoOffMinutesByte(state.autoPowerOff)))

            BoseBmapCodec.BLOCK_SETTINGS to BoseBmapCodec.FUNC_NOISE_CONTROL ->
                emitStatus(key.first, key.second, byteArrayOf(noiseControlByte(state.noiseControl.mode)))

            BoseBmapCodec.BLOCK_STATUS to BoseBmapCodec.FUNC_BATTERY ->
                emitStatus(key.first, key.second, byteArrayOf((state.battery.level ?: 81).coerceIn(0, 100).toByte()))

            BoseBmapCodec.BLOCK_DEVICE_MANAGEMENT to BoseBmapCodec.FUNC_PAIRED_DEVICES ->
                emitStatus(
                    key.first,
                    key.second,
                    byteArrayOf(0x01, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66)
                )

            else -> emitError(key.first, key.second)
        }
    }

    private fun handleSet(key: Pair<Int, Int>, payload: ByteArray, replyStatus: Boolean) {
        when (key) {
            BoseBmapCodec.BLOCK_SETTINGS to BoseBmapCodec.FUNC_VOICE_PROMPTS -> {
                val enabled = payload.firstOrNull()?.let { (it.toInt() and 0xFF) != 0 } ?: state.voiceGuidanceEnabled
                state = state.copy(voiceGuidanceEnabled = enabled)
                if (replyStatus) {
                    emitStatus(key.first, key.second, byteArrayOf(if (enabled) 0x01 else 0x00))
                }
            }

            BoseBmapCodec.BLOCK_SETTINGS to BoseBmapCodec.FUNC_AUTO_OFF -> {
                val minutes = payload.firstOrNull()?.let { it.toInt() and 0xFF }
                if (minutes != null) {
                    val mapped = when (minutes) {
                        0 -> AutoPowerOff.NEVER
                        5 -> AutoPowerOff.AFTER_5_MIN
                        15 -> AutoPowerOff.AFTER_15_MIN
                        30 -> AutoPowerOff.AFTER_30_MIN
                        60 -> AutoPowerOff.AFTER_1_HOUR
                        180 -> AutoPowerOff.AFTER_3_HOURS
                        else -> AutoPowerOff.AFTER_30_MIN
                    }
                    state = state.copy(autoPowerOff = mapped)
                }
                if (replyStatus) {
                    emitStatus(key.first, key.second, byteArrayOf(autoOffMinutesByte(state.autoPowerOff)))
                }
            }

            BoseBmapCodec.BLOCK_SETTINGS to BoseBmapCodec.FUNC_NOISE_CONTROL -> {
                val raw = payload.firstOrNull()?.let { it.toInt() and 0xFF }
                val mode = when (raw) {
                    0x00 -> NoiseControlMode.OFF
                    0x01 -> NoiseControlMode.NOISE_CANCELLING
                    0x03 -> NoiseControlMode.AMBIENT_SOUND
                    else -> null
                }
                if (mode != null) {
                    state = state.copy(noiseControl = state.noiseControl.copy(mode = mode))
                }
                if (replyStatus) {
                    emitStatus(key.first, key.second, byteArrayOf(noiseControlByte(state.noiseControl.mode)))
                }
            }

            else -> if (replyStatus) emitError(key.first, key.second)
        }
    }

    private fun emitStatus(block: Int, func: Int, payload: ByteArray) {
        rxQueue.trySend(
            BoseBmapCodec.encode(
                BoseBmapFrame(
                    block = block,
                    func = func,
                    op = BoseBmapCodec.OP_STATUS,
                    payload = payload
                )
            )
        )
    }

    private fun emitError(block: Int, func: Int) {
        rxQueue.trySend(
            BoseBmapCodec.encode(
                BoseBmapFrame(
                    block = block,
                    func = func,
                    op = BoseBmapCodec.OP_ERROR,
                    payload = byteArrayOf(0x01)
                )
            )
        )
    }

    companion object {
        private fun initialState(): HeadphoneState = HeadphoneState(
            modelName = "Bose QC Ultra",
            firmwareVersion = "1.6.7",
            protocolVersion = MdrProtocolVersion.BOSE_BMAP,
            battery = BatteryState(level = 81, chargingStatus = ChargingStatus.NOT_CHARGING),
            noiseControl = NoiseControlState(mode = NoiseControlMode.NOISE_CANCELLING),
            autoPowerOff = AutoPowerOff.AFTER_30_MIN,
            voiceGuidanceEnabled = true,
            customCapabilities = HeadphoneCapabilities.boseBmap()
        )

        private fun noiseControlByte(mode: NoiseControlMode): Byte = when (mode) {
            NoiseControlMode.OFF -> 0x00
            NoiseControlMode.NOISE_CANCELLING -> 0x01
            NoiseControlMode.AMBIENT_SOUND -> 0x03
        }

        private fun autoOffMinutesByte(mode: AutoPowerOff): Byte = when (mode) {
            AutoPowerOff.NEVER -> 0x00
            AutoPowerOff.AFTER_5_MIN -> 5
            AutoPowerOff.AFTER_15_MIN -> 15
            AutoPowerOff.AFTER_30_MIN -> 30
            AutoPowerOff.AFTER_1_HOUR -> 60
            AutoPowerOff.AFTER_3_HOURS -> 180.toByte()
            else -> 20
        }
    }
}
