package com.smarttvremote.app.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

/**
 * Wire-format regression tests against frames captured from a real Android TV
 * (Acer R10G, Android 14, Remote Service 6.9.906821247) and the reference
 * pairing state machine.
 */
class ProtocolVectorsTest {

    // ------------------------------------------------------------------
    // Pairing codec (polo.proto, protocol version 2)
    // ------------------------------------------------------------------

    @Test
    fun `pairing request matches observed frame`() {
        val expected = "080210c80152140a0961747672656d6f74651207506978656c2038"
        val actual = PairingProtocol.encodePairingRequest("Pixel 8")
        assertEquals(expected, actual.toHex())
    }

    @Test
    fun `client options and configuration match reference frames`() {
        assertEquals(
            "080210c801a201080a04080310061801",
            PairingProtocol.encodeOptions().toHex(),
        )
        assertEquals(
            "080210c801f201080a04080310061001",
            PairingProtocol.encodeConfiguration().toHex(),
        )
    }

    @Test
    fun `decodes server pairing request ack`() {
        val frame = "080210c8015a100a0e4c6976696e6720526f6f6d205456".hexBytes()
        val message = PairingCodec.decode(frame)
        assertEquals(2, message.protocolVersion)
        assertEquals(PairingProtocol.STATUS_OK, message.status)
        assertTrue(message.isOk)
        assertEquals("Living Room TV", message.pairingRequestAck?.serverName)
        assertNull(message.options)
        assertFalse(message.configurationAck)
    }

    @Test
    fun `decodes configuration ack and server options`() {
        val ack = PairingCodec.decode("080210c801fa0100".hexBytes())
        assertEquals(200, ack.status)
        assertTrue(ack.configurationAck)

        val serverOptions = PairingCodec.encode(
            PairingMessage(
                protocolVersion = 2,
                status = 200,
                options = PairingMessage.PairingOptions(
                    inputEncodings = listOf(PairingEncoding(3, 6)),
                    outputEncodings = listOf(PairingEncoding(3, 6)),
                    preferredRole = 1,
                ),
            ),
        )
        val decoded = PairingCodec.decode(serverOptions)
        assertEquals(listOf(PairingEncoding(3, 6)), decoded.options?.inputEncodings)
        assertEquals(listOf(PairingEncoding(3, 6)), decoded.options?.outputEncodings)
        assertEquals(1, decoded.options?.preferredRole)
    }

    @Test
    fun `secret and secret ack round trip`() {
        val secret = ByteArray(32) { it.toByte() }
        val expectedSecret = "080210c801c202220a20" + secret.toHex()
        val encoded = PairingProtocol.encodeSecret(secret)
        assertEquals(expectedSecret, encoded.toHex())

        val decoded = PairingCodec.decode(encoded)
        assertArrayEquals(secret, decoded.secret)
        assertTrue(decoded.isOk)

        val ack = PairingCodec.decode(
            ("080210c801ca02220a20" + secret.toHex()).hexBytes(),
        )
        assertArrayEquals(secret, ack.secretAck)
        assertTrue(ack.isOk)
    }

    @Test
    fun `bad secret status is recognised`() {
        val message = PairingCodec.decode("0802109203".hexBytes())
        assertEquals(PairingProtocol.STATUS_BAD_SECRET, message.status)
        assertFalse(message.isOk)
    }

    @Test
    fun `pairing decode rejects malformed messages`() {
        var threw = false
        try {
            PairingCodec.decode("0802".hexBytes()) // missing status
        } catch (e: ProtoException) {
            threw = true
        }
        assertTrue(threw)

        threw = false
        try {
            PairingCodec.decode("0802".hexBytes() + byteArrayOf(0x52, 0x05, 0x01))
        } catch (e: ProtoException) {
            threw = true
        }
        assertTrue(threw)
    }

    // ------------------------------------------------------------------
    // Pairing code hash (RSA key vector)
    // ------------------------------------------------------------------

