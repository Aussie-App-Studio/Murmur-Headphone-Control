package com.murmur.headphonecontrol.protocol

import java.io.IOException

interface MdrTransport {
    val isConnected: Boolean
    @Throws(IOException::class)
    suspend fun connect(address: String)
    @Throws(IOException::class)
    suspend fun read(buffer: ByteArray): Int
    @Throws(IOException::class)
    suspend fun write(bytes: ByteArray)
    fun close()
}
