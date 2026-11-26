package com.murmur.headphonecontrol.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.murmur.headphonecontrol.data.ConnectionStatus
import com.murmur.headphonecontrol.data.CustomEqProfile
import com.murmur.headphonecontrol.data.MurmurUiState
import com.murmur.headphonecontrol.protocol.ConnectionPriority
import com.murmur.headphonecontrol.protocol.EqualizerPreset
import com.murmur.headphonecontrol.ui.components.BipolarStudioBar
import com.murmur.headphonecontrol.ui.components.InsetDivider
import com.murmur.headphonecontrol.ui.components.MurmurCard
import com.murmur.headphonecontrol.ui.components.MurmurIcons
import com.murmur.headphonecontrol.ui.components.SectionEyebrow
import com.murmur.headphonecontrol.ui.components.SelectionBottomSheet
import com.murmur.headphonecontrol.ui.components.SettingsNavRow
import com.murmur.headphonecontrol.ui.components.SettingsSwitchRow
import com.murmur.headphonecontrol.ui.components.VerticalStudioFader
import com.murmur.headphonecontrol.ui.theme.LocalMurmurColors

private val BAND_LABELS_5 = listOf("400", "1k", "2.5k", "6.3k", "16k")
private val BAND_LABELS_8 = listOf("100", "200", "400", "800", "1.6k", "3.2k", "6.4k", "12.8k")
private val BAND_LABELS_10 = listOf("31", "63", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SoundScreen(
    state: MurmurUiState,
    scrollState: ScrollState,
    onDiscardPending: () -> Unit,
    onExitVirtualDevice: () -> Unit,
    onSelectPreset: (EqualizerPreset) -> Unit,
    onSetCustomEq: (Int, List<Int>, Boolean) -> Unit,
    onApplyCustomProfile: (CustomEqProfile) -> Unit,
    onSaveProfile: (String) -> Unit,
    onRenameProfile: (String, String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDseeChanged: (Boolean) -> Unit,
    onConnectionPriorityChanged: (ConnectionPriority) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    val haptic = LocalHapticFeedback.current
    val caps = state.headphone.capabilities
    val eq = state.headphone.equalizer
    val bandCount = eq.bandCount.coerceAtLeast(1)
    val bands = List(bandCount) { idx -> eq.bands.getOrElse(idx) { 0 } }
    val bandLabels = when (bandCount) {
        5 -> BAND_LABELS_5
        8 -> BAND_LABELS_8
        10 -> BAND_LABELS_10
        else -> List(bandCount) { "B${it + 1}" }
    }

    var showSaveDialog by remember { mutableStateOf(false) }
    var manageTarget by remember { mutableStateOf<CustomEqProfile?>(null) }
    var renameTarget by remember { mutableStateOf<CustomEqProfile?>(null) }
    var showPrioritySheet by remember { mutableStateOf(false) }

    val matchingProfile = state.customEqProfiles.firstOrNull {
        eq.preset == EqualizerPreset.MANUAL && eq.clearBass == it.clearBass && eq.bands == it.bands
    }
    val activeLabel = matchingProfile?.name ?: eq.preset?.label ?: "Custom"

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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("SOUND", style = MaterialTheme.typography.labelMedium, color = c.textTertiary)
                Text(
                    if (caps.supportsEqualizer) activeLabel else state.headphone.modelName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.textPrimary
                )
            }
            if (caps.supportsEqualizer) {
                val unsaved = matchingProfile == null
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (unsaved) c.accentAnc.copy(alpha = 0.16f) else c.surfaceCard)
                        .border(
                            0.75.dp,
                            if (unsaved) c.accentAnc.copy(alpha = 0.45f) else c.hairline,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { showSaveDialog = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        MurmurIcons.Plus,
                        contentDescription = null,
                        tint = if (unsaved) c.accentAnc else c.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        if (unsaved) "Save" else "Save New",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (unsaved) c.accentAnc else c.textSecondary
                    )
                }
            }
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
            FallbackModeWarningBanner(notice = notice)
        }

        if (caps.supportsEqualizer) {
            // Unified Presets Strip (Custom Profiles + Built-In Presets)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow(
                    text = "Presets",
                    trailing = {
                        Text(
                            "Hold custom to edit",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary
                        )
                    }
                )
                val allBuiltins = listOf(
                    EqualizerPreset.OFF, EqualizerPreset.BRIGHT, EqualizerPreset.EXCITED,
                    EqualizerPreset.MELLOW, EqualizerPreset.RELAXED, EqualizerPreset.VOCAL,
                    EqualizerPreset.TREBLE_BOOST, EqualizerPreset.BASS_BOOST, EqualizerPreset.SPEECH
                )
                val builtins = if (eq.availablePresetCodes.isEmpty()) {
                    allBuiltins
                } else {
                    allBuiltins.filter { (it.wireByte.toInt() and 0xFF) in eq.availablePresetCodes }
                        .ifEmpty { allBuiltins }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.customEqProfiles.forEach { profile ->
                        val active = matchingProfile?.id == profile.id
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) c.accentAnc.copy(alpha = 0.18f) else c.surfaceCard)
                                .border(
                                    0.75.dp,
                                    if (active) c.accentAnc.copy(alpha = 0.55f) else c.hairline,
                                    RoundedCornerShape(14.dp)
                                )
                                .combinedClickable(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onApplyCustomProfile(profile)
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        manageTarget = profile
                                    }
                                )
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (active) c.accentAnc else c.accentAmbient)
                            )
                            Text(
                                profile.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) c.accentAnc else c.textPrimary
                            )
                        }
                    }

                    if (state.customEqProfiles.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .width(1.dp)
                                .height(20.dp)
                                .background(c.hairline)
                        )
                    }

                    builtins.forEach { preset ->
                        val selected = matchingProfile == null && eq.preset == preset
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) c.surfaceElevated else c.surfaceCard)
                                .border(
                                    0.75.dp,
                                    if (selected) c.accentAnc.copy(alpha = 0.55f) else c.hairline,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSelectPreset(preset)
                                }
                                .padding(horizontal = 13.dp, vertical = 9.dp)
                        ) {
                            Text(
                                preset.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) c.accentAnc else c.textSecondary
                            )
                        }
                    }
                }
            }

            // Unified Studio EQ Console
            MurmurCard {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Frequency Console", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surfaceElevated)
                                .clickable { onSetCustomEq(0, List(bandCount) { 0 }, false) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text("Reset Flat", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                    }

                    // Gradient-Filled Frequency Response Curve
                    EqStudioCurveCanvas(
                        clearBass = eq.clearBass,
                        bands = bands,
                        hasClearBass = eq.hasClearBass,
                        minGain = eq.minGain,
                        maxGain = eq.maxGain,
                        modifier = Modifier.fillMaxWidth().height(104.dp)
                    )

                    // Dynamic Vertical Studio Faders (5-band, 10-band, etc.)
                    if (bandCount <= 6) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            bands.forEachIndexed { idx, value ->
                                VerticalStudioFader(
                                    label = bandLabels[idx],
                                    value = value,
                                    accent = c.accentAnc,
                                    minGain = eq.minGain,
                                    maxGain = eq.maxGain,
                                    onValueChanged = { nextVal, dragging ->
                                        val nextBands = bands.toMutableList().apply { this[idx] = nextVal }
                                        onSetCustomEq(eq.clearBass, nextBands, dragging)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            bands.forEachIndexed { idx, value ->
                                VerticalStudioFader(
                                    label = bandLabels[idx],
                                    value = value,
                                    accent = c.accentAnc,
                                    minGain = eq.minGain,
                                    maxGain = eq.maxGain,
                                    onValueChanged = { nextVal, dragging ->
                                        val nextBands = bands.toMutableList().apply { this[idx] = nextVal }
                                        onSetCustomEq(eq.clearBass, nextBands, dragging)
                                    },
                                    modifier = Modifier.width(52.dp)
                                )
                            }
                        }
                    }

                    if (eq.hasClearBass) {
                        HorizontalDivider(thickness = 0.75.dp, color = c.hairline)

                        // Clear Bass Bar
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Clear Bass", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text(
                                    fmtDb(eq.clearBass),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = c.accentAmbient
                                )
                            }
                            BipolarStudioBar(
                                value = eq.clearBass,
                                accent = c.accentAmbient,
                                minGain = eq.minGain,
                                maxGain = eq.maxGain,
                                onValueChanged = { nextCb, dragging ->
                                    onSetCustomEq(nextCb, bands, dragging)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Audio Engine Group
        if (caps.supportsDsee || caps.supportsConnectionPriority) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow(text = "Audio Engine")
                MurmurCard {
                    if (caps.supportsDsee) {
                        val isV1 = state.headphone.protocolVersion == com.murmur.headphonecontrol.protocol.MdrProtocolVersion.V1
                        SettingsSwitchRow(
                            title = if (isV1) "DSEE HX" else "DSEE Extreme",
                            subtitle = "Upscale compressed audio (increases battery draw)",
                            icon = MurmurIcons.Sparkles,
                            checked = state.headphone.dseeExtreme,
                            onCheckedChange = onDseeChanged,
                            accent = c.accentAmbient
                        )
                    }
                    if (caps.supportsDsee && caps.supportsConnectionPriority) {
                        InsetDivider()
                    }
                    if (caps.supportsConnectionPriority) {
                        SettingsNavRow(
                            title = "Connection Priority",
                            value = if (state.headphone.connectionPriority == ConnectionPriority.SOUND_QUALITY) "Sound Quality" else "Stable Link",
                            icon = MurmurIcons.Sliders,
                            onClick = { showPrioritySheet = true }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(96.dp))
    }

    if (showPrioritySheet) {
        SelectionBottomSheet(
            title = "Bluetooth Connection Priority",
            subtitle = "Choose between maximum LDAC fidelity or interference resilience.",
            options = ConnectionPriority.entries.toList(),
            selected = state.headphone.connectionPriority,
            labelOf = { it.label },
            descriptionOf = {
                when (it) {
                    ConnectionPriority.SOUND_QUALITY -> "Allows high-bitrate LDAC streaming"
                    ConnectionPriority.STABLE_CONNECTION -> "Prefers AAC / stable radio link in crowded areas"
                }
            },
            onSelect = onConnectionPriorityChanged,
            onDismiss = { showPrioritySheet = false }
        )
    }

    manageTarget?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { manageTarget = null },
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
                Text(target.name, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                Text(
                    "CB ${fmtDb(target.clearBass)} · [${target.bands.joinToString(", ") { fmtDb(it) }}]",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        renameTarget = target
                        manageTarget = null
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.surfaceElevated,
                        contentColor = c.textPrimary
                    )
                ) {
                    Text("Rename Profile")
                }
                Button(
                    onClick = {
                        onDeleteProfile(target.id)
                        manageTarget = null
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.danger.copy(alpha = 0.16f),
                        contentColor = c.danger
                    )
                ) {
                    Text("Delete Profile")
                }
            }
        }
    }

    if (showSaveDialog) {
        ProfileNameDialog(
            title = "Save Custom EQ Profile",
            initialName = "",
            onDismiss = { showSaveDialog = false },
            onConfirm = { name ->
                onSaveProfile(name)
                showSaveDialog = false
            }
        )
    }

    renameTarget?.let { target ->
        ProfileNameDialog(
            title = "Rename Profile",
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenameProfile(target.id, newName)
                renameTarget = null
            }
        )
    }
}

