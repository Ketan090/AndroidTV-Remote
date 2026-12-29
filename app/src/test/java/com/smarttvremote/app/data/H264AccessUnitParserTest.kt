package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class H264AccessUnitParserTest {

    private fun nal(type: Int, vararg payload: Int): ByteArray {
        val out = ByteArray(1 + payload.size)
        out[0] = type.toByte()
        for (i in payload.indices) out[i + 1] = payload[i].toByte()
        return out
    }

    private fun annexB(vararg nals: ByteArray): ByteArray {
        val out = ByteArray(0)
        var joined = out
        for (nal in nals) {
            val withStart = byteArrayOf(0, 0, 0, 1) + nal
            joined += withStart
        }
        return joined
    }

    /** VCL NAL whose first_mb_in_slice Exp-Golomb code is 0 (top bit set). */
    private fun firstSlice(type: Int = 1, extra: Int = 0x88): ByteArray =
        byteArrayOf(type.toByte(), extra.toByte(), 0x11, 0x22)

    /** VCL NAL whose first_mb_in_slice is non-zero (top bit clear). */
    private fun continuationSlice(): ByteArray =
        byteArrayOf(1, 0x40, 0x33, 0x44)

    @Test
    fun splitsTwoPicturesOnFirstSliceBoundary() {
        val parser = H264AccessUnitParser()
        val stream = annexB(
            nal(9, 0x10), // AUD
            firstSlice(5),
            continuationSlice(),
            firstSlice(1),
        )
        val aus = parser.feed(stream) + parser.flush()
        assertEquals(2, aus.size)
        assertTrue(aus[0].size > 0)
        assertTrue(aus[1].size > 0)
        // First AU holds AUD + IDR + continuation slices.
        assertEquals(3, H264AccessUnitParser.nalUnits(aus[0]).size)
        assertEquals(1, H264AccessUnitParser.nalUnits(aus[1]).size)
    }

    @Test
    fun handlesStartCodesSplitAcrossChunks() {
        val parser = H264AccessUnitParser()
        val stream = annexB(
            nal(7, 0x42, 0x00, 0x1F),
            nal(8, 0xCE),
            firstSlice(5),
            firstSlice(1),
        )
        val out = ArrayList<ByteArray>()
        // Feed one byte at a time to stress start-code detection.
        for (byte in stream) {
            out += parser.feed(byteArrayOf(byte))
        }
        out += parser.flush()
        // SPS/PPS join the first picture; second picture is its own AU.
        assertEquals(2, out.size)
        val firstNals = H264AccessUnitParser.nalUnits(out[0])
        assertEquals(7, firstNals[0][0].toInt() and 0x1F)
        assertEquals(8, firstNals[1][0].toInt() and 0x1F)
        assertEquals(5, firstNals[2][0].toInt() and 0x1F)
    }

    @Test
    fun threeByteStartCodesAreRecognised() {
        val parser = H264AccessUnitParser()
        val stream = byteArrayOf(0, 0, 1) + firstSlice(5) + byteArrayOf(0, 0, 1) + firstSlice(1)
        val aus = parser.feed(stream) + parser.flush()
        assertEquals(2, aus.size)
        assertEquals(1, H264AccessUnitParser.nalUnits(aus[0]).size)
        assertEquals(1, H264AccessUnitParser.nalUnits(aus[1]).size)
    }

    @Test
    fun spsAfterPictureStartsNewAccessUnit() {
        val parser = H264AccessUnitParser()
        val stream = annexB(
            nal(7, 0x42), nal(8, 0xCE), firstSlice(5),
            nal(7, 0x42), nal(8, 0xCE), firstSlice(1),
        )
        val aus = parser.feed(stream) + parser.flush()
        assertEquals(2, aus.size)
        val second = H264AccessUnitParser.nalUnits(aus[1])
        assertEquals(3, second.size)
        assertEquals(7, second[0][0].toInt() and 0x1F)
    }

    @Test
    fun flushEmitsBufferedPictureWithoutTrailingBoundary() {
        val parser = H264AccessUnitParser()
        val stream = annexB(nal(9, 0x10), firstSlice(5), continuationSlice())
        val fromFeed = parser.feed(stream)
        assertTrue(fromFeed.isEmpty())
        val flushed = parser.flush()
        assertEquals(1, flushed.size)
        assertEquals(3, H264AccessUnitParser.nalUnits(flushed[0]).size)
    }

    @Test
    fun nalUnitsTrimsTrailingZeroBytes() {
        val buffer = byteArrayOf(0, 0, 0, 1, 0x65, 0x11, 0x22, 0, 0, 0, 0, 1, 0x41, 0x33, 0, 0)
        val units = H264AccessUnitParser.nalUnits(buffer)
        assertEquals(2, units.size)
        assertEquals(3, units[0].size)
        assertEquals(2, units[1].size)
        assertEquals(0x65, units[0][0].toInt() and 0xFF)
        assertEquals(0x41, units[1][0].toInt() and 0xFF)
    }
}
