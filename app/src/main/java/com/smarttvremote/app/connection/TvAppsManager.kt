package com.smarttvremote.app.connection

import com.smarttvremote.app.data.PairedDevice
import com.smarttvremote.app.data.TvApp
import com.smarttvremote.app.data.TvAppParser
import com.smarttvremote.app.network.AdbClient
import com.smarttvremote.app.network.AdbException
import com.smarttvremote.app.network.AdbFailure
import com.smarttvremote.app.network.AdbConnectionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** State of the on-demand "every app on the TV" list read over ADB. */
sealed interface TvAppsState {
    data object Idle : TvAppsState
    data class Loading(val deviceId: String, val waitingForApproval: Boolean) : TvAppsState
    data class Loaded(val deviceId: String, val apps: List<TvApp>) : TvAppsState
    data class Error(val deviceId: String, val message: String) : TvAppsState
}

/** TV settings panels that can be opened directly over the debugging bridge. */
enum class TvSettingsTarget(val label: String) {
    WIFI("Wi-Fi"),
    BLUETOOTH("Bluetooth"),
}

/**
 * Reads the TV's launcher list and starts apps through the TV's debugging
 * bridge (ADB on port 5555).
 *
 * Android TV's Remote Service has no app-list message, so this is the only
 * way to show the real installed apps without installing anything on the TV.
 * It reuses the paired TLS client identity as the ADB key through a shared
 * [AdbSession]: the first time the TV shows an "Allow USB debugging?" dialog,
 * the user ticks "Always allow from this computer", and later commands reuse
 * the same authenticated connection instead of asking again.
 */
class TvAppsManager(
    private val session: AdbConnectionManager,
    private val scope: CoroutineScope,
) {

    private val _state = MutableStateFlow<TvAppsState>(TvAppsState.Idle)
    val state: StateFlow<TvAppsState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var launchJob: Job? = null
    private var settingsJob: Job? = null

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
        launchJob?.cancel()
        launchJob = scope.launch {
            try {
                val outcome = session.withClient(
                    device = device,
                    timeoutMs = LAUNCH_TIMEOUT_MS,
                    onAuthPrompt = onWaitingForApproval,
                ) { client ->
                    launchWithShell(client, app)
                }
                onResult(outcome.ok, outcome.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AdbException) {
                val prefix = if (e.failure == AdbFailure.UNREACHABLE) "" else "Couldn't open ${app.label}: "
                onResult(false, prefix + (e.message ?: "the TV didn't answer."))
            } catch (e: Exception) {
                onResult(false, "Couldn't open ${app.label}: ${e.message ?: "unexpected error"}")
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
        settingsJob?.cancel()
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
        val LEANBACK_QUERY =
            "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER"
        val LAUNCHER_QUERY =
            "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER"
        val SAFE_COMPONENT = Regex("^[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+$")
    }
}
