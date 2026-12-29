package com.smarttvremote.app.connection

import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.OpenableColumns
import com.smarttvremote.app.data.AppShortcuts
import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.TvApp
import com.smarttvremote.app.data.TvAppActions
import com.smarttvremote.app.data.TvAppParser
import com.smarttvremote.app.data.TvFiles
import com.smarttvremote.app.data.TvIconBundle
import com.smarttvremote.app.network.AdbClient
import com.smarttvremote.app.network.AdbConnectionManager
import com.smarttvremote.app.network.AdbException
import com.smarttvremote.app.network.AdbFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/** State of the on-demand "every app on the TV" list read over ADB. */
sealed interface TvAppsState {
    data object Idle : TvAppsState
    data class Loading(val deviceId: String, val waitingForApproval: Boolean) : TvAppsState
    data class Loaded(val deviceId: String, val apps: List<TvApp>) : TvAppsState
    data class Error(val deviceId: String, val message: String) : TvAppsState
}

/** Progress of installing an APK from the phone on the TV over ADB. */
/** Real launcher icons already resolved for the current TV app list. */
data class TvIconProgress(val loaded: Int, val total: Int)

sealed interface ApkInstallState {
    data object Idle : ApkInstallState
    data class Preparing(val name: String) : ApkInstallState
    data class WaitingForApproval(val name: String) : ApkInstallState
    /** [progress] is the fraction of the APK already sent; 1.0 means `pm install` is running. */
    data class Installing(val name: String, val progress: Float) : ApkInstallState
}

/** TV settings panels that can be opened directly over the debugging bridge. */
enum class TvSettingsTarget(val label: String) {
    WIFI("Wi-Fi"),
    BLUETOOTH("Bluetooth"),
}

/**
 * Reads the TV's launcher list, starts and uninstalls apps, installs an APK
 * from the phone and opens settings panels through the TV's debugging bridge
 * (ADB on port 5555).
 *
 * Android TV's Remote Service has no app-list or app-management messages, so
 * this is the only way to show and manage the real installed apps without
 * installing anything on the TV. Every operation goes through the shared
 * [AdbConnectionManager], so the TV only authorizes the phone's persistent ADB
 * key once.
 */
