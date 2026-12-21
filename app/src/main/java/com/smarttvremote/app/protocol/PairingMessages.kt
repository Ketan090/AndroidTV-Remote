package com.smarttvremote.app.protocol

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Pairing protocol ("polo") wire messages used on TLS port 6467 of the Android
 * TV Remote Service.
 *
 * Field numbers follow the official `polo.proto` (proto2) published in
 * AOSP `platform/external/google-tv-pairing-protocol`, as adapted by the
 * Remote Service v2 (protocol version 2).
 *
 *   OuterMessage
 *     1  protocol_version (uint32)        always 2 for Remote Service v2
 *     2  status (enum)                    200 OK, 400 ERROR, 401 BAD_CONFIGURATION, 402 BAD_SECRET
 *     10 pairing_request   { 1 service_name, 2 client_name }
 *     11 pairing_request_ack { 1 server_name }
 *     20 options           { 1 repeated Encoding input_encodings, 2 repeated Encoding output_encodings, 3 preferred_role }
 *     30 configuration     { 1 Encoding encoding, 2 client_role }
 *     31 configuration_ack { }            (empty)
 *     40 secret            { 1 bytes secret }
 *     41 secret_ack        { 1 bytes secret }
 *
 *   Encoding { 1 type, 2 symbol_length }
 */
object PairingProtocol {
    const val PROTOCOL_VERSION = 2

    const val STATUS_OK = 200
    const val STATUS_ERROR = 400
    const val STATUS_BAD_CONFIGURATION = 401
    const val STATUS_BAD_SECRET = 402

    const val ROLE_UNKNOWN = 0
    const val ROLE_INPUT = 1
    const val ROLE_OUTPUT = 2

    const val ENCODING_UNKNOWN = 0
    const val ENCODING_ALPHANUMERIC = 1
    const val ENCODING_NUMERIC = 2
    const val ENCODING_HEXADECIMAL = 3
    const val ENCODING_QRCODE = 4

    const val SERVICE_NAME = "atvremote"

    fun encodePairingRequest(clientName: String): ByteArray = ProtoWire.build {
        varint(1, PROTOCOL_VERSION)
        varint(2, STATUS_OK)
        message(10) {
            string(1, SERVICE_NAME)
            string(2, clientName)
        }
    }

    /**
     * Client capabilities: we can only *type* a code (ROLE_TYPE_INPUT) and
     * prefer a 6 character hexadecimal code, which is what Android TV shows.
     */
    fun encodeOptions(): ByteArray = ProtoWire.build {
        varint(1, PROTOCOL_VERSION)
        varint(2, STATUS_OK)
        message(20) {
            message(1) {
                varint(1, ENCODING_HEXADECIMAL)
                varint(2, 6)
            }
            varint(3, ROLE_INPUT)
        }
    }

    fun encodeConfiguration(): ByteArray = ProtoWire.build {
        varint(1, PROTOCOL_VERSION)
        varint(2, STATUS_OK)
        message(30) {
            message(1) {
                varint(1, ENCODING_HEXADECIMAL)
                varint(2, 6)
            }
            varint(2, ROLE_INPUT)
        }
    }

    fun encodeSecret(secret: ByteArray): ByteArray = ProtoWire.build {
        varint(1, PROTOCOL_VERSION)
        varint(2, STATUS_OK)
        message(40) { bytes(1, secret) }
    }
}

/** One encoding option advertised in a pairing `Options` message. */
data class PairingEncoding(val type: Int, val symbolLength: Int)