@Composable
private fun EqStudioCurveCanvas(
    clearBass: Int,
    bands: List<Int>,
    hasClearBass: Boolean,
    minGain: Int,
    maxGain: Int,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    Surface(
        modifier = modifier,
        color = c.surfaceRecessed,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.75.dp, c.hairline)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
            val midY = size.height / 2f
            drawLine(c.hairline, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.dp.toPx())

            val allPoints = if (hasClearBass) listOf(clearBass) + bands else bands
            if (allPoints.isEmpty()) return@Canvas
            val span = (maxGain - minGain).coerceAtLeast(1).toFloat()
            val stepX = size.width / (allPoints.size - 1).coerceAtLeast(1)
            val points = allPoints.mapIndexed { i, v ->
                val norm = (maxGain - v.coerceIn(minGain, maxGain)) / span
                Offset(i * stepX, norm * size.height)
            }

            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    val prev = points[i - 1]
                    val curr = points[i]
                    val cx = (prev.x + curr.x) / 2f
                    cubicTo(cx, prev.y, cx, curr.y, curr.x, curr.y)
                }
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, size.height)
                lineTo(points.first().x, size.height)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(c.accentAnc.copy(alpha = 0.28f), Color.Transparent)
                )
            )
            drawPath(
                path = linePath,
                color = c.accentAnc,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            points.forEachIndexed { idx, pt ->
                val nodeColor = if (hasClearBass && idx == 0) c.accentAmbient else c.accentAnc
                drawCircle(color = nodeColor.copy(alpha = 0.28f), radius = 7.dp.toPx(), center = pt)
                drawCircle(color = nodeColor, radius = 3.5.dp.toPx(), center = pt)
            }
        }
    }
}

@Composable
private fun ProfileNameDialog(
    title: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Profile name") }
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(text) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun fmtDb(v: Int): String = if (v > 0) "+$v" else "$v"
