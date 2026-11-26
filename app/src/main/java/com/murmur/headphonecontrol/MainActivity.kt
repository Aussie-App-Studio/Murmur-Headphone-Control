package com.murmur.headphonecontrol

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.murmur.headphonecontrol.data.AppThemeMode
import com.murmur.headphonecontrol.data.BatteryCalibrationService
import com.murmur.headphonecontrol.ui.components.MurmurIcons
import com.murmur.headphonecontrol.ui.screens.ControlScreen
import com.murmur.headphonecontrol.ui.screens.DeviceScreen
import com.murmur.headphonecontrol.ui.screens.SoundScreen
import com.murmur.headphonecontrol.ui.theme.LocalMurmurColors
import com.murmur.headphonecontrol.ui.theme.MurmurTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        val app = application as MurmurApplication
        val repo = app.container.repository
        repo.startAutoReconnectLoop()

        setContent {
            val state by repo.uiState.collectAsStateWithLifecycle()
            var selectedTab by rememberSaveable { mutableIntStateOf(0) }
            val controlScroll = rememberScrollState()
            val soundScroll = rememberScrollState()
            val deviceScroll = rememberScrollState()
            val snackbar = remember { SnackbarHostState() }
            val systemDark = isSystemInDarkTheme()
            val lifecycleOwner = LocalLifecycleOwner.current

            var hasBtPermission by remember { mutableStateOf(hasBluetoothConnectPermission()) }
            var askedBtPermission by rememberSaveable { mutableStateOf(false) }

            LaunchedEffect(state.themeMode, systemDark) {
                val useDarkBars = when (state.themeMode) {
                    AppThemeMode.STUDIO_DARK -> true
                    AppThemeMode.LIGHT -> false
                    AppThemeMode.MATERIAL_YOU -> systemDark
                }
                val style = if (useDarkBars) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            val btLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { granted ->
                val btOk = granted[Manifest.permission.BLUETOOTH_CONNECT] == true || hasBluetoothConnectPermission()
                hasBtPermission = btOk
                if (btOk) {
                    repo.connectPhysicalIfAvailable()
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> repo.registerBluetoothWatcher()
                        Lifecycle.Event.ON_STOP -> repo.unregisterBluetoothWatcher()
                        Lifecycle.Event.ON_RESUME -> {
                            val nowGranted = hasBluetoothConnectPermission()
                            hasBtPermission = nowGranted
                            if (nowGranted) repo.connectPhysicalIfAvailable()
                        }
                        else -> {}
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    repo.unregisterBluetoothWatcher()
                }
            }

            LaunchedEffect(Unit) {
                if (!hasBluetoothConnectPermission() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    askedBtPermission = true
                    btLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                } else {
                    repo.connectPhysicalIfAvailable()
                }
            }

            val requestBtAccess = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (askedBtPermission && !shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)) {
                        startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", packageName, null)
                            )
                        )
                    } else {
                        askedBtPermission = true
                        btLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                    }
                }
            }

            LaunchedEffect(state.errorMessage) {
                state.errorMessage?.let { msg ->
                    snackbar.showSnackbar(msg)
                    repo.clearError()
                }
            }

            MurmurTheme(themeMode = state.themeMode) {
                val c = LocalMurmurColors.current
                Box(modifier = Modifier.fillMaxSize().background(c.canvas)) {
                    Crossfade(
                        targetState = selectedTab,
                        animationSpec = tween(160),
                        label = "tabCrossfade"
                    ) { tab ->
                        when (tab) {
                            0 -> ControlScreen(
                                state = state,
                                scrollState = controlScroll,
                                hasBluetoothPermission = hasBtPermission,
                                onRequestBluetoothPermission = requestBtAccess,
                                onReconnect = { repo.connectPhysicalIfAvailable() },
                                onSelectDevice = { repo.connectToDevice(it) },
                                onDiscardPending = { repo.discardPendingChanges() },
                                onExitVirtualDevice = { repo.setSimulatedMode(false) },
                                onRestoreVault = { repo.restoreVault() },
                                onNoiseMode = { repo.setNoiseControl(it) },
                                onAmbientDrag = { lvl, drag ->
                                    repo.setNoiseControl(state.headphone.noiseControl.mode, ambientLevel = lvl, dragging = drag)
                                },
                                onFocusOnVoice = { voice ->
                                    repo.setNoiseControl(state.headphone.noiseControl.mode, focusOnVoice = voice)
                                },
                                onApplyScene = { repo.applyAmbientScene(it) },
                                onOverwriteScene = { repo.overwriteAmbientScene(it) },
                                onSwitchAudio = { repo.switchAudioSource(it) },
                                onToggleLockSource = { repo.togglePlaybackSourceLock(it) },
                                onDeviceAction = { act, mac -> repo.performDeviceAction(act, mac) },
                                onTogglePairingMode = { repo.setPairingMode(it) },
                                onSpeakToChat = { repo.setSpeakToChat(it) },
                                onSpeakToChatConfig = { s, t -> repo.setSpeakToChatConfig(s, t) },
                                onWearingDetection = { repo.setWearingDetection(it) },
                                onTouchPanel = { repo.setTouchPanelEnabled(it) },
                                onMultipoint = { repo.setMultipointEnabled(it) },
                                onSelectAge = { repo.setHeadphoneAge(it) },
                                onToggleCalibration = { enable ->
                                    if (enable) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                        ) {
                                            btLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                                        }
                                        BatteryCalibrationService.start(this@MainActivity)
                                    } else {
                                        BatteryCalibrationService.stop(this@MainActivity)
                                    }
                                }
                            )
                            1 -> SoundScreen(
                                state = state,
                                scrollState = soundScroll,
                                onDiscardPending = { repo.discardPendingChanges() },
                                onExitVirtualDevice = { repo.setSimulatedMode(false) },
                                onSelectPreset = { repo.setEqPreset(it) },
                                onSetCustomEq = { cb, bands, drag -> repo.setEqCustom(cb, bands, drag) },
                                onApplyCustomProfile = { repo.applyCustomEqProfile(it) },
                                onSaveProfile = { repo.saveCurrentEqAsProfile(it) },
                                onRenameProfile = { id, name -> repo.renameCustomEqProfile(id, name) },
                                onDeleteProfile = { repo.deleteCustomEqProfile(it) },
                                onDseeChanged = { repo.setDseeExtreme(it) },
                                onConnectionPriorityChanged = { repo.setConnectionPriority(it) }
                            )
                            2 -> DeviceScreen(
                                state = state,
                                prefs = app.container.prefs,
                                scrollState = deviceScroll,
                                onDiscardPending = { repo.discardPendingChanges() },
                                onExitVirtualDevice = { repo.setSimulatedMode(false) },
                                onButtonCycle = { repo.setNcAmbButtonCycle(it) },
                                onAssignableSettings = { repo.setAssignableSettings(it) },
                                onVoiceAssistant = { repo.setVoiceAssistant(it) },
                                onQuickAccess = { d, t -> repo.setQuickAccess(d, t) },
                                onAutoPowerOff = { repo.setAutoPowerOff(it) },
                                onVoiceGuidance = { repo.setVoiceGuidance(it) },
                                onMultipoint = { repo.setMultipointEnabled(it) },
                                onSaveVault = { repo.saveVaultSnapshot() },
                                onRestoreVault = { repo.restoreVault() },
                                onAutoEnforceVault = { repo.setAutoEnforceVault(it) },
                                onThemeMode = { repo.setThemeMode(it) },
                                onFinishOverride = { repo.setFinishOverride(it) },
                                onSimulatedMode = { repo.setSimulatedMode(it) },
                                onSelectSimProfile = { repo.setSimulatedProfile(it) },
                                onUnlockDeveloperTools = { repo.setDeveloperToolsUnlocked(true) },
                                onSimDropBattery = { repo.simDropBattery(5) },
                                onSimToggleCharging = { repo.simToggleCharging() },
                                onSimExternalReset = { repo.simExternalReset() },
                                onPowerOffHeadphones = { repo.powerOffHeadphones() }
                            )
                        }
                    }

                    SnackbarHost(
                        hostState = snackbar,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 84.dp)
                    )

                    FloatingBottomDock(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }

                // Headset confirmation prompt
                state.headphone.pendingAlert?.let { alert ->
                    AlertDialog(
                        onDismissRequest = { repo.respondToAlert(false) },
                        title = { Text("Headphone Confirmation") },
                        text = { Text(alert.message) },
                        confirmButton = {
                            Button(onClick = { repo.respondToAlert(true) }) { Text("Confirm") }
                        },
                        dismissButton = {
                            if (alert.needsAnswer) {
                                TextButton(onClick = { repo.respondToAlert(false) }) { Text("Cancel") }
                            }
                        }
                    )
                }
            }
        }
    }
    private fun hasBluetoothConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
}

@Composable
private fun FloatingBottomDock(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    val view = LocalView.current
    val tabs = listOf(
        Triple("Control", MurmurIcons.Headphones, 0),
        Triple("Sound", MurmurIcons.Equalizer, 1),
        Triple("Device", MurmurIcons.Settings, 2)
    )

    Surface(
        modifier = modifier.fillMaxWidth().height(62.dp),
        shape = RoundedCornerShape(28.dp),
        color = c.surfaceCard.copy(alpha = 0.96f),
        border = BorderStroke(0.75.dp, c.hairline),
        shadowElevation = if (c.isDark) 12.dp else 6.dp
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { (label, icon, idx) ->
                val selected = selectedTab == idx
                val pillBg by animateColorAsState(
                    targetValue = if (selected) c.accentAnc.copy(alpha = 0.16f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "dockBg"
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) c.accentAnc else c.textSecondary,
                    animationSpec = tween(200),
                    label = "dockFg"
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(pillBg)
                        .clickable {
                            if (!selected) {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                onSelectTab(idx)
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(18.dp))
                    Text(
                        text = label,
                        modifier = Modifier.padding(start = 7.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) c.textPrimary else c.textSecondary
                    )
                }
            }
        }
    }
}
