package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import com.example.storage.LazybonesDatabase
import com.example.storage.SettingsDataStore
import com.example.storage.TvRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appName_isLazybones() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Lazybones", appName)
    }

    @Test
    fun roomAndSettingsPersistence_saveRetrieveDelete() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LazybonesDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = TvRepository(db.savedTvDao())

        val tv = TvDevice(
            id = "LG_WEBOS_192.168.1.50",
            name = "LG OLED Living Room",
            manufacturer = "LG Electronics",
            ipAddress = "192.168.1.50",
            port = 3000,
            platform = TvPlatform.LG_WEBOS,
            pairingToken = "client-key-123"
        )
        repo.saveConnectedTv(tv)
        val saved = repo.savedTvs.first()
        assertEquals(1, saved.size)
        assertEquals("client-key-123", saved.first().pairingToken)

        repo.removeTv(tv.id)
        assertTrue(repo.savedTvs.first().isEmpty())
        db.close()

        val settingsStore = SettingsDataStore(context)
        settingsStore.update { it.copy(autoReconnect = false, touchpadSensitivity = 2.0f) }
        val updated = settingsStore.settings.first()
        assertFalse(updated.autoReconnect)
        assertEquals(2.0f, updated.touchpadSensitivity, 0.01f)
        settingsStore.resetToDefaults()
        assertTrue(settingsStore.settings.first().autoReconnect)
    }

    @Test
    fun navigationAndInstantModeSwitching_worksWithoutCrash() {
        composeRule.waitForIdle()

        // Home screen mode cards & connect button visible
        composeRule.onNodeWithTag("home_connect_tv_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_mode_classic_card").assertIsDisplayed()
        composeRule.onNodeWithTag("home_mode_touchpad_card").assertIsDisplayed()

        // Open Classic Remote
        composeRule.onNodeWithTag("home_mode_classic_card").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_dpad_ok").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_power").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_toggle_numpad").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("btn_digit_5").assertIsDisplayed()

        // Instant switch to Touchpad
        composeRule.onNodeWithTag("mode_tab_touchpad").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("touchpad_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("touchpad_btn_ok").assertIsDisplayed()

        // Back to Home and open Settings
        composeRule.onNodeWithTag("touchpad_back_home_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_auto_reconnect").assertIsDisplayed()
    }
}
