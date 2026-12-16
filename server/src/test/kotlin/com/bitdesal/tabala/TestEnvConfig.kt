package com.bitdesal.tabala

import com.bitdesal.tabala.config.EnvConfig

fun testEnvConfig(
    dbPath: String,
    filesDir: String = dbPath.substringBeforeLast('/') + "/files",
): EnvConfig = EnvConfig(
    host = "127.0.0.1",
    port = 8080,
    dbPath = dbPath,
    filesDir = filesDir,
    jwtSecret = "local-test-jwt-secret-at-least-32-bytes-long!",
    jwtSecretPrevious = null,
    googleClientIds = listOf("test-client.apps.googleusercontent.com"),
    googleJwksUrl = "https://www.googleapis.com/oauth2/v3/certs",
    cookieDomain = null,
    enableApiDocs = true,
    publicBaseUrl = "http://localhost:8080",
    corsOrigins = listOf("http://localhost:3000"),
    bootstrapAdminEmail = null,
    dipuCatalogLimit = 5,
    logLevel = "WARN",
    rateLimitingEnabled = true,
)