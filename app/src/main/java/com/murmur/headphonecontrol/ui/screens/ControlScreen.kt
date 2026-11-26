package com.murmur.headphonecontrol.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.murmur.headphonecontrol.data.AmbientScene
import com.murmur.headphonecontrol.data.BatterySample
import com.murmur.headphonecontrol.data.ConnectionStatus
import com.murmur.headphonecontrol.data.FallbackNotice
import com.murmur.headphonecontrol.data.HeadphoneAge
import com.murmur.headphonecontrol.data.MurmurUiState
import com.murmur.headphonecontrol.protocol.MdrProtocolVersion
import com.murmur.headphonecontrol.protocol.NoiseControlMode
import com.murmur.headphonecontrol.protocol.PairedDevice
import com.murmur.headphonecontrol.protocol.SpeakToChatSensitivity
import com.murmur.headphonecontrol.protocol.SpeakToChatTimeout
import com.murmur.headphonecontrol.protocol.Wh1000Xm5Codec
import com.murmur.headphonecontrol.ui.components.AcousticModeDock
import com.murmur.headphonecontrol.ui.components.AmbientPrecisionScrubber
import com.murmur.headphonecontrol.ui.components.HeadphoneStage3D
import com.murmur.headphonecontrol.ui.components.MurmurCard
import com.murmur.headphonecontrol.ui.components.MurmurIcons
import com.murmur.headphonecontrol.ui.components.QuickControlTile
import com.murmur.headphonecontrol.ui.components.SectionEyebrow
import com.murmur.headphonecontrol.ui.theme.LocalMurmurColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ControlScreen(
    state: MurmurUiState,
    scrollState: ScrollState,
    hasBluetoothPermission: Boolean,
    onRequestBluetoothPermission: () -> Unit,
    onReconnect: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onDiscardPending: () -> Unit,
    onExitVirtualDevice: () -> Unit,
    onRestoreVault: () -> Unit,
    onNoiseMode: (NoiseControlMode) -> Unit,
    onAmbientDrag: (Int, Boolean) -> Unit,
    onFocusOnVoice: (Boolean) -> Unit,
    onApplyScene: (AmbientScene) -> Unit,
    onOverwriteScene: (String) -> Unit,
    onSwitchAudio: (String) -> Unit,
    onToggleLockSource: (String) -> Unit,
    onDeviceAction: (Wh1000Xm5Codec.DeviceAction, String) -> Unit,
    onTogglePairingMode: (Boolean) -> Unit,
    onSpeakToChat: (Boolean) -> Unit,
    onSpeakToChatConfig: (SpeakToChatSensitivity, SpeakToChatTimeout) -> Unit,
    onWearingDetection: (Boolean) -> Unit,
    onTouchPanel: (Boolean) -> Unit,
    onMultipoint: (Boolean) -> Unit,
    onSelectAge: (HeadphoneAge) -> Unit,
    onToggleCalibration: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    val haptic = LocalHapticFeedback.current
    var showBatterySheet by remember { mutableStateOf(false) }
    var showSpeakTuneSheet by remember { mutableStateOf(false) }
    var showDevicePickerSheet by remember { mutableStateOf(false) }
    var selectedDevice by remember { mutableStateOf<PairedDevice?>(null) }
    val caps = state.headphone.capabilities

    val nc = state.headphone.noiseControl
    val rawModeAccent = when (nc.mode) {
        NoiseControlMode.NOISE_CANCELLING -> c.accentAnc
        NoiseControlMode.AMBIENT_SOUND -> c.accentAmbient
        NoiseControlMode.OFF -> c.textSecondary
    }
    val modeAccent by animateColorAsState(
        targetValue = rawModeAccent,
        animationSpec = tween(320),
        label = "ambientAura"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(c.canvas)
    ) {
        val isOffline = state.connectionStatus == ConnectionStatus.OFFLINE
        // Subtle static top-edge radial ambient aura (0% idle GPU)
        Canvas(modifier = Modifier.fillMaxWidth().height(260.dp)) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        modeAccent.copy(alpha = when {
                            isOffline -> 0.04f
                            c.isDark -> 0.15f
                            else -> 0.11f
                        }),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, 0f),
                    radius = size.width * 0.85f
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Minimal Top Header
            ControlHeader(
                state = state,
                modeAccent = modeAccent,
                onReconnect = onReconnect,
                onOpenDevicePicker = { showDevicePickerSheet = true }
            )

            if (state.connectionStatus == ConnectionStatus.SIMULATED) {
                VirtualTestBanner(onExit = onExitVirtualDevice)
            }

            // Frameless 3D Turntable Showcase + Integrated Minimal Telemetry Strip
            HeadphoneHeroShowcase(
                state = state,
                modeAccent = modeAccent,
                isOffline = isOffline,
                isDarkTheme = c.isDark,
                onBatteryClick = { showBatterySheet = true }
            )

            // Missing permission recovery or Disconnected / Queued Sync card
            if (!hasBluetoothPermission) {
                BluetoothPermissionCard(onRequest = onRequestBluetoothPermission)
            } else if (isOffline) {
                DisconnectedStatusCard(
                    connectionHint = state.connectionHint,
                    pendingLabels = state.pendingChanges?.pendingLabels.orEmpty(),
                    onReconnect = onReconnect,
                    onDiscardPending = onDiscardPending
                )
            }

            // Prominent Fallback Mode Warning Banner
            state.fallbackNotice?.let { notice ->
                FallbackModeWarningBanner(
                    notice = notice,
                    onRetry = if (notice.canRetryControlChannel) onReconnect else null
                )
            }

            // Sleek Vault Drift Pill
            if (state.vaultDiffs.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = c.accentAnc.copy(alpha = 0.12f),
                    border = BorderStroke(0.75.dp, c.accentAnc.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                "Settings differ from Vault",
                                style = MaterialTheme.typography.titleSmall,
                                color = c.textPrimary
                            )
                            Text(
                                state.vaultDiffs.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.accentAnc)
                                .clickable(onClick = onRestoreVault)
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                "Restore",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (c.isDark) Color(0xFF04211E) else Color.White
                            )
                        }
                    }
                }
            }

            // Acoustic Control Section
            if (caps.supportsNoiseControl) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionEyebrow(text = "Acoustic Control")

                    AcousticModeDock(
                        selected = nc.mode,
                        onSelect = onNoiseMode
                    )

                    AnimatedVisibility(visible = nc.mode == NoiseControlMode.AMBIENT_SOUND) {
                        MurmurCard(accentGlow = c.accentAmbient) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Ambient Passthrough",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = c.textPrimary
                                    )
                                    Text(
                                        "${nc.ambientLevel} / 20",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = c.accentAmbient
                                    )
                                }

                                AmbientPrecisionScrubber(
                                    level = nc.ambientLevel,
                                    onLevelChanged = onAmbientDrag
                                )

                                // Focus on Voice Pill Row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(c.surfaceRecessed)
                                        .border(0.75.dp, c.hairline, RoundedCornerShape(16.dp))
                                        .clickable { onFocusOnVoice(!nc.focusOnVoice) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Focus on Voice", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.textPrimary)
                                        Text("Boost speech clarity while filtering low hum", style = MaterialTheme.typography.bodySmall, color = c.textTertiary)
                                    }
                                    Switch(
                                        checked = nc.focusOnVoice,
                                        onCheckedChange = onFocusOnVoice,
                                        colors = SwitchDefaults.colors(
                                            checkedTrackColor = c.accentAmbient,
                                            checkedThumbColor = if (c.isDark) Color(0xFF281203) else Color.White
                                        )
                                    )
                                }

                                // 3 Sculpted Quick-Scene Pills
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        state.ambientScenes.forEach { scene ->
                                            val selected = nc.ambientLevel == scene.level && nc.focusOnVoice == scene.focusOnVoice
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(
                                                        if (selected) c.accentAmbient.copy(alpha = 0.2f) else c.surfaceRecessed
                                                    )
                                                    .border(
                                                        0.75.dp,
                                                        if (selected) c.accentAmbient.copy(alpha = 0.65f) else c.hairline,
                                                        RoundedCornerShape(14.dp)
                                                    )
                                                    .combinedClickable(
                                                        onClick = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onApplyScene(scene)
                                                        },
                                                        onLongClick = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onOverwriteScene(scene.id)
                                                        }
                                                    )
                                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    scene.name,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (selected) c.accentAmbient else c.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        "Hold any scene to save current",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.textTertiary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Dynamic Quick Controls Grid (only render supported features)
            val hp = state.headphone
            val quickTileSpecs = buildList<@Composable (Modifier) -> Unit> {
                if (caps.supportsSpeakToChat) {
                    add { mod ->
                        val isAirPods = hp.protocolVersion == MdrProtocolVersion.AIRPODS_AAP
                        QuickControlTile(
                            title = if (isAirPods) "Conversational Awareness" else "Speak-to-Chat",
                            subtitle = if (hp.speakToChat) {
                                if (isAirPods) "On" else "${hp.speakToChatSensitivity.label} · ${hp.speakToChatTimeout.label.substringBefore(" ")}"
                            } else "Off",
                            icon = MurmurIcons.SpeakToChat,
                            active = hp.speakToChat,
                            accent = c.accentAnc,
                            onClick = { onSpeakToChat(!hp.speakToChat) },
                            onSecondaryClick = if (isAirPods) null else ({ showSpeakTuneSheet = true }),
                            modifier = mod
                        )
                    }
                }
                if (caps.supportsWearingDetection) {
                    add { mod ->
                        QuickControlTile(
                            title = "Wear Detection",
                            subtitle = if (hp.wearingDetection) "Auto-pause On" else "Off",
                            icon = MurmurIcons.WearingSensor,
                            active = hp.wearingDetection,
                            accent = c.accentAnc,
                            onClick = { onWearingDetection(!hp.wearingDetection) },
                            modifier = mod
                        )
                    }
                }
                if (caps.supportsTouchPanel) {
                    add { mod ->
                        QuickControlTile(
                            title = "Touch Panel",
                            subtitle = if (hp.touchPanelEnabled) "Enabled" else "Locked Off",
                            icon = MurmurIcons.TouchPanel,
                            active = hp.touchPanelEnabled,
                            accent = c.accentAnc,
                            onClick = { onTouchPanel(!hp.touchPanelEnabled) },
                            modifier = mod
                        )
                    }
                }
                if (caps.supportsMultipoint) {
                    add { mod ->
                        QuickControlTile(
                            title = "Multipoint",
                            subtitle = if (hp.multipointEnabled) "2 Devices" else "Single Device",
                            icon = MurmurIcons.Laptop,
                            active = hp.multipointEnabled,
                            accent = c.accentAnc,
                            onClick = { onMultipoint(!hp.multipointEnabled) },
                            modifier = mod
                        )
                    }
                }
            }

            if (quickTileSpecs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionEyebrow(text = "Quick Controls")

                    quickTileSpecs.chunked(2).forEach { rowTiles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowTiles.forEach { renderTile ->
                                renderTile(Modifier.weight(1f))
                            }
                            if (rowTiles.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Multipoint Devices Section
            if (caps.supportsPairedDevices) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow(
                    text = "Multipoint",
                    trailing = {
                        if (state.connectionStatus != ConnectionStatus.OFFLINE) {
                            val pairing = state.headphone.pairingMode
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (pairing) c.accentAnc.copy(alpha = 0.2f) else c.surfaceCard)
                                    .border(
                                        0.75.dp,
                                        if (pairing) c.accentAnc.copy(alpha = 0.6f) else c.hairline,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onTogglePairingMode(!pairing) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    if (pairing) "Pairing..." else "+ Pair",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (pairing) c.accentAnc else c.textSecondary
                                )
                            }
                        }
                    }
                )

                MurmurCard {
                    val devices = state.headphone.pairedDevices
                    if (state.connectionStatus == ConnectionStatus.OFFLINE || devices.isEmpty()) {
                        Text(
                            "Connect your headphones to manage Multipoint devices.",
                            modifier = Modifier.padding(18.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textTertiary
                        )
                    } else {
                        devices.forEachIndexed { idx, dev ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 64.dp, end = 16.dp),
                                    thickness = 0.75.dp,
                                    color = c.hairline
                                )
                            }
                            val isComputer = ((dev.classOfDevice ushr 8) and 0x1F) == 0x01
                            val isLocked = state.lockedPlaybackAddress.equals(dev.address, ignoreCase = true)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedDevice = dev }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            if (dev.isPlaying) c.accentAnc.copy(alpha = 0.18f)
                                            else c.surfaceElevated
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (isComputer) MurmurIcons.Laptop else MurmurIcons.Phone,
                                        contentDescription = null,
                                        tint = if (dev.isPlaying) c.accentAnc else c.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            dev.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = c.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (dev.isPlaying) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(c.accentAnc.copy(alpha = 0.16f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    "PLAYING",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.accentAnc
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        buildString {
                                            append(if (dev.isConnected) "Connected" else "Standby")
                                            if (isLocked) append(" · Locked")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isLocked) c.accentAmbient else c.textTertiary
                                    )
                                }

                                if (isLocked) {
                                    Icon(
                                        MurmurIcons.Lock,
                                        contentDescription = "Locked",
                                        tint = c.accentAmbient,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }

                                val trailingLabel = when {
                                    dev.isConnected && !dev.isPlaying -> "Switch"
                                    !dev.isConnected -> "Connect"
                                    else -> "Options"
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(c.surfaceElevated)
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        trailingLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (dev.isConnected && !dev.isPlaying) c.textPrimary else c.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }

            // Clearance for floating bottom pill navigation dock
            Spacer(Modifier.height(96.dp))
        }
    }

    if (showBatterySheet) {
        ModalBottomSheet(
            onDismissRequest = { showBatterySheet = false },
            containerColor = c.surfaceCard,
            contentColor = c.textPrimary
        ) {
            BatteryCalibrationSheet(
                state = state,
                onSelectAge = onSelectAge,
                onToggleCalibration = onToggleCalibration
            )
        }
    }

    if (showSpeakTuneSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSpeakTuneSheet = false },
            containerColor = c.surfaceCard,
            contentColor = c.textPrimary
        ) {
            SpeakToChatTuneSheet(
                sensitivity = state.headphone.speakToChatSensitivity,
                timeout = state.headphone.speakToChatTimeout,
                onUpdate = onSpeakToChatConfig
            )
        }
    }

    if (showDevicePickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDevicePickerSheet = false },
            containerColor = c.surfaceCard,
            contentColor = c.textPrimary
        ) {
            SonyDevicePickerSheet(
                state = state,
                onSelectDevice = { addr ->
                    showDevicePickerSheet = false
                    onSelectDevice(addr)
                },
                onReconnect = {
                    showDevicePickerSheet = false
                    onReconnect()
                }
            )
        }
    }

    selectedDevice?.let { dev ->
        val isLocked = state.lockedPlaybackAddress.equals(dev.address, ignoreCase = true)
        ModalBottomSheet(
            onDismissRequest = { selectedDevice = null },
            containerColor = c.surfaceCard,
            contentColor = c.textPrimary
        ) {
            MultipointDeviceSheet(
                device = dev,
                isLocked = isLocked,
                onSwitchAudio = {
                    onSwitchAudio(dev.address)
                    selectedDevice = null
                },
                onToggleLock = {
                    onToggleLockSource(dev.address)
                    selectedDevice = null
                },
                onConnect = {
                    onDeviceAction(Wh1000Xm5Codec.DeviceAction.CONNECT, dev.address)
                    selectedDevice = null
                },
                onDisconnect = {
                    onDeviceAction(Wh1000Xm5Codec.DeviceAction.DISCONNECT, dev.address)
                    selectedDevice = null
                }
            )
        }
    }
}

