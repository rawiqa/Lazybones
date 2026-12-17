package com.example.protocols

import android.view.KeyEvent

/** Одно нажатие «как на клавиатуре»: код клавиши и нужен ли Shift. */
data class KeyStroke(val keyCode: Int, val shift: Boolean = false)

/**
 * Запасной способ ввода текста на Android TV: если ТВ не объявил поле ввода (IME),
 * печатаем символы обычными нажатиями клавиш. Работает для латиницы, цифр и знаков URL.
 */
object AndroidTvTextKeys {

    private val plain = mapOf(
        ' ' to KeyEvent.KEYCODE_SPACE, '.' to KeyEvent.KEYCODE_PERIOD, ',' to KeyEvent.KEYCODE_COMMA,
        '/' to KeyEvent.KEYCODE_SLASH, '-' to KeyEvent.KEYCODE_MINUS, '=' to KeyEvent.KEYCODE_EQUALS,
        ';' to KeyEvent.KEYCODE_SEMICOLON, '\'' to KeyEvent.KEYCODE_APOSTROPHE,
        '[' to KeyEvent.KEYCODE_LEFT_BRACKET, ']' to KeyEvent.KEYCODE_RIGHT_BRACKET,
        '\\' to KeyEvent.KEYCODE_BACKSLASH, '`' to KeyEvent.KEYCODE_GRAVE,
        '@' to KeyEvent.KEYCODE_AT, '#' to KeyEvent.KEYCODE_POUND, '*' to KeyEvent.KEYCODE_STAR,
        '+' to KeyEvent.KEYCODE_PLUS
    )

    private val shifted = mapOf(
        ':' to KeyEvent.KEYCODE_SEMICOLON, '_' to KeyEvent.KEYCODE_MINUS, '?' to KeyEvent.KEYCODE_SLASH,
        '"' to KeyEvent.KEYCODE_APOSTROPHE, '<' to KeyEvent.KEYCODE_COMMA, '>' to KeyEvent.KEYCODE_PERIOD,
        '~' to KeyEvent.KEYCODE_GRAVE, '{' to KeyEvent.KEYCODE_LEFT_BRACKET,
        '}' to KeyEvent.KEYCODE_RIGHT_BRACKET, '|' to KeyEvent.KEYCODE_BACKSLASH,
        '!' to KeyEvent.KEYCODE_1, '%' to KeyEvent.KEYCODE_5, '^' to KeyEvent.KEYCODE_6,
        '&' to KeyEvent.KEYCODE_7, '(' to KeyEvent.KEYCODE_9, ')' to KeyEvent.KEYCODE_0,
        '$' to KeyEvent.KEYCODE_4
    )

    fun strokeFor(c: Char): KeyStroke? = when (c) {
        in 'a'..'z' -> KeyStroke(KeyEvent.KEYCODE_A + (c - 'a'))
        in 'A'..'Z' -> KeyStroke(KeyEvent.KEYCODE_A + (c - 'A'), shift = true)
        in '0'..'9' -> KeyStroke(KeyEvent.KEYCODE_0 + (c - '0'))
        else -> plain[c]?.let { KeyStroke(it) } ?: shifted[c]?.let { KeyStroke(it, shift = true) }
    }

    /** null, если в тексте есть символ без клавиши (например, кириллица). */
    fun plan(text: String): List<KeyStroke>? {
        val out = ArrayList<KeyStroke>(text.length)
        for (c in text) out.add(strokeFor(c) ?: return null)
        return out
    }
}
