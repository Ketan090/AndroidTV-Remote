package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

/**
 * Raw `screencap` parsing verified against real output: an Android 14 Google TV
 * (R10G, 1920x1080, RGBA_8888) writes a 16-byte header (width, height, format,
 * dataspace), while older devices write 12 bytes. Getting this wrong shifts
 * every pixel, so both layouts are locked down here.
 */
class RawScreencapTest {

    private fun header(varint: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (v in varint) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        return out.toByteArray()
    }

    private fun rgbaFrame(withDataspace: Boolean, format: Int = 1): ByteArray {
        val out = ByteArrayOutputStream()
        val words = if (withDataspace) intArrayOf(2, 1, format, 1) else intArrayOf(2, 1, format)
        out.write(header(words))
        // 2 pixels: opaque red-ish and semi-transparent teal.
        out.write(byteArrayOf(0x10, 0x20, 0x30, 0xFF.toByte()))
        out.write(byteArrayOf(0x40, 0x50, 0x60, 0x80.toByte()))
        return out.toByteArray()
    }

    @Test
    fun sixteenByteHeaderFromAndroid14DecodesPixelsFromAfterDataspace() {
        val bytes = rgbaFrame(withDataspace = true)
        assertEquals(16 + 8, bytes.size)
        val header = RawScreencap.parseHeader(bytes)
        assertNotNull(header)
        assertEquals(2, header!!.width)
        assertEquals(1, header.height)
        assertEquals(4, header.bytesPerPixel)
        assertEquals(16, header.headerBytes)

        val frame = RawScreencap.decode(bytes, targetWidth = 2)!!
        assertEquals(2, frame.width)
        assertEquals(1, frame.height)
        assertEquals(0xFF102030.toInt(), frame.pixels[0])
        assertEquals(0x80405060.toInt(), frame.pixels[1])
    }

    @Test
    fun twelveByteHeaderFromOlderAndroidStillDecodes() {
        val bytes = rgbaFrame(withDataspace = false)
        assertEquals(12 + 8, bytes.size)
        val header = RawScreencap.parseHeader(bytes)!!
        assertEquals(12, header.headerBytes)
        val frame = RawScreencap.decode(bytes, targetWidth = 2)!!
        assertEquals(0xFF102030.toInt(), frame.pixels[0])
        assertEquals(0x80405060.toInt(), frame.pixels[1])
    }

    @Test
    fun rgbxForcesOpaqueAlphaAndRgb565ExpandsChannels() {
        val rgbx = rgbaFrame(withDataspace = true, format = 2)
        val frameX = RawScreencap.decode(rgbx, targetWidth = 2)!!
        assertEquals(0xFF102030.toInt(), frameX.pixels[0])
        assertEquals(0xFF405060.toInt(), frameX.pixels[1])

        val rgb565 = ByteArrayOutputStream().apply {
            write(header(intArrayOf(2, 1, 4, 1)))
            // 0xF800 = pure red; 0x07E0 = pure green, both little-endian.
            write(byteArrayOf(0x00, 0xF8.toByte(), 0xE0.toByte(), 0x07))
        }.toByteArray()
        val frame565 = RawScreencap.decode(rgb565, targetWidth = 2)!!
        assertEquals(0xFFFF0000.toInt(), frame565.pixels[0])
        assertEquals(0xFF00FF00.toInt(), frame565.pixels[1])
    }

    @Test
    fun downsamplesStraightToPreviewWidth() {
        // 4x2 frame with unique red values per column and row.
        val out = ByteArrayOutputStream()
        out.write(header(intArrayOf(4, 2, 1, 1)))
        var value = 0
        for (y in 0 until 2) {
            for (x in 0 until 4) {
                value++
                out.write(byteArrayOf(value.toByte(), 0, 0, 0xFF.toByte()))
            }
        }
        val frame = RawScreencap.decode(out.toByteArray(), targetWidth = 2)!!
        assertEquals(2, frame.width)
        assertEquals(1, frame.height)
        // Nearest sampling picks row 1, columns 1 and 3 → values 6 and 8.
        assertEquals(0xFF060000.toInt(), frame.pixels[0])
        assertEquals(0xFF080000.toInt(), frame.pixels[1])

        // A target wider than the capture keeps the original size.
        val full = RawScreencap.decode(out.toByteArray(), targetWidth = 960)!!
        assertEquals(4, full.width)
        assertEquals(2, full.height)
    }

    @Test
    fun rejectsWrongSizesAndInvalidHeaders() {
        assertNull(RawScreencap.decode(ByteArray(0), 2))
        assertNull(RawScreencap.decode(ByteArray(12), 2))
        // Header only announces 1920x1080 but the payload is short.
        val truncated = header(intArrayOf(1920, 1080, 1, 1)) + ByteArray(16)
        assertNull(RawScreencap.decode(truncated, 960))
        // Unsupported pixel format (e.g. YUV) is rejected instead of guessed.
        val yuv = header(intArrayOf(2, 1, 0x11, 1)) + ByteArray(8)
        assertNull(RawScreencap.parseHeader(yuv))
        // Header alone with no pixels is not a frame.
        val headerOnly = header(intArrayOf(2, 1, 1, 1))
        assertNull(RawScreencap.decode(headerOnly, 2))
    }
}
