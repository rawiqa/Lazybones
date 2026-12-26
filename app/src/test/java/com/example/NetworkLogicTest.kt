package com.example

import com.example.core.model.TvPlatform
import com.example.discovery.NetworkLogic
import com.example.discovery.TvPorts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkLogicTest {

    @Test
    fun platformForPorts_detectsByOpenPorts() {
        assertEquals(TvPlatform.ANDROID_TV, NetworkLogic.platformForPorts(setOf(6467)))
        assertEquals(TvPlatform.ANDROID_TV, NetworkLogic.platformForPorts(setOf(6466, 8009)))
        assertEquals(TvPlatform.SAMSUNG_TIZEN, NetworkLogic.platformForPorts(setOf(8002)))
        assertEquals(TvPlatform.LG_WEBOS, NetworkLogic.platformForPorts(setOf(3000)))
        assertNull(NetworkLogic.platformForPorts(emptySet()))
        // ADB и Cast сами по себе не дают управлять пультом
        assertNull(NetworkLogic.platformForPorts(setOf(5555, 8008, 8009)))
    }

    @Test
    fun tvFromPorts_buildsDevice() {
        val tv = NetworkLogic.tvFromPorts("192.168.0.23", setOf(6466, 6467))
        assertNotNull(tv)
        assertEquals(6466, tv!!.port)
        assertEquals(TvPlatform.ANDROID_TV, tv.platform)
        assertEquals("192.168.0.23", tv.ipAddress)
        assertNull(NetworkLogic.tvFromPorts("192.168.0.9", setOf(5555)))
        assertEquals(8001, NetworkLogic.tvFromPorts("10.0.0.5", setOf(8001))!!.port)
    }

    @Test
    fun subnetHosts_excludesPhoneAndCovers254() {
        val hosts = NetworkLogic.subnetHosts("192.168.0.50")
        assertEquals(253, hosts.size)
        assertFalse("192.168.0.50" in hosts)
        assertTrue("192.168.0.23" in hosts)
        assertTrue("192.168.0.1" in hosts && "192.168.0.254" in hosts)
        assertTrue(NetworkLogic.subnetHosts("not-an-ip").isEmpty())
    }

    @Test
    fun sameSubnet24() {
        assertTrue(NetworkLogic.sameSubnet24("192.168.0.5", "192.168.0.23"))
        assertFalse(NetworkLogic.sameSubnet24("192.168.1.5", "192.168.0.23"))
        assertFalse(NetworkLogic.sameSubnet24("bad", "192.168.0.23"))
    }

    @Test
    fun failureMessage_noPorts_mentionsRealCauses() {
        val msg = NetworkLogic.manualProbeFailure("192.168.0.23", TvPlatform.ANDROID_TV, emptySet(), "192.168.0.50")
        assertTrue(msg.contains("не отвечает"))
        assertTrue(msg.contains("изоляци"))
        assertFalse(msg.contains("разных подсетях"))
    }

    @Test
    fun failureMessage_differentSubnet_isReported() {
        val msg = NetworkLogic.manualProbeFailure("192.168.0.23", null, emptySet(), "192.168.1.50")
        assertTrue(msg.contains("разных подсетях"))
    }

    @Test
    fun failureMessage_androidWithoutRemoteService_isExplained() {
        val msg = NetworkLogic.manualProbeFailure("192.168.0.23", TvPlatform.ANDROID_TV, setOf(5555, 8009), "192.168.0.50")
        assertTrue(msg.contains("5555 (ADB)"))
        assertTrue(msg.contains("8009 (Google Cast)"))
        assertTrue(msg.contains("6466/6467"))
    }

    @Test
    fun ownAddress_isDetected() {
        assertTrue(NetworkLogic.isOwnAddress("192.168.0.23", "192.168.0.23"))
        assertTrue(NetworkLogic.isOwnAddress(" 192.168.0.23 ", "192.168.0.23"))
        assertFalse(NetworkLogic.isOwnAddress("192.168.0.24", "192.168.0.23"))
        assertFalse(NetworkLogic.isOwnAddress("192.168.0.23", null))
        assertTrue(NetworkLogic.ownAddressMessage("192.168.0.23").contains("телефона"))
    }

    @Test
    fun failureMessage_wrongPlatformChosen() {
        val msg = NetworkLogic.manualProbeFailure("192.168.0.23", TvPlatform.LG_WEBOS, setOf(6466), null)
        assertTrue(msg.contains("Автоопределение"))
    }

    @Test
    fun isNonLanInterfaceName_filtersCellularAndVpn() {
        assertTrue(NetworkLogic.isNonLanInterfaceName("rmnet_data0"))
        assertTrue(NetworkLogic.isNonLanInterfaceName("tun0"))
        assertTrue(NetworkLogic.isNonLanInterfaceName("ccmni1"))
        assertFalse(NetworkLogic.isNonLanInterfaceName("wlan0"))
        assertFalse(NetworkLogic.isNonLanInterfaceName("eth0"))
    }

    @Test
    fun isLanInterfaceName_detectsWifiAndEthernet() {
        assertTrue(NetworkLogic.isLanInterfaceName("wlan0"))
        assertTrue(NetworkLogic.isLanInterfaceName("swlan0"))
        assertTrue(NetworkLogic.isLanInterfaceName("eth0"))
        assertFalse(NetworkLogic.isLanInterfaceName("rmnet_data0"))
        assertFalse(NetworkLogic.isLanInterfaceName("tun0"))
    }

    @Test
    fun uniqueSubnets_dedupesBySlash24() {
        assertEquals(
            listOf("192.168.1", "10.0.0"),
            NetworkLogic.uniqueSubnets(listOf("192.168.1.10", "192.168.1.20", "10.0.0.5", "bad"))
        )
    }

    @Test
    fun controlProbeOrder_coversSamePortsAsControl() {
        assertEquals(TvPorts.CONTROL.toSet(), TvPorts.CONTROL_PROBE_ORDER.toSet())
        // Первым идёт основной порт каждой платформы: так «спящий» ТВ отвечает на первом же подключении
        assertEquals(listOf(6466, 8002, 3000), TvPorts.CONTROL_PROBE_ORDER.take(3))
    }

    @Test
    fun strictPlatform_needsRealControlPorts() {
        // Один случайный порт 3000/8001 (веб-сервер, NAS) — не ТВ
        assertNull(NetworkLogic.strictPlatform(setOf(3000)))
        assertNull(NetworkLogic.strictPlatform(setOf(8001)))
        assertNull(NetworkLogic.strictPlatform(setOf(6467)))
        assertNull(NetworkLogic.strictPlatform(setOf(8009, 8008)))
        assertEquals(TvPlatform.ANDROID_TV, NetworkLogic.strictPlatform(setOf(6466, 6467)))
        assertEquals(TvPlatform.SAMSUNG_TIZEN, NetworkLogic.strictPlatform(setOf(8002)))
        assertEquals(TvPlatform.LG_WEBOS, NetworkLogic.strictPlatform(setOf(3000, 3001)))
    }

    @Test
    fun strictPlatform_hintHelpsSingleLgOrSamsungPort() {
        assertEquals(TvPlatform.LG_WEBOS, NetworkLogic.strictPlatform(setOf(3000), "LG webOS TV"))
        assertEquals(TvPlatform.SAMSUNG_TIZEN, NetworkLogic.strictPlatform(setOf(8001), "Samsung Tizen"))
    }

    @Test
    fun strictPlatform_ambiguousIsRejected() {
        assertNull(NetworkLogic.strictPlatform(setOf(6466, 8002)))
        assertEquals(TvPlatform.SAMSUNG_TIZEN, NetworkLogic.strictPlatform(setOf(6466, 8002), "samsung"))
    }

    @Test
    fun tvFromPorts_strictSkipsWeakHosts() {
        assertNull(NetworkLogic.tvFromPorts("192.168.0.9", setOf(3000), strict = true))
        assertEquals(TvPlatform.ANDROID_TV, NetworkLogic.tvFromPorts("192.168.0.91", setOf(6466, 6467), strict = true)?.platform)
    }

    @Test
    fun androidBoxWithoutRemoteService_isRecognised() {
        assertTrue(NetworkLogic.looksLikeAndroidWithoutRemote(setOf(5555)))
        assertTrue(NetworkLogic.looksLikeAndroidWithoutRemote(setOf(8009, 8008)))
        assertFalse(NetworkLogic.looksLikeAndroidWithoutRemote(emptySet()))
        assertFalse(NetworkLogic.looksLikeAndroidWithoutRemote(setOf(5555, 6466)))
        assertFalse(NetworkLogic.looksLikeAndroidWithoutRemote(setOf(8009, 8002)))
    }
}
