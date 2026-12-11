package com.bitdesal.tabala.routes

import com.bitdesal.tabala.database.DatabaseAccess
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
    val version: String,
    val db: String,
)

fun Route.registerHealthRoutes(databaseAccess: DatabaseAccess, version: String) {
    get("/api/health") {
        val dbOk = databaseAccess.ping()
        if (dbOk) {
            call.respond(HttpStatusCode.OK, HealthResponse(status = "ok", version = version, db = "ok"))
        } else {
            call.respond(
                HttpStatusCode.ServiceUnavailable,
                HealthResponse(status = "error", version = version, db = "error"),
            )
        }
    }
}