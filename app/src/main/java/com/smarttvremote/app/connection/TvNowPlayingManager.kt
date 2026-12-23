package com.smarttvremote.app.connection

import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.PlaybackStatus
import com.smarttvremote.app.data.TvNowPlaying
import com.smarttvremote.app.data.TvNowPlayingParser
import com.smarttvremote.app.data.TvPlayerUi
import com.smarttvremote.app.data.TvPlayerUiParser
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
 * For players that show a seek bar but do not publish a duration in their
 * media session (for example SmartTube), the manager also reads the player's
 * own on-screen time labels and seek-bar bounds from the TV UI. That gives the
 * phone the real total duration and lets it jump to an exact timestamp by
 * tapping the TV's own seek bar.
 *
 * The [AdbConnectionManager] is reused with the app list and settings
 * shortcuts, so the TV is asked to approve debugging at most once per app
 * session. Polling stops as soon as the tab is left or the app is backgrounded.
 */
class TvNowPlayingManager(
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<TvNowPlayingState>(TvNowPlayingState.Idle)
    val state: StateFlow<TvNowPlayingState> = _state.asStateFlow()

    private var job: Job? = null

    @Volatile
    private var currentDeviceId: String? = null

    @Volatile
    private var currentDevice: PairedDevice? = null

    @Volatile
    private var lastInfo: TvNowPlaying? = null

    /** Media session identity (package + title) the cached UI duration belongs to. */
    private var sessionKey: String? = null

    /** Duration scraped from the TV player's own time label for [sessionKey]. */
    @Volatile
    private var scrapedTotalMs: Long? = null

    /** Starts watching when the TV's debugging bridge was already approved. */
    fun watch(device: PairedDevice, approved: Boolean) {
        if (approved && job?.isActive == true && currentDeviceId == device.id) return
        if (!approved) {
            cancelJob()
            currentDeviceId = device.id
            currentDevice = device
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
        currentDevice = null
        _state.value = TvNowPlayingState.Idle
    }

    private fun cancelJob() {
        job?.cancel()
        job = null
        lastInfo = null
        sessionKey = null
        scrapedTotalMs = null
    }

    private fun connectAndPoll(device: PairedDevice) {
        // Pressing "Show what's playing" / Retry again while the TV dialog is
        // open must not cancel and restart the handshake: that would close the
        // socket and make the TV show a fresh authorization dialog each time.
        if (job?.isActive == true && currentDeviceId == device.id) return
        cancelJob()
        currentDeviceId = device.id
        currentDevice = device
        _state.value = TvNowPlayingState.Connecting(waitingForApproval = false)
        job = scope.launch {
            try {
                var tick = 0
                var revealAttempts = 0
                while (isActive) {
                    val activeDevice = currentDevice ?: break
                    val dump = session.withClient(
                        device = activeDevice,
                        timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                        onAuthPrompt = {
                            _state.value = TvNowPlayingState.Connecting(waitingForApproval = true)
                        },
                    ) { client ->
                        client.shell(MEDIA_SESSION_POLL_CMD, timeoutMs = POLL_TIMEOUT_MS)
                    }
                    if (!isActive) break
                    val parsed = TvNowPlayingParser.parse(dump)?.let { info ->
                        applyTvClock(info, parseTvUptimeMs(dump))
                    }
                    val key = parsed?.let { it.packageName + "\u0000" + (it.title ?: "") }
                    val sessionChanged = key != sessionKey
                    if (sessionChanged) {
                        sessionKey = key
                        scrapedTotalMs = null
                        lastInfo = null
                        revealAttempts = 0
                    }

                    if (parsed == null) {
                        lastInfo = null
                        _state.value = TvNowPlayingState.Watching(null)
                        tick++
                        delay(POLL_INTERVAL_MS)
                        continue
                    }

                    var merged = parsed
                    val cachedDuration = scrapedTotalMs
                    val rawDuration = parsed.durationMs
                    if ((rawDuration == null || rawDuration <= 0L) && cachedDuration != null) {
                        merged = parsed.copy(durationMs = cachedDuration)
                    }
                    val tracked = markAdvancing(merged)
                    lastInfo = tracked
                    _state.value = TvNowPlayingState.Watching(tracked)

                    val hasNoDuration = tracked.durationMs == null
                    val canScrapeUi = tracked.packageName in UI_SCRAPE_PACKAGES
                    val pauseForScrape = tracked.status == PlaybackStatus.PLAYING
                    if (hasNoDuration && canScrapeUi && sessionChanged) {
                        // The player shows a duration that its media session
                        // hides (SmartTube). Reveal the TV controls and read the
                        // real time labels / seek-bar bounds.
                        revealAttempts++
                        scrapeUi(activeDevice, reveal = true, pauseFirst = pauseForScrape)
                            ?.let { applyUi(it) }
                    } else if (hasNoDuration && canScrapeUi && !sessionChanged &&
                        tick > 0 && tick % UI_REVEAL_RETRY_TICKS == 0 &&
                        revealAttempts < MAX_REVEAL_ATTEMPTS
                    ) {
                        // The first reveal can happen while the player is still
                        // buffering or showing an ad; retry a few times so the
                        // seek bar picks up the real duration and position.
                        revealAttempts++
                        scrapeUi(activeDevice, reveal = true, pauseFirst = pauseForScrape)
                            ?.let { applyUi(it) }
                    } else if (!sessionChanged && tick > 0 && tick % UI_SCRAPE_EVERY_TICKS == 0) {
                        // Cheap passive refresh while controls happen to be up.
                        scrapeUi(activeDevice, reveal = false, pauseFirst = false)
                            ?.let { applyUi(it) }
                    }
                    tick++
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

    /**
     * Jumps the TV player to the exact [fraction] of its seek bar by tapping
     * the TV's own on-screen seek bar through the debugging bridge.
     *
     * Returns true when the tap was sent, false when the player's seek bar
     * could not be found (the caller then falls back to key-step seeking).
     */
    suspend fun seekToFraction(fraction: Float): Boolean {
        val device = currentDevice ?: return false
        val target = fraction.coerceIn(0f, 1f)
        val ui = try {
            session.withClient(
                device = device,
                timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                onAuthPrompt = {},
            ) { client ->
                val current = dumpPlayerUi(client)
                if (current?.hasSeekBar == true) {
                    client.shell(
                        "input tap ${current.seekX(target)} ${current.seekY}",
                        timeoutMs = TAP_TIMEOUT_MS,
                    )
                    current
                } else {
                    val pauseFirst =
                        (state.value as? TvNowPlayingState.Watching)?.info?.status ==
                            PlaybackStatus.PLAYING
                    val result = revealAndDumpPlayerUi(client, pauseFirst, tapFraction = target)
                    if (result.tapped) result.ui else null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return false

        ui.totalMs?.let { total ->
            scrapedTotalMs = total
            val current = (state.value as? TvNowPlayingState.Watching)?.info ?: return@let
            if (current.packageName == ui.packageName || ui.packageName.isEmpty()) {
                if (current.durationMs == null || current.durationMs <= 0) {
                    val merged = current.copy(durationMs = total)
                    lastInfo = merged
                    _state.value = TvNowPlayingState.Watching(merged)
                }
            }
        }
        return true
    }

    /**
     * Android's PlaybackState contract: `position` is the position at the
     * TV's `updated` elapsed-realtime timestamp and advances with `speed`.
     * SmartTube only rewrites the state on events, so the raw position can be
     * minutes stale while the video plays. Reading the TV's own uptime lets us
     * advance the reported position to now (still the TV's real clock, not a
     * guessed duration). Paused/buffering states stay fixed.
     */
    private fun applyTvClock(info: TvNowPlaying, tvNowMs: Long?): TvNowPlaying {
        if (info.status != PlaybackStatus.PLAYING || info.speed <= 0f || info.positionMs < 0) return info
        val updated = info.updatedElapsedMs
        if (tvNowMs == null || updated <= 0L || tvNowMs < updated) return info
        val elapsed = tvNowMs - updated
        val position = (info.positionMs + (elapsed * info.speed).toLong()).coerceAtLeast(0L)
        return info.copy(positionMs = position, positionAdvancing = true)
    }

    private fun parseTvUptimeMs(dump: String): Long? {
        val first = dump.lineSequence().firstOrNull()?.trim().orEmpty()
        val seconds = first.substringBefore(' ').substringBefore('\t').toDoubleOrNull() ?: return null
        if (seconds <= 0.0) return null
        return (seconds * 1000.0).toLong()
    }

    private fun applyUi(ui: TvPlayerUi) {
        val total = ui.totalMs ?: return
        val current = (state.value as? TvNowPlayingState.Watching)?.info ?: return
        if (ui.packageName.isNotEmpty() && ui.packageName != current.packageName) return
        scrapedTotalMs = total
        if (current.durationMs == null || current.durationMs <= 0) {
            val merged = current.copy(durationMs = total)
            lastInfo = merged
            _state.value = TvNowPlayingState.Watching(merged)
        }
    }

    private suspend fun scrapeUi(
        device: PairedDevice,
        reveal: Boolean,
        pauseFirst: Boolean,
    ): TvPlayerUi? = try {
        session.withClient(
            device = device,
            timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
            onAuthPrompt = {},
        ) { client ->
            if (reveal) {
                revealAndDumpPlayerUi(client, pauseFirst).ui
            } else {
                dumpPlayerUi(client)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private data class RevealResult(val ui: TvPlayerUi?, val tapped: Boolean)

    /**
     * Shows the TV player's controls, dumps their real bounds/times, then
     * restores the playback state. SmartTube only keeps its controls on screen
     * reliably while paused, so a playing video is paused for the dump and
     * resumed afterwards. D-pad right (the player's own +10 s seek key) both
     * shows the controls and shifts playback; when the controls were not
     * tapped, d-pad left undoes that shift before resuming.
     */
    private fun revealAndDumpPlayerUi(
        client: AdbClient,
        pauseFirst: Boolean,
        tapFraction: Float? = null,
    ): RevealResult {
        if (pauseFirst) {
            client.shell(
                "input keyevent KEYCODE_MEDIA_PLAY_PAUSE; sleep 0.45; " +
                    "input keyevent KEYCODE_DPAD_RIGHT; sleep 0.3",
                timeoutMs = TAP_TIMEOUT_MS,
            )
        } else {
            client.shell(
                "input keyevent KEYCODE_DPAD_RIGHT; sleep 0.3",
                timeoutMs = TAP_TIMEOUT_MS,
            )
        }
        var found: TvPlayerUi? = null
        for (attempt in 0 until UI_DUMP_ATTEMPTS) {
            val ui = dumpPlayerUi(client)
            if (ui != null && (ui.hasSeekBar || ui.totalMs != null)) {
                found = ui
                if (ui.hasSeekBar) break
            }
            if (attempt < UI_DUMP_ATTEMPTS - 1) {
                client.shell("sleep 0.25", timeoutMs = TAP_TIMEOUT_MS)
            }
        }
        val shown = found
        val tapped = tapFraction != null && shown?.hasSeekBar == true
        if (tapped) {
            client.shell(
                "input tap ${shown!!.seekX(tapFraction!!)} ${shown.seekY}",
                timeoutMs = TAP_TIMEOUT_MS,
            )
        } else {
            client.shell("input keyevent KEYCODE_DPAD_LEFT", timeoutMs = TAP_TIMEOUT_MS)
        }
        if (pauseFirst) {
            client.shell("input keyevent KEYCODE_MEDIA_PLAY_PAUSE", timeoutMs = TAP_TIMEOUT_MS)
        }
        return RevealResult(found, tapped)
    }

    private fun dumpPlayerUi(client: AdbClient): TvPlayerUi? {
        val xml = client.shell(UI_DUMP_CMD, timeoutMs = UI_TIMEOUT_MS)
        return TvPlayerUiParser.parse(xml)
    }

    /**
     * Decides whether the TV's reported position is genuinely moving. YouTube
     * advances `position` on every poll; VLC always reports `position=0`, so
     * extrapolating from it would fake progress. A position that changes
     * between two polls of the same session is trusted from then on.
     */
    private fun markAdvancing(info: TvNowPlaying): TvNowPlaying {
        val previous = lastInfo
        val sameSession = previous != null &&
            previous.packageName == info.packageName &&
            previous.title == info.title
        val advancing = if (info.status == PlaybackStatus.PLAYING && info.speed > 0f) {
            if (sameSession && previous != null) {
                info.positionMs > 0L && info.positionMs != previous.positionMs
            } else {
                info.positionMs > 0L
            }
        } else {
            false
        }
        return info.copy(positionAdvancing = advancing)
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
        const val MEDIA_SESSION_POLL_CMD = "cat /proc/uptime; dumpsys media_session"
        const val UI_DUMP_CMD =
            "uiautomator dump /data/local/tmp/stvr_ui.xml >/dev/null 2>&1; cat /data/local/tmp/stvr_ui.xml; rm -f /data/local/tmp/stvr_ui.xml"
        const val POLL_INTERVAL_MS = 1_500L
        const val POLL_TIMEOUT_MS = 8_000L
        const val UI_TIMEOUT_MS = 8_000L
        const val TAP_TIMEOUT_MS = 4_000L
        const val UI_DUMP_ATTEMPTS = 3
        const val UI_SCRAPE_EVERY_TICKS = 5
        const val UI_REVEAL_RETRY_TICKS = 4
        const val MAX_REVEAL_ATTEMPTS = 4
        val UI_SCRAPE_PACKAGES = setOf(
            "org.smarttube.stable",
            "org.smarttube.beta",
            "com.liskovsoft.smarttubetv.beta",
            "com.teamsmart.videomanager.tv",
        )
    }
}
