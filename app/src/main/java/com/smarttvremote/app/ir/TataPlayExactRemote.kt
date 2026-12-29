package com.smarttvremote.app.ir

/**
 * Hit regions for the exact Tata Play remote photograph that ships as
 * `drawable-nodpi/tataplay_remote_exact.png` (824 x 1464 px HD photo,
 * white background removed).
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
    const val LED_X = 414f
    const val LED_Y = 77.5f
    const val LED_RADIUS = 14.5f

    /**
     * Visible remote body inside the 824 x 1464 cutout (alpha bounds of
     * `tataplay_remote_exact.png`: x 184..641, y 30..1391). The surrounding
     * pixels are transparent padding, so centring and sizing use these bounds
     * to place the actual remote at the centre of the screen.
     */
    const val CONTENT_LEFT = 184f
    const val CONTENT_RIGHT = 641f
    const val CONTENT_TOP = 30f
    const val CONTENT_BOTTOM = 1391f

    /** Margin left on every side of the visible remote in Exact mode. */
    const val FIT_MARGIN_FRACTION = 0.06f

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
            cx = 306f, cy = 126f, rx = 40f, ry = 42.5f,
            unavailableMessage = "TV power is not in the verified Tata Play code set. Use the red Power key for the set-top box.",
        ),
        TataPlayHotspot(
            id = "av",
            label = "AV",
            key = null,
            cx = 412.5f, cy = 128.5f, rx = 33f, ry = 35.5f,
            unavailableMessage = "AV input is not in the verified Tata Play code set.",
        ),
        TataPlayHotspot("power", "Power", TataPlayKey.POWER, 513.5f, 124.5f, 40f, 42.5f),
        TataPlayHotspot("on_demand", "On Demand", TataPlayKey.ON_DEMAND, 337.5f, 208.5f, 51.5f, 32f),
        TataPlayHotspot("settings", "Settings", TataPlayKey.SETTINGS, 487f, 207.5f, 53f, 32f),
        TataPlayHotspot("guide", "Guide", TataPlayKey.GUIDE, 291f, 290f, 53f, 30f),
        TataPlayHotspot("tv", "TV", TataPlayKey.TV, 412f, 278.5f, 31.5f, 33.5f),
        TataPlayHotspot("apps", "Apps", TataPlayKey.APPS, 530f, 286.5f, 53f, 30f),
        TataPlayHotspot("fav", "Favourite", TataPlayKey.FAVOURITE, 317.5f, 369f, 38f, 40.5f),
        TataPlayHotspot("home", "Home", TataPlayKey.HOME, 415.5f, 358f, 45f, 28f),
        TataPlayHotspot("info", "Info", TataPlayKey.INFO, 503.5f, 368f, 38f, 40.5f),
        TataPlayHotspot("up", "Up", TataPlayKey.UP, 413.5f, 437.5f, 43f, 32f),
        TataPlayHotspot("left", "Left", TataPlayKey.LEFT, 329f, 524.5f, 33f, 47.5f),
        TataPlayHotspot("ok", "OK", TataPlayKey.OK, 413.5f, 522f, 46.5f, 47.5f),
        TataPlayHotspot("right", "Right", TataPlayKey.RIGHT, 500f, 523.5f, 33f, 47.5f),
        TataPlayHotspot("down", "Down", TataPlayKey.DOWN, 413.5f, 608.5f, 43f, 32f),
        TataPlayHotspot("vol_up", "Volume +", TataPlayKey.VOLUME_UP, 257.5f, 468.5f, 35f, 49.5f),
        TataPlayHotspot("vol_down", "Volume -", TataPlayKey.VOLUME_DOWN, 259f, 567f, 35f, 47.5f),
        TataPlayHotspot("ch_up", "Channel +", TataPlayKey.CHANNEL_UP, 566.5f, 466.5f, 31.5f, 49.5f),
        TataPlayHotspot("ch_down", "Channel -", TataPlayKey.CHANNEL_DOWN, 566.5f, 565.5f, 31.5f, 47.5f),
        TataPlayHotspot("mute", "Mute", TataPlayKey.MUTE, 305.5f, 660.5f, 40f, 39f),
        TataPlayHotspot("back", "Back", TataPlayKey.BACK, 415f, 674f, 56.5f, 30f),
        TataPlayHotspot("help", "Help", TataPlayKey.HELP, 518f, 657.5f, 38f, 39f),
        TataPlayHotspot("red", "Red", TataPlayKey.RED, 288.5f, 764.5f, 28f, 30f),
        TataPlayHotspot("green", "Green", TataPlayKey.GREEN, 371.5f, 789f, 28f, 30f),
        TataPlayHotspot("yellow", "Yellow", TataPlayKey.YELLOW, 454.5f, 788.5f, 28f, 30f),
        TataPlayHotspot("blue", "Blue", TataPlayKey.BLUE, 538f, 763f, 28f, 30f),
        TataPlayHotspot("digit_1", "1", TataPlayKey.DIGIT_1, 317f, 882.5f, 35f, 37f),
        TataPlayHotspot("digit_2", "2", TataPlayKey.DIGIT_2, 418f, 882f, 35f, 37f),
        TataPlayHotspot("digit_3", "3", TataPlayKey.DIGIT_3, 517.5f, 881.5f, 35f, 37f),
        TataPlayHotspot("digit_4", "4", TataPlayKey.DIGIT_4, 316.5f, 986.5f, 35f, 37f),
        TataPlayHotspot("digit_5", "5", TataPlayKey.DIGIT_5, 418f, 986f, 35f, 37f),
        TataPlayHotspot("digit_6", "6", TataPlayKey.DIGIT_6, 517.5f, 985.5f, 35f, 37f),
        TataPlayHotspot("digit_7", "7", TataPlayKey.DIGIT_7, 316.5f, 1085.5f, 35f, 37f),
        TataPlayHotspot("digit_8", "8", TataPlayKey.DIGIT_8, 418f, 1085f, 35f, 37f),
        TataPlayHotspot("digit_9", "9", TataPlayKey.DIGIT_9, 517.5f, 1084.5f, 35f, 37f),
        TataPlayHotspot("digit_0", "0", TataPlayKey.DIGIT_0, 417.5f, 1183.5f, 35f, 37f),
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
     * The photograph keeps its own aspect ratio, is scaled to fit entirely
     * inside the viewport with a small margin on every side, and the visible
     * remote body ([CONTENT_LEFT]..[CONTENT_RIGHT], [CONTENT_TOP]..[CONTENT_BOTTOM])
     * is centred both horizontally and vertically. Nothing is stretched or
     * scrolled; the transparent padding of the cutout may extend past the
     * screen edge on narrow phones while the remote body itself stays fully
     * visible. Coordinates are in the same unit as the inputs (the UI passes
     * dp, the tests pass pixels), so [x]/[y] map photo pixels onto the screen.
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
            fun fitCentered(viewportWidth: Float, viewportHeight: Float): Placement {
                val contentWidth = CONTENT_RIGHT - CONTENT_LEFT
                val contentHeight = CONTENT_BOTTOM - CONTENT_TOP
                val availableWidth = viewportWidth * (1f - 2f * FIT_MARGIN_FRACTION)
                val availableHeight = viewportHeight * (1f - 2f * FIT_MARGIN_FRACTION)
                val scale = minOf(availableWidth / contentWidth, availableHeight / contentHeight)
                val width = IMAGE_WIDTH * scale
                val height = IMAGE_HEIGHT * scale
                val contentCenterX = (CONTENT_LEFT + CONTENT_RIGHT) / 2f
                val contentCenterY = (CONTENT_TOP + CONTENT_BOTTOM) / 2f
                return Placement(
                    scale = scale,
                    offsetX = viewportWidth / 2f - contentCenterX * scale,
                    offsetY = viewportHeight / 2f - contentCenterY * scale,
                    width = width,
                    height = height,
                )
            }
        }
    }
}
