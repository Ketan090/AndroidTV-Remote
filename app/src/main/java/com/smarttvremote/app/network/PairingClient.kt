package com.smarttvremote.app.network

import com.smarttvremote.app.protocol.PairingCode
import com.smarttvremote.app.protocol.PairingCodec
import com.smarttvremote.app.protocol.PairingMessage
import com.smarttvremote.app.protocol.PairingProtocol
import com.smarttvremote.app.protocol.ProtoException
import com.smarttvremote.app.security.ClientIdentity
import com.smarttvremote.app.security.RsaPublicNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.EOFException
import java.net.SocketTimeoutException
import java.security.cert.X509Certificate

/** Everything the phone needs after the TV has shown its pairing code. */
data class PairingPrompt(
    val serverName: String,
    val serverPinSha256: String,
)

class PairingException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The six characters did not match the key pair, or the TV rejected them. */
class WrongPairingCodeException(message: String) : Exception(message)

/**
 * The pairing half of the Android TV Remote v2 protocol (TLS port 6467).
 *
 * Usage: [start] performs the handshake up to the point where the TV displays
 * a six character code; [submitCode] completes it. A wrong code does not close
 * the session, so the user can correct a typo while the TV's dialog is still
 * open. Calling [close] aborts.
 */
class PairingClient(
    private val host: String,
    private val clientName: String,
    private val identity: ClientIdentity,
    private val pairingPort: Int = 6467,
) : Closeable {

    private var socket: FramedSocket? = null
    private var serverCertificate: X509Certificate? = null
    private var serverNumbers: RsaPublicNumbers? = null
    private val clientNumbers = identity.publicNumbers

    @Volatile
    private var closed = false

    /**
     * Connects and runs the handshake until the TV shows the code.
     *
     * @throws PairingException with a message safe to display.
     */
    suspend fun start(): PairingPrompt = withContext(Dispatchers.IO) {
        check(!closed) { "Pairing was cancelled" }
        val framed = try {
            Tls.connect(
                host = host,
                port = pairingPort,
                identity = identity,
                pinnedCertificateSha256 = null,
            )
        } catch (e: TvConnectionException) {
            throw PairingException(pairingFailureMessage(e), e)
        } catch (e: TvCertificateChangedException) {
            throw PairingException("The TV's certificate changed during pairing.", e)
        } catch (e: Exception) {
            throw PairingException("Couldn't open a secure connection to the TV.", e)
        }

        socket = framed
        serverCertificate = framed.peerCertificate
        serverNumbers = runCatching { RsaPublicNumbers.fromCertificate(framed.peerCertificate) }
            .getOrElse {
                closeQuietly()
                throw PairingException("This TV uses an unsupported certificate.", it)
            }

        try {
            framed.send(PairingProtocol.encodePairingRequest(clientName))
        } catch (e: Exception) {
            closeQuietly()
            throw PairingException("The TV closed the pairing connection.", e)
        }

        var serverName: String? = null
        var optionsSent = false
        var configurationSent = false
        var configured = false
        var frames = 0

        while (!configured) {
            if (frames++ > 12) {
                closeQuietly()
                throw PairingException("The TV sent an unexpected pairing sequence.")
            }
            val frame = readFrameOrFail()
            val message = decodeOrFail(frame)
            if (!message.isOk) {
                closeQuietly()
                throw PairingException(statusMessage(message.status))
            }
            when {
                message.pairingRequestAck != null -> {
                    serverName = message.pairingRequestAck.serverName.takeIf { it.isNotBlank() }
                    if (!optionsSent) {
                        sendOrFail(PairingProtocol.encodeOptions())
                        optionsSent = true
                    }
                }

                message.options != null -> {
                    if (!configurationSent) {
                        sendOrFail(PairingProtocol.encodeConfiguration())
                        configurationSent = true
                    }
                }

                message.configurationAck -> configured = true

                // Tolerate messages the reference protocol does not send, as
                // long as the handshake still reaches configuration_ack.
                else -> Unit
            }
        }

        PairingPrompt(
            serverName = serverName ?: "Android TV",
            serverPinSha256 = Tls.sha256Hex(framed.peerCertificate.encoded),
        )
    }

    /**
     * Computes and sends the pairing secret for [code].
     *
     * @throws WrongPairingCodeException when the check digits do not match or
     *   the TV answers BAD_SECRET. The session stays usable for a retry.
     * @throws PairingException on a broken connection or other TV error.
     */
    suspend fun submitCode(code: String): Unit = withContext(Dispatchers.IO) {
        val framed = socket ?: throw PairingException("The pairing session is no longer open.")
        val server = serverNumbers ?: throw PairingException("The pairing session is no longer open.")

        val secret = PairingCode.computeSecret(
            clientModulus = clientNumbers.modulus,
            clientExponent = clientNumbers.exponent,
            serverModulus = server.modulus,
            serverExponent = server.exponent,
            rawCode = code,
        ) ?: throw WrongPairingCodeException(
            "That code doesn't match the TV. Check the six characters on the TV screen.",
        )

        sendOrFail(PairingProtocol.encodeSecret(secret))

        var frames = 0
        while (true) {
            if (frames++ > 6) {
                closeQuietly()
                throw PairingException("The TV sent an unexpected pairing response.")
            }
            val message = decodeOrFail(readFrameOrFail())
            when {
                message.isOk && message.secretAck != null -> {
                    closeQuietly()
                    return@withContext
                }

                message.status == PairingProtocol.STATUS_BAD_SECRET -> {
                    // Usually the TV closes after a bad secret, but if it does
                    // not, keep the session for another attempt.
                    throw WrongPairingCodeException(
                        "The TV didn't accept that code. Check the six characters and try again.",
                    )
                }

                !message.isOk -> {
                    closeQuietly()
                    throw PairingException(statusMessage(message.status))
                }

                else -> Unit
            }
        }
    }

    override fun close() {
        closed = true
        closeQuietly()
    }

    private fun closeQuietly() {
        socket?.let { runCatching { it.close() } }
        socket = null
    }

    private fun readFrameOrFail(): ByteArray {
        val framed = socket ?: throw PairingException("The pairing connection was closed.")
        return try {
            framed.readFrame(READ_TIMEOUT_MS)
                ?: throw PairingException("The TV closed the pairing connection.")
        } catch (e: PairingException) {
            throw e
        } catch (e: SocketTimeoutException) {
            closeQuietly()
            throw PairingException("The TV stopped responding during pairing.", e)
        } catch (e: EOFException) {
            closeQuietly()
            throw PairingException("The TV closed the pairing connection.", e)
        } catch (e: Exception) {
            closeQuietly()
            throw PairingException("The pairing connection was lost.", e)
        }
    }

    private fun decodeOrFail(frame: ByteArray): PairingMessage = try {
        PairingCodec.decode(frame)
    } catch (e: ProtoException) {
        closeQuietly()
        throw PairingException("The TV sent a malformed pairing response.", e)
    }

    private fun sendOrFail(payload: ByteArray) {
        val framed = socket ?: throw PairingException("The pairing connection was closed.")
        try {
            framed.send(payload)
        } catch (e: Exception) {
            closeQuietly()
            throw PairingException("The pairing connection was lost.", e)
        }
    }

    private fun pairingFailureMessage(error: TvConnectionException): String = when (error.kind) {
        FailureKind.UNREACHABLE ->
            "Couldn't reach a TV at $host:$pairingPort. Make sure the TV is on and this phone is on the same Wi-Fi network."
        FailureKind.TLS_REJECTED ->
            "The TV refused the secure pairing connection. Try again, or restart the TV's remote service."
        FailureKind.CERT_CHANGED ->
            "The TV's security certificate changed during pairing."
        else -> "Couldn't pair with the TV. ${error.message}"
    }

    private fun statusMessage(status: Int): String = when (status) {
        PairingProtocol.STATUS_BAD_CONFIGURATION ->
            "The TV didn't accept this phone's pairing settings."
        PairingProtocol.STATUS_BAD_SECRET ->
            "The TV didn't accept the pairing code."
        PairingProtocol.STATUS_ERROR -> "The TV reported a pairing error."
        else -> "The TV rejected pairing (status $status)."
    }

    private companion object {
        const val READ_TIMEOUT_MS = 12_000
    }
}
