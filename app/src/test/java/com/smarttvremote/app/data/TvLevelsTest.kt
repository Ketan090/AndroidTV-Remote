package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvLevelsTest {

    @Test
    fun volumePercentUsesReportedMax() {
        assertEquals(48, TvLevels.volumePercent(12, 25))
        assertEquals(100, TvLevels.volumePercent(25, 25))
        assertEquals(0, TvLevels.volumePercent(0, 25))
        assertEquals(67, TvLevels.volumePercent(2, 3))
    }

    @Test
    fun volumePercentNeedsUsableMax() {
        assertNull(TvLevels.volumePercent(3, 0))
        assertNull(TvLevels.volumePercent(3, -1))
    }

    @Test
    fun brightnessPercentConvertsAndroidRange() {
        assertEquals(40, TvLevels.brightnessPercent("102\n"))
        assertEquals(0, TvLevels.brightnessPercent("0"))
        assertEquals(100, TvLevels.brightnessPercent("255"))
        assertEquals(68, TvLevels.brightnessPercent("173"))
        assertEquals(100, TvLevels.brightnessPercent("999"))
    }

    @Test
    fun brightnessPercentRejectsGarbage() {
        assertNull(TvLevels.brightnessPercent(""))
        assertNull(TvLevels.brightnessPercent("null"))
        assertNull(TvLevels.brightnessPercent("-5"))
    }

    @Test
    fun volumePercentFromAdbCmdParsesRange() {
        val out = "[V] will control stream=3 (STREAM_MUSIC)\n" +
            "[V] volume is 15 in range [0..100]\n"
        assertEquals(15, TvLevels.volumePercentFromCmd(out))
        assertEquals(50, TvLevels.volumePercentFromCmd("volume is 7 in range [0..14]"))
        assertNull(TvLevels.volumePercentFromCmd("no volume here"))
        assertNull(TvLevels.volumePercentFromCmd("volume is 3 in range [0..0]"))
    }
}
