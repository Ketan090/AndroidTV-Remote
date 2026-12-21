package com.smarttvremote.app.data

/**
 * An app the TV's launcher reports as launchable, discovered over the TV's
 * debugging bridge (ADB). [component] is the launcher activity component
 * (`package/activity`) used to start it.
 */
data class TvApp(
    val packageName: String,
    val component: String,
    val label: String,
)

/**
 * Parses `cmd package query-activities --brief` output.
 *
 * The TV's launcher activities are queried for both the TV (LEANBACK_LAUNCHER)
 * and the regular LAUNCHER category; the TV category wins when a package is in
 * both. The result is sorted by display name.
 */
object TvAppParser {

    private val COMPONENT_LINE = Regex("""^\s+([A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)*)/([A-Za-z0-9_.$]+)\s*$""")

    fun parse(leanbackOutput: String, launcherOutput: String = ""): List<TvApp> {
        val components = LinkedHashMap<String, String>()
        for (output in listOf(leanbackOutput, launcherOutput)) {
            for (line in output.lineSequence()) {
                val match = COMPONENT_LINE.matchEntire(line) ?: continue
                val packageName = match.groupValues[1]
                val activity = match.groupValues[2]
                if (activity.isBlank()) continue
                components.putIfAbsent(packageName, "$packageName/$activity")
            }
        }
        return components.map { (packageName, component) ->
            TvApp(
                packageName = packageName,
                component = component,
                label = TvAppLabels.labelFor(packageName),
            )
        }.sortedWith(
            compareBy<TvApp, String>(String.CASE_INSENSITIVE_ORDER) { it.label }
                .thenBy { it.packageName },
        )
    }
}

/**
 * Human names for the apps people actually launch on a TV. The Remote Service
 * has no app-label API and shell commands only expose package/activity names,
 * so common TV packages are mapped here; anything unknown gets a readable name
 * derived from its package name instead of being hidden.
 */
object TvAppLabels {

