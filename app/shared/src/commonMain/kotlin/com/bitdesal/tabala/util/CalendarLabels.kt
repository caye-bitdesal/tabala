package com.bitdesal.tabala.util

import com.bitdesal.tabala.model.enums.PreferredLocale
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month

// Calendar vocabulary in ISO weekday/month order, independent of the device's language.
private val valencian = CalendarLabels(
    weekdays = listOf("dilluns", "dimarts", "dimecres", "dijous", "divendres", "dissabte", "diumenge"),
    months = listOf(
        "gener", "febrer", "març", "abril", "maig", "juny",
        "juliol", "agost", "setembre", "octubre", "novembre", "desembre",
    ),
    shortMonths = listOf(
        "gen.", "febr.", "març", "abr.", "maig", "juny",
        "jul.", "ag.", "set.", "oct.", "nov.", "des.",
    ),
)

private val spanish = CalendarLabels(
    weekdays = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"),
    months = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    ),
    shortMonths = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic"),
)

private val britishEnglish = CalendarLabels(
    weekdays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
    months = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December",
    ),
    shortMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sept", "Oct", "Nov", "Dec"),
)

internal fun PreferredLocale.calendarLabels(): CalendarLabels = when (this) {
    PreferredLocale.CA -> valencian
    PreferredLocale.ES -> spanish
    PreferredLocale.EN -> britishEnglish
}

internal class CalendarLabels(
    private val weekdays: List<String>,
    private val months: List<String>,
    private val shortMonths: List<String>,
) {
    fun weekday(day: DayOfWeek): String = weekdays[day.ordinal]
    fun month(month: Month): String = months[month.ordinal]
    fun shortMonth(month: Month): String = shortMonths[month.ordinal]
}

internal fun PreferredLocale.fullDate(date: LocalDate): String {
    val labels = calendarLabels()
    val weekday = labels.weekday(date.dayOfWeek)
    val month = labels.month(date.month)
    return when (this) {
        PreferredLocale.CA -> {
            val prefix = when (date.month) {
                Month.APRIL, Month.AUGUST, Month.OCTOBER -> "d'"
                else -> "de "
            }
            "$weekday, ${date.day} $prefix$month de ${date.year}"
        }
        PreferredLocale.ES -> "$weekday, ${date.day} de $month de ${date.year}"
        PreferredLocale.EN -> "$weekday, ${date.day} $month ${date.year}"
    }
}
