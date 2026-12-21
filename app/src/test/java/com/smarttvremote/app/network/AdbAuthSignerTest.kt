package com.smarttvremote.app.network

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.security.spec.RSAPublicKeySpec
import javax.crypto.Cipher

class AdbAuthSignerTest {

    private val sha1Prefix = byteArrayOf(
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
    )

    /**
     * Captured from a real Android 14 TV + Google adb handshake: the TV sent
     * this 20-byte AUTH_TOKEN and accepted the signature below for the public
     * key with the modulus/exponent in this test. The DigestInfo inside the
     * signature contains the token itself as the digest.
     */
    private val goldenToken = hex("26b99f656ab3731a9ca7fcb88b37853eba4e7698")
    private val goldenSignature = hex(
        "732e070b9b244dfdfa22624bc8922ef1e5ebf3e2544fa61252172b0a57c94560" +
            "c5011b1aad860d416ca3e10e93ac01fa729104da5011a2d8d27ae752e0a95948" +
            "9a9f3ebc4afbbc14b60ec1307059f125e89859d8a450448830a9bb297a7df057" +
            "1032c7bbe1147dc6d671c43e0f292a44f3e38191f780800377aacbc120cdcf48" +
            "4c89e83c3e1f093ef3a333bc6badb52986239a95e9c20434c617e2191e4d0ef98" +
            "2eb1cd6dea0462fd6e37fba0c8047b089f1d562fc275d853fa284afa3988231f" +
            "370727410aa32b2a388b6bced9e0f970e2fff8a228ebc80e9786dcd6e8cfc55f" +
            "941f6bc84520ef698a7c2d07bdd119b2be1cab21815e0e60b2a34bbea53b910",
    )
    private val goldenModulus = BigInteger(
        "d71f49da44528f1199c1e2f46fdde55f0c6581da5ba8e91d39674f85ec302bf4" +
            "fa0c3e09d0b2f503e675604d52f120f31e098773addba2418137828394befc1b" +
            "300a75bc88408d2277c213a20a096de9dbca566ffccdafe165514878160ee979" +
            "a309d5ceafa93fe43c899985985a49af257df60a0b78b654dcb2d7107cae2442" +
            "b1012cde158b165813831d1bd1e4c73fa3cca3b7bc822b1ec8e8b633bb4babc3" +
            "a70a3dfa7047530471afa83c42cec81edbd92c0880dba8aedfe96293f2701022" +
            "1e0fc9cbff001ba1094ccd00406e8d6173ffb8627370b73446a41df1d375d2bb" +
            "0796b403da5b283a90384ae19bc12b87506b174c745211db47d2afac0a7457cf",
        16,
    )

    @Test
    fun digestInfoCarriesRawTokenAsSha1Digest() {
        val info = AdbAuthSigner.digestInfo(goldenToken)
        assertArrayEquals(sha1Prefix + goldenToken, info)
        assertEquals(0x30, info[0].toInt() and 0xFF)
        assertEquals(info.size - 2, info[1].toInt() and 0xFF)
    }

    @Test
    fun tokenIsNotHashedASecondTime() {
        val info = AdbAuthSigner.digestInfo(goldenToken)
        val sha1OfToken = MessageDigest.getInstance("SHA-1").digest(goldenToken)
        assertArrayEquals(goldenToken, info.copyOfRange(info.size - 20, info.size))
        assertFalse(sha1OfToken.contentEquals(info.copyOfRange(info.size - 20, info.size)))
    }

    @Test
    fun goldenRealAdbSignatureDecryptsToTokenDigestInfo() {
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(
            RSAPublicKeySpec(goldenModulus, BigInteger.valueOf(65537)),
        )
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.DECRYPT_MODE, publicKey)
        val recovered = cipher.doFinal(goldenSignature)
        assertArrayEquals(sha1Prefix + goldenToken, recovered)
    }

    @Test
    fun signProducesPkcs1SignatureOverTokenDigestInfo() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val token = ByteArray(20) { (it * 7 + 3).toByte() }
        val signature = AdbAuthSigner.sign(pair.private, token)
        assertEquals(256, signature.size)

        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.DECRYPT_MODE, pair.public as RSAPublicKey)
        assertArrayEquals(AdbAuthSigner.digestInfo(token), cipher.doFinal(signature))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyToken() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        AdbAuthSigner.sign(pair.private, ByteArray(0))
    }

    private fun hex(text: String): ByteArray =
        ByteArray(text.length / 2) { index ->
            text.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
}
