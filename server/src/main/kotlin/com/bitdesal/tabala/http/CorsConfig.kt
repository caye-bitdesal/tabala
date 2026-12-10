package com.bitdesal.tabala.http

import com.bitdesal.tabala.config.EnvConfig
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.routing.*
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
}

fun Route.configurePublicCors() {
    install(CORS) {
        anyHost()
        allowMethod(HttpMethod.Options)
        allowMethod(HttpMethod.Get)
        allowHeader(HttpHeaders.ContentType)
        allowCredentials = false
    }
}
