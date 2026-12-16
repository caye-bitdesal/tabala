package com.bitdesal.tabala.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.error.AppException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigInteger
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.KeyFactory
import java.security.interfaces.RSAPublicKey
import java.security.spec.RSAPublicKeySpec
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Base64

private const val CLOCK_SKEW_SECONDS = 60L
private const val DEFAULT_JWKS_CACHE_SECONDS = 300L
private const val MAX_JWKS_CACHE_SECONDS = 86_400L
private const val REFRESH_COOLDOWN_SECONDS = 5L
private const val HTTP_TIMEOUT_SECONDS = 10L
private val ALLOWED_ISSUERS = setOf("accounts.google.com", "https://accounts.google.com")
private val MAX_AGE_REGEX = Regex("""(?i)(?:^|,|\s)max-age\s*=\s*(\d+)""")

data class VerifiedGoogleIdentity(
    val googleSub: String,
    val email: String,
    val name: String? = null,
)

interface GoogleIdTokenService {
    suspend fun verify(idToken: String, expectedNonce: String? = null): VerifiedGoogleIdentity
}

class JwksGoogleIdTokenService(
    private val jwksUrl: String,
    private val allowedClientIds: Set<String>,
    private val clock: Clock = Clock.systemUTC(),
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(HTTP_TIMEOUT_SECONDS))
        .build(),
) : GoogleIdTokenService {

    constructor(
        config: EnvConfig,
        clock: Clock = Clock.systemUTC(),
    ) : this(
        jwksUrl = config.googleJwksUrl,
        allowedClientIds = config.googleClientIds.toSet(),
        clock = clock,
    )

    private data class CachedKeys(
        val keysByKid: Map<String, RSAPublicKey>,
        val fetchedAt: Instant,
        val expiresAt: Instant,
    )

    private val mutex = Mutex()

    @Volatile
    private var cache: CachedKeys? = null

    @Volatile
    private var lastFetchAttempt: Instant? = null

    override suspend fun verify(idToken: String, expectedNonce: String?): VerifiedGoogleIdentity {
        if (idToken.isBlank()) {
            throw invalidGoogleToken()
        }

        val decoded = try {
            JWT.decode(idToken)
        } catch (_: Exception) {
            throw invalidGoogleToken()
        }

        if (decoded.algorithm != "RS256") {
            throw invalidGoogleToken()
        }
        val kid = decoded.keyId?.takeIf { it.isNotBlank() } ?: throw invalidGoogleToken()

        val publicKey = resolveKey(kid) ?: throw invalidGoogleToken()

        try {
            Algorithm.RSA256(publicKey, null).verify(decoded)
        } catch (_: Exception) {
            throw invalidGoogleToken()
        }

        val now = clock.instant()
        val expiresAt = decoded.expiresAtAsInstant ?: throw invalidGoogleToken()
        val issuedAt = decoded.issuedAtAsInstant ?: throw invalidGoogleToken()
        if (expiresAt.isBefore(now.minusSeconds(CLOCK_SKEW_SECONDS))) {
            throw invalidGoogleToken()
        }
        if (issuedAt.isAfter(now.plusSeconds(CLOCK_SKEW_SECONDS))) {
            throw invalidGoogleToken()
        }
        val notBefore = decoded.notBeforeAsInstant
        if (notBefore != null && notBefore.isAfter(now.plusSeconds(CLOCK_SKEW_SECONDS))) {
            throw invalidGoogleToken()
        }

        if (decoded.issuer !in ALLOWED_ISSUERS) {
            throw invalidGoogleToken()
        }

        val audiences = decoded.audience ?: emptyList()
        val validAudience = when (audiences.size) {
            0 -> false
            1 -> audiences.single() in allowedClientIds
            else -> audiences.any { it in allowedClientIds } &&
                decoded.getClaim("azp").asString() in allowedClientIds
        }
        if (!validAudience) {
            throw invalidGoogleToken()
        }

        if (decoded.getClaim("email_verified").asBoolean() != true) {
            throw invalidGoogleToken()
        }

        if (expectedNonce != null) {
            val tokenNonce = decoded.getClaim("nonce").asString()
            if (expectedNonce.isBlank() || tokenNonce != expectedNonce) {
                throw invalidGoogleToken()
            }
        }

        val googleSub = decoded.subject?.trim()?.takeIf { it.isNotEmpty() } ?: throw invalidGoogleToken()
        val email = decoded.getClaim("email").asString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: throw invalidGoogleToken()
        val name = decoded.getClaim("name").asString()?.trim()?.takeIf { it.isNotEmpty() }

        return VerifiedGoogleIdentity(
            googleSub = googleSub,
            email = email,
            name = name,
        )
    }

    private suspend fun resolveKey(kid: String): RSAPublicKey? {
        val now = clock.instant()
        val snapshot = cache
        if (snapshot != null && now.isBefore(snapshot.expiresAt)) {
            snapshot.keysByKid[kid]?.let { return it }
            if (!now.isAfter(snapshot.fetchedAt.plusSeconds(REFRESH_COOLDOWN_SECONDS))) {
                return null
            }
        } else if (isWithinFetchCooldown(now)) {
            return snapshot?.keysByKid[kid]
        }

        return mutex.withLock {
            val currentTime = clock.instant()
            val latest = cache
            if (latest != null && currentTime.isBefore(latest.expiresAt)) {
                latest.keysByKid[kid]?.let { return@withLock it }
                if (!currentTime.isAfter(latest.fetchedAt.plusSeconds(REFRESH_COOLDOWN_SECONDS))) {
                    return@withLock null
                }
            } else if (isWithinFetchCooldown(currentTime)) {
                return@withLock latest?.keysByKid[kid]
            }

            lastFetchAttempt = currentTime
            val refreshed = fetchJwks(currentTime) ?: return@withLock null
            cache = refreshed
            refreshed.keysByKid[kid]
        }
    }

    private fun isWithinFetchCooldown(now: Instant): Boolean {
        val last = lastFetchAttempt ?: return false
        return !now.isAfter(last.plusSeconds(REFRESH_COOLDOWN_SECONDS))
    }

    private suspend fun fetchJwks(now: Instant): CachedKeys? = withContext(Dispatchers.IO) {
        try {
            val request = HttpRequest.newBuilder(URI.create(jwksUrl))
                .GET()
                .timeout(Duration.ofSeconds(HTTP_TIMEOUT_SECONDS))
                .header("Accept", "application/json")
                .build()
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) {
                return@withContext null
            }
            val keys = parseRsaKeys(response.body())
            val ttlSeconds = parseCacheControlTtlSeconds(response.headers().firstValue("Cache-Control").orElse(null))
            CachedKeys(
                keysByKid = keys,
                fetchedAt = now,
                expiresAt = now.plusSeconds(ttlSeconds),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseRsaKeys(body: String): Map<String, RSAPublicKey> {
        val root = Json.parseToJsonElement(body).jsonObject
        val keysArray = root["keys"]?.jsonArray ?: return emptyMap()
        val decoder = Base64.getUrlDecoder()
        val keyFactory = KeyFactory.getInstance("RSA")
        val result = LinkedHashMap<String, RSAPublicKey>()

        for (element in keysArray) {
            val obj = element.jsonObject
            if (obj["kty"]?.jsonPrimitive?.content != "RSA") continue
            val kid = obj["kid"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: continue
            val nRaw = obj["n"]?.jsonPrimitive?.content ?: continue
            val eRaw = obj["e"]?.jsonPrimitive?.content ?: continue
            val modulus = BigInteger(1, decoder.decode(nRaw))
            val exponent = BigInteger(1, decoder.decode(eRaw))
            val publicKey = keyFactory.generatePublic(RSAPublicKeySpec(modulus, exponent)) as RSAPublicKey
            result[kid] = publicKey
        }
        return result
    }

    private fun parseCacheControlTtlSeconds(header: String?): Long {
        if (header.isNullOrBlank()) return DEFAULT_JWKS_CACHE_SECONDS
        val lower = header.lowercase()
        if ("no-store" in lower || "no-cache" in lower) return 0L
        val match = MAX_AGE_REGEX.find(header) ?: return DEFAULT_JWKS_CACHE_SECONDS
        val parsed = match.groupValues[1].toLongOrNull() ?: return DEFAULT_JWKS_CACHE_SECONDS
        return parsed.coerceIn(0L, MAX_JWKS_CACHE_SECONDS)
    }

    private fun invalidGoogleToken(): AppException = AppException(
        httpStatus = HttpStatusCode.Unauthorized,
        errorCode = ErrorCodes.INVALID_GOOGLE_TOKEN,
        message = "El token de Google no és vàlid.",
    )
}
