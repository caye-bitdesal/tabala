package com.bitdesal.tabala.util

import com.bitdesal.tabala.api.MoneyCents
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class FormattersCaTest {

    @Test
    fun `MoneyFormatCa formats positive, grouped, zero, and negative euro amounts`() {
        assertEquals("0,00 €", MoneyFormatCa.format(MoneyCents.ZERO))
        assertEquals("450,00 €", MoneyFormatCa.format(MoneyCents(45_000L)))
        assertEquals("1.234,56 €", MoneyFormatCa.format(MoneyCents(123_456L)))
        assertEquals("1.000.000,05 €", MoneyFormatCa.format(MoneyCents(100_000_005L)))
        assertEquals("-12,30 €", MoneyFormatCa.format(MoneyCents(-1_230L)))
    }

    @Test
    fun `DateTimeFormatCa formats full and short Valencian dates with apostrophe elision`() {
        assertEquals(
            "dissabte, 22 de novembre de 2025",
            DateTimeFormatCa.formatFullDate(LocalDate(2025, 11, 22)),
        )
        assertEquals(
            "diumenge, 5 d'octubre de 2025",
            DateTimeFormatCa.formatFullDate(LocalDate(2025, 10, 5)),
        )
        assertEquals(
            "22 nov. 2025",
            DateTimeFormatCa.formatShortDate(LocalDate(2025, 11, 22)),
        )
    }

    @Test
    fun `DateTimeFormatCa converts instants to Europe Madrid CET and CEST across DST transitions`() {
        // Winter (CET = UTC+1)
        assertEquals(
            "22/11/2025 · 18:30",
            DateTimeFormatCa.formatDateTime(Instant.parse("2025-11-22T17:30:00Z")),
        )
        // Summer (CEST = UTC+2)
        assertEquals(
            "15/08/2026 · 20:00",
            DateTimeFormatCa.formatDateTime(Instant.parse("2026-08-15T18:00:00Z")),
        )
        // Spring forward boundary: 2026-03-29 at 01:00 UTC becomes 03:00 CEST
        assertEquals(
            "29/03/2026 · 01:59",
            DateTimeFormatCa.formatDateTime(Instant.parse("2026-03-29T00:59:00Z")),
        )
        assertEquals(
            "29/03/2026 · 03:00",
            DateTimeFormatCa.formatDateTime(Instant.parse("2026-03-29T01:00:00Z")),
        )
        // Fall back boundary: 2026-10-25 at 01:00 UTC becomes 02:00 CET
        assertEquals(
            "25/10/2026 · 02:59",
            DateTimeFormatCa.formatDateTime(Instant.parse("2026-10-25T00:59:00Z")),
        )
        assertEquals(
            "25/10/2026 · 02:00",
            DateTimeFormatCa.formatDateTime(Instant.parse("2026-10-25T01:00:00Z")),
        )
    }
}
