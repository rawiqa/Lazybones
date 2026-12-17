package com.example

import android.view.KeyEvent
import com.example.protocols.AndroidTvTextKeys
import com.example.protocols.KeyStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AndroidTvTextKeysTest {
    @Test fun lettersAndShift() {
        assertEquals(KeyStroke(KeyEvent.KEYCODE_A), AndroidTvTextKeys.strokeFor('a'))
        assertEquals(KeyStroke(KeyEvent.KEYCODE_E, true), AndroidTvTextKeys.strokeFor('E'))
        assertEquals(KeyStroke(KeyEvent.KEYCODE_5), AndroidTvTextKeys.strokeFor('5'))
    }

    @Test fun urlCharacters() {
        val plan = AndroidTvTextKeys.plan("https://iptvx.one/EPG")!!
        assertEquals(21, plan.size)
        assertEquals(KeyStroke(KeyEvent.KEYCODE_SEMICOLON, true), plan[5])
        assertEquals(KeyStroke(KeyEvent.KEYCODE_SLASH), plan[6])
        assertEquals(KeyStroke(KeyEvent.KEYCODE_PERIOD), plan[13])
    }

    @Test fun cyrillicHasNoPlan() {
        assertNull(AndroidTvTextKeys.plan("привет"))
        assertNull(AndroidTvTextKeys.plan("ab©"))
    }
}
