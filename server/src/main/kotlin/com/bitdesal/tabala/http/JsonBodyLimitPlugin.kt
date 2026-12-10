package com.bitdesal.tabala.http

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.request.*

const val MAX_JSON_BODY_BYTES = 1_048_576L

class JsonBodyTooLargeException : Exception("JSON body exceeds $MAX_JSON_BODY_BYTES bytes")

val JsonBodyLimitPlugin = createApplicationPlugin(name = "JsonBodyLimitPlugin") {
    onCallReceive { call ->
        val type = call.request.contentType().withoutParameters()
        if (type.match(ContentType.MultiPart.Any)) return@onCallReceive
        if (!type.match(ContentType.Application.Json) && type != ContentType.Text.Plain) return@onCallReceive

        val length = call.request.contentLength()
        if (length != null && length > MAX_JSON_BODY_BYTES) {
            throw JsonBodyTooLargeException()
        }
    }
}