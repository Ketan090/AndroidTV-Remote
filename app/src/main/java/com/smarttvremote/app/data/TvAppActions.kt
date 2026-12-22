package com.smarttvremote.app.data

/** Result of an app-management operation performed on the TV. */
data class TvAppOpResult(val ok: Boolean, val message: String)

/**
 * Pure helpers for installing and uninstalling apps through the TV's debugging
 * bridge (ADB). Command shapes and output parsing live here so they can be
 * unit tested without a TV.
 */
object TvAppActions {

    /**
     * Packages that must never be removed: uninstalling a launcher, the remote
     * service or the system settings would leave the TV hard to control.
     */
    val PROTECTED_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.tv.settings",
        "com.android.settings",
        "com.google.android.settings",
        "com.google.android.tv.remote.service",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.leanbacklauncher",
        "com.google.android.tvlauncher",
        "com.google.android.gms",
    )

    private val FAILURE_RE = Regex("""Failure \[([A-Z0-9_]+)(?::\s*([^\]]*))?]""")

    fun isProtectedPackage(packageName: String): Boolean =
        packageName == "android" ||
            packageName in PROTECTED_PACKAGES ||
            packageName.startsWith("com.android.systemui") ||
            packageName.startsWith("com.google.android.tv.remote.service")

    fun canUninstall(packageName: String): Boolean =
        AppShortcuts.isValidPackage(packageName) && !isProtectedPackage(packageName)

    fun uninstallCommand(packageName: String): String = "pm uninstall --user 0 $packageName"

    fun installCommand(remotePath: String): String = "pm install -r $remotePath"

    fun remoteInstallPath(stampMs: Long): String = "/data/local/tmp/stvr_install_$stampMs.apk"

    fun parseInstallResult(output: String): TvAppOpResult {
        val text = output.trim()
        if (text.lineSequence().any { it.trim() == "Success" }) {
            return TvAppOpResult(true, "Installed on the TV")
        }
        val failure = FAILURE_RE.find(text)
        val code = failure?.groupValues?.getOrNull(1).orEmpty()
        val reason = when {
            code.startsWith("INSTALL_FAILED_ALREADY_EXISTS") ->
                "That app is already installed on the TV."
            code.startsWith("INSTALL_FAILED_VERSION_DOWNGRADE") ->
                "A newer version is already installed on the TV."
            code.startsWith("INSTALL_FAILED_UPDATE_INCOMPATIBLE") ||
                code.startsWith("INSTALL_FAILED_SHARED_USER_INCOMPATIBLE") ->
                "The APK is signed with a different key than the installed app. Uninstall the old one first."
            code.startsWith("INSTALL_FAILED_INSUFFICIENT_STORAGE") ->
                "There isn't enough storage on the TV for this APK."
            code.startsWith("INSTALL_FAILED_INVALID_APK") || code.startsWith("INSTALL_PARSE_FAILED") ->
                "The TV couldn't read this file as a valid APK."
            code.startsWith("INSTALL_FAILED_USER_RESTRICTED") ||
                code.startsWith("INSTALL_FAILED_VERIFICATION") ->
                "The TV blocked this install. Allow installs from unknown sources on the TV and try again."
            code.startsWith("INSTALL_FAILED_NO_MATCHING_ABIS") ->
                "This APK isn't built for the TV's processor."
            code.startsWith("INSTALL_FAILED_OLDER_SDK") ->
                "This APK needs a newer Android version than the TV has."
            code == "INSTALL_FAILED_INTERNAL_ERROR" ->
                "The TV hit an internal error while installing the APK."
            else -> null
        }
        val fallback = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(160)
        return TvAppOpResult(false, reason ?: fallback ?: "The TV didn't install the APK.")
    }

    fun parseUninstallResult(output: String, label: String): TvAppOpResult {
        val text = output.trim()
        if (text.lineSequence().any { it.trim() == "Success" }) {
            return TvAppOpResult(true, "Uninstalled $label from the TV")
        }
        val failure = FAILURE_RE.find(text)
        val code = failure?.groupValues?.getOrNull(1).orEmpty()
        val reason = when {
            code.startsWith("DELETE_FAILED_DEVICE_POLICY_MANAGER") ->
                "The TV's device policy doesn't allow uninstalling $label."
            code.startsWith("DELETE_FAILED_OWNER_BLOCKED") ->
                "$label is locked by the TV's device owner."
            code.startsWith("DELETE_FAILED") || text.contains("not installed for", ignoreCase = true) ->
                "The TV didn't allow uninstalling $label. System apps and protected apps can't be removed."
            else -> null
        }
        val fallback = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }?.take(160)
        return TvAppOpResult(false, reason ?: fallback ?: "The TV didn't uninstall $label.")
    }
}
