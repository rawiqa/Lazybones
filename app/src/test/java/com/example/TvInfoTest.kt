package com.example

import com.example.core.model.DiscoverySource
import com.example.core.model.TvDevice
import com.example.core.model.TvPlatform
import com.example.info.TvInfoLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TvInfoTest {
    private fun dev(maker: String, model: String, name: String = "TV") = TvDevice(
        id = "1", name = name, manufacturer = maker, modelName = model, ipAddress = "192.168.0.5",
        port = 6466, platform = TvPlatform.ANDROID_TV, discoverySource = DiscoverySource.MDNS
    )

    @Test fun titleCombinesMakerAndModel() {
        assertEquals("Haier S2 Pro", TvInfoLogic.title(dev("Haier", "S2 Pro")))
    }

    @Test fun titleDoesNotDuplicateMaker() {
        assertEquals("Samsung QE55", TvInfoLogic.title(dev("Samsung", "Samsung QE55")))
    }

    @Test fun titleIgnoresPlatformNameAsMaker() {
        assertEquals("MiTV-MZTU1", TvInfoLogic.title(dev("Android TV / Google TV", "MiTV-MZTU1")))
        assertEquals("MiTV-MZTU1", TvInfoLogic.title(dev("Google / Android TV", "MiTV-MZTU1")))
    }

    @Test fun titleFallsBackToName() {
        assertEquals("Гостиная", TvInfoLogic.title(dev("", "", name = "Гостиная")))
        assertEquals("Haier", TvInfoLogic.title(dev("Haier", "")))
    }

    @Test fun parsesSamsungApi() {
        val j = """{"device":{"modelName":"UE50AU7100","firmwareVersion":"T-KTMAKUC-1234","networkType":"wireless"}}"""
        val i = TvInfoLogic.parseSamsung(j)!!
        assertEquals("UE50AU7100", i.model)
        assertEquals("T-KTMAKUC-1234", i.firmware)
        assertEquals("Wi-Fi", TvInfoLogic.networkLabel(i.networkType))
        assertEquals("Кабель (Ethernet)", TvInfoLogic.networkLabel("wired"))
    }

    @Test fun badJsonGivesNull() {
        assertNull(TvInfoLogic.parseSamsung("not json"))
        assertNull(TvInfoLogic.parseSamsung("""{"x":1}"""))
    }

    @Test fun networkUnknownIsGeneric() {
        assertEquals("Локальная сеть", TvInfoLogic.networkLabel(null))
    }

    @Test fun pingIsMedian() {
        assertNull(TvInfoLogic.smoothPing(emptyList()))
        assertEquals(12, TvInfoLogic.smoothPing(listOf(10, 400, 12, 11, 13)))
    }
}
