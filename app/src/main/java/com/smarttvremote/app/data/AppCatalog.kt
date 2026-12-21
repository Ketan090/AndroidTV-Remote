package com.smarttvremote.app.data

/**
 * Quick-launch entries for the Apps screen.
 *
 * Android TV Remote Service has no "list installed apps" API. The protocol only
 * offers `RemoteAppLinkLaunchRequest`, which asks the TV to open a URI. The
 * launcher on the TV decides how to handle it, so an entry can fail if the app
 * is not installed or if its launcher does not accept the URI; the TV reports
 * that through `RemoteError` and the app shows the real failure.
 *
 * Links follow the conventions used by the Home Assistant Android TV Remote
 * integration and the apps' documented Android TV deep links.
 */
data class LaunchableApp(
    val id: String,
    val name: String,
    val packageName: String,
    val deepLink: String,
    val category: AppCategory,
    val note: String = "",
) {
    /** Android's Play Store / TV launcher fallback for the package. */
    val marketLaunchLink: String get() = "market://launch?id=$packageName"
}

enum class AppCategory(val label: String) {
    VIDEO("Video"),
    MUSIC("Music"),
    LIVE("Live TV"),
}

object AppCatalog {

    val apps: List<LaunchableApp> = listOf(
        LaunchableApp(
            id = "youtube",
            name = "YouTube",
            packageName = "com.google.android.youtube.tv",
            deepLink = "https://www.youtube.com",
            category = AppCategory.VIDEO,
        ),
        LaunchableApp(
            id = "netflix",
            name = "Netflix",
            packageName = "com.netflix.ninja",
            deepLink = "netflix://",
            category = AppCategory.VIDEO,
        ),
        LaunchableApp(
            id = "prime_video",
            name = "Prime Video",
            packageName = "com.amazon.amazonvideo.livingroom",
            deepLink = "https://app.primevideo.com",
            category = AppCategory.VIDEO,
        ),
        LaunchableApp(
            id = "disney_plus",
            name = "Disney+",
            packageName = "com.disney.disneyplus",
            deepLink = "https://www.disneyplus.com",
            category = AppCategory.VIDEO,
        ),
        LaunchableApp(
            id = "plex",
            name = "Plex",
            packageName = "com.plexapp.android",
            deepLink = "plex://",
            category = AppCategory.VIDEO,
        ),
        LaunchableApp(
            id = "twitch",
            name = "Twitch",
            packageName = "tv.twitch.android.app",
            deepLink = "twitch://home",
            category = AppCategory.VIDEO,
        ),
        LaunchableApp(
            id = "spotify",
            name = "Spotify",
            packageName = "com.spotify.tv.android",
            deepLink = "spotify://",
            category = AppCategory.MUSIC,
        ),
        LaunchableApp(
            id = "youtube_music",
            name = "YouTube Music",
            packageName = "com.google.android.youtube.tvmusic",
            deepLink = "https://music.youtube.com",
            category = AppCategory.MUSIC,
        ),
        LaunchableApp(
            id = "kodi",
            name = "Kodi",
            packageName = "org.xbmc.kodi",
            deepLink = "market://launch?id=org.xbmc.kodi",
            category = AppCategory.VIDEO,
            note = "Kodi publishes no public TV deep link; opens its store page / launcher entry.",
        ),
        LaunchableApp(
            id = "vlc",
            name = "VLC",
            packageName = "org.videolan.vlc",
            deepLink = "market://launch?id=org.videolan.vlc",
            category = AppCategory.VIDEO,
            note = "Opens VLC's launcher entry rather than a specific screen.",
        ),
        LaunchableApp(
            id = "live_channels",
            name = "Live Channels",
            packageName = "com.google.android.tv",
            deepLink = "market://launch?id=com.google.android.tv",
            category = AppCategory.LIVE,
            note = "Opens the system Live Channels app where installed.",
        ),
    )

    val categories: List<AppCategory> = AppCategory.entries
}
