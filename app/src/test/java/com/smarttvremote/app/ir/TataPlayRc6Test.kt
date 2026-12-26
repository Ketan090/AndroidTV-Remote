package com.smarttvremote.app.ir

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the Tata Play / Tata Sky HD RC6 encoder against the public LIRC
 * config (`kst164/tata-sky-lircd`) and raw waveform captures of a real Tata Sky
 * HD remote (`MakGulati/tata-sky-remote`), with no Android hardware required.
 */
class TataPlayRc6Test {

    @Test
    fun allDocumentedButtonsArePresentWithExpectedFunctionCodes() {
        val expected = mapOf(
            TataPlayKey.POWER to 0x0C,
            TataPlayKey.MUTE to 0x0D,
            TataPlayKey.VOLUME_UP to 0x10,
            TataPlayKey.VOLUME_DOWN to 0x11,
            TataPlayKey.CHANNEL_UP to 0x20,
            TataPlayKey.CHANNEL_DOWN to 0x21,
            TataPlayKey.UP to 0x58,
            TataPlayKey.DOWN to 0x59,
            TataPlayKey.LEFT to 0x5A,
            TataPlayKey.RIGHT to 0x5B,
            TataPlayKey.OK to 0x5C,
            TataPlayKey.BACK to 0x83,
            TataPlayKey.HOME to 0x84,
            TataPlayKey.GUIDE to 0xCC,
            TataPlayKey.INFO to 0xCB,
            TataPlayKey.HELP to 0x81,
            TataPlayKey.FAVOURITE to 0x3C,
            TataPlayKey.ON_DEMAND to 0x7D,
            TataPlayKey.TV to 0x80,
            TataPlayKey.SETTINGS to 0x7E,
            TataPlayKey.APPS to 0xF5,
            TataPlayKey.PLAN to 0x0E,
            TataPlayKey.REWIND to 0x3D,
            TataPlayKey.PLAY_PAUSE to 0x24,
            TataPlayKey.FAST_FORWARD to 0x28,
            TataPlayKey.RECORD to 0x40,
            TataPlayKey.RED to 0x6D,
            TataPlayKey.GREEN to 0x6E,
            TataPlayKey.YELLOW to 0x6F,
            TataPlayKey.BLUE to 0x70,
            TataPlayKey.DIGIT_0 to 0x00,
            TataPlayKey.DIGIT_1 to 0x01,
            TataPlayKey.DIGIT_2 to 0x02,
            TataPlayKey.DIGIT_3 to 0x03,
            TataPlayKey.DIGIT_4 to 0x04,
            TataPlayKey.DIGIT_5 to 0x05,
            TataPlayKey.DIGIT_6 to 0x06,
            TataPlayKey.DIGIT_7 to 0x07,
            TataPlayKey.DIGIT_8 to 0x08,
            TataPlayKey.DIGIT_9 to 0x09,
        )
        assertEquals(expected.size, TataPlayKey.entries.size)
        expected.forEach { (key, function) ->
            assertEquals("Function code for $key", function, key.function)
        }
        assertEquals(40, TataPlayKey.entries.map { it.function }.toSet().size)
    }

    @Test
    fun frameBitsUseRc6Mode6AWithFixedTrailerAndCommandByte() {
        val bits = TataPlayRc6.frameBits(0x0C)
        assertEquals(25, bits.size)
        // Start bit 1, mode bits 110 (RC6 mode 6A), fixed double-width trailer 0.
        assertArrayEquals(intArrayOf(1, 1, 1, 0, 0), bits.copyOfRange(0, 5))
        // 12 leading zero data bits and the 8-bit command, MSB first.
        assertTrue(bits.copyOfRange(5, 17).all { it == 0 })
        val commandBits = bits.copyOfRange(17, 25).fold(0) { acc, bit -> (acc shl 1) or bit }
        assertEquals(0x0C, commandBits)
        val guideBits = TataPlayRc6.frameBits(0xCC).copyOfRange(17, 25).fold(0) { acc, bit -> (acc shl 1) or bit }
        assertEquals(0xCC, guideBits)
    }

