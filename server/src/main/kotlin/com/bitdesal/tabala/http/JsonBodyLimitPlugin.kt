package com.bitdesal.tabala.http

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.request.*
import io.ktor.utils.io.*

const val MAX_JSON_BODY_BYTES = 1_048_576L

class JsonBodyTooLargeException : Exception("JSON body exceeds $MAX_JSON_BODY_BYTES bytes")

private fun ApplicationCall.appliesJsonBodyLimit(): Boolean {
    if (request.httpMethod == HttpMethod.Get || request.httpMethod == HttpMethod.Head) return false
    val type = request.contentType().withoutParameters()
    if (type.match(ContentType.MultiPart.Any)) return false
    if (!type.match(ContentType.Application.Json) && type != ContentType.Text.Plain) return false
    return true
}

val JsonBodyLimitPlugin = createApplicationPlugin(name = "JsonBodyLimitPlugin") {
    onCall { call ->
        if (!call.appliesJsonBodyLimit()) return@onCall
        val length = call.request.contentLength()
        if (length != null && length > MAX_JSON_BODY_BYTES) {
            throw JsonBodyTooLargeException()
        }
    }

    onCallReceive { call ->
        if (!call.appliesJsonBodyLimit()) return@onCallReceive
        transformBody { channel ->
            limitJsonBodyBytes(channel)
        }
    }
}

@OptIn(InternalAPI::class)
private suspend fun limitJsonBodyBytes(channel: ByteReadChannel): ByteReadChannel {
    val maxBytes = MAX_JSON_BODY_BYTES
    val buffer = channel.readBuffer(maxBytes + 1)
    if (buffer.size > maxBytes) throw JsonBodyTooLargeException()
    if (!channel.readBuffer.exhausted()) throw JsonBodyTooLargeException()
    if (!channel.isClosedForRead && channel.awaitContent(1)) {
        throw JsonBodyTooLargeException()
    }
    return ByteReadChannel(buffer)
}