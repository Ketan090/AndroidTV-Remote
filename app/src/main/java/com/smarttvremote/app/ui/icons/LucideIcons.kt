package com.smarttvremote.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * A small, dependency-free subset of the Lucide icon set (24×24, 2 px round
 * strokes, ISC licensed). Keeping the paths here gives the app one consistent
 * line-icon language instead of mixing several Material icon styles.
 */
private fun strokeIcon(name: String, vararg paths: String): ImageVector =
    icon(name, filled = false, paths = paths)

private fun filledIcon(name: String, vararg paths: String): ImageVector =
    icon(name, filled = true, paths = paths)

private fun icon(name: String, filled: Boolean, paths: Array<out String>): ImageVector =
    ImageVector.Builder(
        name = "Lucide.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        paths.forEach { data ->
            addPath(
                pathData = addPathNodes(data),
                fill = if (filled) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = if (filled) 1.4f else 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

object Lucide {
    val Camera = strokeIcon(
        "camera",
        "M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z",
        "M12 10a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
    )

    val ArrowLeft = strokeIcon("arrow-left", "M19 12H5", "m12 19-7-7 7-7")
    val ArrowRight = strokeIcon("arrow-right", "M5 12h14", "m12 5 7 7-7 7")
    val ArrowUp = strokeIcon("arrow-up", "m5 12 7-7 7 7", "M12 19V5")
    val ArrowDown = strokeIcon("arrow-down", "M12 5v14", "m19 12-7 7-7-7")
    val Maximize = strokeIcon(
        "maximize",
        "M8 3H5a2 2 0 0 0-2 2v3",
        "M21 8V5a2 2 0 0 0-2-2h-3",
        "M3 16v3a2 2 0 0 0 2 2h3",
        "M16 21h3a2 2 0 0 0 2-2v-3",
    )
    val ChevronRight = strokeIcon("chevron-right", "m9 18 6-6-6-6")
    val ChevronDown = strokeIcon("chevron-down", "m6 9 6 6 6-6")
    val ChevronUp = strokeIcon("chevron-up", "m18 15-6-6-6 6")
    val Check = strokeIcon("check", "M20 6 9 17l-5-5")
    val Close = strokeIcon("x", "M18 6 6 18", "m6 6 12 12")
    val Plus = strokeIcon("plus", "M5 12h14", "M12 5v14")
    val Minus = strokeIcon("minus", "M5 12h14")

    val Power = strokeIcon(
        "power",
        "M12 2v10",
        "M18.4 6.6a9 9 0 1 1-12.77.04",
    )

    val Settings = strokeIcon(
        "settings",
        "M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z",
        "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
    )

    val LogIn = strokeIcon(
        "log-in",
        "M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4",
        "m10 17 5-5-5-5",
        "M15 12H3",
    )

    val Menu = strokeIcon(
        "menu",
        "M4 6h16",
        "M4 12h16",
        "M4 18h16",
    )

    val ChannelList = strokeIcon(
        "list",
        "M3 6h.01",
        "M3 12h.01",
        "M3 18h.01",
        "M8 6h13",
        "M8 12h13",
        "M8 18h13",
    )

    val Input = strokeIcon(
        "input",
        "M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z",
        "M8 12h8",
        "m12 8 4 4-4 4",
    )

    val Wifi = strokeIcon(
        "wifi",
        "M12 20h.01",
        "M2 8.82a15 15 0 0 1 20 0",
        "M5 12.859a10 10 0 0 1 14 0",
        "M8.5 16.429a5 5 0 0 1 7 0",
    )

    val Bluetooth = strokeIcon(
        "bluetooth",
        "m7 7 10 10-5 5V2l5 5L7 17",
    )

    val Keyboard = strokeIcon(
        "keyboard",
        "M10 8h.01",
        "M12 12h.01",
        "M14 8h.01",
        "M16 12h.01",
        "M18 8h.01",
        "M6 8h.01",
        "M7 16h10",
        "M8 12h.01",
        "M2 6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2z",
    )

    val Mic = strokeIcon(
        "mic",
        "M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z",
        "M19 10v2a7 7 0 0 1-14 0v-2",
        "M12 19v3",
    )

    val Music = strokeIcon(
        "music",
        "M9 18V5l12-2v13",
        "M6 15a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
        "M18 13a3 3 0 1 0 0 6 3 3 0 0 0 0-6z",
    )

    val Info = strokeIcon(
        "info",
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
        "M12 16v-4",
        "M12 8h.01",
    )

    val CircleCheck = strokeIcon(
        "circle-check",
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
        "m9 12 2 2 4-4",
    )

    val CircleAlert = strokeIcon(
        "circle-alert",
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
        "M12 8v4",
        "M12 16h.01",
    )

    val Lock = strokeIcon(
        "lock",
        "M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z",
        "M7 11V7a5 5 0 0 1 10 0v4",
    )

    val Home = strokeIcon(
        "house",
        "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
        "M3 10a2 2 0 0 1 .709-1.528l7-5.999a2 2 0 0 1 2.582 0l7 5.999A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
    )

    val Network = strokeIcon(
        "network",
        "M16 16h6v6h-6z",
        "M2 16h6v6H2z",
        "M9 2h6v6H9z",
        "M5 16v-3a1 1 0 0 1 1-1h12a1 1 0 0 1 1 1v3",
        "M12 12V8",
    )

    val LiveTv = strokeIcon(
        "tv-minimal-play",
        "M7 21h10",
        "M2 6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2z",
        "m10 8 5 3-5 3z",
    )

    val Refresh = strokeIcon(
        "refresh-cw",
        "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8",
        "M21 3v5h-5",
        "M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16",
        "M8 16H3v5",
    )

    val Search = strokeIcon(
        "search",
        "M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16z",
        "m21 21-4.3-4.3",
    )

    val Link = strokeIcon(
        "link",
        "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71",
        "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71",
    )

    val OpenInNew = strokeIcon(
        "external-link",
        "M15 3h6v6",
        "M10 14 21 3",
        "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6",
    )

    val Trash = strokeIcon(
        "trash-2",
        "M3 6h18",
        "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6",
        "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2",
        "M10 11v6",
        "M14 11v6",
    )

    val Smartphone = strokeIcon(
        "smartphone",
        "M5 2h14a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z",
        "M12 18h.01",
    )

    val Tv = strokeIcon(
        "tv",
        "M2 9a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2z",
        "m17 2-5 5-5-5",
    )

    val Cast = strokeIcon(
        "cast",
        "M2 8V6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-6",
        "M2 12a9 9 0 0 1 8 8",
        "M2 16a5 5 0 0 1 4 4",
        "M2 20h.01",
    )

    val RadioTower = strokeIcon(
        "radio-tower",
        "M4.9 19.1C1 15.2 1 8.8 4.9 4.9",
        "M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5",
        "M12 10a2 2 0 1 0 0 4 2 2 0 0 0 0-4z",
        "M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5",
        "M19.1 4.9C23 8.8 23 15.1 19.1 19",
    )

    val Apps = strokeIcon(
        "layout-grid",
        "M3 4a1 1 0 0 1 1-1h6a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z",
        "M13 4a1 1 0 0 1 1-1h6a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1h-6a1 1 0 0 1-1-1z",
        "M13 14a1 1 0 0 1 1-1h6a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1h-6a1 1 0 0 1-1-1z",
        "M3 14a1 1 0 0 1 1-1h6a1 1 0 0 1 1 1v6a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z",
    )

    val Backspace = strokeIcon(
        "delete",
        "M10 5a2 2 0 0 0-1.344.519l-6.523 5.875a2 2 0 0 0 0 3.212l6.523 5.875A2 2 0 0 0 10 21h9a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2z",
        "m9 9 6 6",
        "m15 9-6 6",
    )

    val Enter = strokeIcon(
        "corner-down-left",
        "M20 4v7a4 4 0 0 1-4 4H4",
        "m9 10-5 5 5 5",
    )

    val Hand = strokeIcon(
        "pointer",
        "M22 14a8 8 0 0 1-8 8",
        "M18 11V6a2 2 0 0 0-4 0",
        "M14 10V4a2 2 0 0 0-4 0v2",
        "M10 10.5V6a2 2 0 0 0-4 0v8",
        "M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15",
    )

    // Speaker glyphs (Lucide volume-2 / volume-1 / volume-x).
    private const val SPEAKER =
        "M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z"

    val VolumeUp = strokeIcon(
        "volume-2",
        SPEAKER,
        "M16 9a5 5 0 0 1 0 6",
        "M19.364 18.364a9 9 0 0 0 0-12.728",
    )
    val VolumeDown = strokeIcon("volume-1", SPEAKER, "M16 9a5 5 0 0 1 0 6")
    val VolumeOff = strokeIcon("volume-x", SPEAKER, "M22 9l-6 6", "m16 9 6 6")

    val Sun = strokeIcon(
        "sun",
        "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z",
        "M12 2v2",
        "M12 20v2",
        "M4.93 4.93l1.41 1.41",
        "M17.66 17.66l1.41 1.41",
        "M2 12h2",
        "M20 12h2",
        "M6.34 17.66l-1.41 1.41",
        "M19.07 4.93l-1.41 1.41",
    )

    // Solid transport glyphs — the reference playback row uses filled shapes.
    val Rewind = filledIcon("rewind", "M11 19 2 12l9-7z", "M22 19 13 12l9-7z")
    val RotateCcw = strokeIcon("rotate-ccw", "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8", "M3 3v5h5")
    val RotateCw = strokeIcon("rotate-cw", "M21 12a9 9 0 1 1-9-9 9.75 9.75 0 0 1 6.74 2.74L21 8", "M21 3v5h-5")
    val FastForward = filledIcon("fast-forward", "M13 19 22 12l-9-7z", "M2 19 11 12l-9-7z")
    val SkipPrevious = filledIcon("skip-back", "M19 20 9 12l10-8z", "M5 19V5")
    val SkipNext = filledIcon("skip-forward", "M5 4l10 8-10 8z", "M19 5v14")
    val Play = filledIcon("play", "M6 3l14 9-14 9z")
    val Stop = filledIcon(
        "square",
        "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
    )
    val Folder = strokeIcon(
        "folder",
        "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z",
    )
    val FileText = strokeIcon(
        "file-text",
        "M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",
        "M14 2v4a2 2 0 0 0 2 2h4",
        "M10 9H8",
        "M16 13H8",
        "M16 17H8",
    )
    val Pencil = strokeIcon(
        "pencil",
        "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
        "m15 5 4 4",
    )
    val Share = strokeIcon(
        "share",
        "M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8",
        "m16 6-4-4-4 4",
        "M12 2v13",
    )
    val Download = strokeIcon(
        "download",
        "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
        "m7 10 5 5 5-5",
        "M12 15V3",
    )
    val Upload = strokeIcon(
        "upload",
        "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",
        "m17 8-5-5-5 5",
        "M12 3v12",
    )
    val Video = strokeIcon(
        "video",
        "m22 8-6 4 6 4V8Z",
        "M14 6H4a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2z",
    )
    val Record = filledIcon(
        "circle",
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
    )
    val TriangleUp = filledIcon("triangle-up", "M12 6l7 12H5z")
    val TriangleDown = filledIcon("triangle-down", "M12 18 5 6h14z")
}
