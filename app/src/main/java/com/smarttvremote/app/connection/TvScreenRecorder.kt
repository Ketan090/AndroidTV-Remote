package com.smarttvremote.app.connection

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.network.AdbClient
import com.smarttvremote.app.network.AdbConnectionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** State of the TV screen recorder. */
sealed interface TvRecordingState {
    data object Idle : TvRecordingState
    data object Starting : TvRecordingState
    data class Recording(val startedAtElapsedMs: Long, val maxSeconds: Int) : TvRecordingState
    data object Finishing : TvRecordingState
}

/**
 * Records the TV's own display over the debugging bridge using Android's
 * built-in `screenrecord`, then pulls the finished MP4 to the phone's gallery.
 *
 * `screenrecord` is part of every Android 5+ TV, so nothing is installed on the
 * TV. It captures video only (no sound) up to [MAX_SECONDS] seconds, and — like
 * the live preview — it composites Android's display only, so HDMI / AV inputs
 * and DRM-protected video stay black. The manager never reports a file as saved
 * unless the TV really produced a non-empty MP4 and it was copied to the phone.
 */
class TvScreenRecorder(
    private val context: Context,
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<TvRecordingState>(TvRecordingState.Idle)
    val state: StateFlow<TvRecordingState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 16)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    private var startJob: Job? = null
    private var stopJob: Job? = null
    private var autoStopJob: Job? = null
    private var messageId = 0L

    private var activeDevice: PairedDevice? = null
    private var remotePath: String? = null
    private var remotePid: Int? = null

    val isActive: Boolean
        get() = _state.value !is TvRecordingState.Idle

    private fun notify(text: String, ok: Boolean) {
        _messages.tryEmit(UiMessage(++messageId, text, if (ok) MessageTone.SUCCESS else MessageTone.ERROR))
    }

    /** Starts a fresh recording on [device]. Ignored while one is already running. */
    fun start(device: PairedDevice) {
        if (isActive) return
        _state.value = TvRecordingState.Starting
        activeDevice = device
        val path = "/data/local/tmp/smarttvremote_rec_${System.currentTimeMillis()}.mp4"
        remotePath = path
        startJob = scope.launch {
            try {
                val outcome = session.withClient(
                    device = device,
                    timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                    onAuthPrompt = {},
                ) { client ->
                    val binary = client.shell(FIND_SCREENRECORD, timeoutMs = 10_000L).trim()
                    if (binary.isEmpty() || binary.contains("not found")) {
                        return@withClient StartOutcome(false, "This TV doesn't have the screenrecord tool.")
                    }
                    val output = client.shell(startCommand(path), timeoutMs = 15_000L).trim()
                    val pid = output.lineSequence()
                        .mapNotNull { it.trim().toIntOrNull() }
                        .lastOrNull()
                    if (pid == null || pid <= 0) {
                        StartOutcome(false, "The TV didn't start screen recording.")
                    } else {
                        // Give the encoder a moment, then confirm the process
                        // is really alive. Some TVs refuse the capture size
                        // (seen on an Android 14 Google TV where 1080p failed
                        // with encoder error -38 while 720p worked); report
                        // that honestly instead of pretending to record.
                        delay(START_CHECK_DELAY_MS)
                        val alive = runCatching {
                            client.shell(
                                "kill -0 $pid 2>/dev/null && echo __ALIVE__ || echo __GONE__",
                                timeoutMs = 8_000L,
                            )
                        }.getOrDefault("")
                        if (!alive.contains("__ALIVE__")) {
                            runCatching { client.shell("rm -f ${quote(path)}", timeoutMs = 8_000L) }
                            StartOutcome(
                                false,
                                "The TV's screen recorder couldn't start (the video encoder refused 720p).",
                            )
                        } else {
                            remotePid = pid
                            StartOutcome(true, "")
                        }
                    }
                }
                if (!outcome.ok) {
                    reset()
                    notify(outcome.message, ok = false)
                    return@launch
                }
                val startedAt = SystemClock.elapsedRealtime()
                _state.value = TvRecordingState.Recording(startedAt, MAX_SECONDS)
                autoStopJob?.cancel()
                autoStopJob = scope.launch {
                    // screenrecord exits by itself at --time-limit; give it a
                    // moment to finalise the MP4, then pull it across.
                    delay((MAX_SECONDS + 2) * 1000L)
                    val current = _state.value
                    if (current is TvRecordingState.Recording && current.startedAtElapsedMs == startedAt) {
                        stop()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reset()
                notify("Couldn't start recording: ${e.message ?: "unknown error"}", ok = false)
            }
        }
    }

    /** Stops the recording, waits for the MP4 to finalise and saves it on the phone. */
    fun stop() {
        val device = activeDevice ?: return
        val state = _state.value
        if (state is TvRecordingState.Starting || state is TvRecordingState.Finishing || state is TvRecordingState.Idle) return
        val path = remotePath
        val pid = remotePid
        autoStopJob?.cancel()
        autoStopJob = null
        _state.value = TvRecordingState.Finishing
        stopJob = scope.launch {
            try {
                val saved = session.withClient(
                    device = device,
                    timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                    onAuthPrompt = {},
                ) { client ->
                    if (pid != null) {
                        runCatching { client.shell("kill -INT $pid", timeoutMs = 10_000L) }
                    }
                    // Wait for screenrecord to finish writing the moov atom.
                    var waited = 0
                    while (pid != null && waited < STOP_WAIT_MS) {
                        val alive = runCatching {
                            client.shell("kill -0 $pid 2>/dev/null && echo __ALIVE__ || echo __GONE__", timeoutMs = 8_000L)
                        }.getOrDefault("")
                        if (!alive.contains("__ALIVE__")) break
                        delay(250L)
                        waited += 250
                    }
                    // Give the filesystem a short moment after the process exits.
                    delay(350L)
                    if (path == null) return@withClient SaveOutcome(false, "The recording file is missing.")
                    val size = client.shell("stat -c %s ${quote(path)} 2>/dev/null", timeoutMs = 10_000L)
                        .trim()
                        .lineSequence()
                        .mapNotNull { it.toLongOrNull() }
                        .firstOrNull() ?: 0L
                    if (size <= 0L) {
                        runCatching { client.shell("rm -f ${quote(path)}", timeoutMs = 10_000L) }
                        return@withClient SaveOutcome(false, "The TV didn't record anything (it may be on an HDMI/AV input).")
                    }
                    val temp = File(recordingDir(), "rec_${System.currentTimeMillis()}.mp4")
                    try {
                        FileOutputStream(temp).use { out ->
                            client.pull(remotePath = path, sink = out, totalBytes = size, timeoutMs = PULL_TIMEOUT_MS)
                        }
                        runCatching { client.shell("rm -f ${quote(path)}", timeoutMs = 10_000L) }
                        val where = saveVideo(temp)
                        SaveOutcome(true, where)
                    } catch (e: Exception) {
                        runCatching { temp.delete() }
                        throw e
                    }
                }
                reset()
                if (saved.ok) notify("Recording saved to ${saved.message}", ok = true)
                else notify(saved.message, ok = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reset()
                notify("Couldn't save the recording: ${e.message ?: "unknown error"}", ok = false)
            }
        }
    }

    /** Stops and waits for the MP4 to be pulled and saved (used when backgrounding). */
    suspend fun stopAndWait() {
        if (_state.value is TvRecordingState.Starting) {
            // Let the start handshake finish so we know whether there is a
            // real recording to stop before closing the debugging bridge.
            startJob?.join()
        }
        stop()
        stopJob?.join()
    }

    /** Drops the recording without saving (used only if the app is destroyed mid-capture). */
    fun cancel() {
        startJob?.cancel()
        stopJob?.cancel()
        autoStopJob?.cancel()
        startJob = null
        stopJob = null
        autoStopJob = null
        reset()
    }

    private fun reset() {
        _state.value = TvRecordingState.Idle
        activeDevice = null
        remotePath = null
        remotePid = null
    }

    private fun recordingDir(): File =
        File(context.cacheDir, "tv-recordings").apply { mkdirs() }

    private fun saveVideo(source: File): String {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val name = "tv-recording-$stamp.mp4"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Smart TV Remote")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("The phone's Movies folder is unavailable.")
            try {
                val out = resolver.openOutputStream(uri) ?: error("Couldn't open Movies.")
                out.use { target -> FileInputStream(source).use { input -> input.copyTo(target) } }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            } finally {
                runCatching { source.delete() }
            }
            return "Movies/Smart TV Remote/$name"
        }
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        val dir = File(base, "Smart TV Remote").apply { mkdirs() }
        val target = File(dir, name)
        FileInputStream(source).use { input -> FileOutputStream(target).use { out -> input.copyTo(out) } }
        runCatching { source.delete() }
        return target.absolutePath
    }

    private data class StartOutcome(val ok: Boolean, val message: String)
    private data class SaveOutcome(val ok: Boolean, val message: String)

    companion object {
        const val MAX_SECONDS = 180
        private const val START_CHECK_DELAY_MS = 800L
        private const val STOP_WAIT_MS = 12_000L
        private const val PULL_TIMEOUT_MS = 300_000L
        private const val FIND_SCREENRECORD =
            "command -v screenrecord 2>/dev/null || which screenrecord 2>/dev/null || true"

        private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

        /**
         * 720p at 4 Mbps: 1080p failed with an encoder error on the verified
         * Android 14 Google TV, while 1280x720 recorded a valid MP4.
         */
        internal fun startCommand(remotePath: String): String =
            "(trap '' HUP; screenrecord --size 1280x720 --bit-rate 4000000 " +
                "--time-limit $MAX_SECONDS ${quote(remotePath)} </dev/null >/dev/null 2>&1 & echo \$!)"
    }
}
