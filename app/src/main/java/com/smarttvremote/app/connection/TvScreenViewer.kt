package com.smarttvremote.app.connection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.network.AdbClient
import com.smarttvremote.app.network.AdbConnectionManager
import com.smarttvremote.app.network.AdbException
import com.smarttvremote.app.network.AdbFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Live preview of the TV's screen in the Media tab. */
sealed interface TvScreenState {
    data object Off : TvScreenState
    data object Starting : TvScreenState
    data class Live(
        val frame: Bitmap,
        val fps: Float = 0f,
        val black: Boolean = false,
    ) : TvScreenState
    data class Failed(val message: String) : TvScreenState
}

/**
 * Streams the TV's screen to the phone over the shared debugging bridge while
 * the Media tab's preview is open.
 *
 * The Remote Service protocol has no screen-sharing message and nothing can be
 * installed on the TV, so each frame is a `screencap` taken over ADB. The
 * fastest path is the raw `screencap` service on the raw `exec:` pipe: the TV
 * skips PNG compression, the phone skips PNG decoding, and the frame is scaled
 * straight to the preview width. Devices that reject raw capture fall back to
 * `screencap -p` PNG frames.
 *
 * HDMI / AV inputs and DRM-protected video are not part of the Android display
 * SurfaceFlinger composites, so the TV itself returns them as black; the UI
 * explains that instead of pretending otherwise. Polling stops as soon as the
 * preview is closed or the app is backgrounded.
 */
