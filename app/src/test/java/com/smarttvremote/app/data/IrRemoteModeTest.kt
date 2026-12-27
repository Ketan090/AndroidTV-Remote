package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class IrRemoteModeTest {
    @Test
    fun wireValuesRoundTripAndDefaultToExact() {
        IrRemoteMode.entries.forEach { mode ->
            assertEquals(mode, IrRemoteMode.fromWire(mode.wire))
        }
        assertEquals(IrRemoteMode.EXACT, IrRemoteMode.fromWire(null))
        assertEquals(IrRemoteMode.EXACT, IrRemoteMode.fromWire("bogus"))
        assertEquals(IrRemoteMode.EXACT, AppSettings().irRemoteMode)
    }
}