@Composable
private fun ControlHeader(
    state: MurmurUiState,
    modeAccent: Color,
    onReconnect: () -> Unit,
    onOpenDevicePicker: () -> Unit
) {
    val c = LocalMurmurColors.current
    val hp = state.headphone
    val canPickDevice = state.bondedSonyDevices.isNotEmpty()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .then(if (canPickDevice) Modifier.clickable(onClick = onOpenDevicePicker) else Modifier)
                .padding(vertical = 2.dp, horizontal = 2.dp)
        ) {
            Text(
                if (state.bondedSonyDevices.size > 1) "MURMUR · SWITCH DEVICE" else "MURMUR",
                style = MaterialTheme.typography.labelMedium,
                color = c.textTertiary
            )
            Text(
                hp.modelName,
                style = MaterialTheme.typography.headlineSmall,
                color = c.textPrimary
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (state.connectionStatus) {
                ConnectionStatus.CONNECTED, ConnectionStatus.CONNECTING -> {
                    val label = if (state.connectionStatus == ConnectionStatus.CONNECTING) "Connecting" else "Live · ${hp.codec.label}"
                    StatusPill(
                        text = label,
                        dotColor = modeAccent,
                        onClick = if (canPickDevice) onOpenDevicePicker else null
                    )
                }
                ConnectionStatus.SIMULATED -> {
                    StatusPill(
                        text = "Virtual Test",
                        dotColor = c.accentAmbient,
                        onClick = if (canPickDevice) onOpenDevicePicker else null
                    )
                }
                ConnectionStatus.OFFLINE -> {
                    StatusPill(
                        text = "Disconnected",
                        dotColor = c.textTertiary,
                        hollowDot = true,
                        onClick = if (state.bondedSonyDevices.size > 1) onOpenDevicePicker else onReconnect
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    dotColor: Color,
    hollowDot: Boolean = false,
    onClick: (() -> Unit)?
) {
    val c = LocalMurmurColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(c.surfaceCard)
            .border(0.75.dp, c.hairline, RoundedCornerShape(50))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (hollowDot) {
            Box(modifier = Modifier.size(6.dp).border(1.25.dp, dotColor, CircleShape))
        } else {
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(dotColor))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
    }
}

@Composable
private fun BluetoothPermissionCard(onRequest: () -> Unit) {
    val c = LocalMurmurColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = c.accentAmbient.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, c.accentAmbient.copy(alpha = 0.42f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    "Nearby Devices Access Needed",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c.textPrimary
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "Allow Bluetooth access so Murmur can connect directly to your Sony headphones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.accentAmbient)
                    .clickable(onClick = onRequest)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    "Allow",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (c.isDark) Color(0xFF281203) else Color.White
                )
            }
        }
    }
}

