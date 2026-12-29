package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class TvIconBundleTest {

    private val pngStub = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)

    private fun bundle(vararg records: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { data ->
            data.writeInt(0x53545649)
            for ((name, bytes) in records) {
                val nameBytes = name.toByteArray(Charsets.UTF_8)
                data.writeInt(nameBytes.size)
                data.write(nameBytes)
                data.writeInt(bytes.size)
                data.write(bytes)
            }
        }
        return out.toByteArray()
    }

    @Test
    fun parsesMultiplePngRecords() {
        val parsed = TvIconBundle.parse(
            bundle(
                "com.example.one" to pngStub,
                "com.example.two" to pngStub + 7,
            ),
        )
        assertEquals(setOf("com.example.one", "com.example.two"), parsed.keys)
        assertTrue(parsed.getValue("com.example.one").contentEquals(pngStub))
        assertEquals(pngStub.size + 1, parsed.getValue("com.example.two").size)
    }

    @Test
    fun rejectsWrongMagic() {
        val bytes = bundle("com.example.one" to pngStub)
        bytes[0] = 0
        assertTrue(TvIconBundle.parse(bytes).isEmpty())
    }

    @Test
    fun skipsRecordWithoutPngSignature() {
        val parsed = TvIconBundle.parse(
            bundle(
                "com.example.bad" to ByteArray(8) { 1 },
                "com.example.good" to pngStub,
            ),
        )
        assertNull(parsed["com.example.bad"])
        assertTrue(parsed.contains("com.example.good"))
    }

    @Test
    fun stopsAtTruncatedTrailingRecord() {
        val bytes = bundle("com.example.one" to pngStub, "com.example.two" to pngStub)
        val truncated = bytes.copyOf(bytes.size - 4)
        val parsed = TvIconBundle.parse(truncated)
        assertEquals(setOf("com.example.one"), parsed.keys)
    }

    @Test
    fun emptyOrShortBuffersAreRejected() {
        assertTrue(TvIconBundle.parse(ByteArray(0)).isEmpty())
        assertTrue(TvIconBundle.parse(byteArrayOf(1, 2, 3)).isEmpty())
    }
}
