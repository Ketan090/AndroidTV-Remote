package com.smarttvremote.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smarttvremote.app.RemoteApp
import com.smarttvremote.app.connection.ApkInstallState
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.MessageTone
import com.smarttvremote.app.connection.QualityScore
import com.smarttvremote.app.connection.TvAppsState
import com.smarttvremote.app.connection.TvIconProgress
import com.smarttvremote.app.connection.TvFileOpState
import com.smarttvremote.app.connection.TvFilesState
import com.smarttvremote.app.connection.TvNowPlayingState
import com.smarttvremote.app.connection.TvRecordingState
import com.smarttvremote.app.connection.TvScreenState
import com.smarttvremote.app.connection.TvSettingsTarget
import com.smarttvremote.app.connection.UiMessage
import com.smarttvremote.app.data.AppShortcuts
import com.smarttvremote.app.data.IrChannel
import com.smarttvremote.app.data.IrChannels
import com.smarttvremote.app.data.IrRemoteMode
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.RemoteLayout
import com.smarttvremote.app.data.ThemeMode
import com.smarttvremote.app.data.TvApp
import com.smarttvremote.app.data.TvFileEntry
import com.smarttvremote.app.data.TvFiles
import com.smarttvremote.app.data.TvTextFileState
import com.smarttvremote.app.data.TvAppLabels
import com.smarttvremote.app.data.seekKeySteps
import com.smarttvremote.app.ir.IrTransmission
import com.smarttvremote.app.ir.TataPlayKey
import com.smarttvremote.app.network.DiscoveredTv
import com.smarttvremote.app.network.PairingClient
import com.smarttvremote.app.network.PairingException
import com.smarttvremote.app.network.PairingPrompt
import com.smarttvremote.app.network.ScanUpdate
import com.smarttvremote.app.network.WrongPairingCodeException
import com.smarttvremote.app.protocol.RemoteKeys
import com.smarttvremote.app.security.ClientIdentity
import com.smarttvremote.app.security.ClientIdentityFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

sealed interface Screen {
    data object Home : Screen
    data class Pairing(val host: String, val suggestedName: String?) : Screen
    data object Remote : Screen
    data object IrRemote : Screen
    data object Apps : Screen
    data object Settings : Screen
    data object TvFiles : Screen
}

enum class PairingPhase { CONNECTING, AWAITING_CODE, VERIFYING, SUCCESS, FAILED }

data class PairingUi(
    val host: String,
    val suggestedName: String?,
    val phase: PairingPhase,
    val serverName: String? = null,
    val error: String? = null,
    val canRetryConnection: Boolean = false,
)

sealed interface ScanUi {
    data object Idle : ScanUi
    data class Running(
        val label: String,
        val scanned: Int,
        val total: Int,
        val found: List<String>,
    ) : ScanUi

    data class Done(val label: String, val found: List<String>) : ScanUi
    data class Error(val message: String) : ScanUi
}