@Composable
private fun DisconnectedStatusCard(
    connectionHint: String?,
    pendingLabels: List<String>,
    onReconnect: () -> Unit,
    onDiscardPending: () -> Unit
) {
    val c = LocalMurmurColors.current
    val hasPending = pendingLabels.isNotEmpty()
    val cardColor = if (hasPending) c.accentAmbient.copy(alpha = 0.11f) else c.surfaceCard
    val borderColor = if (hasPending) c.accentAmbient.copy(alpha = 0.38f) else c.hairline

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        "Headphones Disconnected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = c.textPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        connectionHint ?: "Changes you make now will sync next time you wear your headphones",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.accentAnc)
                        .clickable(onClick = onReconnect)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        "Reconnect",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (c.isDark) Color(0xFF04221F) else Color.White
                    )
                }
            }

            if (hasPending) {
                HorizontalDivider(thickness = 0.75.dp, color = c.hairline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        val noun = if (pendingLabels.size == 1) "change" else "changes"
                        Text(
                            "${pendingLabels.size} $noun queued for next connection",
                            style = MaterialTheme.typography.labelLarge,
                            color = c.accentAmbient
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            pendingLabels.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surfaceElevated)
                            .border(0.75.dp, c.hairline, RoundedCornerShape(10.dp))
                            .clickable(onClick = onDiscardPending)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "Discard",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OfflineQueueStrip(
    pendingLabels: List<String>,
    onDiscardPending: () -> Unit
) {
    val c = LocalMurmurColors.current
    val hasPending = pendingLabels.isNotEmpty()
    val bg = if (hasPending) c.accentAmbient.copy(alpha = 0.11f) else c.surfaceCard
    val border = if (hasPending) c.accentAmbient.copy(alpha = 0.35f) else c.hairline

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(0.75.dp, border)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = if (hasPending) 10.dp else 0.dp)) {
                Text(
                    if (hasPending) {
                        val noun = if (pendingLabels.size == 1) "change" else "changes"
                        "Disconnected · ${pendingLabels.size} $noun queued"
                    } else {
                        "Headphones Disconnected"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (hasPending) c.accentAmbient else c.textPrimary
                )
                Text(
                    if (hasPending) pendingLabels.joinToString(" · ")
                    else "Changes will sync next time you wear your headphones",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
            }
            if (hasPending) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.surfaceElevated)
                        .border(0.75.dp, c.hairline, RoundedCornerShape(10.dp))
                        .clickable(onClick = onDiscardPending)
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text("Discard", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                }
            }
        }
    }
}

