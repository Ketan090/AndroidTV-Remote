package com.smarttvremote.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.smarttvremote.app.protocol.TvDeviceInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore by preferencesDataStore(name = "smart_tv_remote")

/**
 * Single source of truth for paired TVs, the last selected TV, and user
 * settings. Identities are not stored here; [com.smarttvremote.app.security.IdentityVault]
 * owns those encrypted files.
 */
class DeviceRepository(context: Context) {

    private val store = context.applicationContext.dataStore

    private val preferences: Flow<Preferences> = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val devices: Flow<List<PairedDevice>> = preferences.map { prefs ->
        DeviceJson.decode(prefs[KEY_DEVICES])
    }

    val settings: Flow<AppSettings> = preferences.map { prefs ->
        AppSettings(
            themeMode = ThemeMode.fromWire(prefs[KEY_THEME]),
            remoteLayout = RemoteLayout.fromWire(prefs[KEY_LAYOUT]),
            irRemoteMode = IrRemoteMode.fromWire(prefs[KEY_IR_MODE]),
            hapticsEnabled = prefs[KEY_HAPTICS] ?: true,
            autoReconnect = prefs[KEY_AUTO_RECONNECT] ?: true,
            showOtherDevices = prefs[KEY_SHOW_OTHER] ?: true,
            adbApprovedDeviceId = prefs[KEY_ADB_APPROVED] ?: "",
            micPromptDismissed = prefs[KEY_MIC_DISMISSED] ?: false,
            customShortcuts = AppShortcuts.decode(prefs[KEY_CUSTOM_SHORTCUTS]),
            irChannels = IrChannels.decode(prefs[KEY_IR_CHANNELS]),
        )
    }

    val lastDeviceId: Flow<String?> = preferences.map { it[KEY_LAST_DEVICE] }

    suspend fun findDevice(id: String): PairedDevice? =
        devices.first().firstOrNull { it.id == id }

    suspend fun upsert(device: PairedDevice) {
        store.edit { prefs ->
            val current = DeviceJson.decode(prefs[KEY_DEVICES])
            val index = current.indexOfFirst { it.id == device.id }
            val updated = if (index >= 0) {
                current.toMutableList().also { it[index] = device }
            } else {
                current + device
            }
            prefs[KEY_DEVICES] = DeviceJson.encode(updated.takeLast(MAX_DEVICES))
        }
    }

    suspend fun remove(id: String) {
        store.edit { prefs ->
            val current = DeviceJson.decode(prefs[KEY_DEVICES])
            prefs[KEY_DEVICES] = DeviceJson.encode(current.filterNot { it.id == id })
            if (prefs[KEY_LAST_DEVICE] == id) prefs.remove(KEY_LAST_DEVICE)
            if (prefs[KEY_ADB_APPROVED] == id) prefs.remove(KEY_ADB_APPROVED)
        }
    }

    suspend fun clearDevices() {
        store.edit { prefs ->
            prefs.remove(KEY_DEVICES)
            prefs.remove(KEY_LAST_DEVICE)
            prefs.remove(KEY_ADB_APPROVED)
        }
    }

    suspend fun setLastDeviceId(id: String?) {
        store.edit { prefs ->
            if (id == null) prefs.remove(KEY_LAST_DEVICE) else prefs[KEY_LAST_DEVICE] = id
        }
    }

    suspend fun updateAfterConnect(
        id: String,
        info: TvDeviceInfo,
        supportedFeatures: Int,
        now: Long = System.currentTimeMillis(),
    ) {
        store.edit { prefs ->
            val current = DeviceJson.decode(prefs[KEY_DEVICES])
            val updated = current.map { device ->
                if (device.id != id) device else device.copy(
                    model = info.model.ifBlank { device.model },
                    vendor = info.vendor.ifBlank { device.vendor },
                    osVersion = info.osVersion.ifBlank { device.osVersion },
                    packageName = info.packageName.ifBlank { device.packageName },
                    appVersion = info.appVersion.ifBlank { device.appVersion },
                    features = supportedFeatures,
                    lastConnectedAt = now,
                )
            }
            prefs[KEY_DEVICES] = DeviceJson.encode(updated)
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        store.edit { prefs ->
            val current = AppSettings(
                themeMode = ThemeMode.fromWire(prefs[KEY_THEME]),
                remoteLayout = RemoteLayout.fromWire(prefs[KEY_LAYOUT]),
                irRemoteMode = IrRemoteMode.fromWire(prefs[KEY_IR_MODE]),
                hapticsEnabled = prefs[KEY_HAPTICS] ?: true,
                autoReconnect = prefs[KEY_AUTO_RECONNECT] ?: true,
                showOtherDevices = prefs[KEY_SHOW_OTHER] ?: true,
                adbApprovedDeviceId = prefs[KEY_ADB_APPROVED] ?: "",
                micPromptDismissed = prefs[KEY_MIC_DISMISSED] ?: false,
                customShortcuts = AppShortcuts.decode(prefs[KEY_CUSTOM_SHORTCUTS]),
                irChannels = IrChannels.decode(prefs[KEY_IR_CHANNELS]),
            )
            val next = transform(current)
            prefs[KEY_THEME] = next.themeMode.wire
            prefs[KEY_LAYOUT] = next.remoteLayout.wire
            prefs[KEY_IR_MODE] = next.irRemoteMode.wire
            prefs[KEY_HAPTICS] = next.hapticsEnabled
            prefs[KEY_AUTO_RECONNECT] = next.autoReconnect
            prefs[KEY_SHOW_OTHER] = next.showOtherDevices
            if (next.adbApprovedDeviceId.isBlank()) prefs.remove(KEY_ADB_APPROVED)
            else prefs[KEY_ADB_APPROVED] = next.adbApprovedDeviceId
            prefs[KEY_MIC_DISMISSED] = next.micPromptDismissed
            prefs[KEY_CUSTOM_SHORTCUTS] = AppShortcuts.encode(next.customShortcuts)
            val channels = IrChannels.normalize(next.irChannels)
            if (channels.isEmpty()) prefs.remove(KEY_IR_CHANNELS)
            else prefs[KEY_IR_CHANNELS] = IrChannels.encode(channels)
        }
    }

    private companion object {
        const val MAX_DEVICES = 32
        val KEY_DEVICES = stringPreferencesKey("paired_devices_v1")
        val KEY_LAST_DEVICE = stringPreferencesKey("last_device_id")
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_LAYOUT = stringPreferencesKey("remote_layout")
        val KEY_IR_MODE = stringPreferencesKey("ir_remote_mode")
        val KEY_HAPTICS = booleanPreferencesKey("haptics_enabled")
        val KEY_AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val KEY_SHOW_OTHER = booleanPreferencesKey("show_other_devices")
        val KEY_ADB_APPROVED = stringPreferencesKey("adb_approved_device_id")
        val KEY_MIC_DISMISSED = booleanPreferencesKey("mic_prompt_dismissed")
        val KEY_CUSTOM_SHORTCUTS = stringPreferencesKey("custom_app_shortcuts")
        val KEY_IR_CHANNELS = stringPreferencesKey("ir_channels_v1")
    }
}
