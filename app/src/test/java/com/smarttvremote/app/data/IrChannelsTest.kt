package com.smarttvremote.app.data

import com.smarttvremote.app.ir.TataPlayKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IrChannelsTest {

    @Test
    fun validatesChannelNumbersAndNames() {
        assertTrue(IrChannels.isValidNumber("1"))
        assertTrue(IrChannels.isValidNumber("123"))
        assertTrue(IrChannels.isValidNumber("4321"))
        assertFalse(IrChannels.isValidNumber(""))
        assertFalse(IrChannels.isValidNumber("12345"))
        assertFalse(IrChannels.isValidNumber("12a"))
        assertFalse(IrChannels.isValidNumber(" 123"))

        assertTrue(IrChannels.isValidName("Star Plus"))
        assertFalse(IrChannels.isValidName("   "))
        assertFalse(IrChannels.isValidName("x".repeat(IrChannels.MAX_NAME_LENGTH + 1)))
    }

    @Test
    fun sanitisesInputForEditorFields() {
        assertEquals("1234", IrChannels.digitsOnly("12a3-4x5"))
        assertEquals("", IrChannels.digitsOnly("abc"))
        assertEquals("Star Plus HD", IrChannels.cleanName("  Star   Plus\tHD  "))
        assertEquals(
            "x".repeat(IrChannels.MAX_NAME_LENGTH),
            IrChannels.cleanName("x".repeat(80)),
        )
    }

    @Test
    fun mapsEachDigitToItsVerifiedIrKeyInOrder() {
        val keys = IrChannels.keysFor("1052")
        assertEquals(
            listOf(
                TataPlayKey.DIGIT_1,
                TataPlayKey.DIGIT_0,
                TataPlayKey.DIGIT_5,
                TataPlayKey.DIGIT_2,
            ),
            keys,
        )
        assertEquals(TataPlayKey.DIGIT_9, IrChannels.keyForDigit('9'))
        assertEquals(null, IrChannels.keyForDigit('x'))
        assertTrue(IrChannels.keysFor("").isEmpty())
        assertTrue(IrChannels.keysFor("12x").isEmpty())
    }

    @Test
    fun buildsTuningSequenceOfDigitsThenOk() {
        assertEquals(
            listOf(
                TataPlayKey.DIGIT_1,
                TataPlayKey.DIGIT_0,
                TataPlayKey.DIGIT_5,
                TataPlayKey.DIGIT_2,
                TataPlayKey.OK,
            ),
            IrChannels.tuneSequenceFor("1052"),
        )
        assertTrue(IrChannels.tuneSequenceFor("").isEmpty())
        assertTrue(IrChannels.tuneSequenceFor("12x").isEmpty())
    }

    @Test
    fun encodesAndDecodesChannelList() {
        val channels = listOf(
            IrChannel("123", "Star Plus"),
            IrChannel("4321", "Sony Max"),
            IrChannel("95", "Zee Café"),
        )
        val encoded = IrChannels.encode(channels)
        assertEquals(channels, IrChannels.decode(encoded))
    }

    @Test
    fun emptyAndCorruptStorageDecodeToEmptyList() {
        assertTrue(IrChannels.decode(null).isEmpty())
        assertTrue(IrChannels.decode("").isEmpty())
        assertTrue(IrChannels.decode("not json").isEmpty())
        assertTrue(IrChannels.decode("{\"number\":\"1\"}").isEmpty())
        assertEquals("[]", IrChannels.encode(emptyList()))
    }

    @Test
    fun normaliseDropsInvalidAndDuplicateNumbersKeepingFirst() {
        val normalized = IrChannels.normalize(
            listOf(
                IrChannel("123", "  Star   Plus "),
                IrChannel("abc", "Bad number"),
                IrChannel("123", "Duplicate"),
                IrChannel("", "Missing number"),
                IrChannel("456", ""),
                IrChannel("789", "Colors"),
            ),
        )
        assertEquals(
            listOf(
                IrChannel("123", "Star Plus"),
                IrChannel("789", "Colors"),
            ),
            normalized,
        )
    }

    @Test
    fun normaliseCapsListLengthAndTruncatesNames() {
        val many = (1..(IrChannels.MAX_CHANNELS + 10)).map {
            IrChannel((1000 + it).toString(), "Channel $it " + "x".repeat(60))
        }
        val normalized = IrChannels.normalize(many)
        assertEquals(IrChannels.MAX_CHANNELS, normalized.size)
        assertTrue(normalized.all { it.name.length <= IrChannels.MAX_NAME_LENGTH })
        assertEquals("1001", normalized.first().number)
        assertEquals(IrChannels.decode(IrChannels.encode(many)), normalized)
    }
}
