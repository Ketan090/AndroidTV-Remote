package com.smarttvremote.app.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtoWireTest {

    @Test
    fun `varint encodes and decodes across byte boundaries`() {
        val values = listOf(
            0L, 1L, 127L, 128L, 300L, 16_383L, 16_384L, 123_456L,
            2_465_679L, Int.MAX_VALUE.toLong(), 0xFFFF_FFFFL,
        )
        for (value in values) {
            val encoded = ProtoWire.encodeVarint(value)
            val (decoded, next) = ProtoWire.readVarint(encoded, 0)
            assertEquals("value $value", value, decoded)
            assertEquals("consumed bytes for $value", encoded.size, next)
        }
    }

    @Test
    fun `varint encoding matches known protobuf bytes`() {
        assertEquals("c801", ProtoWire.encodeVarint(200).toHex())
        assertEquals("ff04", ProtoWire.encodeVarint(639).toHex())
        assertEquals("b960", ProtoWire.encodeVarint(12345).toHex())
        assertEquals("00", ProtoWire.encodeVarint(0).toHex())
    }

    @Test
    fun `writer produces canonical field encodings`() {
        val bytes = ProtoWire.build {
            varint(1, 2)
            varint(2, 200)
            string(10, "atvremote")
            message(20) {
                varint(1, 3)
                emptyMessage(2)
                bytes(3, byteArrayOf(1, 2, 3))
                bool(4, true)
            }
        }
        val fields = ProtoWire.parse(bytes)
        assertEquals(2, fields.firstInt(1))
        assertEquals(200, fields.firstInt(2))
        assertEquals("atvremote", fields.firstString(10))
        assertEquals(0, fields.firstInt(99))
        assertFalse(fields.has(99))
        assertTrue(fields.has(20))

        val nested = fields.firstMessage(20)!!
        assertEquals(3, nested.firstInt(1))
        assertTrue(nested.has(2))
        assertArrayEquals(byteArrayOf(1, 2, 3), nested.firstBytes(3))
        assertTrue(nested.firstBool(4))
    }

    @Test
    fun `unknown fields are preserved and skipped by helpers`() {
        // fixed32 (field 60) and fixed64 (field 61) written by hand.
        val withUnknown = ProtoWire.build {
            varint(250, 42)
            string(3, "known")
        } +
            ProtoWire.encodeVarint((60L shl 3) or 5L) + ByteArray(4) { 1 } +
            ProtoWire.encodeVarint((61L shl 3) or 1L) + ByteArray(8) { 2 } +
            ProtoWire.build { varint(62, 7) }
        val fields = ProtoWire.parse(withUnknown)
        assertEquals(42, fields.firstInt(250))
        assertEquals("known", fields.firstString(3))
        assertEquals(7, fields.firstInt(62))
        assertEquals(60, fields.firstOrNull { it.number == 60 }?.number)
        assertEquals(WireType.FIXED32, fields.firstOrNull { it.number == 60 }?.wireType)
        assertEquals(WireType.FIXED64, fields.firstOrNull { it.number == 61 }?.wireType)
    }

    @Test
    fun `message and bytes helpers ignore fields of the wrong wire type`() {
        val payload = ProtoWire.build {
            varint(1, 5)
            string(2, "text")
        }
        val fields = ProtoWire.parse(payload)
        assertEquals(5, fields.firstInt(1))
        assertTrue(fields.firstString(1).isEmpty())
        assertEquals("text", fields.firstString(2))
        assertEquals(0, fields.firstInt(2))
        assertNull(fields.firstMessage(1))

        val nestedPayload = ProtoWire.build {
            message(2) { varint(9, 1) }
            message(2) { varint(10, 2) }
        }
        val nested = ProtoWire.parse(nestedPayload)
        assertEquals(2, nested.allMessages(2).size)
        assertEquals(1, nested.firstMessage(2)?.firstInt(9))
        assertEquals(0, nested.firstMessage(2)?.firstInt(10))
        assertEquals(2, nested.firstMessage(2)?.firstInt(10, 2))
    }

    @Test
    fun `truncated or malformed payloads throw ProtoException`() {
        assertThrows(ProtoException::class.java) { ProtoWire.parse(byteArrayOf(0x08)) }
        assertThrows(ProtoException::class.java) { ProtoWire.parse(byteArrayOf(0x12, 0x05, 0x01)) }
        assertThrows(ProtoException::class.java) { ProtoWire.parse(ByteArray(11) { 0x80.toByte() }) }
        assertThrows(ProtoException::class.java) { ProtoWire.parse(byteArrayOf(0x00, 0x01)) } // field 0
        assertThrows(ProtoException::class.java) { ProtoWire.parse(byteArrayOf(0x0B, 0x00)) } // group wire type
        assertThrows(ProtoException::class.java) { ProtoWire.parse(byteArrayOf(0x0D, 0x00)) } // truncated fixed32
    }

    @Test
    fun `framing prefixes payload with varint length`() {
        val payload = ByteArray(300) { it.toByte() }
        val framed = ProtoWire.frame(payload)
        assertEquals("ac02", framed.copyOfRange(0, 2).toHex())
        assertArrayEquals(payload, framed.copyOfRange(2, framed.size))

        val small = ProtoWire.frame(ByteArray(0))
        assertEquals("00", small.toHex())
    }

    @Test
    fun `zero values are encoded on the wire for explicit fields`() {
        val bytes = ProtoWire.build {
            varint(1, 0)
            string(2, "")
            bytes(3, ByteArray(0))
        }
        val fields = ProtoWire.parse(bytes)
        assertTrue(fields.has(1))
        assertTrue(fields.has(2))
        assertTrue(fields.has(3))
        assertEquals(0, fields.firstInt(1))
        assertEquals("", fields.firstString(2))
        assertArrayEquals(ByteArray(0), fields.firstBytes(3))
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun String.hexBytes(): ByteArray {
    require(length % 2 == 0) { "hex string must have even length" }
    return ByteArray(length / 2) { i ->
        ((Character.digit(this[i * 2], 16) shl 4) or Character.digit(this[i * 2 + 1], 16)).toByte()
    }
}
