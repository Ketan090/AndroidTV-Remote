package com.smarttvremote.app.data

/** Playback state reported by the TV's media session (if any). */
enum class PlaybackStatus(val label: String, val isActive: Boolean) {
    PLAYING("Playing", true),
    PAUSED("Paused", true),
    BUFFERING("Buffering", true),
    FAST_FORWARDING("Fast-forwarding", true),
    REWINDING("Rewinding", true),
    STOPPED("Stopped", false),
    UNKNOWN("Media", false),
}

/**
 * Real now-playing information read from the TV's media session over the
 * debugging bridge. Only fields the TV actually reports are populated:
 * duration stays null when the TV doesn't publish it, and position stays 0
 * when the playing app doesn't update it.
 */
data class TvNowPlaying(
    val packageName: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val status: PlaybackStatus,
    val positionMs: Long,
    val durationMs: Long?,
    val speed: Float,
    val updatedElapsedMs: Long,
) {
    val hasProgress: Boolean
        get() = durationMs != null && durationMs > 0 && positionMs >= 0

    val progress: Float?
        get() = durationMs
            ?.takeIf { it > 0 && positionMs >= 0 }
            ?.let { (positionMs.toFloat() / it.toFloat()).coerceIn(0f, 1f) }
}

/**
 * Parses the output of `dumpsys media_session` into the active session.
 *
 * The dump format is not a public API, so this parser is deliberately
 * defensive: it picks an active session in a playback state, prefers the
 * system's media-button session, and tolerates missing metadata, commas in
 * titles and unknown states. It never invents fields that aren't present.
 */
object TvNowPlayingParser {

    private val MEDIA_BUTTON_RE = Regex("""Media button session is (.+)""")
    private val PACKAGE_RE = Regex("""^\s+package=(\S+)\s*$""")
    private val ACTIVE_RE = Regex("""^\s+active=(true|false)\s*$""")
    private val STATE_RE = Regex(
        """state=PlaybackState \{state=([A-Z_]+)\((-?\d+)\), position=(-?\d+), buffered position=(-?\d+), speed=([-+0-9.Ee]+), updated=(-?\d+)""",
    )
    private val DURATION_RE = Regex("""\bduration(?:Ms)?=(-?\d+)""")
    private val METADATA_RE = Regex("""^\s+metadata: size=\d+, description=(.*)$""")

    fun parse(dump: String): TvNowPlaying? {
        val mediaButton = MEDIA_BUTTON_RE.find(dump)
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?.takeUnless { it == "null" }
            ?.substringBefore(" (userId=")

        val sessions = extractBlocks(dump)
            .mapNotNull { parseBlock(it) }
        if (sessions.isEmpty()) return null

        val active = sessions.filter { it.active && it.status.isActive }
        if (active.isEmpty()) return null
        val chosen = active.firstOrNull { session ->
            mediaButton != null && session.header.contains(mediaButton)
        } ?: active.first()
        return chosen.toNowPlaying()
    }

    private fun extractBlocks(dump: String): List<String> {
        val lines = dump.lines()
        val headerIndex = lines.indexOfFirst { it.contains("Sessions Stack") }
        if (headerIndex < 0) return emptyList()
        val blocks = mutableListOf<StringBuilder>()
        for (index in headerIndex + 1 until lines.size) {
            val line = lines[index]
            if (line.startsWith("Audio playback") || line.startsWith("Media session config")) break
            val leading = line.takeWhile { it == ' ' }.length
            if (leading == 4 && line.length > 4 && line[4] != ' ') {
                blocks.add(StringBuilder(line))
            } else if (blocks.isNotEmpty()) {
                blocks.last().append('\n').append(line)
            }
        }
        return blocks.map { it.toString() }
    }

    private fun parseBlock(block: String): ParsedSession? {
        val lines = block.lines()
        val header = lines.firstOrNull()?.trim().orEmpty()
        val packageName = lines.firstNotNullOfOrNull { PACKAGE_RE.matchEntire(it)?.groupValues?.get(1) }
            ?: return null
        val active = lines.any { ACTIVE_RE.matchEntire(it)?.groupValues?.get(1) == "true" }
        val stateLine = lines.firstOrNull { it.contains("state=PlaybackState") } ?: return null
        val stateMatch = STATE_RE.find(stateLine) ?: return null
        val status = statusFor(stateMatch.groupValues[1])
        val positionMs = stateMatch.groupValues[3].toLongOrNull() ?: -1L
        val speed = stateMatch.groupValues[5].toFloatOrNull() ?: 0f
        val updated = stateMatch.groupValues[6].toLongOrNull() ?: 0L
        val durationMs = DURATION_RE.find(stateLine)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull()
            ?.takeIf { it > 0 }
        val description = lines.firstNotNullOfOrNull { line ->
            METADATA_RE.matchEntire(line)?.groupValues?.get(1)
        }
        val (title, artist, album) = parseDescription(description)
        return ParsedSession(
            header = header,
            packageName = packageName,
            active = active,
            status = status,
            positionMs = positionMs,
            durationMs = durationMs,
            speed = speed,
            updatedElapsedMs = updated,
            title = title,
            artist = artist,
            album = album,
        )
    }

    private fun parseDescription(raw: String?): Triple<String?, String?, String?> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "null") return Triple(null, null, null)
        val parts = text.split(", ").map { it.trim() }
        fun clean(value: String?): String? = value
            ?.takeUnless { it.isEmpty() || it == "null" }
            ?.takeUnless { it.equals("Unknown Artist", ignoreCase = true) }
            ?.takeUnless { it.equals("Unknown Album", ignoreCase = true) }

        return when {
            parts.size >= 3 -> Triple(
                clean(parts.dropLast(2).joinToString(", ")),
                clean(parts[parts.size - 2]),
                clean(parts.last()),
            )
            parts.size == 2 -> Triple(clean(parts[0]), clean(parts[1]), null)
            else -> Triple(clean(parts[0]), null, null)
        }
    }

    private fun statusFor(name: String): PlaybackStatus = when (name.uppercase()) {
        "PLAYING", "SKIPPING_TO_NEXT", "SKIPPING_TO_PREVIOUS", "SKIPPING_TO_QUEUE_ITEM" -> PlaybackStatus.PLAYING
        "PAUSED" -> PlaybackStatus.PAUSED
        "BUFFERING", "CONNECTING" -> PlaybackStatus.BUFFERING
        "FAST_FORWARDING" -> PlaybackStatus.FAST_FORWARDING
        "REWINDING" -> PlaybackStatus.REWINDING
        "STOPPED", "NONE", "ERROR", "IDLE" -> PlaybackStatus.STOPPED
        else -> PlaybackStatus.UNKNOWN
    }

    private data class ParsedSession(
        val header: String,
        val packageName: String,
        val active: Boolean,
        val status: PlaybackStatus,
        val positionMs: Long,
        val durationMs: Long?,
        val speed: Float,
        val updatedElapsedMs: Long,
        val title: String?,
        val artist: String?,
        val album: String?,
    ) {
        fun toNowPlaying() = TvNowPlaying(
            packageName = packageName,
            title = title,
            artist = artist,
            album = album,
            status = status,
            positionMs = positionMs,
            durationMs = durationMs,
            speed = speed,
            updatedElapsedMs = updatedElapsedMs,
        )
    }
}
