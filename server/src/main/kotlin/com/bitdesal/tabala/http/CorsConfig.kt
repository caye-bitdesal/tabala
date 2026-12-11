package com.bitdesal.tabala.http

import com.bitdesal.tabala.config.EnvConfig
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import java.net.URI

fun Application.configureCors(config: EnvConfig) {
    install(CORS) {
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowCredentials = true
        config.corsOrigins.forEach { origin ->
            val uri = URI(origin)
            val host = uri.host ?: return@forEach
            val scheme = uri.scheme ?: "https"
            allowHost(host, listOf(scheme))
        }
    }
    install(PublicGetCorsPlugin)
}

private val PublicGetCorsPlugin = createApplicationPlugin(name = "PublicGetCorsPlugin") {
    onCall { call ->
        val path = call.request.path()
        if (!path.startsWith("/api/v1/public/")) return@onCall
        if (call.request.httpMethod != HttpMethod.Get && call.request.httpMethod != HttpMethod.Options) return@onCall

        call.response.headers.append(HttpHeaders.AccessControlAllowOrigin, "*")
        call.response.headers.append(HttpHeaders.AccessControlAllowMethods, "GET, OPTIONS")
        call.response.headers.append(HttpHeaders.AccessControlAllowHeaders, "Content-Type")
        if (call.request.httpMethod == HttpMethod.Options) {
            call.respond(HttpStatusCode.OK)
        }
    }
}