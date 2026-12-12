package com.example.core.model

data class AppSettings(
    val autoReconnect: Boolean = true,
    val touchpadSensitivity: Float = 1.3f,
    val touchpadSpeed: Float = 1.2f,
    val touchpadInvertDirection: Boolean = false,
    val cursorSpeed: Float = 1.2f,
    val hapticEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = false,
    val darkThemeEnabled: Boolean = true
)
