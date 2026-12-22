package com.bitdesal.tabala.feature.calendar

import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.model.enums.EventStatus
import com.bitdesal.tabala.model.enums.EventType
import com.bitdesal.tabala.util.DateTimeFormat
import com.bitdesal.tabala.util.madridFallbackZone
import io.ktor.http.encodeURLQueryComponent
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.IllegalTimeZoneException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private const val GOOGLE_CALENDAR_TEMPLATE_URL = "https://calendar.google.com/calendar/render"
private const val DEFAULT_EVENT_DURATION_HOURS = 1

private fun Int.twoDigits(): String = toString().padStart(2, '0')
private fun Int.fourDigits(): String = toString().padStart(4, '0')

private fun LocalDate.toGoogleCalendarDay(): String =
    "${year.fourDigits()}${month.number.twoDigits()}${day.twoDigits()}"

private fun Instant.toGoogleCalendarUtc(): String {
    val utc = toLocalDateTime(TimeZone.UTC)
    return "${utc.year.fourDigits()}${utc.month.number.twoDigits()}${utc.day.twoDigits()}" +
        "T${utc.hour.twoDigits()}${utc.minute.twoDigits()}${utc.second.twoDigits()}Z"
}

internal fun googleCalendarUrl(
    name: String,
    date: Instant,
    endDate: Instant?,
    allDay: Boolean,
    description: String? = null,
    location: String? = null,
): String {
    val dates = if (allDay) {
        val startDay = date.madridDate()
        val endExclusive = (endDate?.madridDate() ?: startDay).plus(DatePeriod(days = 1))
        "${startDay.toGoogleCalendarDay()}/${endExclusive.toGoogleCalendarDay()}"
    } else {
        val end = endDate ?: (date + DEFAULT_EVENT_DURATION_HOURS.hours)
        "${date.toGoogleCalendarUtc()}/${end.toGoogleCalendarUtc()}"
    }
    val params = buildList {
        add("action=TEMPLATE")
        add("text=${name.encodeURLQueryComponent()}")
        add("dates=$dates")
        val details = description?.trim()?.takeIf { it.isNotEmpty() }
        if (details != null) {
            add("details=${details.encodeURLQueryComponent()}")
        }
        val loc = location?.trim()?.takeIf { it.isNotEmpty() }
        if (loc != null) {
            add("location=${loc.encodeURLQueryComponent()}")
        }
    }
    return "$GOOGLE_CALENDAR_TEMPLATE_URL?${params.joinToString("&")}"
}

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

/** Rounds [now] forward to the next whole hour so newly created events default to a future start time. */
internal fun defaultNewEventStart(now: Instant = Clock.System.now()): Instant {
    val nextHourEpochSeconds = ((now.epochSeconds / 3600L) + 1L) * 3600L
    return Instant.fromEpochSeconds(nextHourEpochSeconds)
}