package com.smarttvremote.app.data

import kotlin.math.roundToInt

/** Percentage helpers for the TV's volume and brightness readouts. */
object TvLevels {

    /** Android's `Settings.System.SCREEN_BRIGHTNESS` full-scale value. */
    const val SCREEN_BRIGHTNESS_MAX = 255

    private val ADB_VOLUME_PATTERN =
        Regex("""volume is (\d+) in range \[(\d+)\.\.(\d+)]""")

    /**
     * Volume percentage from the level/max reported by the TV in
     * `RemoteSetVolumeLevel`, or null when the TV hasn't reported a usable max.
     */
    fun volumePercent(level: Int, max: Int): Int? {
        if (max <= 0) return null
        if (level <= 0) return 0
        return (level.toDouble() * 100.0 / max.toDouble()).roundToInt().coerceIn(0, 100)
    }

    /**
     * Parses the real music-stream level from `cmd media_session volume --stream
     * 3 --get` (`[V] volume is 15 in range [0..100]`) into a 0..100 percentage.
     * Used only as a fallback when the TV hasn't pushed `RemoteSetVolumeLevel`.
     */
    fun volumePercentFromCmd(output: String): Int? {
        val match = ADB_VOLUME_PATTERN.find(output) ?: return null
        val level = match.groupValues[1].toIntOrNull() ?: return null
        val max = match.groupValues[3].toIntOrNull() ?: return null
        if (max <= 0) return null
        return (level.toDouble() * 100.0 / max.toDouble()).roundToInt().coerceIn(0, 100)
    }

    /**
     * Parses the raw output of `settings get system screen_brightness` (0..255)
     * into a 0..100 percentage, or null when the value isn't a number.
     */
    fun brightnessPercent(rawSetting: String): Int? {
        val raw = rawSetting.lineSequence()
            .mapNotNull { it.trim().toIntOrNull() }
            .firstOrNull() ?: return null
        if (raw < 0) return null
        val clamped = raw.coerceAtMost(SCREEN_BRIGHTNESS_MAX)
        return (clamped.toDouble() * 100.0 / SCREEN_BRIGHTNESS_MAX.toDouble())
            .roundToInt()
            .coerceIn(0, 100)
    }
}
