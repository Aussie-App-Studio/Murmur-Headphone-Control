package com.murmur.headphonecontrol

import android.app.Application
import android.content.Context
import com.murmur.headphonecontrol.data.BatteryDatabase
import com.murmur.headphonecontrol.data.HeadphoneRepository
import com.murmur.headphonecontrol.data.MurmurPreferences

class AppContainer(context: Context) {
    val prefs = MurmurPreferences(context)
    val batteryDb = BatteryDatabase(context)
    val repository = HeadphoneRepository(context, prefs, batteryDb)
}

class MurmurApplication : Application() {
    val container: AppContainer by lazy { AppContainer(applicationContext) }
}
