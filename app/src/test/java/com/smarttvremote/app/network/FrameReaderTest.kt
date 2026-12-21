package com.smarttvremote.app.network

import com.smarttvremote.app.protocol.ProtoWire
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

class FrameReaderTest {

    /** Returns at most [chunk] bytes per read to exercise partial-read handling. */
    private class DripInputStream(
        private val data: ByteArray,
        private val chunk: Int,
    ) : InputStream() {
        private var position = 0

        override fun read(): Int {
            if (position >= data.size) return -1
            return data[position++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (position >= data.size) return -1
            if (len == 0) return 0
            val count = minOf(len, chunk, data.size - position)
            System.arraycopy(data, position, b, off, count)
            position += count
            return count
        }
    }

    private fun concatenate(vararg payloads: ByteArray): ByteArray {
        var out = ByteArray(0)
        payloads.forEach { out += ProtoWire.frame(it) }
        return out
    }

    @Test
    fun `reads consecutive frames then returns null`() {
        val first = ByteArray(300) { (it % 251).toByte() }
        val second = "second message".toByteArray()
        val reader = FrameReader(ByteArrayInputStream(concatenate(first, second)))

        assertArrayEquals(first, reader.readFrame())
        assertArrayEquals(second, reader.readFrame())
        assertNull(reader.readFrame())
    }

    @Test
    fun `handles reading one byte at a time`() {
        val first = ByteArray(200) { it.toByte() }
        val second = ByteArray(0)
        val third = ByteArray(16_384) { 7 }
        val bytes = concatenate(first, second, third)

        val reader = FrameReader(DripInputStream(bytes, chunk = 1))
        assertArrayEquals(first, reader.readFrame())
        assertArrayEquals(second, reader.readFrame())
        assertArrayEquals(third, reader.readFrame())
        assertNull(reader.readFrame())
    }

    @Test
    fun `handles awkward read boundaries`() {
        val payload = ByteArray(1_000) { (it * 7).toByte() }
        val reader = FrameReader(DripInputStream(ProtoWire.frame(payload), chunk = 13))
        assertArrayEquals(payload, reader.readFrame())
        assertNull(reader.readFrame())
    }

    @Test
    fun `empty stream is a clean end of stream`() {
        assertNull(FrameReader(ByteArrayInputStream(ByteArray(0))).readFrame())
    }

    @Test
    fun `truncated length throws EOFException`() {
        val reader = FrameReader(ByteArrayInputStream(byteArrayOf(0x80.toByte())))
        assertThrows(EOFException::class.java) { reader.readFrame() }
    }

    @Test
    fun `truncated body throws EOFException`() {
        val bytes = ProtoWire.encodeVarint(10) + byteArrayOf(1, 2, 3)
        val reader = FrameReader(ByteArrayInputStream(bytes))
        assertThrows(EOFException::class.java) { reader.readFrame() }
    }

    @Test
    fun `oversized frame length is rejected`() {
        val bytes = ProtoWire.encodeVarint((2L * 1024 * 1024) + 1)
        val reader = FrameReader(ByteArrayInputStream(bytes))
        assertThrows(IOException::class.java) { reader.readFrame() }
    }

    @Test
    fun `overlong varint length is rejected`() {
        val bytes = ByteArray(12) { 0x80.toByte() }
        val reader = FrameReader(ByteArrayInputStream(bytes))
        assertThrows(IOException::class.java) { reader.readFrame() }
    }

    @Test
    fun `frame size at the limit is accepted`() {
        val limit = 2 * 1024 * 1024
        val header = ProtoWire.encodeVarint(limit.toLong())
        // Only the header and a few bytes: the length is valid, the body is short.
        val reader = FrameReader(ByteArrayInputStream(header + byteArrayOf(1, 2)))
        assertThrows(EOFException::class.java) { reader.readFrame() }
        assertEquals(4, header.size)
    }
}
