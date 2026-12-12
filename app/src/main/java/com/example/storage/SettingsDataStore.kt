package com.example.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lazybones_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val TOUCHPAD_SENSITIVITY = floatPreferencesKey("touchpad_sensitivity")
        val TOUCHPAD_SPEED = floatPreferencesKey("touchpad_speed")
        val TOUCHPAD_INVERT = booleanPreferencesKey("touchpad_invert")
        val CURSOR_SPEED = floatPreferencesKey("cursor_speed")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val SOUND_EFFECTS_ENABLED = booleanPreferencesKey("sound_effects_enabled")
        val DARK_THEME_ENABLED = booleanPreferencesKey("dark_theme_enabled")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            touchpadSensitivity = prefs[Keys.TOUCHPAD_SENSITIVITY] ?: 1.3f,
            touchpadSpeed = prefs[Keys.TOUCHPAD_SPEED] ?: 1.2f,
            touchpadInvertDirection = prefs[Keys.TOUCHPAD_INVERT] ?: false,
            cursorSpeed = prefs[Keys.CURSOR_SPEED] ?: 1.2f,
            hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
            soundEffectsEnabled = prefs[Keys.SOUND_EFFECTS_ENABLED] ?: false,
            darkThemeEnabled = prefs[Keys.DARK_THEME_ENABLED] ?: true
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsDataStore.edit { prefs ->
            val current = AppSettings(
                autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
                            touchpadSensitivity = prefs[Keys.TOUCHPAD_SENSITIVITY] ?: 1.3f,
                touchpadSpeed = prefs[Keys.TOUCHPAD_SPEED] ?: 1.2f,
                touchpadInvertDirection = prefs[Keys.TOUCHPAD_INVERT] ?: false,
                cursorSpeed = prefs[Keys.CURSOR_SPEED] ?: 1.2f,
                hapticEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
                soundEffectsEnabled = prefs[Keys.SOUND_EFFECTS_ENABLED] ?: false,
                darkThemeEnabled = prefs[Keys.DARK_THEME_ENABLED] ?: true
            )
            val next = transform(current)
            prefs[Keys.AUTO_RECONNECT] = next.autoReconnect
            prefs[Keys.TOUCHPAD_SENSITIVITY] = next.touchpadSensitivity
            prefs[Keys.TOUCHPAD_SPEED] = next.touchpadSpeed
            prefs[Keys.TOUCHPAD_INVERT] = next.touchpadInvertDirection
            prefs[Keys.CURSOR_SPEED] = next.cursorSpeed
            prefs[Keys.HAPTIC_ENABLED] = next.hapticEnabled
            prefs[Keys.SOUND_EFFECTS_ENABLED] = next.soundEffectsEnabled
            prefs[Keys.DARK_THEME_ENABLED] = next.darkThemeEnabled
        }
    }

    suspend fun resetToDefaults() {
        context.settingsDataStore.edit { it.clear() }
    }
}
