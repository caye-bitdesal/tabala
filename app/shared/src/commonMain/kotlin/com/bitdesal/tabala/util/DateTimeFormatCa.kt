package com.bitdesal.tabala.util

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private const val CET_OFFSET_HOURS = 1
private const val CEST_OFFSET_HOURS = 2
private const val DST_TRANSITION_UTC_HOUR = 1
private const val MARCH_LAST_DAY = 31
private const val OCTOBER_LAST_DAY = 31

private val WEEKDAYS_CA = mapOf(
    DayOfWeek.MONDAY to "dilluns",
    DayOfWeek.TUESDAY to "dimarts",
    DayOfWeek.WEDNESDAY to "dimecres",
    DayOfWeek.THURSDAY to "dijous",
    DayOfWeek.FRIDAY to "divendres",
    DayOfWeek.SATURDAY to "dissabte",
    DayOfWeek.SUNDAY to "diumenge",
)

private val MONTHS_FULL_CA = mapOf(
    Month.JANUARY to "gener",
    Month.FEBRUARY to "febrer",
    Month.MARCH to "març",
    Month.APRIL to "abril",
    Month.MAY to "maig",
    Month.JUNE to "juny",
    Month.JULY to "juliol",
    Month.AUGUST to "agost",
    Month.SEPTEMBER to "setembre",
    Month.OCTOBER to "octubre",
    Month.NOVEMBER to "novembre",
    Month.DECEMBER to "desembre",
)

private val MONTHS_SHORT_CA = mapOf(
    Month.JANUARY to "gen.",
    Month.FEBRUARY to "feb.",
    Month.MARCH to "març",
    Month.APRIL to "abr.",
    Month.MAY to "maig",
    Month.JUNE to "juny",
    Month.JULY to "jul.",
    Month.AUGUST to "ag.",
    Month.SEPTEMBER to "set.",
    Month.OCTOBER to "oct.",
    Month.NOVEMBER to "nov.",
    Month.DECEMBER to "des.",
)

private val MONTHS_WITH_APOSTROPHE = setOf(Month.APRIL, Month.AUGUST, Month.OCTOBER)

/**
 * Pure multiplatform Valencian (`ca-ES`) date/time formatting in `Europe/Madrid` time
 * (CET UTC+1 / CEST UTC+2 with EU DST rules), avoiding JS timezone bundle dependencies on Wasm.
 */
object DateTimeFormatCa {

    /** Converts [instant] to `Europe/Madrid` local date and time. */
    fun toMadridLocalDateTime(instant: Instant): LocalDateTime {
        val utcDateTime = instant.toLocalDateTime(TimeZone.UTC)
        val offsetHours = if (isMadridDst(instant, utcDateTime.year)) CEST_OFFSET_HOURS else CET_OFFSET_HOURS
        return instant.toLocalDateTime(UtcOffset(hours = offsetHours).asTimeZone())
    }

    /** Example: `"dissabte, 22 de novembre de 2025"` or `"diumenge, 5 d'octubre de 2025"`. */
    fun formatFullDate(date: LocalDate): String {
        val weekday = WEEKDAYS_CA[date.dayOfWeek].orEmpty()
        val month = MONTHS_FULL_CA[date.month].orEmpty()
        val preposition = if (date.month in MONTHS_WITH_APOSTROPHE) "d'" else "de "
        return "$weekday, ${date.day} $preposition$month de ${date.year}"
    }

    /** Example: `"22 nov. 2025"`. */
    fun formatShortDate(date: LocalDate): String {
        val monthShort = MONTHS_SHORT_CA[date.month].orEmpty()
        return "${date.day} $monthShort ${date.year}"
    }

    /** Example: `"22/11/2025 · 18:00"` in `Europe/Madrid`. */
    fun formatDateTime(instant: Instant): String {
        val local = toMadridLocalDateTime(instant)
        val dd = local.day.toString().padStart(2, '0')
        val mm = (local.month.ordinal + 1).toString().padStart(2, '0')
        val hh = local.hour.toString().padStart(2, '0')
        val min = local.minute.toString().padStart(2, '0')
        return "$dd/$mm/${local.year} · $hh:$min"
    }

    /** Example: `"18:00"` in `Europe/Madrid`. */
    fun formatTime(instant: Instant): String {
        val local = toMadridLocalDateTime(instant)
        val hh = local.hour.toString().padStart(2, '0')
        val min = local.minute.toString().padStart(2, '0')
        return "$hh:$min"
    }

    private fun isMadridDst(instant: Instant, year: Int): Boolean {
        val dstStart = lastSundayOfMonth(year, Month.MARCH, MARCH_LAST_DAY)
        val dstEnd = lastSundayOfMonth(year, Month.OCTOBER, OCTOBER_LAST_DAY)
        val startInstant = LocalDateTime(
            year = dstStart.year,
            month = dstStart.month,
            day = dstStart.day,
            hour = DST_TRANSITION_UTC_HOUR,
            minute = 0,
        ).toInstant(TimeZone.UTC)
        val endInstant = LocalDateTime(
            year = dstEnd.year,
            month = dstEnd.month,
            day = dstEnd.day,
            hour = DST_TRANSITION_UTC_HOUR,
            minute = 0,
        ).toInstant(TimeZone.UTC)
        return instant >= startInstant && instant < endInstant
    }

    private fun lastSundayOfMonth(year: Int, month: Month, lastDay: Int): LocalDate {
        val endDate = LocalDate(year, month, lastDay)
        val daysBack = when (endDate.dayOfWeek) {
            DayOfWeek.SUNDAY -> 0
            DayOfWeek.MONDAY -> 1
            DayOfWeek.TUESDAY -> 2
            DayOfWeek.WEDNESDAY -> 3
            DayOfWeek.THURSDAY -> 4
            DayOfWeek.FRIDAY -> 5
            DayOfWeek.SATURDAY -> 6
        }
        return LocalDate(year, month, lastDay - daysBack)
    }
}
