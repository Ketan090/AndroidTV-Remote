package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules behind the TV file manager: quoting, path safety and parsing. */
class TvFilesTest {

    @Test
    fun shellQuoteEscapesSingleQuotes() {
        assertEquals("'hello'", TvFiles.shellQuote("hello"))
        assertEquals("'it'\\''s'", TvFiles.shellQuote("it's"))
        assertEquals("'a b c'", TvFiles.shellQuote("a b c"))
    }

    @Test
    fun normalizePathKeepsAbsoluteSafePathsOnly() {
        assertEquals("/sdcard", TvFiles.normalizePath("/sdcard/"))
        assertEquals("/sdcard/Movies/a.mp4", TvFiles.normalizePath(" /sdcard//Movies/a.mp4 "))
        assertEquals("/", TvFiles.normalizePath("/"))
        assertNull(TvFiles.normalizePath("sdcard/Movies"))
        assertNull(TvFiles.normalizePath("/sdcard/../data"))
        assertNull(TvFiles.normalizePath("/sdcard/./x"))
        assertNull(TvFiles.normalizePath("/sdcard/a\nb"))
        assertNull(TvFiles.normalizePath(""))
    }

    @Test
    fun nameChecksRejectSeparatorsAndDotNames() {
        assertTrue(TvFiles.isValidName("Notes.txt"))
        assertTrue(TvFiles.isValidName("My Folder"))
        assertFalse(TvFiles.isValidName(""))
        assertFalse(TvFiles.isValidName("."))
        assertFalse(TvFiles.isValidName(".."))
        assertFalse(TvFiles.isValidName("a/b"))
        assertFalse(TvFiles.isValidName("line\nbreak"))
        assertFalse(TvFiles.isValidName("x".repeat(201)))
        assertFalse(TvFiles.isValidName("nul\u0000byte"))
    }

    @Test
    fun parentStaysInsideSharedStorage() {
        assertEquals("/sdcard", TvFiles.parentOf("/sdcard"))
        assertEquals("/sdcard", TvFiles.parentOf("/sdcard/Download"))
        assertEquals("/sdcard/Download", TvFiles.parentOf("/sdcard/Download/a.txt"))
        // Anything outside /sdcard falls back to the root.
        assertEquals("/sdcard", TvFiles.parentOf("/data/local/tmp"))
        assertEquals("/sdcard", TvFiles.parentOf("not-a-path"))
    }

    @Test
    fun childPathJoinsOnlyValidNames() {
        assertEquals("/sdcard/new.txt", TvFiles.childPath("/sdcard", "new.txt"))
        assertEquals("/root.txt", TvFiles.childPath("/", "root.txt"))
        assertNull(TvFiles.childPath("/sdcard", "../etc/passwd"))
        assertNull(TvFiles.childPath("relative", "x.txt"))
    }

    @Test
    fun modifyAndDeleteAreLimitedToSdcardChildren() {
        assertTrue(TvFiles.canModify("/sdcard/Download/a.txt"))
        assertTrue(TvFiles.canDelete("/sdcard/Download/a.txt"))
        assertFalse(TvFiles.canModify("/sdcard"))
        assertFalse(TvFiles.canModify("/data/local/tmp/a.apk"))
        assertFalse(TvFiles.canModify("/sdcard/../data/a"))
        assertFalse(TvFiles.canDelete("/sdcard"))
        assertFalse(TvFiles.canDelete("/system/build.prop"))
    }

    @Test
    fun listingCommandQuotesFolderAndReportsMarkers() {
        val command = TvFiles.listCommand("/sdcard/My Files")
        assertTrue(command.contains("'/sdcard/My Files'"))
        assertTrue(command.contains("stat -c '%f|%s|%n'"))
        assertTrue(command.contains(TvFiles.MARK_NOT_DIR))
        assertTrue(command.contains(TvFiles.MARK_DENIED))
    }

