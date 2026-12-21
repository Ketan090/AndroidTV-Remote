package com.smarttvremote.app.protocol

import java.io.ByteArrayOutputStream

/**
 * Thrown when a protobuf payload cannot be parsed or a message violates the
 * protocol grammar. Callers treat this as a broken connection, never as a
 * recoverable application error.
 */
class ProtoException(message: String) : Exception(message)

/**
 * A single field of a protobuf message, decoded from the wire.
 *
 * Only the wire types used by the Android TV Remote protocol are supported:
 * varint (0), 64-bit (1), length-delimited (2) and 32-bit (5). Deprecated
 * group wire types (3/4) are rejected.
 */
data class ProtoField(
    val number: Int,
    val wireType: Int,
    val varintValue: Long = 0L,
    val bytes: ByteArray? = null,
) {
    fun asInt(): Int = varintValue.toInt()
    fun asBoolean(): Boolean = varintValue != 0L
    fun asString(): String = String(requireNotNull(bytes), Charsets.UTF_8)

    // Data class equality on ByteArray needs structural comparison; tests rely on it.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ProtoField) return false
        return number == other.number && wireType == other.wireType &&
            varintValue == other.varintValue && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = number
        result = 31 * result + wireType
        result = 31 * result + varintValue.hashCode()
        result = 31 * result + (bytes?.contentHashCode() ?: 0)
        return result
    }
}

/** Protobuf wire types. */
object WireType {
    const val VARINT = 0
    const val FIXED64 = 1
    const val LENGTH_DELIMITED = 2
    const val FIXED32 = 5
}

/**
 * Minimal, allocation-friendly protobuf wire reader.
 *
 * The Android TV Remote protocol only needs a small, fixed set of messages
 * ([PairingCodec], [RemoteMessageCodec]). Hand-writing the codec keeps the APK
 * small (no protobuf runtime or code generation), keeps every field number
 * visible next to its documentation, and makes the wire format directly
 * unit-testable on the JVM.
 */
object ProtoWire {

    // ---------------------------------------------------------------------
    // Reading
    // ---------------------------------------------------------------------

    /** Decodes all fields of [data] into a list. Unknown fields are preserved. */
    fun parse(data: ByteArray): List<ProtoField> {
        val fields = ArrayList<ProtoField>(8)
        var pos = 0
        while (pos < data.size) {
            val tag = readVarint(data, pos)
            pos = tag.second.toInt()
            val number = (tag.first ushr 3).toInt()
            val wireType = (tag.first and 0x7L).toInt()
            if (number <= 0) throw ProtoException("Invalid field number $number")
            when (wireType) {
                WireType.VARINT -> {
                    val v = readVarint(data, pos)
                    pos = v.second.toInt()
                    fields += ProtoField(number, wireType, varintValue = v.first)
                }
                WireType.LENGTH_DELIMITED -> {
                    val len = readVarint(data, pos)
                    pos = len.second.toInt()
                    val length = len.first
                    if (length < 0 || length > (data.size - pos).toLong()) {
                        throw ProtoException("Length-delimited field $number exceeds buffer")
                    }
                    val n = length.toInt()
                    fields += ProtoField(number, wireType, bytes = data.copyOfRange(pos, pos + n))
                    pos += n
                }
                WireType.FIXED64 -> {
                    if (data.size - pos < 8) throw ProtoException("Truncated fixed64 field $number")
                    fields += ProtoField(number, wireType, bytes = data.copyOfRange(pos, pos + 8))
                    pos += 8
                }
                WireType.FIXED32 -> {
                    if (data.size - pos < 4) throw ProtoException("Truncated fixed32 field $number")
                    fields += ProtoField(number, wireType, bytes = data.copyOfRange(pos, pos + 4))
                    pos += 4
                }
                else -> throw ProtoException("Unsupported wire type $wireType for field $number")
            }
        }
        return fields
    }

    /** Reads an unsigned LEB128 varint (up to 10 bytes, 64 bits). */
    fun readVarint(data: ByteArray, start: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var pos = start
        while (true) {
            if (pos >= data.size) throw ProtoException("Truncated varint")
            val b = data[pos].toInt() and 0xFF
            pos++
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result to pos
            shift += 7
            if (shift >= 64) throw ProtoException("Varint is too long")
        }
    }

