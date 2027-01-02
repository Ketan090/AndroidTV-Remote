package com.smarttvremote.app.data

import com.smarttvremote.app.ir.TataPlayKey
import org.json.JSONArray
import org.json.JSONObject

/** One saved channel shortcut: the digits to type and the name shown in the list. */
data class IrChannel(
    val number: String,
    val name: String,
)

/**
 * Validation, JSON persistence and digit-to-key mapping for the custom IR
 * channel list. A channel entry is just a 1-4 digit set-top box channel number
 * plus a display name; tapping it sends those digits one after another over
 * the phone's IR LED.
 */
object IrChannels {
    const val MAX_CHANNELS = 50
    const val MAX_DIGITS = 4
    const val MAX_NAME_LENGTH = 40

    private val NUMBER_RE = Regex("^[0-9]{1,$MAX_DIGITS}$")
    private val WHITESPACE_RE = Regex("\\s+")

    fun isValidNumber(raw: String): Boolean = NUMBER_RE.matches(raw)

    fun isValidName(raw: String): Boolean = raw.trim().length in 1..MAX_NAME_LENGTH

    /** Keeps only digits up to [MAX_DIGITS], for live text-field input. */
    fun digitsOnly(raw: String): String =
        raw.filter { it in '0'..'9' }.take(MAX_DIGITS)

    fun cleanName(raw: String): String =
        raw.trim().replace(WHITESPACE_RE, " ").take(MAX_NAME_LENGTH)

    /** Maps one channel digit to its verified Tata Play RC6 key. */
    fun keyForDigit(digit: Char): TataPlayKey? = when (digit) {
        '0' -> TataPlayKey.DIGIT_0
        '1' -> TataPlayKey.DIGIT_1
        '2' -> TataPlayKey.DIGIT_2
        '3' -> TataPlayKey.DIGIT_3
        '4' -> TataPlayKey.DIGIT_4
        '5' -> TataPlayKey.DIGIT_5
        '6' -> TataPlayKey.DIGIT_6
        '7' -> TataPlayKey.DIGIT_7
        '8' -> TataPlayKey.DIGIT_8
        '9' -> TataPlayKey.DIGIT_9
        else -> null
    }

    /** Ordered IR keys for a channel number; empty when the number is invalid. */
    fun keysFor(number: String): List<TataPlayKey> {
        if (!isValidNumber(number)) return emptyList()
        return number.mapNotNull(::keyForDigit)
    }

    /**
     * Full sequence to open a channel on the set-top box: each digit in order
     * followed by OK to confirm and open the tuned channel.
     */
    fun tuneSequenceFor(number: String): List<TataPlayKey> {
        val digits = keysFor(number)
        if (digits.isEmpty()) return emptyList()
        return digits + TataPlayKey.OK
    }

    /** Drops invalid and duplicate entries while keeping the saved order. */
    fun normalize(channels: List<IrChannel>): List<IrChannel> {
        val seen = HashSet<String>()
        return channels.mapNotNull { channel ->
            val number = channel.number.trim()
            val name = cleanName(channel.name)
            if (!isValidNumber(number) || name.isEmpty() || !seen.add(number)) return@mapNotNull null
            IrChannel(number, name)
        }.take(MAX_CHANNELS)
    }

    fun encode(channels: List<IrChannel>): String {
        val array = JSONArray()
        normalize(channels).forEach { channel ->
            array.put(
                JSONObject().apply {
                    put("number", channel.number)
                    put("name", channel.name)
                },
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<IrChannel> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val channels = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                IrChannel(
                    number = item.optString("number"),
                    name = item.optString("name"),
                )
            }
            normalize(channels)
        }.getOrDefault(emptyList())
    }
}
