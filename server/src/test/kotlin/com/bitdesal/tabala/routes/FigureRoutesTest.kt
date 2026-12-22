package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.AuthClientType
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.model.enums.AccountRole
import com.bitdesal.tabala.model.enums.AccountRole.ADMIN
import com.bitdesal.tabala.model.enums.AccountRole.BOARD
import com.bitdesal.tabala.model.enums.AccountRole.MEMBER
import com.bitdesal.tabala.model.enums.AccountRole.TECHNICAL
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.put
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val FIGURES = "/api/v1/figures"
private const val TEMPLATES = "/api/v1/figure-templates"
private const val TYPES = "/api/v1/position-types"
private const val PUBLIC = "/api/v1/public"
private val JsonElement.resourceId get() = jsonObject.getValue("id").jsonPrimitive.content

class FigureRoutesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `role matrix, templates, lineups, versioned editing and public projection`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("test.db").path, filesDir = temp.newFolder().path)
        val db = openDatabaseAccess(config.dbPath)
        val clock = Clock.fixed(Instant.parse("2026-06-15T12:00:00Z"), ZoneOffset.UTC)
        val sessions = SessionService(db, clock)
        val jwt = JwtService(config, clock)
        val now = clock.instant().toString()
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val queries = TabalaDatabase(driver).authQueries
                queries.insertMinimalUser(id, id, "$id@example.org", null, now, now)
                queries.insertUserAccount(id, id, "$id@example.org", "active", now, now)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        val people = listOf("adult", "minor", "private", "inactive")
        db.writeTransaction { driver ->
            people.forEach { id ->
                TabalaDatabase(driver).authQueries.insertMinimalUser(id, id, "$id@example.org", null, now, now)
            }
            driver.execute(null, "UPDATE users SET birth_date = '1990-03-01', consent_public_profile = 1", 0)
            driver.execute(null, "UPDATE users SET birth_date = '2018-01-01' WHERE id = 'minor'", 0)
            driver.execute(null, "UPDATE users SET consent_public_profile = 0 WHERE id = 'private'", 0)
            driver.execute(null, "UPDATE users SET status = 'inactive' WHERE id = 'inactive'", 0)
            driver.execute(
                null,
                """
                INSERT INTO events (id, name, date, type, category, created_at, updated_at)
                VALUES ('ev-1', 'Assaig', '$now', 'assaig', 'assaig', '$now', '$now')
                """.trimIndent(),
                0,
            )
        }
        application { module(config, db, clock) }

        suspend fun api(role: AccountRole?, verb: String, path: String, expected: Int, body: String? = null): JsonElement {
            val response = client.request(path) {
                method = HttpMethod.parse(verb)
                role?.let { bearerAuth(tokens.getValue(it)) }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
            val text = response.bodyAsText()
            assertEquals(expected, response.status.value, "$role $verb $path: $text")
            if (path.startsWith(PUBLIC) && expected == 200) {
                assertEquals("public, max-age=300", response.headers[HttpHeaders.CacheControl])
            }
            val json = if (text.isBlank()) JsonNull else TabalaJson.parseToJsonElement(text)
            if (expected == 201 && !path.endsWith("/lineups")) {
                assertEquals("$path/${json.resourceId}", response.headers[HttpHeaders.Location])
            }
            if (expected == 201 && path.endsWith("/lineups")) {
                assertEquals("/api/v1/lineups/${json.resourceId}", response.headers[HttpHeaders.Location])
            }
            return json
        }

        val typeWrites = listOf("POST" to TYPES, "PATCH" to "$TYPES/bases", "DELETE" to "$TYPES/bases")
        val writes = typeWrites + listOf(
            "POST" to FIGURES, "PATCH" to "$FIGURES/id", "DELETE" to "$FIGURES/id",
            "PUT" to "$FIGURES/id/image", "DELETE" to "$FIGURES/id/image",
            "POST" to TEMPLATES, "PATCH" to "$TEMPLATES/id", "DELETE" to "$TEMPLATES/id",
            "PUT" to "$TEMPLATES/id/slots", "PUT" to "$TEMPLATES/id/image", "DELETE" to "$TEMPLATES/id/image",
            "POST" to "/api/v1/events/ev-1/lineups", "DELETE" to "/api/v1/lineups/id",
            "PUT" to "/api/v1/lineups/id/positions",
        )
        for ((verb, path) in writes) {
            api(null, verb, path, 401)
            api(MEMBER, verb, path, 403)
        }
        for ((verb, path) in typeWrites) api(BOARD, verb, path, 403)
        for (role in listOf(TECHNICAL, ADMIN)) {
            val type = api(role, "POST", TYPES, 201, """{"name":"New"}""").resourceId
            api(role, "PATCH", "$TYPES/$type", 200, """{"version":1,"name":"Updated"}""")
            api(role, "DELETE", "$TYPES/$type", 204)
            val created = api(role, "POST", FIGURES, 201, """{"name":"Test"}""").resourceId
            api(role, "DELETE", "$FIGURES/$created", 204)
        }
        val templateId = api(BOARD, "POST", TEMPLATES, 201, """{"name":"Pilar","levels":3}""").resourceId
        api(BOARD, "POST", TEMPLATES, 409, """{"name":"Pilar"}""")
        val templatePath = "$TEMPLATES/$templateId"
        val slots = """{"version":1,"slots":[{"positionTypeId":"bases","x":0,"y":0,"z":0},{"positionTypeId":"xicalla","x":0,"y":0,"z":2}]}"""
        api(BOARD, "PUT", "$templatePath/slots", 422, slots.replace("\"z\":2", "\"z\":9"))
        val savedTemplate = api(BOARD, "PUT", "$templatePath/slots", 200, slots)
        val slotError = api(BOARD, "PUT", "$templatePath/slots", 409, slots).jsonObject.getValue("error").jsonObject
        assertEquals("version_conflict", slotError.getValue("code").jsonPrimitive.content)
        assertEquals(savedTemplate, slotError.getValue("current"))
        api(ADMIN, "DELETE", "$TYPES/bases", 409)

        val input = """{"name":"Tower","videoUrl":"https://example.org/video","status":"learning","defaultTemplateId":"$templateId"}"""
        val id = api(BOARD, "POST", FIGURES, 201, input).resourceId
        api(BOARD, "POST", FIGURES, 409, input)
        val path = "$FIGURES/$id"
        for (read in listOf(FIGURES, path, TEMPLATES, templatePath, "$templatePath/slots", TYPES)) {
            api(null, "GET", read, 401)
            api(MEMBER, "GET", read, 200)
        }
        api(BOARD, "DELETE", templatePath, 409)
        val figure = api(MEMBER, "GET", path, 200).jsonObject
        assertEquals(templateId, figure.getValue("defaultTemplateId").jsonPrimitive.content)
        assertEquals(2, figure.getValue("defaultTemplate").jsonObject.getValue("slots").jsonArray.size)
        assertFalse("positions" in figure)

        val lineup = api(BOARD, "POST", "/api/v1/events/ev-1/lineups", 201, """{"figureId":"$id"}""")
        val lineupId = lineup.resourceId
        val lineupPath = "/api/v1/lineups/$lineupId"
        api(MEMBER, "GET", "/api/v1/events/ev-1/lineups", 200)
        api(MEMBER, "GET", lineupPath, 200)
        val positions = lineup.jsonObject.getValue("positions").jsonArray
        assertEquals(2, positions.size)
        assertTrue(positions.all { it.jsonObject["userId"] is JsonNull || it.jsonObject["userId"] == null })
        val firstSlot = positions.first().jsonObject.getValue("id").jsonPrimitive.content
        val secondSlot = positions.last().jsonObject.getValue("id").jsonPrimitive.content
        api(BOARD, "PUT", "$lineupPath/positions", 422, """{"version":1,"assignments":[{"slotId":"missing","userId":"adult"}]}""")
        api(
            BOARD, "PUT", "$lineupPath/positions", 422,
            """{"version":1,"assignments":[{"slotId":"$firstSlot","userId":"adult"},{"slotId":"$secondSlot","userId":"adult"}]}""",
        )
        val assigned = api(
            BOARD, "PUT", "$lineupPath/positions", 200,
            """{"version":1,"assignments":[{"slotId":"$firstSlot","userId":"adult"},{"slotId":"$secondSlot","userId":"minor"}]}""",
        )
        val conflict = api(
            BOARD, "PUT", "$lineupPath/positions", 409,
            """{"version":1,"assignments":[{"slotId":"$firstSlot","userId":"adult"}]}""",
        ).jsonObject.getValue("error").jsonObject
        assertEquals("version_conflict", conflict.getValue("code").jsonPrimitive.content)
        assertEquals(assigned, conflict.getValue("current"))
        val geometry = assigned.jsonObject.getValue("positions").jsonArray.map {
            Triple(
                it.jsonObject.getValue("x").jsonPrimitive.content,
                it.jsonObject.getValue("y").jsonPrimitive.content,
                it.jsonObject.getValue("z").jsonPrimitive.content,
            )
        }
        assertEquals(listOf("0" to "0" to "0", "0" to "0" to "2").map { Triple(it.first.first, it.first.second, it.second) }, geometry)

        val retired = api(BOARD, "POST", FIGURES, 201, """{"name":"Old","status":"retired"}""").resourceId
        api(null, "GET", "$PUBLIC/figures/$retired", 404)
        api(null, "GET", "$PUBLIC/position-types", 200)
        val listed = api(null, "GET", "$PUBLIC/figures", 200).jsonObject.getValue("items").jsonArray.single()
        val detail = api(null, "GET", "$PUBLIC/figures/$id", 200)
        assertEquals(listed, detail)
        assertFalse("videoUrl" in detail.jsonObject)
        val publicSlots = detail.jsonObject.getValue("defaultTemplate").jsonObject.getValue("slots").jsonArray
        assertEquals(2, publicSlots.size)
        assertTrue(publicSlots.none { "userId" in it.jsonObject })
        val filtered = api(MEMBER, "GET", "$FIGURES?status=learning&q=tow", 200)
        assertEquals(id, filtered.jsonObject.getValue("items").jsonArray.single().resourceId)
        api(BOARD, "PATCH", path, 200, """{"version":1,"description":"assaig"}""")
        val png = ByteArrayOutputStream().apply {
            ImageIO.write(BufferedImage(24, 24, BufferedImage.TYPE_INT_RGB), "png", this)
        }.toByteArray()
        val upload = client.put("$path/image") {
            bearerAuth(tokens.getValue(BOARD))
            setBody(MultiPartFormDataContent(formData {
                append("file", png, Headers.build {
                    append(HttpHeaders.ContentType, "image/png")
                    append(HttpHeaders.ContentDisposition, "filename=\"figure.png\"")
                })
            }))
        }
        assertEquals(200, upload.status.value, upload.bodyAsText())
        api(BOARD, "DELETE", "$path/image", 204)
        api(BOARD, "DELETE", lineupPath, 204)
        api(BOARD, "DELETE", path, 204)
        api(BOARD, "DELETE", templatePath, 204)
    }
}
