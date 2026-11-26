package com.murmur.headphonecontrol.protocol

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Universal fallback [HeadphoneSession] using standard Android Bluetooth APIs
 * (BluetoothDevice battery level + BluetoothA2dp active codec status) with zero
 * proprietary RFCOMM protocol.
 */
class GenericBluetoothSession(
    private val context: Context
) : HeadphoneSession {

    override val protocolVersion: MdrProtocolVersion = MdrProtocolVersion.GENERIC_BT

    private val _stateUpdates = MutableSharedFlow<HeadphoneState>(extraBufferCapacity = 16)
    override val stateUpdates: SharedFlow<HeadphoneState> = _stateUpdates.asSharedFlow()

    private val _disconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val disconnected: SharedFlow<Unit> = _disconnected.asSharedFlow()

    @Volatile
    private var connected = false
    private var currentAddress: String = ""
    private var currentState: HeadphoneState = HeadphoneState()
    private var receiver: BroadcastReceiver? = null

    override val isConnected: Boolean get() = connected

    @SuppressLint("MissingPermission")
    override suspend fun connectAndSync(address: String, deviceName: String): HeadphoneState {
        if (!AndroidRfcommTransport.hasBluetoothPermission(context)) {
            throw IOException("Missing BLUETOOTH_CONNECT permission")
        }
        val adapter = AndroidRfcommTransport.getBluetoothAdapter(context)
            ?: throw IOException("Bluetooth unavailable")
        if (!adapter.isEnabled) {
            throw IOException("Bluetooth is turned off")
        }

        val device = adapter.getRemoteDevice(address)
        val connectedA2dp = AndroidRfcommTransport.getConnectedA2dpAddresses(context)
        val isAclOrA2dpConnected = address.uppercase() in connectedA2dp.map { it.uppercase() } ||
            readIsConnected(device)
        if (!isAclOrA2dpConnected) {
            throw IOException("$deviceName is not currently connected for audio")
        }

        currentAddress = address
        val resolvedName = device.alias?.takeIf { it.isNotBlank() }
            ?: device.name?.takeIf { it.isNotBlank() }
            ?: deviceName.ifBlank { "Bluetooth Headphones" }

        val batteryLvl = readBatteryLevel(device)
        val codec = queryA2dpCodec(address)

        currentState = HeadphoneState(
            modelName = resolvedName,
            firmwareVersion = "Standard BT",
            bluetoothAddress = address,
            protocolVersion = MdrProtocolVersion.GENERIC_BT,
            hasTable2 = false,
            battery = BatteryState(
                level = batteryLvl,
                chargingStatus = ChargingStatus.NOT_CHARGING
            ),
            codec = codec,
            customCapabilities = HeadphoneCapabilities.genericBluetooth()
        )
        connected = true
        registerWatcher()
        return currentState
    }

    @SuppressLint("MissingPermission")
    override suspend fun pollBattery() {
        if (!connected || currentAddress.isBlank()) return
        val adapter = AndroidRfcommTransport.getBluetoothAdapter(context) ?: return
        val device = runCatching { adapter.getRemoteDevice(currentAddress) }.getOrNull() ?: return
        val lvl = readBatteryLevel(device)
        val codec = queryA2dpCodec(currentAddress)
        val next = currentState.copy(
            battery = currentState.battery.copy(level = lvl ?: currentState.battery.level),
            codec = if (codec != AudioCodec.UNSETTLED) codec else currentState.codec
        )
        if (next != currentState) {
            currentState = next
            _stateUpdates.tryEmit(next)
        }
    }

    override fun close() {
        connected = false
        val r = receiver
        receiver = null
        if (r != null) {
            runCatching { context.unregisterReceiver(r) }
        }
    }

    private fun registerWatcher() {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                if (dev != null && !dev.address.equals(currentAddress, ignoreCase = true)) return

                when (action) {
                    ACTION_BATTERY_LEVEL_CHANGED -> {
                        val lvl = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                        if (lvl in 0..100) {
                            currentState = currentState.copy(
                                battery = currentState.battery.copy(level = lvl)
                            )
                            _stateUpdates.tryEmit(currentState)
                        }
                    }
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                        connected = false
                        _disconnected.tryEmit(Unit)
                    }
                    BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                        if (state == BluetoothProfile.STATE_DISCONNECTED) {
                            connected = false
                            _disconnected.tryEmit(Unit)
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
        }
        runCatching {
            ContextCompat.registerReceiver(context, r, filter, ContextCompat.RECEIVER_EXPORTED)
            receiver = r
        }
    }

    private fun readBatteryLevel(device: BluetoothDevice): Int? {
        val raw = runCatching {
            BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as? Int
        }.getOrNull() ?: return null
        return raw.takeIf { it in 0..100 }
    }

    private fun readIsConnected(device: BluetoothDevice): Boolean {
        return runCatching {
            BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as? Boolean
        }.getOrNull() ?: false
    }

    @SuppressLint("MissingPermission")
    private suspend fun queryA2dpCodec(address: String): AudioCodec {
        if (!AndroidRfcommTransport.hasBluetoothPermission(context)) return AudioCodec.UNSETTLED
        val adapter = AndroidRfcommTransport.getBluetoothAdapter(context) ?: return AudioCodec.UNSETTLED
        if (!adapter.isEnabled) return AudioCodec.UNSETTLED

        return withContext(Dispatchers.Main.immediate) {
            withTimeoutOrNull(1200L) {
                suspendCancellableCoroutine { cont ->
                    val listener = object : BluetoothProfile.ServiceListener {
                        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                            val codec = runCatching {
                                val targetDev = proxy.connectedDevices.firstOrNull {
                                    it.address.equals(address, ignoreCase = true)
                                }
                                if (targetDev == null) {
                                    AudioCodec.UNSETTLED
                                } else {
                                    val getStatus = proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
                                    val status = getStatus.invoke(proxy, targetDev)
                                    val config = status?.javaClass?.getMethod("getCodecConfig")?.invoke(status)
                                    val type = config?.javaClass?.getMethod("getCodecType")?.invoke(config) as? Int
                                    mapAndroidCodecType(type)
                                }
                            }.getOrDefault(AudioCodec.UNSETTLED)
                            runCatching { adapter.closeProfileProxy(BluetoothProfile.A2DP, proxy) }
                            if (cont.isActive) cont.resume(codec)
                        }

                        override fun onServiceDisconnected(profile: Int) {
                            if (cont.isActive) cont.resume(AudioCodec.UNSETTLED)
                        }
                    }
                    val ok = runCatching {
                        adapter.getProfileProxy(context.applicationContext, listener, BluetoothProfile.A2DP)
                    }.getOrDefault(false)
                    if (!ok && cont.isActive) cont.resume(AudioCodec.UNSETTLED)
                }
            } ?: AudioCodec.UNSETTLED
        }
    }

    companion object {
        private const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

        internal fun mapAndroidCodecType(type: Int?): AudioCodec = when (type) {
            0 -> AudioCodec.SBC
            1 -> AudioCodec.AAC
            2 -> AudioCodec.APTX
            3 -> AudioCodec.APTX_HD
            4 -> AudioCodec.LDAC
            5 -> AudioCodec.LC3
            null -> AudioCodec.UNSETTLED
            else -> AudioCodec.OTHER
        }
    }
}