    private val clientModulus = BigInteger(
        "ca2b6228a6d0653ae641aebfd3aaaa3e7e616edd01e730e46d6faea0c502ac1bc39930" +
            "740d7ce3ccb408fdcdfacfeaa3093f9e996eee8d413e21867d00799142d72465fd9c" +
            "77d78489f75bc1c22873a2ff94dfb3c649201b371a33d1917d07b353d977ff90f3d2" +
            "3c1cc780ad5188f485a5d0073b79c3321c5fd58b93fb1e5c4e9f1f875bf9bb0e08c6" +
            "6c11739c5fd23c575dc87c522a20daf9b0b0ca4dd4abc4401167af7f485b8247349b" +
            "584bfe59cd1624485c5f2c884c77eb825f06b19ec60ac6d168672692bfd8756ea7c1" +
            "5e78e604773a92ff44496a63d6f22ee504b9fadfc1dec5dddffb2a701c4d46dfcb35" +
            "d6c7e5c364c4b424678abe07769eb1b289",
        16,
    )
    private val serverModulus = BigInteger(
        "c6507d7df1e0b60867823808b1e9109633b25f3c434d8565afc095cb346acc1770fe18" +
            "2bc8c0593ddb72989e089d8c4549c1725186d150a35985fff115c97a288a61e42d72" +
            "c4a97584372e9397586c59c706c2dfe03a84373f4bea9ce8ebe4564fa748c6f0c246" +
            "2a22baf61d9315aeb68a477d4aceb6aa92e269e068ed3a87f7",
        16,
    )

    @Test
    fun `pairing secret matches reference vector`() {
        val secret = PairingCode.computeSecret(
            clientModulus = clientModulus,
            clientExponent = BigInteger.valueOf(65537),
            serverModulus = serverModulus,
            serverExponent = BigInteger.valueOf(65537),
            rawCode = "81c3f1",
        )
        assertNotNull(secret)
        assertEquals(
            "8145b39bd498fa4fdb340dfa449e10d54aeb3d532fdd818c3d122140d5ed1e3d",
            secret!!.toHex(),
        )
        assertEquals(0x81.toByte(), secret[0])
    }

    @Test
    fun `pairing code check digits must match the hash`() {
        // Same salt (c3f1) yields a digest starting 0x81, so a code shown as
        // A7c3f1 cannot be valid for these keys.
        val wrongCheck = PairingCode.computeSecret(
            clientModulus = clientModulus,
            clientExponent = BigInteger.valueOf(65537),
            serverModulus = serverModulus,
            serverExponent = BigInteger.valueOf(65537),
            rawCode = "A7c3f1",
        )
        assertNull(wrongCheck)

        val wrongSalt = PairingCode.computeSecret(
            clientModulus = clientModulus,
            clientExponent = BigInteger.valueOf(65537),
            serverModulus = serverModulus,
            serverExponent = BigInteger.valueOf(65537),
            rawCode = "81c3f2",
        )
        assertNull(wrongSalt)

        assertNull(
            PairingCode.computeSecret(
                clientModulus,
                BigInteger.valueOf(65537),
                serverModulus,
                BigInteger.valueOf(65537),
                "81c3f",
            ),
        )
        assertNull(
            PairingCode.computeSecret(
                clientModulus,
                BigInteger.valueOf(65537),
                serverModulus,
                BigInteger.valueOf(65537),
                "ZZZZZZ",
            ),
        )
    }

    @Test
    fun `pairing code input is normalised`() {
        val secret = PairingCode.computeSecret(
            clientModulus = clientModulus,
            clientExponent = BigInteger.valueOf(65537),
            serverModulus = serverModulus,
            serverExponent = BigInteger.valueOf(65537),
            rawCode = " 81 c3-f1 ",
        )
        assertNotNull(secret)
        assertEquals("81C 3F1", PairingCode.formatForDisplay("81C3F1"))
        assertEquals("81c3f1", PairingCode.sanitize(" 81c-3 f1 "))
        assertTrue(PairingCode.isValidFormat("a7C3f1"))
        assertFalse(PairingCode.isValidFormat("a7C3f"))
        assertFalse(PairingCode.isValidFormat("a7C3fG"))
    }

