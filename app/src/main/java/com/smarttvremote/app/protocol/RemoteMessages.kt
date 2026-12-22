package com.smarttvremote.app.protocol

/**
 * Key codes injected with `RemoteKeyInject.key_code`.
 *
 * The numerical values are Android `KeyEvent` key codes, identical to the
 * `RemoteKeyCode` enum in the protocol's `remotemessage.proto`.
 */
object RemoteKeys {
    const val HOME = 3
    const val BACK = 4
    const val DPAD_UP = 19
    const val DPAD_DOWN = 20
    const val DPAD_LEFT = 21
    const val DPAD_RIGHT = 22
    const val DPAD_CENTER = 23
    const val VOLUME_UP = 24
    const val VOLUME_DOWN = 25
    const val POWER = 26
    const val ENTER = 66
    const val DEL = 67
    const val MENU = 82
    const val SEARCH = 84
    const val MEDIA_PLAY_PAUSE = 85
    const val MEDIA_STOP = 86
    const val MEDIA_NEXT = 87
    const val MEDIA_PREVIOUS = 88
    const val MEDIA_REWIND = 89
    const val MEDIA_FAST_FORWARD = 90
    const val MEDIA_PLAY = 126
    const val MEDIA_PAUSE = 127
    const val MUTE = 91
    const val VOLUME_MUTE = 164
    const val BRIGHTNESS_DOWN = 220
    const val BRIGHTNESS_UP = 221
    const val INFO = 165
    const val CHANNEL_UP = 166
    const val CHANNEL_DOWN = 167
    const val TV = 170
    const val GUIDE = 172
    const val CAPTIONS = 175
    const val SETTINGS = 176
    const val TV_POWER = 177
    const val TV_INPUT = 178
    const val APP_SWITCH = 187
    const val ASSIST = 219
    const val WAKEUP = 224
    const val SLEEP = 223
    const val LAST_CHANNEL = 229
    const val VOICE_ASSIST = 231
    const val TV_INPUT_HDMI_1 = 243
    const val TV_INPUT_HDMI_2 = 244
    const val ALL_APPS = 284
}

/** `RemoteDirection` values. DOWN/UP semantics discovered from real TVs. */
enum class KeyDirection(val wireValue: Int) {
    /** Key down, held until a matching [END_LONG]. Enables long-press and key repeat. */
    START_LONG(1),

    /** Key up. */
    END_LONG(2),

    /** Complete down+up tap in one message. */
    SHORT(3),
}

/**
 * Capability bit mask exchanged in `RemoteConfigure.code1` and
 * `RemoteSetActive.active`.
 */
object RemoteFeatures {
    const val PING = 1 shl 0
    const val KEY = 1 shl 1
    const val IME = 1 shl 2
    const val VOICE = 1 shl 3
    const val UNKNOWN_16 = 1 shl 4
    const val POWER = 1 shl 5
    const val VOLUME = 1 shl 6
    const val APP_LINK = 1 shl 9

    /**
     * Features requested by this client. The active mask is this value
     * intersected with what the TV advertises.
     */
    const val REQUESTED = PING or KEY or IME or VOICE or UNKNOWN_16 or POWER or VOLUME or APP_LINK

    fun describe(mask: Int): List<String> = buildList {
        if (mask and PING != 0) add("ping")
        if (mask and KEY != 0) add("key")
        if (mask and IME != 0) add("ime")
        if (mask and VOICE != 0) add("voice")
        if (mask and POWER != 0) add("power")
        if (mask and VOLUME != 0) add("volume")
        if (mask and APP_LINK != 0) add("app_link")
    }
}

/** Device information reported by the TV during the remote handshake. */
data class TvDeviceInfo(
    val model: String = "",
    val vendor: String = "",
    val osVersion: String = "",
    val packageName: String = "",
    val appVersion: String = "",
)

/** Status of the text field currently focused on the TV (sent by the TV). */
data class RemoteTextFieldStatus(
    val counterField: Int,
    val value: String,
    val start: Int,
    val end: Int,
    val label: String?,
)

