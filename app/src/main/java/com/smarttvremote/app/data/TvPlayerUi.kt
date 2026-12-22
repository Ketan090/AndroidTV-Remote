package com.smarttvremote.app.data

import kotlin.math.roundToInt

/**
 * Playback controls scraped from the TV's own player UI (`uiautomator dump`).
 *
 * Some apps (for example SmartTube on Android TV) do not publish a duration in
 * their media session even though their player shows one and has a tappable
 * seek bar. Reading the real on-screen seek bar lets the phone show the true
 * duration and jump to an exact timestamp by tapping the TV's own bar.
 *
 * Everything here is parsed from what the TV is actually displaying; nothing
 * is estimated or invented. When the controls are hidden the parser returns
 * null and callers keep the last value they saw (or show no duration).
 */
data class TvPlayerUi(
    val packageName: String,
    val currentMs: Long?,
    val totalMs: Long?,
    val seekLeft: Int,
    val seekTop: Int,
    val seekRight: Int,
    val seekBottom: Int,
) {
    val hasSeekBar: Boolean
        get() = seekRight > seekLeft && seekBottom > seekTop

    /** Horizontal TV screen coordinate for [fraction] of the seek bar. */
    fun seekX(fraction: Float): Int =
        (seekLeft + (seekRight - seekLeft) * fraction.coerceIn(0f, 1f)).roundToInt()

    /** Vertical TV screen coordinate at the middle of the seek bar. */
    val seekY: Int
        get() = (seekTop + seekBottom) / 2
}

object TvPlayerUiParser {

    private val NODE_RE = Regex("""<node\b[^>]*>""")
    private val BOUNDS_RE = Regex("""\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]""")
    private val TIME_RE = Regex("""(?<!\d)(\d{1,2}:\d{2}(?::\d{2})?)""")

    fun parse(xml: String): TvPlayerUi? {
        if (xml.isBlank()) return null
        var packageName = ""
        var currentMs: Long? = null
        var totalMs: Long? = null
        var remainingMs: Long? = null
        var seekBounds: IntArray? = null
        var bestScore = Int.MIN_VALUE

        for (node in NODE_RE.findAll(xml)) {
            val tag = node.value
            val id = attr(tag, "resource-id").orEmpty()
            val lowerId = id.lowercase()
            val text = unescape(attr(tag, "text").orEmpty())
            val className = attr(tag, "class").orEmpty()
            if (packageName.isEmpty()) packageName = attr(tag, "package").orEmpty()

            if (text.isNotEmpty()) {
                val time = parseTime(text)
                if (time != null) {
                    when {
                        lowerId.contains("current_time") || lowerId.contains("position") ->
                            currentMs = currentMs ?: time
                        lowerId.contains("total_time") || lowerId.contains("duration") ->
                            totalMs = totalMs ?: time
                        lowerId.contains("remaining") || lowerId.contains("ending") ||
                            lowerId.contains("time_left") ->
                            remainingMs = remainingMs ?: time
                    }
                }
            }

            val looksLikeSeekBar = className.contains("SeekBar", ignoreCase = true) ||
                lowerId.contains("playback_progress") ||
                lowerId.contains("seek_bar") ||
                lowerId.contains("seekbar")
            if (!looksLikeSeekBar) continue
            val bounds = BOUNDS_RE.find(attr(tag, "bounds").orEmpty()) ?: continue
            val left = bounds.groupValues[1].toIntOrNull() ?: continue
            val top = bounds.groupValues[2].toIntOrNull() ?: continue
            val right = bounds.groupValues[3].toIntOrNull() ?: continue
            val bottom = bounds.groupValues[4].toIntOrNull() ?: continue
            val width = right - left
            val height = bottom - top
            if (width <= 0 || height < 0 || width <= height * 2) continue
            var score = width
            if (className.contains("SeekBar", ignoreCase = true)) score += 10_000
            if (lowerId.contains("playback_progress")) score += 8_000
            if (lowerId.contains("seek")) score += 5_000
            if (score > bestScore) {
                bestScore = score
                seekBounds = intArrayOf(left, top, right, bottom)
            }
        }

        val total = totalMs ?: if (currentMs != null && remainingMs != null) {
            currentMs + remainingMs
        } else {
            null
        }
        val bounds = seekBounds
        if (bounds == null && total == null && currentMs == null) return null
        return TvPlayerUi(
            packageName = packageName,
            currentMs = currentMs,
            totalMs = total?.takeIf { it > 0L },
            seekLeft = bounds?.get(0) ?: 0,
            seekTop = bounds?.get(1) ?: 0,
            seekRight = bounds?.get(2) ?: 0,
            seekBottom = bounds?.get(3) ?: 0,
        )
    }

    /** Parses `m:ss`, `mm:ss` or `h:mm:ss`, ignoring prefixes like "Remaining: ". */
    fun parseTime(text: String): Long? {
        val match = TIME_RE.find(text) ?: return null
        val parts = match.groupValues[1].split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60_000L + parts[1] * 1_000L
            3 -> parts[0] * 3_600_000L + parts[1] * 60_000L + parts[2] * 1_000L
            else -> null
        }
    }

    private fun attr(tag: String, name: String): String? {
        val match = Regex("""\s$name="([^"]*)"""").find(tag) ?: return null
        return match.groupValues[1]
    }

    private fun unescape(value: String): String = value
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
}
