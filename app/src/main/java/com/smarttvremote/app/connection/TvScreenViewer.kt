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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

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
 * Fast path: `screenrecord`'s hidden `--output-format=h264` mode writes raw
 * H.264 Annex B frames to stdout. They are read incrementally over an ADB
 * `exec:` stream, decoded on the phone with `MediaCodec` (no Surface/EGL) and
 * shown at the encoder's real frame rate, typically 30 fps. That is a real
 * stream of the TV's display, not duplicated frames; the fps label counts
 * decoded frames only.
 *
 * Fallback: TV builds without raw H.264 streaming fall back to the original
 * per-frame raw `screencap` loop (or PNG frames) which is much slower but
 * still honest. HDMI / AV inputs and DRM-protected video are not part of the
 * Android display SurfaceFlinger composites, so the TV itself returns black
 * for them; the UI explains that instead of pretending otherwise.
 */
class TvScreenViewer(
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<TvScreenState>(TvScreenState.Off)
    val state: StateFlow<TvScreenState> = _state.asStateFlow()

    private var job: Job? = null
    private val runId = AtomicInteger(0)

    @Volatile
    private var stopRequested = false

    fun start(device: PairedDevice) {
        if (job?.isActive == true && !stopRequested) return
        stopRequested = false
        val myRun = runId.incrementAndGet()
        _state.value = TvScreenState.Starting
        job = scope.launch {
            try {
                var useStream = true
                var quickFailures = 0
                while (isActive && isRunActive(myRun)) {
                    if (useStream) {
                        val startedAt = SystemClock.elapsedRealtime()
                        val attempt = runStreamingSession(device, myRun)
                        if (attempt.stopped || !isRunActive(myRun)) break
                        if (!attempt.supported) {
                            // Raw H.264 output isn't available on this TV;
                            // use the slower capture loop for this session.
                            useStream = false
                            continue
                        }
                        val ranMs = SystemClock.elapsedRealtime() - startedAt
                        if (ranMs < STREAM_HEALTHY_MS) quickFailures++ else quickFailures = 0
                        if (quickFailures > MAX_QUICK_FAILURES) {
                            useStream = false
                        }
                        // Otherwise restart the stream (screenrecord's time
                        // limit or a transient stall) and keep going.
                    } else {
                        runScreencapLoop(device, myRun)
                        break
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                if (isRunActive(myRun)) _state.value = TvScreenState.Failed(reasonFor(e))
            } catch (e: Exception) {
                if (isRunActive(myRun)) _state.value = TvScreenState.Failed("Couldn't read the TV screen.")
            }
        }
    }

    fun stop() {
        stopRequested = true
        runId.incrementAndGet()
        _state.value = TvScreenState.Off
    }

    private fun isRunActive(myRun: Int): Boolean = !stopRequested && runId.get() == myRun

    private data class StreamAttempt(
        val supported: Boolean,
        val stopped: Boolean,
    )

    /**
     * Runs one `screenrecord --output-format=h264 -` stream until the command
     * exits, the stream stalls, or the viewer stops. Returns whether real
     * decoded frames were produced (and whether the user stopped the viewer).
     */
    private suspend fun runStreamingSession(device: PairedDevice, myRun: Int): StreamAttempt {
        val frameTimes = ArrayDeque<Long>()
        val frameLock = Any()
        return session.withClient(
            device = device,
            timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
            onAuthPrompt = {},
        ) { client ->
            val decoder = H264StreamDecoder(
                targetWidth = STREAM_TARGET_WIDTH,
                widthHint = STREAM_WIDTH,
                heightHint = STREAM_HEIGHT,
                onFrame = { frame ->
                    if (isRunActive(myRun)) {
                        val now = SystemClock.elapsedRealtime()
                        val fps = synchronized(frameLock) {
                            frameTimes.addLast(now)
                            while (frameTimes.size > FPS_WINDOW) frameTimes.removeFirst()
                            if (frameTimes.size >= 2) {
                                val span = frameTimes.last() - frameTimes.first()
                                if (span > 0L) {
                                    ((frameTimes.size - 1) * 1000f / span.toFloat()).coerceIn(0f, 120f)
                                } else {
                                    0f
                                }
                            } else {
                                0f
                            }
                        }
                        _state.value = TvScreenState.Live(
                            frame = frame,
                            fps = fps,
                            black = looksBlack(frame),
                        )
                    }
                },
            )
            decoder.start()
            val probeStart = SystemClock.elapsedRealtime()
            try {
                client.streamExec(
                    command = STREAM_COMMAND,
                    idleTimeoutMs = STREAM_IDLE_TIMEOUT_MS,
                    maxDurationMs = STREAM_MAX_MS,
                    shouldContinue = {
                        if (!isRunActive(myRun)) return@streamExec false
                        if (decoder.isFailed) return@streamExec false
                        if (decoder.frames() == 0 &&
                            SystemClock.elapsedRealtime() - probeStart > STREAM_PROBE_MS
                        ) {
                            return@streamExec false
                        }
                        true
                    },
                    onChunk = { chunk -> decoder.submit(chunk) },
                )
            } finally {
                // Stop any leftover recorder on the TV and free the decoder.
                runCatching { client.shell(KILL_STREAM_COMMAND, timeoutMs = 5_000L) }
                decoder.stop()
            }
            val frames = decoder.frames()
            StreamAttempt(
                supported = frames > 0,
                stopped = !isRunActive(myRun),
            )
        }
    }

    /** Original capture loop used when H.264 streaming isn't supported. */
    private suspend fun runScreencapLoop(device: PairedDevice, myRun: Int) {
        var preferRaw = true
        var consecutiveMisses = 0
        val frameTimes = ArrayDeque<Long>()
        while (coroutineContext.isActive && isRunActive(myRun)) {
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
            if (!coroutineContext.isActive || !isRunActive(myRun)) break
            if (frame != null) {
                consecutiveMisses = 0
                val now = SystemClock.elapsedRealtime()
                frameTimes.addLast(now)
                while (frameTimes.size > FPS_WINDOW) frameTimes.removeFirst()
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
    }

    /**
     * Decodes a raw `screencap` frame. The raw header is 12 bytes on Android 9
     * and older and 16 bytes on Android 10+ (an extra dataspace word, verified
     * on an Android 14 TV); [RawScreencap] detects the header length from the
     * payload size and samples straight to preview width.
     */
    private fun decodeRaw(bytes: ByteArray): Bitmap? {
        val frame = RawScreencap.decode(bytes, RAW_TARGET_WIDTH) ?: return null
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
        while (bounds.outWidth / (sample * 2) >= RAW_TARGET_WIDTH) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: OutOfMemoryError) {
            return null
        } ?: return null
        return if (decoded.width > RAW_TARGET_WIDTH) {
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                RAW_TARGET_WIDTH,
                (decoded.height.toLong() * RAW_TARGET_WIDTH / decoded.width).toInt().coerceAtLeast(1),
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
        const val RAW_TARGET_WIDTH = 960
        const val RAW_MAX_BYTES = 40 * 1024 * 1024
        const val STREAM_TARGET_WIDTH = 640
        const val STREAM_WIDTH = 1280
        const val STREAM_HEIGHT = 720
        const val STREAM_PROBE_MS = 3_500L
        const val STREAM_IDLE_TIMEOUT_MS = 4_000L
        const val STREAM_MAX_MS = 200_000L
        const val STREAM_HEALTHY_MS = 8_000L
        const val MAX_QUICK_FAILURES = 3
        const val FPS_WINDOW = 12
        const val TMP_DIR = "/data/local/tmp/smarttvremote"
        const val PID_FILE = "$TMP_DIR/screen_stream.pid"
        // 720p at 4 Mbps is smooth for UI motion and well within what Android
        // TV's software/hardware encoders handle (1080p hit encoder errors on
        // a real Android 14 TV).
        const val STREAM_COMMAND =
            "mkdir -p $TMP_DIR; f=$PID_FILE; echo \$\$ > \$f; " +
                "exec screenrecord --output-format=h264 --size 1280x720 --bit-rate 4000000 " +
                "--time-limit 180 -"
        const val KILL_STREAM_COMMAND =
            "f=$PID_FILE; if [ -f \$f ]; then kill -INT \$(cat \$f) 2>/dev/null; rm -f \$f; fi"
    }
}
