package com.example

import com.example.wake.WakeOnLanLogic
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakeOnLanTest {

    @Test
    fun parsesMacFormats() {
        val expected = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0xFF.toByte())
        assertArrayEquals(expected, WakeOnLanLogic.parseMac("aa:bb:cc:dd:ee:ff"))
        assertArrayEquals(expected, WakeOnLanLogic.parseMac("AA-BB-CC-DD-EE-FF"))
        assertArrayEquals(expected, WakeOnLanLogic.parseMac(" aabbccddeeff "))
        assertEquals("AA:BB:CC:DD:EE:FF", WakeOnLanLogic.normalizeMac("aa-bb-cc-dd-ee-ff"))
    }

    @Test
    fun rejectsBadMacs() {
        assertNull(WakeOnLanLogic.parseMac(""))
        assertNull(WakeOnLanLogic.parseMac("aa:bb:cc:dd:ee"))
        assertNull(WakeOnLanLogic.parseMac("zz:bb:cc:dd:ee:ff"))
        assertNull(WakeOnLanLogic.parseMac("00:00:00:00:00:00"))
        assertNull(WakeOnLanLogic.parseMac("ff:ff:ff:ff:ff:ff"))
    }

    @Test
    fun magicPacketLayout() {
        val mac = byteArrayOf(1, 2, 3, 4, 5, 6)
        val p = WakeOnLanLogic.magicPacket(mac)
        assertEquals(102, p.size)
        for (i in 0 until 6) assertEquals(0xFF.toByte(), p[i])
        for (r in 0 until 16) for (i in 0 until 6) assertEquals(mac[i], p[6 + r * 6 + i])
    }

    @Test
    fun subnetBroadcastAndArp() {
        assertEquals("192.168.0.255", WakeOnLanLogic.subnetBroadcast("192.168.0.87"))
        assertNull(WakeOnLanLogic.subnetBroadcast("не ip"))
        val arp = "IP address       HW type     Flags       HW address            Mask     Device\n" +
            "192.168.0.87     0x1         0x2         a4:11:62:0b:7c:01     *        wlan0\n" +
            "192.168.0.1      0x1         0x2         00:00:00:00:00:00     *        wlan0\n"
        assertEquals("A4:11:62:0B:7C:01", WakeOnLanLogic.macFromArp(arp, "192.168.0.87"))
        assertNull(WakeOnLanLogic.macFromArp(arp, "192.168.0.1"))
        assertNull(WakeOnLanLogic.macFromArp(arp, "192.168.0.99"))
    }
}
