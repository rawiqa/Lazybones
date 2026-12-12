package com.example.protocols

/**
 * Сообщения ввода текста (IME) протокола Android TV Remote v2.
 * Номера полей — из remotemessage.proto:
 *  RemoteMessage: ime_key_inject = 20, ime_batch_edit = 21, ime_show_request = 22.
 */
internal object AndroidTvIme {
    const val MSG_IME_KEY_INJECT = 20
    const val MSG_IME_BATCH_EDIT = 21
    const val MSG_IME_SHOW_REQUEST = 22

    /** Счётчики, которые ТВ присылает при фокусе на поле ввода. null — в сообщении их не было. */
    data class Counters(val imeCounter: Int?, val fieldCounter: Int?)

    /** RemoteImeKeyInject { app_info = 1 { counter = 1 }, text_field_status = 2 { counter_field = 1 } } */
    fun parseKeyInject(bytes: ByteArray): Counters {
        val sub = ProtoWire.decodeFields(bytes)
        val ime = sub.firstOrNull { it.number == 1 }?.let { app ->
            ProtoWire.decodeFields(app.bytes).firstOrNull { it.number == 1 }?.varint?.toInt()
        }
        val field = sub.firstOrNull { it.number == 2 }?.let { st ->
            ProtoWire.decodeFields(st.bytes).firstOrNull { it.number == 1 }?.varint?.toInt()
        }
        return Counters(ime, field)
    }

    /** RemoteImeShowRequest { remote_text_field_status = 2 { counter_field = 1 } } */
    fun parseShowRequest(bytes: ByteArray): Counters = Counters(null, parseKeyInject(bytes).fieldCounter)

    /**
     * RemoteMessage { remote_ime_batch_edit = 21 {
     *   ime_counter = 1, field_counter = 2,
     *   edit_info = 3 { insert = 1, text_field_status = 2 { start = 1, end = 2, value = 3 } } } }
     */
    fun buildBatchEdit(imeCounter: Int, fieldCounter: Int, text: String): ByteArray =
        ProtoWire.Writer().apply {
            writeMessageField(MSG_IME_BATCH_EDIT) {
                writeInt32Field(1, imeCounter)
                writeInt32Field(2, fieldCounter)
                writeMessageField(3) {
                    writeInt32Field(1, 1) // insert
                    writeMessageField(2) {
                        writeInt32Field(1, text.length)
                        writeInt32Field(2, text.length)
                        writeStringField(3, text)
                    }
                }
            }
        }.toByteArray()
}