/** Decoded, direction-agnostic view of a pairing OuterMessage. */
data class PairingMessage(
    val protocolVersion: Int,
    val status: Int,
    val pairingRequest: PairingRequest? = null,
    val pairingRequestAck: PairingRequestAck? = null,
    val options: PairingOptions? = null,
    val configuration: PairingConfiguration? = null,
    val configurationAck: Boolean = false,
    val secret: ByteArray? = null,
    val secretAck: ByteArray? = null,
) {
    data class PairingRequest(val serviceName: String, val clientName: String)
    data class PairingRequestAck(val serverName: String)
    data class PairingOptions(
        val inputEncodings: List<PairingEncoding>,
        val outputEncodings: List<PairingEncoding>,
        val preferredRole: Int,
    )
    data class PairingConfiguration(val encoding: PairingEncoding?, val clientRole: Int)

    val isOk: Boolean get() = status == PairingProtocol.STATUS_OK

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PairingMessage) return false
        return protocolVersion == other.protocolVersion && status == other.status &&
            pairingRequest == other.pairingRequest && pairingRequestAck == other.pairingRequestAck &&
            options == other.options && configuration == other.configuration &&
            configurationAck == other.configurationAck && secret.contentEquals(other.secret) &&
            secretAck.contentEquals(other.secretAck)
    }

    override fun hashCode(): Int {
        var result = protocolVersion
        result = 31 * result + status
        result = 31 * result + (pairingRequest?.hashCode() ?: 0)
        result = 31 * result + (pairingRequestAck?.hashCode() ?: 0)
        result = 31 * result + (options?.hashCode() ?: 0)
        result = 31 * result + (configuration?.hashCode() ?: 0)
        result = 31 * result + configurationAck.hashCode()
        result = 31 * result + (secret?.contentHashCode() ?: 0)
        result = 31 * result + (secretAck?.contentHashCode() ?: 0)
        return result
    }
}

/** Encoder/decoder for pairing [PairingMessage]s. */
object PairingCodec {

    fun encode(message: PairingMessage): ByteArray = ProtoWire.build {
        varint(1, message.protocolVersion)
        varint(2, message.status)
        message.pairingRequest?.let { req ->
            message(10) {
                string(1, req.serviceName)
                string(2, req.clientName)
            }
        }
        message.pairingRequestAck?.let { ack ->
            message(11) { string(1, ack.serverName) }
        }
        message.options?.let { options ->
            message(20) {
                options.inputEncodings.forEach { enc ->
                    message(1) {
                        varint(1, enc.type)
                        varint(2, enc.symbolLength)
                    }
                }
                options.outputEncodings.forEach { enc ->
                    message(2) {
                        varint(1, enc.type)
                        varint(2, enc.symbolLength)
                    }
                }
                varint(3, options.preferredRole)
            }
        }
        message.configuration?.let { config ->
            message(30) {
                config.encoding?.let { enc ->
                    message(1) {
                        varint(1, enc.type)
                        varint(2, enc.symbolLength)
                    }
                }
                varint(2, config.clientRole)
            }
        }
        if (message.configurationAck) emptyMessage(31)
        message.secret?.let { secret -> message(40) { bytes(1, secret) } }
        message.secretAck?.let { secret -> message(41) { bytes(1, secret) } }
    }

    /**
     * Decodes an OuterMessage.
     *
     * @throws ProtoException when the payload is malformed or misses the
     *   required `protocol_version` / `status` fields.
     */
    fun decode(data: ByteArray): PairingMessage {
        val fields = ProtoWire.parse(data)
        val version = fields.firstVarint(1)?.toInt()
            ?: throw ProtoException("Pairing message is missing protocol_version")
        val status = fields.firstVarint(2)?.toInt()
            ?: throw ProtoException("Pairing message is missing status")

        // Fields are optional submessages (proto2 `optional`): presence is
        // checked by field number, not by content, because several messages
        // (e.g. configuration_ack) are legitimately empty.
        val request = fields.firstMessage(10)?.let {
            PairingMessage.PairingRequest(
                serviceName = it.firstString(1),
                clientName = it.firstString(2),
            )
        }
        val requestAck = fields.firstMessage(11)?.let {
            PairingMessage.PairingRequestAck(serverName = it.firstString(1))
        }
        val options = fields.firstMessage(20)?.let { parseOptions(it) }
        val configuration = fields.firstMessage(30)?.let { msg ->
            PairingMessage.PairingConfiguration(
                encoding = msg.firstMessage(1)?.let { parseEncoding(it) },
                clientRole = msg.firstInt(2),
            )
        }
        val configAck = fields.has(31)
        val secret = fields.firstMessage(40)?.firstBytes(1) ?: ByteArray(0).takeIf { fields.has(40) }
        val secretAck = fields.firstMessage(41)?.firstBytes(1) ?: ByteArray(0).takeIf { fields.has(41) }

        return PairingMessage(
            protocolVersion = version,
            status = status,
            pairingRequest = request,
            pairingRequestAck = requestAck,
            options = options,
            configuration = configuration,
            configurationAck = configAck,
            secret = secret,
            secretAck = secretAck,
        )
    }