    // ---------------------------------------------------------------------
    // Writing
    // ---------------------------------------------------------------------

    /** Serialises a protobuf message using the DSL in [ProtoWriter]. */
    fun build(block: ProtoWriter.() -> Unit): ByteArray = ProtoWriter().apply(block).toByteArray()

    /** Encodes a raw, length-prefixed frame (varint length followed by payload). */
    fun frame(payload: ByteArray): ByteArray {
        val length = encodeVarint(payload.size.toLong())
        return ByteArray(length.size + payload.size).also {
            System.arraycopy(length, 0, it, 0, length.size)
            System.arraycopy(payload, 0, it, length.size, payload.size)
        }
    }

    fun encodeVarint(value: Long): ByteArray {
        val out = ByteArrayOutputStream(10)
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) {
                out.write(v.toInt())
                break
            }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        return out.toByteArray()
    }
}

/**
 * Protobuf writer DSL.
 *
 * Scalars are always written, matching protobuf semantics expected by the TV
 * (the reference protocol uses proto2 for pairing where fields are required,
 * and proto3 messages where explicit empty submessages carry meaning, e.g.
 * `configuration_ack` and `remote_set_active`).
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream(64)

    fun varint(field: Int, value: Long): ProtoWriter {
        writeTag(field, WireType.VARINT)
        writeRawVarint(value)
        return this
    }

    fun varint(field: Int, value: Int): ProtoWriter = varint(field, value.toLong())

    fun bool(field: Int, value: Boolean): ProtoWriter = varint(field, if (value) 1L else 0L)

    fun string(field: Int, value: String): ProtoWriter {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeTag(field, WireType.LENGTH_DELIMITED)
        writeRawVarint(bytes.size.toLong())
        out.write(bytes)
        return this
    }

    fun bytes(field: Int, value: ByteArray): ProtoWriter {
        writeTag(field, WireType.LENGTH_DELIMITED)
        writeRawVarint(value.size.toLong())
        out.write(value)
        return this
    }

    /** Writes a nested message; [block] writes the message body. */
    fun message(field: Int, block: ProtoWriter.() -> Unit): ProtoWriter {
        val nested = ProtoWriter().apply(block).toByteArray()
        return bytes(field, nested)
    }

    /** Writes a zero-length nested message (e.g. `ConfigurationAck`). */
    fun emptyMessage(field: Int): ProtoWriter {
        writeTag(field, WireType.LENGTH_DELIMITED)
        writeRawVarint(0)
        return this
    }

    private fun writeTag(field: Int, wireType: Int) {
        writeRawVarint(((field shl 3) or wireType).toLong())
    }

    private fun writeRawVarint(value: Long) {
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}

// -------------------------------------------------------------------------
// Field lookup helpers shared by the pairing and remote codecs.
// -------------------------------------------------------------------------

internal fun List<ProtoField>.firstVarint(number: Int): Long? =
    firstOrNull { it.number == number && it.wireType == WireType.VARINT }?.varintValue

internal fun List<ProtoField>.firstInt(number: Int, default: Int = 0): Int =
    firstVarint(number)?.toInt() ?: default

internal fun List<ProtoField>.firstBool(number: Int, default: Boolean = false): Boolean =
    firstVarint(number)?.let { it != 0L } ?: default

internal fun List<ProtoField>.firstBytes(number: Int): ByteArray? =
    firstOrNull { it.number == number && it.wireType == WireType.LENGTH_DELIMITED }?.bytes

internal fun List<ProtoField>.firstString(number: Int, default: String = ""): String =
    firstBytes(number)?.toString(Charsets.UTF_8) ?: default

internal fun List<ProtoField>.firstMessage(number: Int): List<ProtoField>? =
    firstBytes(number)?.let { ProtoWire.parse(it) }

internal fun List<ProtoField>.allMessages(number: Int): List<List<ProtoField>> =
    filter { it.number == number && it.wireType == WireType.LENGTH_DELIMITED }
        .map { ProtoWire.parse(requireNotNull(it.bytes)) }

internal fun List<ProtoField>.has(number: Int): Boolean = any { it.number == number }
