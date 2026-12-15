package com.bitdesal.tabala.util

import com.bitdesal.tabala.api.MoneyCents
import kotlin.math.abs

private const val CENTS_PER_EURO = 100L
private const val GROUP_SIZE = 3
private const val FRACTION_DIGITS = 2
private const val EURO_SUFFIX = " €"

object MoneyFormatCa {

    /**
     * Formats [money] according to Valencian (`ca-ES`) conventions:
     * thousands separated by `.`, decimals separated by `,`, trailing ` €`.
     * Example: `MoneyCents(123450)` -> `"1.234,50 €"`.
     */
    fun format(money: MoneyCents): String {
        val cents = money.cents
        val negative = cents < 0L
        val absCents = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else abs(cents)
        val euros = absCents / CENTS_PER_EURO
        val remainder = absCents % CENTS_PER_EURO

        val groupedEuros = groupThousands(euros.toString())
        val fraction = remainder.toString().padStart(FRACTION_DIGITS, '0')
        val sign = if (negative) "-" else ""
        return "$sign$groupedEuros,$fraction$EURO_SUFFIX"
    }

    private fun groupThousands(digits: String): String {
        if (digits.length <= GROUP_SIZE) return digits
        val result = StringBuilder(digits.length + digits.length / GROUP_SIZE)
        val firstGroupLength = digits.length % GROUP_SIZE
        var index = 0
        if (firstGroupLength > 0) {
            result.append(digits, 0, firstGroupLength)
            index = firstGroupLength
        }
        while (index < digits.length) {
            if (result.isNotEmpty()) {
                result.append('.')
            }
            result.append(digits, index, index + GROUP_SIZE)
            index += GROUP_SIZE
        }
        return result.toString()
    }
}
