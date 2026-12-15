package com.example.sensors

import android.content.Context
import android.hardware.ConsumerIrManager
import android.util.Log
import com.example.core.model.TvPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure-JVM IR signal encoder (durations in microseconds for Android ConsumerIrManager).
 */
object IrProtocolEncoder {

    const val CARRIER_38_KHZ = 38_000

    /** LG TV universal NEC Power Toggle (address 0x04, command 0x08 -> MSB-first 0x20DF10EF). */
    const val LG_POWER_TOGGLE_NEC: Long = 0x20DF10EFL

    /** Samsung TV universal NECx2 Power Toggle (address 0x07, command 0x02 -> MSB-first 0xE0E040BF). */
    const val SAMSUNG_POWER_TOGGLE_NECX2: Long = 0xE0E040BFL

    data class IrSignal(
        val carrierFrequencyHz: Int,
        val patternMicros: IntArray
    )

    /**
     * Encodes a 32-bit NEC frame (9000us mark, 4500us space, 32 MSB-first bits, 562us stop mark).
     */
    fun encodeNec(code32: Long): IrSignal {
        return encodeNecFamily(
            code32 = code32,
            headerMark = 9000,
            headerSpace = 4500
        )
    }

    /**
     * Encodes a 32-bit Samsung NECx2 frame (4500us mark, 4500us space, 32 MSB-first bits, 562us stop mark).
     */
    fun encodeSamsungNecx2(code32: Long): IrSignal {
        return encodeNecFamily(
            code32 = code32,
            headerMark = 4500,
            headerSpace = 4500
        )
    }

    private fun encodeNecFamily(code32: Long, headerMark: Int, headerSpace: Int): IrSignal {
        val pattern = IntArray(2 + 32 * 2 + 2)
        var idx = 0
        pattern[idx++] = headerMark
        pattern[idx++] = headerSpace
        for (bit in 31 downTo 0) {
            val isOne = ((code32 ushr bit) and 1L) == 1L
            pattern[idx++] = 562
            pattern[idx++] = if (isOne) 1687 else 562
        }
        pattern[idx++] = 562
        pattern[idx] = 40_000
        return IrSignal(CARRIER_38_KHZ, pattern)
    }

    /**
     * Resolves an IR Power Toggle signal for the given TV platform / manufacturer metadata.
     */
    fun powerSignalFor(platform: TvPlatform, manufacturer: String = "", name: String = ""): IrSignal? {
        return when (platform) {
            TvPlatform.LG_WEBOS -> encodeNec(LG_POWER_TOGGLE_NEC)
            TvPlatform.SAMSUNG_TIZEN -> encodeSamsungNecx2(SAMSUNG_POWER_TOGGLE_NECX2)
            TvPlatform.ANDROID_TV, TvPlatform.UNKNOWN -> {
                val hint = "$manufacturer $name".lowercase()
                when {
                    "lg" in hint || "webos" in hint -> encodeNec(LG_POWER_TOGGLE_NEC)
                    "samsung" in hint || "tizen" in hint -> encodeSamsungNecx2(SAMSUNG_POWER_TOGGLE_NECX2)
                    else -> null
                }
            }
        }
    }
}

/**
 * Wrapper over Android's [ConsumerIrManager] to transmit IR commands on devices with a hardware IR blaster.
 */
class IrBlasterController(context: Context) {

    private val irManager: ConsumerIrManager? =
        context.applicationContext.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

    val hasIrEmitter: Boolean
        get() = runCatching { irManager?.hasIrEmitter() == true }.getOrDefault(false)

    suspend fun sendPowerToggle(
        platform: TvPlatform,
        manufacturer: String = "",
        name: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val manager = irManager ?: return@withContext false
        if (!hasIrEmitter) return@withContext false
        val signal = IrProtocolEncoder.powerSignalFor(platform, manufacturer, name)
            ?: return@withContext false
        runCatching {
            manager.transmit(signal.carrierFrequencyHz, signal.patternMicros)
            Log.d(TAG, "IR power sent for platform=$platform freq=${signal.carrierFrequencyHz}Hz len=${signal.patternMicros.size}")
            true
        }.onFailure { err ->
            Log.w(TAG, "IR transmit failed: ${err.message}", err)
        }.getOrDefault(false)
    }

    companion object {
        private const val TAG = "LazybonesIR"
    }
}
