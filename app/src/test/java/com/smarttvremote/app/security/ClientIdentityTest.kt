package com.smarttvremote.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyFactory
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec

class ClientIdentityTest {

    private fun parse(certDer: ByteArray): X509Certificate =
        CertificateFactory.getInstance("X.509")
            .generateCertificate(certDer.inputStream()) as X509Certificate

    @Test
    fun `factory produces a valid self-signed RSA 2048 certificate`() {
        val identity = ClientIdentityFactory.create("Unit Test Phone")
        val cert = parse(identity.certDer)

        assertEquals("SHA256withRSA", cert.sigAlgName)
        assertTrue(cert.subjectDN.name.contains("CN=Unit Test Phone"))
        assertEquals(cert.subjectDN, cert.issuerDN)
        cert.verify(cert.publicKey) // throws on a broken signature
        cert.checkValidity()
        assertEquals(0, cert.basicConstraints) // CA=true, pathLen=0

        val publicKey = cert.publicKey as RSAPublicKey
        assertEquals(2048, publicKey.modulus.bitLength())
        assertEquals(65537, publicKey.publicExponent.toInt())

        val sans = cert.subjectAlternativeNames
        assertNotNull(sans)
        assertTrue(
            sans!!.any { entry -> entry.size >= 2 && entry[0] == 2 && entry[1] == "smarttvremote.local" },
        )

        assertEquals(identity.publicNumbers.modulus, publicKey.modulus)
        assertEquals(identity.publicNumbers.exponent, publicKey.publicExponent)
    }

    @Test
    fun `client private key matches the certificate and signs verifiably`() {
        val identity = ClientIdentityFactory.create("Signing Test")
        val cert = parse(identity.certDer)
        val privateKey = KeyFactory.getInstance("RSA")
            .generatePrivate(PKCS8EncodedKeySpec(identity.privateKeyPkcs8)) as RSAPrivateKey
        assertEquals((cert.publicKey as RSAPublicKey).modulus, privateKey.modulus)

        val challenge = "pairing-secret-check".toByteArray()
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(privateKey)
            update(challenge)
            sign()
        }
        val valid = Signature.getInstance("SHA256withRSA").run {
            initVerify(cert.publicKey)
            update(challenge)
            verify(signature)
        }
        assertTrue(valid)
    }

    @Test
    fun `unsafe characters in the client name are neutralised`() {
        val identity = ClientIdentityFactory.create("  Bad/Name\nWith\tBreaks  ")
        val cert = parse(identity.certDer)
        assertEquals("CN=Bad Name With Breaks", cert.subjectDN.name)
        assertFalse(cert.subjectDN.name.contains("\n"))
    }

    @Test
    fun `blank client name falls back to a neutral label`() {
        val identity = ClientIdentityFactory.create("   ")
        val cert = parse(identity.certDer)
        assertTrue(cert.subjectDN.name.contains("CN=Android phone"))
    }

    @Test
    fun `identity codec round trips certificate and key`() {
        val original = ClientIdentityFactory.create("Codec Test")
        val encoded = IdentityCodec.encode(original)
        val decoded = IdentityCodec.decode(encoded)

        assertArrayEquals(original.certDer, decoded.certDer)
        assertArrayEquals(original.privateKeyPkcs8, decoded.privateKeyPkcs8)
        assertEquals((original.createdAt / 1000L) * 1000L, decoded.createdAt)
        // The decoded material still parses and verifies.
        val cert = parse(decoded.certDer)
        cert.verify(cert.publicKey)
        assertNotNull(decoded.privateKey)
    }

    @Test
    fun `identity codec rejects corrupted envelopes`() {
        val bytes = IdentityCodec.encode(ClientIdentityFactory.create("Corrupt Test"))

        val badVersion = bytes.copyOf().also { it[0] = 9 }
        assertThrows(IllegalArgumentException::class.java) { IdentityCodec.decode(badVersion) }

        val truncated = bytes.copyOf(bytes.size - 8)
        assertThrows(IllegalArgumentException::class.java) { IdentityCodec.decode(truncated) }

        val trailing = bytes + byteArrayOf(0)
        assertThrows(IllegalArgumentException::class.java) { IdentityCodec.decode(trailing) }

        assertThrows(IllegalArgumentException::class.java) { IdentityCodec.decode(ByteArray(0)) }

        val emptyCert = ByteArray(13) // version + timestamp + zero cert length
        assertThrows(IllegalArgumentException::class.java) { IdentityCodec.decode(emptyCert) }
    }

    @Test
    fun `oversized payloads are rejected by the codec`() {
        val huge = ClientIdentityFactory.create("Huge Test").let {
            // Craft a valid header claiming an impossibly large certificate.
            val header = byteArrayOf(1, 0, 0, 0, 1) +
                byteArrayOf(0x00, 0x40, 0x00, 0x01) // 4 MiB, above the 16 KiB cap
            header
        }
        assertThrows(IllegalArgumentException::class.java) { IdentityCodec.decode(huge) }
    }
}
