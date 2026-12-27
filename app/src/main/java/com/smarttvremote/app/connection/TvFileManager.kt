package com.smarttvremote.app.connection

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.TvFileEntry
import com.smarttvremote.app.data.TvFiles
import com.smarttvremote.app.data.TvTextFileState
import com.smarttvremote.app.network.AdbClient
import com.smarttvremote.app.network.AdbConnectionManager
import com.smarttvremote.app.network.AdbException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/** State of the TV file browser. */
sealed interface TvFilesState {
    data object Idle : TvFilesState
    data class Loading(val deviceId: String, val path: String) : TvFilesState
    data class Loaded(val deviceId: String, val path: String, val entries: List<TvFileEntry>) : TvFilesState
    data class Error(val deviceId: String, val path: String, val message: String) : TvFilesState
}

/** One running file operation, surfaced as a quiet progress strip in the UI. */
sealed interface TvFileOpState {
    data object Idle : TvFileOpState
    data class Working(val label: String, val progress: Float? = null) : TvFileOpState
}

/**
 * Browses, edits, uploads and downloads files on the TV over the shared ADB
 * debugging bridge. Everything lives under `/sdcard` (shared TV storage) so
 * `rm`/`mv` can never touch system partitions. Files are pulled and pushed with
 * the ADB sync protocol; text files are read and written byte-for-byte, so the
 * editor never invents content.
 */