@Composable
internal fun FallbackModeWarningBanner(
    notice: FallbackNotice,
    onRetry: (() -> Unit)? = null
) {
    val c = LocalMurmurColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = c.accentAmbient.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, c.accentAmbient.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    notice.title.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.accentAmbient,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                if (onRetry != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.accentAmbient)
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "Retry",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (c.isDark) Color(0xFF281203) else Color.White
                        )
                    }
                }
            }
            Text(
                notice.reason,
                style = MaterialTheme.typography.bodySmall,
                color = c.textPrimary
            )
        }
    }
}

@Composable
internal fun VirtualTestBanner(onExit: () -> Unit) {
    val c = LocalMurmurColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = c.accentAmbient.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, c.accentAmbient.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    "VIRTUAL TEST DEVICE · NOT REAL HARDWARE",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.accentAmbient
                )
                Text(
                    "Developer mock responses active — your headphones are not connected",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.accentAmbient)
                    .clickable(onClick = onExit)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    "Exit",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (c.isDark) Color(0xFF281203) else Color.White
                )
            }
        }
    }
}

@Composable
private fun HeadphoneHeroShowcase(
    state: MurmurUiState,
    modeAccent: Color,
    isOffline: Boolean,
    isDarkTheme: Boolean,
    onBatteryClick: () -> Unit
) {
    val c = LocalMurmurColors.current
    val hp = state.headphone
    val proj = state.batteryProjection
    val pct = hp.battery.effectiveLevel

    val lastSeenSuffix = remember(state.connectionStatus, state.lastSeenMs) {
        if (!isOffline || state.lastSeenMs == null) null
        else {
            val mins = ((System.currentTimeMillis() - state.lastSeenMs) / 60_000L).coerceAtLeast(0)
            when {
                mins < 1 -> "Cached just now"
                mins < 60 -> "Cached ${mins}m ago"
                else -> "Cached ${mins / 60}h ago"
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        HeadphoneStage3D(
            finish = state.activeFinish,
            formFactor = hp.formFactor,
            modeAccent = modeAccent,
            isOffline = isOffline,
            isDarkTheme = isDarkTheme,
            modifier = Modifier
                .fillMaxWidth()
                .height(228.dp)
        )

        // Frameless integrated battery & endurance strip directly beneath the hardware
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onBatteryClick)
                .padding(horizontal = 4.dp, vertical = 8.dp)
                .alpha(if (isOffline) 0.58f else 1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (pct != null) "$pct%" else "—",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = c.textPrimary
                        )
                        if (hp.battery.isCharging && !isOffline) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(c.accentAnc.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    MurmurIcons.Bolt,
                                    contentDescription = "Charging",
                                    tint = c.accentAnc,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        if (hp.battery.isDualBattery) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                hp.battery.left?.let { u ->
                                    BatteryUnitPill(label = "L ${u.level}%", charging = u.isCharging, accent = modeAccent)
                                }
                                hp.battery.right?.let { u ->
                                    BatteryUnitPill(label = "R ${u.level}%", charging = u.isCharging, accent = modeAccent)
                                }
                                hp.battery.caseBattery?.let { u ->
                                    BatteryUnitPill(label = "Case ${u.level}%", charging = u.isCharging, accent = c.accentAmbient)
                                }
                            }
                        }
                    }

                    val enduranceLine = when {
                        isOffline -> "Disconnected · Last known battery"
                        hp.battery.isCharging -> "Charging · Estimates resume once unplugged"
                        proj.remainingMinutes != null -> {
                            val h = proj.remainingMinutes / 60
                            val m = proj.remainingMinutes % 60
                            val emptyStr = proj.estimatedEmptyAtMs?.let {
                                SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(it))
                            } ?: ""
                            "~${h}h ${m}m left · Empty ~$emptyStr"
                        }
                        else -> "Waiting for headphone battery telemetry"
                    }
                    Text(
                        enduranceLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    val calBadge = when {
                        isOffline -> "Last known"
                        state.fastCalibrationActive -> "Calibrating ${(proj.calibrationProgress * 100).toInt()}%"
                        proj.isCalibrated -> "${String.format(Locale.US, "%.1f", proj.drainRatePerHour)}%/hr"
                        else -> "Baseline · Tap"
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.surfaceCard)
                            .border(0.75.dp, c.hairline, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(calBadge, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                    }
                    if (lastSeenSuffix != null) {
                        Spacer(Modifier.height(3.dp))
                        Text(lastSeenSuffix, style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
                    }
                }
            }

            val fillFrac = ((pct ?: 0).coerceIn(0, 100)) / 100f
            val barColor = when {
                isOffline -> c.textTertiary
                pct != null && pct <= 15 && !hp.battery.isCharging -> c.danger
                else -> modeAccent
            }
            Canvas(modifier = Modifier.fillMaxWidth().height(5.dp)) {
                drawRoundRect(
                    color = c.surfaceRecessed,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                if (pct != null && fillFrac > 0f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            listOf(barColor.copy(alpha = 0.72f), barColor)
                        ),
                        topLeft = Offset.Zero,
                        size = Size((size.width * fillFrac).coerceAtLeast(6.dp.toPx()), size.height),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }
            }
        }
    }
}