/** Volume state pushed by the TV (`RemoteSetVolumeLevel`). */
data class TvVolume(val level: Int, val max: Int, val muted: Boolean)

/**
 * A message received from the TV on the remote port (6466). A single
 * `RemoteMessage` protobuf normally carries exactly one of these.
 */
sealed interface IncomingRemote {
    data class Configure(val features: Int, val deviceInfo: TvDeviceInfo) : IncomingRemote
    data object SetActive : IncomingRemote
    data class Error(val code: Int, val detail: String) : IncomingRemote
    data class PingRequest(val val1: Int, val val2: Int) : IncomingRemote
    data class PingResponse(val val1: Int) : IncomingRemote
    data class KeyInject(val keyCode: Int, val direction: Int) : IncomingRemote
    data class ImeKeyInject(
        val appPackage: String,
        val appLabel: String?,
        val appCounter: Int,
        val textField: RemoteTextFieldStatus?,
    ) : IncomingRemote
    data class ImeBatchEdit(val imeCounter: Int, val fieldCounter: Int) : IncomingRemote
    data class ImeShowRequest(val textField: RemoteTextFieldStatus?) : IncomingRemote
    data class VoiceBegin(val sessionId: Int, val packageName: String?) : IncomingRemote
    data class VoiceEnd(val sessionId: Int) : IncomingRemote
    data class Start(val started: Boolean) : IncomingRemote
    data class VolumeLevel(val volume: TvVolume, val playerModel: String?) : IncomingRemote
    data class AppLinkLaunchRequest(val appLink: String) : IncomingRemote
    data class Unknown(val fieldNumber: Int) : IncomingRemote
}

/**
 * Wire codec for the remote protocol messages (`remotemessage.proto`, proto3).
 *
 *   RemoteMessage
 *     1  remote_configure            RemoteConfigure { 1 code1, 2 device_info }
 *     2  remote_set_active           RemoteSetActive { 1 active }
 *     3  remote_error                RemoteError { 1 value, 2 message (RemoteMessage) }
 *     8  remote_ping_request         { 1 val1, 2 val2 }          (TV -> client)
 *     9  remote_ping_response        { 1 val1 }                  (client -> TV)
 *     10 remote_key_inject           { 1 key_code, 2 direction } (client -> TV)
 *     20 remote_ime_key_inject       { 1 app_info, 2 text_field_status } (TV -> client)
 *     21 remote_ime_batch_edit       { 1 ime_counter, 2 field_counter, 3 repeated edit_info } (both)
 *     22 remote_ime_show_request     { 2 remote_text_field_status } (TV -> client)
 *     30 remote_voice_begin          { 1 session_id, 2 package_name } (both)
 *     31 remote_voice_payload        { 1 session_id, 2 samples }  (client -> TV)
 *     32 remote_voice_end            { 1 session_id }             (client -> TV)
 *     40 remote_start                { 1 started }                (TV -> client)
 *     50 remote_set_volume_level     { 1..5, 6 volume_max, 7 volume_level, 8 volume_muted }
 *     90 remote_app_link_launch_request { 1 app_link }            (client -> TV)
 *
 *   RemoteDeviceInfo { 1 model, 2 vendor, 3 unknown1, 4 unknown2, 5 package_name, 6 app_version }
 *   RemoteAppInfo    { 1 counter, 10 label, 12 app_package }
 *   RemoteTextFieldStatus { 1 counter_field, 2 value, 3 start, 4 end, 5 int5, 6 label }
 *   RemoteEditInfo   { 1 insert, 2 text_field_status (RemoteImeObject) }
 *   RemoteImeObject  { 1 start, 2 end, 3 value }
 */
object RemoteMessageCodec {

    private const val F_CONFIGURE = 1
    private const val F_SET_ACTIVE = 2
    private const val F_ERROR = 3
    private const val F_PING_REQUEST = 8
    private const val F_PING_RESPONSE = 9
    private const val F_KEY_INJECT = 10
    private const val F_IME_KEY_INJECT = 20
    private const val F_IME_BATCH_EDIT = 21
    private const val F_IME_SHOW_REQUEST = 22
    private const val F_VOICE_BEGIN = 30
    private const val F_VOICE_PAYLOAD = 31
    private const val F_VOICE_END = 32
    private const val F_START = 40
    private const val F_VOLUME_LEVEL = 50
    private const val F_APP_LINK = 90

