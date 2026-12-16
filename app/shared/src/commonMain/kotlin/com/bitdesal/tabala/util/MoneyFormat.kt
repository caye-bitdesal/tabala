package com.bitdesal.tabala.util

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.enums.PreferredLocale

private const val FRACTION_DIGITS = 2

object MoneyFormat {
    /** Keep the exact cent digits even when the signed amount cannot be safely negated. */
    fun format(money: MoneyCents, locale: PreferredLocale): String {
        val sign = if (money.cents < 0L) "-" else ""
        val digits = money.cents.toString().removePrefix("-").padStart(FRACTION_DIGITS + 1, '0')
        val amount = NumberFormat.formatUnsigned(
            whole = digits.dropLast(FRACTION_DIGITS),
            fraction = digits.takeLast(FRACTION_DIGITS),
            locale = locale,
        )
        return when (locale) {
            PreferredLocale.CA, PreferredLocale.ES -> "$sign$amount €"
            PreferredLocale.EN -> "${sign}€$amount"
        }
    }
}
