package com.bitdesal.tabala.util

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.enums.PreferredLocale

@Deprecated("Use MoneyFormat.format with the active locale.")
object MoneyFormatCa {
    fun format(money: MoneyCents): String = MoneyFormat.format(money, PreferredLocale.CA)
}
