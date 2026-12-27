package com.smarttvremote.app.data

import java.util.Locale

/** One entry in a TV folder listing read with `stat` over ADB. */
data class TvFileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val sizeBytes: Long,
)

/** A text file opened in the TV file editor. */
sealed interface TvTextFileState {
    data object None : TvTextFileState
    data class Loading(val path: String, val name: String) : TvTextFileState
    data class Loaded(val path: String, val name: String, val content: String) : TvTextFileState
    data class Error(val path: String, val name: String, val message: String) : TvTextFileState
}

/**
 * Pure helpers for the TV file manager: safe shell quoting, path checks,
 * parsing `stat` output and deciding which remote files can be shown in the
 * text editor. Kept free of Android types so every rule is unit tested.
 */
object TvFiles {

    const val ROOT = "/sdcard"
    const val MAX_EDIT_BYTES = 256 * 1024
    const val MAX_DOWNLOAD_BYTES = 2L * 1024L * 1024L * 1024L

    private val TEXT_EXTENSIONS = setOf(
        "txt", "text", "md", "markdown", "json", "xml", "csv", "tsv", "log", "ini", "conf",
        "cfg", "properties", "yaml", "yml", "m3u", "m3u8", "srt", "vtt", "html", "htm", "css",
        "js", "kt", "java", "sh", "bat", "prop", "toml", "gradle", "list", "cfg",
    )

