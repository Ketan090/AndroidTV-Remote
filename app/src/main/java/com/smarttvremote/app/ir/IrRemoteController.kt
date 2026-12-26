package com.smarttvremote.app.ir

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a successful IR transmission actually sent. */
data class IrTransmission(
    val key: TataPlayKey,
    val function: Int,
)

/**
 * Local-only Tata Play IR remote. It knows nothing about the network or the
 * paired TVs: each key press turns into a raw RC6 pattern for the phone's IR
 * LED. Sends are serialised so rapid taps leave the LED in a clean idle state.
 */
class IrRemoteController(
    context: Context,
    private val transmitter: IrTransmitter = IrTransmitter(context),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    /** True only when this phone's hardware really has an IR emitter. */
    val hasEmitter: Boolean get() = transmitter.hasEmitter

    suspend fun send(key: TataPlayKey): Result<IrTransmission> = mutex.withLock {
        withContext(ioDispatcher) {
            val pattern = TataPlayCodes.pattern(key)
            transmitter.transmit(TataPlayCodes.CARRIER_HZ, pattern).map {
                IrTransmission(key = key, function = key.function)
            }
        }
    }
}
