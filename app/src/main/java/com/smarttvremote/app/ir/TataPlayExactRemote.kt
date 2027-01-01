package com.smarttvremote.app.ir

/**
 * Hit regions for the exact Tata Play remote photograph that ships as
 * `drawable-nodpi/tataplay_remote_exact.png` (the supplied 824 x 1464 px HD
 * photo with its white background removed, original canvas ratio kept).
 *
 * Every tappable region is mapped either to a verified [TataPlayKey] or to an
 * honest "not in the verified code set" notice. Coordinates stay in the
 * photograph's own pixel space so the UI can scale the whole remote to fit any
 * screen without the buttons drifting away from the artwork.
 */
data class TataPlayHotspot(
    val id: String,
    val label: String,
    /** Verified key to send, or null when the physical button has no verified code. */
    val key: TataPlayKey?,
    val cx: Float,
    val cy: Float,
    val rx: Float,
    val ry: Float,
    /** Shown instead of sending IR when [key] is null. */
    val unavailableMessage: String? = null,
) {
    val isAvailable: Boolean get() = key != null
    val isCircle: Boolean get() = rx == ry
}

object TataPlayExactRemote {
    const val IMAGE_WIDTH = 824f
    const val IMAGE_HEIGHT = 1464f

    /** Red indicator LED above the AV button, matching the physical remote. */
    const val LED_X = 406f
    const val LED_Y = 51.5f
    const val LED_RADIUS = 15.5f

    /**
     * Visible remote body inside the 824 x 1464 cutout from the supplied
     * `1000170328.png` photo (alpha bounds of `tataplay_remote_exact.png`:
     * x 158..652, y 0..1462). The surrounding pixels are transparent padding,
     * so centring and sizing use these bounds to place the actual remote at
     * the centre of the screen.
     */
    const val CONTENT_LEFT = 158f
    const val CONTENT_RIGHT = 652f
    const val CONTENT_TOP = 0f
    const val CONTENT_BOTTOM = 1462f

    /**
     * Photograph buttons. The supplied remote also has a top-left TV power key
     * and an AV key; neither has a verified function in the public Tata Play
     * RC6 code set, so they show an explanation instead of guessing a code.
     * Playback / Record / Plan keys do not exist on this remote photo; they
     * remain available in Keys mode.
     */
    val hotspots: List<TataPlayHotspot> = listOf(
        TataPlayHotspot(
            id = "tv_power",
            label = "TV power",
            key = null,
            cx = 290.5f, cy = 104f, rx = 43f, ry = 45.5f,
            unavailableMessage = "TV power is not in the verified Tata Play code set. Use the red Power key for the set-top box.",
        ),
        TataPlayHotspot(
            id = "av",
            label = "AV",
            key = null,
            cx = 404.5f, cy = 106.5f, rx = 35.5f, ry = 38f,
            unavailableMessage = "AV input is not in the verified Tata Play code set.",
        ),
        TataPlayHotspot("power", "Power", TataPlayKey.POWER, 513f, 102f, 43f, 45.5f),
        TataPlayHotspot("on_demand", "On Demand", TataPlayKey.ON_DEMAND, 324.5f, 192.5f, 55.5f, 34.5f),
        TataPlayHotspot("settings", "Settings", TataPlayKey.SETTINGS, 485f, 191f, 57f, 34.5f),
        TataPlayHotspot("guide", "Guide", TataPlayKey.GUIDE, 274.5f, 280f, 57f, 32f),
        TataPlayHotspot("tv", "TV", TataPlayKey.TV, 404.5f, 267.5f, 34f, 36f),
        TataPlayHotspot("apps", "Apps", TataPlayKey.APPS, 531f, 275.5f, 57f, 32f),
        TataPlayHotspot("fav", "Favourite", TataPlayKey.FAVOURITE, 303.5f, 365f, 41f, 43.5f),
        TataPlayHotspot("home", "Home", TataPlayKey.HOME, 408.5f, 353f, 48.5f, 30f),
        TataPlayHotspot("info", "Info", TataPlayKey.INFO, 503f, 363.5f, 41f, 43.5f),
        TataPlayHotspot("up", "Up", TataPlayKey.UP, 406.5f, 438f, 46f, 34.5f),
        TataPlayHotspot("left", "Left", TataPlayKey.LEFT, 316f, 531.5f, 35.5f, 51f),
        TataPlayHotspot("ok", "OK", TataPlayKey.OK, 406.5f, 529f, 50f, 51f),
        TataPlayHotspot("right", "Right", TataPlayKey.RIGHT, 499.5f, 530f, 35.5f, 51f),
        TataPlayHotspot("down", "Down", TataPlayKey.DOWN, 407f, 621.5f, 46f, 34.5f),
        TataPlayHotspot("vol_up", "Volume +", TataPlayKey.VOLUME_UP, 239f, 471.5f, 37.5f, 53f),
        TataPlayHotspot("vol_down", "Volume -", TataPlayKey.VOLUME_DOWN, 241f, 577.5f, 37.5f, 51f),
        TataPlayHotspot("ch_up", "Channel +", TataPlayKey.CHANNEL_UP, 571f, 469f, 34f, 53f),
        TataPlayHotspot("ch_down", "Channel -", TataPlayKey.CHANNEL_DOWN, 571f, 575f, 34f, 51f),
        TataPlayHotspot("mute", "Mute", TataPlayKey.MUTE, 291f, 677.5f, 43f, 42f),
        TataPlayHotspot("back", "Back", TataPlayKey.BACK, 408.5f, 692f, 60.5f, 32f),
        TataPlayHotspot("help", "Help", TataPlayKey.HELP, 519f, 674f, 41f, 42f),
        TataPlayHotspot("red", "Red", TataPlayKey.RED, 273f, 789.5f, 30f, 32f),
        TataPlayHotspot("green", "Green", TataPlayKey.GREEN, 362f, 815.5f, 30f, 32f),
        TataPlayHotspot("yellow", "Yellow", TataPlayKey.YELLOW, 451.5f, 815f, 30f, 32f),
        TataPlayHotspot("blue", "Blue", TataPlayKey.BLUE, 541f, 787f, 30f, 32f),
        TataPlayHotspot("digit_1", "1", TataPlayKey.DIGIT_1, 304f, 916f, 37.5f, 39.5f),
        TataPlayHotspot("digit_2", "2", TataPlayKey.DIGIT_2, 412.5f, 915f, 37.5f, 39.5f),
        TataPlayHotspot("digit_3", "3", TataPlayKey.DIGIT_3, 519f, 914.5f, 37.5f, 39.5f),
        TataPlayHotspot("digit_4", "4", TataPlayKey.DIGIT_4, 303.5f, 1027.5f, 37.5f, 39.5f),
        TataPlayHotspot("digit_5", "5", TataPlayKey.DIGIT_5, 412.5f, 1027f, 37.5f, 39.5f),
        TataPlayHotspot("digit_6", "6", TataPlayKey.DIGIT_6, 519.5f, 1026f, 37.5f, 39.5f),
        TataPlayHotspot("digit_7", "7", TataPlayKey.DIGIT_7, 304f, 1134f, 37.5f, 39.5f),
        TataPlayHotspot("digit_8", "8", TataPlayKey.DIGIT_8, 413f, 1133f, 37.5f, 39.5f),
        TataPlayHotspot("digit_9", "9", TataPlayKey.DIGIT_9, 519.5f, 1132.5f, 37.5f, 39.5f),
        TataPlayHotspot("digit_0", "0", TataPlayKey.DIGIT_0, 412.5f, 1239f, 37.5f, 39.5f),
    )