    @Test
    fun frameBitsMatchPublicLircWireValuesAfterRc6Inversion() {
        // The LIRC config stores each 25-bit value as the complement of the
        // on-air bits (its rc6_mask bit is set). This pins our bit order to the
        // published Tata Sky config values.
        fun lircValue(function: Int): Int {
            val bits = TataPlayRc6.frameBits(function)
            val air = bits.fold(0) { acc, bit -> (acc shl 1) or bit }
            return air xor 0x1FFFFFF
        }
        assertEquals(0x03FFFF3, lircValue(TataPlayKey.POWER.function))
        assertEquals(0x03FFF33, lircValue(TataPlayKey.GUIDE.function))
        assertEquals(0x03FFFEF, lircValue(TataPlayKey.VOLUME_UP.function))
        assertEquals(0x03FFFA3, lircValue(TataPlayKey.OK.function))
        assertEquals(0x03FFF7C, lircValue(TataPlayKey.BACK.function))
        assertEquals(0x03FFFFE, lircValue(TataPlayKey.DIGIT_1.function))
        assertEquals(0x03FFFFF, lircValue(TataPlayKey.DIGIT_0.function))
    }

    @Test
    fun everyPatternIsValidAlternatingAndDecodesBackToItsFrameBits() {
        TataPlayKey.entries.forEach { key ->
            val pattern = TataPlayCodes.pattern(key)
            assertTrue("$key pattern even", pattern.size % 2 == 0)
            assertTrue("$key pattern non-empty", pattern.isNotEmpty())
            assertTrue("$key positive durations", pattern.all { it > 0 })
            // Starts with the leader mark and ends with an off duration.
            val expectedFirst = 6 * TataPlayRc6.HALF_BIT_US
            assertEquals("$key leader mark", expectedFirst, pattern[0])
            assertArrayEquals("$key decoded frame bits", TataPlayCodes.frameBits(key), decode(pattern))
        }
    }

    @Test
    fun patternEndsWithTrailingSpaceAndLeavesEmitterOff() {
        val power = TataPlayCodes.pattern(TataPlayKey.POWER)
        assertEquals(TataPlayRc6.TRAILING_SPACE_US, power.last())
        // Mute ends with a '1' bit (off half), so the trailing gap extends that space.
        val mute = TataPlayCodes.pattern(TataPlayKey.MUTE)
        assertEquals(TataPlayRc6.HALF_BIT_US + TataPlayRc6.TRAILING_SPACE_US, mute.last())
        assertEquals(0, mute.size % 2)
    }

    @Test
    fun generatedPatternsMatchRealRecordedRemoteWaveforms() {
        // Raw captures of a real Tata Sky HD remote, from the public
        // MakGulati/tata-sky-remote Arduino sketch. Timings are rounded to
        // half-bit units (444 us) and compared against every duration our
        // encoder emits before the trailing idle space.
        assertCapture(TataPlayKey.POWER, intArrayOf(
            2600, 950, 400, 450, 400, 500, 400, 900, 400, 900, 900, 450,
            400, 450, 400, 500, 400, 450, 450, 450, 400, 450, 400, 500,
            400, 450, 400, 500, 400, 450, 400, 500, 400, 500, 400, 450,
            400, 500, 400, 450, 400, 500, 800, 450, 450, 900, 400, 500, 500,
        ))
        assertCapture(TataPlayKey.GUIDE, intArrayOf(
            2600, 900, 400, 500, 400, 450, 450, 900, 400, 900, 850, 450,
            400, 500, 400, 450, 400, 500, 400, 500, 350, 500, 400, 500,
            350, 500, 400, 500, 350, 500, 400, 500, 400, 450, 850, 450,
            450, 900, 400, 450, 850, 450, 450, 900, 400, 450, 400,
        ))
        assertCapture(TataPlayKey.VOLUME_UP, intArrayOf(
            2550, 950, 400, 450, 400, 500, 400, 900, 400, 950, 800, 500,
            400, 450, 400, 500, 400, 450, 400, 500, 400, 450, 400, 500,
            400, 500, 350, 500, 400, 500, 350, 500, 400, 500, 400, 450,
            400, 500, 350, 500, 850, 900, 400, 500, 350, 500, 400, 500, 400,
        ))
        assertCapture(TataPlayKey.LEFT, intArrayOf(
            2550, 950, 400, 500, 400, 450, 450, 850, 400, 950, 800, 500,
            400, 500, 350, 500, 400, 500, 350, 500, 400, 500, 400, 450,
            400, 500, 400, 450, 400, 500, 450, 400, 400, 500, 400, 450,
            850, 900, 850, 500, 350, 950, 800, 950, 400,
        ))
        assertCapture(TataPlayKey.UP, intArrayOf(
            2550, 950, 400, 500, 400, 450, 400, 950, 400, 900, 850, 450,
            400, 500, 400, 450, 400, 500, 400, 450, 400, 500, 400, 450,
            400, 500, 400, 450, 400, 500, 400, 450, 400, 500, 400, 500,
            800, 950, 800, 500, 400, 900, 400, 450, 400, 500, 400,
        ))
        assertCapture(TataPlayKey.OK, intArrayOf(
            2550, 950, 400, 500, 400, 450, 400, 950, 350, 950, 850, 450,
            400, 500, 400, 450, 400, 500, 400, 450, 400, 500, 400, 450,
            400, 500, 400, 450, 400, 500, 400, 450, 400, 500, 400, 450,
            850, 900, 850, 500, 400, 450, 400, 900, 400, 500, 400,
        ))
    }

