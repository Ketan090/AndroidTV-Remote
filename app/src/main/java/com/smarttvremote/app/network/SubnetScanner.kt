package com.smarttvremote.app.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** Local IPv4 network information used for the subnet fallback. */
data class LocalIpv4Subnet(
    val address: Inet4Address,
    val prefixLength: Int,
    val label: String,
)

sealed interface ScanUpdate {
    data class Progress(
        val label: String,
        val scanned: Int,
        val total: Int,
        val found: List<String>,
    ) : ScanUpdate

    data class Completed(val label: String, val found: List<String>) : ScanUpdate

    data class Failed(val message: String) : ScanUpdate
}

/**
 * Arithmetic for the limited subnet scan. Kept pure so it is unit-tested.
 *
 * Networks wider than /24 are clamped to the phone's own /24: scanning a /16
 * would take too long and is rarely needed on a home network. /31 and /32
 * networks have no usable host range.
 */
object SubnetMath {

    fun hostsFor(address: Inet4Address, prefixLength: Int): List<String> {
        if (prefixLength > 30) return emptyList()
        val effective = prefixLength.coerceAtLeast(24)
        val ip = toLong(address.address)
        val mask = (0xFFFF_FFFFL shl (32 - effective)) and 0xFFFF_FFFFL
        val network = ip and mask
        val broadcast = network or (mask.inv() and 0xFFFF_FFFFL)
        val first = network + 1
        val last = broadcast - 1
        if (last < first) return emptyList()
        val count = (last - first + 1).toInt().coerceAtMost(254)
        return (0 until count).map { fromLong(first + it).hostAddress }
    }

    fun label(address: Inet4Address, prefixLength: Int): String {
        if (prefixLength > 30) return "${address.hostAddress}/$prefixLength"
        val effective = prefixLength.coerceAtLeast(24)
        val mask = (0xFFFF_FFFFL shl (32 - effective)) and 0xFFFF_FFFFL
        val network = toLong(address.address) and mask
        return "${fromLong(network).hostAddress}/$effective"
    }

    private fun toLong(bytes: ByteArray): Long =
        ((bytes[0].toLong() and 0xFF) shl 24) or
            ((bytes[1].toLong() and 0xFF) shl 16) or
            ((bytes[2].toLong() and 0xFF) shl 8) or
            (bytes[3].toLong() and 0xFF)

    private fun fromLong(value: Long): Inet4Address {
        val v = value and 0xFFFF_FFFFL
        return InetAddress.getByAddress(
            byteArrayOf(
                ((v ushr 24) and 0xFF).toByte(),
                ((v ushr 16) and 0xFF).toByte(),
                ((v ushr 8) and 0xFF).toByte(),
                (v and 0xFF).toByte(),
            ),
        ) as Inet4Address
    }
}

/**
 * Fallback discovery when mDNS is blocked (common on guest Wi-Fi and AP
 * isolation setups): probe port 6467 on every host of the phone's /24.
 *
 * A successful TCP connect only says "something is listening on the pairing
 * port"; the UI offers the address for pairing, and pairing itself proves it
 * is an Android TV.
 */
class SubnetScanner(context: Context) {

    private val connectivity = context.applicationContext
        .getSystemService(ConnectivityManager::class.java)

    fun scan(port: Int = 6467): Flow<ScanUpdate> = flow {
        val subnet = localSubnet()
        if (subnet == null) {
            emit(ScanUpdate.Failed("Connect this phone to Wi-Fi, then scan again."))
            return@flow
        }
        val hosts = SubnetMath.hostsFor(subnet.address, subnet.prefixLength)
        if (hosts.isEmpty()) {
            emit(
                ScanUpdate.Failed(
                    "This Wi-Fi network is too small to scan. Enter the TV's IP address instead.",
                ),
            )
            return@flow
        }

        emit(ScanUpdate.Progress(subnet.label, 0, hosts.size, emptyList()))
        val found = mutableListOf<String>()
        var scanned = 0

        for (chunk in hosts.chunked(CONCURRENCY)) {
            currentCoroutineContext().ensureActive()
            val hits = coroutineScope {
                chunk.map { host ->
                    async(Dispatchers.IO) { host.takeIf { probe(host, port) } }
                }.awaitAll().filterNotNull()
            }
            scanned += chunk.size
            if (hits.isNotEmpty()) found += hits
            emit(ScanUpdate.Progress(subnet.label, scanned, hosts.size, found.sorted()))
        }

        emit(ScanUpdate.Completed(subnet.label, found.sorted()))
    }

    fun localSubnet(): LocalIpv4Subnet? {
        val active = connectivity.activeNetwork ?: return null
        val properties = connectivity.getLinkProperties(active) ?: return null
        val link: LinkAddress = properties.linkAddresses.firstOrNull { linkAddress ->
            val address = linkAddress.address
            address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress
        } ?: return null
        val address = link.address as Inet4Address
        return LocalIpv4Subnet(
            address = address,
            prefixLength = link.prefixLength,
            label = SubnetMath.label(address, link.prefixLength),
        )
    }

    private fun probe(host: String, port: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), HOST_TIMEOUT_MS)
            true
        }
    }.getOrDefault(false)

    private companion object {
        const val CONCURRENCY = 32
        const val HOST_TIMEOUT_MS = 320
    }
}
