package com.smarttvremote.app.data

import java.nio.ByteBuffer

/**
 * Converts a YUV_420_888 frame (as delivered by `MediaCodec.getOutputImage`)
 * to packed ARGB pixels, sampling straight down to a preview width with
 * nearest-neighbour sampling. Pure Kotlin so the colour math and stride
 * handling are unit tested on the JVM.
 */
object YuvFrameConverter {

    data class Frame(val width: Int, val height: Int, val pixels: IntArray)

    fun convert(
        width: Int,
        height: Int,
        y: ByteBuffer,
        yRowStride: Int,
        u: ByteBuffer,
        uRowStride: Int,
        v: ByteBuffer,
        vRowStride: Int,
        uvPixelStride: Int,
        targetWidth: Int,
    ): Frame? {
        if (width <= 0 || height <= 0 || targetWidth < 1) return null
        if (yRowStride < width || uRowStride < 1 || vRowStride < 1 || uvPixelStride < 1) return null
        val outWidth = minOf(targetWidth, width)
        val outHeight = ((height.toLong() * outWidth + width / 2) / width).toInt().coerceAtLeast(1)
        val xStep = width.toFloat() / outWidth
        val yStep = height.toFloat() / outHeight
        val pixels = IntArray(outWidth * outHeight)
        val yLimit = y.limit()
        val uLimit = u.limit()
        val vLimit = v.limit()
        val chromaWidth = (width + 1) / 2
        val chromaHeight = (height + 1) / 2
        var outIndex = 0
        for (oy in 0 until outHeight) {
            val sy = ((oy + 0.5f) * yStep).toInt().coerceIn(0, height - 1)
            val cy = (sy / 2).coerceIn(0, chromaHeight - 1)
            val yRow = sy * yRowStride
            for (ox in 0 until outWidth) {
                val sx = ((ox + 0.5f) * xStep).toInt().coerceIn(0, width - 1)
                val cx = (sx / 2).coerceIn(0, chromaWidth - 1)
                val yIndex = yRow + sx
                val uvIndex = cy * uRowStride + cx * uvPixelStride
                val yValue = if (yIndex < yLimit) y.get(yIndex).toInt() and 0xFF else 16
                val uValue = if (uvIndex < uLimit) u.get(uvIndex).toInt() and 0xFF else 128
                val vValue = if (uvIndex < vLimit) v.get(uvIndex).toInt() and 0xFF else 128
                val c = yValue - 16
                val d = uValue - 128
                val e = vValue - 128
                // BT.709 limited-range YUV -> RGB.
                val r = ((298 * c + 459 * e + 128) shr 8)
                val g = ((298 * c - 55 * d - 136 * e + 128) shr 8)
                val b = ((298 * c + 541 * d + 128) shr 8)
                val rr = r.coerceIn(0, 255)
                val gg = g.coerceIn(0, 255)
                val bb = b.coerceIn(0, 255)
                pixels[outIndex++] = (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        return Frame(outWidth, outHeight, pixels)
    }
}
