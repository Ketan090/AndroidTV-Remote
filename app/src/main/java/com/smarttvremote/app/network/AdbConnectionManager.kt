package com.smarttvremote.app.network

import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.security.AdbIdentityStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalTime

/** Lifecycle of the optional debugging-bridge (ADB) connection. */
sealed interface AdbLinkState {
    data object Disconnected : AdbLinkState
    data class Connecting(val deviceId: String, val attempt: Int = 1) : AdbLinkState
    data class WaitingForApproval(val deviceId: String) : AdbLinkState
    data class Connected(
        val deviceId: String,
        val host: String,
        val connectedAtMs: Long,
    ) : AdbLinkState
    data class Reconnecting(val deviceId: String, val attempt: Int) : AdbLinkState
    data class Failed(val deviceId: String?, val message: String) : AdbLinkState
}

/**
 * Centralised debugging-bridge (ADB) connection for every feature that needs
 * it: the app list, the Wi-Fi/Bluetooth settings shortcuts and the now-playing
 * strip.
 *
 * Design:
 *  - One persistent RSA key pair ([AdbIdentityStore]), generated once and
 *    reused across app launches, reconnections and TV re-pairing. The TV sees
 *    the same key every time, so it only needs to authorize this phone once.
 *  - One authenticated socket per TV, kept open while the app is in the
 *    foreground and shared by all callers. Shell commands are serialised with
 *    a mutex because ADB streams are not multiplexed by [AdbClient].
 *  - A dropped socket is reconnected automatically with the saved key and the
 *    failed command is retried once. If the TV genuinely lost its approval,
 *    the TV's dialog is surfaced once as [AdbLinkState.WaitingForApproval].
 *  - Every state transition and key fingerprint is logged to logcat under the
 *    tag `SmartTvRemoteAdb` and kept in [logs] for the Settings screen.
 */
