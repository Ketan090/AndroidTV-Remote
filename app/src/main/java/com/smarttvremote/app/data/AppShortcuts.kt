package com.smarttvremote.app.data

/**
 * The four quick-launch app slots shown beside the Power button on the
 * remote. They default to SmartTube, Open Browser, VLC and NetMirror and can
 * be changed by long-pressing a button on the remote.
 */
object AppShortcuts {
    const val SLOT_COUNT = 4

    val DEFAULTS: List<String> = listOf(
        "org.smarttube.stable",
        "tv.openbrowser.debug",
        "org.videolan.vlc",
        "app.netmirror.newtv",
    )

    /** Well-known TV packages offered even before the TV's app list is loaded. */
    val CURATED_PACKAGES: List<String> = listOf(
        "org.smarttube.stable",
        "tv.openbrowser.debug",
        "org.videolan.vlc",
        "app.netmirror.newtv",
        "com.google.android.youtube.tv",
        "com.netflix.ninja",
        "com.amazon.amazonvideo.livingroom",
        "com.disney.disneyplus",
        "com.plexapp.android",
        "tv.twitch.android.app",
        "com.spotify.tv.android",
        "com.google.android.youtube.tvmusic",
        "org.xbmc.kodi",
        "com.google.android.tv",
        "com.google.android.videos",
        "com.android.vending",
        "com.google.android.youtube.tvkids",
        "in.startv.hotstar",
        "com.mxtech.videoplayer.ad",
        "org.smarttube.beta",
        "com.stremio.one",
        "org.jellyfin.androidtv",
        "com.esaba.downloader",
        "com.android.chrome",
    )

    private val PACKAGE_RE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

    fun isValidPackage(packageName: String): Boolean =
        packageName.length in 3..255 && PACKAGE_RE.matches(packageName)

    /** Always returns exactly [SLOT_COUNT] valid package names, using defaults for gaps. */
    fun normalize(packages: List<String>): List<String> {
        val valid = packages.map { it.trim() }.filter { isValidPackage(it) }
        return (0 until SLOT_COUNT).map { index ->
            valid.getOrNull(index) ?: DEFAULTS[index]
        }
    }

    fun encode(packages: List<String>): String = normalize(packages).joinToString("\n")

    fun decode(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return DEFAULTS
        return normalize(raw.split('\n'))
    }

    fun labelFor(packageName: String): String = TvAppLabels.labelFor(packageName)
}
