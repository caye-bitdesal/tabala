package com.bitdesal.tabala.http

import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.request.*
import io.ktor.util.*

val ResolvedClientIpKey = AttributeKey<String>("ResolvedClientIp")

private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "::1", "0:0:0:0:0:0:0:1")

val TrustedProxyPlugin = createApplicationPlugin(name = "TrustedProxyPlugin") {
    onCall { call ->
        call.attributes.put(ResolvedClientIpKey, call.resolveClientIpDirect())
    }
}

fun ApplicationCall.resolvedClientIp(): String =
    attributes.getOrNull(ResolvedClientIpKey) ?: resolveClientIpDirect()

private fun ApplicationCall.resolveClientIpDirect(): String {
    val peer = request.local.remoteHost
    if (peer in LOOPBACK_HOSTS) {
        val forwarded = request.headers["X-Forwarded-For"]
            ?.split(',')
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (forwarded != null) return forwarded
    }
    return peer
}