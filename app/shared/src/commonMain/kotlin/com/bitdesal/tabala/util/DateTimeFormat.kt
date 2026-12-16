package com.bitdesal.tabala.util

import com.bitdesal.tabala.model.enums.PreferredLocale
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.IllegalTimeZoneException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private const val DST_TRANSITION_UTC_HOUR = 1
private const val TRANSITION_MONTH_LAST_DAY = 31
private val cet = UtcOffset(hours = 1).asTimeZone()
private val cest = UtcOffset(hours = 2).asTimeZone()
private val madrid = try {
    TimeZone.of("Europe/Madrid")
} catch (_: IllegalTimeZoneException) {
    // JS/Wasm builds without a timezone database use the current EU transition rules.
    null
}

private val dayMonthYearSlash = LocalDate.Format {
    day()
    char('/')
    monthNumber()
    char('/')
    year()
}

private val dayMonthYearDash = LocalDate.Format {
    day(padding = Padding.ZERO)
    char('-')
    monthNumber(padding = Padding.ZERO)
    char('-')
    year()
}

private val clock24 = LocalTime.Format {
    hour()
    char(':')
    minute()
}

private fun transitionUtc(year: Int, month: Month): LocalDateTime {
    val lastDay = LocalDate(year, month, TRANSITION_MONTH_LAST_DAY)
    val daysSinceSunday = (lastDay.dayOfWeek.ordinal + 1) % DayOfWeek.entries.size
    return LocalDateTime(year, month, lastDay.day - daysSinceSunday, DST_TRANSITION_UTC_HOUR, 0)
}

internal fun madridFallbackZone(instant: Instant): TimeZone {
    val utc = instant.toLocalDateTime(TimeZone.UTC)
    val summer = utc >= transitionUtc(utc.year, Month.MARCH) && utc < transitionUtc(utc.year, Month.OCTOBER)
    return if (summer) cest else cet
}

// All three regional formats use the same 24-hour clock, including en-GB.
private fun LocalTime.displayTime(locale: PreferredLocale): String = when (locale) {
    PreferredLocale.CA, PreferredLocale.ES, PreferredLocale.EN -> clock24.format(this)
}

object DateTimeFormat {
    /** Timezone conversion is independent of the display language, including for export filenames. */
    internal fun toMadridLocalDateTime(instant: Instant): LocalDateTime =
        instant.toLocalDateTime(madrid ?: madridFallbackZone(instant))

    fun formatWeekday(day: DayOfWeek, locale: PreferredLocale): String = locale.calendarLabels().weekday(day)

    fun formatMonth(month: Month, locale: PreferredLocale): String = locale.calendarLabels().month(month)

    fun formatFullDate(date: LocalDate, locale: PreferredLocale): String = locale.fullDate(date)

    fun formatShortDate(date: LocalDate, locale: PreferredLocale): String {
        val month = locale.calendarLabels().shortMonth(date.month)
        return "${date.day} $month ${date.year}"
    }

    fun formatDateTime(instant: Instant, locale: PreferredLocale): String {
        val local = toMadridLocalDateTime(instant)
        return "${dayMonthYearSlash.format(local.date)} · ${local.time.displayTime(locale)}"
    }

    fun formatTime(instant: Instant, locale: PreferredLocale): String =
        toMadridLocalDateTime(instant).time.displayTime(locale)

    /** Free-form date fields (members forms); CA/ES use day-month-year with dashes, EN uses slashes. */
    fun formatInputDate(date: LocalDate, locale: PreferredLocale): String = when (locale) {
        PreferredLocale.CA, PreferredLocale.ES -> dayMonthYearDash.format(date)
        PreferredLocale.EN -> dayMonthYearSlash.format(date)
    }

    fun parseInputDate(text: String, locale: PreferredLocale): LocalDate {
        val trimmed = text.trim()
        val format = when (locale) {
            PreferredLocale.CA, PreferredLocale.ES -> dayMonthYearDash
            PreferredLocale.EN -> dayMonthYearSlash
        }
        return runCatching { format.parse(trimmed) }.getOrElse { LocalDate.parse(trimmed) }
    }
}
