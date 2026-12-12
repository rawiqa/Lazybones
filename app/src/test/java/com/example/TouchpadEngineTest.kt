package com.example

import com.example.core.model.RemoteCommand
import com.example.core.touchpad.TouchpadEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TouchpadEngineTest {

    private var now = 1_000L
    private fun engine() = TouchpadEngine { now }

    @Test
    fun cursor_tinyJitterProducesNoJump() {
        val e = engine()
        var sx = 0; var sy = 0
        repeat(5) { e.cursorMove(0.05f, -0.05f, 1.0f)?.let { (x, y) -> sx += x; sy += y } }
        assertTrue("jitter moved cursor too far: $sx,$sy", abs(sx) <= 1 && abs(sy) <= 1)
    }

    @Test
    fun cursor_movesInGestureDirectionAndKeepsRemainder() {
        val e = engine()
        var total = 0
        repeat(20) { e.cursorMove(1f, 0f, 1.0f)?.let { (x, _) -> total += x } }
        assertTrue("expected positive travel, got $total", total > 20)
    }

    @Test
    fun cursor_invertFlipsDirection() {
        val a = engine(); val b = engine()
        var pos = 0; var inv = 0
        repeat(10) {
            a.cursorMove(2f, 0f, 1f)?.let { pos += it.first }
            b.cursorMove(2f, 0f, 1f, invert = true)?.let { inv += it.first }
        }
        assertTrue(pos > 0 && inv < 0)
        assertTrue(abs(pos + inv) <= 2)
    }

    @Test
    fun cursor_accelerationIsBounded() {
        val slow = engine(); val fast = engine()
        var s = 0; var f = 0
        repeat(30) {
            slow.cursorMove(1f, 0f, 1f)?.let { s += it.first }
            fast.cursorMove(100f, 0f, 1f)?.let { f += it.first }
        }
        // Скорость выросла в 100 раз, перемещение — не более чем в ~100 * ACCEL_MAX раз
        assertTrue(f <= s * 100 * TouchpadEngine.ACCEL_MAX)
    }

    @Test
    fun cursor_resetDropsLeftovers() {
        val e = engine()
        e.cursorMove(0.2f, 0f, 1f)
        e.reset()
        assertNull(e.cursorMove(0f, 0f, 1f))
    }

    @Test
    fun focus_smallMovementDoesNothing() {
        val e = engine()
        assertNull(e.focusStep(3f, 0f, 1f))
        assertNull(e.focusStep(3f, 1f, 1f))
    }

    @Test
    fun focus_swipeRightGivesOneStepNotAFlood() {
        val e = engine()
        var steps = 0
        repeat(6) { // 6 * 6dp = 36dp, чуть больше одного шага
            now += 16
            if (e.focusStep(6f, 0f, 1f) == RemoteCommand.RIGHT) steps++
        }
        assertEquals(1, steps)
    }

    @Test
    fun focus_longSwipeRepeatsAtLimitedRate() {
        val e = engine()
        var steps = 0
        repeat(60) { // 360dp за ~1 сек
            now += 16
            if (e.focusStep(0f, 6f, 1f) == RemoteCommand.DOWN) steps++
        }
        assertTrue("steps=$steps", steps in 8..14)
    }

    @Test
    fun focus_axisIsLockedUntilGestureEnds() {
        val e = engine()
        // сначала явно вправо
        now += 100; e.focusStep(10f, 0f, 1f)
        // дальше дрожит вертикаль — шагов вниз быть не должно
        var down = 0
        repeat(20) { now += 100; if (e.focusStep(0f, 8f, 1f) == RemoteCommand.DOWN) down++ }
        assertEquals(0, down)
        // новый жест — ось свободна
        e.reset()
        var cmd: RemoteCommand? = null
        repeat(10) { now += 100; e.focusStep(0f, 8f, 1f)?.let { cmd = it } }
        assertEquals(RemoteCommand.DOWN, cmd)
    }

    @Test
    fun focus_leftoverFromPreviousSwipeDoesNotFireOnNextTouch() {
        val e = engine()
        now += 100; e.focusStep(25f, 0f, 1f) // почти шаг, не хватило
        e.reset()
        now += 100
        assertNull(e.focusStep(8f, 0f, 1f))
    }

    @Test
    fun focus_invertAndSensitivity() {
        val e = engine()
        now += 100
        assertEquals(RemoteCommand.LEFT, e.focusStep(40f, 0f, 1f, invert = true))
        val hi = engine(); val lo = engine()
        now += 100
        assertNotNull(hi.focusStep(18f, 0f, 2.0f)) // 18dp >= 30/2
        assertNull(lo.focusStep(18f, 0f, 0.5f))    // 18dp < 60
    }

    @Test
    fun scroll_stepsAfterThresholdAndRespectsInterval() {
        val e = engine()
        now += 200
        assertNull(e.scrollStep(20f))
        assertEquals(RemoteCommand.DOWN, e.scrollStep(20f))
        now += 10
        assertNull(e.scrollStep(60f)) // слишком рано
        now += 200
        e.reset()
        assertEquals(RemoteCommand.UP, e.scrollStep(-40f))
    }
}
