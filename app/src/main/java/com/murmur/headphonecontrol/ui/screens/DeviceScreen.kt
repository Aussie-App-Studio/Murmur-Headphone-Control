package com.murmur.headphonecontrol.ui.screens

import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.murmur.headphonecontrol.data.AppThemeMode
import com.murmur.headphonecontrol.data.ConnectionStatus
import com.murmur.headphonecontrol.data.MurmurPreferences
import com.murmur.headphonecontrol.data.MurmurUiState
import com.murmur.headphonecontrol.protocol.AssignablePreset
import com.murmur.headphonecontrol.protocol.AutoPowerOff
import com.murmur.headphonecontrol.protocol.HeadphoneFinishOverride
import com.murmur.headphonecontrol.protocol.NcAmbButtonCycle
import com.murmur.headphonecontrol.protocol.QuickAccessService
import com.murmur.headphonecontrol.protocol.SimulatedSonyProfile
import com.murmur.headphonecontrol.protocol.VoiceAssistant
import com.murmur.headphonecontrol.ui.components.InsetDivider
import com.murmur.headphonecontrol.ui.components.MurmurCard
import com.murmur.headphonecontrol.ui.components.MurmurIcons
import com.murmur.headphonecontrol.ui.components.SectionEyebrow
import com.murmur.headphonecontrol.ui.components.SelectionBottomSheet
import com.murmur.headphonecontrol.ui.components.SettingsNavRow
import com.murmur.headphonecontrol.ui.components.SettingsSwitchRow
import com.murmur.headphonecontrol.ui.theme.LocalMurmurColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen(
    state: MurmurUiState,
    prefs: MurmurPreferences,
    scrollState: ScrollState,
    onDiscardPending: () -> Unit,
    onExitVirtualDevice: () -> Unit,
    onButtonCycle: (NcAmbButtonCycle) -> Unit,
    onAssignableSettings: (List<AssignablePreset>) -> Unit,
    onVoiceAssistant: (VoiceAssistant) -> Unit,
    onQuickAccess: (QuickAccessService, QuickAccessService) -> Unit,
    onAutoPowerOff: (AutoPowerOff) -> Unit,
    onVoiceGuidance: (Boolean) -> Unit,
    onMultipoint: (Boolean) -> Unit,
    onSaveVault: () -> Unit,
    onRestoreVault: () -> Unit,
    onAutoEnforceVault: (Boolean) -> Unit,
    onThemeMode: (AppThemeMode) -> Unit,
    onFinishOverride: (HeadphoneFinishOverride) -> Unit,
    onSimulatedMode: (Boolean) -> Unit,
    onSelectSimProfile: (SimulatedSonyProfile) -> Unit,
    onUnlockDeveloperTools: () -> Unit,
    onSimDropBattery: () -> Unit,
    onSimToggleCharging: () -> Unit,
    onSimExternalReset: () -> Unit,
    onPowerOffHeadphones: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var showCycleSheet by remember { mutableStateOf(false) }
    var showAssignableSheet by remember { mutableStateOf(false) }
    var showAssistantSheet by remember { mutableStateOf(false) }
    var showQuickAccessSheet by remember { mutableStateOf(false) }
    var showApoSheet by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var showFinishSheet by remember { mutableStateOf(false) }
    var showBackupFileSheet by remember { mutableStateOf(false) }
    var showLicences by remember { mutableStateOf(false) }
    var showPowerOffConfirm by remember { mutableStateOf(false) }
    var devTapCount by remember { mutableIntStateOf(0) }
    val caps = state.headphone.capabilities

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val snap = state.vaultSnapshot ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(prefs.encodeVaultJson(snap).toByteArray())
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            val parsed = raw?.let { prefs.decodeVaultJson(it) }
            if (parsed != null) {
                scope.launch { prefs.saveVaultSnapshot(parsed) }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.canvas)
            .verticalScroll(scrollState)
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Header
        Column {
            Text("DEVICE", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
            Text(state.headphone.modelName, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
        }

        if (state.connectionStatus == ConnectionStatus.OFFLINE) {
            OfflineQueueStrip(
                pendingLabels = state.pendingChanges?.pendingLabels.orEmpty(),
                onDiscardPending = onDiscardPending
            )
        } else if (state.connectionStatus == ConnectionStatus.SIMULATED) {
            VirtualTestBanner(onExit = onExitVirtualDevice)
        }

        state.fallbackNotice?.let { notice ->
            com.murmur.headphonecontrol.ui.screens.FallbackModeWarningBanner(notice = notice)
        }

        // 1. Buttons & Assistant Group
        val hasAssignable = caps.supportsAssignableSettings && state.headphone.assignableSettings.isNotEmpty()
        val hasButtonsGroup = caps.supportsNcAmbButtonCycle || hasAssignable || caps.supportsVoiceAssistant || caps.supportsQuickAccess
        if (hasButtonsGroup) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow(text = "Buttons & Assistant")
                MurmurCard {
                    var needsDivider = false
                    if (caps.supportsNcAmbButtonCycle) {
                        SettingsNavRow(
                            title = "NC / AMB Button Cycle",
                            value = state.headphone.ncAmbButtonCycle.label,
                            icon = MurmurIcons.AncShield,
                            onClick = { showCycleSheet = true }
                        )
                        needsDivider = true
                    }
                    if (hasAssignable) {
                        if (needsDivider) InsetDivider()
                        val summary = state.headphone.assignableSettings.joinToString(" · ") {
                            "${it.sideLabel}: ${it.preset.label}"
                        }
                        SettingsNavRow(
                            title = "Touch / Button Controls",
                            value = summary,
                            icon = MurmurIcons.TouchPanel,
                            onClick = { showAssignableSheet = true }
                        )
                        needsDivider = true
                    }
                    if (caps.supportsVoiceAssistant) {
                        if (needsDivider) InsetDivider()
                        SettingsNavRow(
                            title = "Voice Assistant",
                            value = state.headphone.voiceAssistant.label,
                            icon = MurmurIcons.SpeakToChat,
                            onClick = { showAssistantSheet = true }
                        )
                        needsDivider = true
                    }
                    if (caps.supportsQuickAccess) {
                        if (needsDivider) InsetDivider()
                        SettingsNavRow(
                            title = "Quick Access Taps",
                            value = "2× ${state.headphone.quickAccessDoubleTap.label}",
                            icon = MurmurIcons.TouchPanel,
                            onClick = { showQuickAccessSheet = true }
                        )
                    }
                }
            }
        }

        // 2. Power & Connectivity Group
        val hasPowerGroup = caps.supportsAutoPowerOff || caps.supportsMultipoint || caps.supportsVoiceGuidance || caps.supportsPowerOff
        if (hasPowerGroup) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow(text = "Power & Connectivity")
                MurmurCard {
                    var needsDivider = false
                    if (caps.supportsAutoPowerOff) {
                        SettingsNavRow(
                            title = "Automatic Power-Off",
                            value = state.headphone.autoPowerOff.label,
                            subtitle = if (state.headphone.autoPowerOff == AutoPowerOff.WHEN_REMOVED && !state.headphone.wearingDetection && caps.supportsWearingDetection) {
                                "Wearing Detection is off — won't auto-detect removal"
                            } else null,
                            icon = MurmurIcons.Power,
                            tint = if (state.headphone.autoPowerOff == AutoPowerOff.WHEN_REMOVED && !state.headphone.wearingDetection && caps.supportsWearingDetection) c.accentAmbient else null,
                            onClick = { showApoSheet = true }
                        )
                        needsDivider = true
                    }
                    if (caps.supportsMultipoint) {
                        if (needsDivider) InsetDivider()
                        SettingsSwitchRow(
                            title = "Multipoint (2 Devices)",
                            subtitle = "Stay connected to phone & computer at once",
                            icon = MurmurIcons.Laptop,
                            checked = state.headphone.multipointEnabled,
                            onCheckedChange = onMultipoint
                        )
                        needsDivider = true
                    }
                    if (caps.supportsVoiceGuidance) {
                        if (needsDivider) InsetDivider()
                        SettingsSwitchRow(
                            title = "Voice Guidance",
                            subtitle = "Spoken headphone status prompts",
                            icon = MurmurIcons.AmbientWaves,
                            checked = state.headphone.voiceGuidanceEnabled,
                            onCheckedChange = onVoiceGuidance
                        )
                        needsDivider = true
                    }
                    if (caps.supportsPowerOff) {
                        if (needsDivider) InsetDivider()
                        SettingsNavRow(
                            title = "Power Off Headphones",
                            value = "",
                            icon = MurmurIcons.Power,
                            destructive = true,
                            onClick = { showPowerOffConfirm = true }
                        )
                    }
                }
            }
        }

        // 3. Settings Vault Group
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionEyebrow(text = "Settings Vault")
            MurmurCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val snapTime = state.vaultSnapshot?.savedAtMs?.let {
                        "Saved " + SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(it))
                    } ?: "Save & restore your setup in one tap if it ever resets"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Settings Backup", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text(snapTime, style = MaterialTheme.typography.bodySmall, color = c.textTertiary)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surfaceElevated)
                                .border(0.75.dp, c.hairline, RoundedCornerShape(10.dp))
                                .clickable { showBackupFileSheet = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Backup File…", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.accentAnc)
                                .clickable(onClick = onSaveVault)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (state.vaultSnapshot == null) "Save Vault" else "Update Vault",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (c.isDark) Color(0xFF04211E) else Color.White
                            )
                        }

                        val canRestore = state.vaultSnapshot != null
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.surfaceElevated)
                                .border(0.75.dp, c.hairline, RoundedCornerShape(14.dp))
                                .then(if (canRestore) Modifier.clickable(onClick = onRestoreVault) else Modifier)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Restore",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canRestore) c.textPrimary else c.textTertiary
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.75.dp, color = c.hairline)
                SettingsSwitchRow(
                    title = "Auto-Enforce on Connect",
                    subtitle = "Automatically re-apply Vault if settings drift",
                    icon = MurmurIcons.ShieldCheck,
                    checked = state.autoEnforceVault,
                    onCheckedChange = onAutoEnforceVault
                )
            }
        }

        // 4. App & Hardware Group
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionEyebrow(text = "App & Hardware")
            MurmurCard {
                SettingsNavRow(
                    title = "Appearance",
                    value = state.themeMode.label,
                    icon = MurmurIcons.Sparkles,
                    onClick = { showThemeSheet = true }
                )
                InsetDivider()
                SettingsNavRow(
                    title = "Headphone Finish",
                    value = if (state.finishOverride == HeadphoneFinishOverride.AUTO) {
                        "Auto (${state.headphone.detectedFinish.label})"
                    } else {
                        state.finishOverride.label
                    },
                    icon = MurmurIcons.Headphones,
                    onClick = { showFinishSheet = true }
                )
                if (state.developerToolsUnlocked || state.simulatedMode) {
                    InsetDivider()
                    SettingsSwitchRow(
                        title = "Virtual Test Device (Developer)",
                        subtitle = "Offline mock hardware for testing UI — not real headphones",
                        icon = MurmurIcons.Headphones,
                        checked = state.simulatedMode,
                        onCheckedChange = onSimulatedMode,
                        accent = c.accentAmbient
                    )
                    if (state.simulatedMode) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SimulatedSonyProfile.entries.forEach { profile ->
                                    val selected = state.simulatedProfile == profile
                                    SimProfilePill(
                                        label = profile.label.removePrefix("WH-"),
                                        selected = selected,
                                        onClick = { onSelectSimProfile(profile) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SimActionPill("-5% Batt", onSimDropBattery, Modifier.weight(1f))
                                SimActionPill("Charging", onSimToggleCharging, Modifier.weight(1f))
                                SimActionPill("Reset Drift", onSimExternalReset, Modifier.weight(1f))
                            }
                        }
                    }
                }
                InsetDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Software Version (Read-Only)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textPrimary,
                        modifier = Modifier.weight(1f).padding(end = 12.dp)
                    )
                    Text(
                        buildString {
                            val fw = state.headphone.firmwareVersion.ifBlank { "—" }
                            append(fw)
                            if (state.headphone.firmwareVersion.isNotBlank()) {
                                append(" · ")
                                append(state.headphone.protocolVersion.label)
                            }
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = c.textSecondary
                    )
                }
                InsetDivider()
                SettingsNavRow(
                    title = "About & Open-Source Licences",
                    value = "MIT",
                    icon = MurmurIcons.ShieldCheck,
                    onClick = { showLicences = true }
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    if (!state.developerToolsUnlocked) {
                        val next = devTapCount + 1
                        if (next >= 5) {
                            devTapCount = 0
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onUnlockDeveloperTools()
                        } else {
                            devTapCount = next
                            if (next >= 2) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    }
                }
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "Murmur 1.0 · Strictly Offline",
                style = MaterialTheme.typography.labelSmall,
                color = c.textTertiary
            )
            if (state.developerToolsUnlocked) {
                Text(
                    "Developer tools unlocked",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.accentAmbient
                )
            }
        }

        Spacer(Modifier.height(96.dp))
    }

    if (showCycleSheet) {
        SelectionBottomSheet(
            title = "NC / AMB Physical Button",
            subtitle = "Choose which modes the earcup button cycles through.",
            options = NcAmbButtonCycle.entries.toList(),
            selected = state.headphone.ncAmbButtonCycle,
            labelOf = { it.label },
            onSelect = onButtonCycle,
            onDismiss = { showCycleSheet = false }
        )
    }

    if (showAssignableSheet && state.headphone.assignableSettings.isNotEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { showAssignableSheet = false },
            containerColor = c.surfaceCard,
            contentColor = c.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Touch / Button Controls", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                state.headphone.assignableSettings.forEachIndexed { idx, setting ->
                    Text(setting.sideLabel.uppercase(), style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
                    val options = setting.availablePresets.ifEmpty {
                        listOf(
                            AssignablePreset.AMBIENT_SOUND_CONTROL,
                            AssignablePreset.PLAYBACK_CONTROL,
                            AssignablePreset.VOLUME_CONTROL,
                            AssignablePreset.NO_FUNCTION
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEach { option ->
                            val selected = setting.preset == option
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        val next = state.headphone.assignableSettings.mapIndexed { i, item ->
                                            if (i == idx) option else item.preset
                                        }
                                        onAssignableSettings(next)
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) c.accentAnc.copy(alpha = 0.16f) else c.surfaceRecessed,
                                border = BorderStroke(0.75.dp, if (selected) c.accentAnc.copy(alpha = 0.55f) else c.hairline)
                            ) {
                                Text(
                                    option.label,
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) c.accentAnc else c.textPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAssistantSheet) {
        SelectionBottomSheet(
            title = "Voice Assistant",
            options = state.headphone.voiceAssistantOptions,
            selected = state.headphone.voiceAssistant,
            labelOf = { it.label },
            onSelect = onVoiceAssistant,
            onDismiss = { showAssistantSheet = false }
        )
    }

    if (showQuickAccessSheet) {
        val tapServices = listOf(QuickAccessService(0x00), QuickAccessService(0x01))
        ModalBottomSheet(
            onDismissRequest = { showQuickAccessSheet = false },
            containerColor = c.surfaceCard,
            contentColor = c.textPrimary
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Quick Access Taps", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text("DOUBLE TAP", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    tapServices.forEach { svc ->
                        val selected = state.headphone.quickAccessDoubleTap.wireByte == svc.wireByte
                        Surface(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable {
                                onQuickAccess(svc, state.headphone.quickAccessTripleTap)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) c.accentAnc.copy(alpha = 0.16f) else c.surfaceRecessed,
                            border = BorderStroke(0.75.dp, if (selected) c.accentAnc.copy(alpha = 0.55f) else c.hairline)
                        ) {
                            Text(
                                svc.label,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) c.accentAnc else c.textPrimary
                            )
                        }
                    }
                }
                Text("TRIPLE TAP", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    tapServices.forEach { svc ->
                        val selected = state.headphone.quickAccessTripleTap.wireByte == svc.wireByte
                        Surface(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable {
                                onQuickAccess(state.headphone.quickAccessDoubleTap, svc)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) c.accentAnc.copy(alpha = 0.16f) else c.surfaceRecessed,
                            border = BorderStroke(0.75.dp, if (selected) c.accentAnc.copy(alpha = 0.55f) else c.hairline)
                        ) {
                            Text(
                                svc.label,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) c.accentAnc else c.textPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    if (showApoSheet) {
        SelectionBottomSheet(
            title = "Automatic Power-Off",
            options = listOf(AutoPowerOff.WHEN_REMOVED, AutoPowerOff.NEVER),
            selected = state.headphone.autoPowerOff,
            labelOf = { it.label },
            descriptionOf = {
                if (it == AutoPowerOff.WHEN_REMOVED) "Turns off automatically ~15 min after removal"
                else "Stays powered on until you turn them off"
            },
            onSelect = onAutoPowerOff,
            onDismiss = { showApoSheet = false }
        )
    }

    if (showThemeSheet) {
        SelectionBottomSheet(
            title = "Appearance",
            options = AppThemeMode.entries.toList(),
            selected = state.themeMode,
            labelOf = { it.label },
            onSelect = onThemeMode,
            onDismiss = { showThemeSheet = false }
        )
    }

    if (showFinishSheet) {
        SelectionBottomSheet(
            title = "Headphone Finish",
            options = HeadphoneFinishOverride.entries.toList(),
            selected = state.finishOverride,
            labelOf = { option ->
                if (option == HeadphoneFinishOverride.AUTO) {
                    "Auto (${state.headphone.detectedFinish.label})"
                } else {
                    option.label
                }
            },
            onSelect = onFinishOverride,
            onDismiss = { showFinishSheet = false }
        )
    }

    if (showBackupFileSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBackupFileSheet = false },
            containerColor = c.surfaceCard,
            contentColor = c.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Vault Backup File", style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text(
                    "Export your saved configuration to a local JSON file or restore from one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
                if (state.vaultSnapshot != null) {
                    Button(
                        onClick = {
                            showBackupFileSheet = false
                            val slug = state.headphone.modelName.lowercase().replace(" ", "-").ifBlank { "sony" }
                            exportLauncher.launch("murmur-$slug-vault.json")
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = c.accentAnc,
                            contentColor = if (c.isDark) Color(0xFF04211E) else Color.White
                        )
                    ) {
                        Text("Export Backup File")
                    }
                }
                Button(
                    onClick = {
                        showBackupFileSheet = false
                        importLauncher.launch(arrayOf("application/json"))
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.surfaceElevated,
                        contentColor = c.textPrimary
                    )
                ) {
                    Text("Import Backup File")
                }
            }
        }
    }

    if (showPowerOffConfirm) {
        AlertDialog(
            onDismissRequest = { showPowerOffConfirm = false },
            title = { Text("Power Off Headphones?") },
            text = { Text("Your ${state.headphone.modelName} will turn off and disconnect immediately.") },
            confirmButton = {
                Button(
                    onClick = {
                        showPowerOffConfirm = false
                        onPowerOffHeadphones()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = c.danger)
                ) { Text("Power Off") }
            },
            dismissButton = {
                TextButton(onClick = { showPowerOffConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showLicences) {
        AlertDialog(
            onDismissRequest = { showLicences = false },
            title = { Text("Murmur - Headphone Control") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Independent, strictly offline Android companion for Sony headphones.\n" +
                            "No INTERNET permission · No telemetry · No firmware flashing.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    HorizontalDivider()
                    Text("Sony Device Center (MIT License)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Copyright (c) 2020 Nir Harel, Mor Gal, Sem Visscher, jimzrt, guilhermealbm, and other contributors.\n\n" +
                            "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files, to deal in the Software without restriction...",
                        style = MaterialTheme.typography.bodySmall
                    )
                    HorizontalDivider()
                    Text("open1000x (MIT License)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Copyright (c) 2026 Gergő Gyulai.\n\n" +
                            "Protocol V2 Table 2 Multipoint & alert reference verified under the MIT License.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicences = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SimActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c.surfaceRecessed)
            .border(0.75.dp, c.hairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.accentAmbient)
    }
}

@Composable
private fun SimProfilePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) c.accentAnc.copy(alpha = 0.18f) else c.surfaceRecessed)
            .border(0.75.dp, if (selected) c.accentAnc.copy(alpha = 0.6f) else c.hairline, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) c.accentAnc else c.textSecondary,
            maxLines = 1
        )
    }
}
