package com.example.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class FeedbackManager(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        mgr?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    /**
     * Собственный короткий «щелчок». Системный playSoundEffect молчит, если на телефоне выключены
     * «звуки касания», поэтому генерируем звук сами и играем через звуковой канал уведомлений.
     */
    private val clickTrack: AudioTrack? = createClickTrack(light = true)
    private val clickTrackHeavy: AudioTrack? = createClickTrack(light = false)

    private fun createClickTrack(light: Boolean): AudioTrack? = runCatching {
        val rate = 44100
        val freq = if (light) 1900.0 else 1300.0
        val len = (rate * if (light) 0.022 else 0.034).toInt()
        val pcm = ShortArray(len) { i ->
            val t = i.toDouble() / rate
            (sin(2 * PI * freq * t) * exp(-t * 170.0) * 0.8 * Short.MAX_VALUE).toInt().toShort()
        }
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        track.write(pcm, 0, pcm.size)
        track
    }.getOrNull()

    private fun playClick(heavy: Boolean) {
        val track = (if (heavy) clickTrackHeavy else clickTrack) ?: return
        runCatching {
            track.stop()
            track.reloadStaticData()
            track.play()
        }
    }

    fun performTap(hapticEnabled: Boolean, soundEnabled: Boolean, heavy: Boolean = false) {
        if (hapticEnabled && vibrator?.hasVibrator() == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amp = if (heavy) 160 else 90
                val duration = if (heavy) 24L else 12L
                vibrator.vibrate(VibrationEffect.createOneShot(duration, amp))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (heavy) 24L else 12L)
            }
        }
        if (soundEnabled) playClick(heavy)
    }
}
