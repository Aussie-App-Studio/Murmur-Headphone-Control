package com.murmur.headphonecontrol.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.murmur.headphonecontrol.protocol.NoiseControlMode
import com.murmur.headphonecontrol.ui.theme.LocalMurmurColors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Recessed luxury surface card with whisper-thin specular edge.
 */
@Composable
fun MurmurCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accentGlow: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalMurmurColors.current
    val shape = RoundedCornerShape(24.dp)
    val borderColor = accentGlow?.copy(alpha = 0.28f) ?: c.hairline

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = c.surfaceCard,
        border = BorderStroke(0.75.dp, borderColor)
    ) {
        Column(content = content)
    }
}

@Composable
fun SectionEyebrow(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    val c = LocalMurmurColors.current
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = c.textTertiary
        )
        trailing?.invoke()
    }
}

/**
 * Tactile 3-pad Acoustic Mode selector with ambient glow and haptic clicks.
 */
@Composable
fun AcousticModeDock(
    selected: NoiseControlMode,
    onSelect: (NoiseControlMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    val haptic = LocalHapticFeedback.current
    val items = listOf(
        Triple(NoiseControlMode.NOISE_CANCELLING, "ANC", MurmurIcons.AncShield),
        Triple(NoiseControlMode.AMBIENT_SOUND, "Ambient", MurmurIcons.AmbientWaves),
        Triple(NoiseControlMode.OFF, "Off", MurmurIcons.ModeOff)
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.surfaceRecessed)
            .border(0.75.dp, c.hairline, RoundedCornerShape(22.dp))
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        items.forEach { (mode, label, icon) ->
            val isSelected = selected == mode
            val activeAccent = when (mode) {
                NoiseControlMode.NOISE_CANCELLING -> c.accentAnc
                NoiseControlMode.AMBIENT_SOUND -> c.accentAmbient
                NoiseControlMode.OFF -> c.textPrimary
            }
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) activeAccent.copy(alpha = if (c.isDark) 0.18f else 0.16f) else Color.Transparent,
                animationSpec = tween(220),
                label = "modeBg"
            )
            val borderCol by animateColorAsState(
                targetValue = if (isSelected) activeAccent.copy(alpha = 0.55f) else Color.Transparent,
                animationSpec = tween(220),
                label = "modeBorder"
            )
            val fgColor by animateColorAsState(
                targetValue = if (isSelected) activeAccent else c.textSecondary,
                animationSpec = tween(200),
                label = "modeFg"
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(74.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(bgColor)
                    .border(1.dp, borderCol, RoundedCornerShape(18.dp))
                    .clickable {
                        if (!isSelected) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSelect(mode)
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(icon, contentDescription = label, tint = fgColor, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) c.textPrimary else c.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Custom 20-step tactile pill scrubber for Ambient Sound.
 * Fires subtle haptic detents at each step and sends silent live updates while scrubbing.
 */
@Composable
fun AmbientPrecisionScrubber(
    level: Int,
    onLevelChanged: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    val view = LocalView.current
    var widthPx by remember { mutableIntStateOf(1) }
    var lastEmitted by remember(level) { mutableIntStateOf(level) }

    fun posToLevel(x: Float): Int {
        val fraction = (x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        return (1 + (fraction * 19f).roundToInt()).coerceIn(1, 20)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(c.surfaceRecessed)
            .border(0.75.dp, c.hairline, RoundedCornerShape(18.dp))
            .onSizeChanged { widthPx = it.width }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val next = posToLevel(offset.x)
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    lastEmitted = next
                    onLevelChanged(next, false)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { onLevelChanged(lastEmitted, false) },
                    onDragCancel = { onLevelChanged(lastEmitted, false) }
                ) { change, _ ->
                    change.consume()
                    val next = posToLevel(change.position.x)
                    if (next != lastEmitted) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        lastEmitted = next
                        onLevelChanged(next, true)
                    }
                }
            }
    ) {
        val fraction = ((level - 1).coerceIn(0, 19) / 19f)
        val fillStart = c.accentAmbient.copy(alpha = 0.22f)
        val fillEnd = c.accentAmbient.copy(alpha = 0.62f)
        val tickColor = c.textTertiary.copy(alpha = 0.35f)
        val indicatorColor = c.accentAmbient

        Canvas(modifier = Modifier.fillMaxSize()) {
            val fillWidth = (size.width * (0.06f + fraction * 0.94f)).coerceIn(18.dp.toPx(), size.width)
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(fillStart, fillEnd), endX = fillWidth),
                topLeft = Offset.Zero,
                size = Size(fillWidth, size.height),
                cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
            )
            val padX = 14.dp.toPx()
            val usableW = size.width - padX * 2
            for (i in 0..19) {
                val tx = padX + (i / 19f) * usableW
                val tickH = if (i % 5 == 0 || i == 19) 14.dp.toPx() else 8.dp.toPx()
                val cy = size.height / 2f
                drawLine(
                    color = if (i + 1 <= level) Color.White.copy(alpha = 0.45f) else tickColor,
                    start = Offset(tx, cy - tickH / 2f),
                    end = Offset(tx, cy + tickH / 2f),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            val handleX = (fillWidth - 9.dp.toPx()).coerceIn(10.dp.toPx(), size.width - 10.dp.toPx())
            drawLine(
                color = indicatorColor,
                start = Offset(handleX, 13.dp.toPx()),
                end = Offset(handleX, size.height - 13.dp.toPx()),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Bipolar horizontal studio scrubber (-10..+10) for Clear Bass.
 */
@Composable
fun BipolarStudioBar(
    value: Int,
    accent: Color,
    onValueChanged: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    minGain: Int = -10,
    maxGain: Int = 10
) {
    val c = LocalMurmurColors.current
    val view = LocalView.current
    var widthPx by remember { mutableIntStateOf(1) }
    var lastVal by remember(value) { mutableIntStateOf(value) }
    val span = (maxGain - minGain).coerceAtLeast(1)

    fun xToVal(x: Float): Int {
        val f = (x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        return (minGain + (f * span).roundToInt()).coerceIn(minGain, maxGain)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.surfaceRecessed)
            .border(0.75.dp, c.hairline, RoundedCornerShape(14.dp))
            .onSizeChanged { widthPx = it.width }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val next = xToVal(offset.x)
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    lastVal = next
                    onValueChanged(next, false)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { onValueChanged(lastVal, false) },
                    onDragCancel = { onValueChanged(lastVal, false) }
                ) { change, _ ->
                    change.consume()
                    val next = xToVal(change.position.x)
                    if (next != lastVal) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        lastVal = next
                        onValueChanged(next, true)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val midX = size.width / 2f
            val padX = 14.dp.toPx()
            val halfSpan = (size.width / 2f) - padX
            val halfGain = maxGain.coerceAtLeast(1).toFloat()
            val thumbX = midX + (value.coerceIn(minGain, maxGain) / halfGain) * halfSpan

            drawLine(
                color = c.textTertiary.copy(alpha = 0.5f),
                start = Offset(midX, 8.dp.toPx()),
                end = Offset(midX, size.height - 8.dp.toPx()),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )

            val left = minOf(midX, thumbX)
            val width = abs(thumbX - midX)
            if (width > 1f) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.35f),
                    topLeft = Offset(left, 6.dp.toPx()),
                    size = Size(width, size.height - 12.dp.toPx()),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
            }

            drawLine(
                color = accent,
                start = Offset(thumbX, 10.dp.toPx()),
                end = Offset(thumbX, size.height - 10.dp.toPx()),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Vertical studio fader column (-10..+10) for the 5-band Graphic Equalizer.
 */
@Composable
fun VerticalStudioFader(
    label: String,
    value: Int,
    accent: Color,
    onValueChanged: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    minGain: Int = -10,
    maxGain: Int = 10
) {
    val c = LocalMurmurColors.current
    val view = LocalView.current
    var heightPx by remember { mutableIntStateOf(1) }
    var lastVal by remember(value) { mutableIntStateOf(value) }
    val span = (maxGain - minGain).coerceAtLeast(1)

    fun yToVal(y: Float): Int {
        val f = 1f - (y / heightPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        return (minGain + (f * span).roundToInt()).coerceIn(minGain, maxGain)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (value > 0) "+$value" else "$value",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (value == 0) c.textTertiary else accent
        )

        Box(
            modifier = Modifier
                .width(42.dp)
                .height(164.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(c.surfaceRecessed)
                .border(0.75.dp, c.hairline, RoundedCornerShape(14.dp))
                .onSizeChanged { heightPx = it.height }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val next = yToVal(offset.y)
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        lastVal = next
                        onValueChanged(next, false)
                    }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { onValueChanged(lastVal, false) },
                        onDragCancel = { onValueChanged(lastVal, false) }
                    ) { change, _ ->
                        change.consume()
                        val next = yToVal(change.position.y)
                        if (next != lastVal) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            lastVal = next
                            onValueChanged(next, true)
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val midY = size.height / 2f
                val padY = 14.dp.toPx()
                val halfSpan = (size.height / 2f) - padY
                val halfGain = maxGain.coerceAtLeast(1).toFloat()
                val thumbY = midY - (value.coerceIn(minGain, maxGain) / halfGain) * halfSpan

                drawLine(
                    color = c.hairline,
                    start = Offset(size.width / 2f, padY),
                    end = Offset(size.width / 2f, size.height - padY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )

                drawLine(
                    color = c.textTertiary.copy(alpha = 0.45f),
                    start = Offset(10.dp.toPx(), midY),
                    end = Offset(size.width - 10.dp.toPx(), midY),
                    strokeWidth = 1.dp.toPx()
                )

                val top = minOf(midY, thumbY)
                val barH = abs(thumbY - midY)
                if (barH > 1f) {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.42f),
                        topLeft = Offset(13.dp.toPx(), top),
                        size = Size(size.width - 26.dp.toPx(), barH),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                }

                drawRoundRect(
                    color = if (value == 0) c.textSecondary else accent,
                    topLeft = Offset(7.dp.toPx(), thumbY - 4.5.dp.toPx()),
                    size = Size(size.width - 14.dp.toPx(), 9.dp.toPx()),
                    cornerRadius = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx())
                )
            }
        }

        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = c.textSecondary
        )
    }
}

/**
 * Tactile squircle Quick-Control tile for the dashboard 2x2 grid.
 */
@Composable
fun QuickControlTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    onSecondaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val c = LocalMurmurColors.current
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = if (c.isDark) 0.14f else 0.12f) else c.surfaceCard,
        animationSpec = tween(220),
        label = "tileBg"
    )
    val borderCol by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.42f) else c.hairline,
        animationSpec = tween(220),
        label = "tileBorder"
    )

    Surface(
        modifier = modifier
            .height(104.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        shape = RoundedCornerShape(22.dp),
        color = bg,
        border = BorderStroke(0.75.dp, borderCol)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (active) accent.copy(alpha = 0.22f) else c.surfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = title,
                        tint = if (active) accent else c.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (onSecondaryClick != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surfaceElevated.copy(alpha = 0.7f))
                            .clickable(onClick = onSecondaryClick)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "Tune",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (active) accent else c.textTertiary.copy(alpha = 0.35f))
                    )
                }
            }

            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) accent else c.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Clean grouped settings row with leading icon badge, value label, and chevron.
 */
