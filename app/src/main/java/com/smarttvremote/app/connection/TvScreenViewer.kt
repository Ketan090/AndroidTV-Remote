package com.smarttvremote.app.connection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.RawScreencap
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

    /**
     * Decodes a raw `screencap` frame. The raw header is 12 bytes on Android 9
     * and older and 16 bytes on Android 10+ (an extra dataspace word, verified
     * on an Android 14 TV); [RawScreencap] detects the header length from the
     * payload size and samples straight to preview width.
     */
    private fun decodeRaw(bytes: ByteArray): Bitmap? {
        val frame = RawScreencap.decode(bytes, TARGET_WIDTH) ?: return null
        return try {
            Bitmap.createBitmap(frame.pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888)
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
        const val RAW_MAX_BYTES = 40 * 1024 * 1024
    }
}