    @Test
    fun `unsigned byte encoding matches python int to_bytes`() {
        // 0x80 needs a leading zero in BigInteger.toByteArray but not on the wire.
        assertArrayEquals(byteArrayOf(0x80.toByte()), PairingCode.unsignedBytes(BigInteger.valueOf(128)))
        assertArrayEquals(byteArrayOf(0x00), PairingCode.unsignedBytes(BigInteger.ZERO))
        assertArrayEquals(
            byteArrayOf(0x01, 0x80.toByte()),
            PairingCode.unsignedBytes(BigInteger.valueOf(384)),
        )
        assertArrayEquals(byteArrayOf(0x7F), PairingCode.unsignedBytes(BigInteger.valueOf(127)))
    }

    // ------------------------------------------------------------------
    // Remote message codec (remotemessage.proto, client -> TV)
    // ------------------------------------------------------------------

    @Test
    fun `configure reply matches observed frame`() {
        assertEquals(
            "0a1c08ff04121718012201312a0961747672656d6f74653205312e302e30",
            RemoteMessageCodec.encodeConfigureReply(activeFeatures = 639, appVersion = "1.0.0").toHex(),
        )
    }

    @Test
    fun `set active ping and key frames match observed frames`() {
        assertEquals("120308ff04", RemoteMessageCodec.encodeSetActive(639).toHex())
        assertEquals("4a020805", RemoteMessageCodec.encodePingResponse(5).toHex())
        assertEquals(
            "520408141001",
            RemoteMessageCodec.encodeKey(RemoteKeys.DPAD_DOWN, KeyDirection.START_LONG).toHex(),
        )
        assertEquals(
            "520408141002",
            RemoteMessageCodec.encodeKey(RemoteKeys.DPAD_DOWN, KeyDirection.END_LONG).toHex(),
        )
        assertEquals(
            "520408041003",
            RemoteMessageCodec.encodeKey(RemoteKeys.BACK, KeyDirection.SHORT).toHex(),
        )
    }

    @Test
    fun `text batch edit matches observed frame`() {
        assertEquals(
            "aa0113080710031a0d08011209080310031a03486921",
            RemoteMessageCodec.encodeText(imeCounter = 7, fieldCounter = 3, text = "Hi!").toHex(),
        )
    }

    @Test
    fun `app link voice and session frames match observed frames`() {
        assertEquals(
            "d2050c0a0a6e6574666c69783a2f2f",
            RemoteMessageCodec.encodeAppLink("netflix://").toHex(),
        )
        assertEquals(
            "f20102082a",
            RemoteMessageCodec.encodeVoiceBeginReply(42).toHex(),
        )
        assertEquals(
            "fa0108082a120401020304",
            RemoteMessageCodec.encodeVoicePayload(42, byteArrayOf(1, 2, 3, 4)).toHex(),
        )
        assertEquals("820202082a", RemoteMessageCodec.encodeVoiceEnd(42).toHex())
    }

    // ------------------------------------------------------------------
    // Remote message codec (TV -> client)
    // ------------------------------------------------------------------

    @Test
    fun `decodes configure sent by a real TV`() {
        val events = RemoteMessageCodec.decode(
            ("0a4c08ff0412470a045231304712044d4f4b411801220231342a24636f6d2e676f6f676c652e" +
                "616e64726f69642e74762e72656d6f74652e73657276696365320d362e392e393036383231323437").hexBytes(),
        )
        assertEquals(1, events.size)
        val configure = events[0] as IncomingRemote.Configure
        assertEquals(639, configure.features)
        assertEquals("R10G", configure.deviceInfo.model)
        assertEquals("MOKA", configure.deviceInfo.vendor)
        assertEquals("14", configure.deviceInfo.osVersion)
        assertEquals("com.google.android.tv.remote.service", configure.deviceInfo.packageName)
        assertEquals("6.9.906821247", configure.deviceInfo.appVersion)
    }

