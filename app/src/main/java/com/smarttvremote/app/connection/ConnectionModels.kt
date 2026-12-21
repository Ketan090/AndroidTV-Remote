package com.smarttvremote.app.connection

import com.smarttvremote.app.protocol.RemoteTextFieldStatus
import com.smarttvremote.app.protocol.TvDeviceInfo
import com.smarttvremote.app.protocol.TvVolume

/** The state of the one active TV connection. */
sealed interface ConnectionState {
    data object Disconnected : ConnectionState

    data class Connecting(val deviceId: String, val deviceName: String) : ConnectionState

    data class Connected(
        val deviceId: String,
        val deviceName: String,
        val supportedFeatures: Int,
        val activeFeatures: Int,
        val deviceInfo: TvDeviceInfo,
        val handshakeMs: Long,
        val connectedAt: Long,
    ) : ConnectionState

    data class Reconnecting(
        val deviceId: String,
        val deviceName: String,
        val attempt: Int,
        val maxAttempts: Int,
    ) : ConnectionState

    data class Failed(
        val deviceId: String,
        val deviceName: String,
        val message: String,
        val needsPairing: Boolean = false,
    ) : ConnectionState
}

val ConnectionState.deviceIdOrNull: String?
    get() = when (this) {
        ConnectionState.Disconnected -> null
        is ConnectionState.Connecting -> deviceId
        is ConnectionState.Connected -> deviceId
        is ConnectionState.Reconnecting -> deviceId
        is ConnectionState.Failed -> deviceId
    }

/** Live state reported by the TV over the control connection. */
data class TvState(
    val volume: TvVolume? = null,
    val isOn: Boolean? = null,
    val textField: RemoteTextFieldStatus? = null,
    /** Increments every time the TV asks the remote to show its keyboard (`remote_ime_show_request`). */
    val imeShowRequestSeq: Long = 0,
    val currentAppPackage: String? = null,
    val currentAppLabel: String? = null,
)

sealed interface VoiceState {
    data object Idle : VoiceState
    data object Starting : VoiceState
    data class Listening(val amplitude: Float) : VoiceState
}

enum class MessageTone { INFO, SUCCESS, ERROR }

data class UiMessage(
    val id: Long,
    val text: String,
    val tone: MessageTone,
)

data class ConnectionMetrics(
    val handshakeMs: Long = 0,
    val connectedAt: Long = 0,
    val reconnects: Int = 0,
    val serverPings: Int = 0,
    val lastPingAt: Long = 0,
    val sentCommands: Int = 0,
    val failures: Int = 0,
)

enum class QualityGrade(val label: String) {
    EXCELLENT("Excellent"),
    GOOD("Good"),
    FAIR("Fair"),
    POOR("Poor"),
}

/**
 * Android TV Remote does not expose a round-trip latency probe to clients
 * (client pings are rejected by real TVs), so link health is derived from the
 * measured handshake time and observed stability instead of a made-up ping.
 */
object QualityScore {
    fun grade(metrics: ConnectionMetrics): QualityGrade {
        var score = 100
        when {
            metrics.handshakeMs > 2_500 -> score -= 35
            metrics.handshakeMs > 1_200 -> score -= 20
            metrics.handshakeMs > 650 -> score -= 10
        }
        score -= metrics.reconnects.coerceAtMost(4) * 12
        score -= metrics.failures.coerceAtMost(3) * 8
        score = score.coerceIn(0, 100)
        return when {
            score >= 85 -> QualityGrade.EXCELLENT
            score >= 65 -> QualityGrade.GOOD
            score >= 40 -> QualityGrade.FAIR
            else -> QualityGrade.POOR
        }
    }
}
