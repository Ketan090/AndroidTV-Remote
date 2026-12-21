package com.smarttvremote.app.network

import com.smarttvremote.app.protocol.IncomingRemote
import com.smarttvremote.app.protocol.KeyDirection
import com.smarttvremote.app.protocol.RemoteFeatures
import com.smarttvremote.app.protocol.RemoteMessageCodec
import com.smarttvremote.app.protocol.TvDeviceInfo
import com.smarttvremote.app.security.ClientIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One control connection to a paired Android TV (TLS port 6466).
 *
 * Lifecycle: construct, [connect] (handshake), then send commands and receive
 * events. The reader keeps answering the TV's keep-alive pings for as long as
 * the socket lives. All writes go through a single queue on an IO thread, so
 * UI gestures never touch the network and key down/up ordering is preserved.
 */
class RemoteClient(
    private val host: String,
    private val identity: ClientIdentity,
    private val pinnedCertificateSha256: ByteArray,
    private val scope: CoroutineScope,
    private val listener: Listener,
    private val controlPort: Int = 6466,
    private val clientVersion: String = "1.0.0",
) {

    interface Listener {
        /** Called from a background thread; delivery must be cheap and ordered. */
        fun onEvent(event: IncomingRemote)

        /** Called once when an established connection ends unexpectedly. */
        fun onClosed(cause: Throwable?)
    }

    data class Handshake(
        val supportedFeatures: Int,
        val activeFeatures: Int,
        val deviceInfo: TvDeviceInfo,
    )

    private val outbound = Channel<ByteArray>(Channel.UNLIMITED)
    private val ready = CompletableDeferred<Handshake>()
    private val terminated = AtomicBoolean(false)
    private val closedNotified = AtomicBoolean(false)

    private var socket: FramedSocket? = null
    private var readerJob: Job? = null
    private var fallbackJob: Job? = null

    @Volatile
    private var userClosed = false

    @Volatile
    private var handshakeReady = false

    @Volatile
    private var configureReceived = false

    @Volatile
    private var setActiveSeen = false

    @Volatile
    private var supportedFeatures = 0

    @Volatile
    private var activeFeatures = 0

    @Volatile
    private var deviceInfo = TvDeviceInfo()

    // The TV tells us which counters its focused text field expects.
    @Volatile
    private var imeCounter = 0

    @Volatile
    private var fieldCounter = 0

    @Volatile
    private var hasImeCounter = false

    @Volatile
    private var hasFieldCounter = false

    val isClosed: Boolean get() = terminated.get()

    val currentFeatures: Int get() = supportedFeatures

    private val writerJob = scope.launch(Dispatchers.IO) {
        for (payload in outbound) {
            val target = socket
            if (target == null) continue
            try {
                target.send(payload)
            } catch (e: IOException) {
                terminate(e)
                break
            }
        }
    }

    /**
     * Performs mutual TLS and the RemoteConfigure handshake.
     *
     * @throws TvConnectionException with a [FailureKind] the UI can act on.
     */
    suspend fun connect(timeoutMs: Long = 15_000): Handshake = withContext(Dispatchers.IO) {
        if (terminated.get()) {
            throw TvConnectionException(FailureKind.CANCELLED, "The connection was closed.")
        }

        val framed = try {
            Tls.connect(
                host = host,
                port = controlPort,
                identity = identity,
                pinnedCertificateSha256 = pinnedCertificateSha256,
            )
        } catch (e: TvCertificateChangedException) {
            throw TvConnectionException(
                FailureKind.CERT_CHANGED,
                "This TV's certificate no longer matches the saved pairing.",
                e,
            )
        }

        socket = framed
        readerJob = scope.launch(Dispatchers.IO) { readLoop(framed) }

        try {
            withTimeout(timeoutMs) { ready.await() }
        } catch (e: TimeoutCancellationException) {
            val failure = TvConnectionException(
                FailureKind.HANDSHAKE,
                "The TV accepted the connection but did not finish the remote handshake.",
                e,
            )
            terminate(failure)
            throw failure
        }
    }

    fun sendKey(code: Int, direction: KeyDirection): Boolean =
        enqueue(RemoteMessageCodec.encodeKey(code, direction))

    fun sendText(text: String): Boolean {
        if (text.isEmpty()) return false
        return enqueue(RemoteMessageCodec.encodeText(imeCounter, fieldCounter, text))
    }

    fun sendAppLink(link: String): Boolean {
        if (link.isBlank()) return false
        return enqueue(RemoteMessageCodec.encodeAppLink(link))
    }

    fun sendVoiceBeginReply(sessionId: Int): Boolean =
        enqueue(RemoteMessageCodec.encodeVoiceBeginReply(sessionId))

    fun sendVoicePayload(sessionId: Int, samples: ByteArray): Boolean =
        enqueue(RemoteMessageCodec.encodeVoicePayload(sessionId, samples))

    fun sendVoiceEnd(sessionId: Int): Boolean =
        enqueue(RemoteMessageCodec.encodeVoiceEnd(sessionId))

    fun close() {
        userClosed = true
        terminate(null)
    }

    private fun enqueue(payload: ByteArray): Boolean {
        if (terminated.get()) return false
        return outbound.trySend(payload).isSuccess
    }

    private fun readLoop(framed: FramedSocket) {
        try {
            while (!terminated.get()) {
                val frame = try {
                    framed.readFrame(READ_POLL_MS)
                } catch (e: SocketTimeoutException) {
                    continue
                }
                if (frame == null) throw EOFException("The TV closed the connection")
                for (event in RemoteMessageCodec.decode(frame)) {
                    handle(event)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            terminate(e)
        }
    }

    private fun handle(event: IncomingRemote) {
        when (event) {
            is IncomingRemote.Configure -> {
                if (!configureReceived) {
                    supportedFeatures = event.features
                    activeFeatures = RemoteFeatures.REQUESTED and event.features
                    deviceInfo = event.deviceInfo
                    configureReceived = true
                    enqueue(
                        RemoteMessageCodec.encodeConfigureReply(
                            activeFeatures = activeFeatures,
                            appVersion = clientVersion,
                        ),
                    )
                }
                listener.onEvent(event)
            }

            is IncomingRemote.SetActive -> {
                if (configureReceived) {
                    enqueue(RemoteMessageCodec.encodeSetActive(activeFeatures))
                    if (!setActiveSeen) {
                        setActiveSeen = true
                        scheduleReadyFallback()
                    }
                }
                listener.onEvent(event)
            }

            is IncomingRemote.Start -> {
                if (configureReceived) completeReady()
                listener.onEvent(event)
            }

            is IncomingRemote.PingRequest -> {
                enqueue(RemoteMessageCodec.encodePingResponse(event.val1))
                listener.onEvent(event)
            }

            is IncomingRemote.ImeKeyInject -> {
                imeCounter = event.appCounter
                hasImeCounter = event.appCounter != 0
                fieldCounter = event.textField?.counterField ?: 0
                hasFieldCounter = fieldCounter != 0
                listener.onEvent(event)
            }

            is IncomingRemote.ImeShowRequest -> {
                event.textField?.let {
                    fieldCounter = it.counterField
                    hasFieldCounter = true
                }
                listener.onEvent(event)
            }

            is IncomingRemote.ImeBatchEdit -> {
                if (!hasImeCounter) {
                    imeCounter = event.imeCounter
                    hasImeCounter = event.imeCounter != 0
                }
                if (!hasFieldCounter) {
                    fieldCounter = event.fieldCounter
                    hasFieldCounter = event.fieldCounter != 0
                }
                listener.onEvent(event)
            }

            else -> listener.onEvent(event)
        }
    }

    private fun scheduleReadyFallback() {
        fallbackJob = scope.launch {
            delay(1_500)
            if (!terminated.get()) completeReady()
        }
    }

    private fun completeReady() {
        if (ready.complete(
                Handshake(
                    supportedFeatures = supportedFeatures,
                    activeFeatures = activeFeatures,
                    deviceInfo = deviceInfo,
                ),
            )
        ) {
            handshakeReady = true
            fallbackJob?.cancel()
        }
    }

    private fun terminate(cause: Throwable?) {
        if (!terminated.compareAndSet(false, true)) return
        fallbackJob?.cancel()
        runCatching { outbound.close() }
        readerJob?.cancel()
        runCatching { socket?.close() }

        if (!ready.isCompleted) {
            ready.completeExceptionally(
                cause ?: TvConnectionException(FailureKind.CANCELLED, "The connection was closed."),
            )
        }
        if (handshakeReady && !userClosed && closedNotified.compareAndSet(false, true)) {
            listener.onClosed(cause)
        }
    }

    private companion object {
        const val READ_POLL_MS = 750
    }
}