@Composable
private fun BatteryCalibrationSheet(
    state: MurmurUiState,
    onSelectAge: (HeadphoneAge) -> Unit,
    onToggleCalibration: (Boolean) -> Unit
) {
    val c = LocalMurmurColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Battery & Calibration", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        Text("HEADPHONE AGE BASELINE", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)

        val baseline = state.headphone.deviceProfile.batteryBaseline
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HeadphoneAge.entries.forEach { age ->
                val selected = state.headphoneAge == age
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectAge(age) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) c.accentAnc.copy(alpha = 0.14f) else c.surfaceRecessed,
                    border = BorderStroke(0.75.dp, if (selected) c.accentAnc.copy(alpha = 0.55f) else c.hairline)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                age.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) c.accentAnc else c.textPrimary
                            )
                            Text(age.subtitleFor(baseline), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                        if (selected) {
                            Icon(MurmurIcons.Check, contentDescription = null, tint = c.accentAnc, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = c.hairline)

        Text("DISCHARGE HISTORY", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
        BatteryHistorySparkline(samples = state.batteryHistory)

        HorizontalDivider(color = c.hairline)

        Text("OPT-IN FAST CALIBRATION (3–4 HOURS)", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
        Text(
            "Keeps a quiet background Bluetooth link for one listening session (~3–4 hours) to observe real discharge steps. Android displays a status-bar notification while active, and Murmur stops it automatically once calibrated.",
            style = MaterialTheme.typography.bodySmall,
            color = c.textSecondary
        )

        LinearProgressIndicator(
            progress = { state.batteryProjection.calibrationProgress },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = c.accentAnc,
            trackColor = c.surfaceRecessed
        )
        Text(
            "${state.batteryProjection.validTransitions} of 3 discharge steps observed",
            style = MaterialTheme.typography.labelSmall,
            color = c.textTertiary
        )

        Button(
            onClick = { onToggleCalibration(!state.fastCalibrationActive) },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.fastCalibrationActive) c.danger else c.accentAnc,
                contentColor = if (state.fastCalibrationActive) Color.White else if (c.isDark) Color(0xFF04211E) else Color.White
            )
        ) {
            Text(
                if (state.fastCalibrationActive) "Stop Fast Calibration" else "Start Fast Calibration (~3–4h)",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun SpeakToChatTuneSheet(
    sensitivity: SpeakToChatSensitivity,
    timeout: SpeakToChatTimeout,
    onUpdate: (SpeakToChatSensitivity, SpeakToChatTimeout) -> Unit
) {
    val c = LocalMurmurColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Speak-to-Chat Tuning", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)

        Text("VOICE SENSITIVITY", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SpeakToChatSensitivity.entries.forEach { s ->
                val selected = sensitivity == s
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) c.accentAnc.copy(alpha = 0.16f) else c.surfaceRecessed)
                        .border(0.75.dp, if (selected) c.accentAnc.copy(alpha = 0.55f) else c.hairline, RoundedCornerShape(14.dp))
                        .clickable { onUpdate(s, timeout) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        s.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) c.accentAnc else c.textSecondary
                    )
                }
            }
        }

        Text("AUTO-CLOSE DELAY", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SpeakToChatTimeout.entries.forEach { t ->
                val selected = timeout == t
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onUpdate(sensitivity, t) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) c.accentAnc.copy(alpha = 0.14f) else c.surfaceRecessed,
                    border = BorderStroke(0.75.dp, if (selected) c.accentAnc.copy(alpha = 0.55f) else c.hairline)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            t.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) c.accentAnc else c.textPrimary
                        )
                        if (selected) {
                            Icon(MurmurIcons.Check, contentDescription = null, tint = c.accentAnc, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryHistorySparkline(samples: List<BatterySample>) {
    val c = LocalMurmurColors.current
    val recent = remember(samples) { samples.sortedBy { it.timestampMs }.takeLast(48) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = c.surfaceRecessed,
        border = BorderStroke(0.75.dp, c.hairline)
    ) {
        if (recent.size < 2) {
            Text(
                "Discharge curve will appear as battery readings accumulate.",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                style = MaterialTheme.typography.bodySmall,
                color = c.textTertiary
            )
        } else {
            val minLvl = recent.minOf { it.level }
            val maxLvl = recent.maxOf { it.level }
            val spanHours = ((recent.last().timestampMs - recent.first().timestampMs) / 3_600_000f).coerceAtLeast(0.1f)
            val spanLabel = if (spanHours < 1f) "${(spanHours * 60).toInt().coerceAtLeast(1)}m span"
            else "${String.format(Locale.US, "%.1f", spanHours)}h span"

            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${recent.first().level}% -> ${recent.last().level}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = c.textSecondary
                    )
                    Text(
                        "${recent.size} readings · $spanLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary
                    )
                }

                Canvas(modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    val range = (maxLvl - minLvl).coerceAtLeast(6).toFloat()
                    val yBase = (minLvl - 2).coerceAtLeast(0).toFloat()
                    val t0 = recent.first().timestampMs.toFloat()
                    val tSpan = (recent.last().timestampMs - recent.first().timestampMs).coerceAtLeast(1L).toFloat()

                    val pts = recent.map { s ->
                        val x = ((s.timestampMs - t0) / tSpan) * size.width
                        val normY = ((s.level - yBase) / (range + 4f)).coerceIn(0f, 1f)
                        Offset(x, size.height * (1f - normY))
                    }

                    val linePath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) {
                            val prev = pts[i - 1]
                            val curr = pts[i]
                            val cx = (prev.x + curr.x) * 0.5f
                            cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
                        }
                    }

                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(pts.last().x, size.height)
                        lineTo(pts.first().x, size.height)
                        close()
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            listOf(c.accentAnc.copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = c.accentAnc,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                    val end = pts.last()
                    drawCircle(color = c.accentAnc.copy(alpha = 0.30f), radius = 6.dp.toPx(), center = end)
                    drawCircle(color = c.accentAnc, radius = 3.dp.toPx(), center = end)
                }
            }
        }
    }
}