class TvAppsManager(
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
    private val context: Context,
    private val installWorkDir: File,
) {
    private val contentResolver: ContentResolver = context.contentResolver
    private val packageManager: PackageManager = context.packageManager
    private val iconCacheDir: File = File(context.cacheDir, "tv-app-icons")
    private val apkTempDir: File = File(context.cacheDir, "tv-icon-apk")

    private val _icons = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    /** Real launcher icons from the TV, keyed by package name. */
    val icons: StateFlow<Map<String, Bitmap>> = _icons.asStateFlow()

    private val _iconProgress = MutableStateFlow<TvIconProgress?>(null)
    /** How many of the selected TV's app icons have loaded so far, or null when idle. */
    val iconProgress: StateFlow<TvIconProgress?> = _iconProgress.asStateFlow()
    private var iconsJob: Job? = null
    @Volatile
    private var extractorPushedFor: String? = null

    private val _state = MutableStateFlow<TvAppsState>(TvAppsState.Idle)
    val state: StateFlow<TvAppsState> = _state.asStateFlow()

    private val _installState = MutableStateFlow<ApkInstallState>(ApkInstallState.Idle)
    val installState: StateFlow<ApkInstallState> = _installState.asStateFlow()

    private val _uninstallingPackages = MutableStateFlow<Set<String>>(emptySet())
    val uninstallingPackages: StateFlow<Set<String>> = _uninstallingPackages.asStateFlow()

    private var loadJob: Job? = null
    private var launchJob: Job? = null
    private var settingsJob: Job? = null
    private var installJob: Job? = null
    private val uninstallJobs = mutableMapOf<String, Job>()

    fun load(device: PairedDevice) {
        if (loadJob?.isActive == true) return
        _state.value = TvAppsState.Loading(device.id, waitingForApproval = false)
        loadJob = scope.launch {
            try {
                val apps = session.withClient(
                    device = device,
                    onAuthPrompt = {
                        _state.value = TvAppsState.Loading(device.id, waitingForApproval = true)
                    },
                ) { client ->
                    val leanback = client.shell(LEANBACK_QUERY)
                    val launcher = client.shell(LAUNCHER_QUERY)
                    TvAppParser.parse(leanback, launcher)
                }
                if (apps.isEmpty()) {
                    _state.value = TvAppsState.Error(
                        device.id,
                        "The TV's launcher didn't report any apps. Make sure the TV is fully awake and try again.",
                    )
                } else {
                    // Show cached icons together with the list so revisiting
                    // the screen paints names and icons in the same frame.
                    val cached = withContext(Dispatchers.IO) {
                        apps.mapNotNull { app -> readCachedIcon(app.packageName)?.let { app.packageName to it } }
                    }
                    if (cached.isNotEmpty()) _icons.update { it + cached }
                    _state.value = TvAppsState.Loaded(device.id, apps)
                }
            } catch (e: CancellationException) {
                if ((_state.value as? TvAppsState.Loading)?.deviceId == device.id) {
                    _state.value = TvAppsState.Idle
                }
                throw e
            } catch (e: AdbException) {
                _state.value = TvAppsState.Error(device.id, e.message ?: "Couldn't read the app list from the TV.")
            } catch (e: Exception) {
                _state.value = TvAppsState.Error(
                    device.id,
                    "Couldn't read the app list from the TV: ${e.message ?: "unexpected error"}",
                )
            }
        }
    }

    /**
     * Loads the real launcher icon of each app on the TV.
     *
     * Cached PNGs for this TV's apps are applied first (no bridge traffic),
     * then missing icons are rendered on the TV itself by a tiny dex helper
     * run with `app_process` from `/data/local/tmp` (nothing is installed) and
     * pulled in one small bundle. If that helper can't run on a particular TV
     * build, the original per-APK pull is used as a fallback. Apps whose icon
     * still can't be read keep the honest monogram instead of a fake icon.
     */
    fun loadIcons(device: PairedDevice, apps: List<TvApp>) {
        if (iconsJob?.isActive == true) return
        if (apps.isEmpty()) return
        iconsJob = scope.launch {
            try {
                val packages = apps.map { it.packageName }.distinct().filter { SAFE_PACKAGE.matches(it) }
                if (packages.isEmpty()) return@launch
                val cached = withContext(Dispatchers.IO) {
                    packages.mapNotNull { pkg ->
                        if (_icons.value.containsKey(pkg)) null
                        else readCachedIcon(pkg)?.let { pkg to it }
                    }.toMap()
                }
                if (cached.isNotEmpty()) _icons.update { it + cached }
                updateProgress(packages)

                val missing = packages.filter { it !in _icons.value }
                if (missing.isEmpty()) return@launch

                val fromTv = runCatching { extractIconsOnTv(device, missing) }.getOrNull().orEmpty()
                if (fromTv.isNotEmpty()) {
                    _icons.update { it + fromTv }
                    updateProgress(packages)
                    // Partial results are expected (a few apps can hide their
                    // icon). Leave the rest as monograms rather than pulling
                    // hundreds of megabytes of APKs one by one.
                    return@launch
                }

                // Legacy fallback: pull the APK and render its icon on the phone.
                for (pkg in missing) {
                    if (!isActive) break
                    val loaded = loadRemoteIcon(device, pkg) ?: continue
                    _icons.update { it + (pkg to loaded) }
                    updateProgress(packages)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Individual icon failures fall back to the monogram.
            } finally {
                _iconProgress.value = null
            }
        }
    }

    private fun updateProgress(packages: List<String>) {
        val loadedNow = _icons.value
        val loaded = packages.count { it in loadedNow }
        _iconProgress.value = if (loaded < packages.size) TvIconProgress(loaded, packages.size) else null
    }

    fun cancelIconLoad() {
        iconsJob?.cancel()
        iconsJob = null
        _iconProgress.value = null
    }

    /**
     * Renders icons on the TV with the shell helper and returns the ones that
     * could be decoded, already written to the on-phone cache.
     */
    private suspend fun extractIconsOnTv(
        device: PairedDevice,
        packages: List<String>,
    ): Map<String, Bitmap>? {
        val dex = withContext(Dispatchers.IO) {
            runCatching { context.assets.open(EXTRACTOR_ASSET).use { it.readBytes() } }.getOrNull()
        } ?: return null
        if (dex.isEmpty()) return null
        return session.withClient(
            device = device,
            timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
            onAuthPrompt = {},
        ) { client ->
            if (extractorPushedFor != device.id) {
                client.shell("mkdir -p $TMP_DIR", timeoutMs = 5_000L)
                client.push(
                    source = ByteArrayInputStream(dex),
                    length = dex.size.toLong(),
                    remotePath = "$TMP_DIR/tv_icon_extractor.dex",
                    timeoutMs = 30_000L,
                )
                extractorPushedFor = device.id
            }
            val results = LinkedHashMap<String, Bitmap>()
            for (batch in packages.chunked(EXTRACT_BATCH)) {
                val outFile = "$TMP_DIR/icons_${System.nanoTime()}.stvi"
                val names = batch.joinToString(" ") { TvFiles.shellQuote(it) }
                val command =
                    "CLASSPATH=$TMP_DIR/tv_icon_extractor.dex app_process /system/bin " +
                        "$EXTRACTOR_CLASS ${TvFiles.shellQuote(outFile)} $ICON_SIZE $names"
                val output = client.shell(command, timeoutMs = EXTRACT_TIMEOUT_MS)
                if (!output.contains("DONE ")) {
                    runCatching { client.shell("rm -f $outFile", timeoutMs = 5_000L) }
                    continue
                }
                val out = ByteArrayOutputStream()
                client.pull(outFile, out, timeoutMs = ICON_PULL_TIMEOUT_MS)
                runCatching { client.shell("rm -f $outFile", timeoutMs = 5_000L) }
                val bundle = TvIconBundle.parse(out.toByteArray())
                for ((pkg, png) in bundle) {
                    val bitmap = withContext(Dispatchers.IO) { decodeAndCacheIcon(pkg, png) } ?: continue
                    results[pkg] = bitmap
                }
            }
            if (results.isEmpty()) {
                // Helper didn't run (missing dex, app_process blocked, ...):
                // retry the push on the next visit instead of staying stuck on
                // the slow fallback.
                extractorPushedFor = null
            }
            results
        }
    }

    private fun decodeAndCacheIcon(pkg: String, png: ByteArray): Bitmap? {
        val options = android.graphics.BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = runCatching {
            android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size, options)
        }.getOrNull() ?: return null
        runCatching {
            iconCacheDir.mkdirs()
            FileOutputStream(File(iconCacheDir, cacheName(pkg))).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }
        return bitmap
    }

    private fun readCachedIcon(pkg: String): Bitmap? = runCatching {
        val file = File(iconCacheDir, cacheName(pkg))
        if (!file.isFile || file.length() <= 0L) return@runCatching null
        android.graphics.BitmapFactory.decodeFile(file.absolutePath)
    }.getOrNull()

    private suspend fun loadRemoteIcon(device: PairedDevice, pkg: String): Bitmap? {
        if (!SAFE_PACKAGE.matches(pkg)) return null
        val apk = File(apkTempDir.apply { mkdirs() }, "icon_${System.currentTimeMillis()}.apk")
        try {
            val pulled = session.withClient(
                device = device,
                timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                onAuthPrompt = {},
            ) { client ->
                val pathOutput = client.shell("pm path $pkg", timeoutMs = 15_000L)
                val apkPath = TvFiles.parseApkPath(pathOutput) ?: return@withClient false
                val size = client.shell("stat -c %s ${TvFiles.shellQuote(apkPath)} 2>/dev/null", timeoutMs = 10_000L)
                    .trim().lineSequence().mapNotNull { it.toLongOrNull() }.firstOrNull() ?: -1L
                if (size in 0..MAX_ICON_APK_BYTES) {
                    FileOutputStream(apk).use { out ->
                        client.pull(remotePath = apkPath, sink = out, totalBytes = size, timeoutMs = ICON_PULL_TIMEOUT_MS)
                    }
                    true
                } else {
                    false
                }
            }
            if (!pulled) return null
            val bitmap = withContext(Dispatchers.IO) { extractIcon(apk) } ?: return null
            withContext(Dispatchers.IO) {
                runCatching {
                    iconCacheDir.mkdirs()
                    FileOutputStream(File(iconCacheDir, cacheName(pkg))).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            }
            return bitmap
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { apk.delete() }
        }
    }

    private fun extractIcon(apk: File): Bitmap? = runCatching {
        val info = packageManager.getPackageArchiveInfo(apk.absolutePath, 0)?.applicationInfo
            ?: return@runCatching null
        info.sourceDir = apk.absolutePath
        info.publicSourceDir = apk.absolutePath
        val drawable = info.loadIcon(packageManager) ?: return@runCatching null
        return@runCatching renderIcon(drawable)
    }.getOrNull()

    private fun renderIcon(drawable: Drawable): Bitmap {
        val bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    private fun cacheName(pkg: String): String =
        pkg.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".png"

    fun cancelLoad() {
        loadJob?.cancel()
        loadJob = null
        if (_state.value is TvAppsState.Loading) _state.value = TvAppsState.Idle
    }

    fun launch(
        device: PairedDevice,
        app: TvApp,
        onWaitingForApproval: () -> Unit = {},
        onResult: (Boolean, String) -> Unit,
    ) {
        runLaunch(
            device = device,
            label = app.label,
            onWaitingForApproval = onWaitingForApproval,
            onResult = onResult,
        ) { client -> launchWithShell(client, app) }
    }

    /**
     * Opens an app by package name (used by the four custom shortcut buttons
     * beside the Power button). Works without knowing the launcher activity.
     */
    fun launchPackage(
        device: PairedDevice,
        packageName: String,
        label: String,
        onWaitingForApproval: () -> Unit = {},
        onResult: (Boolean, String) -> Unit,
    ) {
        if (!AppShortcuts.isValidPackage(packageName)) {
            onResult(false, "That app shortcut isn't a valid package name.")
            return
        }
        runLaunch(
            device = device,
            label = label,
            onWaitingForApproval = onWaitingForApproval,
            onResult = onResult,
        ) { client -> launchPackageWithShell(client, packageName, label) }
    }

    private fun runLaunch(
        device: PairedDevice,
        label: String,
        onWaitingForApproval: () -> Unit,
        onResult: (Boolean, String) -> Unit,
        block: (AdbClient) -> LaunchOutcome,
    ) {
        // Ignore repeated presses while a launch is already running. Cancelling
        // a launch that is waiting for the TV's approval dialog would close the
        // socket and make the TV show a fresh dialog.
        if (launchJob?.isActive == true) return
        launchJob = scope.launch {
            try {
                val outcome = session.withClient(
                    device = device,
                    timeoutMs = LAUNCH_TIMEOUT_MS,
                    onAuthPrompt = onWaitingForApproval,
                ) { client -> block(client) }
                onResult(outcome.ok, outcome.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                val prefix = if (e.failure == AdbFailure.UNREACHABLE) "" else "Couldn't open $label: "
                onResult(false, prefix + (e.message ?: "the TV didn't answer."))
            } catch (e: Exception) {
                onResult(false, "Couldn't open $label: ${e.message ?: "unexpected error"}")
            }
        }
    }

    /**
     * Opens the TV's Wi-Fi or Bluetooth settings panel.
     *
     * The Remote Service protocol has no settings-launch message, so this uses
     * the same debugging bridge as the app list. Standard Android TV settings
     * actions are tried first, followed by the panels used by Google TV and
     * Realtek-based Android TV builds.
     */
    fun openSettings(
        device: PairedDevice,
        target: TvSettingsTarget,
        onWaitingForApproval: () -> Unit,
        onResult: (Boolean, String) -> Unit,
    ) {
        if (settingsJob?.isActive == true) return
        settingsJob = scope.launch {
            try {
                val outcome = session.withClient(
                    device = device,
                    timeoutMs = LAUNCH_TIMEOUT_MS,
                    onAuthPrompt = onWaitingForApproval,
                ) { client ->
                    openSettingsWithShell(client, target)
                }
                onResult(outcome.ok, outcome.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                val prefix = if (e.failure == AdbFailure.UNREACHABLE) "" else "Couldn't open ${target.label} settings: "
                onResult(false, prefix + (e.message ?: "the TV didn't answer."))
            } catch (e: Exception) {
                onResult(false, "Couldn't open ${target.label} settings: ${e.message ?: "unexpected error"}")
            }
        }
    }

    fun cancelSettings() {
        settingsJob?.cancel()
        settingsJob = null
    }

    /**
     * Uninstalls [app] for the current TV user (`pm uninstall --user 0`).
     * Protected system packages are refused before anything is sent.
     */
    fun uninstall(
        device: PairedDevice,
        app: TvApp,
        onWaitingForApproval: () -> Unit = {},
        onResult: (Boolean, String) -> Unit,
    ) {
        if (!TvAppActions.canUninstall(app.packageName)) {
            onResult(false, "$app.label is part of the TV's system software and can't be removed.")
            return
        }
        if (app.packageName in _uninstallingPackages.value) return
        _uninstallingPackages.update { it + app.packageName }
        val job = scope.launch {
            try {
                val output = session.withClient(
                    device = device,
                    timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                    onAuthPrompt = onWaitingForApproval,
                ) { client ->
                    client.shell(
                        TvAppActions.uninstallCommand(app.packageName),
                        timeoutMs = UNINSTALL_TIMEOUT_MS,
                    )
                }
                val parsed = TvAppActions.parseUninstallResult(output, app.label)
                if (parsed.ok) {
                    _state.update { current ->
                        if (current is TvAppsState.Loaded && current.deviceId == device.id) {
                            current.copy(apps = current.apps.filterNot { it.packageName == app.packageName })
                        } else {
                            current
                        }
                    }
                }
                onResult(parsed.ok, parsed.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                val prefix = if (e.failure == AdbFailure.UNREACHABLE) "" else "Couldn't uninstall ${app.label}: "
                onResult(false, prefix + (e.message ?: "the TV didn't answer."))
            } catch (e: Exception) {
                onResult(false, "Couldn't uninstall ${app.label}: ${e.message ?: "unexpected error"}")
            } finally {
                _uninstallingPackages.update { it - app.packageName }
                uninstallJobs.remove(app.packageName)
            }
        }
        uninstallJobs[app.packageName] = job
    }

    fun cancelUninstalls() {
        uninstallJobs.values.forEach { it.cancel() }
        uninstallJobs.clear()
        _uninstallingPackages.value = emptySet()
    }

    /**
     * Copies the APK picked on the phone to the TV (`sync:` push) and installs
     * it with `pm install -r`, reporting real transfer progress. The temporary
     * file on the TV is removed afterwards.
     */
    fun installApk(
        device: PairedDevice,
        uri: Uri,
        onWaitingForApproval: () -> Unit = {},
        onResult: (Boolean, String) -> Unit,
    ) {
        if (installJob?.isActive == true) return
        _installState.value = ApkInstallState.Preparing("APK")
        installJob = scope.launch {
            var workFile: File? = null
            try {
                val prepared = withContext(Dispatchers.IO) { prepareApk(uri) }
                workFile = prepared.file
                val name = prepared.name
                _installState.value = ApkInstallState.Preparing(name)
                val remotePath = TvAppActions.remoteInstallPath(System.currentTimeMillis())
                val output = session.withClient(
                    device = device,
                    timeoutMs = AdbClient.AUTH_TIMEOUT_MS,
                    onAuthPrompt = {
                        _installState.value = ApkInstallState.WaitingForApproval(name)
                        onWaitingForApproval()
                    },
                ) { client ->
                    _installState.value = ApkInstallState.Installing(name, 0f)
                    FileInputStream(prepared.file).use { stream ->
                        client.push(
                            source = stream,
                            length = prepared.file.length(),
                            remotePath = remotePath,
                            onProgress = { progress ->
                                _installState.value = ApkInstallState.Installing(name, progress)
                            },
                        )
                    }
                    _installState.value = ApkInstallState.Installing(name, 1f)
                    val installOutput = client.shell(
                        TvAppActions.installCommand(remotePath),
                        timeoutMs = INSTALL_TIMEOUT_MS,
                    )
                    runCatching { client.shell("rm -f $remotePath", timeoutMs = 10_000L) }
                    installOutput
                }
                val parsed = TvAppActions.parseInstallResult(output)
                val message = if (parsed.ok) {
                    "Installed $name on the TV"
                } else {
                    "Couldn't install $name: ${parsed.message}"
                }
                onResult(parsed.ok, message)
                if (parsed.ok) load(device)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                val prefix = if (e.failure == AdbFailure.UNREACHABLE) "" else "Couldn't install the APK: "
                onResult(false, prefix + (e.message ?: "the TV didn't answer."))
            } catch (e: Exception) {
                onResult(false, "Couldn't install the APK: ${e.message ?: "unexpected error"}")
            } finally {
                runCatching { workFile?.delete() }
                _installState.value = ApkInstallState.Idle
            }
        }
    }

    fun cancelInstall() {
        installJob?.cancel()
        installJob = null
        _installState.value = ApkInstallState.Idle
    }

    private data class PreparedApk(val file: File, val name: String)

    private fun prepareApk(uri: Uri): PreparedApk {
        val name = queryDisplayName(uri)?.takeIf { it.isNotBlank() } ?: "app.apk"
        if (!installWorkDir.exists() && !installWorkDir.mkdirs()) {
            throw IOException("Couldn't create a temporary folder for the APK.")
        }
        val file = File(installWorkDir, "upload_${System.currentTimeMillis()}.apk")
        val input = contentResolver.openInputStream(uri)
            ?: throw IOException("The picked file couldn't be opened.")
        try {
            input.use { source ->
                FileOutputStream(file).use { target ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        copied += read
                        if (copied > MAX_APK_BYTES) {
                            throw IOException("That file is larger than 2 GB, which isn't supported.")
                        }
                        target.write(buffer, 0, read)
                    }
                }
            }
            if (file.length() <= 0L) throw IOException("The picked file is empty.")
        } catch (e: Exception) {
            runCatching { file.delete() }
            throw e
        }
        return PreparedApk(file, name)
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

    private fun openSettingsWithShell(client: AdbClient, target: TvSettingsTarget): LaunchOutcome {
        val commands = when (target) {
            TvSettingsTarget.WIFI -> listOf(
                "am start -a android.settings.WIFI_SETTINGS",
                "am start -a android.settings.panel.action.INTERNET_CONNECTIVITY",
                "am start -n com.android.tv.settings/.connectivity.NetworkActivity",
            )

            TvSettingsTarget.BLUETOOTH -> listOf(
                "am start -a android.settings.BLUETOOTH_SETTINGS",
                "am start -n com.android.tv.settings/com.realtek.tv.settings.activity.BluetoothActivity",
                "am start -n com.android.tv.settings/.accessories.AddAccessoryActivity -a com.google.android.intent.action.CONNECT_INPUT",
            )
        }
        var lastOutput = ""
        for (command in commands) {
            val output = runCatching { client.shell(command) }.getOrDefault("")
            if (isSettingsStartSuccess(output)) {
                return LaunchOutcome(true, "Opened ${target.label} settings on the TV")
            }
            if (output.isNotBlank()) lastOutput = output
        }
        val detail = firstProblemLine(lastOutput)
        return LaunchOutcome(false, detail ?: "The TV didn't open ${target.label} settings.")
    }

    private fun isSettingsStartSuccess(output: String): Boolean =
        output.contains("Starting: Intent") &&
            !output.contains("Error: Activity not started") &&
            !output.contains("unable to resolve Intent") &&
            !output.contains("Permission Denial")

    private data class LaunchOutcome(val ok: Boolean, val message: String)

    private fun launchWithShell(client: AdbClient, app: TvApp): LaunchOutcome {
        if (!SAFE_COMPONENT.matches(app.component)) {
            return LaunchOutcome(false, "That app has an unusual launcher name, so it wasn't started.")
        }
        val startOutput = runCatching { client.shell("am start -n ${app.component}") }.getOrDefault("")
        if (isStartSuccess(startOutput)) {
            return LaunchOutcome(true, "Opening ${app.label} on the TV")
        }
        // Some launchers only resolve through the package/category form.
        val monkeyCategories = listOf(
            "android.intent.category.LEANBACK_LAUNCHER",
            "android.intent.category.LAUNCHER",
        )
        var lastOutput = startOutput
        for (category in monkeyCategories) {
            val output = runCatching {
                client.shell("monkey -p ${app.packageName} -c $category 1")
            }.getOrDefault("")
            if (isMonkeySuccess(output)) {
                return LaunchOutcome(true, "Opening ${app.label} on the TV")
            }
            if (output.isNotBlank()) lastOutput = output
        }
        val detail = firstProblemLine(startOutput) ?: firstProblemLine(lastOutput)
        return LaunchOutcome(false, detail ?: "The TV didn't open ${app.label}.")
    }

    private fun launchPackageWithShell(client: AdbClient, packageName: String, label: String): LaunchOutcome {
        val categories = listOf(
            "android.intent.category.LEANBACK_LAUNCHER",
            "android.intent.category.LAUNCHER",
        )
        var lastOutput = ""
        for (category in categories) {
            val output = runCatching {
                client.shell("monkey -p $packageName -c $category 1")
            }.getOrDefault("")
            if (isMonkeySuccess(output)) {
                return LaunchOutcome(true, "Opening $label on the TV")
            }
            if (output.isNotBlank()) lastOutput = output
        }
        if (lastOutput.contains("No activities found", ignoreCase = true)) {
            return LaunchOutcome(false, "$label isn't installed on the TV, or it has no launcher.")
        }
        val detail = firstProblemLine(lastOutput)
        return LaunchOutcome(false, detail ?: "$label isn't installed on the TV, or it has no launcher.")
    }

    private fun isStartSuccess(output: String): Boolean =
        output.contains("Starting: Intent") ||
            output.contains("Warning: Activity not started")

    private fun isMonkeySuccess(output: String): Boolean =
        output.contains("Events injected") && !output.contains("No activities found")

    private fun firstProblemLine(output: String): String? =
        output.lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                line.isNotEmpty() && (
                    line.startsWith("Error", ignoreCase = true) ||
                        line.contains("Exception") ||
                        line.contains("does not exist") ||
                        line.contains("No activities found") ||
                        line.contains("Permission Denial")
                    )
            }
            ?.take(180)

    private companion object {
        const val LAUNCH_TIMEOUT_MS = 25_000L
        const val UNINSTALL_TIMEOUT_MS = 60_000L
        const val INSTALL_TIMEOUT_MS = 180_000L
        const val MAX_APK_BYTES = 2L * 1024L * 1024L * 1024L
        val LEANBACK_QUERY =
            "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER"
        val LAUNCHER_QUERY =
            "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER"
        val SAFE_COMPONENT = Regex("^[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+$")
        val SAFE_PACKAGE = Regex("^[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+$")
        const val MAX_ICON_APK_BYTES = 300L * 1024L * 1024L
        const val ICON_PULL_TIMEOUT_MS = 120_000L
        const val ICON_SIZE = 96
        const val TMP_DIR = "/data/local/tmp/smarttvremote"
        const val EXTRACTOR_ASSET = "tv_icon_extractor.dex"
        const val EXTRACTOR_CLASS = "com.smarttvremote.iconx.TvIconExtractor"
        const val EXTRACT_TIMEOUT_MS = 60_000L
        const val EXTRACT_BATCH = 40
    }
}
