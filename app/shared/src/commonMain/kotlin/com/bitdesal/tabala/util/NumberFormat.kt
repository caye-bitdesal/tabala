package com.bitdesal.tabala.util

import com.bitdesal.tabala.model.enums.PreferredLocale

private const val GROUP_SIZE = 3

/** Formats a display value without converting integer counts to floating point. */
object NumberFormat {
    fun format(value: Number, locale: PreferredLocale): String {
        val raw = value.toString()
        val sign = if (raw.startsWith('-')) "-" else ""
        val unsigned = raw.removePrefix("-")
        if (unsigned == "Infinity") return "${sign}∞"
        if (unsigned == "NaN") return unsigned

        // Kotlin targets use different thresholds for switching to scientific notation.
        val normalized = unsigned.lowercase()
        val mantissa = normalized.substringBefore('e')
        val exponent = normalized.substringAfter('e', "0").toInt()
        val digits = mantissa.replace(".", "")
        val point = mantissa.substringBefore('.').length + exponent
        val (whole, fraction) = when {
            point <= 0 -> "0" to "0".repeat(-point) + digits
            point >= digits.length -> digits.padEnd(point, '0') to ""
            else -> digits.take(point) to digits.drop(point)
        }
        return sign + formatUnsigned(whole, fraction.trimEnd('0'), locale)
    }

    internal fun formatUnsigned(whole: String, fraction: String, locale: PreferredLocale): String = buildString {
        val english = locale == PreferredLocale.EN
        // es-ES starts grouping at five digits, whereas ca-ES-valencia and en-GB group four.
        val group = locale != PreferredLocale.ES || whole.length > GROUP_SIZE + 1
        whole.forEachIndexed { index, digit ->
            if (group && index > 0 && (whole.length - index) % GROUP_SIZE == 0) {
                append(if (english) ',' else '.')
            }
            append(digit)
        }
        if (fraction.isNotEmpty()) {
            append(if (english) '.' else ',')
            append(fraction)
        }
    }
}
