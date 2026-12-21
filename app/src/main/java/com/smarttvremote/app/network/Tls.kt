package com.smarttvremote.app.network

import com.smarttvremote.app.security.ClientIdentity
import com.smarttvremote.app.security.RsaPublicNumbers
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager

/** The TV's certificate no longer matches the one saved when pairing. */
class TvCertificateChangedException(message: String) : CertificateException(message)

enum class FailureKind {
    /** TCP connection failed or timed out. */
    UNREACHABLE,

    /** TLS handshake failed; for port 6466 this usually means "pair first". */
    TLS_REJECTED,

    /** The pinned TV certificate changed. */
    CERT_CHANGED,

    /** Connected, but the protocol handshake did not finish. */
    HANDSHAKE,

    /** The TV closed the connection or sent malformed data. */
    PROTOCOL,

    /** Local cancellation / user disconnect. */
    CANCELLED,
}

class TvConnectionException(
    val kind: FailureKind,
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Creates the mutual-TLS connection used by both protocol ports.
 *
 * Android TV presents a self-signed certificate, so the first pairing
 * connection has to accept it. The SHA-256 of that leaf certificate is stored
 * with the paired device and every later connection pins it. That keeps a
 * rogue device on the LAN from impersonating a TV we have already paired with,
 * while still allowing the initial trust-on-first-use pairing.
 */
object Tls {

    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val HANDSHAKE_TIMEOUT_MS = 9_000

    fun connect(
        host: String,
        port: Int,
        identity: ClientIdentity,
        pinnedCertificateSha256: ByteArray?,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        handshakeTimeoutMs: Int = HANDSHAKE_TIMEOUT_MS,
    ): FramedSocket {
        val context = createContext(identity, pinnedCertificateSha256)
        val raw = Socket()
        try {
            raw.tcpNoDelay = true
            raw.connect(InetSocketAddress(host, port), connectTimeoutMs)
            raw.soTimeout = handshakeTimeoutMs
            val ssl = context.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            ssl.useClientMode = true
            val protocols = ssl.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }
            if (protocols.isNotEmpty()) ssl.enabledProtocols = protocols.toTypedArray()
            ssl.startHandshake()

            val peer = ssl.session.peerCertificates.firstOrNull() as? X509Certificate
                ?: throw SSLException("The TV did not present a certificate")
            if (pinnedCertificateSha256 != null && !matchesPin(peer, pinnedCertificateSha256)) {
                runCatching { ssl.close() }
                throw TvCertificateChangedException(
                    "The TV's certificate is different from the one saved during pairing",
                )
            }

            return FramedSocket(
                socket = ssl,
                input = BufferedInputStream(ssl.inputStream, 16 * 1024),
                output = BufferedOutputStream(ssl.outputStream, 16 * 1024),
                peerCertificate = peer,
            )
        } catch (e: TvConnectionException) {
            runCatching { raw.close() }
            throw e
        } catch (e: TvCertificateChangedException) {
            runCatching { raw.close() }
            throw TvConnectionException(
                FailureKind.CERT_CHANGED,
                "The TV's certificate is different from the one saved during pairing.",
                e,
            )
        } catch (e: SocketTimeoutException) {
            runCatching { raw.close() }
            throw TvConnectionException(
                FailureKind.UNREACHABLE,
                "Timed out connecting to $host:$port",
                e,
            )
        } catch (e: SSLException) {
            runCatching { raw.close() }
            if (findCertificateChanged(e) != null) {
                throw TvConnectionException(
                    FailureKind.CERT_CHANGED,
                    "The TV's certificate is different from the one saved during pairing.",
                    e,
                )
            }
            throw TvConnectionException(
                FailureKind.TLS_REJECTED,
                "The secure connection to $host:$port failed",
                e,
            )
        } catch (e: Exception) {
            runCatching { raw.close() }
            throw TvConnectionException(
                FailureKind.UNREACHABLE,
                "Could not connect to $host:$port",
                e,
            )
        }
    }

    fun sha256(certificateDer: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(certificateDer)

    fun sha256Hex(certificateDer: ByteArray): String =
        sha256(certificateDer).joinToString("") { "%02x".format(it) }

    fun pinFromHex(hex: String): ByteArray? {
        if (hex.length != 64) return null
        return runCatching {
            ByteArray(32) { index ->
                ((Character.digit(hex[index * 2], 16) shl 4) or
                    Character.digit(hex[index * 2 + 1], 16)).toByte()
            }
        }.getOrNull()
    }

    fun matchesPin(certificate: X509Certificate, pin: ByteArray): Boolean =
        MessageDigest.isEqual(sha256(certificate.encoded), pin)

    private fun createContext(
        identity: ClientIdentity,
        pinnedSha256: ByteArray?,
    ): SSLContext {
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw CertificateException("The TV did not present a certificate")
                if (pinnedSha256 != null && !matchesPin(leaf, pinnedSha256)) {
                    throw TvCertificateChangedException(
                        "The TV's certificate is different from the one saved during pairing",
                    )
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val keyManager = ClientKeyManager(identity.privateKey, arrayOf(identity.certificate))
        return SSLContext.getInstance("TLS").apply {
            init(arrayOf<KeyManager>(keyManager), arrayOf<TrustManager>(trust), SecureRandom())
        }
    }

    private fun findCertificateChanged(error: Throwable?): TvCertificateChangedException? {
        var current = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is TvCertificateChangedException) return current
            current = current.cause
            depth++
        }
        return null
    }

    /** A key manager for exactly one client identity; no KeyStore round-trip needed. */
    private class ClientKeyManager(
        private val privateKey: PrivateKey,
        private val chain: Array<X509Certificate>,
    ) : X509KeyManager {
        override fun chooseClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            socket: Socket?,
        ): String = ALIAS

        override fun chooseServerAlias(
            keyType: String?,
            issuers: Array<out Principal>?,
            socket: Socket?,
        ): String? = null

        override fun getCertificateChain(alias: String?): Array<X509Certificate> = chain

        override fun getPrivateKey(alias: String?): PrivateKey = privateKey

        override fun getClientAliases(
            keyType: String?,
            issuers: Array<out Principal>?,
        ): Array<String> = arrayOf(ALIAS)

        override fun getServerAliases(
            keyType: String?,
            issuers: Array<out Principal>?,
        ): Array<String>? = null

        private companion object {
            const val ALIAS = "smart-tv-remote-client"
        }
    }

    /**
     * Used by diagnostics; kept out of the connection path.
     */
    fun publicNumbers(certificate: X509Certificate): RsaPublicNumbers =
        RsaPublicNumbers.fromCertificate(certificate)
}
