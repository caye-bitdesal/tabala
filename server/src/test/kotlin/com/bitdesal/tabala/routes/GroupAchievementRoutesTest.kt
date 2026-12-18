package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val GROUPS = "/api/v1/groups"
private const val ACHIEVEMENTS = "/api/v1/achievements"
private const val PUBLIC_GROUPS = "/api/v1/public/groups"
private const val PUBLIC_ACHIEVEMENTS = "/api/v1/public/achievements"
private const val OWN_GROUP_ID = "00000000-0000-7000-8000-000000000001"

class GroupAchievementRoutesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `split permissions public cache and own group protection`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("groups.db").path, filesDir = temp.newFolder("files").path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC)
        val sessions = SessionService(db, clock)
        val jwt = JwtService(config, clock)
        val now = "2026-06-15T12:00:00Z"
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val queries = TabalaDatabase(driver).authQueries
                queries.insertMinimalUser(id, id, "$id@example.com", null, now, now)
                queries.insertUserAccount(id, id, "$id@example.com", "active", now, now)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        application { module(config, db, clock) }

        suspend fun requestAs(
            role: AccountRole?,
            verb: String,
            path: String,
            json: String? = null,
            expected: Int,
        ): JsonElement {
            val result = client.request(path) {
                method = HttpMethod.parse(verb)
                role?.let { bearerAuth(tokens.getValue(it)) }
                if (json != null) {
                    contentType(ContentType.Application.Json)
                    setBody(json)
                }
            }
            assertEquals(expected, result.status.value, "$role $verb $path")
            if (expected == 204) return JsonNull
            val text = result.bodyAsText()
            if (text.isBlank()) return JsonNull
            return TabalaJson.parseToJsonElement(text)
        }

        val publicGroups = client.get(PUBLIC_GROUPS)
        assertEquals(200, publicGroups.status.value)
        assertEquals("public, max-age=300", publicGroups.headers[HttpHeaders.CacheControl])
        val publicOne = client.get("$PUBLIC_GROUPS/$OWN_GROUP_ID")
        assertEquals(200, publicOne.status.value)
        assertEquals("public, max-age=300", publicOne.headers[HttpHeaders.CacheControl])
        val publicAchievements = client.get(PUBLIC_ACHIEVEMENTS)
        assertEquals(200, publicAchievements.status.value)
        assertEquals("public, max-age=300", publicAchievements.headers[HttpHeaders.CacheControl])

        val privatePaths = listOf(
            "GET" to GROUPS,
            "POST" to GROUPS,
            "GET" to "$GROUPS/$OWN_GROUP_ID",
            "PATCH" to "$GROUPS/$OWN_GROUP_ID",
            "DELETE" to "$GROUPS/$OWN_GROUP_ID",
            "PUT" to "$GROUPS/$OWN_GROUP_ID/logo",
            "DELETE" to "$GROUPS/$OWN_GROUP_ID/logo",
            "PUT" to "$GROUPS/$OWN_GROUP_ID/image",
            "DELETE" to "$GROUPS/$OWN_GROUP_ID/image",
            "GET" to ACHIEVEMENTS,
            "POST" to ACHIEVEMENTS,
            "PUT" to "$ACHIEVEMENTS/missing/logo",
            "DELETE" to "$ACHIEVEMENTS/missing",
        )
        for ((verb, path) in privatePaths) {
            requestAs(null, verb, path, expected = 401)
        }

        val memberReads = requestAs(AccountRole.MEMBER, "GET", GROUPS, expected = 200).jsonObject
        assertEquals(OWN_GROUP_ID, memberReads.getValue("items").jsonArray.first().jsonObject.getValue("id").jsonPrimitive.content)
        requestAs(AccountRole.MEMBER, "POST", GROUPS, """{"name":"Nope"}""", 403)
        requestAs(AccountRole.MEMBER, "POST", ACHIEVEMENTS, """{"title":"Nope","year":2024}""", 403)
        requestAs(AccountRole.MEMBER, "DELETE", "$GROUPS/$OWN_GROUP_ID", expected = 403)

        requestAs(AccountRole.TECHNICAL, "POST", GROUPS, """{"name":"Nope"}""", 403)
        requestAs(AccountRole.TECHNICAL, "DELETE", "$GROUPS/$OWN_GROUP_ID", expected = 403)
        requestAs(AccountRole.TECHNICAL, "PUT", "$GROUPS/$OWN_GROUP_ID/logo", expected = 403)
        val createdByTechnical = requestAs(
            AccountRole.TECHNICAL,
            "POST",
            ACHIEVEMENTS,
            """{"title":"Diada","year":2024,"groupId":"$OWN_GROUP_ID"}""",
            201,
        ).jsonObject
        val achievementId = createdByTechnical.getValue("id").jsonPrimitive.content
        requestAs(AccountRole.MEMBER, "GET", "$ACHIEVEMENTS/$achievementId", expected = 200)
        requestAs(AccountRole.MEMBER, "DELETE", "$ACHIEVEMENTS/$achievementId", expected = 403)
        requestAs(AccountRole.TECHNICAL, "DELETE", "$ACHIEVEMENTS/$achievementId", expected = 204)

        val invalid = requestAs(
            AccountRole.BOARD,
            "POST",
            GROUPS,
            """{"name":"Colors","faixa":["red"]}""",
            422,
        ).jsonObject
        assertEquals("validation_failed", invalid.getValue("error").jsonObject.getValue("code").jsonPrimitive.content)

        val located = client.request(GROUPS) {
            method = HttpMethod.Post
            bearerAuth(tokens.getValue(AccountRole.BOARD))
            contentType(ContentType.Application.Json)
            setBody("""{"name":"Convidada"}""")
        }
        assertEquals(201, located.status.value)
        val guestId = TabalaJson.parseToJsonElement(located.bodyAsText()).jsonObject.getValue("id").jsonPrimitive.content
        assertTrue(located.headers[HttpHeaders.Location]!!.endsWith(guestId))

        val protectedOwn = requestAs(AccountRole.ADMIN, "DELETE", "$GROUPS/$OWN_GROUP_ID", expected = 409).jsonObject
        assertEquals("in_use", protectedOwn.getValue("error").jsonObject.getValue("code").jsonPrimitive.content)
        val duplicate = requestAs(
            AccountRole.ADMIN,
            "POST",
            GROUPS,
            """{"name":"Segona","isOwn":true}""",
            409,
        ).jsonObject
        assertEquals("duplicate", duplicate.getValue("error").jsonObject.getValue("code").jsonPrimitive.content)

        requestAs(AccountRole.BOARD, "DELETE", "$GROUPS/$guestId", expected = 204)
        requestAs(AccountRole.ADMIN, "GET", "$GROUPS/$OWN_GROUP_ID", expected = 200)
    }
}
