package com.example.core.model

data class AppSettings(
    val autoReconnect: Boolean = true,
    /** Единая чувствительность тачпада (1.0 — сбалансированное значение по умолчанию). */
    val touchpadSensitivity: Float = 1.0f,
    val touchpadInvertDirection: Boolean = false,
    val hapticEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = false,
    val darkThemeEnabled: Boolean = true,
    /** Раз в сутки спрашивать у GitHub, не вышла ли новая версия. */
    val autoCheckUpdates: Boolean = true,
    /** Кнопки громкости телефона управляют громкостью ТВ, пока открыт пульт. */
    val volumeKeysControlTv: Boolean = true,
    /** Какой режим пульта открывать сразу: из виджета и при запуске приложения. */
    val defaultControlMode: ControlMode = ControlMode.CLASSIC_REMOTE
)
