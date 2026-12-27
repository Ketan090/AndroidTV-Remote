package com.smarttvremote.app.data

/**
 * Parser and down-scaler for the raw frames produced by Android's `screencap`
 * command (stdout, no `-p`).
 *
 * Raw layout observed on real devices:
 *  - Android 9 and older: 12-byte header = width, height, pixel format (3 × u32 LE).
 *  - Android 10+ (verified on Android 14): 16-byte header = width, height,
 *    pixel format, dataspace (4 × u32 LE).
 *
 * The header length is derived from the exact byte count (`size -
 * width*height*bytesPerPixel`) so both layouts decode correctly instead of
 * shifting every pixel by a few bytes. Pure Kotlin so it is unit tested on the
 * JVM without Android bitmaps.
 */
object RawScreencap {

    const val MAX_DIMENSION = 4096
    private const val MIN_HEADER_BYTES = 12
    private const val MAX_HEADER_BYTES = 64

    private const val FORMAT_RGBA_8888 = 1
    private const val FORMAT_RGBX_8888 = 2
    private const val FORMAT_RGB_888 = 3
    private const val FORMAT_RGB_565 = 4

    data class Header(
        val width: Int,
        val height: Int,
        val bytesPerPixel: Int,
        val opaqueAlpha: Boolean,
        val headerBytes: Int,
    )

    /** A decoded preview frame as packed ARGB pixels. */
    data class Frame(val width: Int, val height: Int, val pixels: IntArray)

    fun parseHeader(bytes: ByteArray): Header? {
        if (bytes.size < MIN_HEADER_BYTES) return null
        val width = readIntLe(bytes, 0)
        val height = readIntLe(bytes, 4)
        val format = readIntLe(bytes, 8)
        if (width !in 1..MAX_DIMENSION || height !in 1..MAX_DIMENSION) return null
        val bpp = when (format) {
            FORMAT_RGBA_8888, FORMAT_RGBX_8888 -> 4
            FORMAT_RGB_888 -> 3
            FORMAT_RGB_565 -> 2
            else -> return null
        }
        val pixelCount = width.toLong() * height.toLong()
        val dataBytes = pixelCount * bpp
        if (pixelCount <= 0L || dataBytes <= 0L || dataBytes > bytes.size - MIN_HEADER_BYTES) return null
        val headerBytes = bytes.size - dataBytes
        if (headerBytes !in MIN_HEADER_BYTES..MAX_HEADER_BYTES) return null
        return Header(
            width = width,
            height = height,
            bytesPerPixel = bpp,
            opaqueAlpha = format == FORMAT_RGBX_8888,
            headerBytes = headerBytes.toInt(),
        )
    }

    /**
     * Decodes [bytes] and samples it straight down to [targetWidth] (keeping
     * the aspect ratio) using nearest-neighbour sampling. Returns null when the
     * buffer isn't a complete raw capture.
     */
    fun decode(bytes: ByteArray, targetWidth: Int): Frame? {
        val header = parseHeader(bytes) ?: return null
        if (targetWidth < 1) return null
        val width = header.width
        val height = header.height
        val bpp = header.bytesPerPixel
        val outWidth = minOf(targetWidth, width)
        val outHeight = ((height.toLong() * outWidth + width / 2) / width).toInt().coerceAtLeast(1)
        val xStep = width.toFloat() / outWidth
        val yStep = height.toFloat() / outHeight
        val rowStride = width * bpp
        val pixels = IntArray(outWidth * outHeight)
        var outIndex = 0
        for (oy in 0 until outHeight) {
            val sy = ((oy + 0.5f) * yStep).toInt().coerceIn(0, height - 1)
            val rowStart = header.headerBytes + sy * rowStride
            for (ox in 0 until outWidth) {
                val sx = ((ox + 0.5f) * xStep).toInt().coerceIn(0, width - 1)
                val offset = rowStart + sx * bpp
                pixels[outIndex++] = readPixel(bytes, offset, bpp, header.opaqueAlpha)
            }
        }
        return Frame(outWidth, outHeight, pixels)
    }

    private fun readPixel(bytes: ByteArray, offset: Int, bpp: Int, opaqueAlpha: Boolean): Int =
        when (bpp) {
            4 -> {
                val r = bytes[offset].toInt() and 0xFF
                val g = bytes[offset + 1].toInt() and 0xFF
                val b = bytes[offset + 2].toInt() and 0xFF
                val a = if (opaqueAlpha) 0xFF else bytes[offset + 3].toInt() and 0xFF
                (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            3 -> {
                val r = bytes[offset].toInt() and 0xFF
                val g = bytes[offset + 1].toInt() and 0xFF
                val b = bytes[offset + 2].toInt() and 0xFF
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            else -> {
                val value = (bytes[offset].toInt() and 0xFF) or
                    ((bytes[offset + 1].toInt() and 0xFF) shl 8)
                val r5 = (value shr 11) and 0x1F
                val g6 = (value shr 5) and 0x3F
                val b5 = value and 0x1F
                val r = (r5 shl 3) or (r5 shr 2)
                val g = (g6 shl 2) or (g6 shr 4)
                val b = (b5 shl 3) or (b5 shr 2)
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

    private fun readIntLe(source: ByteArray, offset: Int): Int =
        (source[offset].toInt() and 0xFF) or
            ((source[offset + 1].toInt() and 0xFF) shl 8) or
            ((source[offset + 2].toInt() and 0xFF) shl 16) or
            ((source[offset + 3].toInt() and 0xFF) shl 24)
}
