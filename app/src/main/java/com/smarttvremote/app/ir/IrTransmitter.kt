package com.smarttvremote.app.ir

import android.content.Context
import android.hardware.ConsumerIrManager

/**
 * Thin wrapper around Android's [ConsumerIrManager], the only public API that
 * drives a phone's IR LED. It exists on API 19+ devices with an emitter and
 * reports honestly when the hardware is missing (for example on an emulator or
 * a phone without an IR blaster).
 */
class IrTransmitter(context: Context) {
    private val manager: ConsumerIrManager? = runCatching {
        context.applicationContext.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    }.getOrNull()

    /** True only when Android reports a real IR emitter on this phone. */
    val hasEmitter: Boolean = runCatching { manager?.hasIrEmitter() == true }.getOrDefault(false)

    /**
     * Sends one raw pattern (alternating on/off microseconds) at [frequencyHz].
     * Returns a failure instead of throwing so the UI can show the real error.
     */
    fun transmit(frequencyHz: Int, pattern: IntArray): Result<Unit> {
        val ir = manager
            ?: return Result.failure(IllegalStateException("IR transmitter is not available on this phone"))
        if (!hasEmitter) {
            return Result.failure(IllegalStateException("No IR blaster on this phone"))
        }
        return runCatching { ir.transmit(frequencyHz, pattern) }
    }
}
