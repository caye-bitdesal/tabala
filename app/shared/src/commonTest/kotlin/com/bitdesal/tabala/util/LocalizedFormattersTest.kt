package com.bitdesal.tabala.util

import com.bitdesal.tabala.api.MoneyCents
import com.bitdesal.tabala.model.enums.PreferredLocale
import com.bitdesal.tabala.model.enums.PreferredLocale.CA
import com.bitdesal.tabala.model.enums.PreferredLocale.EN
import com.bitdesal.tabala.model.enums.PreferredLocale.ES
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class LocalizedFormattersTest {
    @Test
    fun `typed date fields use regional day first separators`() {
        val date = LocalDate(1997, 4, 5)
        assertEquals("05-04-1997", DateTimeFormat.formatInputDate(date, CA))
        assertEquals("05-04-1997", DateTimeFormat.formatInputDate(date, ES))
        assertEquals("05/04/1997", DateTimeFormat.formatInputDate(date, EN))
        assertEquals(date, DateTimeFormat.parseInputDate("05-04-1997", CA))
        assertEquals(date, DateTimeFormat.parseInputDate("1997-04-05", ES))
    }

    @Test
    fun `date labels switch language without changing the day or month`() {
        val date = LocalDate(2026, 8, 15)
        assertEquals("dissabte, 15 d'agost de 2026", DateTimeFormat.formatFullDate(date, CA))
        assertEquals("sábado, 15 de agosto de 2026", DateTimeFormat.formatFullDate(date, ES))
        assertEquals("Saturday, 15 August 2026", DateTimeFormat.formatFullDate(date, EN))
        assertEquals("15 ag. 2026", DateTimeFormat.formatShortDate(date, CA))
        assertEquals("15 ago 2026", DateTimeFormat.formatShortDate(date, ES))
        assertEquals("15 Aug 2026", DateTimeFormat.formatShortDate(date, EN))
    }

    @Test
    fun `standalone weekday and month use local spelling and capitalisation`() {
        assertEquals("dimecres", DateTimeFormat.formatWeekday(DayOfWeek.WEDNESDAY, CA))
        assertEquals("miércoles", DateTimeFormat.formatWeekday(DayOfWeek.WEDNESDAY, ES))
        assertEquals("Wednesday", DateTimeFormat.formatWeekday(DayOfWeek.WEDNESDAY, EN))
        assertEquals("març", DateTimeFormat.formatMonth(Month.MARCH, CA))
        assertEquals("marzo", DateTimeFormat.formatMonth(Month.MARCH, ES))
        assertEquals("March", DateTimeFormat.formatMonth(Month.MARCH, EN))
    }

    @Test
    fun `Madrid time is day first and 24 hour across both DST transitions and year rollover`() {
        val examples = mapOf(
            "2025-11-22T17:30:00Z" to "22/11/2025 · 18:30",
            "2025-12-31T23:05:00Z" to "01/01/2026 · 00:05",
            "2026-03-29T00:59:59Z" to "29/03/2026 · 01:59",
            "2026-03-29T01:00:00Z" to "29/03/2026 · 03:00",
            "2026-08-15T18:00:00Z" to "15/08/2026 · 20:00",
            "2026-10-25T00:59:59Z" to "25/10/2026 · 02:59",
            "2026-10-25T01:00:00Z" to "25/10/2026 · 02:00",
        )
        for ((utc, expected) in examples) {
            val instant = Instant.parse(utc)
            assertEquals(
                DateTimeFormat.toMadridLocalDateTime(instant),
                instant.toLocalDateTime(madridFallbackZone(instant)),
                "Web fallback at $utc",
            )
            for (locale in PreferredLocale.entries) {
                assertEquals(expected, DateTimeFormat.formatDateTime(instant, locale), "$locale $utc")
                assertEquals(expected.substringAfter(" · "), DateTimeFormat.formatTime(instant, locale), "$locale $utc")
            }
        }
    }

    @Test
    fun `decimal separators and minimum grouping follow the regional locale`() {
        assertEquals("-1.234,5", NumberFormat.format(-1234.5, CA))
        assertEquals("-1234,5", NumberFormat.format(-1234.5, ES))
        assertEquals("-1,234.5", NumberFormat.format(-1234.5, EN))
        assertEquals("10.000", NumberFormat.format(10_000, ES))
        assertEquals("0,00001", NumberFormat.format(1e-5, CA))
        assertEquals("125,000,000", NumberFormat.format(1.25e8, EN))
        assertEquals("-9,223,372,036,854,775,808", NumberFormat.format(Long.MIN_VALUE, EN))
    }

    @Test
    fun `all languages retain euro currency and exact cents including negative sub-euro amounts`() {
        val amount = MoneyCents(1_234_560L)
        assertEquals("12.345,60 €", MoneyFormat.format(amount, CA))
        assertEquals("12.345,60 €", MoneyFormat.format(amount, ES))
        assertEquals("€12,345.60", MoneyFormat.format(amount, EN))
        assertEquals("1234,56 €", MoneyFormat.format(MoneyCents(123_456), ES))
        assertEquals("-0,01 €", MoneyFormat.format(MoneyCents(-1), ES))
        assertEquals("-€0.01", MoneyFormat.format(MoneyCents(-1), EN))
        assertEquals("€0.00", MoneyFormat.format(MoneyCents.ZERO, EN))
        assertEquals("-€92,233,720,368,547,758.08", MoneyFormat.format(MoneyCents(Long.MIN_VALUE), EN))
        assertEquals("12345.60", amount.formatEuros())
    }
}
