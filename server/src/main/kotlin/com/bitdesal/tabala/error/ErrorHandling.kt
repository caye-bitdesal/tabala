package com.bitdesal.tabala.error

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.http.JsonBodyTooLargeException
import io.ktor.http.*
import io.ktor.serialization.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import kotlinx.serialization.json.JsonElement
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("ErrorHandling")

class AppException(
    val httpStatus: HttpStatusCode,
    val errorCode: String,
    override val message: String,
    val fields: Map<String, String>? = null,
    val current: JsonElement? = null,
) : RuntimeException(message)

fun Application.installErrorHandling() {
    install(StatusPages) {
        exception<AppException> { call, cause ->
            call.respondError(
                cause.httpStatus,
                cause.errorCode,
                cause.message,
                cause.fields,
                cause.current,
            )
        }
        exception<JsonBodyTooLargeException> { call, _ ->
            call.respondError(
                HttpStatusCode.PayloadTooLarge,
                "file_too_large",
                "El fitxer o cos de la petició és massa gran.",
            )
        }
        exception<JsonConvertException> { call, _ ->
            respondInvalidJson(call)
        }
        exception<BadRequestException> { call, cause ->
            if (cause.isJsonBodyConversionFailure()) {
                respondInvalidJson(call)
            } else {
                call.respondError(
                    HttpStatusCode.BadRequest,
                    "bad_request",
                    "La petició no és vàlida.",
                )
            }
        }
        exception<Throwable> { call, cause ->
            logger.error("Unhandled exception on {} {}", call.request.httpMethod, call.request.path(), cause)
            call.respondError(
                HttpStatusCode.InternalServerError,
                "internal_error",
                "S'ha produït un error intern. Torna-ho a provar més tard.",
            )
        }
    }
}

private fun BadRequestException.isJsonBodyConversionFailure(): Boolean {
    if (cause is JsonConvertException) return true
    return message?.contains("convert request body", ignoreCase = true) == true
}

private suspend fun respondInvalidJson(call: ApplicationCall) {
    call.respondError(
        HttpStatusCode.BadRequest,
        "invalid_json",
        "El JSON de la petició no és vàlid.",
    )
}

private suspend fun ApplicationCall.respondError(
    status: HttpStatusCode,
    code: String,
    message: String,
    fields: Map<String, String>? = null,
    current: JsonElement? = null,
) {
    respond(status, ApiErrorResponse(ApiErrorDetail(code = code, message = message, fields = fields, current = current)))
}