@Composable
fun SettingsNavRow(
    title: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    subtitle: String? = null,
    tint: Color? = null,
    destructive: Boolean = false
) {
    val c = LocalMurmurColors.current
    val iconColor = when {
        destructive -> c.danger
        tint != null -> tint
        else -> c.textSecondary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(18.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (destructive) c.danger else c.textPrimary
            )
            if (value.isNotEmpty()) {
                Text(
                    value,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
            }
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tint ?: c.textTertiary
                )
            }
        }
        if (!destructive) {
            Icon(
                MurmurIcons.ChevronRight,
                contentDescription = null,
                tint = c.textTertiary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accent: Color? = null
) {
    val c = LocalMurmurColors.current
    val activeColor = accent ?: c.accentAnc
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background((if (checked) activeColor else c.textSecondary).copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (checked) activeColor else c.textSecondary, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textTertiary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = activeColor,
                checkedThumbColor = if (c.isDark) Color(0xFF071A18) else Color.White
            )
        )
    }
}

@Composable
fun InsetDivider() {
    val c = LocalMurmurColors.current
    HorizontalDivider(
        modifier = Modifier.padding(start = 64.dp, end = 16.dp),
        thickness = 0.75.dp,
        color = c.hairline
    )
}

/**
 * Spacious modal bottom sheet radio selector with option cards & checkmarks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SelectionBottomSheet(
    title: String,
    subtitle: String? = null,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    descriptionOf: ((T) -> String?)? = null,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalMurmurColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surfaceCard,
        contentColor = c.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Spacer(Modifier.height(4.dp))

            options.forEach { item ->
                val isSelected = item == selected
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onSelect(item)
                            onDismiss()
                        },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) c.accentAnc.copy(alpha = 0.14f) else c.surfaceRecessed,
                    border = BorderStroke(
                        0.75.dp,
                        if (isSelected) c.accentAnc.copy(alpha = 0.55f) else c.hairline
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                labelOf(item),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) c.accentAnc else c.textPrimary
                            )
                            val desc = descriptionOf?.invoke(item)
                            if (desc != null) {
                                Text(desc, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                            }
                        }
                        if (isSelected) {
                            Icon(
                                MurmurIcons.Check,
                                contentDescription = "Selected",
                                tint = c.accentAnc,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
