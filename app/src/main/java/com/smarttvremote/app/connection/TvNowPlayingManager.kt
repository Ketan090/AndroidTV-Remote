package com.smarttvremote.app.connection

import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.TvNowPlaying
import com.smarttvremote.app.data.TvNowPlayingParser
import com.smarttvremote.app.network.AdbClient
import com.smarttvremote.app.network.AdbException
import com.smarttvremote.app.network.AdbFailure
import com.smarttvremote.app.network.AdbConnectionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** State of the optional now-playing strip in the Music tab. */
sealed interface TvNowPlayingState {
    data object Idle : TvNowPlayingState
    data object NeedsPermission : TvNowPlayingState
    data class Connecting(val waitingForApproval: Boolean) : TvNowPlayingState
    data class Watching(val info: TvNowPlaying?) : TvNowPlayingState
    data class Unavailable(val message: String) : TvNowPlayingState
}

/**
 * Polls the TV's media session through the shared debugging bridge while the
 * Music tab is open. The Remote Service protocol has no now-playing messages,
 * so this is the only way to read the real title/state without installing
 * anything on the TV.
 *
 * The [AdbSession] is reused with the app list and settings shortcuts, so the
 * TV is asked to approve debugging at most once per app session. Polling stops
 * as soon as the tab is left or the app is backgrounded.
 */
class TvNowPlayingManager(
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<TvNowPlayingState>(TvNowPlayingState.Idle)
    val state: StateFlow<TvNowPlayingState> = _state.asStateFlow()

    private var job: Job? = null
    private var currentDeviceId: String? = null

    /** Starts watching when the TV's debugging bridge was already approved. */
    fun watch(device: PairedDevice, approved: Boolean) {
        if (approved && job?.isActive == true && currentDeviceId == device.id) return
        if (!approved) {
            cancelJob()
            currentDeviceId = device.id
            _state.value = TvNowPlayingState.NeedsPermission
            return
        }
        connectAndPoll(device)
    }

    /** Connects (showing the TV's approval prompt if needed) and starts polling. */
    fun connect(device: PairedDevice) = connectAndPoll(device)

    fun stop() {
        cancelJob()
        currentDeviceId = null
        _state.value = TvNowPlayingState.Idle
    }

    private fun cancelJob() {
        job?.cancel()
        job = null
    }

    private fun connectAndPoll(device: PairedDevice) {
        cancelJob()
        currentDeviceId = device.id
        _state.value = TvNowPlayingState.Connecting(waitingForApproval = false)
        job = scope.launch {
            try {
                while (isActive) {
                    val dump = session.withClient(
                        device = device,
                        timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                        onAuthPrompt = {
                            _state.value = TvNowPlayingState.Connecting(waitingForApproval = true)
                        },
                    ) { client ->
                        client.shell(MEDIA_SESSION_DUMP, timeoutMs = POLL_TIMEOUT_MS)
                    }
                    if (!isActive) break
                    _state.value = TvNowPlayingState.Watching(TvNowPlayingParser.parse(dump))
                    delay(POLL_INTERVAL_MS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                if (isActive) {
                    _state.value = TvNowPlayingState.Unavailable(reasonFor(e))
                }
            } catch (e: Exception) {
                if (isActive) {
                    _state.value = TvNowPlayingState.Unavailable(
                        "Couldn't read what's playing from the TV.",
                    )
                }
            }
        }
    }

    private fun reasonFor(e: AdbException): String = when (e.failure) {
        AdbFailure.UNREACHABLE ->
            "TV debugging isn't reachable. Turn on USB/Network debugging on the TV to see what's playing."
        AdbFailure.TIMEOUT ->
            "Timed out waiting for the TV to approve debugging."
        AdbFailure.AUTH_FAILED ->
            "The TV didn't allow debugging. Tap Retry and choose Allow on the TV."
        else -> e.message ?: "Couldn't read what's playing from the TV."
    }

    private companion object {
        const val MEDIA_SESSION_DUMP = "dumpsys media_session"
        const val POLL_INTERVAL_MS = 1_500L
        const val POLL_TIMEOUT_MS = 8_000L
    }
}
