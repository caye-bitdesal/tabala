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
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.*

private const val USERS = "/api/v1/users"

class UserRoutesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `directory permission matrix and public audience filtering`() = testApplication {
        val config = testEnvConfig(dbPath = temp.root.resolve("users.db").path, filesDir = temp.root.path)
        val db = openDatabaseAccess(config.dbPath)
        val sessions = SessionService(db)
        val jwt = JwtService(config)
        val now = "2026-01-01T00:00:00Z"
        val tokens = AccountRole.entries.associateWith { role ->
            val id = role.name.lowercase()
            db.writeTransaction { driver ->
                val q = TabalaDatabase(driver).authQueries
                q.insertMinimalUser(id, id, "$id@example.org", null, now, now)
                q.insertUserAccount(id, id, "$id@example.org", "active", now, now)
                driver.execute(null, "UPDATE users SET consent_data_processing = 1 WHERE id = '$id'", 0)
            }
            jwt.issue(id, role, sessions.createSession(id, AuthClientType.WEB, "Test").sessionId).token
        }
        application { module(config, db) }
        suspend fun requestAs(role: AccountRole?, verb: String, path: String, json: String? = null, expected: Int): JsonElement {
            val result = client.request(USERS + path) {
                method = HttpMethod.parse(verb)
                role?.let { bearerAuth(tokens.getValue(it)) }
                if (json != null) {
                    contentType(ContentType.Application.Json)
                    setBody(json)
                }
            }
            assertEquals(expected, result.status.value, "$role $verb $path")
            if (expected == 204) return JsonNull
            val body = TabalaJson.parseToJsonElement(result.bodyAsText())
            if (expected == 201 && path.isEmpty()) assertEquals("$USERS/${body.jsonObject["id"]!!.jsonPrimitive.content}", result.headers[HttpHeaders.Location])
            return body
        }
        val board = AccountRole.BOARD
        val admin = AccountRole.ADMIN
        val tech = AccountRole.TECHNICAL
        val member = AccountRole.MEMBER
        val writes = listOf("POST" to "", "PATCH" to "/other", "DELETE" to "/other", "PUT" to "/other/avatar", "DELETE" to "/other/avatar")
        val restricted = listOf("POST" to "/other/account", "PATCH" to "/other/account", "DELETE" to "/other/account",
            "DELETE" to "/other/account/google", "POST" to "/other/anonymize", "DELETE" to "/other?hard=true")
        for ((verb, path) in writes + restricted + listOf("GET" to "", "GET" to "/other")) {
            requestAs(null, verb, path, expected = 401)
            requestAs(member, verb, path, expected = if (verb == "GET" && path.isNotEmpty()) 404 else 403)
            if (verb != "GET") requestAs(tech, verb, path, expected = 403)
            if (verb to path in restricted) requestAs(board, verb, path, expected = 403)
        }
        requestAs(board, "POST", "", """{"name":"Child","birthDate":"2020-01-01"}""", 422)
        requestAs(board, "POST", "", """{"name":"Child","birthDate":"2020-01-01","guardians":[{"name":"Parent"}],"consent":{"publicProfile":true}}""", 201)
        requestAs(board, "POST", "", """{"name":"Inactive","status":"inactive","consent":{"publicProfile":true}}""", 201)
        val created = requestAs(board, "POST", "", """{"name":"Adult","nickname":"Sam","birthDate":"1980-01-01","email":"sam@example.org","notes":"private","documentId":"ABC","consent":{"publicProfile":true}}""", 201).jsonObject
        val path = "/" + created.getValue("id").jsonPrimitive.content
        assertEquals(created, requestAs(board, "GET", path, expected = 200))
        val staff = requestAs(tech, "GET", path, expected = 200).jsonObject
        val filtered = requestAs(tech, "GET", "?q=Sam&isMinor=false&hasAccount=false", expected = 200)
        assertEquals(staff, filtered.jsonObject.getValue("items").jsonArray.single())
        assertTrue(staff.keys.intersect(setOf("birthDate", "email", "notes", "documentId", "account", "guardians", "consent", "preferredLocale")).isEmpty())
        val public = client.get("/api/v1/public/members")
        assertEquals("public, max-age=300", public.headers[HttpHeaders.CacheControl])
        val visible = TabalaJson.parseToJsonElement(public.bodyAsText()).jsonArray.single().jsonObject
        assertEquals("Adult", visible.getValue("name").jsonPrimitive.content)
        assertTrue(visible.keys.all { it in setOf("id", "name", "lastNames", "nickname", "aboutMe", "avatar", "orgRoles") })
        requestAs(board, "PATCH", path, """{"version":1,"nickname":null}""", 200)
        requestAs(board, "PATCH", path, """{"version":1,"name":"Stale"}""", 409)
        val image = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "png", it) }
        val avatar = client.put("$USERS$path/avatar") {
            bearerAuth(tokens.getValue(board))
            setBody(MultiPartFormDataContent(formData {
                append("file", image.toByteArray(), Headers.build {
                    append(HttpHeaders.ContentDisposition, "filename=\"avatar.png\"")
                    append(HttpHeaders.ContentType, "image/png")
                })
            }))
        }
        assertEquals(200, avatar.status.value)
        requestAs(board, "DELETE", "$path/avatar", expected = 204)
        requestAs(admin, "POST", "$path/account", """{"loginEmail":"SAM@example.org","role":"member"}""", 201)
        val version = requestAs(admin, "GET", path, expected = 200).jsonObject["version"]
        requestAs(admin, "PATCH", "$path/account", """{"version":$version,"status":"disabled"}""", 200)
        requestAs(admin, "DELETE", "$path/account/google", expected = 204)
        requestAs(admin, "DELETE", "$path/account", expected = 204)
        requestAs(board, "DELETE", path, expected = 204)
        requestAs(admin, "POST", "$path/anonymize", """{"confirm":false}""", 422)
        requestAs(admin, "POST", "$path/anonymize", """{"confirm":true}""", 204)
        requestAs(admin, "DELETE", "$path?hard=true", expected = 204)
        requestAs(admin, "GET", path, expected = 404)
    }
}
