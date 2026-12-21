package com.smarttvremote.app.network

import com.smarttvremote.app.protocol.ProtoWire
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.Socket
import java.security.cert.X509Certificate

/**
 * Reads the protocol's varint-length-prefixed frames from a plain InputStream.
 *
 * Split out from [FramedSocket] so the framing rules (including partial reads
 * and oversized frames) are unit-testable without a socket.
 */
internal class FrameReader(private val input: InputStream) {

    /** @return the next frame, or null on a clean end of stream. */
    @Throws(IOException::class)
    fun readFrame(): ByteArray? {
        val first = input.read()
        if (first < 0) return null
        var length = (first and 0x7F).toLong()
        var shift = 7
        var current = first
        while (current and 0x80 != 0) {
            val next = input.read()
            if (next < 0) throw EOFException("Connection ended inside a frame length")
            if (shift >= 64) throw IOException("Frame length uses too many bytes")
            length = length or ((next and 0x7F).toLong() shl shift)
            shift += 7
            current = next
        }
        if (length < 0 || length > MAX_FRAME_BYTES) {
            throw IOException("Invalid frame length $length")
        }
        val frame = ByteArray(length.toInt())
        var offset = 0
        while (offset < frame.size) {
            val read = input.read(frame, offset, frame.size - offset)
            if (read < 0) throw EOFException("Connection ended inside a message")
            offset += read
        }
        return frame
    }

    private companion object {
        const val MAX_FRAME_BYTES = 2L * 1024 * 1024
    }
}

/**
 * A TLS socket that speaks the Android TV Remote framing: a protobuf message
 * preceded by its varint byte length.
 *
 * Reads use the socket timeout so callers can poll for shutdown; writes are
 * serialised because callbacks and the command queue may both write.
 */
class FramedSocket(
    private val socket: Socket,
    private val input: BufferedInputStream,
    private val output: BufferedOutputStream,
    val peerCertificate: X509Certificate,
) : Closeable {

    private val reader = FrameReader(input)
    private val writeLock = Any()

    @Volatile
    private var closed = false

    val isClosed: Boolean get() = closed || socket.isClosed

    @Throws(IOException::class)
    fun readFrame(timeoutMillis: Int): ByteArray? {
        socket.soTimeout = timeoutMillis
        return reader.readFrame()
    }

    @Throws(IOException::class)
    fun send(payload: ByteArray) {
        if (isClosed) throw IOException("Connection is closed")
        val frame = ProtoWire.frame(payload)
        synchronized(writeLock) {
            output.write(frame)
            output.flush()
        }
    }

    override fun close() {
        closed = true
        runCatching { socket.close() }
    }
}
