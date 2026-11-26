package com.murmur.headphonecontrol.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.murmur.headphonecontrol.MainActivity
import com.murmur.headphonecontrol.MurmurApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Opt-in Foreground Service for the 3–4 hour Fast Battery Calibration session.
 * Automatically stops itself and removes its notification as soon as the
 * estimator reaches a calibrated state.
 */
class BatteryCalibrationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCalibration()
            return START_NOT_STICKY
        }

        ensureChannel()
        val initial = buildNotification(progress = 0f, steps = 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                initial,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, initial)
        }

        val app = application as MurmurApplication
        val repo = app.container.repository
        scope.launch { repo.prefs.setFastCalibrationActive(true) }
        repo.startAutoReconnectLoop()

        monitorJob?.cancel()
        monitorJob = scope.launch {
            repo.uiState.collectLatest { state ->
                val proj = state.batteryProjection
                if (proj.isCalibrated) {
                    stopCalibration()
                    return@collectLatest
                }
                val mgr = getSystemService(NotificationManager::class.java)
                mgr.notify(
                    NOTIFICATION_ID,
                    buildNotification(proj.calibrationProgress, proj.validTransitions, state.headphone.modelName)
                )
            }
        }

        return START_STICKY
    }

    private fun stopCalibration() {
        val app = application as? MurmurApplication
        scope.launch {
            app?.container?.repository?.prefs?.setFastCalibrationActive(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Battery Calibration",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Temporary background link during Sony headphone battery calibration"
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(progress: Float, steps: Int, modelName: String = "Sony Headphone"): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, BatteryCalibrationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pct = (progress * 100).toInt().coerceIn(0, 100)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Calibrating $modelName Battery ($pct%)")
            .setContentText("Observed $steps of 3 discharge steps · Auto-stops when complete")
            .setProgress(100, pct, false)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(Notification.Action.Builder(null, "Stop", stopIntent).build())
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "murmur_calibration"
        private const val NOTIFICATION_ID = 4105
        const val ACTION_STOP = "com.murmur.headphonecontrol.STOP_CALIBRATION"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, BatteryCalibrationService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, BatteryCalibrationService::class.java).setAction(ACTION_STOP))
        }
    }
}
