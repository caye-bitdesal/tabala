package com.bitdesal.tabala.util

import com.bitdesal.tabala.model.enums.PreferredLocale.CA
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

@Deprecated("Use DateTimeFormat with the active locale.")
object DateTimeFormatCa {
    fun toMadridLocalDateTime(instant: Instant) = DateTimeFormat.toMadridLocalDateTime(instant)
    fun formatFullDate(date: LocalDate) = DateTimeFormat.formatFullDate(date, CA)
    fun formatShortDate(date: LocalDate) = DateTimeFormat.formatShortDate(date, CA)
    fun formatDateTime(instant: Instant) = DateTimeFormat.formatDateTime(instant, CA)
    fun formatTime(instant: Instant) = DateTimeFormat.formatTime(instant, CA)
}
