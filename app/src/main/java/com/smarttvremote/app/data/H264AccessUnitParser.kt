package com.smarttvremote.app.data

import java.io.ByteArrayOutputStream

/**
 * Splits a raw H.264 Annex B byte stream (as produced by
 * `screenrecord --output-format=h264 -`) into access units that can be handed
 * to `MediaCodec`. Pure Kotlin so the boundary rules are unit tested.
 *
 * Access-unit boundaries follow ITU-T H.264 7.4.1.2.3: a new picture starts at
 * an AUD / SPS / PPS / SEI that follows a VCL NAL, or at a VCL NAL whose
 * `first_mb_in_slice` is 0 when the current access unit already has a VCL NAL.
 * For `first_mb_in_slice`, Exp-Golomb code 0 is a single leading `1` bit, so
 * the top bit of the byte after the NAL header is enough.
 */
class H264AccessUnitParser {

    private val current = ByteArrayOutputStream()
    private val nal = ByteArrayOutputStream()
    private var zeroCount = 0
    private var hasNal = false
    private var hasVcl = false

    /** Feeds raw bytes and returns any access units completed by them. */
    fun feed(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        val end = offset + length
        for (i in offset until end) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) {
                zeroCount++
                continue
            }
            if (b == 1 && zeroCount >= 2) {
                finishNal(out)
                zeroCount = 0
                continue
            }
            if (zeroCount > 0) {
                repeat(zeroCount) { nal.write(0) }
                zeroCount = 0
            }
            nal.write(b)
        }
        return out
    }

    /** Emits the final buffered access unit at end of stream. */
    fun flush(): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        if (nal.size() > 0) finishNal(out)
        zeroCount = 0
        emit(out)
        return out
    }

    private fun finishNal(out: MutableList<ByteArray>) {
        if (nal.size() == 0) return
        val bytes = nal.toByteArray()
        nal.reset()
        if (bytes.isEmpty()) return
        val header = bytes[0].toInt() and 0xFF
        val type = header and 0x1F
        val isVcl = type in 1..5
        val firstSliceOfPicture = bytes.size >= 2 && (bytes[1].toInt() and 0x80) != 0
        val control = type == 6 || type == 7 || type == 8 || type == 9
        if (hasNal && hasVcl && ((isVcl && firstSliceOfPicture) || control)) {
            emit(out)
        }
        // Store every NAL with a 4-byte start code so the access unit is a
        // valid Annex B buffer on its own.
        current.write(0)
        current.write(0)
        current.write(0)
        current.write(1)
        current.write(bytes)
        hasNal = true
        if (isVcl) hasVcl = true
    }

    private fun emit(out: MutableList<ByteArray>) {
        if (current.size() > 0) {
            out.add(current.toByteArray())
            current.reset()
        }
        hasNal = false
        hasVcl = false
    }

    companion object {
        /** Splits an Annex B buffer into individual NAL units (without start codes). */
        fun nalUnits(buffer: ByteArray): List<ByteArray> {
            val units = ArrayList<ByteArray>()
            var start = -1
            var i = 0
            val n = buffer.size
            fun addUnit(from: Int, to: Int) {
                if (from < 0) return
                var end = to
                // Drop trailing zero padding that belongs to the next start code.
                while (end > from && buffer[end - 1] == 0.toByte()) end--
                if (end > from) units.add(buffer.copyOfRange(from, end))
            }
            while (i < n) {
                if (i + 3 < n && buffer[i] == 0.toByte() && buffer[i + 1] == 0.toByte() &&
                    buffer[i + 2] == 0.toByte() && buffer[i + 3] == 1.toByte()
                ) {
                    addUnit(start, i)
                    start = i + 4
                    i += 4
                } else if (i + 2 < n && buffer[i] == 0.toByte() && buffer[i + 1] == 0.toByte() &&
                    buffer[i + 2] == 1.toByte()
                ) {
                    addUnit(start, i)
                    start = i + 3
                    i += 3
                } else {
                    i++
                }
            }
            if (start >= 0 && start < n) addUnit(start, n)
            return units
        }
    }
}
