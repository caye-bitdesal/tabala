package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart

private fun attendanceBase(eventId: String): String =
    "/api/v1/events/${eventId.encodeURLPathPart()}/attendance"

suspend fun MuixerangaApi.getEventAttendance(eventId: String): List<Attendance> =
    decodeOrThrow(
        httpClient.get(endpointUrl(attendanceBase(eventId))) {
            applyBearerAuth()
        },
    )

suspend fun MuixerangaApi.putMyAttendance(
    eventId: String,
    request: AttendanceUpsertRequest,
): Attendance = decodeOrThrow(
    httpClient.put(endpointUrl("${attendanceBase(eventId)}/me")) {
        applyBearerAuth()
        contentType(ContentType.Application.Json)
        setBody(request)
    },
)

suspend fun MuixerangaApi.putUserAttendance(
    eventId: String,
    userId: String,
    request: AttendanceUpsertRequest,
): Attendance = decodeOrThrow(
    httpClient.put(endpointUrl("${attendanceBase(eventId)}/${userId.encodeURLPathPart()}")) {
        applyBearerAuth()
        contentType(ContentType.Application.Json)
        setBody(request)
    },
)
