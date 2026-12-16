package com.bitdesal.tabala.config

import java.util.Base64

data class EnvConfig(
    val host: String,
    val port: Int,
    val dbPath: String,
    val filesDir: String,
    val jwtSecret: String,
    val jwtSecretPrevious: String?,
    val googleClientIds: List<String>,
    val googleJwksUrl: String,
    val cookieDomain: String?,
    val enableApiDocs: Boolean,
    val publicBaseUrl: String,
    val corsOrigins: List<String>,
    val bootstrapAdminEmail: String?,
    val dipuCatalogLimit: Int,
    val logLevel: String,
    val rateLimitingEnabled: Boolean = true,
) {
    companion object {
        private const val DEFAULT_HOST = "127.0.0.1"
        private const val DEFAULT_PORT = 8080
        private const val DEFAULT_GOOGLE_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs"
        private const val DEFAULT_ENABLE_API_DOCS = true
        private const val DEFAULT_DIPU_CATALOG_LIMIT = 5
        private const val DEFAULT_LOG_LEVEL = "INFO"
        private const val DEFAULT_RATE_LIMITING_ENABLED = true
        private const val MIN_JWT_SECRET_BYTES = 32

        private val MANDATORY_KEYS = listOf(
            "DB_PATH",
            "FILES_DIR",
            "JWT_SECRET",
            "GOOGLE_CLIENT_IDS",
            "PUBLIC_BASE_URL",
            "CORS_ORIGINS",
        )

        fun fromEnv(env: Map<String, String> = System.getenv()): EnvConfig {
            val missing = MANDATORY_KEYS.filter { env[it].isNullOrBlank() }
            val invalid = mutableListOf<String>()

            val jwtSecret = env["JWT_SECRET"]?.takeIf { it.isNotBlank() }
            if (jwtSecret != null && jwtSecretByteLength(jwtSecret) < MIN_JWT_SECRET_BYTES) {
                invalid += "JWT_SECRET must be at least $MIN_JWT_SECRET_BYTES bytes (after Base64 decode if applicable)"
            }

            val corsRaw = env["CORS_ORIGINS"]
            val corsOrigins = corsRaw
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()
            if (corsRaw != null && corsOrigins.isEmpty()) {
                invalid += "CORS_ORIGINS must contain at least one origin"
            }

            val dipuLimit = env["DIPU_CATALOG_LIMIT"]?.toIntOrNull() ?: DEFAULT_DIPU_CATALOG_LIMIT
            if (dipuLimit <= 0) {
                invalid += "DIPU_CATALOG_LIMIT must be greater than 0"
            }

            val port = env["APP_PORT"]?.toIntOrNull()
            if (env["APP_PORT"] != null && port == null) {
                invalid += "APP_PORT must be a valid integer"
            }

            when {
                missing.isNotEmpty() -> throw EnvConfigException(
                    "Missing mandatory environment variables: ${missing.joinToString(", ")}",
                )
                invalid.isNotEmpty() -> throw EnvConfigException(
                    "Invalid environment configuration: ${invalid.joinToString("; ")}",
                )
            }

            return EnvConfig(
                host = env["APP_HOST"]?.takeIf { it.isNotBlank() } ?: DEFAULT_HOST,
                port = port ?: DEFAULT_PORT,
                dbPath = env["DB_PATH"]!!,
                filesDir = env["FILES_DIR"]!!,
                jwtSecret = jwtSecret!!,
                jwtSecretPrevious = env["JWT_SECRET_PREVIOUS"]?.takeIf { it.isNotBlank() },
                googleClientIds = env["GOOGLE_CLIENT_IDS"]!!
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() },
                googleJwksUrl = env["GOOGLE_JWKS_URL"]?.takeIf { it.isNotBlank() } ?: DEFAULT_GOOGLE_JWKS_URL,
                cookieDomain = env["COOKIE_DOMAIN"]?.takeIf { it.isNotBlank() },
                enableApiDocs = env["ENABLE_API_DOCS"]?.toBooleanStrictOrNull() ?: DEFAULT_ENABLE_API_DOCS,
                publicBaseUrl = env["PUBLIC_BASE_URL"]!!,
                corsOrigins = corsOrigins,
                bootstrapAdminEmail = env["BOOTSTRAP_ADMIN_EMAIL"]?.takeIf { it.isNotBlank() },
                dipuCatalogLimit = dipuLimit,
                logLevel = env["LOG_LEVEL"]?.takeIf { it.isNotBlank() } ?: DEFAULT_LOG_LEVEL,
                rateLimitingEnabled = env["RATE_LIMITING_ENABLED"]?.toBooleanStrictOrNull()
                    ?: DEFAULT_RATE_LIMITING_ENABLED,
            )
        }

        internal fun jwtSecretByteLength(secret: String): Int {
            return try {
                val decoded = Base64.getDecoder().decode(secret)
                if (decoded.isNotEmpty()) decoded.size else secret.toByteArray(Charsets.UTF_8).size
            } catch (_: IllegalArgumentException) {
                secret.toByteArray(Charsets.UTF_8).size
            }
        }
    }
}

class EnvConfigException(message: String) : RuntimeException(message)