    private val KNOWN: Map<String, String> = mapOf(
        // Google / Android TV system
        "com.android.tv.settings" to "Settings",
        "com.android.settings" to "Settings",
        "com.google.android.settings" to "Settings",
        "com.android.vending" to "Play Store",
        "com.google.android.videos" to "Google TV",
        "com.google.android.videos.tv" to "Google TV",
        "com.google.android.katniss" to "Google Assistant",
        "com.google.android.apps.tv.launcherx" to "Google TV Launcher",
        "com.google.android.leanbacklauncher" to "Android TV Launcher",
        "com.google.android.tvlauncher" to "Android TV Launcher",
        "com.google.android.tv" to "Live Channels",
        "com.android.tv" to "Live TV",
        "com.android.documentsui" to "Files",
        "com.google.android.apps.nbu.files" to "Files by Google",
        "com.google.android.play.games" to "Google Play Games",
        "com.google.android.apps.tachyon" to "Google Meet",
        "com.google.android.apps.mediashell" to "Media Shell",
        "com.google.android.marvin.talkback" to "TalkBack",
        "com.google.android.gms" to "Google Play services",
        "com.google.android.webview" to "Android System WebView",
        "com.google.android.backdrop" to "Backdrop",
        "com.google.android.apps.tv.dreamx" to "Backdrop",
        "com.google.android.tv.remote.service" to "Android TV Remote Service",

        // Streaming
        "com.google.android.youtube.tv" to "YouTube",
        "com.google.android.youtube.tvmusic" to "YouTube Music",
        "com.google.android.youtube.tvkids" to "YouTube Kids",
        "com.google.android.youtube.tvunplugged" to "YouTube TV",
        "com.netflix.ninja" to "Netflix",
        "com.amazon.amazonvideo.livingroom" to "Prime Video",
        "com.disney.disneyplus" to "Disney+",
        "com.disney.disneyplus.androidtv" to "Disney+",
        "com.wbd.stream" to "Max",
        "com.hbo.hbonow" to "HBO Max",
        "com.hulu.livingroomplus" to "Hulu",
        "com.plexapp.android" to "Plex",
        "tv.twitch.android.app" to "Twitch",
        "com.spotify.tv.android" to "Spotify",
        "com.apple.atve.androidtv.appletv" to "Apple TV",
        "com.discoveryplus.tv.android" to "Discovery+",
        "in.startv.hotstar" to "JioHotstar",
        "com.graymatrix.did" to "ZEE5",
        "com.sonyliv" to "SonyLIV",
        "com.ottplay.ottplay" to "OTTplay",
        "com.mxtech.videoplayer.ad" to "MX Player",
        "com.mxtech.videoplayer.pro" to "MX Player Pro",
        "org.xbmc.kodi" to "Kodi",
        "org.videolan.vlc" to "VLC",
        "org.smarttube.stable" to "SmartTube",
        "org.smarttube.beta" to "SmartTube Beta",
        "com.teamsmart.videomanager.tv" to "SmartTube (legacy)",
        "com.tubitv" to "Tubi",
        "com.cbs.ott" to "Paramount+",
        "com.peacocktv.peacockandroid" to "Peacock",
        "com.crunchyroll.crunchyroid" to "Crunchyroll",
        "tv.pluto.android" to "Pluto TV",
        "com.pluto.tv" to "Pluto TV",
        "com.haystack.android" to "Haystack News",
        "com.stremio.one" to "Stremio",
        "org.jellyfin.androidtv" to "Jellyfin",
        "tv.emby.embyatv" to "Emby",
        "com.esaba.downloader" to "Downloader",
        "com.ionitech.airscreen" to "AirScreen",
        "com.airscreen.airplay" to "AirScreen",

        // Browsers / utilities / casting
        "com.android.chrome" to "Chrome",
        "com.brave.browser" to "Brave",
        "org.mozilla.tv.firefox" to "Firefox",
        "com.tcl.browser" to "TCL Browser",
        "com.internet.tvbrowser" to "TV Bro",
        "tv.openbrowser.debug" to "Open Browser",
        "com.cxinventor.file.explorer" to "File Explorer",
        "org.localsend.localsend_app" to "LocalSend",
        "org.kde.kdeconnect_tp" to "KDE Connect",
        "dev.dworks.apps.anexplorer.pro" to "AnExplorer",
        "com.wuliang.xapkinstaller" to "XAPK Installer",
        "com.twindesk.android" to "Twindesk",
        "com.kunkunsoft.gamepadforvr" to "Gamepad for VR",
        "com.airtame.client" to "AirTame",

        // TV vendor / preinstalled apps
        "com.realtek.airplay2" to "AirPlay",
        "com.realtek.tv" to "Realtek TV",
        "com.apps.usbmediaplayer" to "USB Media Player",
        "com.apps.function.audiolink" to "Audio Link",
        "com.apps.swiftnav" to "SwiftNav",
        "com.apps.tvmanager" to "TV Manager",
        "com.apps.ota" to "OTA Update",
        "com.apps.biz.ds" to "Biz DS",
        "com.apps.biz.mt" to "Biz MT",
        "com.apps.mk.sk" to "MK SK",
        "com.mk.tv.gallery" to "Gallery",
        "com.mk.tv.caption" to "Caption Settings",
        "com.rz.night.player" to "Night Player",
        "com.creative.fastscreen.tv" to "Fast Screen",
        "com.kapron.ap.aicamview.tv" to "AICamView",
        "com.oversea.aslauncher" to "AS Launcher",
        "com.spocky.projengmenu" to "Projector Menu",
        "com.wolf.google.lm" to "Wolf LM",
        "app.cricfy.tv" to "CricFy TV",
        "app.netmirror.newtv" to "NetMirror",
        "com.pro.cricztv" to "Cricz TV",
        "com.aospstudio.tvsearch" to "TV Search",
        "app.revanced.android.gms" to "ReVanced MicroG",
        "com.realsil.ota" to "Realtek OTA",
        "org.cosinus.launchertv" to "Cosinus Launcher",
    )

    private val GENERIC_SEGMENTS = setOf(
        "com", "org", "net", "app", "apps", "tv", "android", "androidtv", "io", "in", "me", "co",
        "dev", "project", "studio", "mobile", "phone", "client", "stable", "debug", "pro", "free",
        "ad", "hd", "ui", "main", "activity", "activities", "launcher", "release", "beta", "alpha",
        "official", "new", "ap",
    )

    private val ACRONYMS = setOf(
        "tv", "usb", "hdmi", "hdr", "ai", "vr", "ar", "vpn", "iptv", "mx", "ott", "fm", "dj", "pdf",
        "qr", "gps", "led", "lcd", "ota", "uk", "us", "gms", "sk", "ds", "mt", "lm",
    )

    fun labelFor(packageName: String): String =
        KNOWN[packageName] ?: prettify(packageName)

    /** Best-effort readable name for an unmapped package such as `com.vendor.foo`. */
    fun prettify(packageName: String): String {
        val segments = packageName.split('.').filter { it.isNotBlank() }
        if (segments.isEmpty()) return packageName
        val last = segments.lastIndex
        val meaningful = segments.filterIndexed { index, segment ->
            index == last || segment.lowercase() !in GENERIC_SEGMENTS
        }
        val words = meaningful.flatMap { it.split('_') }.filter { it.isNotBlank() }
        if (words.isEmpty()) return packageName
        return words.joinToString(" ") { word ->
            if (word.lowercase() in ACRONYMS) word.uppercase()
            else word.replaceFirstChar { char -> if (char.isLowerCase()) char.titlecase() else char.toString() }
        }.take(48)
    }
}
