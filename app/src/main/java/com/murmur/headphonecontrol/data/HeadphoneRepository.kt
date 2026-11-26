package com.murmur.headphonecontrol.data

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import com.murmur.headphonecontrol.protocol.AirPodsAapCodec
import com.murmur.headphonecontrol.protocol.AirPodsAapSession
import com.murmur.headphonecontrol.protocol.AndroidL2capTransport
import com.murmur.headphonecontrol.protocol.AndroidRfcommTransport
import com.murmur.headphonecontrol.protocol.AssignablePreset
import com.murmur.headphonecontrol.protocol.AutoPowerOff
import com.murmur.headphonecontrol.protocol.BondedSonyDevice
import com.murmur.headphonecontrol.protocol.BoseBmapCodec
import com.murmur.headphonecontrol.protocol.BoseBmapSession
import com.murmur.headphonecontrol.protocol.ConnectionPriority
import com.murmur.headphonecontrol.protocol.EqualizerPreset
import com.murmur.headphonecontrol.protocol.GalaxyBudsCodec
import com.murmur.headphonecontrol.protocol.GalaxyBudsSession
import com.murmur.headphonecontrol.protocol.GenericBluetoothSession
import com.murmur.headphonecontrol.protocol.HeadphoneFinish
import com.murmur.headphonecontrol.protocol.HeadphoneFinishOverride
import com.murmur.headphonecontrol.protocol.HeadphoneSession
import com.murmur.headphonecontrol.protocol.HeadphoneState
import com.murmur.headphonecontrol.protocol.MdrArqSession
import com.murmur.headphonecontrol.protocol.MdrDataType
import com.murmur.headphonecontrol.protocol.MdrProtocolVersion
import com.murmur.headphonecontrol.protocol.NcAmbButtonCycle
import com.murmur.headphonecontrol.protocol.NoiseControlMode
import com.murmur.headphonecontrol.protocol.NoiseControlState
import com.murmur.headphonecontrol.protocol.QuickAccessService
import com.murmur.headphonecontrol.protocol.SimulatedAirPodsTransport
import com.murmur.headphonecontrol.protocol.SimulatedBoseTransport
import com.murmur.headphonecontrol.protocol.SimulatedGalaxyBudsTransport
import com.murmur.headphonecontrol.protocol.SimulatedSonyProfile
import com.murmur.headphonecontrol.protocol.SimulatedSoundcoreTransport
import com.murmur.headphonecontrol.protocol.SimulatedXm5Transport
import com.murmur.headphonecontrol.protocol.SonyV1Codec
import com.murmur.headphonecontrol.protocol.SoundcoreCodec
import com.murmur.headphonecontrol.protocol.SoundcoreSession
import com.murmur.headphonecontrol.protocol.SpeakToChatSensitivity
import com.murmur.headphonecontrol.protocol.SpeakToChatTimeout
import com.murmur.headphonecontrol.protocol.VoiceAssistant
import com.murmur.headphonecontrol.protocol.Wh1000Xm5Codec
import com.murmur.headphonecontrol.widget.MurmurGlanceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

enum class ConnectionStatus {
    OFFLINE,
    CONNECTING,
    CONNECTED,
    SIMULATED
}

data class FallbackNotice(
    val title: String,
    val reason: String,
    val intendedProtocol: MdrProtocolVersion,
    val canRetryControlChannel: Boolean = true
) {
    companion object {
        fun forFallback(
            deviceName: String,
            intendedProtocol: MdrProtocolVersion,
            failureDetail: String? = null
        ): FallbackNotice {
            val detail = failureDetail?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            return when (intendedProtocol) {
                MdrProtocolVersion.AIRPODS_AAP -> FallbackNotice(
                    title = "Fallback Mode · Read-Only Telemetry",
                    reason = "Android blocked the AirPods Classic L2CAP control channel (PSM 0x1001)$detail. " +
                        "Full ANC, Conversational Awareness, and In-Ear settings require Android 16 QPR3+ / Android 17 or a compatible OEM Bluetooth stack (e.g. OxygenOS/ColorOS 16). " +
                        "Showing standard battery & codec telemetry only.",
                    intendedProtocol = intendedProtocol,
                    canRetryControlChannel = true
                )
                MdrProtocolVersion.BOSE_BMAP,
                MdrProtocolVersion.SOUNDCORE,
                MdrProtocolVersion.GALAXY_BUDS -> FallbackNotice(
                    title = "Fallback Mode · Read-Only Telemetry",
                    reason = "Could not open the ${intendedProtocol.label} control channel on $deviceName$detail. " +
                        "Close or force-stop the manufacturer's companion app if it is holding the link, then tap Retry. " +
                        "Showing standard battery & codec telemetry only.",
                    intendedProtocol = intendedProtocol,
                    canRetryControlChannel = true
                )
                MdrProtocolVersion.V1,
                MdrProtocolVersion.V2 -> FallbackNotice(
                    title = "Fallback Mode · Read-Only Telemetry",
                    reason = "Sony control channel failed on $deviceName$detail. Showing standard Bluetooth battery & codec only.",
                    intendedProtocol = intendedProtocol,
                    canRetryControlChannel = true
                )
                MdrProtocolVersion.GENERIC_BT -> FallbackNotice(
                    title = "Standard Bluetooth Mode · Read-Only",
                    reason = "$deviceName has no proprietary control driver in Murmur (such as ANC or EQ). " +
                        "Using standard Android Bluetooth APIs for battery level, endurance estimates, and active audio codec.",
                    intendedProtocol = intendedProtocol,
                    canRetryControlChannel = false
                )
            }
        }
    }
}

data class MurmurUiState(
    val connectionStatus: ConnectionStatus = ConnectionStatus.OFFLINE,
    val lastSeenMs: Long? = null,
    val errorMessage: String? = null,
    val connectionHint: String? = null,
    val fallbackNotice: FallbackNotice? = null,
    val headphone: HeadphoneState = HeadphoneState(),
    val bondedSonyDevices: List<BondedSonyDevice> = emptyList(),
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val headphoneAge: HeadphoneAge = HeadphoneAge.NEW_UNDER_1Y,
    val finishOverride: HeadphoneFinishOverride = HeadphoneFinishOverride.AUTO,
    val simulatedMode: Boolean = false,
    val simulatedProfile: SimulatedSonyProfile = SimulatedSonyProfile.WH_1000XM5,
    val developerToolsUnlocked: Boolean = false,
    val fastCalibrationActive: Boolean = false,
    val autoEnforceVault: Boolean = false,
    val customEqProfiles: List<CustomEqProfile> = CustomEqProfile.defaultProfiles,
    val ambientScenes: List<AmbientScene> = AmbientScene.defaults,
    val vaultSnapshot: SettingsVaultSnapshot? = null,
    val vaultDiffs: List<String> = emptyList(),
    val pendingChanges: PendingOfflineChanges? = null,
    val batteryProjection: BatteryProjection = BatteryProjection(null, null, 3.33, false, 0, 0f),
    val batteryHistory: List<BatterySample> = emptyList(),
    val lockedPlaybackAddress: String? = null
) {
    val activeFinish: HeadphoneFinish
        get() = finishOverride.resolve(headphone.detectedFinish)
}