@Composable
private fun MultipointDeviceSheet(
    device: PairedDevice,
    isLocked: Boolean,
    onSwitchAudio: () -> Unit,
    onToggleLock: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val c = LocalMurmurColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(device.name, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        Text(
            buildString {
                append(if (device.isPlaying) "Currently playing audio" else if (device.isConnected) "Connected" else "Standby")
                if (isLocked) append(" · Primary source locked")
            },
            style = MaterialTheme.typography.bodySmall,
            color = c.textSecondary
        )
        Spacer(Modifier.height(4.dp))

        if (device.isConnected) {
            if (!device.isPlaying) {
                Button(
                    onClick = onSwitchAudio,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.accentAnc,
                        contentColor = if (c.isDark) Color(0xFF04211E) else Color.White
                    )
                ) {
                    Text("Switch Audio Here")
                }
            }

            Button(
                onClick = onToggleLock,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isLocked) c.accentAmbient.copy(alpha = 0.20f) else c.surfaceElevated,
                    contentColor = if (isLocked) c.accentAmbient else c.textPrimary
                )
            ) {
                Text(if (isLocked) "Unlock Primary Source" else "Lock as Primary Source")
            }

            Button(
                onClick = onDisconnect,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.danger.copy(alpha = 0.14f),
                    contentColor = c.danger
                )
            ) {
                Text("Disconnect Device")
            }
        } else {
            Button(
                onClick = onConnect,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = c.accentAnc,
                    contentColor = if (c.isDark) Color(0xFF04211E) else Color.White
                )
            ) {
                Text("Connect Device")
            }
        }
    }
}

