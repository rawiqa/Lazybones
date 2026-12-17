package com.example.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AppSettings
import com.example.core.model.ControlMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lazybones_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val TOUCHPAD_SENSITIVITY = floatPreferencesKey("touchpad_sensitivity_v2")
        val TOUCHPAD_INVERT = booleanPreferencesKey("touchpad_invert")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val SOUND_EFFECTS_ENABLED = booleanPreferencesKey("sound_effects_enabled")
        val DARK_THEME_ENABLED = booleanPreferencesKey("dark_theme_enabled")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val VOLUME_KEYS = booleanPreferencesKey("volume_keys_control_tv")
        val DEFAULT_MODE = androidx.datastore.preferences.core.stringPreferencesKey("default_control_mode")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            touchpadSensitivity = prefs[Keys.TOUCHPAD_SENSITIVITY] ?: 1.0f,
            touchpadInvertDirection = prefs[Keys.TOUCHPAD_INVERT] ?: false,
            hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
            soundEffectsEnabled = prefs[Keys.SOUND_EFFECTS_ENABLED] ?: false,
            darkThemeEnabled = prefs[Keys.DARK_THEME_ENABLED] ?: true,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            volumeKeysControlTv = prefs[Keys.VOLUME_KEYS] ?: true,
            defaultControlMode = ControlMode.entries.firstOrNull { it.name == prefs[Keys.DEFAULT_MODE] }
                ?: ControlMode.CLASSIC_REMOTE
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsDataStore.edit { prefs ->
            val current = AppSettings(
                autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
                touchpadSensitivity = prefs[Keys.TOUCHPAD_SENSITIVITY] ?: 1.0f,
                touchpadInvertDirection = prefs[Keys.TOUCHPAD_INVERT] ?: false,
                hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
                soundEffectsEnabled = prefs[Keys.SOUND_EFFECTS_ENABLED] ?: false,
                darkThemeEnabled = prefs[Keys.DARK_THEME_ENABLED] ?: true,
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            volumeKeysControlTv = prefs[Keys.VOLUME_KEYS] ?: true,
            defaultControlMode = ControlMode.entries.firstOrNull { it.name == prefs[Keys.DEFAULT_MODE] }
                ?: ControlMode.CLASSIC_REMOTE
            )
            val next = transform(current)
            prefs[Keys.AUTO_RECONNECT] = next.autoReconnect
            prefs[Keys.TOUCHPAD_SENSITIVITY] = next.touchpadSensitivity
            prefs[Keys.TOUCHPAD_INVERT] = next.touchpadInvertDirection
            prefs[Keys.HAPTIC_ENABLED] = next.hapticEnabled
            prefs[Keys.SOUND_EFFECTS_ENABLED] = next.soundEffectsEnabled
            prefs[Keys.DARK_THEME_ENABLED] = next.darkThemeEnabled
            prefs[Keys.AUTO_CHECK_UPDATES] = next.autoCheckUpdates
            prefs[Keys.VOLUME_KEYS] = next.volumeKeysControlTv
            prefs[Keys.DEFAULT_MODE] = next.defaultControlMode.name
        }
    }

    suspend fun resetToDefaults() {
        context.settingsDataStore.edit { it.clear() }
    }
}
