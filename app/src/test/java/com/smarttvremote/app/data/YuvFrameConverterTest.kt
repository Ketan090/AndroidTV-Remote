package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class YuvFrameConverterTest {

    private fun buffer(bytes: IntArray): ByteBuffer {
        val out = ByteBuffer.allocate(bytes.size)
        for (b in bytes) out.put(b.toByte())
        out.flip()
        return out
    }

    @Test
    fun whiteAndBlackLimitedRangeValues() {
        val width = 2
        val height = 2
        // Y=235 (white), U=V=128 => RGB 255.
        val white = YuvFrameConverter.convert(
            width, height,
            buffer(intArrayOf(235, 235, 235, 235)), 2,
            buffer(intArrayOf(128)), 1,
            buffer(intArrayOf(128)), 1,
            uvPixelStride = 1,
            targetWidth = 2,
        )!!
        assertEquals(0xFFFFFFFF.toInt(), white.pixels[0])
        // Y=16 (black), U=V=128 => RGB 0.
        val black = YuvFrameConverter.convert(
            width, height,
            buffer(intArrayOf(16, 16, 16, 16)), 2,
            buffer(intArrayOf(128)), 1,
            buffer(intArrayOf(128)), 1,
            uvPixelStride = 1,
            targetWidth = 2,
        )!!
        assertEquals(0xFF000000.toInt(), black.pixels[0])
    }

    @Test
    fun convertsChromaToRedAndBlue() {
        val width = 2
        val height = 2
        // Left chroma sample red-ish (V high), right chroma sample blue-ish (U high).
        val red = YuvFrameConverter.convert(
            width, height,
            buffer(intArrayOf(128, 128, 128, 128)), 2,
            buffer(intArrayOf(128, 128)), 2,
            buffer(intArrayOf(220, 128)), 2,
            uvPixelStride = 1,
            targetWidth = 2,
        )!!
        val redPixel = red.pixels[0]
        assertEquals(0xFF, (redPixel shr 16) and 0xFF)
        assertTrue(((redPixel shr 8) and 0xFF) < 100)
        assertTrue((redPixel and 0xFF) < 160)
        val blue = YuvFrameConverter.convert(
            width, height,
            buffer(intArrayOf(128, 128, 128, 128)), 2,
            buffer(intArrayOf(220)), 1,
            buffer(intArrayOf(128)), 1,
            uvPixelStride = 1,
            targetWidth = 2,
        )!!
        val bluePixel = blue.pixels[0]
        assertEquals(0xFF, bluePixel and 0xFF)
        assertTrue(((bluePixel shr 16) and 0xFF) < 160)
        assertTrue(((bluePixel shr 8) and 0xFF) < 130)
    }

    @Test
    fun honoursRowStridesAndInterleavedChroma() {
        val width = 4
        val height = 2
        // Luma rows padded to 8 bytes. Semi-planar chroma with pixelStride 2.
        val y = ByteBuffer.allocate(16)
        for (row in 0 until 2) {
            for (col in 0 until 4) y.put(row * 8 + col, 235.toByte())
        }
        // Each chroma plane stores its own samples every pixelStride bytes.
        val u = buffer(intArrayOf(128, 0, 128, 0, 128, 0, 128, 0))
        val v = buffer(intArrayOf(128, 0, 128, 0, 128, 0, 128, 0))
        val frame = YuvFrameConverter.convert(
            width, height,
            y, 8,
            u, 4,
            v, 4,
            uvPixelStride = 2,
            targetWidth = 4,
        )!!
        assertEquals(0xFFFFFFFF.toInt(), frame.pixels[0])
        assertEquals(4, frame.width)
        assertEquals(2, frame.height)
    }

    @Test
    fun downsamplesKeepingAspectRatio() {
        val width = 1280
        val height = 720
        val y = ByteBuffer.allocate(width * height)
        for (i in 0 until y.capacity()) y.put(i, 128.toByte())
        val chroma = ByteBuffer.allocate((width / 2) * (height / 2))
        for (i in 0 until chroma.capacity()) chroma.put(i, 128.toByte())
        val frame = YuvFrameConverter.convert(
            width, height,
            y, width,
            chroma.duplicate(), width / 2,
            chroma.duplicate(), width / 2,
            uvPixelStride = 1,
            targetWidth = 640,
        )!!
        assertEquals(640, frame.width)
        assertEquals(360, frame.height)
        assertEquals(640 * 360, frame.pixels.size)
    }

    @Test
    fun rejectsInvalidInput() {
        val empty = ByteBuffer.allocate(0)
        assertNull(YuvFrameConverter.convert(0, 2, empty, 0, empty, 0, empty, 0, 1, 2))
        assertNull(YuvFrameConverter.convert(2, 2, empty, 1, empty, 1, empty, 1, 1, 2))
        assertNotNull(YuvFrameConverter.convert(1, 1, buffer(intArrayOf(128)), 1, buffer(intArrayOf(128)), 1, buffer(intArrayOf(128)), 1, 1, 1))
    }
}
