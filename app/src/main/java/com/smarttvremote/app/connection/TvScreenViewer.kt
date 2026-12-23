package com.smarttvremote.app.connection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.network.AdbClient
import com.smarttvremote.app.network.AdbConnectionManager
import com.smarttvremote.app.network.AdbException
import com.smarttvremote.app.network.AdbFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Live preview of the TV's screen in the Media tab. */
sealed interface TvScreenState {
    data object Off : TvScreenState
    data object Starting : TvScreenState
    data class Live(val frame: Bitmap) : TvScreenState
    data class Failed(val message: String) : TvScreenState
}

/**
 * Streams the TV's screen to the phone over the shared debugging bridge while
 * the Media tab's preview is open.
 *
 * The Remote Service protocol has no screen-sharing message and nothing can be
 * installed on the TV, so each frame is a `screencap` taken over ADB and read as
 * raw PNG bytes. Protected video surfaces are hidden by the TV itself, so DRM
 * playback appears black - the UI says so instead of pretending otherwise.
 * Polling stops as soon as the preview is closed or the app is backgrounded.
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
            try {
                while (isActive) {
                    val png = session.withClient(
                        device = device,
                        timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                        onAuthPrompt = {},
                    ) { client ->
                        client.shellBytes(CAPTURE_CMD, timeoutMs = CAPTURE_TIMEOUT_MS)
                    }
                    if (!isActive) break
                    val frame = decodeFrame(png)
                    _state.value = when {
                        frame != null -> TvScreenState.Live(frame)
                        png.isEmpty() -> TvScreenState.Failed(
                            "The TV didn't share its screen right now.",
                        )
                        else -> TvScreenState.Failed("Couldn't read the TV screen.")
                    }
                    delay(FRAME_INTERVAL_MS)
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

    private fun decodeFrame(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= TARGET_WIDTH) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (e: OutOfMemoryError) {
            null
        }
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
        const val CAPTURE_CMD = "screencap -p"
        const val CAPTURE_TIMEOUT_MS = 8_000L
        const val FRAME_INTERVAL_MS = 1_200L
        const val TARGET_WIDTH = 960
    }
}
