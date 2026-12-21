package com.smarttvremote.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceJsonTest {

    private val device = PairedDevice(
        id = "abc123",
        name = "Living Room TV",
        host = "192.168.1.83",
        controlPort = 6466,
        model = "R10G",
        vendor = "MOKA",
        osVersion = "14",
        packageName = "com.google.android.tv.remote.service",
        appVersion = "6.9.906821247",
        features = 639,
        pinSha256 = "c036eb23e06e2382b4de0e127cdcd04600112233445566778899aabbccddeeff",
        pairedAt = 1_700_000_000_000L,
        lastConnectedAt = 1_700_000_100_000L,
    )

    @Test
    fun `round trips all fields`() {
        val encoded = DeviceJson.encode(listOf(device))
        val decoded = DeviceJson.decode(encoded)
        assertEquals(listOf(device), decoded)
    }

    @Test
    fun `empty and invalid input decode to an empty list`() {
        assertTrue(DeviceJson.decode(null).isEmpty())
        assertTrue(DeviceJson.decode("").isEmpty())
        assertTrue(DeviceJson.decode("   ").isEmpty())
        assertTrue(DeviceJson.decode("not json").isEmpty())
        assertTrue(DeviceJson.decode("{\"id\":\"x\"}").isEmpty())
        assertTrue(DeviceJson.decode("[]").isEmpty())
    }

    @Test
    fun `entries missing id host or pin are dropped`() {
        val array = JSONArray()
            .put(JSONObject().put("id", "a").put("host", "10.0.0.2")) // no pin
            .put(JSONObject().put("id", "b").put("pinSha256", "abcd")) // no host
            .put(JSONObject().put("host", "10.0.0.2").put("pinSha256", "abcd")) // no id
            .put(JSONObject().put("id", "ok").put("host", "10.0.0.3").put("pinSha256", "abcd"))
        val decoded = DeviceJson.decode(array.toString())
        assertEquals(1, decoded.size)
        assertEquals("ok", decoded.single().id)
        assertEquals("Android TV", decoded.single().name)
    }

    @Test
    fun `bad port and missing optional fields fall back to safe defaults`() {
        val array = JSONArray().put(
            JSONObject()
                .put("id", "dev")
                .put("host", "10.0.0.9")
                .put("pinSha256", "aa")
                .put("controlPort", 99999)
                .put("name", "  "),
        )
        val device = DeviceJson.decode(array.toString()).single()
        assertEquals(6466, device.controlPort)
        assertEquals("Android TV", device.name)
        assertEquals("10.0.0.9", device.subtitle)
        assertEquals("", device.model)
        assertEquals(0, device.features)
    }

    @Test
    fun `unicode names and special characters survive`() {
        val special = device.copy(
            id = "id-with-dash",
            name = "Schlafzimmer 📺 «TV»",
            pinSha256 = "pin",
        )
        val decoded = DeviceJson.decode(DeviceJson.encode(listOf(special)))
        assertEquals(listOf(special), decoded)
    }

    @Test
    fun `encode caps very long lists`() {
        val many = (0 until 80).map { device.copy(id = "id$it", host = "10.0.0.${it + 1}") }
        val decoded = DeviceJson.decode(DeviceJson.encode(many))
        assertEquals(64, decoded.size)
        assertEquals("id0", decoded.first().id)
        assertEquals("id63", decoded.last().id)
    }

    @Test
    fun `repository sized list fits without loss`() {
        val list = (0 until 32).map { device.copy(id = "id$it") }
        val decoded = DeviceJson.decode(DeviceJson.encode(list))
        assertEquals(list, decoded)
    }

    @Test
    fun `subtitle prefers vendor and model`() {
        assertEquals("MOKA R10G", device.subtitle)
        assertEquals("192.168.1.83", device.copy(vendor = "", model = "").subtitle)
        assertEquals("OnlyVendor", device.copy(vendor = "OnlyVendor", model = "").subtitle)
        assertEquals("R10G", device.copy(vendor = "", model = "R10G").subtitle)
    }

    @Test
    fun `theme mode wire values are stable`() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromWire("system"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromWire("light"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromWire("dark"))
        assertEquals(ThemeMode.MATERIAL, ThemeMode.fromWire("material"))
        // Material is the default for fresh installs.
        assertEquals(ThemeMode.MATERIAL, ThemeMode.fromWire(null))
        assertEquals(ThemeMode.MATERIAL, ThemeMode.fromWire("bogus"))
        assertEquals(ThemeMode.MATERIAL, AppSettings().themeMode)
        assertFalse(ThemeMode.entries.isEmpty())
    }

    @Test
    fun `remote layout wire values are stable`() {
        assertEquals(RemoteLayout.STANDARD, RemoteLayout.fromWire("standard"))
        assertEquals(RemoteLayout.EXACT, RemoteLayout.fromWire("exact"))
        // Exact (volume left, channel right) is the default arrangement.
        assertEquals(RemoteLayout.EXACT, RemoteLayout.fromWire(null))
        assertEquals(RemoteLayout.EXACT, RemoteLayout.fromWire("bogus"))
        assertEquals(RemoteLayout.EXACT, AppSettings().remoteLayout)
    }
}