class HeadphoneRepository(
    private val context: Context,
    val prefs: MurmurPreferences,
    val batteryDb: BatteryDatabase
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectionMutex = Mutex()

    private val _uiState = MutableStateFlow(MurmurUiState())
    val uiState: StateFlow<MurmurUiState> = _uiState.asStateFlow()

    private var session: MdrArqSession? = null
    private var externalSession: HeadphoneSession? = null
    private var simTransport: SimulatedXm5Transport? = null
    private var notificationJob: Job? = null
    private var externalStateJob: Job? = null
    private var externalDisconnectJob: Job? = null
    private var batteryPollJob: Job? = null
    private var disconnectJob: Job? = null
    private var reconnectLoopJob: Job? = null
    private var lastLoggedBatteryLevel: Int? = null
    private var lastCachedBaseState: HeadphoneState = HeadphoneState()
    private var btReceiver: BroadcastReceiver? = null

    @Volatile
    private var lastWidgetPushMs: Long = 0L

    init {
        observePreferences()
        loadInitialBatteryHistory()
    }

    private fun observePreferences() {
        scope.launch {
            prefs.themeMode.collect { mode ->
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
        scope.launch {
            prefs.headphoneAge.collect { age ->
                _uiState.update { it.copy(headphoneAge = age) }
                recomputeBatteryProjection()
            }
        }
        scope.launch {
            prefs.finishOverride.collect { override ->
                _uiState.update { it.copy(finishOverride = override) }
            }
        }
        scope.launch {
            prefs.customEqProfiles.collect { profiles ->
                _uiState.update { it.copy(customEqProfiles = profiles) }
            }
        }
        scope.launch {
            prefs.ambientScenes.collect { scenes ->
                _uiState.update { it.copy(ambientScenes = scenes) }
            }
        }
        scope.launch {
            prefs.vaultSnapshot.collect { snap ->
                _uiState.update { curr ->
                    val diffs = if (curr.connectionStatus == ConnectionStatus.CONNECTED ||
                        curr.connectionStatus == ConnectionStatus.SIMULATED
                    ) {
                        snap?.diffsFrom(curr.headphone).orEmpty()
                    } else emptyList()
                    curr.copy(vaultSnapshot = snap, vaultDiffs = diffs)
                }
            }
        }
        scope.launch {
            prefs.autoEnforceVault.collect { auto ->
                _uiState.update { it.copy(autoEnforceVault = auto) }
            }
        }
        scope.launch {
            prefs.fastCalibrationActive.collect { active ->
                _uiState.update { it.copy(fastCalibrationActive = active) }
            }
        }
        scope.launch {
            prefs.cachedSnapshot.collect { cached ->
                if (cached != null) {
                    lastCachedBaseState = cached.toHeadphoneState()
                    if (_uiState.value.connectionStatus == ConnectionStatus.OFFLINE) {
                        val pending = _uiState.value.pendingChanges
                        _uiState.update {
                            it.copy(
                                lastSeenMs = cached.lastSeenMs,
                                headphone = pending?.applyOverlay(lastCachedBaseState) ?: lastCachedBaseState
                            )
                        }
                        recomputeBatteryProjection()
                    }
                }
            }
        }
        scope.launch {
            prefs.pendingChanges.collect { pending ->
                _uiState.update { curr ->
                    val nextHp = if (curr.connectionStatus == ConnectionStatus.OFFLINE) {
                        pending?.applyOverlay(lastCachedBaseState) ?: lastCachedBaseState
                    } else curr.headphone
                    curr.copy(pendingChanges = pending, headphone = nextHp)
                }
            }
        }
        scope.launch {
            combine(prefs.simulatedMode, prefs.simulatedProfile) { sim, profile -> sim to profile }
                .collectLatest { (sim, profile) ->
                    _uiState.update { it.copy(simulatedMode = sim, simulatedProfile = profile) }
                    if (sim) {
                        val activeMatch = when (profile) {
                            SimulatedSonyProfile.BOSE_QC_ULTRA -> externalSession is BoseBmapSession
                            SimulatedSonyProfile.SOUNDCORE_Q45 -> externalSession is SoundcoreSession
                            SimulatedSonyProfile.GALAXY_BUDS2_PRO -> externalSession is GalaxyBudsSession
                            SimulatedSonyProfile.AIRPODS_PRO_2 -> externalSession is AirPodsAapSession
                            else -> simTransport?.profile == profile
                        }
                        if (_uiState.value.connectionStatus != ConnectionStatus.SIMULATED || !activeMatch) {
                            connectSimulated(profile)
                        }
                    } else if (_uiState.value.connectionStatus == ConnectionStatus.SIMULATED) {
                        disconnect()
                        connectPhysicalIfAvailable()
                    }
                }
        }
        scope.launch {
            prefs.developerToolsUnlocked.collect { unlocked ->
                _uiState.update { it.copy(developerToolsUnlocked = unlocked) }
            }
        }
    }

    fun registerBluetoothWatcher() {
        if (btReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }

                when (action) {
                    BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                        val profileState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                        if (profileState == BluetoothProfile.STATE_CONNECTED &&
                            _uiState.value.connectionStatus == ConnectionStatus.OFFLINE &&
                            !_uiState.value.simulatedMode
                        ) {
                            scope.launch {
                                delay(450L)
                                connectPhysicalIfAvailable()
                            }
                        } else if (profileState == BluetoothProfile.STATE_DISCONNECTED &&
                            device?.address.equals(_uiState.value.headphone.bluetoothAddress, ignoreCase = true) &&
                            _uiState.value.connectionStatus == ConnectionStatus.CONNECTED
                        ) {
                            disconnect()
                        }
                    }
                    BluetoothDevice.ACTION_ACL_CONNECTED -> {
                        if (_uiState.value.connectionStatus == ConnectionStatus.OFFLINE &&
                            !_uiState.value.simulatedMode
                        ) {
                            scope.launch {
                                delay(650L)
                                connectPhysicalIfAvailable()
                            }
                        }
                    }
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                        if (device?.address.equals(_uiState.value.headphone.bluetoothAddress, ignoreCase = true) &&
                            _uiState.value.connectionStatus == ConnectionStatus.CONNECTED
                        ) {
                            disconnect()
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            btReceiver = receiver
        }
    }

    fun unregisterBluetoothWatcher() {
        val receiver = btReceiver ?: return
        btReceiver = null
        runCatching { context.unregisterReceiver(receiver) }
    }

    private fun loadInitialBatteryHistory() {
        scope.launch {
            val lastAddr = prefs.getLastDeviceAddress().orEmpty()
            val samples = batteryDb.getRecentSamples(lastAddr, 300)
                .ifEmpty { batteryDb.getRecentSamples("", 300) }
            _uiState.update { it.copy(batteryHistory = samples) }
            recomputeBatteryProjection()
        }
    }

    fun startAutoReconnectLoop() {
        if (reconnectLoopJob?.isActive == true) return
        reconnectLoopJob = scope.launch {
            while (isActive) {
                val status = _uiState.value.connectionStatus
                if (status == ConnectionStatus.OFFLINE && !_uiState.value.simulatedMode) {
                    connectPhysicalIfAvailable()
                }
                delay(12_000L)
            }
        }
    }

    suspend fun refreshBondedDevices(): List<BondedSonyDevice> {
        val connectedA2dp = AndroidRfcommTransport.getConnectedA2dpAddresses(context)
        val lastAddr = prefs.getLastDeviceAddress()
        val candidates = AndroidRfcommTransport.findBondedSonyDevices(
            context = context,
            connectedAudioAddresses = connectedA2dp,
            preferredAddress = lastAddr
        )
        _uiState.update { it.copy(bondedSonyDevices = candidates) }
        return candidates
    }

    private fun serviceUuidFor(protocol: MdrProtocolVersion): String = when (protocol) {
        MdrProtocolVersion.V1 -> SonyV1Codec.SERVICE_UUID_V1
        MdrProtocolVersion.V2 -> Wh1000Xm5Codec.SERVICE_UUID_V2
        MdrProtocolVersion.BOSE_BMAP -> BoseBmapCodec.SERVICE_UUID_SPP
        MdrProtocolVersion.SOUNDCORE -> SoundcoreCodec.DEFAULT_SERVICE_UUID
        MdrProtocolVersion.GALAXY_BUDS -> GalaxyBudsCodec.SERVICE_UUID_GALAXY_BUDS
        MdrProtocolVersion.AIRPODS_AAP -> AirPodsAapCodec.SERVICE_UUID_AAP
        MdrProtocolVersion.GENERIC_BT -> BoseBmapCodec.SERVICE_UUID_SPP
    }

    private fun protocolInfoPayload(protocol: MdrProtocolVersion): ByteArray = when (protocol) {
        MdrProtocolVersion.V1 -> SonyV1Codec.getProtocolInfo()
        else -> Wh1000Xm5Codec.getProtocolInfo()
    }

    private fun detectProtocol(attempted: MdrProtocolVersion, protoReply: ByteArray): MdrProtocolVersion =
        if (attempted == MdrProtocolVersion.V1 || protoReply.size <= 4) MdrProtocolVersion.V1
        else MdrProtocolVersion.V2

    private fun applyTableMessage(
        state: HeadphoneState,
        table: MdrDataType,
        payload: ByteArray
    ): HeadphoneState = when {
        table == MdrDataType.DATA_MDR_NO2 -> Wh1000Xm5Codec.applyTable2Message(state, payload)
        state.protocolVersion == MdrProtocolVersion.V1 -> SonyV1Codec.applyTable1Message(state, payload)
        else -> Wh1000Xm5Codec.applyTable1Message(state, payload)
    }

    private fun createExternalSession(
        protocol: MdrProtocolVersion,
        serviceUuid: String?
    ): HeadphoneSession? = when (protocol) {
        MdrProtocolVersion.BOSE_BMAP ->
            BoseBmapSession(AndroidRfcommTransport(context, serviceUuid ?: BoseBmapCodec.SERVICE_UUID_SPP))
        MdrProtocolVersion.SOUNDCORE ->
            SoundcoreSession(AndroidRfcommTransport(context, serviceUuid ?: SoundcoreCodec.DEFAULT_SERVICE_UUID))
        MdrProtocolVersion.GALAXY_BUDS ->
            GalaxyBudsSession(AndroidRfcommTransport(context, serviceUuid ?: GalaxyBudsCodec.SERVICE_UUID_GALAXY_BUDS))
        MdrProtocolVersion.AIRPODS_AAP ->
            AirPodsAapSession(AndroidL2capTransport(context))
        MdrProtocolVersion.GENERIC_BT ->
            GenericBluetoothSession(context)
        MdrProtocolVersion.V1, MdrProtocolVersion.V2 -> null
    }

    fun connectPhysicalIfAvailable() {
        scope.launch {
            connectionMutex.withLock {
                if (_uiState.value.simulatedMode) return@withLock
                val current = _uiState.value.connectionStatus
                if (current == ConnectionStatus.CONNECTING) return@withLock
                if (current == ConnectionStatus.CONNECTED) {
                    if (_uiState.value.fallbackNotice == null) return@withLock
                    teardownSession()
                }

                val candidates = refreshBondedDevices()
                Log.d(
                    TAG,
                    "Candidates=${candidates.joinToString { "${it.name}(${it.address}, audio=${it.isAudioConnected}, proto=${it.detectedProtocol})" }}"
                )
                if (candidates.isEmpty()) {
                    _uiState.update { it.copy(connectionStatus = ConnectionStatus.OFFLINE, connectionHint = null) }
                    return@withLock
                }

                _uiState.update { it.copy(connectionStatus = ConnectionStatus.CONNECTING, errorMessage = null) }
                var sonyAudioConnectedFailed = false

                for (candidate in candidates) {
                    val isSony = candidate.detectedProtocol == MdrProtocolVersion.V1 ||
                        candidate.detectedProtocol == MdrProtocolVersion.V2
                    if (!isSony) {
                        val ext = createExternalSession(candidate.detectedProtocol, candidate.preferredServiceUuid)
                        if (ext != null) {
                            try {
                                val synced = ext.connectAndSync(candidate.address, candidate.name)
                                prefs.saveLastDeviceAddress(candidate.address)
                                Log.d(TAG, "Connected ${candidate.name} (${candidate.address}) [${ext.protocolVersion}]")
                                _uiState.update { it.copy(connectionHint = null) }
                                val notice = if (candidate.detectedProtocol == MdrProtocolVersion.GENERIC_BT) {
                                    FallbackNotice.forFallback(candidate.name, MdrProtocolVersion.GENERIC_BT)
                                } else null
                                attachExternalSession(
                                    ext = ext,
                                    syncedState = synced,
                                    isSimulated = false,
                                    address = candidate.address,
                                    fallbackNotice = notice
                                )
                                return@withLock
                            } catch (t: Throwable) {
                                Log.w(TAG, "Failed ${candidate.name} [${candidate.detectedProtocol}]: ${t.message}")
                                ext.close()
                                if (candidate.isAudioConnected && candidate.detectedProtocol != MdrProtocolVersion.GENERIC_BT) {
                                    val fallback = GenericBluetoothSession(context)
                                    try {
                                        val synced = fallback.connectAndSync(candidate.address, candidate.name)
                                        prefs.saveLastDeviceAddress(candidate.address)
                                        val notice = FallbackNotice.forFallback(
                                            deviceName = candidate.name,
                                            intendedProtocol = candidate.detectedProtocol,
                                            failureDetail = t.message
                                        )
                                        attachExternalSession(
                                            ext = fallback,
                                            syncedState = synced,
                                            isSimulated = false,
                                            address = candidate.address,
                                            fallbackNotice = notice
                                        )
                                        return@withLock
                                    } catch (_: Throwable) {
                                        fallback.close()
                                    }
                                }
                            }
                        }
                        continue
                    }

                    for (proto in candidate.preferredProtocols) {
                        val transport = AndroidRfcommTransport(context, serviceUuidFor(proto))
                        val newSession = MdrArqSession(transport)
                        try {
                            newSession.connect(candidate.address)
                            val protoReply = newSession.query(protocolInfoPayload(proto), 0x01, timeoutMs = 2000L)
                            val detectedProto = detectProtocol(proto, protoReply)
                            prefs.saveLastDeviceAddress(candidate.address)
                            Log.d(TAG, "Handshake succeeded with ${candidate.name} (${candidate.address}) [$detectedProto]")
                            _uiState.update { it.copy(connectionHint = null) }
                            attachSession(
                                newSession = newSession,
                                isSimulated = false,
                                address = candidate.address,
                                initialProto = protoReply,
                                protocolVersion = detectedProto
                            )
                            return@withLock
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed ${candidate.name} (${candidate.address}) [$proto]: ${t.message}")
                            newSession.close()
                            if (candidate.isAudioConnected) {
                                sonyAudioConnectedFailed = true
                            }
                        }
                    }
                }

                val busyHint = if (sonyAudioConnectedFailed) {
                    "Headphones are connected for audio, but the control channel is busy. Force-stop or close Sony Sound Connect, then tap Reconnect."
                } else null
                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.OFFLINE,
                        connectionHint = busyHint,
                        errorMessage = null
                    )
                }
            }
        }
    }

    fun connectToDevice(address: String) {
        scope.launch {
            connectionMutex.withLock {
                if (_uiState.value.simulatedMode) {
                    prefs.setSimulatedMode(false)
                }
                teardownSession()
                val devices = refreshBondedDevices()
                val candidate = devices.firstOrNull { it.address.equals(address, ignoreCase = true) }
                _uiState.update { it.copy(connectionStatus = ConnectionStatus.CONNECTING, errorMessage = null, connectionHint = null) }

                if (candidate != null &&
                    candidate.detectedProtocol != MdrProtocolVersion.V1 &&
                    candidate.detectedProtocol != MdrProtocolVersion.V2
                ) {
                    val ext = createExternalSession(candidate.detectedProtocol, candidate.preferredServiceUuid)
                    if (ext != null) {
                        try {
                            val synced = ext.connectAndSync(address, candidate.name)
                            prefs.saveLastDeviceAddress(address)
                            val notice = if (candidate.detectedProtocol == MdrProtocolVersion.GENERIC_BT) {
                                FallbackNotice.forFallback(candidate.name, MdrProtocolVersion.GENERIC_BT)
                            } else null
                            attachExternalSession(
                                ext = ext,
                                syncedState = synced,
                                isSimulated = false,
                                address = address,
                                fallbackNotice = notice
                            )
                            return@withLock
                        } catch (t: Throwable) {
                            ext.close()
                            if (candidate.isAudioConnected && candidate.detectedProtocol != MdrProtocolVersion.GENERIC_BT) {
                                val fallback = GenericBluetoothSession(context)
                                try {
                                    val synced = fallback.connectAndSync(address, candidate.name)
                                    prefs.saveLastDeviceAddress(address)
                                    val notice = FallbackNotice.forFallback(
                                        deviceName = candidate.name,
                                        intendedProtocol = candidate.detectedProtocol,
                                        failureDetail = t.message
                                    )
                                    attachExternalSession(
                                        ext = fallback,
                                        syncedState = synced,
                                        isSimulated = false,
                                        address = address,
                                        fallbackNotice = notice
                                    )
                                    return@withLock
                                } catch (_: Throwable) {
                                    fallback.close()
                                }
                            }
                            _uiState.update {
                                it.copy(
                                    connectionStatus = ConnectionStatus.OFFLINE,
                                    connectionHint = "Could not connect to ${candidate.name} (${t.message ?: "unavailable"})."
                                )
                            }
                            return@withLock
                        }
                    }
                }

                val protocols = candidate?.preferredProtocols ?: listOf(MdrProtocolVersion.V2, MdrProtocolVersion.V1)
                var lastErr: Throwable? = null
                for (proto in protocols) {
                    val transport = AndroidRfcommTransport(context, serviceUuidFor(proto))
                    val newSession = MdrArqSession(transport)
                    try {
                        newSession.connect(address)
                        val protoReply = newSession.query(protocolInfoPayload(proto), 0x01, timeoutMs = 2000L)
                        val detectedProto = detectProtocol(proto, protoReply)
                        prefs.saveLastDeviceAddress(address)
                        attachSession(
                            newSession = newSession,
                            isSimulated = false,
                            address = address,
                            initialProto = protoReply,
                            protocolVersion = detectedProto
                        )
                        return@withLock
                    } catch (t: Throwable) {
                        lastErr = t
                        newSession.close()
                    }
                }

                _uiState.update {
                    it.copy(
                        connectionStatus = ConnectionStatus.OFFLINE,
                        connectionHint = "Could not connect to $address (${lastErr?.message ?: "unavailable"})."
                    )
                }
            }
        }
    }

    private suspend fun connectSimulated(profile: SimulatedSonyProfile) {
        connectionMutex.withLock {
            teardownSession()
            _uiState.update { it.copy(connectionStatus = ConnectionStatus.CONNECTING, errorMessage = null, connectionHint = null) }
            when (profile) {
                SimulatedSonyProfile.BOSE_QC_ULTRA -> {
                    val ext = BoseBmapSession(SimulatedBoseTransport())
                    val addr = "AA:BB:CC:22:00:01"
                    val synced = ext.connectAndSync(addr, "Bose QC Ultra")
                    attachExternalSession(ext, synced, isSimulated = true, address = addr)
                }
                SimulatedSonyProfile.SOUNDCORE_Q45 -> {
                    val ext = SoundcoreSession(SimulatedSoundcoreTransport())
                    val addr = "AA:BB:CC:22:00:02"
                    val synced = ext.connectAndSync(addr, "Soundcore Q45")
                    attachExternalSession(ext, synced, isSimulated = true, address = addr)
                }
                SimulatedSonyProfile.GALAXY_BUDS2_PRO -> {
                    val ext = GalaxyBudsSession(SimulatedGalaxyBudsTransport())
                    val addr = "AA:BB:CC:22:00:03"
                    val synced = ext.connectAndSync(addr, "Galaxy Buds2 Pro")
                    attachExternalSession(ext, synced, isSimulated = true, address = addr)
                }
                SimulatedSonyProfile.AIRPODS_PRO_2 -> {
                    val ext = AirPodsAapSession(SimulatedAirPodsTransport())
                    val addr = "AA:BB:CC:22:00:04"
                    val synced = ext.connectAndSync(addr, "AirPods Pro 2")
                    attachExternalSession(ext, synced, isSimulated = true, address = addr)
                }
                else -> {
                    val sim = SimulatedXm5Transport(profile)
                    simTransport = sim
                    val newSession = MdrArqSession(sim)
                    val simAddr = sim.state.bluetoothAddress
                    val expectedProto = sim.state.protocolVersion
                    newSession.connect(simAddr)
                    val protoReply = newSession.query(protocolInfoPayload(expectedProto), 0x01)
                    attachSession(
                        newSession = newSession,
                        isSimulated = true,
                        address = simAddr,
                        initialProto = protoReply,
                        protocolVersion = expectedProto
                    )
                }
            }
        }
    }

    private suspend fun attachExternalSession(
        ext: HeadphoneSession,
        syncedState: HeadphoneState,
        isSimulated: Boolean,
        address: String,
        fallbackNotice: FallbackNotice? = null
    ) {
        externalSession = ext
        lastLoggedBatteryLevel = null
        externalStateJob?.cancel()
        externalDisconnectJob?.cancel()
        batteryPollJob?.cancel()

        val perDeviceAge = prefs.getHeadphoneAgeFor(address)
        val perDeviceFinish = prefs.getFinishOverrideFor(address)
        val perDeviceVault = prefs.getVaultSnapshotFor(address)
        val perDeviceSamples = if (isSimulated) emptyList() else batteryDb.getRecentSamples(address, 300)

        externalStateJob = scope.launch {
            ext.stateUpdates.collect { updated ->
                applyHeadphoneUpdate(updated, persistSnapshot = !isSimulated)
            }
        }
        externalDisconnectJob = scope.launch {
            ext.disconnected.collect {
                teardownSession()
                _uiState.update { it.copy(connectionStatus = ConnectionStatus.OFFLINE, fallbackNotice = null) }
                scheduleWidgetUpdate(force = true)
            }
        }

        _uiState.update {
            it.copy(
                connectionStatus = if (isSimulated) ConnectionStatus.SIMULATED else ConnectionStatus.CONNECTED,
                connectionHint = null,
                fallbackNotice = fallbackNotice,
                headphone = syncedState,
                headphoneAge = perDeviceAge,
                finishOverride = perDeviceFinish,
                vaultSnapshot = perDeviceVault,
                pendingChanges = null,
                batteryHistory = perDeviceSamples,
                lockedPlaybackAddress = null
            )
        }
        applyHeadphoneUpdate(syncedState, persistSnapshot = !isSimulated)
        scheduleWidgetUpdate(force = true)

        batteryPollJob = scope.launch {
            while (isActive && ext.isConnected) {
                delay(60_000L)
                runCatching { ext.pollBattery() }
            }
        }
    }

    private suspend fun attachSession(
        newSession: MdrArqSession,
        isSimulated: Boolean,
        address: String,
        initialProto: ByteArray,
        protocolVersion: MdrProtocolVersion
    ) {
        session = newSession
        lastLoggedBatteryLevel = null
        notificationJob?.cancel()
        disconnectJob?.cancel()
        batteryPollJob?.cancel()

        val perDeviceAge = prefs.getHeadphoneAgeFor(address)
        val perDeviceFinish = prefs.getFinishOverrideFor(address)
        val perDeviceVault = prefs.getVaultSnapshotFor(address)
        val perDevicePending = if (isSimulated) null else prefs.getPendingChangesFor(address)
        val perDeviceSamples = if (isSimulated) emptyList() else batteryDb.getRecentSamples(address, 300)

        notificationJob = scope.launch {
            newSession.messages.collect { msg ->
                if (msg.table == MdrDataType.ACK) return@collect
                val updated = applyTableMessage(_uiState.value.headphone, msg.table, msg.payload)
                applyHeadphoneUpdate(updated, persistSnapshot = true)
            }
        }

        disconnectJob = scope.launch {
            newSession.disconnected.collect {
                teardownSession()
                _uiState.update { it.copy(connectionStatus = ConnectionStatus.OFFLINE) }
                scheduleWidgetUpdate(force = true)
            }
        }

        val freshState = applyTableMessage(
            HeadphoneState(bluetoothAddress = address, protocolVersion = protocolVersion),
            MdrDataType.DATA_MDR,
            initialProto
        )
        _uiState.update {
            it.copy(
                connectionStatus = if (isSimulated) ConnectionStatus.SIMULATED else ConnectionStatus.CONNECTED,
                connectionHint = null,
                fallbackNotice = null,
                headphone = freshState,
                headphoneAge = perDeviceAge,
                finishOverride = perDeviceFinish,
                vaultSnapshot = perDeviceVault,
                pendingChanges = perDevicePending,
                batteryHistory = perDeviceSamples,
                lockedPlaybackAddress = null
            )
        }

        suspend fun queryT1(payload: ByteArray, expectedOp: Int, expectedSub: Int? = null) {
            runCatching {
                val reply = newSession.query(payload, expectedOp, expectedSub)
                applyHeadphoneUpdate(applyTableMessage(_uiState.value.headphone, MdrDataType.DATA_MDR, reply))
            }
        }

        suspend fun queryT2(payload: ByteArray, expectedOp: Int, expectedSub: Int? = null) {
            runCatching {
                val reply = newSession.query(payload, expectedOp, expectedSub, MdrDataType.DATA_MDR_NO2)
                applyHeadphoneUpdate(applyTableMessage(_uiState.value.headphone, MdrDataType.DATA_MDR_NO2, reply))
            }
        }

        if (protocolVersion == MdrProtocolVersion.V1) {
            queryT1(SonyV1Codec.getModelName(), 0x05, 0x01)
            queryT1(SonyV1Codec.getFirmwareVersion(), 0x05, 0x02)
            queryT1(SonyV1Codec.getSeriesAndColorInfo(), 0x05, 0x03)
            queryT1(SonyV1Codec.getSupportFunctions(), 0x07, 0x00)

            val caps = _uiState.value.headphone.capabilities
            if (caps.supportsDualBattery) {
                queryT1(SonyV1Codec.getLeftRightBattery(), 0x11, 0x01)
            } else if (caps.supportsSingleBattery) {
                queryT1(SonyV1Codec.getBattery(), 0x11, 0x00)
            }
            if (caps.supportsCaseBattery) {
                queryT1(SonyV1Codec.getCradleBattery(), 0x11, 0x02)
            }
            if (caps.supportsCodec) {
                queryT1(SonyV1Codec.getCodec(), 0x15, 0x00)
            }
            if (caps.supportsNoiseControl) {
                queryT1(SonyV1Codec.getNoiseControl(caps.ncControlSubtype), 0x67, caps.ncControlSubtype)
            }
            if (caps.supportsEqualizer) {
                queryT1(SonyV1Codec.getEqCapability(), 0x51, 0x01)
                queryT1(SonyV1Codec.getEq(), 0x57, 0x01)
            }
            if (caps.supportsConnectionPriority) {
                queryT1(SonyV1Codec.getConnectionPriority(), 0x77, 0x01)
            }
            if (caps.supportsDsee) {
                queryT1(SonyV1Codec.getDsee(), 0x77, 0x02)
            }
            if (caps.supportsAutoPowerOff) {
                queryT1(SonyV1Codec.getAutoPowerOff(), 0xA7, 0x01)
            }
            if (caps.supportsWearingDetection) {
                queryT1(SonyV1Codec.getWearingDetection(), 0xA7, 0x02)
            }
            if (caps.supportsAssignableSettings) {
                queryT1(SonyV1Codec.getAssignableSettingsCapability(), 0xA1, 0x03)
                queryT1(SonyV1Codec.getAssignableSettings(), 0xA7, 0x03)
            }
            if (caps.supportsVoiceGuidance) {
                queryT1(SonyV1Codec.getVoiceGuidance(), 0xB7, 0x01)
            }
        } else {
            runCatching { newSession.send(Wh1000Xm5Codec.enableAlerts()) }
            queryT1(Wh1000Xm5Codec.getModelName(), 0x05, 0x01)
            queryT1(Wh1000Xm5Codec.getFirmwareVersion(), 0x05, 0x02)
            queryT1(Wh1000Xm5Codec.getSeriesAndColorInfo(), 0x05, 0x03)
            queryT1(Wh1000Xm5Codec.getSupportFunctionsT1(), 0x07, 0x00)
            if (_uiState.value.headphone.hasTable2) {
                queryT2(Wh1000Xm5Codec.getSupportFunctionsT2(), 0x07, 0x00)
            }

            val t1Funcs = _uiState.value.headphone.t1Functions
            val gsSlots = if (t1Funcs.isEmpty()) listOf(0xD1, 0xD2) else (0xD1..0xD4).filter { it in t1Funcs }
            for (slot in gsSlots) {
                queryT1(Wh1000Xm5Codec.getGeneralSettingCapability(slot), 0xD1, slot)
                queryT1(Wh1000Xm5Codec.getGeneralSetting(slot), 0xD7, slot)
            }

            val caps = _uiState.value.headphone.capabilities
            if (caps.supportsDualBattery) {
                queryT1(Wh1000Xm5Codec.getLeftRightBattery(), 0x23, 0x01)
            } else if (caps.supportsSingleBattery) {
                queryT1(Wh1000Xm5Codec.getBattery(), 0x23, 0x00)
            }
            if (caps.supportsCaseBattery) {
                queryT1(Wh1000Xm5Codec.getCradleBattery(), 0x23, 0x02)
            }
            if (caps.supportsCodec) {
                queryT1(Wh1000Xm5Codec.getCodec(), 0x13, 0x02)
            }
            if (caps.supportsNoiseControl) {
                queryT1(Wh1000Xm5Codec.getNoiseControl(caps.ncControlSubtype), 0x67, caps.ncControlSubtype)
            }
            if (caps.supportsNcAmbButtonCycle) {
                queryT1(Wh1000Xm5Codec.getNcAmbButtonCycle(), 0x67, 0x30)
            }
            if (caps.supportsEqualizer) {
                queryT1(Wh1000Xm5Codec.getEqCapability(), 0x51, 0x00)
                queryT1(Wh1000Xm5Codec.getEq(), 0x57, 0x00)
            }
            if (caps.supportsDsee) {
                queryT1(Wh1000Xm5Codec.getDsee(), 0xE7, 0x01)
            }
            if (caps.supportsConnectionPriority) {
                queryT1(Wh1000Xm5Codec.getConnectionPriority(), 0xE7, 0x00)
            }
            if (caps.supportsSpeakToChat) {
                queryT1(Wh1000Xm5Codec.getSpeakToChat(), 0xF7, 0x0C)
                queryT1(Wh1000Xm5Codec.getSpeakToChatConfig(), 0xFB, 0x0C)
            }
            if (caps.supportsWearingDetection) {
                queryT1(Wh1000Xm5Codec.getWearingDetection(), 0xF7, 0x01)
            }
            if (caps.supportsAutoPowerOff) {
                queryT1(Wh1000Xm5Codec.getAutoPowerOff(caps.autoPowerOffSubtype), 0x27, caps.autoPowerOffSubtype)
            }
            if (caps.supportsAssignableSettings) {
                queryT1(Wh1000Xm5Codec.getAssignableSettingsCapability(), 0xF1, 0x03)
                queryT1(Wh1000Xm5Codec.getAssignableSettings(), 0xF7, 0x03)
            }
            if (caps.supportsVoiceAssistant) {
                queryT1(Wh1000Xm5Codec.getVoiceAssistantCapability(), 0xF1, 0x04)
                queryT1(Wh1000Xm5Codec.getVoiceAssistant(), 0xF7, 0x04)
            }
            if (caps.supportsQuickAccess) {
                queryT1(Wh1000Xm5Codec.getQuickAccessCapability(), 0xF1, 0x0D)
                queryT1(Wh1000Xm5Codec.getQuickAccess(), 0xF7, 0x0D)
            }

            if (_uiState.value.headphone.hasTable2) {
                if (caps.supportsVoiceGuidance) {
                    queryT2(Wh1000Xm5Codec.getVoiceGuidance(), 0x47, 0x01)
                }
                if (caps.supportsPairedDevices) {
                    queryT2(Wh1000Xm5Codec.getPairingStatus(), 0x33, 0x02)
                    queryT2(Wh1000Xm5Codec.getPairedDevices(), 0x37, 0x02)
                    queryT2(Wh1000Xm5Codec.getSourceSwitch(), 0x37, 0x01)
                }
            }
        }

        val hp = _uiState.value.headphone
        Log.d(
            TAG,
            "Synced ${hp.modelName} [${hp.protocolVersion}] fw=${hp.firmwareVersion} color=${hp.hardwareColorCode?.let { "0x%02X".format(it) }} finish=${hp.detectedFinish.name} batt=${hp.battery.effectiveLevel}% codec=${hp.codec.label} nc=${hp.noiseControl.mode} formFactor=${hp.formFactor}"
        )
        if (!isSimulated) {
            val now = System.currentTimeMillis()
            lastCachedBaseState = hp
            scope.launch { prefs.saveCachedSnapshotFor(address, CachedHeadphoneSnapshot.from(hp, now)) }
        }
        scheduleWidgetUpdate(force = true)

        val pending = _uiState.value.pendingChanges
        if (!isSimulated && pending != null && !pending.isEmpty) {
            applyPendingToLiveSession(newSession, pending)
        } else {
            val vault = _uiState.value.vaultSnapshot
            if (vault != null && _uiState.value.autoEnforceVault && vault.diffsFrom(_uiState.value.headphone).isNotEmpty()) {
                restoreVault(vault)
            }
        }

        batteryPollJob = scope.launch {
            while (isActive && newSession.isConnected) {
                delay(60_000L)
                val currentHp = _uiState.value.headphone
                val currentCaps = currentHp.capabilities
                if (currentHp.protocolVersion == MdrProtocolVersion.V1) {
                    if (currentCaps.supportsDualBattery) {
                        runCatching { newSession.send(SonyV1Codec.getLeftRightBattery()) }
                        if (currentCaps.supportsCaseBattery) {
                            runCatching { newSession.send(SonyV1Codec.getCradleBattery()) }
                        }
                    } else if (currentCaps.supportsSingleBattery) {
                        runCatching { newSession.send(SonyV1Codec.getBattery()) }
                    }
                } else {
                    if (currentCaps.supportsDualBattery) {
                        runCatching { newSession.send(Wh1000Xm5Codec.getLeftRightBattery()) }
                        if (currentCaps.supportsCaseBattery) {
                            runCatching { newSession.send(Wh1000Xm5Codec.getCradleBattery()) }
                        }
                    } else if (currentCaps.supportsSingleBattery) {
                        runCatching { newSession.send(Wh1000Xm5Codec.getBattery()) }
                    }
                }
            }
        }
    }

    private suspend fun applyPendingToLiveSession(active: MdrArqSession, pending: PendingOfflineChanges) {
        val count = pending.pendingCount
        val hpNow = _uiState.value.headphone
        val caps = hpNow.capabilities
        val isV1 = hpNow.protocolVersion == MdrProtocolVersion.V1

        if (caps.supportsNoiseControl) {
            pending.noiseControl?.let { nc ->
                val payload = if (isV1) {
                    SonyV1Codec.setNoiseControl(nc, caps.ncControlSubtype)
                } else {
                    Wh1000Xm5Codec.setNoiseControl(nc, dragging = false, subtype = caps.ncControlSubtype)
                }
                runCatching { active.send(payload) }
            }
        }
        if (caps.supportsEqualizer) {
            if (pending.eqPresetCode == (EqualizerPreset.MANUAL.wireByte.toInt() and 0xFF)) {
                val baseEq = hpNow.equalizer
                val cb = pending.eqClearBass ?: baseEq.clearBass
                val bands = pending.eqBands ?: baseEq.bands
                val payload = if (isV1) {
                    SonyV1Codec.setEqCustom(cb, bands, stepCount = baseEq.stepCount, hasClearBass = baseEq.hasClearBass)
                } else {
                    Wh1000Xm5Codec.setEqCustom(cb, bands, stepCount = baseEq.stepCount, hasClearBass = baseEq.hasClearBass)
                }
                runCatching { active.send(payload) }
            } else {
                pending.eqPresetCode?.let { code ->
                    val payload = if (isV1) SonyV1Codec.setEqPreset(code) else Wh1000Xm5Codec.setEqPreset(code)
                    runCatching { active.send(payload) }
                }
            }
        }
        if (caps.supportsDsee) {
            pending.dseeExtreme?.let { enabled ->
                val payload = if (isV1) SonyV1Codec.setDsee(enabled) else Wh1000Xm5Codec.setDsee(enabled)
                runCatching { active.send(payload) }
            }
        }
        if (caps.supportsConnectionPriority) {
            pending.connectionPriorityWire?.let { wire ->
                val prio = ConnectionPriority.fromByte(wire.toByte())
                val payload = if (isV1) SonyV1Codec.setConnectionPriority(prio) else Wh1000Xm5Codec.setConnectionPriority(prio)
                runCatching { active.send(payload) }
            }
        }
        if (caps.supportsSpeakToChat && !isV1) {
            pending.speakToChat?.let { runCatching { active.send(Wh1000Xm5Codec.setSpeakToChat(it)) } }
            if (pending.speakToChatSensitivityWire != null || pending.speakToChatTimeoutWire != null) {
                val sens = pending.speakToChatSensitivityWire?.let { SpeakToChatSensitivity.fromByte(it.toByte()) }
                    ?: hpNow.speakToChatSensitivity
                val timeout = pending.speakToChatTimeoutWire?.let { SpeakToChatTimeout.fromByte(it.toByte()) }
                    ?: hpNow.speakToChatTimeout
                runCatching { active.send(Wh1000Xm5Codec.setSpeakToChatConfig(sens, timeout)) }
            }
        }
        if (caps.supportsWearingDetection) {
            pending.wearingDetection?.let { enabled ->
                val payload = if (isV1) SonyV1Codec.setWearingDetection(enabled) else Wh1000Xm5Codec.setWearingDetection(enabled)
                runCatching { active.send(payload) }
            }
        }
        if (caps.supportsTouchPanel && !isV1) {
            pending.touchPanelEnabled?.let { enabled ->
                val slot = hpNow.touchPanelSettingId ?: 0xD1
                runCatching { active.send(Wh1000Xm5Codec.setGeneralSetting(slot, enabled)) }
            }
        }
        if (caps.supportsAutoPowerOff) {
            pending.autoPowerOffWire?.let { wire ->
                AutoPowerOff.fromByte(wire.toByte())?.let { mode ->
                    val timer = hpNow.autoPowerOffLastTimerByte
                    val payload = if (isV1) {
                        SonyV1Codec.setAutoPowerOff(mode, timer)
                    } else {
                        Wh1000Xm5Codec.setAutoPowerOff(mode, timer, caps.autoPowerOffSubtype)
                    }
                    runCatching { active.send(payload) }
                }
            }
        }
        if (caps.supportsNcAmbButtonCycle && !isV1) {
            pending.ncAmbButtonCycleWire?.let { wire ->
                NcAmbButtonCycle.fromByte(wire.toByte())?.let { cycle ->
                    runCatching { active.send(Wh1000Xm5Codec.setNcAmbButtonCycle(cycle)) }
                }
            }
        }
        if (caps.supportsVoiceAssistant && !isV1) {
            pending.voiceAssistantWire?.let { wire ->
                runCatching { active.send(Wh1000Xm5Codec.setVoiceAssistant(VoiceAssistant.fromByte(wire.toByte()))) }
            }
        }
        if (caps.supportsQuickAccess && !isV1 && (pending.quickAccessDoubleWire != null || pending.quickAccessTripleWire != null)) {
            val d = pending.quickAccessDoubleWire?.let { QuickAccessService(it.toByte()) } ?: hpNow.quickAccessDoubleTap
            val t = pending.quickAccessTripleWire?.let { QuickAccessService(it.toByte()) } ?: hpNow.quickAccessTripleTap
            runCatching { active.send(Wh1000Xm5Codec.setQuickAccess(d, t)) }
        }
        if (caps.supportsMultipoint && !isV1) {
            pending.multipointEnabled?.let { enabled ->
                val slot = hpNow.multipointSettingId ?: 0xD2
                runCatching { active.send(Wh1000Xm5Codec.setGeneralSetting(slot, enabled)) }
            }
        }
        if (caps.supportsVoiceGuidance) {
            pending.voiceGuidanceEnabled?.let { enabled ->
                val lang = hpNow.voiceGuidanceLanguageCode
                if (isV1) {
                    runCatching { active.send(SonyV1Codec.setVoiceGuidance(enabled, lang), MdrDataType.DATA_MDR) }
                } else {
                    runCatching { active.send(Wh1000Xm5Codec.setVoiceGuidance(enabled, lang), MdrDataType.DATA_MDR_NO2) }
                }
            }
        }

        val updatedHp = pending.applyOverlay(_uiState.value.headphone)
        lastCachedBaseState = updatedHp
        prefs.savePendingChangesFor(updatedHp.bluetoothAddress, null)
        prefs.saveCachedSnapshotFor(updatedHp.bluetoothAddress, CachedHeadphoneSnapshot.from(updatedHp, System.currentTimeMillis()))
        _uiState.update {
            it.copy(
                headphone = updatedHp,
                pendingChanges = null,
                errorMessage = "Synced $count queued change(s) to ${updatedHp.modelName}"
            )
        }
        Log.d(TAG, "Auto-synced $count offline queued change(s) to ${updatedHp.modelName}")
    }

    fun discardPendingChanges() {
        val addr = _uiState.value.headphone.bluetoothAddress
        scope.launch { prefs.savePendingChangesFor(addr, null) }
        _uiState.update { curr ->
            val restored = if (curr.connectionStatus == ConnectionStatus.OFFLINE) lastCachedBaseState else curr.headphone
            curr.copy(pendingChanges = null, headphone = restored)
        }
    }

    private fun queueOfflineChange(
        persist: Boolean = true,
        transform: (PendingOfflineChanges) -> PendingOfflineChanges
    ) {
        val updatedState = _uiState.updateAndGet { curr ->
            val nextPending = transform(curr.pendingChanges ?: PendingOfflineChanges())
            val overlaid = nextPending.applyOverlay(curr.headphone)
            curr.copy(pendingChanges = nextPending, headphone = overlaid)
        }
        if (persist) {
            val toSave = updatedState.pendingChanges
            val addr = updatedState.headphone.bluetoothAddress
            scope.launch { prefs.savePendingChangesFor(addr, toSave) }
        }
    }

    private fun applyHeadphoneUpdate(updated: HeadphoneState, persistSnapshot: Boolean = false) {
        val now = System.currentTimeMillis()
        val vault = _uiState.value.vaultSnapshot
        val diffs = vault?.diffsFrom(updated).orEmpty()

        val lockedMac = _uiState.value.lockedPlaybackAddress
        if (lockedMac != null) {
            val playing = updated.pairedDevices.firstOrNull { it.isPlaying }
            if (playing != null && !playing.address.equals(lockedMac, ignoreCase = true)) {
                val lockedConnected = updated.pairedDevices.any { it.address.equals(lockedMac, true) && it.isConnected }
                if (lockedConnected) {
                    sendCommand(Wh1000Xm5Codec.switchAudioSource(lockedMac), MdrDataType.DATA_MDR_NO2)
                }
            }
        }

        _uiState.update {
            it.copy(
                headphone = updated,
                lastSeenMs = now,
                vaultDiffs = diffs
            )
        }

        val battLvl = updated.battery.effectiveLevel
        if (battLvl != null && battLvl != lastLoggedBatteryLevel) {
            lastLoggedBatteryLevel = battLvl
            val ncActive = updated.noiseControl.mode != NoiseControlMode.OFF
            val highDsp = updated.codec.isHighDraw || updated.dseeExtreme
            val addr = updated.bluetoothAddress
            val sample = BatterySample(now, battLvl, updated.battery.isCharging, ncActive, highDsp, addr)
            scope.launch {
                batteryDb.insertSample(sample)
                val history = batteryDb.getRecentSamples(addr, 300)
                _uiState.update { it.copy(batteryHistory = history) }
                recomputeBatteryProjection()
            }
        } else {
            recomputeBatteryProjection()
        }

        if (persistSnapshot && _uiState.value.connectionStatus != ConnectionStatus.SIMULATED) {
            lastCachedBaseState = updated
            scope.launch {
                prefs.saveCachedSnapshotFor(updated.bluetoothAddress, CachedHeadphoneSnapshot.from(updated, now))
                if (updated.noiseControl.mode == NoiseControlMode.AMBIENT_SOUND) {
                    prefs.saveLastAmbientConfig(updated.noiseControl.ambientLevel, updated.noiseControl.focusOnVoice)
                }
            }
        }
        if (persistSnapshot) {
            scheduleWidgetUpdate()
        }
    }

    private fun scheduleWidgetUpdate(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastWidgetPushMs < 1_500L) return
        lastWidgetPushMs = now
        scope.launch {
            runCatching { MurmurGlanceWidget().updateAll(context) }
        }
    }

    private fun recomputeBatteryProjection() {
        val curr = _uiState.value
        val ncActive = curr.headphone.noiseControl.mode != NoiseControlMode.OFF
        val highDsp = curr.headphone.codec.isHighDraw || curr.headphone.dseeExtreme
        val baseline = curr.headphone.deviceProfile.batteryBaseline
        val projection = BatteryDepletionEstimator.project(
            currentLevel = curr.headphone.battery.effectiveLevel,
            isCharging = curr.headphone.battery.isCharging,
            ncActive = ncActive,
            highPowerDsp = highDsp,
            age = curr.headphoneAge,
            samples = curr.batteryHistory,
            nowMs = System.currentTimeMillis(),
            baseline = baseline
        )
        _uiState.update { it.copy(batteryProjection = projection) }

        if (curr.fastCalibrationActive && projection.isCalibrated) {
            scope.launch { prefs.setFastCalibrationActive(false) }
        }
    }

    fun disconnect() {
        teardownSession()
        _uiState.update { it.copy(connectionStatus = ConnectionStatus.OFFLINE, fallbackNotice = null) }
        scheduleWidgetUpdate(force = true)
    }

    private fun teardownSession() {
        notificationJob?.cancel()
        externalStateJob?.cancel()
        externalDisconnectJob?.cancel()
        disconnectJob?.cancel()
        batteryPollJob?.cancel()
        session?.close()
        externalSession?.close()
        session = null
        externalSession = null
        simTransport = null
    }

    private fun activeSessionOrWarn(): MdrArqSession? {
        val active = session
        if (active == null || !active.isConnected) {
            _uiState.update { it.copy(errorMessage = "Connect your headphones to use this action") }
            return null
        }
        return active
    }

    private fun sendCommand(payload: ByteArray, table: MdrDataType = MdrDataType.DATA_MDR) {
        val active = activeSessionOrWarn() ?: return
        scope.launch {
            runCatching { active.send(payload, table) }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    // MARK: - Headphone Controls (Live or Queued Offline)

    fun setNoiseControl(mode: NoiseControlMode, ambientLevel: Int? = null, focusOnVoice: Boolean? = null, dragging: Boolean = false) {
        val hp = _uiState.value.headphone
        val prev = hp.noiseControl
        val next = NoiseControlState(
            mode = mode,
            ambientLevel = (ambientLevel ?: prev.ambientLevel).coerceIn(1, 20),
            focusOnVoice = focusOnVoice ?: prev.focusOnVoice
        )
        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            applyHeadphoneUpdate(hp.copy(noiseControl = next), persistSnapshot = !dragging)
            if (!dragging) {
                scope.launch {
                    runCatching { ext.setNoiseControl(next) }
                        .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
                }
            }
            return
        }

        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            val subtype = hp.capabilities.ncControlSubtype
            applyHeadphoneUpdate(hp.copy(noiseControl = next), persistSnapshot = !dragging)
            val payload = if (hp.protocolVersion == MdrProtocolVersion.V1) {
                SonyV1Codec.setNoiseControl(next, subtype)
            } else {
                Wh1000Xm5Codec.setNoiseControl(next, dragging, subtype)
            }
            active.sendLatest("nc", payload) { err ->
                _uiState.update { it.copy(errorMessage = err.message) }
            }
        } else {
            queueOfflineChange(persist = !dragging) { it.copy(noiseControl = next) }
        }
    }

    fun applyAmbientScene(scene: AmbientScene) {
        setNoiseControl(NoiseControlMode.AMBIENT_SOUND, scene.level, scene.focusOnVoice, dragging = false)
    }

    fun overwriteAmbientScene(sceneId: String) {
        val nc = _uiState.value.headphone.noiseControl
        val updated = _uiState.value.ambientScenes.map {
            if (it.id == sceneId) it.copy(
                name = if (nc.focusOnVoice) "Voice ${nc.ambientLevel}" else "Ambient ${nc.ambientLevel}",
                level = nc.ambientLevel,
                focusOnVoice = nc.focusOnVoice
            ) else it
        }
        scope.launch { prefs.saveAmbientScenes(updated) }
    }

    fun setNcAmbButtonCycle(cycle: NcAmbButtonCycle) {
        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            applyHeadphoneUpdate(_uiState.value.headphone.copy(ncAmbButtonCycle = cycle))
            sendCommand(Wh1000Xm5Codec.setNcAmbButtonCycle(cycle))
        } else {
            queueOfflineChange { it.copy(ncAmbButtonCycleWire = cycle.wireValue.toInt() and 0xFF) }
        }
    }

    fun setEqPreset(preset: EqualizerPreset) {
        val code = preset.wireByte.toInt() and 0xFF
        val hp = _uiState.value.headphone
        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            val eq = hp.equalizer.copy(presetCode = code)
            applyHeadphoneUpdate(hp.copy(equalizer = eq), persistSnapshot = true)
            scope.launch {
                runCatching { ext.setEqPreset(preset) }
                    .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            }
            return
        }

        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            val eq = hp.equalizer.copy(presetCode = code)
            applyHeadphoneUpdate(hp.copy(equalizer = eq), persistSnapshot = true)
            val payload = if (hp.protocolVersion == MdrProtocolVersion.V1) {
                SonyV1Codec.setEqPreset(code)
            } else {
                Wh1000Xm5Codec.setEqPreset(code)
            }
            sendCommand(payload)
        } else {
            queueOfflineChange { it.copy(eqPresetCode = code, eqClearBass = null, eqBands = null) }
        }
    }

    fun setEqCustom(clearBass: Int, bands: List<Int>, dragging: Boolean = false) {
        val hp = _uiState.value.headphone
        val currEq = hp.equalizer
        val maxGain = currEq.maxGain
        val minGain = currEq.minGain
        val cb = if (currEq.hasClearBass) clearBass.coerceIn(minGain, maxGain) else 0
        val targetCount = currEq.bandCount.coerceAtLeast(1)
        val clampedBands = (0 until targetCount).map { idx ->
            (bands.getOrElse(idx) { 0 }).coerceIn(minGain, maxGain)
        }
        val manualCode = EqualizerPreset.MANUAL.wireByte.toInt() and 0xFF

        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            val eq = currEq.copy(presetCode = manualCode, clearBass = cb, bands = clampedBands)
            applyHeadphoneUpdate(hp.copy(equalizer = eq), persistSnapshot = !dragging)
            if (!dragging) {
                scope.launch {
                    runCatching { ext.setEqCustom(cb, clampedBands) }
                        .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
                }
            }
            return
        }

        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            val eq = currEq.copy(
                presetCode = manualCode,
                clearBass = cb,
                bands = clampedBands
            )
            applyHeadphoneUpdate(hp.copy(equalizer = eq), persistSnapshot = !dragging)
            val payload = if (hp.protocolVersion == MdrProtocolVersion.V1) {
                SonyV1Codec.setEqCustom(
                    clearBass = cb,
                    bands = clampedBands,
                    presetCode = manualCode,
                    stepCount = currEq.stepCount,
                    hasClearBass = currEq.hasClearBass
                )
            } else {
                Wh1000Xm5Codec.setEqCustom(
                    clearBass = cb,
                    bands = clampedBands,
                    presetCode = manualCode,
                    stepCount = currEq.stepCount,
                    hasClearBass = currEq.hasClearBass
                )
            }
            active.sendLatest("eq", payload) { err ->
                _uiState.update { it.copy(errorMessage = err.message) }
            }
        } else {
            queueOfflineChange(persist = !dragging) {
                it.copy(eqPresetCode = manualCode, eqClearBass = cb, eqBands = clampedBands)
            }
        }
    }

    fun applyCustomEqProfile(profile: CustomEqProfile) {
        setEqCustom(profile.clearBass, profile.bands, dragging = false)
    }

    fun saveCurrentEqAsProfile(name: String) {
        val eq = _uiState.value.headphone.equalizer
        val newProfile = CustomEqProfile(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Custom Profile" },
            clearBass = eq.clearBass,
            bands = eq.bands.ifEmpty { List(eq.bandCount.coerceAtLeast(5)) { 0 } }
        )
        scope.launch { prefs.saveCustomEqProfiles(_uiState.value.customEqProfiles + newProfile) }
    }

    fun renameCustomEqProfile(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val updated = _uiState.value.customEqProfiles.map { if (it.id == id) it.copy(name = trimmed) else it }
        scope.launch { prefs.saveCustomEqProfiles(updated) }
    }

    fun deleteCustomEqProfile(id: String) {
        val updated = _uiState.value.customEqProfiles.filterNot { it.id == id }
        scope.launch { prefs.saveCustomEqProfiles(updated) }
    }

    fun setDseeExtreme(enabled: Boolean) {
        val hp = _uiState.value.headphone
        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            applyHeadphoneUpdate(hp.copy(dseeExtreme = enabled), persistSnapshot = true)
            val payload = if (hp.protocolVersion == MdrProtocolVersion.V1) {
                SonyV1Codec.setDsee(enabled)
            } else {
                Wh1000Xm5Codec.setDsee(enabled)
            }
            sendCommand(payload)
        } else {
            queueOfflineChange { it.copy(dseeExtreme = enabled) }
        }
    }

    fun setConnectionPriority(priority: ConnectionPriority) {
        val hp = _uiState.value.headphone
        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            applyHeadphoneUpdate(hp.copy(connectionPriority = priority))
            val payload = if (hp.protocolVersion == MdrProtocolVersion.V1) {
                SonyV1Codec.setConnectionPriority(priority)
            } else {
                Wh1000Xm5Codec.setConnectionPriority(priority)
            }
            sendCommand(payload)
        } else {
            queueOfflineChange { it.copy(connectionPriorityWire = priority.wireByte.toInt() and 0xFF) }
        }
    }

    fun setSpeakToChat(enabled: Boolean) {
        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            applyHeadphoneUpdate(_uiState.value.headphone.copy(speakToChat = enabled), persistSnapshot = true)
            scope.launch {
                runCatching { ext.setSpeakToChat(enabled) }
                    .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            }
            return
        }

        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            applyHeadphoneUpdate(_uiState.value.headphone.copy(speakToChat = enabled), persistSnapshot = true)
            sendCommand(Wh1000Xm5Codec.setSpeakToChat(enabled))
        } else {
            queueOfflineChange { it.copy(speakToChat = enabled) }
        }
    }

    fun setSpeakToChatConfig(sensitivity: SpeakToChatSensitivity, timeout: SpeakToChatTimeout) {
        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            applyHeadphoneUpdate(
                _uiState.value.headphone.copy(speakToChatSensitivity = sensitivity, speakToChatTimeout = timeout)
            )
            sendCommand(Wh1000Xm5Codec.setSpeakToChatConfig(sensitivity, timeout))
        } else {
            queueOfflineChange {
                it.copy(
                    speakToChatSensitivityWire = sensitivity.wireByte.toInt() and 0xFF,
                    speakToChatTimeoutWire = timeout.wireByte.toInt() and 0xFF
                )
            }
        }
    }

    fun setWearingDetection(enabled: Boolean) {
        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            applyHeadphoneUpdate(_uiState.value.headphone.copy(wearingDetection = enabled), persistSnapshot = true)
            scope.launch {
                runCatching { ext.setWearingDetection(enabled) }
                    .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            }
            return
        }

        val hp = _uiState.value.headphone
        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            applyHeadphoneUpdate(hp.copy(wearingDetection = enabled), persistSnapshot = true)
            val payload = if (hp.protocolVersion == MdrProtocolVersion.V1) {
                SonyV1Codec.setWearingDetection(enabled)
            } else {
                Wh1000Xm5Codec.setWearingDetection(enabled)
            }
            sendCommand(payload)
        } else {
            queueOfflineChange { it.copy(wearingDetection = enabled) }
        }
    }

    fun setTouchPanelEnabled(enabled: Boolean) {
        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            val hp = _uiState.value.headphone
            val slotId = hp.touchPanelSettingId ?: 0xD1
            val updatedGs = hp.generalSettings.map { if (it.id == slotId) it.copy(isOn = enabled) else it }
            applyHeadphoneUpdate(hp.copy(generalSettings = updatedGs), persistSnapshot = true)
            scope.launch {
                runCatching { ext.setTouchPanelEnabled(enabled) }
                    .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            }
            return
        }

        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            val slotId = _uiState.value.headphone.touchPanelSettingId ?: 0xD1
            val updatedGs = _uiState.value.headphone.generalSettings.map {
                if (it.id == slotId) it.copy(isOn = enabled) else it
            }
            applyHeadphoneUpdate(_uiState.value.headphone.copy(generalSettings = updatedGs), persistSnapshot = true)
            sendCommand(Wh1000Xm5Codec.setGeneralSetting(slotId, enabled))
        } else {
            queueOfflineChange { it.copy(touchPanelEnabled = enabled) }
        }
    }

    fun setAutoPowerOff(mode: AutoPowerOff) {
        val hp = _uiState.value.headphone
        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            applyHeadphoneUpdate(hp.copy(autoPowerOff = mode))
            scope.launch {
                runCatching { ext.setAutoPowerOff(mode) }
                    .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            }
            return
        }

        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            val timer = hp.autoPowerOffLastTimerByte
            applyHeadphoneUpdate(hp.copy(autoPowerOff = mode))
            val payload = if (hp.protocolVersion == MdrProtocolVersion.V1) {
                SonyV1Codec.setAutoPowerOff(mode, timer)
            } else {
                Wh1000Xm5Codec.setAutoPowerOff(mode, timer, hp.capabilities.autoPowerOffSubtype)
            }
            sendCommand(payload)
        } else {
            queueOfflineChange { it.copy(autoPowerOffWire = mode.wireByte.toInt() and 0xFF) }
        }
    }

    fun setAssignableSettings(presets: List<AssignablePreset>) {
        if (activeSessionOrWarn() == null) return
        val hp = _uiState.value.headphone
        val updated = hp.assignableSettings.mapIndexed { idx, setting ->
            if (idx < presets.size) setting.copy(preset = presets[idx]) else setting
        }
        applyHeadphoneUpdate(hp.copy(assignableSettings = updated))
        val payload = if (hp.protocolVersion == MdrProtocolVersion.V1) {
            SonyV1Codec.setAssignableSettings(presets)
        } else {
            Wh1000Xm5Codec.setAssignableSettings(presets)
        }
        sendCommand(payload)
    }

    fun setVoiceAssistant(assistant: VoiceAssistant) {
        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            applyHeadphoneUpdate(_uiState.value.headphone.copy(voiceAssistant = assistant))
            sendCommand(Wh1000Xm5Codec.setVoiceAssistant(assistant))
        } else {
            queueOfflineChange { it.copy(voiceAssistantWire = assistant.wireByte.toInt() and 0xFF) }
        }
    }

    fun setQuickAccess(doubleTap: QuickAccessService, tripleTap: QuickAccessService) {
        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            applyHeadphoneUpdate(
                _uiState.value.headphone.copy(quickAccessDoubleTap = doubleTap, quickAccessTripleTap = tripleTap)
            )
            sendCommand(Wh1000Xm5Codec.setQuickAccess(doubleTap, tripleTap))
        } else {
            queueOfflineChange {
                it.copy(
                    quickAccessDoubleWire = doubleTap.wireByte.toInt() and 0xFF,
                    quickAccessTripleWire = tripleTap.wireByte.toInt() and 0xFF
                )
            }
        }
    }

    fun setVoiceGuidance(enabled: Boolean) {
        val hp = _uiState.value.headphone
        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            applyHeadphoneUpdate(hp.copy(voiceGuidanceEnabled = enabled))
            scope.launch {
                runCatching { ext.setVoiceGuidance(enabled) }
                    .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            }
            return
        }

        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            val lang = hp.voiceGuidanceLanguageCode
            applyHeadphoneUpdate(hp.copy(voiceGuidanceEnabled = enabled))
            if (hp.protocolVersion == MdrProtocolVersion.V1) {
                sendCommand(SonyV1Codec.setVoiceGuidance(enabled, lang), MdrDataType.DATA_MDR)
            } else {
                sendCommand(Wh1000Xm5Codec.setVoiceGuidance(enabled, lang), MdrDataType.DATA_MDR_NO2)
            }
        } else {
            queueOfflineChange { it.copy(voiceGuidanceEnabled = enabled) }
        }
    }

    fun setMultipointEnabled(enabled: Boolean) {
        val ext = externalSession?.takeIf { it.isConnected }
        if (ext != null) {
            val hp = _uiState.value.headphone
            val slotId = hp.multipointSettingId ?: 0xD2
            val updatedGs = hp.generalSettings.map { if (it.id == slotId) it.copy(isOn = enabled) else it }
            applyHeadphoneUpdate(hp.copy(generalSettings = updatedGs), persistSnapshot = true)
            scope.launch {
                runCatching { ext.setMultipointEnabled(enabled) }
                    .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
            }
            return
        }

        val active = session?.takeIf { it.isConnected }
        if (active != null) {
            val slotId = _uiState.value.headphone.multipointSettingId ?: 0xD2
            val updatedGs = _uiState.value.headphone.generalSettings.map {
                if (it.id == slotId) it.copy(isOn = enabled) else it
            }
            applyHeadphoneUpdate(_uiState.value.headphone.copy(generalSettings = updatedGs), persistSnapshot = true)
            sendCommand(Wh1000Xm5Codec.setGeneralSetting(slotId, enabled))
        } else {
            queueOfflineChange { it.copy(multipointEnabled = enabled) }
        }
    }

    fun switchAudioSource(address: String) {
        sendCommand(Wh1000Xm5Codec.switchAudioSource(address), MdrDataType.DATA_MDR_NO2)
    }

    fun togglePlaybackSourceLock(address: String) {
        if (activeSessionOrWarn() == null) return
        _uiState.update { curr ->
            val next = if (curr.lockedPlaybackAddress.equals(address, ignoreCase = true)) null else address
            curr.copy(lockedPlaybackAddress = next)
        }
    }

    fun performDeviceAction(action: Wh1000Xm5Codec.DeviceAction, address: String) {
        sendCommand(Wh1000Xm5Codec.performDeviceAction(action, address), MdrDataType.DATA_MDR_NO2)
    }

    fun setPairingMode(enabled: Boolean) {
        if (activeSessionOrWarn() == null) return
        applyHeadphoneUpdate(_uiState.value.headphone.copy(pairingMode = enabled))
        sendCommand(Wh1000Xm5Codec.setPairingMode(enabled), MdrDataType.DATA_MDR_NO2)
    }

    fun respondToAlert(accept: Boolean) {
        val alert = _uiState.value.headphone.pendingAlert ?: return
        applyHeadphoneUpdate(_uiState.value.headphone.copy(pendingAlert = null))
        sendCommand(Wh1000Xm5Codec.respondToAlert(alert.messageType, accept))
    }

    fun powerOffHeadphones() {
        if (activeSessionOrWarn() == null) return
        val payload = if (_uiState.value.headphone.protocolVersion == MdrProtocolVersion.V1) {
            SonyV1Codec.powerOffHeadphones()
        } else {
            Wh1000Xm5Codec.powerOffHeadphones()
        }
        sendCommand(payload)
        scope.launch {
            delay(300)
            disconnect()
        }
    }

    // MARK: - Settings Vault & Preferences

    fun saveVaultSnapshot() {
        val hp = _uiState.value.headphone
        val snap = SettingsVaultSnapshot.fromState(hp, System.currentTimeMillis())
        scope.launch { prefs.saveVaultSnapshotFor(hp.bluetoothAddress, snap) }
    }

    fun restoreVault(snapshot: SettingsVaultSnapshot? = _uiState.value.vaultSnapshot) {
        val snap = snapshot ?: return
        val caps = _uiState.value.headphone.capabilities
        if (caps.supportsNoiseControl) {
            setNoiseControl(snap.noiseMode, snap.ambientLevel, snap.focusOnVoice)
        }
        if (caps.supportsEqualizer) {
            if (snap.eqPresetCode == 0xA0) {
                setEqCustom(snap.eqClearBass, snap.eqBands)
            } else {
                EqualizerPreset.fromByte(snap.eqPresetCode.toByte())?.let { setEqPreset(it) }
            }
        }
        if (caps.supportsDsee) setDseeExtreme(snap.dseeExtreme)
        if (caps.supportsSpeakToChat) {
            setSpeakToChat(snap.speakToChat)
            setSpeakToChatConfig(
                SpeakToChatSensitivity.fromByte(snap.speakToChatSensitivityWire.toByte()),
                SpeakToChatTimeout.fromByte(snap.speakToChatTimeoutWire.toByte())
            )
        }
        if (caps.supportsWearingDetection) setWearingDetection(snap.wearingDetection)
        if (caps.supportsTouchPanel) setTouchPanelEnabled(snap.touchPanelEnabled)
        if (caps.supportsAutoPowerOff) {
            AutoPowerOff.fromByte(snap.autoPowerOffWire.toByte())?.let { setAutoPowerOff(it) }
        }
        if (caps.supportsNcAmbButtonCycle) {
            NcAmbButtonCycle.fromByte(snap.ncAmbButtonCycleWire.toByte())?.let { setNcAmbButtonCycle(it) }
        }
        if (caps.supportsConnectionPriority) {
            setConnectionPriority(ConnectionPriority.fromByte(snap.connectionPriorityWire.toByte()))
        }
        if (caps.supportsVoiceAssistant) {
            setVoiceAssistant(VoiceAssistant.fromByte(snap.voiceAssistantWire.toByte()))
        }
        if (caps.supportsMultipoint) setMultipointEnabled(snap.multipointEnabled)
        if (caps.supportsVoiceGuidance) setVoiceGuidance(snap.voiceGuidanceEnabled)
    }

    fun setThemeMode(mode: AppThemeMode) { scope.launch { prefs.setThemeMode(mode) } }
    fun setHeadphoneAge(age: HeadphoneAge) {
        val addr = _uiState.value.headphone.bluetoothAddress
        scope.launch { prefs.setHeadphoneAgeFor(addr, age) }
    }
    fun setFinishOverride(override: HeadphoneFinishOverride) {
        val addr = _uiState.value.headphone.bluetoothAddress
        scope.launch { prefs.setFinishOverrideFor(addr, override) }
    }
    fun setSimulatedMode(enabled: Boolean) { scope.launch { prefs.setSimulatedMode(enabled) } }
    fun setSimulatedProfile(profile: SimulatedSonyProfile) { scope.launch { prefs.setSimulatedProfile(profile) } }
    fun setDeveloperToolsUnlocked(unlocked: Boolean) { scope.launch { prefs.setDeveloperToolsUnlocked(unlocked) } }
    fun setAutoEnforceVault(enabled: Boolean) { scope.launch { prefs.setAutoEnforceVault(enabled) } }
    fun clearError() { _uiState.update { it.copy(errorMessage = null) } }

    // MARK: - Simulation Debug Triggers

    fun simDropBattery(delta: Int = 5) { simTransport?.simulateBatteryDrop(delta) }
    fun simToggleCharging() { simTransport?.simulateChargingToggle() }
    fun simExternalReset() { simTransport?.simulateExternalSettingsReset() }

    /**
     * Used by Home-Screen Glance Widgets & Quick Settings Tile:
     * Uses the live session if connected, otherwise performs a fast ~350ms
     * ephemeral RFCOMM burst and closes cleanly.
     */
    suspend fun executeEphemeralNoiseControl(targetMode: NoiseControlMode): Boolean {
        val (lastLvl, lastVoice) = prefs.getLastAmbientConfig()
        val desired = NoiseControlState(targetMode, lastLvl, lastVoice)

        if (session?.isConnected == true || externalSession?.isConnected == true) {
            setNoiseControl(targetMode, lastLvl, lastVoice)
            return true
        }

        if (_uiState.value.simulatedMode) {
            setNoiseControl(targetMode, lastLvl, lastVoice)
            return true
        }

        val connectedA2dp = AndroidRfcommTransport.getConnectedA2dpAddresses(context)
        val candidates = AndroidRfcommTransport.findBondedSonyDevices(
            context = context,
            connectedAudioAddresses = connectedA2dp,
            preferredAddress = prefs.getLastDeviceAddress()
        )
        if (candidates.isEmpty()) return false

        for (candidate in candidates) {
            val isSony = candidate.detectedProtocol == MdrProtocolVersion.V1 ||
                candidate.detectedProtocol == MdrProtocolVersion.V2
            if (!isSony) {
                if (candidate.detectedProtocol == MdrProtocolVersion.GENERIC_BT) continue
                val ext = createExternalSession(candidate.detectedProtocol, candidate.preferredServiceUuid)
                    ?: continue
                try {
                    val synced = ext.connectAndSync(candidate.address, candidate.name)
                    ext.setNoiseControl(desired)
                    applyHeadphoneUpdate(synced.copy(noiseControl = desired), persistSnapshot = true)
                    prefs.saveLastDeviceAddress(candidate.address)
                    return true
                } catch (_: Throwable) {
                    // Try next candidate
                } finally {
                    ext.close()
                }
                continue
            }

            for (proto in candidate.preferredProtocols) {
                val transport = AndroidRfcommTransport(context, serviceUuidFor(proto))
                val burst = MdrArqSession(transport)
                try {
                    burst.connect(candidate.address)
                    val protoReply = runCatching {
                        burst.query(protocolInfoPayload(proto), 0x01, timeoutMs = 1000L)
                    }.getOrNull()
                    val detected = if (protoReply != null) detectProtocol(proto, protoReply) else proto
                    var nextState = _uiState.value.headphone.copy(
                        bluetoothAddress = candidate.address,
                        protocolVersion = detected,
                        noiseControl = desired
                    )
                    if (protoReply != null) {
                        nextState = applyTableMessage(nextState, MdrDataType.DATA_MDR, protoReply)
                    }
                    val supportCmd = if (detected == MdrProtocolVersion.V1) {
                        SonyV1Codec.getSupportFunctions()
                    } else {
                        Wh1000Xm5Codec.getSupportFunctionsT1()
                    }
                    val t1Support = runCatching { burst.query(supportCmd, 0x07, 0x00, timeoutMs = 1000L) }.getOrNull()
                    if (t1Support != null) {
                        nextState = applyTableMessage(nextState, MdrDataType.DATA_MDR, t1Support)
                    }
                    val caps = nextState.capabilities
                    if (detected == MdrProtocolVersion.V1) {
                        burst.send(SonyV1Codec.setNoiseControl(desired, caps.ncControlSubtype))
                        val batt = if (caps.supportsDualBattery) {
                            runCatching { burst.query(SonyV1Codec.getLeftRightBattery(), 0x11, 0x01) }.getOrNull()
                        } else {
                            runCatching { burst.query(SonyV1Codec.getBattery(), 0x11, 0x00) }.getOrNull()
                        }
                        if (batt != null) nextState = SonyV1Codec.applyTable1Message(nextState, batt)
                    } else {
                        burst.send(Wh1000Xm5Codec.setNoiseControl(desired, dragging = false, subtype = caps.ncControlSubtype))
                        val batt = if (caps.supportsDualBattery) {
                            runCatching { burst.query(Wh1000Xm5Codec.getLeftRightBattery(), 0x23, 0x01) }.getOrNull()
                        } else {
                            runCatching { burst.query(Wh1000Xm5Codec.getBattery(), 0x23, 0x00) }.getOrNull()
                        }
                        if (batt != null) nextState = Wh1000Xm5Codec.applyTable1Message(nextState, batt)
                    }
                    applyHeadphoneUpdate(nextState, persistSnapshot = true)
                    prefs.saveLastDeviceAddress(candidate.address)
                    return true
                } catch (_: Throwable) {
                    // Try next protocol / candidate
                } finally {
                    burst.close()
                }
            }
        }
        return false
    }

    companion object {
        private const val TAG = "MurmurBT"
    }
}