class TvFileManager(
    private val context: Context,
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
) {
    private val contentResolver: ContentResolver = context.contentResolver

    private val _state = MutableStateFlow<TvFilesState>(TvFilesState.Idle)
    val state: StateFlow<TvFilesState> = _state.asStateFlow()

    private val _op = MutableStateFlow<TvFileOpState>(TvFileOpState.Idle)
    val op: StateFlow<TvFileOpState> = _op.asStateFlow()

    private val _text = MutableStateFlow<TvTextFileState>(TvTextFileState.None)
    val text: StateFlow<TvTextFileState> = _text.asStateFlow()

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 16)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    private var listJob: Job? = null
    private var textJob: Job? = null
    private var opJob: Job? = null
    private var messageId = 0L

    private val cacheDir by lazy { File(context.cacheDir, "tv-files").apply { mkdirs() } }
    private val shareDir by lazy { File(context.cacheDir, "tv-share").apply { mkdirs() } }

    private fun notify(text: String, ok: Boolean) {
        _messages.tryEmit(
            UiMessage(++messageId, text, if (ok) MessageTone.SUCCESS else MessageTone.ERROR),
        )
    }

    /** Lists [path] on the TV. Cancels any earlier listing. */
    fun open(device: PairedDevice, path: String = TvFiles.ROOT) {
        val dir = TvFiles.normalizePath(path) ?: TvFiles.ROOT
        listJob?.cancel()
        _state.value = TvFilesState.Loading(device.id, dir)
        listJob = scope.launch {
            try {
                val entries = session.withClient(
                    device = device,
                    timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                    onAuthPrompt = {},
                ) { client ->
                    val output = client.shell(TvFiles.listCommand(dir), timeoutMs = LIST_TIMEOUT_MS)
                    TvFiles.parseListing(output, dir).getOrThrow()
                }
                _state.value = TvFilesState.Loaded(device.id, dir, entries)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                _state.value = TvFilesState.Error(device.id, dir, e.message ?: "Couldn't read the TV folder.")
            } catch (e: Exception) {
                _state.value = TvFilesState.Error(
                    device.id,
                    dir,
                    e.message ?: "Couldn't read the TV folder.",
                )
            }
        }
    }

    /** Re-lists the folder currently shown. */
    fun refresh(device: PairedDevice) {
        val current = _state.value
        val path = when (current) {
            is TvFilesState.Loaded -> current.path
            is TvFilesState.Error -> current.path
            is TvFilesState.Loading -> current.path
            TvFilesState.Idle -> TvFiles.ROOT
        }
        open(device, path)
    }

    /** Opens a text file on the TV for viewing/editing. */
    fun openText(device: PairedDevice, entry: TvFileEntry) {
        if (entry.isDirectory) return
        textJob?.cancel()
        _text.value = TvTextFileState.Loading(entry.path, entry.name)
        textJob = scope.launch {
            try {
                val bytes = session.withClient(
                    device = device,
                    timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                    onAuthPrompt = {},
                ) { client ->
                    val q = TvFiles.shellQuote(entry.path)
                    val command = "if [ ! -f $q ]; then echo ${TvFiles.MARK_NOT_FILE}; " +
                        "elif [ ! -r $q ]; then echo ${TvFiles.MARK_DENIED}; " +
                        "else head -c ${TvFiles.MAX_EDIT_BYTES + 1} $q; fi"
                    client.shellBytes(
                        command = command,
                        timeoutMs = TEXT_TIMEOUT_MS,
                        maxBytes = TvFiles.MAX_EDIT_BYTES + 64,
                    )
                }
                val control = if (bytes.size <= 64) bytes.toString(Charsets.UTF_8) else ""
                val state = when {
                    control.contains(TvFiles.MARK_NOT_FILE) ->
                        TvTextFileState.Error(entry.path, entry.name, "That file no longer exists on the TV.")
                    control.contains(TvFiles.MARK_DENIED) ->
                        TvTextFileState.Error(entry.path, entry.name, "The TV didn't allow reading that file.")
                    else -> TvFiles.decodeText(bytes).fold(
                        onSuccess = { TvTextFileState.Loaded(entry.path, entry.name, it) },
                        onFailure = {
                            TvTextFileState.Error(
                                entry.path,
                                entry.name,
                                it.message ?: "Couldn't open that file.",
                            )
                        },
                    )
                }
                _text.value = state
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _text.value = TvTextFileState.Error(
                    entry.path,
                    entry.name,
                    e.message ?: "Couldn't open that file.",
                )
            }
        }
    }

    fun closeText() {
        textJob?.cancel()
        textJob = null
        _text.value = TvTextFileState.None
    }

    /** Saves [content] to [path] on the TV, replacing the original atomically. */
    fun saveText(device: PairedDevice, path: String, name: String, content: String) {
        if (!TvFiles.canModify(path)) {
            notify("That file can't be changed from here.", ok = false)
            return
        }
        runOp(
            device = device,
            label = "Saving $name…",
            block = { client ->
                val bytes = content.toByteArray(Charsets.UTF_8)
                val tmp = "$path.smarttvremote.tmp"
                client.push(ByteArrayInputStream(bytes), bytes.size.toLong(), tmp, timeoutMs = TRANSFER_TIMEOUT_MS)
                val qTmp = TvFiles.shellQuote(tmp)
                val qPath = TvFiles.shellQuote(path)
                val output = client.shell(
                    "mv -f $qTmp $qPath && echo ${TvFiles.MARK_OK} || echo ${TvFiles.MARK_FAIL}",
                    timeoutMs = 20_000L,
                )
                if (!output.contains(TvFiles.MARK_OK)) {
                    runCatching { client.shell("rm -f $qTmp", timeoutMs = 10_000L) }
                    error("The TV didn't allow writing that file.")
                }
            },
            onSuccess = {
                _text.value = TvTextFileState.Loaded(path, name, content)
                notify("Saved $name on the TV", ok = true)
            },
            onError = { message -> notify("Couldn't save $name: $message", ok = false) },
        )
    }

    /** Creates a folder inside [dir]. */
    fun createFolder(device: PairedDevice, dir: String, name: String) {
        val child = TvFiles.childPath(dir, name)
        if (child == null || !TvFiles.canModify(child)) {
            notify("Enter a valid folder name.", ok = false)
            return
        }
        runOp(
            device = device,
            label = "Creating $name…",
            block = { client ->
                val output = client.shell(
                    "mkdir -p ${TvFiles.shellQuote(child)} && echo ${TvFiles.MARK_OK} || echo ${TvFiles.MARK_FAIL}",
                    timeoutMs = 20_000L,
                )
                if (!output.contains(TvFiles.MARK_OK)) error("The TV didn't allow creating that folder.")
            },
            onSuccess = {
                notify("Created $name", ok = true)
                open(device, dir)
            },
            onError = { message -> notify("Couldn't create $name: $message", ok = false) },
        )
    }

    /** Renames [entry] inside its own folder. */
    fun rename(device: PairedDevice, entry: TvFileEntry, newName: String) {
        val dir = entry.path.substringBeforeLast('/', missingDelimiterValue = "")
        val target = TvFiles.childPath(dir, newName)
        if (target == null || !TvFiles.canModify(entry.path) || !TvFiles.canModify(target)) {
            notify("Enter a valid name.", ok = false)
            return
        }
        if (target == entry.path) return
        runOp(
            device = device,
            label = "Renaming ${entry.name}…",
            block = { client ->
                val output = client.shell(
                    "mv ${TvFiles.shellQuote(entry.path)} ${TvFiles.shellQuote(target)} && echo ${TvFiles.MARK_OK} || echo ${TvFiles.MARK_FAIL}",
                    timeoutMs = 20_000L,
                )
                if (!output.contains(TvFiles.MARK_OK)) error("The TV didn't allow renaming it.")
            },
            onSuccess = {
                notify("Renamed to $newName", ok = true)
                open(device, dir)
            },
            onError = { message -> notify("Couldn't rename ${entry.name}: $message", ok = false) },
        )
    }

    /** Deletes [entry] recursively; the UI asks for confirmation first. */
    fun delete(device: PairedDevice, entry: TvFileEntry) {
        if (!TvFiles.canDelete(entry.path)) {
            notify("That item is protected and can't be deleted.", ok = false)
            return
        }
        val dir = entry.path.substringBeforeLast('/', missingDelimiterValue = TvFiles.ROOT)
        runOp(
            device = device,
            label = "Deleting ${entry.name}…",
            block = { client ->
                val output = client.shell(
                    "rm -rf ${TvFiles.shellQuote(entry.path)} && echo ${TvFiles.MARK_OK} || echo ${TvFiles.MARK_FAIL}",
                    timeoutMs = 60_000L,
                )
                if (!output.contains(TvFiles.MARK_OK)) error("The TV didn't allow deleting it.")
            },
            onSuccess = {
                val text = _text.value
                if ((text as? TvTextFileState.Loaded)?.path == entry.path ||
                    (text as? TvTextFileState.Error)?.path == entry.path
                ) {
                    _text.value = TvTextFileState.None
                }
                notify("Deleted ${entry.name}", ok = true)
                open(device, dir)
            },
            onError = { message -> notify("Couldn't delete ${entry.name}: $message", ok = false) },
        )
    }

    /**
     * Copies a file picked on the phone to the TV folder [dir], reporting real
     * sync progress. The phone copy is streamed to a temporary file first so
     * its exact length is known before pushing.
     */
    fun upload(device: PairedDevice, dir: String, uri: Uri) {
        val safeDir = TvFiles.normalizePath(dir) ?: TvFiles.ROOT
        if (safeDir != TvFiles.ROOT && !safeDir.startsWith("${TvFiles.ROOT}/")) {
            notify("This folder can't be written to.", ok = false)
            return
        }
        val fallbackName = TvFiles.sanitizeFileName(queryDisplayName(uri) ?: "file")
        runOp(
            device = device,
            label = "Sending $fallbackName…",
            block = { client ->
                val prepared = withContext(kotlinx.coroutines.Dispatchers.IO) { copyUriToTemp(uri) }
                val name = prepared.second
                val target = TvFiles.childPath(safeDir, name)
                    ?: throw IOException("The file name isn't valid on the TV.")
                try {
                    FileInputStream(prepared.first).use { stream ->
                        client.push(
                            source = stream,
                            length = prepared.first.length(),
                            remotePath = target,
                            timeoutMs = TRANSFER_TIMEOUT_MS,
                            onProgress = { progress ->
                                _op.value = TvFileOpState.Working("Sending $name…", progress)
                            },
                        )
                    }
                } finally {
                    prepared.first.delete()
                }
                name
            },
            onSuccess = { name ->
                notify("Sent $name to the TV", ok = true)
                open(device, safeDir)
            },
            onError = { message -> notify("Couldn't send the file: $message", ok = false) },
        )
    }

    /** Downloads a TV file into the phone's Downloads folder, or app storage on Android 9. */
    fun download(device: PairedDevice, entry: TvFileEntry) {
        if (entry.isDirectory) return
        val name = TvFiles.sanitizeFileName(entry.name)
        runOp(
            device = device,
            label = "Receiving $name…",
            block = { client ->
                val temp = File(cacheDir, "dl_${System.currentTimeMillis()}_$name")
                try {
                    FileOutputStream(temp).use { out ->
                        client.pull(
                            remotePath = entry.path,
                            sink = out,
                            totalBytes = entry.sizeBytes,
                            timeoutMs = TRANSFER_TIMEOUT_MS,
                            onProgress = { progress ->
                                _op.value = TvFileOpState.Working("Receiving $name…", progress)
                            },
                        )
                    }
                    withContext(kotlinx.coroutines.Dispatchers.IO) { saveDownload(temp, name) }
                } finally {
                    temp.delete()
                }
            },
            onSuccess = { where -> notify("Saved $name to $where", ok = true) },
            onError = { message -> notify("Couldn't receive $name: $message", ok = false) },
        )
    }

    /** Pulls a TV file to the app cache and opens Android's share sheet. */
    fun share(device: PairedDevice, entry: TvFileEntry) {
        if (entry.isDirectory) return
        val name = TvFiles.sanitizeFileName(entry.name)
        runOp(
            device = device,
            label = "Preparing $name…",
            block = { client ->
                val temp = File(shareDir, name)
                FileOutputStream(temp).use { out ->
                    client.pull(
                        remotePath = entry.path,
                        sink = out,
                        totalBytes = entry.sizeBytes,
                        timeoutMs = TRANSFER_TIMEOUT_MS,
                    )
                }
                temp.absolutePath
            },
            onSuccess = { path ->
                val file = File(path)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = mimeTypeOf(name)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, name)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(send, "Share $name").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(chooser) }.onFailure {
                    notify("No app on this phone can share that file.", ok = false)
                }
            },
            onError = { message -> notify("Couldn't prepare $name: $message", ok = false) },
        )
    }

    /** Stops browsing/operations (leaving the screen or backgrounding the app). */
    fun stop() {
        listJob?.cancel()
        listJob = null
        textJob?.cancel()
        textJob = null
        opJob?.cancel()
        opJob = null
        _op.value = TvFileOpState.Idle
        _text.value = TvTextFileState.None
    }

    private fun <T> runOp(
        device: PairedDevice,
        label: String,
        block: suspend (AdbClient) -> T,
        onSuccess: (T) -> Unit,
        onError: (String) -> Unit,
    ) {
        opJob?.cancel()
        _op.value = TvFileOpState.Working(label)
        opJob = scope.launch {
            try {
                val result = session.withClient(
                    device = device,
                    timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                    onAuthPrompt = {},
                ) { client -> block(client) }
                onSuccess(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e.message ?: "unexpected error")
            } finally {
                _op.value = TvFileOpState.Idle
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun copyUriToTemp(uri: Uri): Pair<File, String> {
        val name = TvFiles.sanitizeFileName(queryDisplayName(uri) ?: "file")
        val temp = File(cacheDir, "up_${System.currentTimeMillis()}")
        val input = contentResolver.openInputStream(uri) ?: throw IOException("The picked file couldn't be opened.")
        try {
            input.use { source ->
                FileOutputStream(temp).use { target ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        copied += read
                        if (copied > TvFiles.MAX_DOWNLOAD_BYTES) {
                            throw IOException("That file is larger than 2 GB.")
                        }
                        target.write(buffer, 0, read)
                    }
                }
            }
            if (temp.length() <= 0L) throw IOException("The picked file is empty.")
        } catch (e: Exception) {
            runCatching { temp.delete() }
            throw e
        }
        return temp to name
    }

    private fun saveDownload(source: File, name: String): String {
        val mime = mimeTypeOf(name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Smart TV Remote")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("The phone's Downloads folder is unavailable.")
            try {
                val out = contentResolver.openOutputStream(uri) ?: error("Couldn't open Downloads.")
                out.use { target -> FileInputStream(source).use { input -> input.copyTo(target) } }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { contentResolver.delete(uri, null, null) }
                throw e
            }
            return "Downloads/Smart TV Remote/$name"
        }
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val dir = File(base, "Smart TV Remote").apply { mkdirs() }
        val target = File(dir, name)
        FileInputStream(source).use { input -> FileOutputStream(target).use { out -> input.copyTo(out) } }
        return target.absolutePath
    }

    private fun mimeTypeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private companion object {
        const val LIST_TIMEOUT_MS = 20_000L
        const val TEXT_TIMEOUT_MS = 30_000L
        const val TRANSFER_TIMEOUT_MS = 300_000L
    }
}
