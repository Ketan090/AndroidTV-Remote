package com.smarttvremote.app.data

/** Persisted description of a paired TV. Credentials live separately in the vault. */
data class PairedDevice(
    val id: String,
    val name: String,
    val host: String,
    val controlPort: Int = 6466,
    val model: String = "",
    val vendor: String = "",
    val osVersion: String = "",
    val packageName: String = "",
    val appVersion: String = "",
    val features: Int = 0,
    val pinSha256: String,
    val pairedAt: Long,
    val lastConnectedAt: Long = 0L,
) {
    val subtitle: String
        get() = listOf(vendor, model)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { host }
}

enum class ThemeMode(val wire: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    MATERIAL("material", "Material");

    companion object {
        fun fromWire(value: String?): ThemeMode =
            entries.firstOrNull { it.wire == value } ?: MATERIAL
    }
}

/** Arrangement of the main remote controls. */
enum class RemoteLayout(val wire: String, val label: String) {
    /** D-pad first, volume and brightness pills stacked to its right. */
    STANDARD("standard", "Standard"),

    /** Reference layout: volume left of the D-pad, brightness on the right. */
    EXACT("exact", "Normal");

    companion object {
        fun fromWire(value: String?): RemoteLayout =
            entries.firstOrNull { it.wire == value } ?: EXACT
    }
}

/** How the phone-IR Tata Play remote is shown. Chosen in Settings. */
enum class IrRemoteMode(val wire: String, val label: String) {
    /** Full supplied remote photograph, full screen, with a blinking IR LED. */
    EXACT("exact", "Normal"),

    /** Grouped list of all 40 verified RC6 keys. */
    KEYS("keys", "Keys");

    companion object {
        fun fromWire(value: String?): IrRemoteMode =
            entries.firstOrNull { it.wire == value } ?: EXACT
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.MATERIAL,
    val remoteLayout: RemoteLayout = RemoteLayout.EXACT,
    val irRemoteMode: IrRemoteMode = IrRemoteMode.EXACT,
    val hapticsEnabled: Boolean = true,
    val autoReconnect: Boolean = true,
    val showOtherDevices: Boolean = true,
    /** Paired TV whose ADB debugging key was already approved on the TV. */
    val adbApprovedDeviceId: String = "",
    /** Set once the microphone permission request was answered; avoids nagging on every press. */
    val micPromptDismissed: Boolean = false,
    /** Four quick-launch package names beside the Power button. */
    val customShortcuts: List<String> = AppShortcuts.DEFAULTS,
    /** User-saved channel numbers + names for one-tap IR channel entry. */
    val irChannels: List<IrChannel> = emptyList(),
)
