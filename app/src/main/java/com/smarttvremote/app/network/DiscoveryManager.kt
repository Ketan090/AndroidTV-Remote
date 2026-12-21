package com.smarttvremote.app.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class DiscoveryKind(val label: String) {
    ANDROID_TV_V2("Android TV"),
    LEGACY("Legacy remote"),
    CHROMECAST("Chromecast"),
}

data class DiscoveredTv(
    val key: String,
    val name: String,
    val host: String,
    val controlPort: Int,
    val kind: DiscoveryKind,
    val model: String? = null,
    val bluetoothMac: String? = null,
    val standby: Boolean? = null,
) {
    /** Only the v2 remote service can be paired and controlled by this app. */
    val supported: Boolean
        get() = kind == DiscoveryKind.ANDROID_TV_V2 && host.isNotBlank()

    val unsupportedReason: String?
        get() = when {
            supported -> null
            kind == DiscoveryKind.CHROMECAST ->
                "Chromecast only. This app controls Android TV's remote service, not casting."
            kind == DiscoveryKind.LEGACY ->
                "Legacy Android TV remote protocol (v1), which this app doesn't use."
            else -> "This device doesn't advertise the Android TV Remote v2 service."
        }
}

/**
 * Discovers TVs with Android's NSD stack.
 *
 * Supported: `_androidtvremote2._tcp.` (Remote Service v2). Legacy v1 and
 * Chromecast services are surfaced explicitly as unsupported rather than
 * hidden, so a user can tell why their device isn't controllable. Results are
 * resolved one at a time because NsdManager only allows a small number of
 * concurrent resolves.
 */
class DiscoveryManager(
    context: Context,
    private val scope: CoroutineScope,
) {

    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val _results = MutableStateFlow<List<DiscoveredTv>>(emptyList())
    val results: StateFlow<List<DiscoveredTv>> = _results.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    private var multicastLock: WifiManager.MulticastLock? = null
    private var resolveJob: Job? = null
    private var resolveChannel: Channel<ResolveRequest>? = null
    private var running = false
    private var includeOtherDevices = true
    private var activeDiscoveries = 0

    @Synchronized
    fun start(includeOtherDevices: Boolean) {
        if (running && this.includeOtherDevices == includeOtherDevices) return
        stop()
        this.includeOtherDevices = includeOtherDevices
        running = true
        _scanning.value = true

        runCatching {
            multicastLock = wifi.createMulticastLock("smart-tv-remote-discovery").apply {
                setReferenceCounted(false)
                acquire()
            }
        }

        val channel = Channel<ResolveRequest>(Channel.UNLIMITED)
        resolveChannel = channel
        resolveJob = scope.launch(Dispatchers.Default) {
            for (request in channel) {
                if (!running) break
                resolve(request)
            }
        }

        startService(TYPE_V2, DiscoveryKind.ANDROID_TV_V2)
        if (includeOtherDevices) {
            startService(TYPE_LEGACY, DiscoveryKind.LEGACY)
            startService(TYPE_CAST, DiscoveryKind.CHROMECAST)
        }
    }

    @Synchronized
    fun stop() {
        if (!running && listeners.isEmpty()) {
            _scanning.value = false
            return
        }
        running = false
        resolveJob?.cancel()
        resolveJob = null
        resolveChannel?.close()
        resolveChannel = null
        listeners.toList().forEach { listener ->
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        listeners.clear()
        activeDiscoveries = 0
        _scanning.value = false
        _results.value = emptyList()
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        multicastLock = null
    }

    private fun startService(type: String, kind: DiscoveryKind) {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!running) return
                if (!serviceInfo.serviceType.equals(type, ignoreCase = true)) return
                resolveChannel?.trySend(ResolveRequest(serviceInfo, kind))
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                if (!running) return
                val key = keyOf(kind, serviceInfo.serviceName)
                _results.update { list -> list.filterNot { it.key == key } }
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                activeDiscoveries = (activeDiscoveries - 1).coerceAtLeast(0)
                if (activeDiscoveries == 0) _scanning.value = false
                _errors.tryEmit(
                    "Network discovery couldn't start. Check that Wi-Fi is on and try again.",
                )
                runCatching { nsd.stopServiceDiscovery(this) }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { nsd.stopServiceDiscovery(this) }
            }
        }
        listeners += listener
        activeDiscoveries++
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            listeners.remove(listener)
            activeDiscoveries = (activeDiscoveries - 1).coerceAtLeast(0)
            if (activeDiscoveries == 0) _scanning.value = false
            _errors.tryEmit("Network discovery couldn't start. Check that Wi-Fi is on and try again.")
        }
    }

    private suspend fun resolve(request: ResolveRequest) {
        var attempt = 0
        while (running && attempt < 3) {
            val resolved = withTimeoutOrNull(4_000) { resolveOnce(request.info) }
            if (resolved != null) {
                publish(request, resolved)
                return
            }
            attempt++
            delay(150L * attempt)
        }
    }

    private suspend fun resolveOnce(info: NsdServiceInfo): NsdServiceInfo? =
        suspendCancellableCoroutine { continuation ->
            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    if (continuation.isActive) continuation.resume(null)
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (continuation.isActive) continuation.resume(serviceInfo)
                }
            }
            try {
                @Suppress("DEPRECATION")
                nsd.resolveService(info, listener)
            } catch (e: Exception) {
                if (continuation.isActive) continuation.resume(null)
            }
        }

    private fun publish(request: ResolveRequest, info: NsdServiceInfo) {
        val host = info.host?.hostAddress?.trim().orEmpty()
        if (host.isBlank()) return

        val name = when (request.kind) {
            DiscoveryKind.CHROMECAST -> attribute(info, "fn") ?: info.serviceName
            else -> info.serviceName.ifBlank { "Android TV" }
        }
        val item = DiscoveredTv(
            key = keyOf(request.kind, info.serviceName),
            name = name,
            host = host,
            controlPort = info.port.takeIf { it in 1..65535 } ?: 6466,
            kind = request.kind,
            model = attribute(info, "md"),
            bluetoothMac = attribute(info, "bt"),
            standby = attribute(info, "isDeviceInStandbyMode")?.let {
                it.equals("true", ignoreCase = true) || it == "1"
            },
        )
        _results.update { list ->
            (list.filterNot { it.key == item.key } + item)
                .sortedWith(compareBy({ !it.supported }, { it.name.lowercase() }))
        }
    }

    private fun attribute(info: NsdServiceInfo, name: String): String? {
        val bytes = info.attributes[name]
            ?: info.attributes.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        return bytes?.toString(Charsets.UTF_8)?.trim()?.ifBlank { null }
    }

    private fun keyOf(kind: DiscoveryKind, serviceName: String): String =
        "${kind.name}|$serviceName"

    private data class ResolveRequest(
        val info: NsdServiceInfo,
        val kind: DiscoveryKind,
    )

    private companion object {
        const val TYPE_V2 = "_androidtvremote2._tcp."
        const val TYPE_LEGACY = "_androidtvremote._tcp."
        const val TYPE_CAST = "_googlecast._tcp."
    }
}
