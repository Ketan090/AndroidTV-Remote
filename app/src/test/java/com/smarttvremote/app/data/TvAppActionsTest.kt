package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvAppActionsTest {

    @Test
    fun shortcutDefaultsAreSmartTubeOpenBrowserVlcAndNetMirror() {
        assertEquals(
            listOf("org.smarttube.stable", "tv.openbrowser.debug", "org.videolan.vlc", "app.netmirror.newtv"),
            AppShortcuts.DEFAULTS,
        )
        assertEquals(AppShortcuts.DEFAULTS, AppShortcuts.decode(null))
        assertEquals(AppShortcuts.DEFAULTS, AppShortcuts.decode(""))
    }

    @Test
    fun shortcutsAlwaysNormalizeToFourValidPackages() {
        val normalized = AppShortcuts.normalize(listOf("com.netflix.ninja", "not a package"))
        assertEquals(4, normalized.size)
        assertEquals("com.netflix.ninja", normalized[0])
        assertEquals(AppShortcuts.DEFAULTS[1], normalized[1])
        val encoded = AppShortcuts.encode(listOf("com.netflix.ninja"))
        assertEquals(normalized, AppShortcuts.decode(encoded))
        assertEquals(AppShortcuts.DEFAULTS, AppShortcuts.normalize(emptyList()))
    }

    @Test
    fun protectsLauncherSettingsAndRemoteServicePackages() {
        assertFalse(TvAppActions.canUninstall("com.google.android.tv.remote.service"))
        assertFalse(TvAppActions.canUninstall("com.google.android.apps.tv.launcherx"))
        assertFalse(TvAppActions.canUninstall("com.android.tv.settings"))
        assertFalse(TvAppActions.canUninstall("android"))
        assertFalse(TvAppActions.canUninstall("not a package"))
        assertTrue(TvAppActions.canUninstall("org.videolan.vlc"))
        assertTrue(TvAppActions.canUninstall("com.example.bloatware"))
    }

    @Test
    fun buildsSafeInstallAndUninstallCommands() {
        assertEquals("pm uninstall --user 0 org.videolan.vlc", TvAppActions.uninstallCommand("org.videolan.vlc"))
        assertEquals(
            "/data/local/tmp/stvr_install_1234.apk",
            TvAppActions.remoteInstallPath(1234L),
        )
        assertEquals(
            "pm install -r /data/local/tmp/stvr_install_1234.apk",
            TvAppActions.installCommand(TvAppActions.remoteInstallPath(1234L)),
        )
    }

    @Test
    fun parsesPmInstallSuccessAndFailures() {
        assertTrue(TvAppActions.parseInstallResult("Success\n").ok)

        val incompatible = TvAppActions.parseInstallResult(
            "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package com.example.app signatures do not match]",
        )
        assertFalse(incompatible.ok)
        assertTrue(incompatible.message.contains("different key"))

        val invalid = TvAppActions.parseInstallResult("Failure [INSTALL_PARSE_FAILED_NOT_APK: Failed to parse]")
        assertFalse(invalid.ok)
        assertTrue(invalid.message.contains("valid APK"))

        val storage = TvAppActions.parseInstallResult("Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]")
        assertFalse(storage.ok)
        assertTrue(storage.message.contains("storage"))

        val unknown = TvAppActions.parseInstallResult("Something unexpected happened")
        assertFalse(unknown.ok)
        assertEquals("Something unexpected happened", unknown.message)
    }

    @Test
    fun parsesPmUninstallSuccessAndFailures() {
        val success = TvAppActions.parseUninstallResult("Success", "VLC")
        assertTrue(success.ok)
        assertEquals("Uninstalled VLC from the TV", success.message)

        val system = TvAppActions.parseUninstallResult("Failure [DELETE_FAILED_INTERNAL_ERROR]", "YouTube")
        assertFalse(system.ok)
        assertTrue(system.message.contains("System apps"))

        val policy = TvAppActions.parseUninstallResult("Failure [DELETE_FAILED_DEVICE_POLICY_MANAGER]", "YouTube")
        assertFalse(policy.ok)
        assertTrue(policy.message.contains("device policy"))
    }
}