    private fun parseOptions(msg: List<ProtoField>): PairingMessage.PairingOptions {
        return PairingMessage.PairingOptions(
            inputEncodings = msg.allMessages(1).map(::parseEncoding),
            outputEncodings = msg.allMessages(2).map(::parseEncoding),
            preferredRole = msg.firstInt(3),
        )
    }

    private fun parseEncoding(msg: List<ProtoField>) = PairingEncoding(
        type = msg.firstInt(1),
        symbolLength = msg.firstInt(2),
    )
}

/**
 * Verification of the 6 character pairing code displayed on the TV.
 *
 * Android TV Remote Service derives the pairing secret as:
 *
 *   H = SHA-256( unsigned(clientModulus) || unsigned(clientExponent)
 *              || unsigned(serverModulus) || unsigned(serverExponent)
 *              || hexDecode(code[2..5]) )
 *
 * The first byte of H must equal the first two hex characters of the code
 * (the part the user reads off the TV); the remaining 4 characters are the
 * shared input mixed into the digest. `H` itself is sent back as `Secret`.
 * This proves both sides hold the same client/server keys and that the person
 * holding the phone can see the TV screen (protection against MITM).
 */
object PairingCode {

    private val CODE_PATTERN = Regex("^[0-9a-fA-F]{6}$")

    /** Removes whitespace and dashes people commonly type or paste. */
    fun sanitize(raw: String): String =
        raw.trim().replace(" ", "").replace("-", "")

    fun isValidFormat(code: String): Boolean = CODE_PATTERN.matches(code)

    /**
     * @return the 32-byte secret to send in `Secret`, or `null` if the code
     *   has an invalid format or its check digits do not match the key pair
     *   (i.e. the code is wrong or belongs to another pairing session).
     */
    fun computeSecret(
        clientModulus: BigInteger,
        clientExponent: BigInteger,
        serverModulus: BigInteger,
        serverExponent: BigInteger,
        rawCode: String,
    ): ByteArray? {
        val code = sanitize(rawCode)
        if (!isValidFormat(code)) return null

        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(unsignedBytes(clientModulus))
        digest.update(unsignedBytes(clientExponent))
        digest.update(unsignedBytes(serverModulus))
        digest.update(unsignedBytes(serverExponent))
        val salt = hexToBytes(code.substring(2))
        digest.update(salt)
        val hash = digest.digest()

        val expectedCheck = hexToBytes(code.substring(0, 2))[0]
        return if (hash[0] == expectedCheck) hash else null
    }

    /**
     * Big-endian unsigned bytes without the sign byte that
     * [BigInteger.toByteArray] adds when the most significant bit is set.
     * Mirrors Python's `int.to_bytes((bit_length + 7) // 8, "big")`.
     */
    fun unsignedBytes(value: BigInteger): ByteArray {
        require(value.signum() >= 0) { "value must be non-negative" }
        if (value.signum() == 0) return byteArrayOf(0)
        val raw = value.toByteArray()
        var start = 0
        while (start < raw.size - 1 && raw[start] == 0.toByte()) start++
        return if (start == 0) raw else raw.copyOfRange(start, raw.size)
    }

    private fun hexToBytes(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "hex string must have even length" }
        return ByteArray(hex.length / 2) { i ->
            ((Character.digit(hex[i * 2], 16) shl 4) or Character.digit(hex[i * 2 + 1], 16)).toByte()
        }
    }

    /** Formats a code as "ABC 123" for readable on-screen grouping. */
    fun formatForDisplay(code: String): String =
        if (code.length == 6) "${code.substring(0, 3)} ${code.substring(3)}" else code
}