    @Test
    fun repeatsAreIdenticalBecauseTrailerIsFixedForTataPlay() {
        val first = TataPlayCodes.pattern(TataPlayKey.VOLUME_UP)
        val second = TataPlayCodes.pattern(TataPlayKey.VOLUME_UP)
        assertArrayEquals(first, second)
    }

    private fun assertCapture(key: TataPlayKey, raw: IntArray) {
        val pattern = TataPlayCodes.pattern(key).toMutableList()
        pattern[pattern.lastIndex] -= TataPlayRc6.TRAILING_SPACE_US
        if (pattern.last() == 0) pattern.removeAt(pattern.lastIndex)
        val generatedUnits = pattern.map { it / TataPlayRc6.HALF_BIT_US }
        val recordedUnits = raw.map { Math.round(it / TataPlayRc6.HALF_BIT_US.toFloat()) }
        assertEquals("Capture length for $key", recordedUnits.size, generatedUnits.size)
        assertEquals("Waveform for $key", recordedUnits, generatedUnits)
    }

    /** Decodes an Android pattern back to the 25 on-air bits (test helper). */
    private fun decode(pattern: IntArray): IntArray {
        val adjusted = pattern.copyOf()
        adjusted[adjusted.lastIndex] -= TataPlayRc6.TRAILING_SPACE_US
        val entries = adjusted.toList().dropLastWhile { it == 0 }
        val cells = ArrayList<Char>()
        entries.forEachIndexed { index, duration ->
            assertEquals("duration multiple of half-bit", 0, duration % TataPlayRc6.HALF_BIT_US)
            val units = duration / TataPlayRc6.HALF_BIT_US
            assertTrue("duration positive", units > 0)
            repeat(units) { cells.add(if (index % 2 == 0) 'M' else 'S') }
        }
        assertEquals("leader cells", "MMMMMMSS", cells.subList(0, 8).joinToString(""))
        val body = cells.subList(8, cells.size)
        val bits = ArrayList<Int>(TataPlayRc6.FRAME_BITS)
        var pos = 0
        for (index in 0 until TataPlayRc6.FRAME_BITS) {
            if (index == TataPlayRc6.TRAILER_INDEX) {
                val four = body.subList(pos, pos + 4).joinToString("")
                bits.add(
                    when (four) {
                        "MMSS" -> 1
                        "SSMM" -> 0
                        else -> error("Invalid double-width trailer cells: $four")
                    },
                )
                pos += 4
            } else {
                val two = body.subList(pos, pos + 2).joinToString("")
                bits.add(
                    when (two) {
                        "MS" -> 1
                        "SM" -> 0
                        else -> error("Invalid Manchester cells: $two")
                    },
                )
                pos += 2
            }
        }
        assertEquals("all waveform cells consumed", body.size, pos)
        return bits.toIntArray()
    }
}