@Composable
private fun BatteryUnitPill(
    label: String,
    charging: Boolean,
    accent: Color
) {
    val c = LocalMurmurColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(c.surfaceCard)
            .border(0.75.dp, if (charging) accent.copy(alpha = 0.55f) else c.hairline, RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (charging) {
            Icon(
                MurmurIcons.Bolt,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(10.dp)
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (charging) accent else c.textSecondary
        )
    }
}

@Composable
private fun SonyDevicePickerSheet(
    state: MurmurUiState,
    onSelectDevice: (String) -> Unit,
    onReconnect: () -> Unit
) {
    val c = LocalMurmurColors.current
    val currentAddr = state.headphone.bluetoothAddress
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Bluetooth Audio Devices", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        Text(
            "Select a paired audio device to connect.",
            style = MaterialTheme.typography.bodySmall,
            color = c.textSecondary
        )
        Spacer(Modifier.height(4.dp))

        if (state.bondedSonyDevices.isEmpty()) {
            Text(
                "No paired Bluetooth audio devices found in Android Bluetooth settings.",
                style = MaterialTheme.typography.bodySmall,
                color = c.textTertiary
            )
        } else {
            state.bondedSonyDevices.forEach { dev ->
                val isCurrent = dev.address.equals(currentAddr, ignoreCase = true) &&
                    state.connectionStatus == ConnectionStatus.CONNECTED
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectDevice(dev.address) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isCurrent) c.accentAnc.copy(alpha = 0.14f) else c.surfaceRecessed,
                    border = BorderStroke(0.75.dp, if (isCurrent) c.accentAnc.copy(alpha = 0.55f) else c.hairline)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                dev.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isCurrent) c.accentAnc else c.textPrimary
                            )
                            val meta = buildString {
                                append(if (dev.isAudioConnected) "Audio active" else "Paired")
                                append(" · ")
                                append(dev.detectedProtocol.label)
                                append(" · ")
                                append(dev.address)
                            }
                            Text(meta, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                        if (isCurrent) {
                            Icon(
                                MurmurIcons.Check,
                                contentDescription = "Connected",
                                tint = c.accentAnc,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onReconnect,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = c.surfaceElevated,
                contentColor = c.textPrimary
            )
        ) {
            Text("Auto-Connect Active Audio Device")
        }
    }
}