    // ------------------------------------------------------------------
    // Decoding (TV -> client)
    // ------------------------------------------------------------------

    /**
     * Decodes a RemoteMessage frame. The protocol practically sends a single
     * field per message, but protobuf allows several, so all recognised
     * fields are returned in order.
     */
    fun decode(data: ByteArray): List<IncomingRemote> {
        val fields = ProtoWire.parse(data)
        val out = ArrayList<IncomingRemote>(1)
        for (field in fields) {
            if (field.wireType != WireType.LENGTH_DELIMITED) continue
            val body = ProtoWire.parse(requireNotNull(field.bytes))
            when (field.number) {
                F_CONFIGURE -> out += decodeConfigure(body)
                F_SET_ACTIVE -> out += IncomingRemote.SetActive
                F_ERROR -> out += decodeError(body)
                F_PING_REQUEST -> out += IncomingRemote.PingRequest(
                    val1 = body.firstInt(1),
                    val2 = body.firstInt(2),
                )
                F_PING_RESPONSE -> out += IncomingRemote.PingResponse(val1 = body.firstInt(1))
                F_KEY_INJECT -> out += IncomingRemote.KeyInject(
                    keyCode = body.firstInt(1),
                    direction = body.firstInt(2),
                )
                F_IME_KEY_INJECT -> out += decodeImeKeyInject(body)
                F_IME_BATCH_EDIT -> out += IncomingRemote.ImeBatchEdit(
                    imeCounter = body.firstInt(1),
                    fieldCounter = body.firstInt(2),
                )
                F_IME_SHOW_REQUEST -> out += IncomingRemote.ImeShowRequest(
                    textField = body.firstMessage(2)?.let(::parseTextFieldStatus),
                )
                F_VOICE_BEGIN -> out += IncomingRemote.VoiceBegin(
                    sessionId = body.firstInt(1),
                    packageName = body.firstString(2).ifEmpty { null },
                )
                F_VOICE_END -> out += IncomingRemote.VoiceEnd(sessionId = body.firstInt(1))
                F_START -> out += IncomingRemote.Start(started = body.firstBool(1))
                F_VOLUME_LEVEL -> out += IncomingRemote.VolumeLevel(
                    volume = TvVolume(
                        level = body.firstInt(7),
                        max = body.firstInt(6),
                        muted = body.firstBool(8),
                    ),
                    playerModel = body.firstString(3).ifEmpty { null },
                )
                F_APP_LINK -> out += IncomingRemote.AppLinkLaunchRequest(appLink = body.firstString(1))
                else -> out += IncomingRemote.Unknown(field.number)
            }
        }
        return out
    }

    private fun decodeConfigure(body: List<ProtoField>): IncomingRemote.Configure {
        val info = body.firstMessage(2)
        val deviceInfo = if (info == null) TvDeviceInfo() else TvDeviceInfo(
            model = info.firstString(1),
            vendor = info.firstString(2),
            osVersion = info.firstString(4),
            packageName = info.firstString(5),
            appVersion = info.firstString(6),
        )
        return IncomingRemote.Configure(features = body.firstInt(1), deviceInfo = deviceInfo)
    }

    private fun decodeError(body: List<ProtoField>): IncomingRemote.Error {
        val code = body.firstInt(1)
        val nested = body.firstMessage(2)
        val detail = when {
            nested == null -> null
            nested.has(8) -> "The TV rejected a ping request."
            nested.has(10) -> "The TV rejected that key command."
            nested.has(F_IME_BATCH_EDIT) -> "The TV rejected the text input."
            nested.has(90) -> "The TV couldn't open that app or link."
            nested.has(F_SET_ACTIVE) -> "The TV rejected the feature configuration."
            nested.has(F_CONFIGURE) -> "The TV rejected the client configuration."
            nested.has(F_VOICE_PAYLOAD) || nested.has(F_VOICE_BEGIN) || nested.has(F_VOICE_END) ->
                "The TV rejected the voice session."
            else -> null
        }
        return IncomingRemote.Error(code = code, detail = detail ?: "The TV reported a protocol error (code $code).")
    }

