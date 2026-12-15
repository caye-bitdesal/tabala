package com.bitdesal.tabala.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sun.net.httpserver.HttpServer
import java.io.Closeable
import java.math.BigInteger
import java.net.InetSocketAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.time.Instant
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger

class TestJwksServer(
    val kid: String = "test-kid-1",
    @Volatile var cacheControlHeader: String = "public, max-age=300",
    @Volatile var respondWithError: Boolean = false,
) : Closeable {

    private val keyPair: KeyPair = generateRsaKeyPair()
    private val publicKey: RSAPublicKey get() = keyPair.public as RSAPublicKey
    private val privateKey: RSAPrivateKey get() = keyPair.private as RSAPrivateKey
    private val requests = AtomicInteger(0)

    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/certs") { exchange ->
            requests.incrementAndGet()
            if (respondWithError) {
                exchange.sendResponseHeaders(503, -1)
                exchange.close()
                return@createContext
            }
            val body = jwksJson().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            if (cacheControlHeader.isNotBlank()) {
                exchange.responseHeaders.add("Cache-Control", cacheControlHeader)
            }
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        start()
    }

    val jwksUrl: String
        get() = "http://127.0.0.1:${server.address.port}/certs"

    val requestCount: Int
        get() = requests.get()

    fun signIdToken(
        sub: String = "google-sub-123",
        email: String = "member@example.com",
        emailVerified: Boolean? = true,
        aud: String = "test-client.apps.googleusercontent.com",
        iss: String = "https://accounts.google.com",
        issuedAt: Instant = Instant.now().minusSeconds(10),
        expiresAt: Instant = Instant.now().plusSeconds(600),
        nonce: String? = null,
        name: String? = "Laia",
        keyId: String = kid,
        signingPrivateKey: RSAPrivateKey = privateKey,
    ): String {
        val builder = JWT.create()
            .withKeyId(keyId)
            .withIssuer(iss)
            .withAudience(aud)
            .withSubject(sub)
            .withIssuedAt(issuedAt)
            .withExpiresAt(expiresAt)
            .withClaim("email", email)
        if (emailVerified != null) {
            builder.withClaim("email_verified", emailVerified)
        }
        if (nonce != null) {
            builder.withClaim("nonce", nonce)
        }
        if (name != null) {
            builder.withClaim("name", name)
        }
        return builder.sign(Algorithm.RSA256(null, signingPrivateKey))
    }

    private fun jwksJson(): String {
        val n = encodeUnsignedBase64Url(publicKey.modulus)
        val e = encodeUnsignedBase64Url(publicKey.publicExponent)
        return """{"keys":[{"kty":"RSA","alg":"RS256","use":"sig","kid":"$kid","n":"$n","e":"$e"}]}"""
    }

    override fun close() {
        server.stop(0)
    }

    companion object {
        fun generateRsaKeyPair(): KeyPair =
            KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

        private fun encodeUnsignedBase64Url(value: BigInteger): String {
            val raw = value.toByteArray()
            val unsigned = if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
            return Base64.getUrlEncoder().withoutPadding().encodeToString(unsigned)
        }
    }
}
