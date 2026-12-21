package com.smarttvremote.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON persistence for the paired-TV list.
 *
 * A hand-written schema keeps the dependency list small and lets older builds
 * ignore unknown keys instead of failing to read the list.
 */
object DeviceJson {

    private const val MAX_DEVICES = 64

    fun encode(devices: List<PairedDevice>): String {
        val array = JSONArray()
        devices.take(MAX_DEVICES).forEach { device ->
            array.put(
                JSONObject().apply {
                    put("id", device.id)
                    put("name", device.name)
                    put("host", device.host)
                    put("controlPort", device.controlPort)
                    put("model", device.model)
                    put("vendor", device.vendor)
                    put("osVersion", device.osVersion)
                    put("packageName", device.packageName)
                    put("appVersion", device.appVersion)
                    put("features", device.features)
                    put("pinSha256", device.pinSha256)
                    put("pairedAt", device.pairedAt)
                    put("lastConnectedAt", device.lastConnectedAt)
                },
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<PairedDevice> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val limit = minOf(array.length(), MAX_DEVICES)
            (0 until limit).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").ifBlank { return@mapNotNull null }
                val host = item.optString("host").ifBlank { return@mapNotNull null }
                val pin = item.optString("pinSha256").ifBlank { return@mapNotNull null }
                PairedDevice(
                    id = id,
                    name = item.optString("name").ifBlank { "Android TV" },
                    host = host,
                    controlPort = item.optInt("controlPort", 6466)
                        .takeIf { it in 1..65535 } ?: 6466,
                    model = item.optString("model"),
                    vendor = item.optString("vendor"),
                    osVersion = item.optString("osVersion"),
                    packageName = item.optString("packageName"),
                    appVersion = item.optString("appVersion"),
                    features = item.optInt("features", 0),
                    pinSha256 = pin,
                    pairedAt = item.optLong("pairedAt", 0L),
                    lastConnectedAt = item.optLong("lastConnectedAt", 0L),
                )
            }
        }.getOrDefault(emptyList())
    }
}
