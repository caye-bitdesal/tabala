package com.bitdesal.tabala.feature.members

import com.bitdesal.tabala.api.client.*
import com.bitdesal.tabala.model.*
import com.bitdesal.tabala.model.enums.*
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*
import kotlin.time.Instant

class MembersTest {
    @Test
    fun `filters reach the authenticated directory without losing special characters`() = runTest {
        val engine = MockEngine { request ->
            assertEquals("/api/v1/users", request.url.encodedPath)
            assertEquals("Bearer example", request.headers[HttpHeaders.Authorization])
            val expected = mapOf("page" to "2", "perPage" to "10", "status" to "on_leave", "membershipType" to "member",
                "isMinor" to "false", "hasAccount" to "true", "orgRoleId" to "r", "areaId" to "a", "q" to "A & B", "sort" to "-name")
            expected.forEach { (key, value) -> assertEquals(value, request.url.parameters[key]) }
            respond("""{"items":[],"page":2,"perPage":10,"totalItems":0,"totalPages":0}""",
                headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val http = createTabalaHttpClient(engine)
        try {
            MuixerangaApi("https://example.org", http) { "example" }.staffUsers(
                UsersQuery(2, 10, MemberStatus.ON_LEAVE, MembershipType.MEMBER, false, true, "r", "a", " A & B ", "-name"),
            )
        } finally { http.close() }
    }

    @Test
    fun `metrics and filters respect the available audience`() {
        val row = MemberRow("a", "A Person", "Sam", null, emptyList(), MemberStatus.ACTIVE, false,
            access = AccountRole.BOARD, publicProfile = true)
        val rows = listOf(row, row.copy(id = "b", minor = true, access = null, publicProfile = false))
        assertEquals(listOf(2, 1, 1, 1), MemberMetric.entries.map { rows.count(it::matches) })
        assertEquals(listOf(row), rows.filter(MemberFilters(search = "sam", access = AccountRole.BOARD)::matches))
        val staff = MembersUiState(false, false)
        assertEquals(listOf(MemberMetric.ACTIVE, MemberMetric.MINOR), staff.metrics)
        assertFalse(MemberTab.ACCESS in staff.tabs)
        assertFalse(MemberTab.ACCESS in MembersUiState(true, false).tabs)
        assertEquals(6, MembersUiState(true, true).tabs.size)
    }

    @Test
    fun `merge patch clears optional values and false consents without changing unrelated fields`() {
        val now = Instant.parse("2026-01-01T00:00:00Z")
        val old = UserBoard("id", "Person", nickname = "Sam", status = MemberStatus.ACTIVE,
            consent = UserConsent(publicProfile = true), version = 4, createdAt = now, updatedAt = now)
        val patch = memberPatch(old, old.editable().copy(nickname = null, consent = UserConsent()))
        assertEquals(setOf("version", "nickname", "consent"), patch.keys)
        assertEquals(JsonNull, patch["nickname"])
        assertEquals(JsonPrimitive(false), patch.getValue("consent").jsonObject["publicProfile"])
    }

    @Test
    fun `whatsapp encodes the localized invitation as one query value`() {
        val text = "A & B + test@example.org https://example.org/à"
        val url = assertNotNull(whatsappInvite("+34612345678", text))
        assertTrue(url.startsWith("https://wa.me/34612345678?text="))
        assertEquals(text, Url(url).parameters["text"])
        assertNull(whatsappInvite("invalid", text))
    }
}
