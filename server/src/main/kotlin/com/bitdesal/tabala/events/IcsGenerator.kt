package com.bitdesal.tabala.events

import com.bitdesal.tabala.model.EventPublic
import com.bitdesal.tabala.model.enums.EventStatus
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.time.toJavaInstant

private const val CRLF = "\r\n"
private const val LINE_LENGTH_LIMIT = 75
private val UTC = ZoneOffset.UTC
private val MADRID = ZoneId.of("Europe/Madrid")
private val DATE_ONLY = DateTimeFormatter.ofPattern("yyyyMMdd")
private val DATE_TIME_UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
private val DEFAULT_TIMED_DURATION = 2.hours

object IcsGenerator {
    const val PRODID = "-//Muixeranga d'Elx//Tabala//CA"
    const val UID_DOMAIN = "muixerangadelx.com"

    fun calendar(events: List<EventPublic>, calendarName: String = "Muixeranga d'Elx"): ByteArray {
        val body = buildString {
            appendLine("BEGIN:VCALENDAR")
            appendFolded("VERSION:2.0")
            appendFolded("PRODID:$PRODID")
            appendFolded("CALSCALE:GREGORIAN")
            appendFolded("X-WR-CALNAME:$calendarName")
            appendFolded("X-WR-TIMEZONE:Europe/Madrid")
            events.forEach { append(it.toVEvent()) }
            appendLine("END:VCALENDAR")
        }
        return body.encodeToByteArray()
    }

    private fun EventPublic.toVEvent(): String = buildString {
        appendLine("BEGIN:VEVENT")
        appendFolded("UID:event-$id@$UID_DOMAIN")
        if (allDay) {
            val startDay = date.toMadridLocalDate()
            val endExclusive = (endDate?.toMadridLocalDate() ?: startDay).plusDays(1)
            appendFolded("DTSTART;VALUE=DATE:${startDay.format(DATE_ONLY)}")
            appendFolded("DTEND;VALUE=DATE:${endExclusive.format(DATE_ONLY)}")
        } else {
            val startUtc = date.toJavaInstant().atZone(UTC)
            val endInstant = endDate ?: (date + DEFAULT_TIMED_DURATION)
            val endUtc = endInstant.toJavaInstant().atZone(UTC)
            appendFolded("DTSTART:${startUtc.format(DATE_TIME_UTC)}")
            appendFolded("DTEND:${endUtc.format(DATE_TIME_UTC)}")
        }
        appendFolded("SUMMARY:${escapeText(name)}")
        description?.takeIf { it.isNotBlank() }?.let { appendFolded("DESCRIPTION:${escapeText(it)}") }
        val locationText = listOfNotNull(locationName, address).joinToString(", ").takeIf { it.isNotBlank() }
        locationText?.let { appendFolded("LOCATION:${escapeText(it)}") }
        appendFolded("STATUS:${status.toIcsStatus()}")
        appendLine("END:VEVENT")
    }

    internal fun escapeText(value: String): String = buildString(value.length) {
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                ';' -> append("\\;")
                ',' -> append("\\,")
                '\n' -> append("\\n")
                '\r' -> Unit
                else -> append(ch)
            }
        }
    }

    private fun StringBuilder.appendFolded(line: String) {
        if (line.length <= LINE_LENGTH_LIMIT) {
            appendLine(line)
            return
        }
        var offset = 0
        while (offset < line.length) {
            val chunkEnd = (offset + LINE_LENGTH_LIMIT).coerceAtMost(line.length)
            if (offset == 0) {
                appendLine(line.substring(offset, chunkEnd))
            } else {
                appendLine(" ${line.substring(offset, chunkEnd)}")
            }
            offset = chunkEnd
        }
    }

    private fun EventStatus.toIcsStatus(): String = when (this) {
        EventStatus.CANCELLED -> "CANCELLED"
        EventStatus.CONFIRMED, EventStatus.DONE -> "CONFIRMED"
        EventStatus.PLANNED -> "TENTATIVE"
    }

    private fun Instant.toMadridLocalDate() = toJavaInstant().atZone(MADRID).toLocalDate()
}