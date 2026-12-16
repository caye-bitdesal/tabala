package com.bitdesal.tabala.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EnvConfigTest {

    private fun validEnv(): Map<String, String> = mapOf(
        "DB_PATH" to "/tmp/db.sqlite",
        "FILES_DIR" to "/tmp/files",
        "JWT_SECRET" to "local-dev-jwt-secret-must-be-32-bytes-min!",
        "GOOGLE_CLIENT_IDS" to "123.apps.googleusercontent.com",
        "PUBLIC_BASE_URL" to "https://api.example.com",
        "CORS_ORIGINS" to "https://admin.example.com",
    )

    @Test
    fun `missing mandatory variable fails with clear message`() {
        val env = validEnv() - "DB_PATH"
        val error = assertFailsWith<EnvConfigException> { EnvConfig.fromEnv(env) }
        assertTrue(error.message!!.contains("DB_PATH"))
        assertTrue(error.message!!.contains("Missing mandatory"))
    }

    @Test
    fun `short JWT_SECRET fails startup`() {
        val env = validEnv() + ("JWT_SECRET" to "too-short")
        val error = assertFailsWith<EnvConfigException> { EnvConfig.fromEnv(env) }
        assertTrue(error.message!!.contains("JWT_SECRET"))
    }

    @Test
    fun `optional variables use documented defaults`() {
        val config = EnvConfig.fromEnv(validEnv())
        assertEquals("127.0.0.1", config.host)
        assertEquals(true, config.enableApiDocs)
        assertEquals(8080, config.port)
        assertEquals(true, config.rateLimitingEnabled)
    }

    @Test
    fun `RATE_LIMITING_ENABLED can be disabled via environment`() {
        val config = EnvConfig.fromEnv(validEnv() + ("RATE_LIMITING_ENABLED" to "false"))
        assertEquals(false, config.rateLimitingEnabled)
    }
}