class AdbConnectionManager(
    private val identityStore: AdbIdentityStore,
    private val clientName: String,
    private val keyComment: String,
    private val onApproved: (String) -> Unit,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {

    private data class Holder(
        val deviceId: String,
        val host: String,
        val client: AdbClient,
        val connectedAtMs: Long,
    )

    private val mutex = Mutex()

    @Volatile
    private var holder: Holder? = null

    @Volatile
    private var active = true

    private val _state = MutableStateFlow<AdbLinkState>(AdbLinkState.Disconnected)
    val state: StateFlow<AdbLinkState> = _state.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _keyFingerprint = MutableStateFlow<String?>(null)
    val keyFingerprint: StateFlow<String?> = _keyFingerprint.asStateFlow()

    fun isConnected(device: PairedDevice): Boolean {
        val current = holder ?: return false
        return active &&
            current.deviceId == device.id &&
            current.host == device.host &&
            current.client.isOpen
    }

    /**
     * Runs [block] on the shared authenticated connection, connecting or
     * reconnecting transparently when needed.
     *
     * [onAuthPrompt] fires only when the TV actually displays its debugging
     * approval dialog, i.e. the first time this phone's ADB key is used.
     */
    suspend fun <T> withClient(
        device: PairedDevice,
        timeoutMs: Long = AdbClient.AUTH_TIMEOUT_MS,
        onAuthPrompt: () -> Unit = {},
        block: suspend (AdbClient) -> T,
    ): T = mutex.withLock {
        active = true
        val first = try {
            ensureClient(device, timeoutMs, onAuthPrompt, attempt = 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val message = (e as? AdbException)?.message ?: e.message ?: "Debugging bridge failed"
            _state.value = AdbLinkState.Failed(device.id, message)
            throw e
        }
        try {
            return@withLock withContext(Dispatchers.IO) { block(first) }
        } catch (e: AdbException) {
            closeLocked("command failed (${e.failure})")
            if (!shouldReconnect(e)) {
                _state.value = AdbLinkState.Failed(device.id, e.message ?: "Debugging bridge failed")
                throw e
            }
            log("Reconnecting to ${device.host} with saved ADB key after ${e.failure}")
            _state.value = AdbLinkState.Reconnecting(device.id, attempt = 2)
            val second = try {
                ensureClient(device, timeoutMs, onAuthPrompt, attempt = 2)
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    val message = (t as? AdbException)?.message ?: t.message ?: "Debugging bridge failed"
                    _state.value = AdbLinkState.Failed(device.id, message)
                }
                throw t
            }
            try {
                return@withLock withContext(Dispatchers.IO) { block(second) }
            } catch (t: Throwable) {
                closeLocked("retry failed: ${t.message ?: t::class.simpleName}")
                if (t !is CancellationException) {
                    val message = (t as? AdbException)?.message ?: t.message ?: "Debugging bridge failed"
                    _state.value = AdbLinkState.Failed(device.id, message)
                }
                throw t
            }
        } catch (e: CancellationException) {
            // The command was interrupted mid-stream; the socket framing may be
            // out of sync, so close it. A later command reconnects with the same
            // saved key and does not trigger the TV dialog again.
            closeLocked("cancelled")
            throw e
        } catch (e: Throwable) {
            closeLocked("failed: ${e.message ?: e::class.simpleName}")
            val message = (e as? AdbException)?.message ?: e.message ?: "Debugging bridge failed"
            _state.value = AdbLinkState.Failed(device.id, message)
            throw e
        }
    }

    private suspend fun ensureClient(
        device: PairedDevice,
        timeoutMs: Long,
        onAuthPrompt: () -> Unit,
        attempt: Int,
    ): AdbClient {
        holder?.let { current ->
            if (active &&
                current.deviceId == device.id &&
                current.host == device.host &&
                current.client.isOpen
            ) {
                return current.client
            }
        }
        closeLocked("stale connection")
        _state.value = if (attempt > 1) {
            AdbLinkState.Reconnecting(device.id, attempt)
        } else {
            AdbLinkState.Connecting(device.id, attempt)
        }

        val identity = withContext(Dispatchers.IO) { identityStore.getOrCreate(clientName) }
        val fingerprint = AdbPublicKey.fingerprint(
            identity.publicNumbers.modulus,
            identity.publicNumbers.exponent,
        )
        _keyFingerprint.value = fingerprint
        log("Using saved ADB key $fingerprint for ${device.host}")

        val client = AdbClient(
            host = device.host,
            identity = identity,
            keyComment = keyComment,
            isActive = { active },
        )
        try {
            withContext(Dispatchers.IO) {
                client.connect(timeoutMs) {
                    log("TV approval dialog shown for key $fingerprint")
                    _state.value = AdbLinkState.WaitingForApproval(device.id)
                    onAuthPrompt()
                }
            }
        } catch (e: Throwable) {
            client.close()
            throw e
        }

        val connectedAt = nowMs()
        holder = Holder(device.id, device.host, client, connectedAt)
        _state.value = AdbLinkState.Connected(device.id, device.host, connectedAt)
        log("Connected to ${device.host}:${AdbClient.DEFAULT_PORT} with saved key")
        onApproved(device.id)
        return client
    }

    private fun shouldReconnect(e: AdbException): Boolean = when (e.failure) {
        AdbFailure.SHELL, AdbFailure.PROTOCOL, AdbFailure.UNREACHABLE -> true
        AdbFailure.TIMEOUT, AdbFailure.AUTH_FAILED -> false
    }

    /** Closes the connection; the next command reconnects with the saved key. */
    fun close() {
        active = false
        val current = holder
        holder = null
        current?.client?.close()
        if (current != null) log("Closed debugging connection to ${current.host}")
        _state.value = AdbLinkState.Disconnected
    }

    private fun closeLocked(reason: String) {
        val current = holder
        holder = null
        current?.client?.close()
        if (current != null) log("Closed debugging connection to ${current.host} ($reason)")
    }

    private fun log(message: String) {
        val line = "${LocalTime.now().withNano(0)}  $message"
        _logs.update { (it + line).takeLast(MAX_LOG_LINES) }
        AdbLog.d(message)
    }

    private companion object {
        const val MAX_LOG_LINES = 60
    }
}
