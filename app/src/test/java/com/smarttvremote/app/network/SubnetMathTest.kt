package com.smarttvremote.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress

class SubnetMathTest {

    private fun ip(text: String): Inet4Address = InetAddress.getByName(text) as Inet4Address

    @Test
    fun `slash 24 covers 1 to 254`() {
        val hosts = SubnetMath.hostsFor(ip("192.168.1.50"), 24)
        assertEquals(254, hosts.size)
        assertEquals("192.168.1.1", hosts.first())
        assertEquals("192.168.1.254", hosts.last())
        assertEquals("192.168.1.0/24", SubnetMath.label(ip("192.168.1.50"), 24))
    }

    @Test
    fun `wider networks are clamped to the phone's own slash 24`() {
        val hosts = SubnetMath.hostsFor(ip("10.0.5.9"), 16)
        assertEquals(254, hosts.size)
        assertTrue(hosts.all { it.startsWith("10.0.5.") })
        assertEquals("10.0.5.1", hosts.first())
        assertEquals("10.0.5.254", hosts.last())
        assertEquals("10.0.5.0/24", SubnetMath.label(ip("10.0.5.9"), 16))
    }

    @Test
    fun `wider networks clamp even further when wider than slash 16`() {
        val hosts = SubnetMath.hostsFor(ip("172.20.33.7"), 12)
        assertEquals(254, hosts.size)
        assertTrue(hosts.all { it.startsWith("172.20.33.") })
        assertEquals("172.20.33.0/24", SubnetMath.label(ip("172.20.33.7"), 12))
    }

    @Test
    fun `slash 25 respects the real subnet range`() {
        val hosts = SubnetMath.hostsFor(ip("192.168.1.130"), 25)
        assertEquals(126, hosts.size)
        assertEquals("192.168.1.129", hosts.first())
        assertEquals("192.168.1.254", hosts.last())
        assertEquals("192.168.1.128/25", SubnetMath.label(ip("192.168.1.130"), 25))
    }

    @Test
    fun `slash 30 has two usable hosts`() {
        val hosts = SubnetMath.hostsFor(ip("192.168.1.6"), 30)
        assertEquals(listOf("192.168.1.5", "192.168.1.6"), hosts)
        assertEquals("192.168.1.4/30", SubnetMath.label(ip("192.168.1.6"), 30))
    }

    @Test
    fun `slash 31 and 32 have no scannable hosts`() {
        assertTrue(SubnetMath.hostsFor(ip("192.168.1.4"), 31).isEmpty())
        assertTrue(SubnetMath.hostsFor(ip("192.168.1.4"), 32).isEmpty())
        assertEquals("192.168.1.4/32", SubnetMath.label(ip("192.168.1.4"), 32))
    }

    @Test
    fun `last octet rollover stays inside the network`() {
        val hosts = SubnetMath.hostsFor(ip("192.168.0.200"), 23).let { it }
        // /23 is clamped to the phone's first /24: 192.168.0.0/24.
        assertEquals(254, hosts.size)
        assertEquals("192.168.0.1", hosts.first())
        assertEquals("192.168.0.254", hosts.last())
    }

    @Test
    fun `network address input still scans the whole subnet`() {
        val hosts = SubnetMath.hostsFor(ip("192.168.1.0"), 24)
        assertEquals(254, hosts.size)
        assertEquals("192.168.1.1", hosts.first())
    }
}