class TvScreenViewer(
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<TvScreenState>(TvScreenState.Off)
    val state: StateFlow<TvScreenState> = _state.asStateFlow()

    private var job: Job? = null

    fun start(device: PairedDevice) {
        if (job?.isActive == true) return
        _state.value = TvScreenState.Starting
        job = scope.launch {
            var preferRaw = true
            var consecutiveMisses = 0
            val frameTimes = ArrayDeque<Long>()
            try {
                while (isActive) {
                    val frame = session.withClient(
                        device = device,
                        timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                        onAuthPrompt = {},
                    ) { client ->
                        val raw = if (preferRaw) {
                            runCatching {
                                client.shellBytes(
                                    command = RAW_CAPTURE_CMD,
                                    timeoutMs = CAPTURE_TIMEOUT_MS,
                                    maxBytes = RAW_MAX_BYTES,
                                    useExec = true,
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                        val fromRaw = raw?.let { decodeRaw(it) }
                        if (fromRaw != null) {
                            fromRaw
                        } else {
                            if (preferRaw) preferRaw = false
                            val png = client.shellBytes(PNG_CAPTURE_CMD, timeoutMs = CAPTURE_TIMEOUT_MS)
                            decodePng(png)
                        }
                    }
                    if (!isActive) break
                    if (frame != null) {
                        consecutiveMisses = 0
                        val now = SystemClock.elapsedRealtime()
                        frameTimes.addLast(now)
                        while (frameTimes.size > 8) frameTimes.removeFirst()
                        val fps = if (frameTimes.size >= 2) {
                            val span = frameTimes.last() - frameTimes.first()
                            if (span > 0L) {
                                ((frameTimes.size - 1) * 1000f / span.toFloat()).coerceIn(0f, 120f)
                            } else {
                                0f
                            }
                        } else {
                            0f
                        }
                        _state.value = TvScreenState.Live(
                            frame = frame,
                            fps = fps,
                            black = looksBlack(frame),
                        )
                    } else if (++consecutiveMisses >= 2) {
                        _state.value = TvScreenState.Failed("Couldn't read the TV screen.")
                        break
                    }
                    // No artificial delay: the next capture starts immediately so
                    // the preview runs as fast as the TV can produce frames.
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                if (isActive) _state.value = TvScreenState.Failed(reasonFor(e))
            } catch (e: Exception) {
                if (isActive) _state.value = TvScreenState.Failed("Couldn't read the TV screen.")
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.value = TvScreenState.Off
    }

    /** Raw `screencap`: 3 little-endian u32 (width, height, PixelFormat) + pixels. */
    private fun decodeRaw(bytes: ByteArray): Bitmap? {
        if (bytes.size < RAW_HEADER_BYTES) return null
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
        if (pixelCount <= 0L || RAW_HEADER_BYTES + pixelCount * bpp > bytes.size) return null
        // Decode straight to preview size with nearest sampling. This avoids
        // allocating a full 4K bitmap and a second IntArray just to scale it
        // down, so each frame costs far less CPU time and memory on the phone.
        val outWidth: Int
        val outHeight: Int
        if (width > TARGET_WIDTH) {
            outWidth = TARGET_WIDTH
            outHeight = ((height.toLong() * TARGET_WIDTH + width / 2) / width).toInt().coerceAtLeast(1)
        } else {
            outWidth = width
            outHeight = height
        }
        val xStep = width.toFloat() / outWidth
        val yStep = height.toFloat() / outHeight
        val rowStride = width * bpp
        val pixels = IntArray(outWidth * outHeight)
        var outIndex = 0
        for (oy in 0 until outHeight) {
            val sy = ((oy + 0.5f) * yStep).toInt().coerceIn(0, height - 1)
            val rowStart = RAW_HEADER_BYTES + sy * rowStride
            for (ox in 0 until outWidth) {
                val sx = ((ox + 0.5f) * xStep).toInt().coerceIn(0, width - 1)
                val offset = rowStart + sx * bpp
                pixels[outIndex++] = when (bpp) {
                    4 -> {
                        val opaque = format == FORMAT_RGBX_8888
                        val r = bytes[offset].toInt() and 0xFF
                        val g = bytes[offset + 1].toInt() and 0xFF
                        val b = bytes[offset + 2].toInt() and 0xFF
                        val a = if (opaque) 0xFF else bytes[offset + 3].toInt() and 0xFF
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
            }
        }
        return try {
            Bitmap.createBitmap(pixels, outWidth, outHeight, Bitmap.Config.ARGB_8888)
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    private fun decodePng(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_WIDTH) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: OutOfMemoryError) {
            return null
        } ?: return null
        return if (decoded.width > TARGET_WIDTH) {
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                TARGET_WIDTH,
                (decoded.height.toLong() * TARGET_WIDTH / decoded.width).toInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== decoded) decoded.recycle()
            scaled
        } else {
            decoded
        }
    }

    /**
     * Cheap check for an all-black capture. Android TV only captures its own
     * display layer, so HDMI/AV inputs and DRM-protected video come back black;
     * the viewer uses this flag to explain that honestly instead of showing a
     * blank rectangle with no context.
     */
    private fun looksBlack(frame: Bitmap): Boolean {
        var dark = 0
        var sampled = 0
        val stepX = (frame.width / 12).coerceAtLeast(1)
        val stepY = (frame.height / 12).coerceAtLeast(1)
        var y = stepY / 2
        while (y < frame.height) {
            var x = stepX / 2
            while (x < frame.width) {
                val pixel = frame.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                if (r + g + b > 36) dark++
                sampled++
                x += stepX
            }
            y += stepY
        }
        return sampled > 0 && dark * 100 / sampled < 1
    }

    private fun readIntLe(source: ByteArray, offset: Int): Int =
        (source[offset].toInt() and 0xFF) or
            ((source[offset + 1].toInt() and 0xFF) shl 8) or
            ((source[offset + 2].toInt() and 0xFF) shl 16) or
            ((source[offset + 3].toInt() and 0xFF) shl 24)

    private fun reasonFor(e: AdbException): String = when (e.failure) {
        AdbFailure.UNREACHABLE ->
            "TV debugging isn't reachable. Turn on USB/Network debugging on the TV."
        AdbFailure.TIMEOUT -> "Timed out waiting for the TV to approve debugging."
        AdbFailure.AUTH_FAILED ->
            "The TV didn't allow debugging. Tap Retry and choose Allow on the TV."
        else -> e.message ?: "Couldn't read the TV screen."
    }

    private companion object {
        const val RAW_CAPTURE_CMD = "screencap"
        const val PNG_CAPTURE_CMD = "screencap -p"
        const val CAPTURE_TIMEOUT_MS = 8_000L
        const val TARGET_WIDTH = 960
        const val RAW_HEADER_BYTES = 12
        const val RAW_MAX_BYTES = 40 * 1024 * 1024
        const val MAX_DIMENSION = 4096
        const val FORMAT_RGBA_8888 = 1
        const val FORMAT_RGBX_8888 = 2
        const val FORMAT_RGB_888 = 3
        const val FORMAT_RGB_565 = 4
    }
}