/**
 * App-level state holder: navigation, pairing workflow, discovery lifetime and
 * pass-through to [com.smarttvremote.app.connection.ConnectionManager].
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as RemoteApp).container

    val devices: StateFlow<List<PairedDevice>> = container.connection.devices
    val settings = container.connection.settings
    val connection: StateFlow<ConnectionState> = container.connection.connection
    val tvState = container.connection.tvState
    val voice = container.connection.voice
    val metrics = container.connection.metrics
    val tvApps: StateFlow<TvAppsState> = container.tvApps.state
    val installState: StateFlow<ApkInstallState> = container.tvApps.installState
    val uninstallingPackages: StateFlow<Set<String>> = container.tvApps.uninstallingPackages
    /** Real launcher icons pulled from the TV's APKs, keyed by package name. */
    val tvAppIcons: StateFlow<Map<String, Bitmap>> = container.tvApps.icons
    val tvAppIconProgress: StateFlow<TvIconProgress?> = container.tvApps.iconProgress
    val nowPlaying: StateFlow<TvNowPlayingState> = container.nowPlaying.state
    /** Live TV screen preview shown under the Media tab's player card. */
    val tvScreen: StateFlow<TvScreenState> = container.tvScreen.state
    val tvRecording: StateFlow<TvRecordingState> = container.tvRecorder.state
    /** TV file browser state over the debugging bridge. */
    val tvFiles: StateFlow<TvFilesState> = container.tvFiles.state
    val tvFileOp: StateFlow<TvFileOpState> = container.tvFiles.op
    val tvTextFile: StateFlow<TvTextFileState> = container.tvFiles.text
    /** Real TV brightness percentage (0..100), or null until ADB reports it. */
    val brightnessPercent: StateFlow<Int?> = container.brightness.percent
    /** Fallback TV volume percentage read over ADB when the TV pushes none. */
    val adbVolumePercent: StateFlow<Int?> = container.brightness.volumePercent
    val adbState = container.adbConnection.state
    val adbLogs = container.adbConnection.logs
    val adbKeyFingerprint = container.adbConnection.keyFingerprint
    val activeDeviceId = container.connection.activeDeviceId
    val discovered: StateFlow<List<DiscoveredTv>> = container.discovery.results
    val scanning = container.discovery.scanning

    val activeDevice: StateFlow<PairedDevice?> =
        combine(devices, activeDeviceId) { list, id ->
            list.firstOrNull { it.id == id }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _backStack = MutableStateFlow<List<Screen>>(listOf(Screen.Home))
    val backStack: StateFlow<List<Screen>> = _backStack.asStateFlow()

    private val _pairing = MutableStateFlow<PairingUi?>(null)
    val pairing: StateFlow<PairingUi?> = _pairing.asStateFlow()

    private val _scanState = MutableStateFlow<ScanUi>(ScanUi.Idle)
    val scanState: StateFlow<ScanUi> = _scanState.asStateFlow()

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 32)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()
    private val messageIds = AtomicLong()

    /** Whether this phone's hardware really has an IR emitter. */
    val irHasEmitter: Boolean get() = container.irRemote.hasEmitter

    /**
     * True when a phone without an IR emitter asked to preview the Exact
     * remote artwork. Preview only: no key can be transmitted, taps still show
     * the honest "No IR blaster on this phone" message.
     */
    private val _irPreview = MutableStateFlow(false)
    val irPreview: StateFlow<Boolean> = _irPreview.asStateFlow()

    private val _irLastSent = MutableStateFlow<IrTransmission?>(null)
    val irLastSent: StateFlow<IrTransmission?> = _irLastSent.asStateFlow()

    /** Increments on every successful IR transmission so repeated keys still blink the LED. */
    private val _irSendTick = MutableStateFlow(0L)
    val irSendTick: StateFlow<Long> = _irSendTick.asStateFlow()

    /** Channel currently having its digits typed over IR, or null when idle. */
    private val _irChannelSending = MutableStateFlow<IrChannel?>(null)
    val irChannelSending: StateFlow<IrChannel?> = _irChannelSending.asStateFlow()

    private var irChannelJob: Job? = null
    private var irChannelGeneration = 0L

    /** Whether the TV keyboard box is open on the phone. */
    private val _keyboardOpen = MutableStateFlow(false)
    val keyboardOpen: StateFlow<Boolean> = _keyboardOpen.asStateFlow()

    private var pairingClient: PairingClient? = null
    private var pairingPrompt: PairingPrompt? = null
    private var pairingIdentity: ClientIdentity? = null
    private var pairingJob: Job? = null
    private var pairingReplaceDeviceId: String? = null

    private var scanJob: Job? = null
    private var discoveryRunning = false
    private var foreground = false
    private var nowPlayingWanted = false

    init {
        viewModelScope.launch {
            container.connection.messages.collect { _messages.emit(it) }
        }
        viewModelScope.launch {
            container.discovery.errors.collect { show(it, MessageTone.ERROR) }
        }
        viewModelScope.launch {
            container.tvFiles.messages.collect { _messages.emit(it) }
        }
        viewModelScope.launch {
            container.tvRecorder.messages.collect { _messages.emit(it) }
        }
        // Open the keyboard box whenever the TV asks for text input
        // (remote_ime_show_request) while connected.
        viewModelScope.launch {
            container.connection.tvState
                .map { it.imeShowRequestSeq }
                .distinctUntilChanged()
                .collect { seq -> if (seq > 0L) _keyboardOpen.value = true }
        }
        // Keep the brightness readout in sync with the active, ADB-approved TV.
        viewModelScope.launch {
            combine(
                container.connection.connection,
                activeDevice,
                settings,
            ) { _, _, _ -> Unit }.collect { syncBrightness() }
        }
    }

    fun openKeyboard() {
        _keyboardOpen.value = true
    }

    fun closeKeyboard() {
        _keyboardOpen.value = false
    }

    // ------------------------------------------------------------------
    // Lifecycle and navigation
    // ------------------------------------------------------------------

    fun onForeground() {
        foreground = true
        container.connection.onForeground()
        syncDiscovery()
        if (nowPlayingWanted) startNowPlayingInternal()
        syncBrightness()
    }

    fun onBackground() {
        foreground = false
        irChannelJob?.cancel()
        container.discovery.stop()
        discoveryRunning = false
        container.brightness.stop()
        val ui = _pairing.value
        if (ui != null && ui.phase != PairingPhase.SUCCESS) {
            pairingClient?.close()
            pairingClient = null
            pairingJob?.cancel()
            pairingJob = null
            _pairing.update {
                it?.copy(
                    phase = PairingPhase.FAILED,
                    error = "Pairing stopped because the app left the foreground. Try again.",
                    canRetryConnection = true,
                )
            }
        }
        container.tvApps.cancelLoad()
        container.tvApps.cancelIconLoad()
        container.tvApps.cancelSettings()
        container.tvApps.cancelInstall()
        container.tvApps.cancelUninstalls()
        container.tvFiles.stop()
        container.nowPlaying.stop()
        container.tvScreen.stop()
        container.brightness.stop()
        if (container.tvRecorder.isActive) {
            // Let the recorder stop the TV capture and pull the MP4 before the
            // debugging socket closes; otherwise keep the old immediate close.
            viewModelScope.launch {
                container.tvRecorder.stopAndWait()
                container.adbConnection.close()
            }
        } else {
            container.adbConnection.close()
        }
        container.connection.onBackground()
    }

    fun navigate(screen: Screen) {
        if (_backStack.value.lastOrNull() == screen) return
        _backStack.value = _backStack.value + screen
        syncDiscovery()
    }

    fun back() {
        val current = _backStack.value.lastOrNull() ?: return
        if (current is Screen.Pairing) {
            cancelPairing()
            return
        }
        // Back from the read-only remote preview returns to the IR Remote
        // screen first; a second back leaves the screen.
        if (current is Screen.IrRemote && _irPreview.value) {
            _irPreview.value = false
            return
        }
        if (current is Screen.IrRemote) _irPreview.value = false
        if (_backStack.value.size > 1) {
            _backStack.value = _backStack.value.dropLast(1)
            syncDiscovery()
        }
    }

    fun goHome() {
        _irPreview.value = false
        _backStack.value = listOf(Screen.Home)
        syncDiscovery()
    }

    fun openSettings() {
        navigate(Screen.Settings)
    }

    fun openIrRemote() {
        _irPreview.value = false
        navigate(Screen.IrRemote)
    }

    /** Shows the Normal remote artwork read-only on a phone without an IR emitter. */
    fun openIrPreview() {
        _irPreview.value = true
        show("Preview only — no IR blaster on this phone", MessageTone.INFO)
    }

    fun closeIrPreview() {
        _irPreview.value = false
    }

    /**
     * Sends one Tata Play IR key through the phone's IR blaster. Nothing is sent
     * when Android reports no emitter; failures are shown instead of pretending.
     */
    fun sendIrKey(key: TataPlayKey) {
        if (!container.irRemote.hasEmitter) {
            show("No IR blaster on this phone", MessageTone.ERROR)
            return
        }
        viewModelScope.launch {
            container.irRemote.send(key)
                .onSuccess {
                    _irLastSent.value = it
                    _irSendTick.value += 1L
                }
                .onFailure {
                    show("IR send failed: ${it.message ?: "unknown error"}", MessageTone.ERROR)
                }
        }
    }

    /**
     * Types a saved channel number digit by digit over the phone's IR LED and
     * finishes with OK so the set-top box opens the channel. A newer tap
     * replaces a sequence still in progress, and each key blinks the LED like
     * a normal remote press.
     */
    fun sendIrChannel(channel: IrChannel) {
        if (!container.irRemote.hasEmitter) {
            show("No IR blaster on this phone", MessageTone.ERROR)
            return
        }
        val keys = IrChannels.tuneSequenceFor(channel.number)
        if (keys.isEmpty()) return
        irChannelJob?.cancel()
        val generation = ++irChannelGeneration
        _irChannelSending.value = channel
        irChannelJob = viewModelScope.launch {
            try {
                keys.forEachIndexed { index, key ->
                    ensureActive()
                    val result = container.irRemote.send(key)
                    result.onSuccess {
                        _irLastSent.value = it
                        _irSendTick.value += 1L
                    }.onFailure {
                        show("IR send failed: ${it.message ?: "unknown error"}", MessageTone.ERROR)
                        return@launch
                    }
                    if (index < keys.lastIndex) {
                        delay(IR_CHANNEL_DIGIT_GAP_MS)
                    }
                }
                show("Sent channel ${channel.number} · ${channel.name}", MessageTone.SUCCESS)
            } finally {
                if (irChannelGeneration == generation) {
                    _irChannelSending.value = null
                }
            }
        }
    }

    /** Adds a channel, or replaces [originalNumber] when editing an existing one. */
    fun saveIrChannel(originalNumber: String?, number: String, name: String) {
        val cleanNumber = number.trim()
        val cleanName = IrChannels.cleanName(name)
        if (!IrChannels.isValidNumber(cleanNumber) || cleanName.isEmpty()) return
        viewModelScope.launch {
            container.repository.updateSettings { current ->
                val updated = current.irChannels.toMutableList()
                val existing = originalNumber?.let { old ->
                    updated.indexOfFirst { it.number == old }
                }?.takeIf { it in updated.indices }
                if (existing != null) {
                    updated[existing] = IrChannel(cleanNumber, cleanName)
                } else if (updated.none { it.number == cleanNumber }) {
                    updated.add(IrChannel(cleanNumber, cleanName))
                }
                current.copy(irChannels = IrChannels.normalize(updated))
            }
        }
    }

    fun removeIrChannel(number: String) {
        viewModelScope.launch {
            container.repository.updateSettings { current ->
                current.copy(
                    irChannels = current.irChannels.filterNot { it.number == number },
                )
            }
        }
    }

    fun openApps() {
        navigate(Screen.Apps)
    }

    fun openRemote(deviceId: String) {
        navigate(Screen.Remote)
        container.connection.connect(deviceId)
    }

    fun openActiveRemote() {
        val id = activeDeviceId.value ?: devices.value.firstOrNull()?.id ?: return
        openRemote(id)
    }

    fun retryConnection() {
        container.connection.retry()
    }

    fun disconnectAndGoHome() {
        container.connection.disconnect()
        goHome()
    }

    fun pairAgainForActive() {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        startPairing(device.host, device.name, replaceDeviceId = device.id)
    }

    // ------------------------------------------------------------------
    // Pairing
    // ------------------------------------------------------------------

    fun startPairing(rawHost: String, suggestedName: String? = null, replaceDeviceId: String? = null) {
        val host = normalizeHost(rawHost) ?: return
        pairingJob?.cancel()
        pairingClient?.close()
        pairingClient = null
        pairingPrompt = null
        pairingIdentity = null
        pairingReplaceDeviceId = replaceDeviceId
        _pairing.value = PairingUi(
            host = host,
            suggestedName = suggestedName,
            phase = PairingPhase.CONNECTING,
        )
        if (_backStack.value.lastOrNull() != Screen.Pairing(host, suggestedName)) {
            navigate(Screen.Pairing(host, suggestedName))
        }

        pairingJob = viewModelScope.launch {
            try {
                val identity = withContext(Dispatchers.Default) {
                    ClientIdentityFactory.create(container.phoneName)
                }
                ensureActive()
                pairingIdentity = identity
                val client = PairingClient(host, container.phoneName, identity)
                pairingClient = client
                val prompt = client.start()
                ensureActive()
                pairingPrompt = prompt
                _pairing.update {
                    it?.copy(
                        phase = PairingPhase.AWAITING_CODE,
                        serverName = prompt.serverName,
                        error = null,
                        canRetryConnection = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: PairingException) {
                _pairing.update {
                    it?.copy(
                        phase = PairingPhase.FAILED,
                        error = e.message,
                        canRetryConnection = true,
                    )
                }
            } catch (e: Exception) {
                _pairing.update {
                    it?.copy(
                        phase = PairingPhase.FAILED,
                        error = "Pairing failed: ${e.message ?: "unexpected error"}",
                        canRetryConnection = true,
                    )
                }
            }
        }
    }

    fun submitPairingCode(rawCode: String) {
        val ui = _pairing.value ?: return
        if (ui.phase != PairingPhase.AWAITING_CODE) return
        val code = rawCode.trim().uppercase().replace(" ", "").replace("-", "")
        if (code.length != 6 || code.any { it !in HEX_CHARS }) {
            _pairing.update {
                it?.copy(error = "Enter the six-character code shown on the TV.")
            }
            return
        }
        val client = pairingClient
        val identity = pairingIdentity
        val prompt = pairingPrompt
        if (client == null || identity == null || prompt == null) {
            _pairing.update {
                it?.copy(
                    phase = PairingPhase.FAILED,
                    error = "The pairing session ended. Start again.",
                    canRetryConnection = true,
                )
            }
            return
        }

        _pairing.update { it?.copy(phase = PairingPhase.VERIFYING, error = null) }
        viewModelScope.launch {
            try {
                client.submitCode(code)
            } catch (e: WrongPairingCodeException) {
                _pairing.update {
                    it?.copy(phase = PairingPhase.AWAITING_CODE, error = e.message)
                }
                return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: PairingException) {
                _pairing.update {
                    it?.copy(
                        phase = PairingPhase.FAILED,
                        error = e.message,
                        canRetryConnection = true,
                    )
                }
                return@launch
            } catch (e: Exception) {
                _pairing.update {
                    it?.copy(
                        phase = PairingPhase.FAILED,
                        error = "The pairing couldn't be completed: ${e.message ?: "unknown error"}",
                        canRetryConnection = true,
                    )
                }
                return@launch
            }

            // Pairing succeeded. Save the identity and TV before connecting.
            val deviceId = pairingReplaceDeviceId
                ?: UUID.randomUUID().toString().replace("-", "")
            val now = System.currentTimeMillis()
            val name = ui.serverName?.takeIf { it.isNotBlank() }
                ?: ui.suggestedName
                ?: "Android TV"
            try {
                withContext(Dispatchers.IO) { container.vault.save(deviceId, identity) }
                container.repository.upsert(
                    PairedDevice(
                        id = deviceId,
                        name = name,
                        host = ui.host,
                        pinSha256 = prompt.serverPinSha256,
                        pairedAt = now,
                        lastConnectedAt = now,
                    ),
                )
                container.repository.setLastDeviceId(deviceId)
                _pairing.update { it?.copy(phase = PairingPhase.SUCCESS, error = null) }
                delay(650)
                if (_backStack.value.lastOrNull() !is Screen.Pairing) return@launch
                pairingClient = null
                pairingPrompt = null
                pairingIdentity = null
                _pairing.value = null
                _backStack.value = listOf(Screen.Home, Screen.Remote)
                if (foreground) container.connection.connect(deviceId)
            } catch (e: Exception) {
                _pairing.update {
                    it?.copy(
                        phase = PairingPhase.FAILED,
                        error = "The TV was paired, but the credentials couldn't be saved: ${e.message ?: "storage error"}",
                        canRetryConnection = false,
                    )
                }
            }
        }
    }

    fun retryPairing() {
        val ui = _pairing.value ?: return
        startPairing(ui.host, ui.suggestedName, pairingReplaceDeviceId)
    }

    fun cancelPairing() {
        pairingJob?.cancel()
        pairingJob = null
        pairingClient?.close()
        pairingClient = null
        pairingPrompt = null
        pairingIdentity = null
        pairingReplaceDeviceId = null
        _pairing.value = null
        if (_backStack.value.lastOrNull() is Screen.Pairing) {
            _backStack.value = _backStack.value.dropLast(1)
            syncDiscovery()
        }
    }

    // ------------------------------------------------------------------
    // Discovery and subnet scan
    // ------------------------------------------------------------------

    fun startSubnetScan() {
        scanJob?.cancel()
        _scanState.value = ScanUi.Running("", 0, 0, emptyList())
        scanJob = viewModelScope.launch {
            container.scanner.scan().collect { update ->
                when (update) {
                    is ScanUpdate.Progress -> {
                        _scanState.value = ScanUi.Running(
                            update.label,
                            update.scanned,
                            update.total,
                            update.found,
                        )
                    }

                    is ScanUpdate.Completed -> {
                        _scanState.value = ScanUi.Done(update.label, update.found)
                    }

                    is ScanUpdate.Failed -> {
                        _scanState.value = ScanUi.Error(update.message)
                    }
                }
            }
        }
    }

    fun cancelSubnetScan() {
        scanJob?.cancel()
        scanJob = null
        _scanState.value = ScanUi.Idle
    }

    fun pairWithFoundHost(host: String) {
        startPairing(host)
    }

    /** Restarts mDNS discovery from scratch (used by Refresh on Home). */
    fun restartDiscovery() {
        if (!foreground) return
        container.discovery.stop()
        container.discovery.start(settings.value.showOtherDevices)
        discoveryRunning = true
    }

    private fun syncDiscovery() {
        val shouldRun = foreground && _backStack.value.lastOrNull() is Screen.Home
        if (shouldRun) {
            container.discovery.start(settings.value.showOtherDevices)
            discoveryRunning = true
        } else if (discoveryRunning) {
            container.discovery.stop()
            discoveryRunning = false
        }
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { container.repository.updateSettings { it.copy(themeMode = mode) } }
    }

    fun setRemoteLayout(layout: RemoteLayout) {
        viewModelScope.launch { container.repository.updateSettings { it.copy(remoteLayout = layout) } }
    }

    fun setIrRemoteMode(mode: IrRemoteMode) {
        viewModelScope.launch { container.repository.updateSettings { it.copy(irRemoteMode = mode) } }
    }

    fun setHaptics(enabled: Boolean) {
        viewModelScope.launch { container.repository.updateSettings { it.copy(hapticsEnabled = enabled) } }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { container.repository.updateSettings { it.copy(autoReconnect = enabled) } }
    }

    fun setShowOtherDevices(enabled: Boolean) {
        viewModelScope.launch {
            container.repository.updateSettings { it.copy(showOtherDevices = enabled) }
            if (foreground && _backStack.value.lastOrNull() is Screen.Home) {
                container.discovery.stop()
                container.discovery.start(enabled)
                discoveryRunning = true
            }
        }
    }

    fun forgetDevice(deviceId: String) {
        val wasActive = container.connection.activeDeviceId.value == deviceId
        container.connection.forgetDevice(deviceId)
        if (wasActive && _backStack.value.lastOrNull() !is Screen.Home) {
            goHome()
        }
    }

    fun forgetAllDevices() {
        container.connection.forgetAllDevices()
        goHome()
    }

    // ------------------------------------------------------------------
    // Remote commands
    // ------------------------------------------------------------------

    fun keyDown(code: Int) = container.connection.keyDown(code)

    fun keyUp(code: Int) = container.connection.keyUp(code)

    fun keyTap(code: Int) {
        val isBrightness = code == RemoteKeys.BRIGHTNESS_UP || code == RemoteKeys.BRIGHTNESS_DOWN
        if (isBrightness) {
            val device = activeDevice.value ?: devices.value.firstOrNull()
            // The TV's Remote Service ignores brightness key codes; use the
            // debugging bridge (triggering the one-time TV approval dialog if
            // needed) and fall back to the remote-service key only if ADB fails.
            if (device != null && connection.value is ConnectionState.Connected) {
                val queued = container.brightness.step(
                    device = device,
                    up = code == RemoteKeys.BRIGHTNESS_UP,
                    onWaitingForApproval = {},
                    onFailed = {
                        container.connection.keyTap(code)
                        container.brightness.refresh()
                    },
                )
                if (queued) return
            }
        }
        container.connection.keyTap(code)
        if (isBrightness || code == RemoteKeys.VOLUME_UP || code == RemoteKeys.VOLUME_DOWN) {
            container.brightness.refresh()
        }
        // Wake the now-playing poll for an immediate state refresh after a
        // media/navigation key instead of waiting for the next tick.
        if (nowPlayingWanted) container.nowPlaying.refresh()
    }

    private fun syncBrightness() {
        val device = activeDevice.value
        val connected = connection.value is ConnectionState.Connected
        val approved = device != null && settings.value.adbApprovedDeviceId == device.id
        if (foreground && connected && device != null && approved) {
            container.brightness.watch(device)
        } else {
            container.brightness.stop()
        }
    }

    fun sendText(text: String): Boolean = container.connection.sendText(text)

    fun launchApp(link: String): Boolean = container.connection.launchApp(link)

    // ------------------------------------------------------------------
    // TV apps (ADB debugging bridge)
    // ------------------------------------------------------------------

    fun loadTvApps() {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvApps.load(device)
    }

    fun cancelTvAppsLoad() = container.tvApps.cancelLoad()

    fun launchTvApp(app: TvApp) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvApps.launch(
            device = device,
            app = app,
            onWaitingForApproval = {},
        ) { ok, message ->
            if (!ok) show(message, MessageTone.ERROR)
        }
    }

    fun openTvSettings(target: TvSettingsTarget) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvApps.openSettings(
            device = device,
            target = target,
            onWaitingForApproval = {},
            onResult = { ok, message ->
                if (!ok) show(message, MessageTone.ERROR)
            },
        )
    }

    fun installApkOnTv(uri: Uri) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvApps.installApk(
            device = device,
            uri = uri,
            onWaitingForApproval = {},
            onResult = { ok, message ->
                if (!ok) show(message, MessageTone.ERROR)
            },
        )
    }

    fun cancelTvApkInstall() = container.tvApps.cancelInstall()

    fun uninstallTvApp(app: TvApp) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvApps.uninstall(
            device = device,
            app = app,
            onWaitingForApproval = {},
            onResult = { ok, message ->
                if (!ok) show(message, MessageTone.ERROR)
            },
        )
    }

    // ------------------------------------------------------------------
    // TV file manager, screen recorder and app icons
    // ------------------------------------------------------------------

    fun openTvFiles() {
        navigate(Screen.TvFiles)
    }

    /** Loads the folder at [path] (or /sdcard) on the active TV. */
    fun openTvFolder(path: String?) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.open(device, path ?: TvFiles.ROOT)
    }

    fun refreshTvFolder() {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.refresh(device)
    }

    fun openTvTextFile(entry: TvFileEntry) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.openText(device, entry)
    }

    fun closeTvTextFile() = container.tvFiles.closeText()

    fun saveTvTextFile(path: String, name: String, content: String) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.saveText(device, path, name, content)
    }

    fun createTvFolder(dir: String, name: String) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.createFolder(device, dir, name)
    }

    fun renameTvFile(entry: TvFileEntry, newName: String) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.rename(device, entry, newName)
    }

    fun deleteTvFile(entry: TvFileEntry) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.delete(device, entry)
    }

    fun uploadFileToTv(dir: String, uri: Uri) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.upload(device, dir, uri)
    }

    fun downloadTvFile(entry: TvFileEntry) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.download(device, entry)
    }

    fun shareTvFile(entry: TvFileEntry) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        container.tvFiles.share(device, entry)
    }

    fun stopTvFiles() = container.tvFiles.stop()

    /** Starts or stops the TV screen recording (saving the MP4 on stop). */
    fun toggleTvRecording() {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        when (container.tvRecorder.state.value) {
            TvRecordingState.Idle -> container.tvRecorder.start(device)
            is TvRecordingState.Recording -> container.tvRecorder.stop()
            else -> Unit
        }
    }

    fun stopTvRecording() {
        if (container.tvRecorder.state.value is TvRecordingState.Recording) {
            container.tvRecorder.stop()
        }
    }

    fun loadTvAppIcons() {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        val loaded = container.tvApps.state.value as? TvAppsState.Loaded ?: return
        if (loaded.deviceId != device.id) return
        container.tvApps.loadIcons(device, loaded.apps)
    }

    fun stopTvAppIcons() = container.tvApps.cancelIconLoad()

    // ------------------------------------------------------------------
    // Custom app shortcuts and microphone prompt
    // ------------------------------------------------------------------

    fun setCustomShortcut(index: Int, packageName: String) {
        if (index !in 0 until AppShortcuts.SLOT_COUNT) return
        if (!AppShortcuts.isValidPackage(packageName)) return
        viewModelScope.launch {
            container.repository.updateSettings { current ->
                val updated = current.customShortcuts.toMutableList()
                while (updated.size < AppShortcuts.SLOT_COUNT) updated.add(AppShortcuts.DEFAULTS[updated.size])
                updated[index] = packageName
                current.copy(customShortcuts = AppShortcuts.normalize(updated))
            }
        }
    }

    fun resetCustomShortcuts() {
        viewModelScope.launch {
            container.repository.updateSettings { it.copy(customShortcuts = AppShortcuts.DEFAULTS) }
        }
    }

    fun launchShortcut(packageName: String) {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        if (!AppShortcuts.isValidPackage(packageName)) return
        val label = TvAppLabels.labelFor(packageName)
        container.tvApps.launchPackage(
            device = device,
            packageName = packageName,
            label = label,
            onWaitingForApproval = {},
            onResult = { ok, message ->
                if (!ok) show(message, MessageTone.ERROR)
            },
        )
    }

    /** Remembers that the microphone prompt was already shown so it never nags again. */
    fun dismissMicPrompt() {
        if (settings.value.micPromptDismissed) return
        viewModelScope.launch {
            container.repository.updateSettings { it.copy(micPromptDismissed = true) }
        }
    }

    // ------------------------------------------------------------------
    // Now playing (read over the TV debugging bridge while Media is open)
    // ------------------------------------------------------------------

    fun startNowPlayingWatch() {
        nowPlayingWanted = true
        startNowPlayingInternal()
    }

    fun stopNowPlayingWatch() {
        nowPlayingWanted = false
        container.nowPlaying.stop()
    }

    fun connectNowPlaying() {
        val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
        nowPlayingWanted = true
        container.nowPlaying.connect(device)
    }

    fun retryNowPlaying() = connectNowPlaying()

    /** Opens or closes the live TV screen preview under the Media player card. */
    fun toggleTvScreen() {
        if (container.tvScreen.state.value is TvScreenState.Off) {
            val device = activeDevice.value ?: devices.value.firstOrNull() ?: return
            container.tvScreen.start(device)
        } else {
            container.tvScreen.stop()
        }
    }

    fun stopTvScreen() = container.tvScreen.stop()

    fun retryTvScreen() {
        container.tvScreen.stop()
        toggleTvScreen()
    }

    /**
     * Jumps to [fraction] of the current item. Tries the TV's own seek bar
     * first (exact, like tapping the TV's progress bar); if the player doesn't
     * expose one, falls back to approximate ±10 s media keys.
     */
    fun seekToFraction(fraction: Float) {
        val target = fraction.coerceIn(0f, 1f)
        viewModelScope.launch {
            val exact = container.nowPlaying.seekToFraction(target)
            if (exact) return@launch
            val info = (nowPlaying.value as? TvNowPlayingState.Watching)?.info ?: return@launch
            val duration = info.durationMs?.takeIf { it > 0L } ?: return@launch
            val current = (info.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            val steps = seekKeySteps(
                currentFraction = current,
                targetFraction = target,
                durationMs = duration,
                stepMs = 10_000L,
                maxSteps = 12,
            ) ?: return@launch
            if (steps == 0) return@launch
            val key = if (steps > 0) RemoteKeys.DPAD_RIGHT else RemoteKeys.DPAD_LEFT
            repeat(abs(steps)) {
                keyTap(key)
                delay(45)
            }
        }
    }

    /**
     * Previous/previous-video. SmartTube's player (VideoStateController)
     * restarts the current video when Previous is pressed past 10 s and only
     * moves to the previous video on a second press near the start. For
     * SmartTube past that threshold the app watches for the TV's next state:
     * if the same video restarted near 0 it sends the confirming second tap;
     * if the title already changed to the previous video it stops. At earlier
     * positions and in other players a single MEDIA_PREVIOUS is enough.
     */
    fun musicPrevious() {
        val info = (nowPlaying.value as? TvNowPlayingState.Watching)?.info
        container.connection.keyTap(RemoteKeys.MEDIA_PREVIOUS)
        if (info == null || !isSmartTubePackage(info.packageName)) return
        if (info.positionMs <= SMARTTUBE_RESTART_THRESHOLD_MS) return
        viewModelScope.launch {
            val deadline = System.currentTimeMillis() + SMARTTUBE_PREVIOUS_CONFIRM_WINDOW_MS
            var lastRefresh = 0L
            while (System.currentTimeMillis() < deadline) {
                delay(SMARTTUBE_PREVIOUS_POLL_MS)
                val now = System.currentTimeMillis()
                if (now - lastRefresh >= SMARTTUBE_PREVIOUS_REFRESH_MS) {
                    lastRefresh = now
                    container.nowPlaying.refresh()
                }
                val current = (nowPlaying.value as? TvNowPlayingState.Watching)?.info
                    ?: continue
                if (current.packageName != info.packageName || current.title != info.title) {
                    return@launch
                }
                if (current.positionMs <= SMARTTUBE_RESTART_THRESHOLD_MS) {
                    container.connection.keyTap(RemoteKeys.MEDIA_PREVIOUS)
                    container.nowPlaying.refresh()
                    return@launch
                }
            }
        }
    }

    private fun isSmartTubePackage(pkg: String): Boolean =
        pkg.contains("smarttube", ignoreCase = true) || pkg == "com.teamsmart.videomanager.tv"

    private fun startNowPlayingInternal() {
        if (!nowPlayingWanted || !foreground) return
        val device = activeDevice.value ?: devices.value.firstOrNull()
        if (device == null) {
            container.nowPlaying.stop()
            return
        }
        val approved = settings.value.adbApprovedDeviceId == device.id
        container.nowPlaying.watch(device, approved)
    }

    fun voiceDown() = container.connection.voiceDown()

    fun voiceUp() = container.connection.voiceUp()

    fun qualityGrade() = QualityScore.grade(metrics.value)

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    fun show(text: String, tone: MessageTone = MessageTone.INFO) {
        _messages.tryEmit(UiMessage(messageIds.incrementAndGet(), text, tone))
    }

    private fun normalizeHost(raw: String): String? {
        var host = raw.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .trimEnd('/')
        host = host.substringBefore('/')
        if (host.count { it == ':' } == 1) {
            val maybePort = host.substringAfter(':').toIntOrNull()
            if (maybePort != null) host = host.substringBefore(':')
        }
        return host.takeIf { it.isNotBlank() && it.length <= 253 }
    }

    override fun onCleared() {
        super.onCleared()
        pairingClient?.close()
        pairingClient = null
        scanJob?.cancel()
        container.discovery.stop()
        container.tvApps.cancelLoad()
        container.tvApps.cancelIconLoad()
        container.tvApps.cancelSettings()
        container.tvApps.cancelInstall()
        container.tvApps.cancelUninstalls()
        container.tvFiles.stop()
        container.nowPlaying.stop()
        container.tvScreen.stop()
        container.brightness.stop()
        if (container.tvRecorder.isActive) {
            // Finish and save a running TV recording before closing the bridge.
            container.scope.launch {
                container.tvRecorder.stopAndWait()
                container.adbConnection.close()
            }
        } else {
            container.adbConnection.close()
        }
        container.connection.onBackground()
    }

    private companion object {
        const val HEX_CHARS = "0123456789ABCDEF"
        // Matches SmartTube's VideoStateController: at position > 10 s the
        // first MEDIA_PREVIOUS restarts the current video instead of going back.
        const val SMARTTUBE_RESTART_THRESHOLD_MS = 10_000L
        const val SMARTTUBE_PREVIOUS_CONFIRM_WINDOW_MS = 5_000L
        const val SMARTTUBE_PREVIOUS_POLL_MS = 120L
        const val SMARTTUBE_PREVIOUS_REFRESH_MS = 400L
        /** Pause between typed channel digits so the set-top box sees separate presses. */
        const val IR_CHANNEL_DIGIT_GAP_MS = 180L
    }
}
