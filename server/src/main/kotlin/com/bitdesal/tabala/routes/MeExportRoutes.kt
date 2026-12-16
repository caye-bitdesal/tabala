package com.bitdesal.tabala.routes

import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.requireAuthPrincipal
import com.bitdesal.tabala.me.MeExportService
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.time.Clock
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val MADRID_ZONE: ZoneId = ZoneId.of("Europe/Madrid")
private val EXPORT_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

fun Route.registerMeExportRoutes(
    meExportService: MeExportService,
    clock: Clock = Clock.systemUTC(),
) {
    authenticate(AUTH_JWT_PROVIDER) {
        get("/me/export") {
            val principal = call.requireAuthPrincipal()
            val export = meExportService.exportForUser(
                userId = principal.userId,
                currentSessionId = principal.sessionId,
            )
            val dateStamp = EXPORT_DATE_FORMATTER.format(clock.instant().atZone(MADRID_ZONE).toLocalDate())
            call.response.header(
                HttpHeaders.ContentDisposition,
                """attachment; filename="muixeranga-dades-$dateStamp.json"""",
            )
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            call.respond(HttpStatusCode.OK, export)
        }
    }
}
