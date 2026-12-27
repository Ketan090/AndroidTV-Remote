package com.smarttvremote.app.di

import android.content.Context
import android.os.Build
import com.smarttvremote.app.BuildConfig
import com.smarttvremote.app.connection.ConnectionManager
import com.smarttvremote.app.connection.TvAppsManager
import com.smarttvremote.app.connection.TvFileManager
import com.smarttvremote.app.connection.TvBrightnessManager
import com.smarttvremote.app.connection.TvNowPlayingManager
import com.smarttvremote.app.connection.TvScreenRecorder
import com.smarttvremote.app.connection.TvScreenViewer
import com.smarttvremote.app.data.DeviceRepository
import com.smarttvremote.app.ir.IrRemoteController
import com.smarttvremote.app.network.DiscoveryManager
import com.smarttvremote.app.network.AdbConnectionManager
import com.smarttvremote.app.network.SubnetScanner
import com.smarttvremote.app.security.AdbIdentityStore
import com.smarttvremote.app.security.IdentityVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual dependency graph. The app is small enough that a DI framework would
 * add size without removing any real complexity.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val repository = DeviceRepository(appContext)
    val vault = IdentityVault(appContext)
    val connection = ConnectionManager(
        context = appContext,
        repository = repository,
        vault = vault,
        scope = scope,
        clientVersion = BuildConfig.VERSION_NAME,
    )
    val discovery = DiscoveryManager(appContext, scope)
    val scanner = SubnetScanner(appContext)

    /** Local phone-IR remote for Tata Play / Tata Sky HD set-top boxes. */
    val irRemote = IrRemoteController(appContext)

    /**
     * Name shown on the TV while pairing. Emulator model names are noisy, so
     * they fall back to a neutral label.
     */
    val phoneName: String = Build.MODEL
        .takeIf { it.isNotBlank() && !it.startsWith("sdk_") && !it.equals("unknown", true) }
        ?: "Android phone"

    private val adbKeyComment = "smarttvremote@" + phoneName.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private val onAdbApproved: (String) -> Unit = { deviceId ->
        scope.launch {
            repository.updateSettings { it.copy(adbApprovedDeviceId = deviceId) }
        }
    }

    /** Persistent ADB key pair, generated once and kept separate from TLS identities. */
    private val adbIdentityStore = AdbIdentityStore(appContext)

    /**
     * Single shared ADB connection for the app list, settings shortcuts and
     * now-playing strip. Keeping one connection and one persistent key means
     * the TV's debugging approval dialog appears at most once.
     */
    val adbConnection = AdbConnectionManager(
        identityStore = adbIdentityStore,
        clientName = phoneName,
        keyComment = adbKeyComment,
        onApproved = onAdbApproved,
    )

    /** Lists, launches, installs and uninstalls the TV's real apps over ADB. */
    val tvApps = TvAppsManager(
        session = adbConnection,
        scope = scope,
        context = appContext,
        installWorkDir = java.io.File(appContext.cacheDir, "tv-install"),
    )

    /** Reads the TV's panel brightness percentage over ADB while connected. */
    val brightness = TvBrightnessManager(
        session = adbConnection,
        scope = scope,
    )

    /** Reads the TV's media session over ADB while the Media tab is open. */
    val nowPlaying = TvNowPlayingManager(
        session = adbConnection,
        scope = scope,
    )

    /** Streams the TV's screen to the phone while the Media preview is open. */
    val tvScreen = TvScreenViewer(
        session = adbConnection,
        scope = scope,
    )

    /** Records the TV screen with the TV's own screenrecord and saves the MP4. */
    val tvRecorder = TvScreenRecorder(
        context = appContext,
        session = adbConnection,
        scope = scope,
    )

    /** Browses, edits, sends and receives files on the TV over ADB. */
    val tvFiles = TvFileManager(
        context = appContext,
        session = adbConnection,
        scope = scope,
    )
}
