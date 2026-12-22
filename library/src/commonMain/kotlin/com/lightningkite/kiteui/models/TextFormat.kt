package com.lightningkite.kiteui.models

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Defines a string transformation, but in a way that text selection can be transformed
 * to match the formatted output.
 *
 * [format] receives only data characters. It may add formatting characters and drop data ones, but must never add a
 * data character, and must keep or drop each data character regardless of what comes after it. Formatting the data
 * of its own output must give that output again. The caret is placed by these rules, and the input's value is read
 * back from the shown text, so breaking them moves the caret to the wrong place or changes the value.
 */
public interface TextFormat {
    /** Returns `true` if [char] is data rather than formatting. */
    public fun isRawData(char: Char): Boolean

    /** Returns the data in [clean] laid out for display. */
    public fun format(clean: String): String

    public companion object {
        /** No-Op formatting */
        public val None: TextFormat = TextFormat(isRawData = { true }, format = { it })

        /** Limits the input to [n] characters, using [String.take]. All characters are allowed.  */
        public fun take(n: Int): TextFormat = TextFormat(isRawData = { true }, format = { it.take(n) })

        private fun numberFormat(allowDecimal: Boolean) =
            TextFormat(isRawData = { it.isDigit() || it == '.' || it == '-' }) { clean ->
                val sign = if (clean.startsWith('-')) "-" else ""
                val digits = clean.filterNot { it == '-' }
                val preDecimal = groupThousands(digits.substringBefore('.'))
                val postDecimal = digits.substringAfter('.', "").filterNot { it == '.' }
                if (allowDecimal && '.' in digits) "$sign$preDecimal.$postDecimal" else "$sign$preDecimal"
            }

        public val Decimal: TextFormat = numberFormat(allowDecimal = true)

        /** Shows a whole number with commas between each group of three digits, keeping a leading '-' and dropping everything from the first '.'. */
        public val Integer: TextFormat = numberFormat(allowDecimal = false)

        public fun number(allowDecimal: Boolean): TextFormat = if (allowDecimal) Decimal else Integer
    }
}

/** Returns a [TextFormat] that uses [isRawData] and [format]. */
public fun TextFormat(isRawData: (Char) -> Boolean, format: (clean: String) -> String): TextFormat = object : TextFormat {
    override fun isRawData(char: Char): Boolean = isRawData(char)
    override fun format(clean: String): String = format(clean)
}

/** Cleans and formats the inputted text, essentially a `map` operation. */
public fun TextFormat.reformat(text: String): String = format(text.filter(::isRawData))

/**
 * Returns [text] laid out by this format, with [selection] moved to stay beside the same data characters.
 *
 * [selection] follows the same convention as [ReformattedWithSelection.selection]. Each end of it lands right after the data
 * character it followed in [text], so it sits before any formatting that comes next.
 */
public fun TextFormat.reformatWithSelection(text: String, selection: IntRange): ReformattedWithSelection {
    val result = reformat(text)
    fun resultIndexOf(textIndex: Int): Int {
        // Claude: formats the text before the index rather than counting its data, so data the format drops
        // (like a '+' in the middle of a phone number) doesn't push the caret along.
        var remaining = format(text.substring(0, textIndex).filter(::isRawData)).count(::isRawData)
        var i = 0
        while (remaining > 0 && i < result.length) if (isRawData(result[i++])) remaining--
        return i
    }
    return ReformattedWithSelection(result, resultIndexOf(selection.first) until resultIndexOf(selection.last + 1))
}

public data class ReformattedWithSelection(val text: String, val selection: IntRange)


public fun Double.toStringNoExponential(): String {
    require(isFinite()) { "Only finite numbers can be written as digits, not $this" }
    // The sign is added last: -0.5 has none in its whole part.
    val magnitude = abs(this)
    val decimals = (10 - magnitude.toLong().toString().length).coerceAtLeast(0)
    val scaled = magnitude * 10.0.pow(decimals)
    // On iOS, roundToLong() changes odd whole numbers above 2^52.
    val rounded = if (scaled.rem(1) == 0.0) scaled.toLong() else scaled.roundToLong()
    val digits = rounded.toString().padStart(decimals + 1, '0')
    val whole = digits.dropLast(decimals)
    val fraction = digits.takeLast(decimals).trimEnd('0')
    val unsigned = if (fraction.isEmpty()) whole else "$whole.$fraction"
    return if (this < 0 && unsigned != "0") "-$unsigned" else unsigned
}

private fun groupThousands(digits: String): String =
    digits.reversed().chunked(3) { it.reversed() }.reversed().joinToString(",")
