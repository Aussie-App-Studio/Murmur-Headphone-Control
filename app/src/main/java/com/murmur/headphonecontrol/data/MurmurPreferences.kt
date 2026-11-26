package com.murmur.headphonecontrol.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.murmur.headphonecontrol.protocol.HeadphoneFinishOverride
import com.murmur.headphonecontrol.protocol.SimulatedSonyProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.murmurDataStore: DataStore<Preferences> by preferencesDataStore(name = "murmur_prefs")

class MurmurPreferences(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HEADPHONE_AGE = stringPreferencesKey("headphone_age")
        val HEADPHONE_FINISH_OVERRIDE = stringPreferencesKey("headphone_finish_override")
        val SIMULATED_MODE = booleanPreferencesKey("virtual_test_device")
        val SIMULATED_PROFILE = stringPreferencesKey("virtual_test_profile")
        val DEVELOPER_TOOLS_UNLOCKED = booleanPreferencesKey("developer_tools_unlocked")
        val AUTO_ENFORCE_VAULT = booleanPreferencesKey("auto_enforce_vault")
        val FAST_CALIBRATION_ACTIVE = booleanPreferencesKey("fast_calibration_active")
        val CUSTOM_EQ_PROFILES = stringPreferencesKey("custom_eq_profiles")
        val AMBIENT_SCENES = stringPreferencesKey("ambient_scenes")
        val VAULT_SNAPSHOT = stringPreferencesKey("vault_snapshot")
        val CACHED_STATE = stringPreferencesKey("cached_state")
        val PENDING_CHANGES = stringPreferencesKey("pending_changes")
        val LAST_AMBIENT_LEVEL = intPreferencesKey("last_ambient_level")
        val LAST_FOCUS_ON_VOICE = booleanPreferencesKey("last_focus_on_voice")
        val LAST_DEVICE_ADDRESS = stringPreferencesKey("last_device_address")

        // Per-device maps (keyed by uppercase BT MAC address)
        val CACHED_STATES_BY_DEVICE = stringPreferencesKey("cached_states_by_device")
        val PENDING_CHANGES_BY_DEVICE = stringPreferencesKey("pending_changes_by_device")
        val VAULT_SNAPSHOTS_BY_DEVICE = stringPreferencesKey("vault_snapshots_by_device")
        val HEADPHONE_AGES_BY_DEVICE = stringPreferencesKey("headphone_ages_by_device")
        val FINISH_OVERRIDES_BY_DEVICE = stringPreferencesKey("finish_overrides_by_device")
    }

    val themeMode: Flow<AppThemeMode> = context.murmurDataStore.data.map { prefs ->
        runCatching { AppThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "") }.getOrDefault(AppThemeMode.LIGHT)
    }.distinctUntilChanged()

    val headphoneAge: Flow<HeadphoneAge> = context.murmurDataStore.data.map { prefs ->
        runCatching { HeadphoneAge.valueOf(prefs[Keys.HEADPHONE_AGE] ?: "") }.getOrDefault(HeadphoneAge.NEW_UNDER_1Y)
    }.distinctUntilChanged()

    val finishOverride: Flow<HeadphoneFinishOverride> = context.murmurDataStore.data.map { prefs ->
        runCatching { HeadphoneFinishOverride.valueOf(prefs[Keys.HEADPHONE_FINISH_OVERRIDE] ?: "") }
            .getOrDefault(HeadphoneFinishOverride.AUTO)
    }.distinctUntilChanged()

    val simulatedMode: Flow<Boolean> = context.murmurDataStore.data.map { it[Keys.SIMULATED_MODE] ?: false }.distinctUntilChanged()
    val simulatedProfile: Flow<SimulatedSonyProfile> = context.murmurDataStore.data.map { prefs ->
        runCatching { SimulatedSonyProfile.valueOf(prefs[Keys.SIMULATED_PROFILE] ?: "") }
            .getOrDefault(SimulatedSonyProfile.WH_1000XM5)
    }.distinctUntilChanged()
    val developerToolsUnlocked: Flow<Boolean> = context.murmurDataStore.data.map { it[Keys.DEVELOPER_TOOLS_UNLOCKED] ?: false }.distinctUntilChanged()
    val autoEnforceVault: Flow<Boolean> = context.murmurDataStore.data.map { it[Keys.AUTO_ENFORCE_VAULT] ?: false }.distinctUntilChanged()
    val fastCalibrationActive: Flow<Boolean> = context.murmurDataStore.data.map { it[Keys.FAST_CALIBRATION_ACTIVE] ?: false }.distinctUntilChanged()

    val customEqProfiles: Flow<List<CustomEqProfile>> = context.murmurDataStore.data.map { prefs ->
        val raw = prefs[Keys.CUSTOM_EQ_PROFILES]
        if (raw.isNullOrBlank()) CustomEqProfile.defaultProfiles
        else runCatching { json.decodeFromString<List<CustomEqProfile>>(raw) }.getOrDefault(CustomEqProfile.defaultProfiles)
    }.distinctUntilChanged()

    val ambientScenes: Flow<List<AmbientScene>> = context.murmurDataStore.data.map { prefs ->
        val raw = prefs[Keys.AMBIENT_SCENES]
        if (raw.isNullOrBlank()) AmbientScene.defaults
        else runCatching { json.decodeFromString<List<AmbientScene>>(raw) }.getOrDefault(AmbientScene.defaults)
    }.distinctUntilChanged()

    val vaultSnapshot: Flow<SettingsVaultSnapshot?> = context.murmurDataStore.data.map { prefs ->
        prefs[Keys.VAULT_SNAPSHOT]?.let { raw ->
            runCatching { json.decodeFromString<SettingsVaultSnapshot>(raw) }.getOrNull()
        }
    }.distinctUntilChanged()

    val cachedSnapshot: Flow<CachedHeadphoneSnapshot?> = context.murmurDataStore.data.map { prefs ->
        prefs[Keys.CACHED_STATE]?.let { raw ->
            runCatching { json.decodeFromString<CachedHeadphoneSnapshot>(raw) }.getOrNull()
        }
    }.distinctUntilChanged()

    val pendingChanges: Flow<PendingOfflineChanges?> = context.murmurDataStore.data.map { prefs ->
        prefs[Keys.PENDING_CHANGES]?.let { raw ->
            runCatching { json.decodeFromString<PendingOfflineChanges>(raw) }.getOrNull()
        }
    }.distinctUntilChanged()

    suspend fun getLastAmbientConfig(): Pair<Int, Boolean> {
        val prefs = context.murmurDataStore.data.first()
        val lvl = (prefs[Keys.LAST_AMBIENT_LEVEL] ?: 10).coerceIn(1, 20)
        val voice = prefs[Keys.LAST_FOCUS_ON_VOICE] ?: false
        return lvl to voice
    }

    suspend fun getLastDeviceAddress(): String? = context.murmurDataStore.data.first()[Keys.LAST_DEVICE_ADDRESS]

    // MARK: - Per-device map helpers (falling back cleanly to legacy single-device keys)

    private inline fun <reified T> decodeMap(raw: String?): Map<String, T> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, T>>(raw) }.getOrDefault(emptyMap())
    }

    private fun norm(address: String): String = address.trim().uppercase()

    suspend fun getCachedSnapshotFor(address: String): CachedHeadphoneSnapshot? {
        val prefs = context.murmurDataStore.data.first()
        val key = norm(address)
        if (key.isNotEmpty()) {
            decodeMap<CachedHeadphoneSnapshot>(prefs[Keys.CACHED_STATES_BY_DEVICE])[key]?.let { return it }
        }
        return prefs[Keys.CACHED_STATE]?.let { runCatching { json.decodeFromString<CachedHeadphoneSnapshot>(it) }.getOrNull() }
    }

    suspend fun saveCachedSnapshotFor(address: String, snapshot: CachedHeadphoneSnapshot) {
        val key = norm(address)
        context.murmurDataStore.edit { prefs ->
            prefs[Keys.CACHED_STATE] = json.encodeToString(snapshot)
            if (key.isNotEmpty()) {
                val updated = decodeMap<CachedHeadphoneSnapshot>(prefs[Keys.CACHED_STATES_BY_DEVICE]).toMutableMap()
                updated[key] = snapshot
                prefs[Keys.CACHED_STATES_BY_DEVICE] = json.encodeToString(updated)
            }
        }
    }

    suspend fun getPendingChangesFor(address: String): PendingOfflineChanges? {
        val prefs = context.murmurDataStore.data.first()
        val key = norm(address)
        if (key.isNotEmpty()) {
            val map = decodeMap<PendingOfflineChanges>(prefs[Keys.PENDING_CHANGES_BY_DEVICE])
            if (key in map) return map[key]
        }
        return prefs[Keys.PENDING_CHANGES]?.let { runCatching { json.decodeFromString<PendingOfflineChanges>(it) }.getOrNull() }
    }

    suspend fun savePendingChangesFor(address: String, changes: PendingOfflineChanges?) {
        val key = norm(address)
        context.murmurDataStore.edit { prefs ->
            if (changes == null || changes.isEmpty) prefs.remove(Keys.PENDING_CHANGES)
            else prefs[Keys.PENDING_CHANGES] = json.encodeToString(changes)

            if (key.isNotEmpty()) {
                val updated = decodeMap<PendingOfflineChanges>(prefs[Keys.PENDING_CHANGES_BY_DEVICE]).toMutableMap()
                if (changes == null || changes.isEmpty) updated.remove(key)
                else updated[key] = changes
                prefs[Keys.PENDING_CHANGES_BY_DEVICE] = json.encodeToString(updated)
            }
        }
    }

    suspend fun getVaultSnapshotFor(address: String): SettingsVaultSnapshot? {
        val prefs = context.murmurDataStore.data.first()
        val key = norm(address)
        if (key.isNotEmpty()) {
            decodeMap<SettingsVaultSnapshot>(prefs[Keys.VAULT_SNAPSHOTS_BY_DEVICE])[key]?.let { return it }
        }
        return prefs[Keys.VAULT_SNAPSHOT]?.let { runCatching { json.decodeFromString<SettingsVaultSnapshot>(it) }.getOrNull() }
    }

    suspend fun saveVaultSnapshotFor(address: String, snapshot: SettingsVaultSnapshot?) {
        val key = norm(address)
        context.murmurDataStore.edit { prefs ->
            if (snapshot == null) prefs.remove(Keys.VAULT_SNAPSHOT)
            else prefs[Keys.VAULT_SNAPSHOT] = json.encodeToString(snapshot)

            if (key.isNotEmpty()) {
                val updated = decodeMap<SettingsVaultSnapshot>(prefs[Keys.VAULT_SNAPSHOTS_BY_DEVICE]).toMutableMap()
                if (snapshot == null) updated.remove(key)
                else updated[key] = snapshot
                prefs[Keys.VAULT_SNAPSHOTS_BY_DEVICE] = json.encodeToString(updated)
            }
        }
    }

    suspend fun getHeadphoneAgeFor(address: String): HeadphoneAge {
        val prefs = context.murmurDataStore.data.first()
        val key = norm(address)
        if (key.isNotEmpty()) {
            decodeMap<HeadphoneAge>(prefs[Keys.HEADPHONE_AGES_BY_DEVICE])[key]?.let { return it }
        }
        return runCatching { HeadphoneAge.valueOf(prefs[Keys.HEADPHONE_AGE] ?: "") }.getOrDefault(HeadphoneAge.NEW_UNDER_1Y)
    }

    suspend fun setHeadphoneAgeFor(address: String, age: HeadphoneAge) {
        val key = norm(address)
        context.murmurDataStore.edit { prefs ->
            prefs[Keys.HEADPHONE_AGE] = age.name
            if (key.isNotEmpty()) {
                val updated = decodeMap<HeadphoneAge>(prefs[Keys.HEADPHONE_AGES_BY_DEVICE]).toMutableMap()
                updated[key] = age
                prefs[Keys.HEADPHONE_AGES_BY_DEVICE] = json.encodeToString(updated)
            }
        }
    }

    suspend fun getFinishOverrideFor(address: String): HeadphoneFinishOverride {
        val prefs = context.murmurDataStore.data.first()
        val key = norm(address)
        if (key.isNotEmpty()) {
            decodeMap<HeadphoneFinishOverride>(prefs[Keys.FINISH_OVERRIDES_BY_DEVICE])[key]?.let { return it }
        }
        return runCatching { HeadphoneFinishOverride.valueOf(prefs[Keys.HEADPHONE_FINISH_OVERRIDE] ?: "") }
            .getOrDefault(HeadphoneFinishOverride.AUTO)
    }

    suspend fun setFinishOverrideFor(address: String, override: HeadphoneFinishOverride) {
        val key = norm(address)
        context.murmurDataStore.edit { prefs ->
            prefs[Keys.HEADPHONE_FINISH_OVERRIDE] = override.name
            if (key.isNotEmpty()) {
                val updated = decodeMap<HeadphoneFinishOverride>(prefs[Keys.FINISH_OVERRIDES_BY_DEVICE]).toMutableMap()
                updated[key] = override
                prefs[Keys.FINISH_OVERRIDES_BY_DEVICE] = json.encodeToString(updated)
            }
        }
    }

    // MARK: - Standard setters

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.murmurDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setHeadphoneAge(age: HeadphoneAge) {
        context.murmurDataStore.edit { it[Keys.HEADPHONE_AGE] = age.name }
    }

    suspend fun setFinishOverride(override: HeadphoneFinishOverride) {
        context.murmurDataStore.edit { it[Keys.HEADPHONE_FINISH_OVERRIDE] = override.name }
    }

    suspend fun setSimulatedMode(enabled: Boolean) {
        context.murmurDataStore.edit { it[Keys.SIMULATED_MODE] = enabled }
    }

    suspend fun setSimulatedProfile(profile: SimulatedSonyProfile) {
        context.murmurDataStore.edit { it[Keys.SIMULATED_PROFILE] = profile.name }
    }

    suspend fun setDeveloperToolsUnlocked(unlocked: Boolean) {
        context.murmurDataStore.edit { it[Keys.DEVELOPER_TOOLS_UNLOCKED] = unlocked }
    }

    suspend fun setAutoEnforceVault(enabled: Boolean) {
        context.murmurDataStore.edit { it[Keys.AUTO_ENFORCE_VAULT] = enabled }
    }

    suspend fun setFastCalibrationActive(active: Boolean) {
        context.murmurDataStore.edit { it[Keys.FAST_CALIBRATION_ACTIVE] = active }
    }

    suspend fun saveCustomEqProfiles(profiles: List<CustomEqProfile>) {
        context.murmurDataStore.edit { it[Keys.CUSTOM_EQ_PROFILES] = json.encodeToString(profiles) }
    }

    suspend fun saveAmbientScenes(scenes: List<AmbientScene>) {
        context.murmurDataStore.edit { it[Keys.AMBIENT_SCENES] = json.encodeToString(scenes) }
    }

    suspend fun saveVaultSnapshot(snapshot: SettingsVaultSnapshot?) {
        context.murmurDataStore.edit {
            if (snapshot == null) it.remove(Keys.VAULT_SNAPSHOT)
            else it[Keys.VAULT_SNAPSHOT] = json.encodeToString(snapshot)
        }
    }

    suspend fun saveCachedSnapshot(snapshot: CachedHeadphoneSnapshot) {
        context.murmurDataStore.edit { it[Keys.CACHED_STATE] = json.encodeToString(snapshot) }
    }

    suspend fun savePendingChanges(changes: PendingOfflineChanges?) {
        context.murmurDataStore.edit {
            if (changes == null || changes.isEmpty) it.remove(Keys.PENDING_CHANGES)
            else it[Keys.PENDING_CHANGES] = json.encodeToString(changes)
        }
    }

    suspend fun saveLastAmbientConfig(level: Int, focusOnVoice: Boolean) {
        context.murmurDataStore.edit {
            it[Keys.LAST_AMBIENT_LEVEL] = level.coerceIn(1, 20)
            it[Keys.LAST_FOCUS_ON_VOICE] = focusOnVoice
        }
    }

    suspend fun saveLastDeviceAddress(address: String) {
        context.murmurDataStore.edit { it[Keys.LAST_DEVICE_ADDRESS] = address }
    }

    fun encodeVaultJson(snapshot: SettingsVaultSnapshot): String = json.encodeToString(snapshot)
    fun decodeVaultJson(raw: String): SettingsVaultSnapshot? =
        runCatching { json.decodeFromString<SettingsVaultSnapshot>(raw) }.getOrNull()
}
