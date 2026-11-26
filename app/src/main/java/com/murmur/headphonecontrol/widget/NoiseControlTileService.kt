package com.murmur.headphonecontrol.widget

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.glance.appwidget.updateAll
import com.murmur.headphonecontrol.MurmurApplication
import com.murmur.headphonecontrol.data.ConnectionStatus
import com.murmur.headphonecontrol.data.MurmurUiState
import com.murmur.headphonecontrol.protocol.NoiseControlMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android Quick Settings tile respecting the user's NC/AMB cycle preference
 * and displaying live battery status as the tile subtitle.
 */
class NoiseControlTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        val app = application as MurmurApplication
        updateTile(app.container.repository.uiState.value)
    }

    override fun onClick() {
        super.onClick()
        val app = application as MurmurApplication
        val repo = app.container.repository
        val state = repo.uiState.value
        val next = state.headphone.noiseControl.mode.nextInCycle(state.headphone.ncAmbButtonCycle)

        updateTile(
            state.copy(
                headphone = state.headphone.copy(
                    noiseControl = state.headphone.noiseControl.copy(mode = next)
                )
            )
        )
        scope.launch {
            repo.executeEphemeralNoiseControl(next)
            updateTile(repo.uiState.value)
            runCatching { MurmurGlanceWidget().updateAll(applicationContext) }
        }
    }

    private fun updateTile(state: MurmurUiState) {
        val tile = qsTile ?: return
        val mode = state.headphone.noiseControl.mode
        val batt = state.headphone.battery
        val pct = batt.effectiveLevel
        val battStr = if (batt.isDualBattery && batt.left != null && batt.right != null) {
            "L ${batt.left.level}% · R ${batt.right.level}%"
        } else if (pct != null) {
            "$pct%"
        } else null
        val remMins = state.batteryProjection.remainingMinutes
        val isOffline = state.connectionStatus == ConnectionStatus.OFFLINE

        tile.label = when (mode) {
            NoiseControlMode.NOISE_CANCELLING -> "ANC"
            NoiseControlMode.AMBIENT_SOUND -> "Ambient"
            NoiseControlMode.OFF -> "ANC Off"
        }
        tile.subtitle = when {
            isOffline -> if (battStr != null) "Last known · $battStr" else "Disconnected"
            batt.isCharging -> if (battStr != null) "$battStr · Charging" else "Charging"
            battStr != null && remMins != null -> "$battStr · ~${remMins / 60}h ${remMins % 60}m"
            battStr != null -> battStr
            else -> "Standby"
        }
        tile.state = if (mode == NoiseControlMode.OFF) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