    /** Keys that have their own button on the supplied remote photograph. */
    val verifiedKeysOnPhoto: Set<TataPlayKey> =
        hotspots.mapNotNull { it.key }.toSet()

    /** Verified keys that only exist in the Keys list because the photo lacks the button. */
    val keysOnlyInList: Set<TataPlayKey> =
        TataPlayKey.entries.toSet() - verifiedKeysOnPhoto

    /**
     * Where the photograph is drawn inside a viewport.
     *
     * The visible remote body ([CONTENT_LEFT]..[CONTENT_RIGHT],
     * [CONTENT_TOP]..[CONTENT_BOTTOM]) keeps its original aspect ratio and is
     * scaled so its length fits the viewport height minus [topInset] at the top
     * and runs to the bottom edge, with the body centred horizontally. Only on
     * an ultra-narrow viewport (narrower than the remote's own width-to-height
     * ratio) is the width used as the limit so no button is ever cut off; in
     * that case the body is centred in the remaining space below [topInset].
     * Nothing is stretched or scrolled; the cutout's transparent padding may
     * extend past the screen edge while the remote body stays fully visible.
     * Coordinates are in the same unit as the inputs (the UI passes dp, the
     * tests pass pixels), so [x]/[y] map photo pixels onto the screen.
     */
    data class Placement(
        val scale: Float,
        val offsetX: Float,
        val offsetY: Float,
        val width: Float,
        val height: Float,
    ) {
        fun x(photoX: Float): Float = offsetX + photoX * scale
        fun y(photoY: Float): Float = offsetY + photoY * scale
        fun extent(photoLength: Float): Float = photoLength * scale

        companion object {
            fun fitLengthCentered(
                viewportWidth: Float,
                viewportHeight: Float,
                topInset: Float = 0f,
            ): Placement {
                val contentWidth = CONTENT_RIGHT - CONTENT_LEFT
                val contentHeight = CONTENT_BOTTOM - CONTENT_TOP
                val inset = topInset.coerceIn(0f, viewportHeight)
                val availableHeight = viewportHeight - inset
                val scale = minOf(availableHeight / contentHeight, viewportWidth / contentWidth)
                val width = IMAGE_WIDTH * scale
                val height = IMAGE_HEIGHT * scale
                val contentCenterX = (CONTENT_LEFT + CONTENT_RIGHT) / 2f
                val contentCenterY = (CONTENT_TOP + CONTENT_BOTTOM) / 2f
                return Placement(
                    scale = scale,
                    offsetX = viewportWidth / 2f - contentCenterX * scale,
                    offsetY = inset + availableHeight / 2f - contentCenterY * scale,
                    width = width,
                    height = height,
                )
            }
        }
    }
}
