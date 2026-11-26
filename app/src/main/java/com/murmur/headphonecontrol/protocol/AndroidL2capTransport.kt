package com.murmur.headphonecontrol.protocol

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.InvocationTargetException

/**
 * Classic Bluetooth L2CAP socket transport for Apple Accessory Protocol (AAP) on PSM 0x1001.
 * Uses Android's hidden `createL2capSocket` / `createInsecureL2capSocket` APIs where permitted
 * by the OS Bluetooth stack (e.g., Android 16 QPR3+, Android 17, OxygenOS/ColorOS 16).
 */
class AndroidL2capTransport(
    private val context: Context,
    private val psm: Int = AirPodsAapCodec.L2CAP_PSM_AAP
) : MdrTransport {

    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    override val isConnected: Boolean
        get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    override suspend fun connect(address: String): Unit = withContext(Dispatchers.IO) {
        if (!AndroidRfcommTransport.hasBluetoothPermission(context)) {
            throw IOException("Missing BLUETOOTH_CONNECT permission")
        }
        val adapter = AndroidRfcommTransport.getBluetoothAdapter(context)
            ?: throw IOException("Bluetooth unavailable on this device")
        val device = adapter.getRemoteDevice(address)

        close()
        val l2capSocket = openL2capSocket(device)
        try {
            l2capSocket.connect()
            socket = l2capSocket
            input = l2capSocket.inputStream
            output = l2capSocket.outputStream
            Log.d(TAG, "L2CAP socket connected to $address (PSM=0x${psm.toString(16)})")
        } catch (t: Throwable) {
            runCatching { l2capSocket.close() }
            val detail = unwrapMessage(t)
            Log.w(TAG, "L2CAP connect failed on PSM 0x${psm.toString(16)}: $detail")
            throw IOException("L2CAP PSM 0x${psm.toString(16)} rejected by Android Bluetooth stack ($detail)", t)
        }
    }

    private fun openL2capSocket(device: BluetoothDevice): BluetoothSocket {
        val methods = listOf("createL2capSocket", "createInsecureL2capSocket")
        var lastError: Throwable? = null
        for (name in methods) {
            try {
                val method = BluetoothDevice::class.java.getMethod(name, Int::class.javaPrimitiveType)
                val sock = method.invoke(device, psm) as? BluetoothSocket
                if (sock != null) return sock
            } catch (t: Throwable) {
                lastError = t
            }
        }
        val detail = lastError?.let(::unwrapMessage) ?: "createL2capSocket unavailable"
        throw IOException("Classic L2CAP PSM 0x${psm.toString(16)} is restricted on this Android build ($detail)", lastError)
    }

    private fun unwrapMessage(t: Throwable): String {
        val root = if (t is InvocationTargetException && t.cause != null) t.cause!! else t
        return root.message ?: root.javaClass.simpleName
    }

    override suspend fun read(buffer: ByteArray): Int = withContext(Dispatchers.IO) {
        val stream = input ?: throw IOException("L2CAP input stream closed")
        stream.read(buffer)
    }

    override suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) {
        val stream = output ?: throw IOException("L2CAP output stream closed")
        stream.write(bytes)
        stream.flush()
    }

    override fun close() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        input = null
        output = null
        socket = null
    }

    companion object {
        private const val TAG = "MurmurL2CAP"
    }
}
