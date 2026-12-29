package com.smarttvremote.app.data

/**
 * Parser for the icon bundle written on the TV by the shell-side
 * `TvIconExtractor` helper (see tools/tv-icon-extractor). Keeping the format
 * parsing pure Kotlin makes it unit testable on the JVM.
 *
 * Layout (big-endian):
 *  - 4 bytes magic `STVI`
 *  - repeated records until end of buffer:
 *    int32 package-name length, UTF-8 package name,
 *    int32 PNG length, PNG bytes.
 */
object TvIconBundle {

    private const val MAGIC = 0x53545649 // "STVI"
    private const val MAX_NAME_BYTES = 512
    private const val MAX_PNG_BYTES = 512 * 1024

    /**
     * Parses [bytes] into package name -> PNG bytes. Returns an empty map when
     * the magic is missing or the buffer is not a valid bundle; individual
     * records after a corruption point are ignored.
     */
    fun parse(bytes: ByteArray): Map<String, ByteArray> {
        if (bytes.size < 8) return emptyMap()
        val reader = Reader(bytes)
        if (reader.int() != MAGIC) return emptyMap()
        val result = LinkedHashMap<String, ByteArray>()
        while (reader.remaining() >= 4) {
            val nameLength = reader.int()
            if (nameLength !in 1..MAX_NAME_BYTES || nameLength > reader.remaining()) break
            val name = String(reader.bytes(nameLength), Charsets.UTF_8)
            if (reader.remaining() < 4) break
            val pngLength = reader.int()
            if (pngLength !in 8..MAX_PNG_BYTES || pngLength > reader.remaining()) break
            val png = reader.bytes(pngLength)
            if (png[0] == 0x89.toByte() && png[1] == 0x50.toByte()) {
                result[name] = png
            }
        }
        return result
    }

    private class Reader(private val data: ByteArray) {
        private var offset = 0

        fun remaining(): Int = data.size - offset

        fun int(): Int {
            val value = ((data[offset].toInt() and 0xFF) shl 24) or
                ((data[offset + 1].toInt() and 0xFF) shl 16) or
                ((data[offset + 2].toInt() and 0xFF) shl 8) or
                (data[offset + 3].toInt() and 0xFF)
            offset += 4
            return value
        }

        fun bytes(count: Int): ByteArray {
            val out = data.copyOfRange(offset, offset + count)
            offset += count
            return out
        }
    }
}
