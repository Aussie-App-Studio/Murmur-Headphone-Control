package com.murmur.headphonecontrol.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Zero-dependency SQLite store using Android's built-in [SQLiteOpenHelper] for
 * timestamped battery readings—keeps APK size and memory footprint minimal.
 */
class BatteryDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE battery_samples (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp_ms INTEGER NOT NULL,
                level INTEGER NOT NULL,
                is_charging INTEGER NOT NULL,
                nc_active INTEGER NOT NULL,
                high_power_dsp INTEGER NOT NULL,
                device_address TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_battery_ts ON battery_samples(timestamp_ms)")
        db.execSQL("CREATE INDEX idx_battery_dev_ts ON battery_samples(device_address, timestamp_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE battery_samples ADD COLUMN device_address TEXT NOT NULL DEFAULT ''")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_battery_dev_ts ON battery_samples(device_address, timestamp_ms)")
        }
    }

    fun insertSample(sample: BatterySample) {
        val normAddr = sample.deviceAddress.trim().uppercase()
        val cv = ContentValues().apply {
            put("timestamp_ms", sample.timestampMs)
            put("level", sample.level)
            put("is_charging", if (sample.isCharging) 1 else 0)
            put("nc_active", if (sample.ncActive) 1 else 0)
            put("high_power_dsp", if (sample.highPowerDsp) 1 else 0)
            put("device_address", normAddr)
        }
        writableDatabase.insert("battery_samples", null, cv)

        // Prune samples older than 60 days
        val cutoff = sample.timestampMs - 60L * 24 * 60 * 60 * 1000
        writableDatabase.delete("battery_samples", "timestamp_ms < ?", arrayOf(cutoff.toString()))
    }

    fun getRecentSamples(deviceAddress: String = "", limit: Int = 500): List<BatterySample> {
        val out = ArrayList<BatterySample>()
        val normAddr = deviceAddress.trim().uppercase()
        val cursor = if (normAddr.isNotEmpty()) {
            readableDatabase.rawQuery(
                "SELECT timestamp_ms, level, is_charging, nc_active, high_power_dsp, device_address FROM battery_samples WHERE device_address = ? ORDER BY timestamp_ms ASC LIMIT ?",
                arrayOf(normAddr, limit.toString())
            )
        } else {
            readableDatabase.rawQuery(
                "SELECT timestamp_ms, level, is_charging, nc_active, high_power_dsp, device_address FROM battery_samples ORDER BY timestamp_ms ASC LIMIT ?",
                arrayOf(limit.toString())
            )
        }
        cursor.use { c ->
            while (c.moveToNext()) {
                out.add(
                    BatterySample(
                        timestampMs = c.getLong(0),
                        level = c.getInt(1),
                        isCharging = c.getInt(2) == 1,
                        ncActive = c.getInt(3) == 1,
                        highPowerDsp = c.getInt(4) == 1,
                        deviceAddress = c.getString(5).orEmpty()
                    )
                )
            }
        }
        return out
    }

    fun clearAll() {
        writableDatabase.delete("battery_samples", null, null)
    }

    companion object {
        private const val DB_NAME = "murmur_telemetry.db"
        private const val DB_VERSION = 2
    }
}
