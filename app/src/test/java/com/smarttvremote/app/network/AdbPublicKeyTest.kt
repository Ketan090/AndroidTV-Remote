package com.smarttvremote.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.util.Base64

class AdbPublicKeyTest {

    private val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val publicKey = keyPair.public as java.security.interfaces.RSAPublicKey
    private val modulus: BigInteger = publicKey.modulus
    private val exponent: BigInteger = publicKey.publicExponent

    @Test
    fun payloadIsBase64StructWithCommentAndNul() {
        val payload = AdbPublicKey.encodePayload(modulus, exponent, "smarttvremote@pixel")
        assertTrue(payload.isNotEmpty())
        assertEquals(0, payload.last().toInt())
        val text = String(payload, Charsets.US_ASCII).trimEnd('\u0000')
        val parts = text.split(' ')
        assertEquals(2, parts.size)
        assertEquals("smarttvremote@pixel", parts[1])
        val struct = Base64.getDecoder().decode(parts[0])
        assertEquals(524, struct.size)
    }

    @Test
    fun structMatchesAdbMinCryptoLayout() {
        val struct = Base64.getDecoder().decode(
            String(AdbPublicKey.encodePayload(modulus, exponent), Charsets.US_ASCII)
                .trimEnd('\u0000')
                .substringBefore(' '),
        )
        assertEquals(64L, getIntLe(struct, 0))

        // n0inv = -N^-1 mod 2^32
        val expectedN0Inv = BigInteger.ONE.shiftLeft(32)
            .subtract(modulus.and(BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE)).modInverse(BigInteger.ONE.shiftLeft(32)))
            .toLong() and 0xFFFF_FFFFL
        assertEquals(expectedN0Inv, getIntLe(struct, 4))

        // 64 little-endian modulus words
        val wordMask = BigInteger.ONE.shiftLeft(32).subtract(BigInteger.ONE)
        for (i in 0 until 64) {
            val expected = modulus.shiftRight(32 * i).and(wordMask).toLong()
            assertEquals("modulus word $i", expected, getIntLe(struct, 8 + i * 4))
        }

        // 64 little-endian R^2 mod N words
        val rr = BigInteger.ONE.shiftLeft(4096).mod(modulus)
        for (i in 0 until 64) {
            val expected = rr.shiftRight(32 * i).and(wordMask).toLong()
            assertEquals("rr word $i", expected, getIntLe(struct, 8 + 256 + i * 4))
        }

        assertEquals(65537L, getIntLe(struct, 8 + 512))
    }

    @Test
    fun commentIsSanitised() {
        val payload = String(
            AdbPublicKey.encodePayload(modulus, exponent, "my phone\nwith spaces"),
            Charsets.US_ASCII,
        )
        assertTrue(payload.endsWith(" my_phone_with_spaces\u0000"))
        assertFalse(payload.contains('\n'))
    }

    @Test
    fun fingerprintIsMd5OfAdbKeyStruct() {
        val fingerprint = AdbPublicKey.fingerprint(modulus, exponent)
        val base64 = String(AdbPublicKey.encodePayload(modulus, exponent), Charsets.US_ASCII)
            .trimEnd('\u0000')
            .substringBefore(' ')
        val struct = Base64.getDecoder().decode(base64)
        val expected = java.security.MessageDigest.getInstance("MD5")
            .digest(struct)
            .joinToString(":") { String.format(java.util.Locale.US, "%02X", it) }
        assertEquals(expected, fingerprint)
        assertEquals(fingerprint, AdbPublicKey.fingerprint(modulus, exponent))
        assertTrue(fingerprint.matches(Regex("^([0-9A-F]{2}:){15}[0-9A-F]{2}$")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooSmallKey() {
        val small = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
            .public as java.security.interfaces.RSAPublicKey
        AdbPublicKey.encodePayload(small.modulus, small.publicExponent)
    }

    private fun getIntLe(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)) and 0xFFFF_FFFFL
}
