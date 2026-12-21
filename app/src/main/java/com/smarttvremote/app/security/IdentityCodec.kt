package com.smarttvremote.app.security

import java.nio.ByteBuffer

/**
 * Binary envelope for a [ClientIdentity] before it is sealed.
 *
 * Layout (big-endian):
 *   1 byte   format version (1)
 *   4 bytes  timestamp seconds (informational)
 *   4 bytes  certificate length + DER bytes
 *   4 bytes  PKCS#8 private key length + bytes
 */
object IdentityCodec {

    private const val VERSION: Byte = 1
    private const val MAX_CERT_BYTES = 16 * 1024
    private const val MAX_KEY_BYTES = 16 * 1024

    fun encode(identity: ClientIdentity): ByteArray {
        require(identity.certDer.size <= MAX_CERT_BYTES) { "Certificate is too large" }
        require(identity.privateKeyPkcs8.size <= MAX_KEY_BYTES) { "Private key is too large" }
        val buffer = ByteBuffer.allocate(
            1 + 4 + 4 + identity.certDer.size + 4 + identity.privateKeyPkcs8.size,
        )
        buffer.put(VERSION)
        buffer.putInt((identity.createdAt / 1000L).toInt())
        buffer.putInt(identity.certDer.size)
        buffer.put(identity.certDer)
        buffer.putInt(identity.privateKeyPkcs8.size)
        buffer.put(identity.privateKeyPkcs8)
        return buffer.array()
    }

    /** @throws IllegalArgumentException on truncated, oversized or unknown-format data. */
    fun decode(bytes: ByteArray): ClientIdentity {
        val buffer = ByteBuffer.wrap(bytes)
        require(buffer.remaining() >= 1 + 4 + 4 + 4) { "Identity data is truncated" }
        val version = buffer.get()
        require(version == VERSION) { "Unsupported identity format version $version" }
        val createdSeconds = buffer.getInt().toLong() and 0xFFFF_FFFFL
        val certLength = buffer.intLength("certificate", MAX_CERT_BYTES)
        val cert = ByteArray(certLength).also(buffer::get)
        val keyLength = buffer.intLength("private key", MAX_KEY_BYTES)
        val key = ByteArray(keyLength).also(buffer::get)
        require(!buffer.hasRemaining()) { "Unexpected trailing data in identity" }
        return ClientIdentity(
            certDer = cert,
            privateKeyPkcs8 = key,
            createdAt = createdSeconds * 1000L,
        )
    }

    private fun ByteBuffer.intLength(label: String, max: Int): Int {
        require(remaining() >= 4) { "Identity data is truncated" }
        val length = int
        require(length in 1..max) { "Invalid $label length $length" }
        require(remaining() >= length) { "Identity data is truncated" }
        return length
    }
}
