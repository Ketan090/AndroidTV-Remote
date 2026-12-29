package com.smarttvremote.app.network

import com.smarttvremote.app.security.ClientIdentity
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.PrivateKey
import java.util.Base64
import java.util.Locale
import java.util.concurrent.CancellationException
import javax.crypto.Cipher

/**
 * Signs the 20-byte ADB authentication challenge exactly the way `adbd`
 * verifies it.
 *
 * The TV sends a random 20-byte `AUTH_TOKEN` and expects a PKCS#1 v1.5
 * signature whose SHA-1 `DigestInfo` carries that token as the digest value.
 * In other words the token is treated as an already-computed hash; it must
 * NOT be hashed a second time. Using `Signature("SHA1withRSA")` over the token
 * produces `DigestInfo(SHA1(SHA1(token)))`, which `adbd` rejects on every
 * reconnect. The TV would then fall back to asking for the public key and
 * show its "Allow USB debugging?" dialog again and again even though the key
 * is already authorised.
 */
object AdbAuthSigner {

    private val SHA1_ALGORITHM_ID = byteArrayOf(
        0x30, 0x09, // SEQUENCE
        0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, // OID 1.3.14.3.2.26 (SHA-1)
        0x05, 0x00, // NULL
    )

    /** Returns the PKCS#1 v1.5 signature over the ADB auth token. */
    fun sign(privateKey: PrivateKey, token: ByteArray): ByteArray {
        require(token.isNotEmpty() && token.size < 128) {
            "Unexpected ADB auth token size (${token.size} bytes)"
        }
        val digestInfo = digestInfo(token)
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, privateKey)
        return cipher.doFinal(digestInfo)
    }

    /** SHA-1 `DigestInfo` with [token] placed in the digest OCTET STRING. */
    internal fun digestInfo(token: ByteArray): ByteArray {
        val octetString = byteArrayOf(0x04, token.size.toByte()) + token
        val body = SHA1_ALGORITHM_ID + octetString
        return byteArrayOf(0x30, body.size.toByte()) + body
    }
}

/** Diagnostic logging for the debugging bridge. Visible with `adb logcat -s SmartTvRemoteAdb`. */
object AdbLog {
    private const val TAG = "SmartTvRemoteAdb"

    fun d(message: String) {
        runCatching { android.util.Log.d(TAG, message) }
        println("D/$TAG: $message")
    }
}

/** Why an ADB (TV debugging bridge) operation failed. */
enum class AdbFailure {
    /** The TV's debugging port did not answer. */
    UNREACHABLE,

    /** The TV never approved this phone's debugging key in time. */
    TIMEOUT,

    /** The key was rejected or could not be signed. */
    AUTH_FAILED,

    /** The TV sent something the ADB framing does not allow. */
    PROTOCOL,

    /** The shell command did not finish or the TV closed the stream. */
    SHELL,
}

