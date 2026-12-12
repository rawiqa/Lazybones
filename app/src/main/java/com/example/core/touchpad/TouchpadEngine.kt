package com.example.core.touchpad

import com.example.core.model.RemoteCommand
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Чистая (без Android) логика тачпада. Все входные смещения — в dp, поэтому поведение
 * одинаково на экранах с разной плотностью.
 *
 *  - курсор: сглаживание (EMA), мягкое ускорение, перенос дробного остатка;
 *  - навигация фокусом: порог в dp, перенос остатка, блокировка оси, ограничение частоты;
 *  - прокрутка: то же самое для вертикали.
 *
 * Вызывать [reset] в начале каждого касания, чтобы остатки прошлого жеста не "выстреливали".
 */
class TouchpadEngine(private val clock: () -> Long = System::currentTimeMillis) {

    companion object {
        const val DEFAULT_SENSITIVITY = 1.0f
        const val MIN_SENSITIVITY = 0.5f
        const val MAX_SENSITIVITY = 2.0f

        /** ТВ-пикселей курсора на 1 dp движения пальца при чувствительности 1.0. */
        internal const val CURSOR_GAIN = 3.2f
        internal const val SMOOTHING = 0.6f
        internal const val ACCEL_PER_DP = 0.06f
        internal const val ACCEL_MAX = 1.8f

        /** Сколько dp нужно пройти пальцем на один шаг D-Pad при чувствительности 1.0. */
        internal const val STEP_DP = 30f
        internal const val AXIS_LOCK_DP = 6f
        internal const val MIN_STEP_INTERVAL_MS = 80L
        internal const val SCROLL_STEP_DP = 36f
        internal const val SCROLL_MIN_INTERVAL_MS = 110L
    }

    private var smoothX = 0f
    private var smoothY = 0f
    private var remX = 0f
    private var remY = 0f

    private var navX = 0f
    private var navY = 0f
    private var lockedAxis = Axis.NONE
    private var lastStepMs = 0L

    private var scrollAcc = 0f
    private var lastScrollMs = 0L

    private enum class Axis { NONE, X, Y }

    fun reset() {
        smoothX = 0f; smoothY = 0f; remX = 0f; remY = 0f
        navX = 0f; navY = 0f; lockedAxis = Axis.NONE
        scrollAcc = 0f
    }

    /** Смещение курсора в целых пикселях ТВ или null, если пока двигать нечего. */
    fun cursorMove(dxDp: Float, dyDp: Float, sensitivity: Float, invert: Boolean = false): Pair<Int, Int>? {
        val sign = if (invert) -1f else 1f
        smoothX += (dxDp - smoothX) * SMOOTHING
        smoothY += (dyDp - smoothY) * SMOOTHING

        val speed = kotlin.math.hypot(smoothX, smoothY)
        val accel = min(1f + speed * ACCEL_PER_DP, ACCEL_MAX)
        val gain = CURSOR_GAIN * sensitivity.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY) * accel * sign

        remX += smoothX * gain
        remY += smoothY * gain
        val ix = remX.roundToInt()
        val iy = remY.roundToInt()
        if (ix == 0 && iy == 0) return null
        remX -= ix
        remY -= iy
        return ix to iy
    }

    /** Команда D-Pad для режима «навигация фокусом» или null. */
    fun focusStep(dxDp: Float, dyDp: Float, sensitivity: Float, invert: Boolean = false): RemoteCommand? {
        val sign = if (invert) -1f else 1f
        navX += dxDp * sign
        navY += dyDp * sign

        if (lockedAxis == Axis.NONE) {
            val ax = abs(navX)
            val ay = abs(navY)
            if (maxOf(ax, ay) < AXIS_LOCK_DP) return null
            lockedAxis = if (ax >= ay) Axis.X else Axis.Y
        }

        val step = STEP_DP / sensitivity.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY)
        val now = clock()
        val value = if (lockedAxis == Axis.X) navX else navY
        if (abs(value) < step) return null
        if (now - lastStepMs < MIN_STEP_INTERVAL_MS) return null

        // Остаток переносим, но не копим больше одного шага — чтобы не было "очереди" кликов.
        val rest = (abs(value) - step).coerceAtMost(step * 0.5f) * if (value > 0) 1f else -1f
        val cmd = if (lockedAxis == Axis.X) {
            navX = rest; navY = 0f
            if (value > 0) RemoteCommand.RIGHT else RemoteCommand.LEFT
        } else {
            navY = rest; navX = 0f
            if (value > 0) RemoteCommand.DOWN else RemoteCommand.UP
        }
        lastStepMs = now
        return cmd
    }

    /** Шаг прокрутки (вертикаль) для устройств без аппаратного скролла. */
    fun scrollStep(dyDp: Float, invert: Boolean = false): RemoteCommand? {
        scrollAcc += dyDp * if (invert) -1f else 1f
        if (abs(scrollAcc) < SCROLL_STEP_DP) return null
        val now = clock()
        if (now - lastScrollMs < SCROLL_MIN_INTERVAL_MS) return null
        val cmd = if (scrollAcc > 0) RemoteCommand.DOWN else RemoteCommand.UP
        scrollAcc = 0f
        lastScrollMs = now
        return cmd
    }
}
