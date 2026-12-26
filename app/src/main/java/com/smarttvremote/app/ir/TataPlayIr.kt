package com.smarttvremote.app.ir

/**
 * Buttons of the Tata Play / Tata Sky HD set-top box remote.
 *
 * Each [function] is the on-air 8-bit command from the public Tata Sky LIRC
 * config (inverted LIRC wire value) and matches the raw captures of a Tata Sky
 * HD remote. [label] is only UI text.
 */
enum class TataPlayKey(val label: String, val function: Int) {
    POWER("Power", 0x0C),
    MUTE("Mute", 0x0D),
    VOLUME_UP("Volume +", 0x10),
    VOLUME_DOWN("Volume -", 0x11),
    CHANNEL_UP("Channel +", 0x20),
    CHANNEL_DOWN("Channel -", 0x21),
    UP("Up", 0x58),
    DOWN("Down", 0x59),
    LEFT("Left", 0x5A),
    RIGHT("Right", 0x5B),
    OK("OK", 0x5C),
    BACK("Back", 0x83),
    HOME("Home", 0x84),
    GUIDE("Guide", 0xCC),
    INFO("Info", 0xCB),
    HELP("Help", 0x81),
    FAVOURITE("Favourite", 0x3C),
    ON_DEMAND("On Demand", 0x7D),
    TV("TV", 0x80),
    SETTINGS("Settings", 0x7E),
    APPS("Apps", 0xF5),
    PLAN("Plan", 0x0E),
    REWIND("Rewind", 0x3D),
    PLAY_PAUSE("Play / Pause", 0x24),
    FAST_FORWARD("Forward", 0x28),
    RECORD("Record", 0x40),
    RED("Red", 0x6D),
    GREEN("Green", 0x6E),
    YELLOW("Yellow", 0x6F),
    BLUE("Blue", 0x70),
    DIGIT_0("0", 0x00),
    DIGIT_1("1", 0x01),
    DIGIT_2("2", 0x02),
    DIGIT_3("3", 0x03),
    DIGIT_4("4", 0x04),
    DIGIT_5("5", 0x05),
    DIGIT_6("6", 0x06),
    DIGIT_7("7", 0x07),
    DIGIT_8("8", 0x08),
    DIGIT_9("9", 0x09);

    companion object {
        /** Phone keypad order: 1-9, then 0 centred below. */
        val digits: List<TataPlayKey> = listOf(
            DIGIT_1, DIGIT_2, DIGIT_3,
            DIGIT_4, DIGIT_5, DIGIT_6,
            DIGIT_7, DIGIT_8, DIGIT_9,
        )
    }
}

/** Binds a button to the Tata Play wire protocol. */
object TataPlayCodes {
    const val CARRIER_HZ = TataPlayRc6.CARRIER_HZ

    fun pattern(key: TataPlayKey): IntArray = TataPlayRc6.pattern(key.function)

    fun frameBits(key: TataPlayKey): IntArray = TataPlayRc6.frameBits(key.function)
}
