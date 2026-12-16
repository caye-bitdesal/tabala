package com.bitdesal.tabala.http

import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.util.AttributeKey

val ResolvedClientIpKey = AttributeKey<String>("ResolvedClientIp")

private val LOOPBACK_HOSTS = setOf(
    "127.0.0.1",
    "localhost",
    "::1",
    "0:0:0:0:0:0:0:1",
    "::ffff:127.0.0.1",
)

class TrustedProxyConfig {
    var peerHostResolver: (ApplicationCall) -> String = { it.request.local.remoteHost }
}

val TrustedProxyPlugin = createApplicationPlugin(
    name = "TrustedProxyPlugin",
    createConfiguration = ::TrustedProxyConfig,
) {
    val resolvePeer = pluginConfig.peerHostResolver
    onCall { call ->
        val resolved = resolveClientIp(
            peerHost = resolvePeer(call),
            xForwardedFor = call.request.headers["X-Forwarded-For"],
        )
        call.attributes.put(ResolvedClientIpKey, resolved)
    }
}

fun ApplicationCall.resolvedClientIp(): String =
    attributes.getOrNull(ResolvedClientIpKey) ?: resolveClientIp(
        peerHost = request.local.remoteHost,
        xForwardedFor = request.headers["X-Forwarded-For"],
    )

internal fun resolveClientIp(peerHost: String, xForwardedFor: String?): String {
    val normalizedPeer = peerHost.trim()
    if (normalizedPeer in LOOPBACK_HOSTS && xForwardedFor != null) {
        val forwarded = xForwardedFor
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .lastOrNull { it !in LOOPBACK_HOSTS }
        if (forwarded != null) {
            return forwarded
        }
    }
    return normalizedPeer
}
