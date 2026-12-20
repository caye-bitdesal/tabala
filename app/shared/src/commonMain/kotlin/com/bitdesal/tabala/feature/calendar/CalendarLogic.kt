package com.bitdesal.tabala.feature.calendar

import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.util.madridFallbackZone
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.IllegalTimeZoneException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlin.time.Clock
import kotlin.time.Instant

enum class CalendarViewMode { MONTH, LIST }

data class CalendarFilters(
    val category: EventCategory? = null,
    val status: EventStatus? = null,
    val search: String = "",
) {
    fun matches(row: CalendarEvent): Boolean {
        if (category != null && row.category != category) return false
        if (status != null && row.status != status) return false
        val term = search.trim()
        if (term.isNotEmpty()) {
            val hay = listOfNotNull(row.name, row.locationName, row.address).joinToString(" ")
            if (!hay.contains(term, ignoreCase = true)) return false
        }
        return true
    }
}

data class CalendarEvent(
    val id: String,
    val name: String,
    val date: Instant,
    val endDate: Instant?,
    val allDay: Boolean,
    val type: EventType,
    val category: EventCategory,
    val status: EventStatus,
    val published: Boolean? = null,
    val locationName: String? = null,
    val address: String? = null,
    val contractId: String? = null,
    val version: Int,
)

internal fun LocalDate.atMonthStart(): LocalDate = LocalDate(year, month, 1)

/** Mon–Sun grid bounds covering [month] (inclusive padding weeks). */
internal fun monthGridBounds(month: LocalDate): Pair<LocalDate, LocalDate> {
    val first = month.atMonthStart()
    val last = first.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
    val gridStart = first.minus(DatePeriod(days = first.dayOfWeek.ordinal))
    val gridEnd = last.plus(DatePeriod(days = 6 - last.dayOfWeek.ordinal))
    return gridStart to gridEnd
}

internal fun monthGridDays(month: LocalDate): List<LocalDate> {
    val (start, end) = monthGridBounds(month)
    val count = start.daysUntil(end) + 1
    return List(count) { index -> start.plus(DatePeriod(days = index)) }
}

internal fun Instant.madridDate(): LocalDate = DateTimeFormat.toMadridLocalDateTime(this).date

internal fun CalendarEvent.onDate(date: LocalDate): Boolean {
    val start = this.date.madridDate()
    val end = (endDate ?: this.date).madridDate()
    return start <= date && date <= end
}

internal fun madridToInstant(date: LocalDate, time: LocalTime): Instant {
    val zone = try {
        TimeZone.of("Europe/Madrid")
    } catch (_: IllegalTimeZoneException) {
        madridFallbackZone(Clock.System.now())
    }
    return date.atTime(time).toInstant(zone)
}

internal fun CalendarEvent.overlapsRange(from: LocalDate, to: LocalDate): Boolean {
    val start = date.madridDate()
    val end = (endDate ?: date).madridDate()
    return start <= to && end >= from
}