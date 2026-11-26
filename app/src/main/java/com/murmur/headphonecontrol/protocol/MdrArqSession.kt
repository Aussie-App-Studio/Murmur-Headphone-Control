package com.murmur.headphonecontrol.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class IncomingMdrMessage(
    val table: MdrDataType,
    val payload: ByteArray
)

/**
 * Reliable 1-bit alternating Stop-and-Wait ARQ session over an [MdrTransport].
 * Adapted from Sony Device Center's SonyProtocolSession (MIT) into pure Kotlin Coroutines.
 */
class MdrArqSession(
    private val transport: MdrTransport,
    private val ackTimeoutMs: Long = 750L,
    private val maxRetries: Int = 5
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendMutex = Mutex()
    private val writeMutex = Mutex()
    private val decoder = MdrStreamDecoder()

    private val txSeq = AtomicInteger(0)
    private var lastRxSeq: Int? = null
    private var readerJob: Job? = null

    private var ackWaiter: CompletableDeferred<Unit>? = null
    private val responseWaiters = mutableListOf<PendingWaiter>()
    private val waiterLock = Any()

    private val _messages = MutableSharedFlow<IncomingMdrMessage>(extraBufferCapacity = 64)
    val messages: SharedFlow<IncomingMdrMessage> = _messages.asSharedFlow()

    private val _disconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val disconnected: SharedFlow<Unit> = _disconnected.asSharedFlow()

    // Slider coalescing state
    private val latestPayloads = ConcurrentHashMap<String, Pair<MdrDataType, ByteArray>>()
    private val activeCoalesceKeys = ConcurrentHashMap.newKeySet<String>()

    private data class PendingWaiter(
        val table: MdrDataType,
        val expectedOpcode: Int,
        val expectedSubtype: Int?,
        val deferred: CompletableDeferred<ByteArray>
    )

    val isConnected: Boolean get() = transport.isConnected && readerJob?.isActive == true

    suspend fun connect(address: String) {
        disconnect()
        transport.connect(address)
        txSeq.set(0)
        lastRxSeq = null
        decoder.clear()
        startReader()
    }

    fun startReader() {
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
                // Transport or stream closed cleanly
            } finally {
                failAllPending(IOException("Bluetooth link closed"))
                _disconnected.tryEmit(Unit)
            }
        }
    }

    fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        transport.close()
        decoder.clear()
        failAllPending(IOException("Disconnected"))
    }

    fun close() {
        disconnect()
        scope.cancel()
    }

    suspend fun send(
        payload: ByteArray,
        table: MdrDataType = MdrDataType.DATA_MDR
    ) {
        if (!transport.isConnected) throw IOException("Transport not connected")

        sendMutex.withLock {
            val seq = txSeq.get() and 0x01
            val frame = MdrFrame(type = table, sequence = seq, payload = payload)
            val encoded = MdrFrameCodec.encode(frame)

            var acked = false
            for (attempt in 0 until maxRetries) {
                val waiter = CompletableDeferred<Unit>()
                synchronized(waiterLock) { ackWaiter = waiter }

                writeMutex.withLock {
                    transport.write(encoded)
                }

                val ok = withTimeoutOrNull(ackTimeoutMs) {
                    waiter.await()
                    true
                } ?: false

                if (ok) {
                    acked = true
                    break
                }
            }

            if (!acked) {
                synchronized(waiterLock) { ackWaiter = null }
                throw IOException("Timeout waiting for ACK after $maxRetries attempts")
            }
        }
    }

    suspend fun query(
        payload: ByteArray,
        expectedOpcode: Int,
        expectedSubtype: Int? = null,
        table: MdrDataType = MdrDataType.DATA_MDR,
        timeoutMs: Long = 1500L
    ): ByteArray {
        val deferred = CompletableDeferred<ByteArray>()
        val waiter = PendingWaiter(table, expectedOpcode, expectedSubtype, deferred)
        synchronized(waiterLock) {
            responseWaiters.add(waiter)
        }
        try {
            send(payload, table)
            return withTimeoutOrNull(timeoutMs) { deferred.await() }
                ?: throw IOException("Timeout waiting for reply 0x${expectedOpcode.toString(16)}")
        } finally {
            synchronized(waiterLock) {
                responseWaiters.remove(waiter)
            }
        }
    }

    /**
     * Coalesces rapid slider updates (e.g. Ambient 1..20 or EQ bands) so only the
     * latest value is transmitted while a previous write is in flight.
     */
    fun sendLatest(
        key: String,
        payload: ByteArray,
        table: MdrDataType = MdrDataType.DATA_MDR,
        onError: (Throwable) -> Unit = {}
    ) {
        latestPayloads[key] = table to payload
        if (!activeCoalesceKeys.add(key)) return

        scope.launch {
            try {
                while (true) {
                    val next = latestPayloads.remove(key) ?: break
                    send(next.second, next.first)
                }
            } catch (t: Throwable) {
                onError(t)
            } finally {
                activeCoalesceKeys.remove(key)
                // Re-check in case an update arrived right before removal
                if (latestPayloads.containsKey(key) && activeCoalesceKeys.add(key)) {
                    launch {
                        try {
                            while (true) {
                                val next = latestPayloads.remove(key) ?: break
                                send(next.second, next.first)
                            }
                        } catch (t: Throwable) {
                            onError(t)
                        } finally {
                            activeCoalesceKeys.remove(key)
                        }
                    }
                }
            }
        }
    }

    private suspend fun handleFrame(frame: MdrFrame) {
        if (frame.type == MdrDataType.ACK) {
            txSeq.set(frame.sequence and 0x01)
            val waiter = synchronized(waiterLock) {
                val w = ackWaiter
                ackWaiter = null
                w
            }
            waiter?.complete(Unit)
            return
        }

        // Send ACK back immediately with toggled 1-bit sequence
        val ackFrame = MdrFrame(
            type = MdrDataType.ACK,
            sequence = 1 - (frame.sequence and 0x01),
            payload = ByteArray(0)
        )
        try {
            val ackBytes = MdrFrameCodec.encode(ackFrame)
            writeMutex.withLock {
                transport.write(ackBytes)
            }
        } catch (_: IOException) {
            return
        }

        // Suppress duplicate retransmissions
        if (lastRxSeq == frame.sequence) return
        lastRxSeq = frame.sequence

        val payload = frame.payload
        if (payload.isEmpty()) return

        val opcode = payload[0].toInt() and 0xFF
        val subtype = if (payload.size >= 2) payload[1].toInt() and 0xFF else null

        val matched = synchronized(waiterLock) {
            val idx = responseWaiters.indexOfFirst { w ->
                w.table == frame.type &&
                    w.expectedOpcode == opcode &&
                    (w.expectedSubtype == null || w.expectedSubtype == subtype)
            }
            if (idx >= 0) responseWaiters.removeAt(idx) else null
        }

        matched?.deferred?.complete(payload)
        _messages.tryEmit(IncomingMdrMessage(frame.type, payload))
    }

    private fun failAllPending(error: Throwable) {
        synchronized(waiterLock) {
            ackWaiter?.completeExceptionally(error)
            ackWaiter = null
            responseWaiters.forEach { it.deferred.completeExceptionally(error) }
            responseWaiters.clear()
        }
    }
}
