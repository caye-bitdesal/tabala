package com.bitdesal.tabala.routes

import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenApiRoutesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun dbPath() = tempFolder.root.resolve("app.db").absolutePath

    @Test
    fun `GET openapi yaml returns 200 YAML when docs enabled`() = testApplication {
        val config = testEnvConfig(dbPath()).copy(enableApiDocs = true)
        application { module(config, openDatabaseAccess(config.dbPath)) }

        val response = client.get("/api/v1/openapi.yaml")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("application/yaml; charset=UTF-8", response.headers[HttpHeaders.ContentType])
        assertEquals("nosniff", response.headers["X-Content-Type-Options"])
        assertTrue(response.bodyAsText().startsWith("openapi: 3.1.0"))
    }

    @Test
    fun `GET openapi yaml stays public when ENABLE_API_DOCS is false`() = testApplication {
        val config = testEnvConfig(dbPath()).copy(enableApiDocs = false)
        application { module(config, openDatabaseAccess(config.dbPath)) }

        val response = client.get("/api/v1/openapi.yaml")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.bodyAsText().startsWith("openapi: 3.1.0"))
    }

    @Test
    fun `GET docs returns read-only vendored Swagger UI HTML when enabled`() = testApplication {
        val config = testEnvConfig(dbPath()).copy(enableApiDocs = true)
        application { module(config, openDatabaseAccess(config.dbPath)) }

        val response = client.get("/api/v1/docs")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.headers[HttpHeaders.ContentType]?.startsWith("text/html") == true)
        assertEquals("nosniff", response.headers["X-Content-Type-Options"])

        val html = response.bodyAsText()
        assertTrue(html.contains("/api/v1/openapi.yaml"))
        assertTrue(html.contains("supportedSubmitMethods: []"))
        assertTrue(html.contains("validatorUrl: null"))
        assertTrue(html.contains("/api/v1/docs/swagger-ui-bundle.js"))
        assertTrue(html.contains("/api/v1/docs/swagger-ui.css"))
        assertFalse(html.contains("unpkg.com"))
        assertFalse(html.contains("jsdelivr"))
        assertFalse(html.contains("cdnjs"))
    }

    @Test
    fun `GET vendored Swagger UI assets return 200 when enabled and 404 for unknown asset`() = testApplication {
        val config = testEnvConfig(dbPath()).copy(enableApiDocs = true)
        application { module(config, openDatabaseAccess(config.dbPath)) }

        val jsResponse = client.get("/api/v1/docs/swagger-ui-bundle.js")
        assertEquals(HttpStatusCode.OK, jsResponse.status)
        assertTrue(jsResponse.headers[HttpHeaders.ContentType]?.contains("javascript") == true)
        assertTrue(jsResponse.bodyAsText().isNotEmpty())

        val cssResponse = client.get("/api/v1/docs/swagger-ui.css")
        assertEquals(HttpStatusCode.OK, cssResponse.status)
        assertTrue(cssResponse.headers[HttpHeaders.ContentType]?.startsWith("text/css") == true)
        assertTrue(cssResponse.bodyAsText().isNotEmpty())

        val missingResponse = client.get("/api/v1/docs/does-not-exist.js")
        assertEquals(HttpStatusCode.NotFound, missingResponse.status)
    }

    @Test
    fun `GET docs and assets return 404 when ENABLE_API_DOCS is false`() = testApplication {
        val config = testEnvConfig(dbPath()).copy(enableApiDocs = false)
        application { module(config, openDatabaseAccess(config.dbPath)) }

        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/docs").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/docs/swagger-ui-bundle.js").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/api/v1/docs/swagger-ui.css").status)
    }
}