    @Test
    fun `decodes set active and start`() {
        assertEquals(listOf(IncomingRemote.SetActive), RemoteMessageCodec.decode("1200".hexBytes()))
        assertEquals(listOf(IncomingRemote.SetActive), RemoteMessageCodec.decode("12020807".hexBytes()))
        assertEquals(
            listOf(IncomingRemote.Start(started = true)),
            RemoteMessageCodec.decode("c202020801".hexBytes()),
        )
    }

    @Test
    fun `decodes server ping keep alive`() {
        val events = RemoteMessageCodec.decode("4206080210c0c407".hexBytes())
        assertEquals(listOf(IncomingRemote.PingRequest(val1 = 2, val2 = 123456)), events)
    }

    @Test
    fun `decodes volume level`() {
        val events = RemoteMessageCodec.decode(
            "920310080210021a045231304720023064380a".hexBytes(),
        )
        assertEquals(1, events.size)
        val volume = events[0] as IncomingRemote.VolumeLevel
        assertEquals(10, volume.volume.level)
        assertEquals(100, volume.volume.max)
        assertFalse(volume.volume.muted)
        assertEquals("R10G", volume.playerModel)
    }

    @Test
    fun `decodes ime key inject with app and field info`() {
        val hex = "a201420a2908045206536561726368621d636f6d2e676f6f676c652e616e64726f69642e" +
            "796f75747562652e747612150809120568656c6c6f180520053206536561726368"
        val events = RemoteMessageCodec.decode(hex.hexBytes())
        assertEquals(1, events.size)
        val inject = events[0] as IncomingRemote.ImeKeyInject
        assertEquals("com.google.android.youtube.tv", inject.appPackage)
        assertEquals("Search", inject.appLabel)
        assertEquals(4, inject.appCounter)
        val field = inject.textField!!
        assertEquals(9, field.counterField)
        assertEquals("hello", field.value)
        assertEquals(5, field.start)
        assertEquals(5, field.end)
        assertEquals("Search", field.label)
    }

    @Test
    fun `decodes ime show request and batch edit counters`() {
        val show = RemoteMessageCodec.decode("b2010c120a080b3206536561726368".hexBytes())
        val request = show.single() as IncomingRemote.ImeShowRequest
        assertEquals(11, request.textField?.counterField)
        assertEquals("Search", request.textField?.label)
        assertEquals(0, request.textField?.start)
        assertEquals("", request.textField?.value)

        val batch = RemoteMessageCodec.decode("aa010408021005".hexBytes())
        assertEquals(listOf(IncomingRemote.ImeBatchEdit(imeCounter = 2, fieldCounter = 5)), batch)
    }

    @Test
    fun `decodes voice begin and app link error`() {
        val voice = RemoteMessageCodec.decode(
            "f2011e082a121a636f6d2e676f6f676c652e616e64726f69642e6b61746e697373".hexBytes(),
        )
        assertEquals(
            listOf(IncomingRemote.VoiceBegin(42, "com.google.android.katniss")),
            voice,
        )

        val error = RemoteMessageCodec.decode("1a0a08011206d205030a0178".hexBytes())
        val remoteError = error.single() as IncomingRemote.Error
        assertEquals(1, remoteError.code)
        assertEquals("The TV couldn't open that app or link.", remoteError.detail)
    }

    @Test
    fun `recognises unknown message fields`() {
        val frame = ProtoWire.build { message(77) { varint(1, 5) } }
        assertEquals(listOf(IncomingRemote.Unknown(77)), RemoteMessageCodec.decode(frame))
        assertTrue(RemoteMessageCodec.decode(ProtoWire.build { varint(77, 1) }).isEmpty())
    }

    @Test
    fun `feature description lists every supported capability`() {
        assertEquals(
            listOf("ping", "key", "ime", "voice", "power", "volume", "app_link"),
            RemoteFeatures.describe(639),
        )
        assertEquals(emptyList<String>(), RemoteFeatures.describe(0))
    }
}
