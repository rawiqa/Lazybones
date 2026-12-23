package com.example.protocols

import org.json.JSONObject

/** Разбор ответов LG webOS на ввод текста (ssap://com.webos.service.ime/...) и понятные сообщения. */
object LgImeLogic {

    /** null — ТВ принял команду; иначе текст ошибки для пользователя. */
    fun errorMessage(json: JSONObject, keyboardFocused: Boolean?): String? {
        val isErrorType = json.optString("type") == "error"
        val payload = json.optJSONObject("payload")
        val returnValueFalse = payload != null && payload.has("returnValue") && !payload.optBoolean("returnValue", true)
        if (!isErrorType && !returnValueFalse) return null

        val raw = listOf(
            json.optString("error"),
            payload?.optString("errorText").orEmpty(),
            payload?.optString("errorCode").orEmpty()
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        val low = raw.lowercase()

        return when {
            low.contains("401") || low.contains("permission") || low.contains("denied") ->
                "ТВ не дал приложению разрешение на ввод текста. Удалите этот ТВ в приложении и подключите заново, подтвердив запрос на экране ТВ."
            low.contains("404") || low.contains("no such service") || low.contains("not found") || low.contains("unknown") ->
                "Этот ТВ не поддерживает удалённый ввод текста (служба клавиатуры LG недоступна). Попробуйте вводить через экранную клавиатуру ТВ."
            keyboardFocused == false ->
                "На ТВ не открыто поле ввода. Откройте поле (нажмите OK на нём, чтобы появилась клавиатура) и повторите."
            else ->
                "ТВ не принял текст${if (raw.isNotBlank()) ": $raw" else ""}. Откройте поле ввода на ТВ и повторите."
        }
    }

    /** Фокус в поле ввода из ответа подписки registerRemoteKeyboard; null — в ответе этого нет. */
    fun keyboardFocus(json: JSONObject): Boolean? {
        val widget = json.optJSONObject("payload")?.optJSONObject("currentWidget") ?: return null
        return if (widget.has("focus")) widget.optBoolean("focus") else null
    }
}
