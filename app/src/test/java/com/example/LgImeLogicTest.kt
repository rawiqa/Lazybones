package com.example

import com.example.protocols.LgImeLogic
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LgImeLogicTest {
    private fun j(s: String) = JSONObject(s)

    @Test fun successIsNull() {
        assertNull(LgImeLogic.errorMessage(j("""{"type":"response","id":"ime_1","payload":{"returnValue":true}}"""), true))
        assertNull(LgImeLogic.errorMessage(j("""{"type":"response","id":"ime_1","payload":{}}"""), null))
    }

    @Test fun permissionErrorSaysRepair() {
        val m = LgImeLogic.errorMessage(j("""{"type":"error","id":"ime_1","error":"401 insufficient permissions","payload":{}}"""), null)!!
        assertTrue(m.contains("разрешение"))
    }

    @Test fun missingServiceExplained() {
        val m = LgImeLogic.errorMessage(j("""{"type":"error","id":"ime_1","error":"404 no such service or method","payload":{}}"""), null)!!
        assertTrue(m.contains("не поддерживает"))
    }

    @Test fun noFocusHint() {
        val m = LgImeLogic.errorMessage(j("""{"type":"response","payload":{"returnValue":false,"errorText":"x"}}"""), false)!!
        assertTrue(m.contains("не открыто поле ввода"))
    }

    @Test fun genericKeepsRawText() {
        val m = LgImeLogic.errorMessage(j("""{"type":"response","payload":{"returnValue":false,"errorText":"boom"}}"""), true)!!
        assertTrue(m.contains("boom"))
    }

    @Test fun keyboardFocusParsing() {
        assertEquals(true, LgImeLogic.keyboardFocus(j("""{"payload":{"currentWidget":{"focus":true}}}""")))
        assertEquals(false, LgImeLogic.keyboardFocus(j("""{"payload":{"currentWidget":{"focus":false}}}""")))
        assertNull(LgImeLogic.keyboardFocus(j("""{"payload":{"returnValue":true}}""")))
    }
}
