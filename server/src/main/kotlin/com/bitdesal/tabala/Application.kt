package com.bitdesal.tabala

import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.di.serverModules
import com.bitdesal.tabala.error.installErrorHandling
import com.bitdesal.tabala.http.JsonBodyLimitPlugin
import com.bitdesal.tabala.routes.registerHealthRoutes
import com.bitdesal.tabala.http.TrustedProxyPlugin
import com.bitdesal.tabala.http.configureCredentialedCors
import com.bitdesal.tabala.http.configurePublicGetCors
import com.bitdesal.tabala.http.configureRequestLogging
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.http.*
import org.koin.ktor.plugin.Koin
import org.koin.logger.slf4jLogger

private const val SERVER_VERSION = "1.0.0"

fun main() {
    val config = EnvConfig.fromEnv()
    val server = embeddedServer(Netty, host = config.host, port = config.port) {
        module(config)
    }
    Runtime.getRuntime().addShutdownHook(
        Thread {
            server.stop(gracePeriodMillis = 1_000, timeoutMillis = 5_000)
        },
    )
    server.start(wait = true)
}

fun Application.module(
    config: EnvConfig,
    databaseAccess: DatabaseAccess = openDatabaseAccess(config.dbPath),
) {
    monitor.subscribe(ApplicationStopped) {
        databaseAccess.close()
    }

    install(Koin) {
        slf4jLogger()
        modules(serverModules(config, databaseAccess))
    }
    install(TrustedProxyPlugin)
    configureRequestLogging(config.logLevel)
    install(ContentNegotiation) {
        json()
    }
    install(JsonBodyLimitPlugin)
    installErrorHandling()

    // Public routes use open GET CORS; credentialed CORS must not wrap them (nested CORS duplicates ACAO).
    routing {
        route("/api/v1/public") {
            configurePublicGetCors()
            get {
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }

    routing {
        configureCredentialedCors(config)
        registerHealthRoutes(databaseAccess, SERVER_VERSION)
        route("/api/v1") {
            // Future authenticated /api/v1/* routes (not under public).
        }
    }
}