package com.smarttvremote.app.connection

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.smarttvremote.app.data.AppSettings
import com.smarttvremote.app.data.DeviceRepository
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.network.FailureKind
import com.smarttvremote.app.network.RemoteClient
import com.smarttvremote.app.network.Tls
import com.smarttvremote.app.network.TvCertificateChangedException
import com.smarttvremote.app.network.TvConnectionException
import com.smarttvremote.app.protocol.IncomingRemote
import com.smarttvremote.app.protocol.KeyDirection
import com.smarttvremote.app.protocol.RemoteFeatures
import com.smarttvremote.app.protocol.RemoteKeys
import com.smarttvremote.app.security.IdentityVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

/**
 * Owns the active TV connection and translates UI intents into protocol
 * commands. All public methods are expected to be called from the main thread.
 *
 * Auto-reconnect is deliberately conservative: only an unexpectedly closed
 * connection is retried, with four backoff attempts, and only while the app is
 * in the foreground. A manual disconnect never reconnects by itself.
 */
class ConnectionManager(
    context: Context,
    private val repository: DeviceRepository,
    private val vault: IdentityVault,
    private val scope: CoroutineScope,
    private val clientVersion: String,
) {

    private val appContext = context.applicationContext

    val devices: StateFlow<List<PairedDevice>> =
        repository.devices.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val settings: StateFlow<AppSettings> =
        repository.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())

    private val _activeDeviceId = MutableStateFlow<String?>(null)
    val activeDeviceId: StateFlow<String?> = _activeDeviceId.asStateFlow()

    private val _connection = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connection: StateFlow<ConnectionState> = _connection.asStateFlow()

    private val _tvState = MutableStateFlow(TvState())
    val tvState: StateFlow<TvState> = _tvState.asStateFlow()

    private val _metrics = MutableStateFlow(ConnectionMetrics())
    val metrics: StateFlow<ConnectionMetrics> = _metrics.asStateFlow()

    private val _voice = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val voice: StateFlow<VoiceState> = _voice.asStateFlow()

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 32)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    private val messageIds = AtomicLong()

    private val clientEvents = Channel<ClientEvent>(Channel.UNLIMITED)
    private var clientSequence = 0
    private var currentClient: RemoteClient? = null
    private var currentClientId = 0
    private var connectJob: Job? = null

    private var foreground = true
    private var userDisconnect = false
    private var resumeDeviceId: String? = null

    private var voiceJob: Job? = null

    @Volatile
    private var releaseVoiceRequested = false

    @Volatile
    private var voiceEndedByTv = false

    @Volatile
    private var activeVoiceSessionId: Int? = null

    private var voiceSessionDeferred: CompletableDeferred<Int>? = null

    @Volatile
    private var activeAudio: AudioRecord? = null

    init {
        scope.launch {
            _activeDeviceId.value = repository.lastDeviceId.first()
        }
        scope.launch {
            for (event in clientEvents) handleClientEvent(event)
        }
    }

    // ------------------------------------------------------------------
    // Connection lifecycle
    // ------------------------------------------------------------------

    fun connect(deviceId: String, manual: Boolean = true) {
        if (!foreground && !manual) return
        val current = _connection.value
        if (current is ConnectionState.Connected && current.deviceId == deviceId) return

        userDisconnect = false
        resumeDeviceId = null
        connectJob?.cancel()
        currentClient?.close()
        currentClient = null
        currentClientId = 0
        stopVoice()
        _tvState.value = TvState()
        _activeDeviceId.value = deviceId
        scope.launch(Dispatchers.IO) { repository.setLastDeviceId(deviceId) }
        connectJob = scope.launch {
            openConnection(deviceId, reconnect = false, attempt = 0)
        }
    }

    fun retry() {
        val id = when (val state = _connection.value) {
            is ConnectionState.Failed -> state.deviceId
            else -> _activeDeviceId.value
        } ?: return
        connect(id, manual = true)
    }

    fun disconnect() {
        userDisconnect = true
        resumeDeviceId = null
        connectJob?.cancel()
        connectJob = null
        currentClient?.close()
        currentClient = null
        currentClientId = 0
        stopVoice()
        _connection.value = ConnectionState.Disconnected
        _tvState.value = TvState()
        _metrics.value = ConnectionMetrics()
    }

    fun forgetDevice(deviceId: String) {
        if (_connection.value.deviceIdOrNull == deviceId) disconnect()
        scope.launch {
            withContext(Dispatchers.IO) { vault.delete(deviceId) }
            repository.remove(deviceId)
            if (_activeDeviceId.value == deviceId) _activeDeviceId.value = null
        }
    }

    fun forgetAllDevices() {
        disconnect()
        scope.launch {
            withContext(Dispatchers.IO) { vault.deleteAll() }
            repository.clearDevices()
            _activeDeviceId.value = null
        }
    }

    fun onForeground() {
        foreground = true
        val id = resumeDeviceId
        resumeDeviceId = null
        if (id != null && !userDisconnect && settings.value.autoReconnect &&
            _activeDeviceId.value == id && _connection.value is ConnectionState.Disconnected
        ) {
            connect(id, manual = false)
        }
    }

    fun onBackground() {
        foreground = false
        resumeDeviceId = when (val state = _connection.value) {
            is ConnectionState.Connected,
            is ConnectionState.Connecting,
            is ConnectionState.Reconnecting,
            -> _activeDeviceId.value

            else -> null
        }
        connectJob?.cancel()
        connectJob = null
        currentClient?.close()
        currentClient = null
        currentClientId = 0
        stopVoice()
        _connection.value = ConnectionState.Disconnected
        _tvState.value = TvState()
    }

    private suspend fun openConnection(deviceId: String, reconnect: Boolean, attempt: Int) {
        val device = repository.findDevice(deviceId)
        if (device == null) {
            _connection.value = ConnectionState.Failed(
                deviceId,
                "Android TV",
                "This TV is no longer saved on this phone.",
                needsPairing = true,
            )
            return
        }

        if (!reconnect) {
            _connection.value = ConnectionState.Connecting(deviceId, device.name)
            _metrics.value = ConnectionMetrics()
        } else {
            _connection.value = ConnectionState.Reconnecting(
                deviceId,
                device.name,
                attempt,
                MAX_RECONNECTS,
            )
        }

        val identity = withContext(Dispatchers.IO) { vault.load(deviceId) }
        if (identity == null) {
            _connection.value = ConnectionState.Failed(
                deviceId,
                device.name,
                "The saved pairing for ${device.name} is missing. Pair this TV again.",
                needsPairing = true,
            )
            return
        }
        val pin = Tls.pinFromHex(device.pinSha256)
        if (pin == null) {
            _connection.value = ConnectionState.Failed(
                deviceId,
                device.name,
                "The saved pairing data for ${device.name} is damaged. Pair this TV again.",
                needsPairing = true,
            )
            return
        }

        val clientId = ++clientSequence
        val client = RemoteClient(
            host = device.host,
            identity = identity,
            pinnedCertificateSha256 = pin,
            scope = scope,
            listener = ClientListener(clientId),
            controlPort = device.controlPort,
            clientVersion = clientVersion,
        )
        currentClient = client
        currentClientId = clientId

        val started = SystemClock.elapsedRealtime()
        try {
            val handshake = client.connect()
            if (client.isClosed) {
                throw TvConnectionException(
                    FailureKind.PROTOCOL,
                    "The TV closed the connection during setup.",
                )
            }
            if (currentClient !== client) {
                client.close()
                return
            }
            val elapsed = SystemClock.elapsedRealtime() - started
            val now = System.currentTimeMillis()
            _connection.value = ConnectionState.Connected(
                deviceId = deviceId,
                deviceName = device.name,
                supportedFeatures = handshake.supportedFeatures,
                activeFeatures = handshake.activeFeatures,
                deviceInfo = handshake.deviceInfo,
                handshakeMs = elapsed,
                connectedAt = now,
            )
            _tvState.value = TvState()
            _metrics.update {
                it.copy(
                    handshakeMs = elapsed,
                    connectedAt = now,
                    serverPings = 0,
                    lastPingAt = 0,
                    failures = 0,
                    reconnects = if (reconnect) maxOf(it.reconnects, attempt) else 0,
                    sentCommands = if (reconnect) it.sentCommands else 0,
                )
            }
            repository.updateAfterConnect(
                id = deviceId,
                info = handshake.deviceInfo,
                supportedFeatures = handshake.supportedFeatures,
                now = now,
            )
            message(
                if (reconnect) "Reconnected to ${device.name}" else "Connected to ${device.name}",
                MessageTone.SUCCESS,
            )
        } catch (e: CancellationException) {
            client.close()
            throw e
        } catch (e: Throwable) {
            client.close()
            if (currentClient !== client) return
            currentClient = null
            currentClientId = 0

            val kind = (e as? TvConnectionException)?.kind
            val canRetry = reconnect && !userDisconnect && foreground &&
                settings.value.autoReconnect && attempt < MAX_RECONNECTS
            _metrics.update { it.copy(failures = it.failures + 1) }

            if (canRetry) {
                val nextAttempt = attempt + 1
                _connection.value = ConnectionState.Reconnecting(
                    deviceId,
                    device.name,
                    nextAttempt,
                    MAX_RECONNECTS,
                )
                _metrics.update { it.copy(reconnects = it.reconnects + 1) }
                delay(RECONNECT_DELAYS[attempt])
                if (!userDisconnect && foreground && _activeDeviceId.value == deviceId) {
                    openConnection(deviceId, reconnect = true, attempt = nextAttempt)
                }
                return
            }

            _connection.value = ConnectionState.Failed(
                deviceId = deviceId,
                deviceName = device.name,
                message = failureMessage(e, device),
                needsPairing = kind == FailureKind.TLS_REJECTED || kind == FailureKind.CERT_CHANGED,
            )
        }
    }

    private fun startReconnect(deviceId: String, deviceName: String) {
        connectJob?.cancel()
        connectJob = scope.launch {
            _connection.value = ConnectionState.Reconnecting(
                deviceId,
                deviceName,
                1,
                MAX_RECONNECTS,
            )
            _metrics.update { it.copy(reconnects = it.reconnects + 1) }
            delay(RECONNECT_DELAYS[0])
            if (!userDisconnect && foreground && _activeDeviceId.value == deviceId) {
                openConnection(deviceId, reconnect = true, attempt = 1)
            }
        }
    }

    private fun handleClientEvent(event: ClientEvent) {
        when (event) {
            is ClientEvent.Incoming -> {
                if (event.clientId != currentClientId) return
                handleIncoming(event.event)
            }

            is ClientEvent.Closed -> {
                if (event.clientId != currentClientId) return
                currentClient = null
                currentClientId = 0
                stopVoice()

                if (!foreground || userDisconnect) {
                    _connection.value = ConnectionState.Disconnected
                    return
                }

                val state = _connection.value
                if (state is ConnectionState.Connected) {
                    _metrics.update { it.copy(failures = it.failures + 1) }
                    if (settings.value.autoReconnect) {
                        startReconnect(state.deviceId, state.deviceName)
                    } else {
                        _connection.value = ConnectionState.Failed(
                            state.deviceId,
                            state.deviceName,
                            "Connection to ${state.deviceName} was lost.",
                        )
                    }
                }
                // While Connecting, connect() observes client.isClosed and
                // produces the failure itself. While Reconnecting, the retry
                // loop owns the state.
            }
        }
    }

    private fun handleIncoming(event: IncomingRemote) {
        when (event) {
            is IncomingRemote.PingRequest -> {
                _metrics.update {
                    it.copy(
                        serverPings = it.serverPings + 1,
                        lastPingAt = System.currentTimeMillis(),
                    )
                }
            }

            is IncomingRemote.VolumeLevel -> {
                _tvState.update { it.copy(volume = event.volume) }
            }

            is IncomingRemote.Start -> {
                _tvState.update { it.copy(isOn = event.started) }
            }

            is IncomingRemote.ImeKeyInject -> {
                _tvState.update {
                    it.copy(
                        textField = event.textField,
                        currentAppPackage = event.appPackage.ifBlank { it.currentAppPackage },
                        currentAppLabel = event.appLabel ?: it.currentAppLabel,
                    )
                }
            }

            is IncomingRemote.ImeShowRequest -> {
                // The TV is asking the remote to show its keyboard for a focused
                // text field. Bump a sequence number so the UI opens the keyboard
                // box automatically, once per request.
                _tvState.update { state ->
                    state.copy(
                        textField = event.textField ?: state.textField,
                        imeShowRequestSeq = state.imeShowRequestSeq + 1,
                    )
                }
            }

            is IncomingRemote.Error -> {
                message(event.detail, MessageTone.ERROR)
            }

            is IncomingRemote.VoiceBegin -> {
                val deferred = voiceSessionDeferred
                if (deferred != null && !deferred.isCompleted) {
                    deferred.complete(event.sessionId)
                } else if (_voice.value is VoiceState.Idle) {
                    // A stale session (e.g. the user released before it
                    // arrived) should be closed instead of left open on the TV.
                    currentClient?.sendVoiceEnd(event.sessionId)
                }
            }

            is IncomingRemote.VoiceEnd -> {
                // The TV ended the voice session (timeout, assistant closed,
                // or the user tapped something on the TV). Stop sending audio.
                if (activeVoiceSessionId == event.sessionId || voiceSessionDeferred != null) {
                    voiceEndedByTv = true
                    releaseVoiceRequested = true
                    runCatching { activeAudio?.stop() }
                }
            }

            else -> Unit
        }
    }

    // ------------------------------------------------------------------
    // Commands
    // ------------------------------------------------------------------

    fun keyDown(code: Int) {
        val state = _connection.value as? ConnectionState.Connected ?: return
        if (!supportsKey(state.supportedFeatures, code)) return
        val client = currentClient ?: return
        if (client.sendKey(code, KeyDirection.START_LONG)) bumpCommands()
    }

    fun keyUp(code: Int) {
        currentClient?.sendKey(code, KeyDirection.END_LONG)
    }

    fun keyTap(code: Int) {
        val state = _connection.value as? ConnectionState.Connected ?: return
        if (!supportsKey(state.supportedFeatures, code)) return
        val client = currentClient ?: return
        if (client.sendKey(code, KeyDirection.SHORT)) bumpCommands()
    }

    fun sendText(text: String): Boolean {
        val state = _connection.value as? ConnectionState.Connected ?: return false
        if (state.supportedFeatures and RemoteFeatures.IME == 0) return false
        if (text.isEmpty()) return false
        val client = currentClient ?: return false
        val sent = client.sendText(text)
        if (sent) bumpCommands()
        return sent
    }

    fun launchApp(link: String): Boolean {
        val state = _connection.value as? ConnectionState.Connected ?: return false
        if (state.supportedFeatures and RemoteFeatures.APP_LINK == 0) return false
        val client = currentClient ?: return false
        val sent = client.sendAppLink(link)
        if (sent) bumpCommands()
        return sent
    }

    private fun supportsKey(features: Int, code: Int): Boolean = when (code) {
        RemoteKeys.VOLUME_UP, RemoteKeys.VOLUME_DOWN, RemoteKeys.MUTE, RemoteKeys.VOLUME_MUTE ->
            features and RemoteFeatures.VOLUME != 0
        RemoteKeys.POWER, RemoteKeys.TV_POWER ->
            features and RemoteFeatures.POWER != 0
        else -> features and RemoteFeatures.KEY != 0
    }

    private fun bumpCommands() {
        _metrics.update { it.copy(sentCommands = it.sentCommands + 1) }
    }

    // ------------------------------------------------------------------
    // Voice
    // ------------------------------------------------------------------

    fun voiceDown() {
        val state = _connection.value as? ConnectionState.Connected ?: return
        if (_voice.value !is VoiceState.Idle) return
        if (state.supportedFeatures and RemoteFeatures.VOICE == 0) return
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            message("Microphone permission is needed for voice search.", MessageTone.ERROR)
            return
        }
        val client = currentClient ?: return
        releaseVoiceRequested = false
        voiceEndedByTv = false
        activeVoiceSessionId = null
        voiceJob?.cancel()
        voiceJob = scope.launch { runVoiceSession(client) }
    }

    fun voiceUp() {
        releaseVoiceRequested = true
        runCatching { activeAudio?.stop() }
    }

    private suspend fun runVoiceSession(client: RemoteClient) {
        _voice.value = VoiceState.Starting
        // Register the waiter BEFORE sending KEYCODE_SEARCH: the TV can answer
        // with remote_voice_begin on the reader coroutine before sendKey()
        // returns, and that reply must find the waiter or the session is lost.
        val deferred = CompletableDeferred<Int>()
        voiceSessionDeferred = deferred
        // Android TV's remote service starts a streaming voice session when it
        // receives KEYCODE_SEARCH, then answers with remote_voice_begin.
        client.sendKey(RemoteKeys.SEARCH, KeyDirection.SHORT)
        val session = try {
            withTimeoutOrNull(VOICE_SESSION_TIMEOUT_MS) { deferred.await() }
        } finally {
            voiceSessionDeferred = null
        }

        if (session == null) {
            if (!releaseVoiceRequested) {
                message(
                    "The TV didn't start a voice session. Keep the TV on the home screen and try again.",
                    MessageTone.INFO,
                )
            }
            _voice.value = VoiceState.Idle
            return
        }
        activeVoiceSessionId = session
        if (currentClient !== client || _connection.value !is ConnectionState.Connected) {
            client.sendVoiceEnd(session)
            activeVoiceSessionId = null
            _voice.value = VoiceState.Idle
            return
        }

        // Reply with the TV's session id immediately, then start streaming the
        // microphone. Any audio sent before this reply is ignored by the TV.
        client.sendVoiceBeginReply(session)
        if (releaseVoiceRequested) {
            client.sendVoiceEnd(session)
            activeVoiceSessionId = null
            _voice.value = VoiceState.Idle
            return
        }

        try {
            withContext(Dispatchers.IO) { streamMicrophone(client, session) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            if (!releaseVoiceRequested) {
                message("Microphone access was denied. Allow the microphone permission for this app.", MessageTone.ERROR)
            }
        } catch (e: IllegalStateException) {
            if (!releaseVoiceRequested) {
                message(e.message ?: "The microphone couldn't start on this phone.", MessageTone.ERROR)
            }
        } catch (e: Exception) {
            if (!releaseVoiceRequested) {
                message("Voice input stopped: ${e.message ?: "microphone error"}.", MessageTone.ERROR)
            }
        } finally {
            activeAudio = null
            if (currentClient === client && !client.isClosed && !voiceEndedByTv) {
                client.sendVoiceEnd(session)
            }
            activeVoiceSessionId = null
            _voice.value = VoiceState.Idle
        }
    }

    /**
     * Streams 8 kHz, 16-bit mono PCM to the TV in protocol-sized chunks.
     *
     * Audio is captured in short 40 ms frames (non-blocking, so releasing the
     * button stops within one frame) and accumulated into 8 KB payloads, which
     * is the minimum chunk size Android TV remote services accept. The final
     * partial chunk is zero-padded so its byte length always matches the
     * declared payload. Only real recorded audio is ever sent.
     */
    private fun streamMicrophone(client: RemoteClient, sessionId: Int) {
        val minBuffer = AudioRecord.getMinBufferSize(
            VOICE_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) throw IllegalStateException("This phone can't record 8 kHz audio.")
        val bufferSize = maxOf(minBuffer, VOICE_CHUNK_BYTES * 2)

        val record = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(VOICE_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(bufferSize)
                .build()
        } catch (e: Exception) {
            throw IllegalStateException("The microphone is unavailable on this phone.", e)
        }

        try {
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("The microphone is unavailable on this phone.")
            }
            runCatching { record.startRecording() }
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("The microphone didn't start. It may be in use by another app.")
            }
            activeAudio = record
            _voice.value = VoiceState.Listening(0f)

            val pcm = ByteArray(VOICE_CHUNK_BYTES)
            val readBuffer = ByteArray(VOICE_FRAME_BYTES)
            var filled = 0
            var lastLevelUpdate = 0L
            var lastAudioAt = SystemClock.elapsedRealtime()

            fun flushFinalChunk() {
                if (filled <= 0) return
                val chunk = pcm.copyOf(VOICE_CHUNK_BYTES)
                client.sendVoicePayload(sessionId, chunk)
                filled = 0
            }

            while (!releaseVoiceRequested && !voiceEndedByTv) {
                val read = record.read(
                    readBuffer,
                    0,
                    readBuffer.size,
                    AudioRecord.READ_NON_BLOCKING,
                )
                if (read < 0) {
                    // AudioRecord.stop() from voiceUp() can make an in-flight
                    // non-blocking read fail; that is a normal release.
                    if (releaseVoiceRequested) break
                    throw IllegalStateException("The microphone stopped unexpectedly (code $read).")
                }
                if (read > 0) {
                    lastAudioAt = SystemClock.elapsedRealtime()
                    var offset = 0
                    while (offset < read) {
                        val take = minOf(read - offset, VOICE_CHUNK_BYTES - filled)
                        readBuffer.copyInto(pcm, filled, offset, offset + take)
                        filled += take
                        offset += take
                        if (filled == VOICE_CHUNK_BYTES) {
                            if (!client.sendVoicePayload(sessionId, pcm.copyOf(VOICE_CHUNK_BYTES))) {
                                return
                            }
                            filled = 0
                        }
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastLevelUpdate >= 80) {
                        val levelLength = minOf(read, readBuffer.size)
                        _voice.value = VoiceState.Listening(
                            if (levelLength >= 2) amplitudeOf(readBuffer, levelLength) else 0f,
                        )
                        lastLevelUpdate = now
                    }
                } else {
                    // Non-blocking read returned no new samples yet. Sleep for
                    // about one frame so the loop stays paced to wall-clock time.
                    if (SystemClock.elapsedRealtime() - lastAudioAt > VOICE_STALL_TIMEOUT_MS) {
                        throw IllegalStateException("The microphone isn't returning audio.")
                    }
                    try {
                        Thread.sleep(VOICE_POLL_MS)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    }
                }
            }
            flushFinalChunk()
        } finally {
            activeAudio = null
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            }
            runCatching { record.release() }
        }
    }

    private fun amplitudeOf(buffer: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sum = 0.0
        var count = 0
        var index = 0
        while (index + 1 < length) {
            val sample = ((buffer[index + 1].toInt() shl 8) or (buffer[index].toInt() and 0xFF)).toShort()
            sum += sample.toDouble() * sample.toDouble()
            count++
            index += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sum / count)
        return (rms / 3_500.0).coerceIn(0.0, 1.0).toFloat()
    }

    private fun stopVoice() {
        releaseVoiceRequested = true
        voiceEndedByTv = false
        runCatching { activeAudio?.stop() }
        activeAudio = null
        voiceJob?.cancel()
        voiceJob = null
        voiceSessionDeferred = null
        activeVoiceSessionId = null
        _voice.value = VoiceState.Idle
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun failureMessage(error: Throwable, device: PairedDevice): String {
        val failure = error as? TvConnectionException
        return when (failure?.kind) {
            FailureKind.UNREACHABLE ->
                "Couldn't reach ${device.name} at ${device.host}. Make sure the TV is on and on the same Wi-Fi network."
            FailureKind.TLS_REJECTED ->
                "The TV didn't accept this phone's saved pairing. It may have been reset, or the pairing was removed on the TV. Pair this TV again."
            FailureKind.CERT_CHANGED ->
                "This TV's security certificate changed. For safety the connection was blocked. Forget the TV and pair it again."
            FailureKind.HANDSHAKE ->
                "The TV accepted the connection but didn't finish the remote handshake. Make sure the TV is awake, then try again."
            FailureKind.PROTOCOL ->
                "The TV closed the connection. ${failure.message}"
            FailureKind.CANCELLED -> "Connection cancelled."
            null -> "Couldn't connect to ${device.name}. ${error.message.orEmpty()}".trim()
        }
    }

    private fun message(text: String, tone: MessageTone) {
        _messages.tryEmit(UiMessage(messageIds.incrementAndGet(), text, tone))
    }

    private inner class ClientListener(private val id: Int) : RemoteClient.Listener {
        override fun onEvent(event: IncomingRemote) {
            clientEvents.trySend(ClientEvent.Incoming(id, event))
        }

        override fun onClosed(cause: Throwable?) {
            clientEvents.trySend(ClientEvent.Closed(id, cause))
        }
    }

    private sealed interface ClientEvent {
        data class Incoming(val clientId: Int, val event: IncomingRemote) : ClientEvent
        data class Closed(val clientId: Int, val cause: Throwable?) : ClientEvent
    }

    private companion object {
        const val MAX_RECONNECTS = 4
        val RECONNECT_DELAYS = longArrayOf(1_000L, 2_000L, 4_000L, 8_000L)

        const val VOICE_SESSION_TIMEOUT_MS = 2_500L
        const val VOICE_SAMPLE_RATE = 8_000
        const val VOICE_CHUNK_BYTES = 8 * 1024
        // 40 ms of 8 kHz, 16-bit mono audio per read.
        const val VOICE_FRAME_BYTES = 640
        const val VOICE_POLL_MS = 8L
        const val VOICE_STALL_TIMEOUT_MS = 2_000L
    }
}
