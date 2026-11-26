package com.murmur.headphonecontrol.protocol

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlin.coroutines.resume

data class BondedSonyDevice(
    val name: String,
    val address: String,
    val isAudioConnected: Boolean = false,
    val hasSonyServiceUuid: Boolean = false,
    val hasV1Uuid: Boolean = false,
    val detectedProtocol: MdrProtocolVersion = MdrProtocolVersion.V2,
    val preferredServiceUuid: String? = null
) {
    val preferredProtocols: List<MdrProtocolVersion>
        get() = when {
            detectedProtocol != MdrProtocolVersion.V1 && detectedProtocol != MdrProtocolVersion.V2 ->
                listOf(detectedProtocol)
            hasV1Uuid && !hasSonyServiceUuid -> listOf(MdrProtocolVersion.V1)
            hasSonyServiceUuid && !hasV1Uuid -> listOf(MdrProtocolVersion.V2)
            else -> listOf(MdrProtocolVersion.V2, MdrProtocolVersion.V1)
        }
}

internal data class RawBondedDevice(
    val name: String,
    val alias: String?,
    val address: String,
    val deviceType: Int,
    val uuids: List<String>
)

class AndroidRfcommTransport(
    private val context: Context,
    private val serviceUuid: String = Wh1000Xm5Codec.SERVICE_UUID_V2
) : MdrTransport {

    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    override val isConnected: Boolean
        get() = socket?.isConnected == true

    @SuppressLint("MissingPermission")
    override suspend fun connect(address: String): Unit = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermission(context)) {
            throw IOException("Missing BLUETOOTH_CONNECT permission")
        }
        val adapter = getBluetoothAdapter(context)
            ?: throw IOException("Bluetooth unavailable on this device")

        val device: BluetoothDevice = adapter.getRemoteDevice(address)
        val uuid = UUID.fromString(serviceUuid)

        close()
        Log.d(TAG, "Opening RFCOMM socket to $address (UUID=$serviceUuid)")
        val rfcomm = device.createRfcommSocketToServiceRecord(uuid)
        try {
            rfcomm.connect()
            socket = rfcomm
            input = rfcomm.inputStream
            output = rfcomm.outputStream
            Log.d(TAG, "RFCOMM socket connected to $address")
        } catch (e: IOException) {
            Log.w(TAG, "RFCOMM connect failed for $address: ${e.message}")
            runCatching { rfcomm.close() }
            throw e
        }
    }

    override suspend fun read(buffer: ByteArray): Int = withContext(Dispatchers.IO) {
        val stream = input ?: throw IOException("RFCOMM input stream closed")
        stream.read(buffer)
    }

    override suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) {
        val stream = output ?: throw IOException("RFCOMM output stream closed")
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
        private const val TAG = "MurmurBT"
        private const val DEVICE_TYPE_LE = 2 // BluetoothDevice.DEVICE_TYPE_LE

        fun hasBluetoothPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun getBluetoothAdapter(context: Context): BluetoothAdapter? {
            val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            return mgr?.adapter
        }

        @SuppressLint("MissingPermission")
        suspend fun getConnectedA2dpAddresses(context: Context): Set<String> {
            if (!hasBluetoothPermission(context)) return emptySet()
            val adapter = getBluetoothAdapter(context) ?: return emptySet()
            if (!adapter.isEnabled) return emptySet()

            return withContext(Dispatchers.Main.immediate) {
                withTimeoutOrNull(1500L) {
                    suspendCancellableCoroutine<Set<String>> { cont ->
                        val listener = object : BluetoothProfile.ServiceListener {
                            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                                val addresses = runCatching {
                                    proxy.connectedDevices.map { it.address }.toSet()
                                }.getOrDefault(emptySet())
                                runCatching { adapter.closeProfileProxy(BluetoothProfile.A2DP, proxy) }
                                if (cont.isActive) cont.resume(addresses)
                            }

                            override fun onServiceDisconnected(profile: Int) {
                                if (cont.isActive) cont.resume(emptySet())
                            }
                        }
                        val ok = runCatching {
                            adapter.getProfileProxy(context.applicationContext, listener, BluetoothProfile.A2DP)
                        }.getOrDefault(false)
                        if (!ok && cont.isActive) {
                            cont.resume(emptySet())
                        }
                    }
                } ?: emptySet()
            }
        }

        private val SONY_NAME_PREFIXES = listOf(
            "WH-", "WH1000", "WF-", "WF1000", "ULT WEAR", "LINKBUDS", "INZONE", "WI-", "MDR-", "FLOAT RUN", "H.EAR"
        )
        private val BOSE_NAME_MARKERS = listOf(
            "BOSE", "QC35", "QC45", "QC ULTRA", "QUIETCOMFORT", "NC 700", "NC700"
        )
        private val SOUNDCORE_NAME_MARKERS = listOf(
            "SOUNDCORE", "LIFE Q", "SPACE Q", "SPACE ONE", "SPACE A40", "LIBERTY 4", "LIBERTY 3"
        )
        private const val SOUNDCORE_UUID_PREFIX = "0cf12d31-fac3-4553-bd80-d6832e7b"
        private const val SOUNDCORE_DEFAULT_UUID = "0cf12d31-fac3-4553-bd80-d6832e7b3028"
        private const val GALAXY_BUDS_UUID = "2E73A4AD-332D-41FC-90E2-16BEF06523F2"
        private const val AIRPODS_UUID = "74EC2172-0BAD-4D01-8F77-997B2BE0722A"
        private const val SPP_UUID = "00001101-0000-1000-8000-00805F9B34FB"
        private const val A2DP_SINK_UUID = "0000110b-0000-1000-8000-00805f9b34fb"

        @SuppressLint("MissingPermission")
        fun findBondedSonyDevices(
            context: Context,
            connectedAudioAddresses: Set<String> = emptySet(),
            preferredAddress: String? = null
        ): List<BondedSonyDevice> {
            if (!hasBluetoothPermission(context)) return emptyList()
            val adapter = getBluetoothAdapter(context) ?: return emptyList()
            if (!adapter.isEnabled) return emptyList()

            val rawDevices = adapter.bondedDevices.orEmpty().map { dev ->
                RawBondedDevice(
                    name = dev.name.orEmpty(),
                    alias = dev.alias,
                    address = dev.address,
                    deviceType = dev.type,
                    uuids = dev.uuids?.map { it.uuid.toString() }.orEmpty()
                )
            }
            return prioritizeSonyCandidates(
                bonded = rawDevices,
                connectedAudioAddresses = connectedAudioAddresses,
                preferredAddress = preferredAddress,
                includeGenericA2dp = true
            )
        }

        @SuppressLint("MissingPermission")
        fun findBondedWh1000Xm5(
            context: Context,
            connectedAudioAddresses: Set<String> = emptySet(),
            preferredAddress: String? = null
        ): List<BondedSonyDevice> = findBondedSonyDevices(context, connectedAudioAddresses, preferredAddress)

        internal fun prioritizeSonyCandidates(
            bonded: List<RawBondedDevice>,
            connectedAudioAddresses: Set<String> = emptySet(),
            preferredAddress: String? = null,
            includeGenericA2dp: Boolean = false
        ): List<BondedSonyDevice> {
            val normalizedConnected = connectedAudioAddresses.map { it.uppercase() }.toSet()
            return bonded
                .mapNotNull { dev ->
                    // Exclude BLE-only entries (e.g. LE_WH-1000XM5) that cannot open Classic RFCOMM
                    if (dev.deviceType == DEVICE_TYPE_LE || dev.name.startsWith("LE_", ignoreCase = true)) {
                        return@mapNotNull null
                    }
                    val hasV2Uuid = dev.uuids.any { it.equals(Wh1000Xm5Codec.SERVICE_UUID_V2, ignoreCase = true) }
                    val hasV1Uuid = dev.uuids.any { it.equals(SonyV1Codec.SERVICE_UUID_V1, ignoreCase = true) }
                    val soundcoreUuid = dev.uuids.firstOrNull { it.startsWith(SOUNDCORE_UUID_PREFIX, ignoreCase = true) }
                    val hasGalaxyBudsUuid = dev.uuids.any { it.equals(GALAXY_BUDS_UUID, ignoreCase = true) }
                    val hasAirPodsUuid = dev.uuids.any { it.equals(AIRPODS_UUID, ignoreCase = true) }
                    val hasA2dpUuid = dev.uuids.any { it.equals(A2DP_SINK_UUID, ignoreCase = true) }

                    val upperName = dev.name.uppercase()
                    val upperAlias = dev.alias.orEmpty().uppercase()
                    val matchesSonyName = SONY_NAME_PREFIXES.any { p -> upperName.contains(p) || upperAlias.contains(p) }
                    val matchesBoseName = BOSE_NAME_MARKERS.any { p -> upperName.contains(p) || upperAlias.contains(p) }
                    val matchesSoundcoreName = SOUNDCORE_NAME_MARKERS.any { p -> upperName.contains(p) || upperAlias.contains(p) }
                    val matchesGalaxyBudsName = upperName.contains("GALAXY BUDS") || upperAlias.contains("GALAXY BUDS")
                    val matchesAirPodsName = upperName.contains("AIRPODS") || upperAlias.contains("AIRPODS")
                    val isAudioConnected = dev.address.uppercase() in normalizedConnected

                    val (proto, serviceUuid) = when {
                        hasV2Uuid || (matchesSonyName && !hasV1Uuid) ->
                            MdrProtocolVersion.V2 to Wh1000Xm5Codec.SERVICE_UUID_V2
                        hasV1Uuid ->
                            MdrProtocolVersion.V1 to SonyV1Codec.SERVICE_UUID_V1
                        hasAirPodsUuid || matchesAirPodsName ->
                            MdrProtocolVersion.AIRPODS_AAP to AIRPODS_UUID
                        hasGalaxyBudsUuid || matchesGalaxyBudsName ->
                            MdrProtocolVersion.GALAXY_BUDS to GALAXY_BUDS_UUID
                        soundcoreUuid != null || matchesSoundcoreName ->
                            MdrProtocolVersion.SOUNDCORE to (soundcoreUuid ?: SOUNDCORE_DEFAULT_UUID)
                        matchesBoseName ->
                            MdrProtocolVersion.BOSE_BMAP to SPP_UUID
                        includeGenericA2dp && (isAudioConnected || hasA2dpUuid) ->
                            MdrProtocolVersion.GENERIC_BT to null
                        else -> return@mapNotNull null
                    }

                    val displayName = dev.alias?.takeIf { it.isNotBlank() }
                        ?: dev.name.takeIf { it.isNotBlank() }
                        ?: "Bluetooth Headphones"

                    BondedSonyDevice(
                        name = displayName,
                        address = dev.address,
                        isAudioConnected = isAudioConnected,
                        hasSonyServiceUuid = hasV2Uuid,
                        hasV1Uuid = hasV1Uuid,
                        detectedProtocol = proto,
                        preferredServiceUuid = serviceUuid
                    )
                }
                .sortedWith(
                    compareByDescending<BondedSonyDevice> { it.isAudioConnected }
                        .thenByDescending { preferredAddress != null && it.address.equals(preferredAddress, ignoreCase = true) }
                        .thenByDescending { it.detectedProtocol != MdrProtocolVersion.GENERIC_BT }
                        .thenByDescending { it.hasSonyServiceUuid || it.hasV1Uuid || it.preferredServiceUuid != null }
                )
        }
    }
}