class AdbException(
    val failure: AdbFailure,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Encodes the RSA public key in the custom format Android's `adbd` expects for
 * `A_AUTH` / `AUTH_RSAPUBLICKEY`.
 *
 * The binary struct is 524 bytes: word count, Montgomery n0inv, the modulus
 * and R^2 mod N as little-endian 32-bit word arrays, and the public exponent.
 * The payload sent on the wire is base64 of that struct followed by
 * `" <comment>\0"`.
 */
object AdbPublicKey {

    private const val MODULUS_WORDS = 64
    private const val MODULUS_BYTES = MODULUS_WORDS * 4
    private const val STRUCT_BYTES = 4 + 4 + MODULUS_BYTES + MODULUS_BYTES + 4

    private val TWO_POW_32: BigInteger = BigInteger.ONE.shiftLeft(32)
    private val MASK_32: BigInteger = TWO_POW_32.subtract(BigInteger.ONE)

    /** Returns the NUL-terminated `AUTH_RSAPUBLICKEY` payload. */
    fun encodePayload(
        modulus: BigInteger,
        exponent: BigInteger,
        comment: String = "smarttvremote@android",
    ): ByteArray {
        val cleanComment = comment
            .replace(Regex("[\\s\\u0000]+"), "_")
            .ifBlank { "smarttvremote@android" }
        val base64 = Base64.getEncoder().encodeToString(encodeStruct(modulus, exponent))
        return (base64 + " " + cleanComment + "\u0000").toByteArray(Charsets.US_ASCII)
    }

    /**
     * Fingerprint shown by the TV in `dumpsys adb` as `last_key_received`:
     * uppercase colon-separated MD5 of the 524-byte ADB key struct.
     */
    fun fingerprint(modulus: BigInteger, exponent: BigInteger): String {
        val digest = MessageDigest.getInstance("MD5").digest(encodeStruct(modulus, exponent))
        return digest.joinToString(":") { String.format(Locale.US, "%02X", it) }
    }

    internal fun encodeStruct(modulus: BigInteger, exponent: BigInteger): ByteArray {
        require(modulus.signum() > 0 && modulus.bitLength() in 1025..2048) {
            "ADB needs a 1025-2048 bit RSA key (got ${modulus.bitLength()} bits)"
        }
        require(exponent.signum() > 0) { "Invalid RSA exponent" }

        val n0 = modulus.and(MASK_32)
        val n0inv = TWO_POW_32.subtract(n0.modInverse(TWO_POW_32)).and(MASK_32)
        // Montgomery R = 2^(32 * MODULUS_WORDS); adbd expects R^2 mod N.
        val rr = BigInteger.ONE.shiftLeft(32 * MODULUS_WORDS * 2).mod(modulus)

        val struct = ByteArray(STRUCT_BYTES)
        putIntLe(struct, 0, MODULUS_WORDS.toLong())
        putIntLe(struct, 4, n0inv.toLong())
        putWordsLe(struct, 8, modulus)
        putWordsLe(struct, 8 + MODULUS_BYTES, rr)
        putIntLe(struct, 8 + MODULUS_BYTES * 2, exponent.toLong())
        return struct
    }

    private fun putWordsLe(target: ByteArray, offset: Int, value: BigInteger) {
        var cursor = offset
        var remaining = value
        for (word in 0 until MODULUS_WORDS) {
            putIntLe(target, cursor, remaining.and(MASK_32).toLong())
            remaining = remaining.shiftRight(32)
            cursor += 4
        }
    }

    private fun putIntLe(target: ByteArray, offset: Int, value: Long) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}

/**
 * Minimal ADB host client used for the TV's debugging bridge: reading and
 * starting apps, uninstalling, pushing an APK to install, opening settings
 * panels and reading the media session. The connection itself is owned by
 * [AdbConnectionManager] and authenticated with the persistent key from
 * [com.smarttvremote.app.security.AdbIdentityStore], so the TV only asks for
 * approval once.
 *
 * Not thread-safe: one connection is driven by one coroutine on an IO thread.
 * All reads poll with a short socket timeout so cancellation and deadlines are
 * honoured even while the TV is waiting for the user to approve the key.
 */
class AdbClient(
    private val host: String,
    private val identity: ClientIdentity,
    private val port: Int = DEFAULT_PORT,
    private val keyComment: String = "smarttvremote@android",
    private val isActive: () -> Boolean = { true },
) : Closeable {

    private var socket: Socket? = null
    private var input: InputStream? = null
    private var nextLocalId = 1

    /** True while the socket is still usable for another shell stream. */
    val isOpen: Boolean
        get() = socket?.let { it.isConnected && !it.isClosed } == true

    /**
     * Opens the ADB connection and completes the CNXN/AUTH handshake.
     *
     * [onAuthPrompt] is invoked once the public key has been sent and the TV is
     * expected to be showing its "Allow USB debugging?" dialog.
     */
    fun connect(
        timeoutMs: Long = AUTH_TIMEOUT_MS,
        onAuthPrompt: () -> Unit = {},
    ) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        val sock = Socket()
        AdbLog.d("connect $host:$port as $keyComment")
        try {
            sock.tcpNoDelay = true
            sock.soTimeout = READ_POLL_MS
            sock.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            socket = sock
            input = sock.getInputStream()

            send(A_CNXN, A_VERSION, MAX_DATA, "host::features=cmd\u0000".toByteArray(Charsets.US_ASCII))

            var signed = false
            var publicKeySent = false
            val payload = AdbPublicKey.encodePayload(
                modulus = identity.publicNumbers.modulus,
                exponent = identity.publicNumbers.exponent,
                comment = keyComment,
            )
            val fingerprint = AdbPublicKey.fingerprint(
                identity.publicNumbers.modulus,
                identity.publicNumbers.exponent,
            )

            while (true) {
                val packet = readPacket(deadline, idleAllowed = true) ?: continue
                when (packet.command) {
                    A_CNXN -> {
                        AdbLog.d("CNXN accepted by $host:$port (authPrompt=$publicKeySent)")
                        return
                    }
                    A_AUTH -> when (packet.arg0) {
                        AUTH_TOKEN -> {
                            if (!signed) {
                                AdbLog.d("AUTH token received; sending signature")
                                send(A_AUTH, AUTH_SIGNATURE, 0, sign(packet.data))
                                signed = true
                            } else if (!publicKeySent) {
                                AdbLog.d("Key not yet authorized; sending public key $fingerprint and waiting for TV approval")
                                send(A_AUTH, AUTH_RSAPUBLICKEY, 0, payload)
                                publicKeySent = true
                                onAuthPrompt()
                            } else {
                                // adbd only sends another token after the public
                                // key when the prompt was declined (or the key
                                // was rejected). Re-sending the key would make
                                // the TV ask again and again, so stop here and
                                // let the user trigger a fresh attempt.
                                AdbLog.d("TV declined or did not accept key $fingerprint")
                                throw AdbException(
                                    AdbFailure.AUTH_FAILED,
                                    "The TV didn't allow debugging. Try again and choose Allow on the TV.",
                                )
                            }
                        }
                        else -> Unit
                    }
                    A_CLSE -> throw AdbException(
                        AdbFailure.PROTOCOL,
                        "The TV closed the debugging connection during the handshake.",
                    )
                    else -> Unit
                }
            }
        } catch (e: AdbException) {
            AdbLog.d("connect failed: ${e.failure} ${e.message}")
            close()
            throw e
        } catch (e: CancellationException) {
            AdbLog.d("connect cancelled")
            close()
            throw e
        } catch (e: SocketTimeoutException) {
            AdbLog.d("connect timed out waiting for TV approval")
            close()
            throw AdbException(
                AdbFailure.TIMEOUT,
                "Timed out waiting for the TV to approve debugging. On the TV, tick \"Always allow from this computer\" and choose Allow.",
                e,
            )
        } catch (e: SocketException) {
            AdbLog.d("connect socket error: ${e.message}")
            close()
            throw AdbException(AdbFailure.UNREACHABLE, unreachableMessage(), e)
        } catch (e: java.io.IOException) {
            AdbLog.d("connect I/O error: ${e.message}")
            close()
            throw AdbException(
                if (socket?.isConnected == true) AdbFailure.PROTOCOL else AdbFailure.UNREACHABLE,
                unreachableMessage(),
                e,
            )
        } catch (e: Exception) {
            AdbLog.d("connect failed: ${e.message}")
            close()
            throw AdbException(AdbFailure.AUTH_FAILED, "Couldn't sign the debugging key: ${e.message ?: "unknown error"}", e)
        }
    }

    /** Runs a shell command through a `shell:` stream and returns its output. */
    fun shell(command: String, timeoutMs: Long = SHELL_TIMEOUT_MS): String =
        shellBytes(command, timeoutMs, MAX_OUTPUT_BYTES).toString(Charsets.UTF_8)

    /**
     * Runs a shell command and returns its raw stdout bytes (for binary output
     * such as `screencap -p`), capped at [maxBytes].
     */
    fun shellBytes(
        command: String,
        timeoutMs: Long = SHELL_TIMEOUT_MS,
        maxBytes: Int = MAX_BINARY_OUTPUT_BYTES,
        useExec: Boolean = false,
    ): ByteArray {
        require('\u0000' !in command) { "Shell command contains NUL" }
        val sock = socket
        val stream = input
        if (sock == null || stream == null || sock.isClosed) {
            throw AdbException(AdbFailure.PROTOCOL, "The debugging connection is not open.")
        }
        val localId = nextLocalId++
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        // `exec:` runs the command on a raw pipe (no PTY), so binary stdout
        // such as `screencap` pixels is not mangled by line-ending translation.
        val service = if (useExec) "exec" else "shell"
        send(A_OPEN, localId, 0, "$service:$command\u0000".toByteArray(Charsets.UTF_8))

        val output = ByteArrayOutputStream()
        try {
            while (true) {
                val packet = readPacket(deadline, idleAllowed = true)
                if (packet == null) {
                    if (System.nanoTime() > deadline) {
                        throw AdbException(AdbFailure.SHELL, "The TV didn't answer the app request in time.")
                    }
                    continue
                }
                when (packet.command) {
                    A_OKAY -> Unit

                    A_WRTE -> if (packet.arg1 == localId) {
                        if (output.size() + packet.data.size <= maxBytes) {
                            output.write(packet.data)
                        }
                        send(A_OKAY, localId, packet.arg0, EMPTY)
                    }

                    A_CLSE -> if (packet.arg1 == localId) {
                        send(A_CLSE, localId, packet.arg0, EMPTY)
                        break
                    }

                    else -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AdbException) {
            throw e
        } catch (e: EOFException) {
            throw AdbException(AdbFailure.SHELL, "The TV closed the debugging connection.", e)
        } catch (e: SocketTimeoutException) {
            throw AdbException(AdbFailure.TIMEOUT, "The TV didn't answer the app request in time.", e)
        } catch (e: java.io.IOException) {
            throw AdbException(AdbFailure.SHELL, "The debugging connection failed: ${e.message ?: "I/O error"}", e)
        }
        return output.toByteArray()
    }

    /**
     * Opens a raw `exec:` shell stream and delivers its stdout chunks to
     * [onChunk] as they arrive. Used for long-running binary streams such as
     * `screenrecord --output-format=h264 -`.
     *
     * Returns true when the command exited on its own, false when it was
     * stopped early by [shouldContinue] or stalled past [idleTimeoutMs].
     * Throws [AdbException] when the connection itself fails.
     */
    fun streamExec(
        command: String,
        idleTimeoutMs: Long = 4_000L,
        maxDurationMs: Long = 10 * 60_000L,
        shouldContinue: () -> Boolean = { true },
        onChunk: (ByteArray) -> Unit,
    ): Boolean {
        require('\u0000' !in command) { "Shell command contains NUL" }
        val sock = socket
        val stream = input
        if (sock == null || stream == null || sock.isClosed) {
            throw AdbException(AdbFailure.PROTOCOL, "The debugging connection is not open.")
        }
        val localId = nextLocalId++
        val start = System.nanoTime()
        val hardDeadline = start + maxDurationMs * 1_000_000L
        var lastData = start
        var remoteId = -1

        fun closeRemote() {
            if (remoteId >= 0) runCatching { send(A_CLSE, localId, remoteId, EMPTY) }
        }

        try {
            send(A_OPEN, localId, 0, "exec:$command\u0000".toByteArray(Charsets.UTF_8))
            while (true) {
                if (!shouldContinue()) {
                    closeRemote()
                    return false
                }
                val now = System.nanoTime()
                if (now > hardDeadline) {
                    closeRemote()
                    return false
                }
                // Only the hard deadline is passed to readPacket so an idle
                // stream returns cleanly at a packet boundary instead of
                // leaving a half-read header behind on the shared socket.
                val packet = readPacket(hardDeadline, idleAllowed = true)
                if (packet == null) {
                    val idleDeadline = lastData + idleTimeoutMs * 1_000_000L
                    if (System.nanoTime() > idleDeadline) {
                        closeRemote()
                        return false
                    }
                    continue
                }
                when (packet.command) {
                    A_OKAY -> if (packet.arg1 == localId && remoteId < 0) remoteId = packet.arg0
                    A_WRTE -> if (packet.arg1 == localId) {
                        lastData = System.nanoTime()
                        if (packet.data.isNotEmpty()) onChunk(packet.data)
                        send(A_OKAY, localId, packet.arg0, EMPTY)
                    }
                    A_CLSE -> if (packet.arg1 == localId) {
                        send(A_CLSE, localId, packet.arg0, EMPTY)
                        return true
                    }
                }
            }
        } catch (e: CancellationException) {
            closeRemote()
            throw e
        } catch (e: AdbException) {
            closeRemote()
            throw e
        } catch (e: EOFException) {
            throw AdbException(AdbFailure.SHELL, "The TV closed the debugging connection.", e)
        } catch (e: SocketTimeoutException) {
            // Hard duration cap reached while a packet was mid-read: treat as
            // a normal stop so the caller can restart the stream cleanly.
            closeRemote()
            return false
        } catch (e: java.io.IOException) {
            throw AdbException(AdbFailure.SHELL, "The TV stream failed: ${e.message ?: "I/O error"}", e)
        }
    }

    /**
     * Pushes [length] bytes from [source] to [remotePath] on the TV using the
     * ADB sync protocol (`sync:` service, SEND / DATA / DONE). Used to copy an
     * APK to `/data/local/tmp` before `pm install`.
     *
     * The device must accept the sync v1 SEND request format
     * (`path,decimal-mode\0`), which every Android 5+ `adbd` supports.
     */
    fun push(
        source: InputStream,
        length: Long,
        remotePath: String,
        timeoutMs: Long = PUSH_TIMEOUT_MS,
        onProgress: (Float) -> Unit = {},
    ) {
        require(length >= 0) { "Negative file length" }
        require(remotePath.startsWith("/")) { "Remote path must be absolute" }
        require(remotePath.length <= 900) { "Remote path is too long" }
        require('\u0000' !in remotePath) { "Remote path contains NUL" }
        val sock = socket
        val stream = input
        if (sock == null || stream == null || sock.isClosed) {
            throw AdbException(AdbFailure.PROTOCOL, "The debugging connection is not open.")
        }

        val localId = nextLocalId++
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        val replies = ArrayDeque<ByteArray>()
        var remoteId = -1

        fun closeStream() {
            if (remoteId >= 0) runCatching { send(A_CLSE, localId, remoteId, EMPTY) }
        }

        try {
            send(A_OPEN, localId, 0, "sync:\u0000".toByteArray(Charsets.US_ASCII))

            fun handleIncoming(packet: Packet) {
                when (packet.command) {
                    A_WRTE -> if (packet.arg1 == localId) {
                        replies.addLast(packet.data)
                        send(A_OKAY, localId, packet.arg0, EMPTY)
                    }
                    else -> Unit
                }
            }

            while (remoteId < 0) {
                val packet = readPacket(deadline, idleAllowed = true) ?: continue
                when (packet.command) {
                    A_OKAY -> if (packet.arg1 == localId) remoteId = packet.arg0
                    A_WRTE -> handleIncoming(packet)
                    A_CLSE -> if (packet.arg1 == localId) {
                        throw AdbException(AdbFailure.SHELL, "The TV closed the file transfer.")
                    }
                    else -> Unit
                }
            }

            fun awaitAck() {
                while (true) {
                    val packet = readPacket(deadline, idleAllowed = true) ?: continue
                    when (packet.command) {
                        A_OKAY -> if (packet.arg1 == localId) return
                        A_WRTE -> handleIncoming(packet)
                        A_CLSE -> if (packet.arg1 == localId) {
                            throw AdbException(AdbFailure.SHELL, "The TV closed the file transfer.")
                        }
                        else -> Unit
                    }
                }
            }

            fun sendSync(payload: ByteArray) {
                send(A_WRTE, localId, remoteId, payload)
                awaitAck()
            }

            fun readSyncReply(): ByteArray {
                while (replies.isEmpty()) {
                    val packet = readPacket(deadline, idleAllowed = true) ?: continue
                    when (packet.command) {
                        A_WRTE -> handleIncoming(packet)
                        A_OKAY -> Unit
                        A_CLSE -> if (packet.arg1 == localId) {
                            throw AdbException(AdbFailure.SHELL, "The TV closed the file transfer.")
                        }
                        else -> Unit
                    }
                }
                return replies.removeFirst()
            }

            val pathBytes = (remotePath + ",33188\u0000").toByteArray(Charsets.UTF_8)
            val sendRequest = ByteArray(8 + pathBytes.size)
            "SEND".toByteArray(Charsets.US_ASCII).copyInto(sendRequest, 0)
            putIntLe(sendRequest, 4, pathBytes.size)
            pathBytes.copyInto(sendRequest, 8)
            sendSync(sendRequest)

            val buffer = ByteArray(SYNC_DATA_MAX)
            var remaining = length
            var sent = 0L
            while (remaining > 0) {
                val want = minOf(remaining, buffer.size.toLong()).toInt()
                var read = 0
                while (read < want) {
                    if (!isActive()) throw CancellationException("ADB operation cancelled")
                    val count = source.read(buffer, read, want - read)
                    if (count < 0) {
                        throw AdbException(AdbFailure.SHELL, "The APK file ended before it could be sent.")
                    }
                    read += count
                }
                val packet = ByteArray(8 + read)
                "DATA".toByteArray(Charsets.US_ASCII).copyInto(packet, 0)
                putIntLe(packet, 4, read)
                buffer.copyInto(packet, 8, 0, read)
                sendSync(packet)
                remaining -= read
                sent += read
                onProgress((sent.toFloat() / length.toFloat()).coerceIn(0f, 1f))
            }

            val done = ByteArray(8)
            "DONE".toByteArray(Charsets.US_ASCII).copyInto(done, 0)
            putIntLe(done, 4, (System.currentTimeMillis() / 1000L).toInt())
            sendSync(done)

            val reply = readSyncReply()
            if (reply.size < 8) {
                throw AdbException(AdbFailure.SHELL, "The TV sent an invalid file-transfer reply.")
            }
            val replyId = String(reply, 0, 4, Charsets.US_ASCII)
            when (replyId) {
                "OKAY" -> Unit
                "FAIL" -> {
                    val messageLength = getIntLe(reply, 4)
                    val message = if (messageLength > 0 && 8 + messageLength <= reply.size) {
                        String(reply, 8, messageLength, Charsets.UTF_8)
                    } else {
                        "unknown error"
                    }
                    throw AdbException(AdbFailure.SHELL, "The TV couldn't receive the APK: $message")
                }
                else -> throw AdbException(
                    AdbFailure.SHELL,
                    "The TV sent an unexpected file-transfer reply ($replyId).",
                )
            }
            closeStream()
        } catch (e: CancellationException) {
            closeStream()
            throw e
        } catch (e: AdbException) {
            closeStream()
            throw e
        } catch (e: EOFException) {
            throw AdbException(AdbFailure.SHELL, "The TV closed the debugging connection.", e)
        } catch (e: SocketTimeoutException) {
            closeStream()
            throw AdbException(AdbFailure.TIMEOUT, "The APK transfer timed out.", e)
        } catch (e: java.io.IOException) {
            closeStream()
            throw AdbException(
                AdbFailure.SHELL,
                "The APK transfer failed: ${e.message ?: "I/O error"}",
                e,
            )
        }
    }

    /**
     * Pulls [remotePath] from the TV to [sink] using the ADB sync protocol
     * (`sync:` service, RECV / DATA / DONE). Used to bring recorded videos,
     * downloaded TV files and APKs (for app icons) onto the phone.
     *
     * [totalBytes], when known, lets [onProgress] report real transfer progress.
     */
    fun pull(
        remotePath: String,
        sink: OutputStream,
        totalBytes: Long = -1L,
        timeoutMs: Long = PULL_TIMEOUT_MS,
        onProgress: (Float) -> Unit = {},
    ) {
        require(remotePath.startsWith("/")) { "Remote path must be absolute" }
        require(remotePath.length <= 900) { "Remote path is too long" }
        require('\u0000' !in remotePath) { "Remote path contains NUL" }
        val sock = socket
        val stream = input
        if (sock == null || stream == null || sock.isClosed) {
            throw AdbException(AdbFailure.PROTOCOL, "The debugging connection is not open.")
        }
        val localId = nextLocalId++
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        var remoteId = -1

        fun closeStream() {
            if (remoteId >= 0) runCatching { send(A_CLSE, localId, remoteId, EMPTY) }
        }

        val incoming = ArrayDeque<ByteArray>()
        var pending: ByteArray = EMPTY
        var pendingOffset = 0

        fun handleIncoming(packet: Packet) {
            if (packet.command == A_WRTE && packet.arg1 == localId) {
                incoming.addLast(packet.data)
                send(A_OKAY, localId, packet.arg0, EMPTY)
            }
        }

        fun awaitAck() {
            while (true) {
                val packet = readPacket(deadline, idleAllowed = true) ?: continue
                when (packet.command) {
                    A_OKAY -> if (packet.arg1 == localId) return
                    A_WRTE -> handleIncoming(packet)
                    A_CLSE -> if (packet.arg1 == localId) {
                        throw AdbException(AdbFailure.SHELL, "The TV closed the file transfer.")
                    }
                    else -> Unit
                }
            }
        }

        fun readExact(count: Int): ByteArray {
            val out = ByteArray(count)
            var filled = 0
            while (filled < count) {
                if (pendingOffset >= pending.size) {
                    while (incoming.isEmpty()) {
                        if (!isActive()) throw CancellationException("ADB operation cancelled")
                        val packet = readPacket(deadline, idleAllowed = true) ?: continue
                        when (packet.command) {
                            A_WRTE -> handleIncoming(packet)
                            A_CLSE -> if (packet.arg1 == localId) {
                                throw AdbException(AdbFailure.SHELL, "The TV closed the file transfer.")
                            }
                            else -> Unit
                        }
                    }
                    pending = incoming.removeFirst()
                    pendingOffset = 0
                }
                val take = minOf(count - filled, pending.size - pendingOffset)
                if (take > 0) {
                    pending.copyInto(out, filled, pendingOffset, pendingOffset + take)
                    pendingOffset += take
                    filled += take
                }
            }
            return out
        }

        try {
            send(A_OPEN, localId, 0, "sync:\u0000".toByteArray(Charsets.US_ASCII))
            while (remoteId < 0) {
                val packet = readPacket(deadline, idleAllowed = true) ?: continue
                when (packet.command) {
                    A_OKAY -> if (packet.arg1 == localId) remoteId = packet.arg0
                    A_WRTE -> handleIncoming(packet)
                    A_CLSE -> if (packet.arg1 == localId) {
                        throw AdbException(AdbFailure.SHELL, "The TV closed the file transfer.")
                    }
                    else -> Unit
                }
            }

            val pathBytes = (remotePath + "\u0000").toByteArray(Charsets.UTF_8)
            val request = ByteArray(8 + pathBytes.size)
            "RECV".toByteArray(Charsets.US_ASCII).copyInto(request, 0)
            putIntLe(request, 4, pathBytes.size)
            pathBytes.copyInto(request, 8)
            send(A_WRTE, localId, remoteId, request)
            awaitAck()

            var copied = 0L
            while (true) {
                val header = readExact(8)
                val id = String(header, 0, 4, Charsets.US_ASCII)
                val length = getIntLe(header, 4)
                when (id) {
                    "DATA" -> {
                        if (length < 0 || length > SYNC_DATA_MAX) {
                            throw AdbException(AdbFailure.SHELL, "The TV sent an invalid file chunk.")
                        }
                        var remaining = length
                        while (remaining > 0) {
                            val part = readExact(minOf(remaining, 32 * 1024))
                            sink.write(part)
                            remaining -= part.size
                            copied += part.size
                            if (totalBytes > 0L) {
                                onProgress((copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    "DONE" -> break
                    "FAIL" -> {
                        val message = if (length in 1..4096) {
                            String(readExact(length), Charsets.UTF_8)
                        } else {
                            "unknown error"
                        }
                        throw AdbException(AdbFailure.SHELL, "The TV couldn't send the file: $message")
                    }
                    else -> throw AdbException(
                        AdbFailure.SHELL,
                        "The TV sent an unexpected file-transfer reply ($id).",
                    )
                }
            }
            sink.flush()
            closeStream()
        } catch (e: CancellationException) {
            closeStream()
            throw e
        } catch (e: AdbException) {
            closeStream()
            throw e
        } catch (e: EOFException) {
            throw AdbException(AdbFailure.SHELL, "The TV closed the debugging connection.", e)
        } catch (e: SocketTimeoutException) {
            closeStream()
            throw AdbException(AdbFailure.TIMEOUT, "The file transfer timed out.", e)
        } catch (e: java.io.IOException) {
            closeStream()
            throw AdbException(
                AdbFailure.SHELL,
                "The file transfer failed: ${e.message ?: "I/O error"}",
                e,
            )
        }
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
        input = null
    }

    // ------------------------------------------------------------------
    // Wire framing
    // ------------------------------------------------------------------

    private data class Packet(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private fun send(command: Int, arg0: Int, arg1: Int, data: ByteArray) {
        val sock = socket ?: throw AdbException(AdbFailure.PROTOCOL, "The debugging connection is not open.")
        val header = ByteArray(24)
        putIntLe(header, 0, command)
        putIntLe(header, 4, arg0)
        putIntLe(header, 8, arg1)
        putIntLe(header, 12, data.size)
        putIntLe(header, 16, checksum(data))
        putIntLe(header, 20, command.inv())
        val out = sock.getOutputStream()
        out.write(header)
        if (data.isNotEmpty()) out.write(data)
        out.flush()
    }

    /**
     * Reads one packet, or returns null when no byte arrived before the socket
     * poll timeout. Once the header starts arriving the rest of the packet is
     * awaited until [deadline].
     */
    private fun readPacket(deadline: Long, idleAllowed: Boolean): Packet? {
        val stream = input ?: throw AdbException(AdbFailure.PROTOCOL, "The debugging connection is not open.")
        val header = ByteArray(24)
        var got = 0
        while (got < 24) {
            if (!isActive()) throw CancellationException("ADB operation cancelled")
            val now = System.nanoTime()
            if (now > deadline) throw SocketTimeoutException("ADB packet deadline reached")
            try {
                val read = stream.read(header, got, 24 - got)
                if (read < 0) throw EOFException("TV closed the debugging connection")
                got += read
            } catch (e: SocketTimeoutException) {
                if (got == 0 && idleAllowed) return null
                // A header started arriving; keep waiting for the remainder.
            }
        }
        val command = getIntLe(header, 0)
        val arg0 = getIntLe(header, 4)
        val arg1 = getIntLe(header, 8)
        val length = getIntLe(header, 12)
        val checksum = getIntLe(header, 16)
        val magic = getIntLe(header, 20)
        if (magic != command.inv()) {
            throw AdbException(AdbFailure.PROTOCOL, "Corrupt ADB packet header from the TV.")
        }
        if (length < 0 || length > MAX_PACKET_BYTES) {
            throw AdbException(AdbFailure.PROTOCOL, "Oversized ADB packet from the TV ($length bytes).")
        }
        val data = ByteArray(length)
        var readTotal = 0
        while (readTotal < length) {
            if (!isActive()) throw CancellationException("ADB operation cancelled")
            if (System.nanoTime() > deadline) throw SocketTimeoutException("ADB payload deadline reached")
            try {
                val read = stream.read(data, readTotal, length - readTotal)
                if (read < 0) throw EOFException("TV closed the debugging connection")
                readTotal += read
            } catch (e: SocketTimeoutException) {
                // Keep waiting until the deadline.
            }
        }
        // Since protocol version 0x01000001 adbd leaves the checksum field at
        // zero; only legacy peers fill it in, so validate it only when present.
        if (checksum != 0 && checksum(data) != checksum) {
            throw AdbException(AdbFailure.PROTOCOL, "Corrupt ADB packet payload from the TV.")
        }
        return Packet(command, arg0, arg1, data)
    }

    private fun sign(token: ByteArray): ByteArray {
        return try {
            AdbAuthSigner.sign(identity.privateKey, token)
        } catch (e: Exception) {
            throw AdbException(AdbFailure.AUTH_FAILED, "Couldn't sign the TV's debugging challenge.", e)
        }
    }

    private fun unreachableMessage(): String =
        "Couldn't reach the TV's debugging port ($host:$port). On the TV, enable Developer options → USB/Network debugging, and keep the phone on the same Wi-Fi."

    private fun checksum(data: ByteArray): Int {
        var sum = 0
        for (byte in data) sum += byte.toInt() and 0xFF
        return sum
    }

    private fun putIntLe(target: ByteArray, offset: Int, value: Int) {
        target[offset] = (value and 0xFF).toByte()
        target[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        target[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        target[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun getIntLe(source: ByteArray, offset: Int): Int =
        (source[offset].toInt() and 0xFF) or
            ((source[offset + 1].toInt() and 0xFF) shl 8) or
            ((source[offset + 2].toInt() and 0xFF) shl 16) or
            ((source[offset + 3].toInt() and 0xFF) shl 24)

    companion object {
        const val DEFAULT_PORT = 5555
        const val AUTH_TIMEOUT_MS = 90_000L
        const val SHELL_TIMEOUT_MS = 20_000L
        const val PUSH_TIMEOUT_MS = 180_000L
        const val PULL_TIMEOUT_MS = 300_000L
        private const val CONNECT_TIMEOUT_MS = 4_000
        private const val READ_POLL_MS = 250
        private const val MAX_PACKET_BYTES = 1024 * 1024
        private const val MAX_OUTPUT_BYTES = 2 * 1024 * 1024
        private const val MAX_BINARY_OUTPUT_BYTES = 16 * 1024 * 1024
        private const val MAX_DATA = 256 * 1024
        private const val SYNC_DATA_MAX = 64 * 1024

        private const val A_CNXN = 0x4e584e43
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257
        private const val A_AUTH = 0x48545541

        private const val A_VERSION = 0x01000001
        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3
        private val EMPTY = ByteArray(0)
    }
}