    /** Single-quotes [value] for a POSIX shell (`'` becomes `'\''`). */
    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /** Normalises a TV path and returns null when it isn't a safe absolute path. */
    fun normalizePath(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("/")) return null
        if (trimmed.any { it == '\n' || it == '\r' || it == '\u0000' }) return null
        val segments = trimmed.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == "." || it == ".." }) return null
        return if (segments.isEmpty()) "/" else "/" + segments.joinToString("/")
    }

    /** Validates a file or folder name typed by the user. */
    fun isValidName(name: String): Boolean {
        if (name.isEmpty() || name.length > 200) return false
        if (name == "." || name == "..") return false
        return name.none { it == '/' || it == '\u0000' || it == '\n' || it == '\r' }
    }

    /** The folder above [path], staying inside [ROOT] so the manager can't wander. */
    fun parentOf(path: String): String {
        val normalized = normalizePath(path) ?: return ROOT
        if (normalized == ROOT || normalized == "/") return ROOT
        val parent = normalized.substringBeforeLast('/', missingDelimiterValue = "")
        return if (parent.isEmpty() || (parent != ROOT && !parent.startsWith("$ROOT/"))) ROOT else parent
    }

    /** Child path of [name] inside [dir], or null for an unsafe name. */
    fun childPath(dir: String, name: String): String? {
        if (!isValidName(name)) return null
        val normalized = normalizePath(dir) ?: return null
        return if (normalized == "/") "/$name" else "$normalized/$name"
    }

    /** True when [path] is safely inside the shared TV storage and can be changed. */
    fun canModify(path: String): Boolean {
        val normalized = normalizePath(path) ?: return false
        return normalized.startsWith("$ROOT/") && normalized.length > ROOT.length + 1
    }

    /** Guards `rm -rf`: only files inside /sdcard, never the root itself. */
    fun canDelete(path: String): Boolean = canModify(path)

    /**
     * Shell command that lists [directory] using toybox `stat`. Each line is
     * `hex-mode|size|absolute-path`; control markers report a missing folder or
     * one the TV shell can't read.
     */
    fun listCommand(directory: String): String {
        val q = shellQuote(directory)
        return "if [ ! -d $q ]; then echo $MARK_NOT_DIR; " +
            "elif [ ! -r $q ]; then echo $MARK_DENIED; " +
            "else for f in $q/* $q/.[!.]* $q/..?*; do " +
            "[ -e \"\$f\" ] || [ -L \"\$f\" ] || continue; " +
            "stat -c '%f|%s|%n' \"\$f\" 2>/dev/null; done; fi"
    }

    const val MARK_NOT_DIR = "__TVF_NOTDIR__"
    const val MARK_DENIED = "__TVF_DENIED__"
    const val MARK_NOT_FILE = "__TVF_NOTFILE__"
    const val MARK_OK = "__TVF_OK__"
    const val MARK_FAIL = "__TVF_FAIL__"

    /**
     * Parses [listCommand] output into entries sorted folders-first, then by
     * name. Control markers are surfaced as null with a readable error.
     */
    fun parseListing(output: String, directory: String): Result<List<TvFileEntry>> {
        val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.any { it == MARK_NOT_DIR }) {
            return Result.failure(IllegalArgumentException("That folder no longer exists on the TV."))
        }
        if (lines.any { it == MARK_DENIED }) {
            return Result.failure(IllegalArgumentException("The TV didn't allow reading that folder."))
        }
        val dir = normalizePath(directory) ?: ROOT
        val entries = ArrayList<TvFileEntry>()
        for (line in lines) {
            val first = line.indexOf('|')
            if (first <= 0) continue
            val second = line.indexOf('|', first + 1)
            if (second <= first) continue
            val mode = line.substring(0, first).toLongOrNull(16) ?: continue
            val size = line.substring(first + 1, second).toLongOrNull() ?: continue
            val rawPath = line.substring(second + 1)
            val name = rawPath.trimEnd('/').substringAfterLast('/')
            if (name.isEmpty() || name == "." || name == "..") continue
            val type = mode and 0xF000L
            val isDir = type == 0x4000L
            val isLink = type == 0xA000L
            // Only folders, regular files and symlinks are useful in a file list.
            if (!isDir && !isLink && type != 0x8000L) continue
            entries += TvFileEntry(
                name = name,
                path = if (rawPath.startsWith("/")) rawPath else childPath(dir, name) ?: continue,
                isDirectory = isDir,
                isSymlink = isLink,
                sizeBytes = size.coerceAtLeast(0L),
            )
        }
        entries.sortWith(
            compareBy<TvFileEntry> { !it.isDirectory }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
        )
        return Result.success(entries)
    }

    /** Short extension check used only to label a file in the UI. */
    fun isLikelyTextName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext.isNotEmpty() && ext in TEXT_EXTENSIONS
    }

    /**
     * Decides whether downloaded bytes can be edited as UTF-8 text. Rejects
     * anything over [MAX_EDIT_BYTES], containing NUL bytes or invalid UTF-8.
     */
    fun decodeText(bytes: ByteArray): Result<String> {
        if (bytes.size > MAX_EDIT_BYTES) {
            return Result.failure(IllegalArgumentException("This file is larger than 256 KB, so it can't be edited here."))
        }
        if (bytes.any { it == 0.toByte() }) {
            return Result.failure(IllegalArgumentException("This looks like a binary file, so it can't be edited as text."))
        }
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("This file isn't UTF-8 text, so it can't be edited here."))
        }
        return Result.success(text)
    }

    /** Human readable size for the file list. */
    fun formatSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble() / 1024.0
        var index = 0
        while (value >= 1024.0 && index < units.lastIndex) {
            value /= 1024.0
            index++
        }
        return if (value >= 100.0) {
            String.format(Locale.US, "%.0f %s", value, units[index])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[index])
        }
    }

    /** `pm path <package>` output (`package:/data/app/.../base.apk`) to an APK path. */
    fun parseApkPath(output: String): String? = output.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") }
        .map { it.removePrefix("package:").trim() }
        .firstOrNull { it.startsWith("/") && it.endsWith(".apk") && '\u0000' !in it }

    /** Sanitises a phone file's display name so it's safe on the TV. */
    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim().trim('.')
        val safe = cleaned.ifEmpty { "file" }.take(180)
        return if (safe == "." || safe == "..") "file" else safe
    }
}