    @Test
    fun parseListingReadsModesSizesAndSortsFoldersFirst() {
        val output = listOf(
            "81a4|12|/sdcard/Download/zeta.txt",
            "41ed|4096|/sdcard/Download/Music",
            "81ed|34|/sdcard/Download/Alpha.txt",
            "a1ff|10|/sdcard/Download/link",
            "c1ff|0|/sdcard/Download/fifo", // char device: skipped
            "garbage line",
        ).joinToString("\n")
        val entries = TvFiles.parseListing(output, "/sdcard/Download").getOrThrow()
        assertEquals(listOf("Music", "Alpha.txt", "link", "zeta.txt"), entries.map { it.name })
        assertTrue(entries[0].isDirectory)
        assertTrue(entries[2].isSymlink)
        assertEquals(12L, entries[3].sizeBytes)
        assertEquals("/sdcard/Download/Alpha.txt", entries[1].path)
    }

    @Test
    fun parseListingSurfacesMissingAndDeniedFolders() {
        val missing = TvFiles.parseListing(TvFiles.MARK_NOT_DIR, "/sdcard/Gone")
        assertTrue(missing.isFailure)
        assertEquals("That folder no longer exists on the TV.", missing.exceptionOrNull()?.message)

        val denied = TvFiles.parseListing(TvFiles.MARK_DENIED, "/sdcard/Private")
        assertTrue(denied.isFailure)
        assertEquals("The TV didn't allow reading that folder.", denied.exceptionOrNull()?.message)

        val empty = TvFiles.parseListing("", "/sdcard/Empty").getOrThrow()
        assertTrue(empty.isEmpty())
    }

    @Test
    fun decodeTextAcceptsUtf8AndRejectsBinaryOrOversize() {
        val text = "Hello TV\nline two ✓"
        assertEquals(text, TvFiles.decodeText(text.toByteArray(Charsets.UTF_8)).getOrThrow())

        val binary = byteArrayOf(0x41, 0x00, 0x42)
        assertTrue(TvFiles.decodeText(binary).isFailure)

        val invalidUtf8 = byteArrayOf(0xC3.toByte(), 0x28)
        assertTrue(TvFiles.decodeText(invalidUtf8).isFailure)

        val tooBig = ByteArray(TvFiles.MAX_EDIT_BYTES + 1) { 'a'.code.toByte() }
        val result = TvFiles.decodeText(tooBig)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("256 KB") == true)
    }

    @Test
    fun formatSizeSwitchesUnits() {
        assertEquals("0 B", TvFiles.formatSize(0))
        assertEquals("512 B", TvFiles.formatSize(512))
        assertEquals("1.0 KB", TvFiles.formatSize(1024))
        assertEquals("1.5 MB", TvFiles.formatSize(1536L * 1024L))
        assertEquals("2.0 GB", TvFiles.formatSize(2L * 1024L * 1024L * 1024L))
    }

    @Test
    fun parseApkPathReadsPmPathOutput() {
        assertEquals(
            "/data/app/~~abc==/com.example.tv-xyz==/base.apk",
            TvFiles.parseApkPath("package:/data/app/~~abc==/com.example.tv-xyz==/base.apk\n"),
        )
        assertNull(TvFiles.parseApkPath(""))
        assertNull(TvFiles.parseApkPath("package:x"))
        assertNull(TvFiles.parseApkPath("Error: package not found"))
        assertEquals(
            "/data/app/a/base.apk",
            TvFiles.parseApkPath("package:/data/app/a/base.apk\r\npackage:/data/app/a/split.apk"),
        )
    }

    @Test
    fun sanitizeFileNameRemovesUnsafeCharacters() {
        assertEquals("photo.jpg", TvFiles.sanitizeFileName("photo.jpg"))
        assertEquals("a_b_c.txt", TvFiles.sanitizeFileName("a/b:c.txt"))
        assertEquals("file", TvFiles.sanitizeFileName("..."))
        assertEquals("file", TvFiles.sanitizeFileName(""))
        assertEquals("tab_name", TvFiles.sanitizeFileName("tab\tname"))
    }

    @Test
    fun textExtensionCheckIsConservative() {
        assertTrue(TvFiles.isLikelyTextName("notes.txt"))
        assertTrue(TvFiles.isLikelyTextName("CONFIG.JSON"))
        assertTrue(TvFiles.isLikelyTextName("playlist.m3u8"))
        assertFalse(TvFiles.isLikelyTextName("movie.mp4"))
        assertFalse(TvFiles.isLikelyTextName("README"))
        assertNotNull(TvFiles.sanitizeFileName(" "))
    }
}