    private fun decodeImeKeyInject(body: List<ProtoField>): IncomingRemote.ImeKeyInject {
        val appInfo = body.firstMessage(1) ?: emptyList()
        val textField = body.firstMessage(2)?.let(::parseTextFieldStatus)
        return IncomingRemote.ImeKeyInject(
            appPackage = appInfo.firstString(12),
            appLabel = appInfo.firstString(10).ifEmpty { null },
            appCounter = appInfo.firstInt(1),
            textField = textField,
        )
    }

    private fun parseTextFieldStatus(body: List<ProtoField>) = RemoteTextFieldStatus(
        counterField = body.firstInt(1),
        value = body.firstString(2),
        start = body.firstInt(3),
        end = body.firstInt(4),
        label = body.firstString(6).ifEmpty { null },
    )

    // ------------------------------------------------------------------
    // Encoding (client -> TV)
    // ------------------------------------------------------------------

    /** Reply to `RemoteConfigure`: confirm active features and identify the client. */
    fun encodeConfigureReply(activeFeatures: Int, appVersion: String): ByteArray = ProtoWire.build {
        message(F_CONFIGURE) {
            varint(1, activeFeatures)
            message(2) {
                varint(3, 1)
                string(4, "1")
                string(5, "atvremote")
                string(6, appVersion)
            }
        }
    }

    /** Reply to `RemoteSetActive`. */
    fun encodeSetActive(activeFeatures: Int): ByteArray = ProtoWire.build {
        message(F_SET_ACTIVE) { varint(1, activeFeatures) }
    }

    /** Reply to a TV keep-alive ping. `val1` must be echoed verbatim. */
    fun encodePingResponse(val1: Int): ByteArray = ProtoWire.build {
        message(F_PING_RESPONSE) { varint(1, val1) }
    }

    fun encodeKey(keyCode: Int, direction: KeyDirection): ByteArray = ProtoWire.build {
        message(F_KEY_INJECT) {
            varint(1, keyCode)
            varint(2, direction.wireValue)
        }
    }

    /**
     * Text injection through the TV's remote IME.
     *
     * The TV tells us its current IME counters (`ime_counter`, `field_counter`)
     * while a text field is focused. We then send one batch edit that inserts
     * [text] at the cursor: `edit_info[0].insert = 1` and
     * `text_field_status = {start: len, end: len, value: text}`.
     */
    fun encodeText(imeCounter: Int, fieldCounter: Int, text: String): ByteArray {
        val length = text.codePointCount(0, text.length)
        return ProtoWire.build {
            message(F_IME_BATCH_EDIT) {
                varint(1, imeCounter)
                varint(2, fieldCounter)
                message(3) {
                    varint(1, 1)
                    message(2) {
                        varint(1, length)
                        varint(2, length)
                        string(3, text)
                    }
                }
            }
        }
    }

    /** Ask the TV to open an app link (deep link) or an app id via `market://launch`. */
    fun encodeAppLink(appLink: String): ByteArray = ProtoWire.build {
        message(F_APP_LINK) { string(1, appLink) }
    }

    fun encodeVoiceBeginReply(sessionId: Int): ByteArray = ProtoWire.build {
        message(F_VOICE_BEGIN) { varint(1, sessionId) }
    }

    fun encodeVoicePayload(sessionId: Int, samples: ByteArray): ByteArray = ProtoWire.build {
        message(F_VOICE_PAYLOAD) {
            varint(1, sessionId)
            bytes(2, samples)
        }
    }

    fun encodeVoiceEnd(sessionId: Int): ByteArray = ProtoWire.build {
        message(F_VOICE_END) { varint(1, sessionId) }
    }

    /**
     * Best-effort human readable detail for an error code sent by the TV.
     * The protocol has used `value = 5` for "unsupported message" errors.
     */
    fun describeErrorCode(code: Int): String = when (code) {
        5 -> "Unsupported request"
        else -> "Error code $code"
    }
}
