package com.example

import com.example.core.model.TvPlatform
import com.example.sensors.IrProtocolEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IrProtocolEncoderTest {

    @Test
    fun lgPowerSignal_uses38kHzNecAndStandardCode() {
        val signal = IrProtocolEncoder.powerSignalFor(TvPlatform.LG_WEBOS)
        assertNotNull(signal)
        signal!!
        assertEquals(38_000, signal.carrierFrequencyHz)
        // Header (2) + 32 bits * 2 + stop mark & space (2) = 68
        assertEquals(68, signal.patternMicros.size)
        // Standard NEC leader
        assertEquals(9000, signal.patternMicros[0])
        assertEquals(4500, signal.patternMicros[1])
        // First byte of 0x20DF10EF is 0x20 = 0010_0000 MSB-first -> bit 2 is 1 (1687us space)
        assertEquals(562, signal.patternMicros[2])  // bit 31 mark
        assertEquals(562, signal.patternMicros[3])  // bit 31 = 0
        assertEquals(562, signal.patternMicros[5])  // bit 30 = 0
        assertEquals(1687, signal.patternMicros[7]) // bit 29 = 1
        // Trailing stop mark
        assertEquals(562, signal.patternMicros[66])
    }

    @Test
    fun samsungPowerSignal_uses38kHzNecx2Leader() {
        val signal = IrProtocolEncoder.powerSignalFor(TvPlatform.SAMSUNG_TIZEN)
        assertNotNull(signal)
        signal!!
        assertEquals(38_000, signal.carrierFrequencyHz)
        assertEquals(68, signal.patternMicros.size)
        // Samsung NECx2 leader: 4500 / 4500
        assertEquals(4500, signal.patternMicros[0])
        assertEquals(4500, signal.patternMicros[1])
        // First byte of 0xE0E040BF is 0xE0 = 1110_0000 -> first three bits are 1
        assertEquals(1687, signal.patternMicros[3])
        assertEquals(1687, signal.patternMicros[5])
        assertEquals(1687, signal.patternMicros[7])
        assertEquals(562, signal.patternMicros[9])
    }

    @Test
    fun unknownPlatform_fallsBackToManufacturerHint() {
        assertNotNull(IrProtocolEncoder.powerSignalFor(TvPlatform.UNKNOWN, manufacturer = "LG Electronics"))
        assertNotNull(IrProtocolEncoder.powerSignalFor(TvPlatform.UNKNOWN, name = "Samsung QLED"))
        assertNull(IrProtocolEncoder.powerSignalFor(TvPlatform.ANDROID_TV, manufacturer = "Sony"))
    }
}
