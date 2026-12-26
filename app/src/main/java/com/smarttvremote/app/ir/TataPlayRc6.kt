package com.smarttvremote.app.ir

/**
 * Tata Play / Tata Sky HD set-top box IR protocol: Philips RC6, 38 kHz, with a
 * 25-bit on-air frame.
 *
 * Frame layout, MSB first in time:
 *  - start bit `1`
 *  - mode bits `110` (RC6 mode 6A)
 *  - double-width trailer bit, fixed at `0` on Tata Play remotes
 *  - 12 leading zero data bits, then the 8-bit command (MSB first)
 *
 * Manchester encoding: a `1` is mark-then-space, a `0` is space-then-mark,
 * one half-bit T = 444 us. A double-width `0` is 2T space + 2T mark. Adjacent
 * equal halves merge, which is what the raw captures of the real remote show.
 *
 * Verified against two independent public sources that agree on every command:
 *  - the LIRC config for the Tata Sky remote (`kst164/tata-sky-lircd`), and
 *  - raw Arduino captures of a Tata Sky HD remote (`MakGulati/tata-sky-remote`).
 * No cloud service, account or TV-side install is involved; the pattern is sent
 * directly through the phone's own IR LED.
 */
object TataPlayRc6 {
    const val CARRIER_HZ = 38_000
    const val FRAME_BITS = 25
    const val TRAILER_INDEX = 4

    /** One half-bit (T) of the RC6 waveform, in microseconds. */
    const val HALF_BIT_US = 444

    /** Idle space appended so the LED ends off and consecutive frames are separate. */
    const val TRAILING_SPACE_US = 20_000

    private const val LEADER_MARK_HALF_BITS = 6
    private const val LEADER_SPACE_HALF_BITS = 2
    private const val LEADING_ZERO_DATA_BITS = 12

    /**
     * The 25 on-air bits for [function]: start bit, mode bits, trailer and the
     * 20-bit data field whose low byte is [function]. Exposed for tests.
     */
    fun frameBits(function: Int): IntArray {
        val command = function and 0xFF
        val bits = IntArray(FRAME_BITS)
        // Start bit is always 1; mode bits 110 identify RC6 mode 6A.
        bits[0] = 1
        bits[1] = 1
        bits[2] = 1
        bits[3] = 0
        // Double-width trailer bit. Tata Play keeps it fixed at 0 (LIRC toggle mask 0).
        bits[TRAILER_INDEX] = 0
        var index = TRAILER_INDEX + 1
        repeat(LEADING_ZERO_DATA_BITS) { bits[index++] = 0 }
        for (shift in 7 downTo 0) {
            bits[index++] = (command ushr shift) and 1
        }
        return bits
    }

    /**
     * Raw on/off durations in microseconds, starting with the leader mark and
     * ending with an off duration, ready for
     * [android.hardware.ConsumerIrManager.transmit].
     */
    fun pattern(function: Int): IntArray {
        val bits = frameBits(function)
        val durations = ArrayList<Int>(42)
        val isOn = ArrayList<Boolean>(42)

        fun add(on: Boolean, halfBits: Int) {
            if (isOn.isNotEmpty() && isOn.last() == on) {
                durations[durations.lastIndex] += halfBits * HALF_BIT_US
            } else {
                isOn.add(on)
                durations.add(halfBits * HALF_BIT_US)
            }
        }

        add(true, LEADER_MARK_HALF_BITS)
        add(false, LEADER_SPACE_HALF_BITS)
        for (index in bits.indices) {
            val one = bits[index] == 1
            if (index == TRAILER_INDEX) {
                // Double-width bit: '1' is 2T mark + 2T space, '0' is 2T space + 2T mark.
                if (one) {
                    add(true, 2)
                    add(false, 2)
                } else {
                    add(false, 2)
                    add(true, 2)
                }
            } else if (one) {
                add(true, 1)
                add(false, 1)
            } else {
                add(false, 1)
                add(true, 1)
            }
        }
        // ConsumerIrManager patterns alternate on/off. End with an off period so
        // the emitter is left off and two frames never glue together.
        if (isOn.last()) {
            durations.add(TRAILING_SPACE_US)
        } else {
            durations[durations.lastIndex] += TRAILING_SPACE_US
        }
        return durations.toIntArray()
    }
}
