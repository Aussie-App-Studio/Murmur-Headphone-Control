package com.murmur.headphonecontrol.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.murmur.headphonecontrol.MainActivity
import com.murmur.headphonecontrol.MurmurApplication
import com.murmur.headphonecontrol.data.ConnectionStatus
import com.murmur.headphonecontrol.protocol.NoiseControlMode
import kotlinx.coroutines.flow.first

private val MODE_PARAM = ActionParameters.Key<String>("noise_mode")

class MurmurGlanceWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(
        setOf(
            DpSize(250.dp, 56.dp),  // 4x1 Compact
            DpSize(250.dp, 120.dp)  // 4x2 Expanded
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as MurmurApplication
        val repo = app.container.repository
        val state = repo.uiState.first()

        provideContent {
            val size = LocalSize.current
            val expanded = size.height >= 100.dp
            val batt = state.headphone.battery
            val dualSummary = if (batt.isDualBattery && batt.left != null && batt.right != null) {
                "L ${batt.left.level}% · R ${batt.right.level}%"
            } else null
            WidgetContent(
                modelName = state.headphone.modelName,
                batteryLevel = batt.effectiveLevel,
                dualBatteryLabel = dualSummary,
                isCharging = batt.isCharging,
                remainingMinutes = state.batteryProjection.remainingMinutes,
                codecLabel = state.headphone.codec.label,
                activeMode = state.headphone.noiseControl.mode,
                ambientLevel = state.headphone.noiseControl.ambientLevel,
                focusOnVoice = state.headphone.noiseControl.focusOnVoice,
                isOffline = state.connectionStatus == ConnectionStatus.OFFLINE,
                expanded = expanded
            )
        }
    }

    @Composable
    private fun WidgetContent(
        modelName: String,
        batteryLevel: Int?,
        dualBatteryLabel: String?,
        isCharging: Boolean,
        remainingMinutes: Int?,
        codecLabel: String,
        activeMode: NoiseControlMode,
        ambientLevel: Int,
        focusOnVoice: Boolean,
        isOffline: Boolean,
        expanded: Boolean
    ) {
        val bg = ColorProvider(day = Color(0xFFF6F6F3), night = Color(0xFF14171A))
        val surface = ColorProvider(day = Color(0xFFE9EAE5), night = Color(0xFF21262C))
        val teal = ColorProvider(day = Color(0xFF0F9D90), night = Color(0xFF3DD6C6))
        val copper = ColorProvider(day = Color(0xFFC86E34), night = Color(0xFFE69B64))
        val neutralActive = ColorProvider(day = Color(0xFF1A1D21), night = Color(0xFFF1F3F5))
        val textPrimary = ColorProvider(day = Color(0xFF13161A), night = Color(0xFFF1F3F5))
        val textMuted = ColorProvider(day = Color(0xFF5D6570), night = Color(0xFF9AA3AE))
        val onActive = ColorProvider(day = Color.White, night = Color(0xFF0A1413))

        val battText = dualBatteryLabel ?: if (batteryLevel != null) "$batteryLevel%" else "--"
        val timeText = when {
            isOffline -> if (batteryLevel != null) "Last known" else "Disconnected"
            isCharging -> "Charging"
            remainingMinutes != null -> "~${remainingMinutes / 60}h ${remainingMinutes % 60}m left"
            else -> "Standby"
        }
        val statusSummary = if (isOffline) {
            if (batteryLevel != null) "Last known · $battText" else "Disconnected"
        } else {
            "$battText · $timeText"
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(bg)
                .cornerRadius(20.dp)
                .padding(12.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity<MainActivity>()),
                horizontalAlignment = Alignment.Horizontal.Start,
                verticalAlignment = Alignment.Vertical.CenterVertically
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    if (expanded) {
                        val headerTitle = if (isOffline) modelName else "$modelName · $codecLabel"
                        Text(
                            headerTitle,
                            style = TextStyle(color = textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        )
                        Spacer(GlanceModifier.height(2.dp))
                    }
                    Text(
                        statusSummary,
                        style = TextStyle(
                            color = if (expanded || isOffline) textMuted else textPrimary,
                            fontSize = if (expanded) 12.sp else 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }

                if (expanded && activeMode == NoiseControlMode.AMBIENT_SOUND && !isOffline) {
                    Text(
                        if (focusOnVoice) "Amb $ambientLevel · Voice" else "Amb $ambientLevel",
                        style = TextStyle(color = copper, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    )
                }
            }

            Spacer(GlanceModifier.height(if (expanded) 10.dp else 8.dp))

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Horizontal.CenterHorizontally
            ) {
                val buttons = listOf(
                    Triple("ANC", NoiseControlMode.NOISE_CANCELLING, teal),
                    Triple("Ambient", NoiseControlMode.AMBIENT_SOUND, copper),
                    Triple("Off", NoiseControlMode.OFF, neutralActive)
                )
                buttons.forEachIndexed { idx, (label, mode, activeColor) ->
                    if (idx > 0) Spacer(GlanceModifier.width(6.dp))
                    val selected = activeMode == mode
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(34.dp)
                            .background(if (selected) activeColor else surface)
                            .cornerRadius(10.dp)
                            .clickable(
                                actionRunCallback<NoiseControlActionCallback>(
                                    actionParametersOf(MODE_PARAM to mode.name)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            style = TextStyle(
                                color = if (selected) onActive else textPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        )
                    }
                }
            }
        }
    }
}

class NoiseControlActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val raw = parameters[MODE_PARAM] ?: return
        val mode = runCatching { NoiseControlMode.valueOf(raw) }.getOrNull() ?: return
        val app = context.applicationContext as MurmurApplication
        app.container.repository.executeEphemeralNoiseControl(mode)

        val manager = GlanceAppWidgetManager(context)
        manager.getGlanceIds(MurmurGlanceWidget::class.java).forEach { id ->
            MurmurGlanceWidget().update(context, id)
        }
    }
}

class MurmurWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MurmurGlanceWidget()
}
