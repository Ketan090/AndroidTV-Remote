package com.smarttvremote.app.ir

/**
 * Hit regions for the exact Tata Play remote photograph that ships as
 * `drawable-nodpi/tataplay_remote_exact.png` (450 x 800 px).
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
    const val IMAGE_WIDTH = 450f
    const val IMAGE_HEIGHT = 800f

    /** Red indicator LED above the AV button, matching the physical remote. */
    const val LED_X = 225f
    const val LED_Y = 25f
    const val LED_RADIUS = 8f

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
            cx = 160f, cy = 52f, rx = 24f, ry = 24f,
            unavailableMessage = "TV power is not in the verified Tata Play code set. Use the red Power key for the set-top box.",
        ),
        TataPlayHotspot(
            id = "av",
            label = "AV",
            key = null,
            cx = 224f, cy = 54f, rx = 20f, ry = 20f,
            unavailableMessage = "AV input is not in the verified Tata Play code set.",
        ),
        TataPlayHotspot("power", "Power", TataPlayKey.POWER, 285f, 52f, 24f, 24f),
        TataPlayHotspot("on_demand", "On Demand", TataPlayKey.ON_DEMAND, 179f, 99f, 31f, 18f),
        TataPlayHotspot("settings", "Settings", TataPlayKey.SETTINGS, 269f, 99f, 32f, 18f),
        TataPlayHotspot("guide", "Guide", TataPlayKey.GUIDE, 151f, 145f, 32f, 17f),
        TataPlayHotspot("tv", "TV", TataPlayKey.TV, 224f, 139f, 19f, 19f),
        TataPlayHotspot("apps", "Apps", TataPlayKey.APPS, 295f, 144f, 32f, 17f),
        TataPlayHotspot("fav", "Favourite", TataPlayKey.FAVOURITE, 167f, 190f, 23f, 23f),
        TataPlayHotspot("home", "Home", TataPlayKey.HOME, 226f, 184f, 27f, 16f),
        TataPlayHotspot("info", "Info", TataPlayKey.INFO, 279f, 190f, 23f, 23f),
        TataPlayHotspot("up", "Up", TataPlayKey.UP, 225f, 229f, 26f, 18f),
        TataPlayHotspot("left", "Left", TataPlayKey.LEFT, 174f, 278f, 20f, 27f),
        TataPlayHotspot("ok", "OK", TataPlayKey.OK, 225f, 277f, 28f, 27f),
        TataPlayHotspot("right", "Right", TataPlayKey.RIGHT, 277f, 278f, 20f, 27f),
        TataPlayHotspot("down", "Down", TataPlayKey.DOWN, 225f, 326f, 26f, 18f),
        TataPlayHotspot("vol_up", "Volume +", TataPlayKey.VOLUME_UP, 131f, 246f, 21f, 28f),
        TataPlayHotspot("vol_down", "Volume -", TataPlayKey.VOLUME_DOWN, 132f, 302f, 21f, 27f),
        TataPlayHotspot("ch_up", "Channel +", TataPlayKey.CHANNEL_UP, 317f, 246f, 19f, 28f),
        TataPlayHotspot("ch_down", "Channel -", TataPlayKey.CHANNEL_DOWN, 317f, 302f, 19f, 27f),
        TataPlayHotspot("mute", "Mute", TataPlayKey.MUTE, 160f, 355f, 24f, 22f),
        TataPlayHotspot("back", "Back", TataPlayKey.BACK, 226f, 363f, 34f, 17f),
        TataPlayHotspot("help", "Help", TataPlayKey.HELP, 288f, 354f, 23f, 22f),
        TataPlayHotspot("red", "Red", TataPlayKey.RED, 150f, 414f, 17f, 17f),
        TataPlayHotspot("green", "Green", TataPlayKey.GREEN, 200f, 428f, 17f, 17f),
        TataPlayHotspot("yellow", "Yellow", TataPlayKey.YELLOW, 250f, 428f, 17f, 17f),
        TataPlayHotspot("blue", "Blue", TataPlayKey.BLUE, 300f, 414f, 17f, 17f),
        TataPlayHotspot("digit_1", "1", TataPlayKey.DIGIT_1, 167f, 481f, 21f, 21f),
        TataPlayHotspot("digit_2", "2", TataPlayKey.DIGIT_2, 228f, 481f, 21f, 21f),
        TataPlayHotspot("digit_3", "3", TataPlayKey.DIGIT_3, 288f, 481f, 21f, 21f),
        TataPlayHotspot("digit_4", "4", TataPlayKey.DIGIT_4, 167f, 540f, 21f, 21f),
        TataPlayHotspot("digit_5", "5", TataPlayKey.DIGIT_5, 228f, 540f, 21f, 21f),
        TataPlayHotspot("digit_6", "6", TataPlayKey.DIGIT_6, 288f, 540f, 21f, 21f),
        TataPlayHotspot("digit_7", "7", TataPlayKey.DIGIT_7, 167f, 596f, 21f, 21f),
        TataPlayHotspot("digit_8", "8", TataPlayKey.DIGIT_8, 228f, 596f, 21f, 21f),
        TataPlayHotspot("digit_9", "9", TataPlayKey.DIGIT_9, 288f, 596f, 21f, 21f),
        TataPlayHotspot("digit_0", "0", TataPlayKey.DIGIT_0, 228f, 652f, 21f, 21f),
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
     * The photograph always keeps its own aspect ratio and fills the viewport
     * from the very top edge to the very bottom edge; it is centred
     * horizontally. On a portrait phone the image is a little wider than the
     * screen, so only the photograph's transparent side margins crop. On a wide
     * viewport the whole photograph is shown, centred with side margins.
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
            fun fillHeight(viewportWidth: Float, viewportHeight: Float): Placement {
                val scale = viewportHeight / IMAGE_HEIGHT
                val width = IMAGE_WIDTH * scale
                return Placement(
                    scale = scale,
                    offsetX = (viewportWidth - width) / 2f,
                    offsetY = 0f,
                    width = width,
                    height = viewportHeight,
                )
            }
        }
    }
}
