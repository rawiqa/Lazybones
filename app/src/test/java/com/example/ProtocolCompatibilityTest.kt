package com.example

import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.RemoteCommand
import com.example.core.model.TvPlatform
import com.example.protocols.AndroidTvKeyStore
import com.example.protocols.AndroidTvRemoteAdapter
import com.example.protocols.LgWebOsAdapter
import com.example.protocols.SamsungTizenAdapter
import com.example.protocols.TvAdapterFactory
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Проверяет таблицу совместимости из README: возможности и раскладку кнопок по платформам. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProtocolCompatibilityTest {

    private val client = OkHttpClient()
    private val androidTv get() = AndroidTvRemoteAdapter(AndroidTvKeyStore(context = null))
    private val samsung get() = SamsungTizenAdapter(client)
    private val lg get() = LgWebOsAdapter(client)

    @Test
    fun defaultPorts_matchDocumentation() {
        assertEquals(6466, TvPlatform.ANDROID_TV.defaultPort)
        assertEquals(3000, TvPlatform.LG_WEBOS.defaultPort)
        assertEquals(8002, TvPlatform.SAMSUNG_TIZEN.defaultPort)
        assertEquals(6466, AndroidTvRemoteAdapter.REMOTE_PORT)
        assertEquals(6467, AndroidTvRemoteAdapter.PAIRING_PORT)
    }

    @Test
    fun androidTv_capabilities() {
        val c = androidTv.capabilities
        assertTrue(c.supportsDpad && c.supportsVolume && c.supportsPower && c.supportsNumericKeys)
        assertTrue(c.requiresPairing)
        assertFalse("Android TV Remote v2 не поддерживает аппаратный курсор", c.supportsHardwareCursor)
        assertFalse(c.supportsScroll)
        assertNotNull("Для тачпада нужно пояснение про навигацию фокусом", c.cursorLimitationNote)
    }

    @Test
    fun samsung_capabilities() {
        val c = samsung.capabilities
        assertTrue(c.supportsHardwareCursor)
        assertFalse(c.supportsScroll)
        assertTrue(c.supportsVoiceAssistKey)
        assertTrue(c.supportsTextInput)
    }

    @Test
    fun lg_capabilities() {
        val c = lg.capabilities
        assertTrue(c.supportsHardwareCursor)
        assertTrue(c.supportsScroll)
        assertFalse(c.supportsVoiceAssistKey)
        assertNotNull(c.voiceLimitationNote)
    }

    @Test
    fun everyPlatformSupportsBasicRemoteFeatures() {
        listOf(androidTv.capabilities, samsung.capabilities, lg.capabilities).forEach {
            assertTrue(it.platformName, it.supportsDpad && it.supportsVolume && it.supportsChannels && it.supportsMediaControls)
        }
    }

    @Test
    fun androidTv_everyCommandHasKeyCode() {
        val adapter = androidTv
        RemoteCommand.entries.forEach { assertNotNull("Нет кода для $it", adapter.mapCommandToKeyCode(it)) }
        assertEquals(KeyEvent.KEYCODE_DPAD_CENTER, adapter.mapCommandToKeyCode(RemoteCommand.OK))
        assertEquals(KeyEvent.KEYCODE_VOLUME_UP, adapter.mapCommandToKeyCode(RemoteCommand.VOL_UP))
        assertEquals(KeyEvent.KEYCODE_HOME, adapter.mapCommandToKeyCode(RemoteCommand.HOME))
    }

    @Test
    fun androidTv_digitsMapInOrder() {
        val adapter = androidTv
        val digits = RemoteCommand.entries.filter { it.name.startsWith("DIGIT_") }
        assertEquals(10, digits.size)
        digits.forEach { cmd ->
            val n = cmd.name.removePrefix("DIGIT_").toInt()
            assertEquals(KeyEvent.KEYCODE_0 + n, adapter.mapCommandToKeyCode(cmd))
        }
    }

    @Test
    fun samsung_everyCommandHasKey_andDigitsMatch() {
        val adapter = samsung
        RemoteCommand.entries.forEach { assertNotNull("Нет ключа для $it", adapter.mapCommandToSamsungKey(it)) }
        assertEquals("KEY_ENTER", adapter.mapCommandToSamsungKey(RemoteCommand.OK))
        assertEquals("KEY_RETURN", adapter.mapCommandToSamsungKey(RemoteCommand.BACK))
        assertEquals("KEY_VOLUP", adapter.mapCommandToSamsungKey(RemoteCommand.VOL_UP))
        RemoteCommand.entries.filter { it.name.startsWith("DIGIT_") }.forEach {
            assertEquals("KEY_${it.name.removePrefix("DIGIT_")}", adapter.mapCommandToSamsungKey(it))
        }
    }

    @Test
    fun factory_createsAdapterForEachPlatform() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val factory = TvAdapterFactory(context, client, AndroidTvKeyStore(context = null))
        assertTrue(factory.create(TvPlatform.ANDROID_TV) is AndroidTvRemoteAdapter)
        assertTrue(factory.create(TvPlatform.SAMSUNG_TIZEN) is SamsungTizenAdapter)
        assertTrue(factory.create(TvPlatform.LG_WEBOS) is LgWebOsAdapter)
        assertTrue(factory.create(TvPlatform.UNKNOWN) is AndroidTvRemoteAdapter)
    }
}
