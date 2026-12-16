package com.bitdesal.tabala.util

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.enums.PreferredLocale.CA
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class FormattersCaTest {

    @Test
    fun `formats positive, grouped, zero, and negative euro amounts`() {
        assertEquals("0,00 €", MoneyFormat.format(MoneyCents.ZERO, CA))
        assertEquals("450,00 €", MoneyFormat.format(MoneyCents(45_000L), CA))
        assertEquals("1.234,56 €", MoneyFormat.format(MoneyCents(123_456L), CA))
        assertEquals("1.000.000,05 €", MoneyFormat.format(MoneyCents(100_000_005L), CA))
        assertEquals("-12,30 €", MoneyFormat.format(MoneyCents(-1_230L), CA))
    }

    @Test
    fun `formats full and short Valencian dates with apostrophe elision`() {
        assertEquals(
            "dissabte, 22 de novembre de 2025",
            DateTimeFormat.formatFullDate(LocalDate(2025, 11, 22), CA),
        )
        assertEquals(
            "diumenge, 5 d'octubre de 2025",
            DateTimeFormat.formatFullDate(LocalDate(2025, 10, 5), CA),
        )
        assertEquals(
            "22 nov. 2025",
            DateTimeFormat.formatShortDate(LocalDate(2025, 11, 22), CA),
        )
    }
}
