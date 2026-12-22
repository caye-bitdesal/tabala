package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.model.Attendance
import com.bitdesal.tabala.model.AttendanceUpsertRequest
import com.bitdesal.tabala.model.OrgRoleHolder
import com.bitdesal.tabala.model.enums.AttendanceStatus
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class AttendanceApiTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
    private val now = Instant.parse("2026-06-15T12:00:00Z")

    @Test
    fun `attendance methods hit expected routes with bearer auth and JSON bodies`() = runTest {
        val sample = Attendance(
            id = "att-1",
            eventId = "ev/1",
            userId = "u 1",
            status = AttendanceStatus.YES,
            comment = "Bringing faixa",
            answeredAt = now,
            user = OrgRoleHolder(id = "u 1", name = "Anna", lastNames = "Soler"),
            createdAt = now,
            updatedAt = now,
        )
        val seen = mutableListOf<Pair<HttpMethod, String>>()
        val payloads = mutableListOf<String>()
        val engine = MockEngine { request ->
            seen += request.method to request.url.encodedPath
            assertEquals("Bearer tok-1", request.headers[HttpHeaders.Authorization])
            if (request.method == HttpMethod.Put) {
                payloads += request.body.toByteArray().decodeToString()
                respond(TabalaJson.encodeToString(sample), HttpStatusCode.OK, jsonHeaders)
            } else {
                respond(TabalaJson.encodeToString(listOf(sample)), HttpStatusCode.OK, jsonHeaders)
            }
        }
        val api = MuixerangaApi(
            baseUrl = "https://api.muixerangadelx.com",
            httpClient = createTabalaHttpClient(engine),
            accessTokenProvider = { "tok-1" },
        )

        val listed = api.getEventAttendance("ev/1")
        assertEquals(listOf(sample), listed)

        val mine = api.putMyAttendance("ev/1", AttendanceUpsertRequest(AttendanceStatus.MAYBE, "Late"))
        assertEquals(sample, mine)

        val staff = api.putUserAttendance("ev/1", "u 1", AttendanceUpsertRequest(AttendanceStatus.ATTENDED, null))
        assertEquals(sample, staff)

        assertEquals(
            listOf(
                HttpMethod.Get to "/api/v1/events/ev%2F1/attendance",
                HttpMethod.Put to "/api/v1/events/ev%2F1/attendance/me",
                HttpMethod.Put to "/api/v1/events/ev%2F1/attendance/u%201",
            ),
            seen,
        )
        assertEquals(
            AttendanceUpsertRequest(AttendanceStatus.MAYBE, "Late"),
            TabalaJson.decodeFromString<AttendanceUpsertRequest>(payloads[0]),
        )
        assertEquals(
            AttendanceUpsertRequest(AttendanceStatus.ATTENDED, null),
            TabalaJson.decodeFromString<AttendanceUpsertRequest>(payloads[1]),
        )
    }
}
