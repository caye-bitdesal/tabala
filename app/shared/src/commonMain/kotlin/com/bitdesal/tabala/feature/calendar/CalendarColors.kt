package com.bitdesal.tabala.feature.calendar

import androidx.compose.ui.graphics.Color
import com.bitdesal.tabala.model.enums.EventCategory
import com.bitdesal.tabala.ui.theme.TabalaColors

private val WorkshopGreen = Color(0xFF1E7E34)
private val RehearsalBlue = Color(0xFF1F4FD6)
private val MeetingPurple = Color(0xFF6B4C9A)
private val DeadlineOrange = Color(0xFFE86C00)
private val OtherGrey = Color(0xFF8A9099)

fun EventCategory.calendarColor(): Color = when (this) {
    EventCategory.ACTUACIO -> TabalaColors.Red
    EventCategory.TALLER -> WorkshopGreen
    EventCategory.ASSAIG -> RehearsalBlue
    EventCategory.DIADA, EventCategory.TROBADA -> TabalaColors.Yellow
    EventCategory.REUNIO -> MeetingPurple
    EventCategory.TERMINI -> DeadlineOrange
    EventCategory.ALTRE -> OtherGrey
}