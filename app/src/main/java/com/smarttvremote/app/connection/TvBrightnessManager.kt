package com.smarttvremote.app.connection

import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.TvLevels
import com.smarttvremote.app.network.AdbClient
import com.smarttvremote.app.network.AdbConnectionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Controls and reads the TV panel's real brightness over the shared debugging
 * bridge while the remote is connected.
 *
 * The Remote Service v2 protocol has no brightness message. Brightness keys
 * (`KEYCODE_BRIGHTNESS_UP/DOWN`) jump by the TV's own coarse step and some TVs
 * ignore them completely, so each adjustment is instead applied as a direct
 * `settings put system screen_brightness` computed from the current value in
 * exact 1% steps (0..100% mapped onto Android's 0..255 scale). Steps run one at
 * a time in a queue, so tapping quickly moves 1% at a time instead of racing.
 * When debugging hasn't been approved (or the TV doesn't answer), the
 * percentage stays null and the UI shows `--` rather than making up a value.
 */
class TvBrightnessManager(
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
) {
    private val _percent = MutableStateFlow<Int?>(null)
    val percent: StateFlow<Int?> = _percent.asStateFlow()

    /** Fallback music-stream percent read over ADB when the TV pushes no volume. */
    private val _volumePercent = MutableStateFlow<Int?>(null)
    val volumePercent: StateFlow<Int?> = _volumePercent.asStateFlow()

    private var pollJob: Job? = null
    private var refreshJob: Job? = null
    private var stepJob: Job? = null

    @Volatile
    private var device: PairedDevice? = null

    private data class Step(
        val device: PairedDevice,
        val up: Boolean,
        val onWaitingForApproval: () -> Unit,
        val onFailed: () -> Unit,
    )

    private val steps = Channel<Step>(Channel.UNLIMITED)

    /** Starts refreshing brightness for [device]; call only when ADB is approved. */
    fun watch(device: PairedDevice) {
        if (pollJob?.isActive == true && this.device?.id == device.id) return
        if (this.device?.id != device.id) {
            _percent.value = null
            _volumePercent.value = null
        }
        this.device = device
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val ok = refreshOnce(device)
                delay(if (ok) POLL_INTERVAL_MS else RETRY_INTERVAL_MS)
            }
        }
    }

    /**
     * Queues one real 1% brightness step over the debugging bridge. Works even
     * before [watch] was started (for example the first tap on a TV that hasn't
     * been approved yet); [onWaitingForApproval] fires if the TV shows its
     * debugging dialog. If ADB is unreachable or rejected, [onFailed] is invoked
     * so the caller can retry through the remote service key.
     *
     * Returns false when the queue rejects the step.
     */
    fun step(
        device: PairedDevice,
        up: Boolean,
        onWaitingForApproval: () -> Unit = {},
        onFailed: () -> Unit = {},
    ): Boolean {
        ensureStepConsumer()
        return steps.trySend(Step(device, up, onWaitingForApproval, onFailed)).isSuccess
    }

    private fun ensureStepConsumer() {
        if (stepJob?.isActive == true) return
        stepJob = scope.launch {
            for (item in steps) {
                var sent = false
                try {
                    val output = session.withClient(
                        device = item.device,
                        timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                        onAuthPrompt = item.onWaitingForApproval,
                    ) { client ->
                        client.shell(brightnessStepCommand(item.up), timeoutMs = STEP_TIMEOUT_MS)
                    }
                    sent = true
                    val value = TvLevels.brightnessPercent(output)
                    if (value != null && this@TvBrightnessManager.device?.id == item.device.id) {
                        _percent.value = value
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    sent = false
                }
                if (!sent) {
                    item.onFailed()
                }
            }
        }
    }

    /** Re-reads shortly after a key press (the TV applies volume async). */
    fun refresh() {
        val current = device ?: return
        refreshJob?.cancel()
        refreshJob = scope.launch {
            delay(200)
            refreshOnce(current)
            delay(450)
            refreshOnce(current)
        }
    }

    private suspend fun refreshOnce(device: PairedDevice): Boolean = try {
        val reads = session.withClient(
            device = device,
            timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
            onAuthPrompt = {},
        ) { client ->
            val brightness = client.shell(READ_SCREEN_BRIGHTNESS, timeoutMs = READ_TIMEOUT_MS)
            val volume = runCatching {
                client.shell(READ_VOLUME, timeoutMs = READ_TIMEOUT_MS)
            }.getOrDefault("")
            brightness to volume
        }
        val value = TvLevels.brightnessPercent(reads.first)
        val volume = TvLevels.volumePercentFromCmd(reads.second)
        val sameDevice = this.device?.id == device.id
        if (sameDevice && value != null) _percent.value = value
        if (sameDevice && volume != null) _volumePercent.value = volume
        sameDevice && value != null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    fun stop() {
        pollJob?.cancel()
        pollJob = null
        refreshJob?.cancel()
        refreshJob = null
        stepJob?.cancel()
        stepJob = null
        while (steps.tryReceive().isSuccess) {
            // Drop queued steps from the previous session.
        }
        device = null
        _percent.value = null
        _volumePercent.value = null
    }

    companion object {
        private const val READ_SCREEN_BRIGHTNESS = "settings get system screen_brightness"
        private const val READ_VOLUME = "cmd media_session volume --stream 3 --get"
        private const val READ_TIMEOUT_MS = 4_000L
        private const val STEP_TIMEOUT_MS = 4_000L
        private const val POLL_INTERVAL_MS = 4_000L
        private const val RETRY_INTERVAL_MS = 10_000L

        /**
         * Shell script that reads the live brightness, moves it by exactly one
         * percent (clamped to 0..100) and writes the matching 0..255 value back.
         * Running the arithmetic on the TV keeps rapid taps sequential and
         * avoids rounding drift between the phone and the TV.
         */
        internal fun brightnessStepCommand(up: Boolean): String {
            val delta = if (up) "+ 1" else "- 1"
            return "v=\$(settings get system screen_brightness); " +
                "case \"\$v\" in ''|*[!0-9]*) v=128;; esac; " +
                "p=\$(( (v * 100 + 127) / 255 )); " +
                "p=\$(( p $delta )); " +
                "if [ \$p -lt 0 ]; then p=0; fi; " +
                "if [ \$p -gt 100 ]; then p=100; fi; " +
                "r=\$(( (p * 255 + 50) / 100 )); " +
                "settings put system screen_brightness \$r; " +
                "settings get system screen_brightness"
        }
    }
}
