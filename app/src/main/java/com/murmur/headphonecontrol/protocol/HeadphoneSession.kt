package com.murmur.headphonecontrol.protocol

import kotlinx.coroutines.flow.SharedFlow

/**
 * Brand-agnostic control session interface implemented by non-Sony drivers
 * (Bose BMAP, Anker Soundcore, Samsung Galaxy Buds, and Universal Bluetooth fallback).
 */
interface HeadphoneSession {
    val protocolVersion: MdrProtocolVersion
    val isConnected: Boolean
    val stateUpdates: SharedFlow<HeadphoneState>
    val disconnected: SharedFlow<Unit>

    suspend fun connectAndSync(address: String, deviceName: String): HeadphoneState
    suspend fun pollBattery()

    suspend fun setNoiseControl(state: NoiseControlState) {}
    suspend fun setEqPreset(preset: EqualizerPreset) {}
    suspend fun setEqCustom(clearBass: Int, bands: List<Int>) {}
    suspend fun setAutoPowerOff(mode: AutoPowerOff) {}
    suspend fun setVoiceGuidance(enabled: Boolean) {}
    suspend fun setTouchPanelEnabled(enabled: Boolean) {}
    suspend fun setMultipointEnabled(enabled: Boolean) {}
    suspend fun setSpeakToChat(enabled: Boolean) {}
    suspend fun setWearingDetection(enabled: Boolean) {}

    fun close()
}
