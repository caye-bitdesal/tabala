package com.bitdesal.tabala.http

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.request.*
import org.slf4j.event.Level

fun Application.configureRequestLogging(logLevel: String) {
    install(CallLogging) {
        level = when (logLevel.uppercase()) {
            "TRACE" -> Level.TRACE
            "DEBUG" -> Level.DEBUG
            "WARN" -> Level.WARN
            "ERROR" -> Level.ERROR
            else -> Level.INFO
        }
        filter { call -> call.request.path().isNotEmpty() }
        format { call ->
            val status = call.response.status()?.value ?: "-"
            val duration = call.processingTimeMillis()
            val userId = call.attributes.getOrNull(RequestUserIdKey) ?: "-"
            val path = call.request.path()
            "${call.request.httpMethod.value} $path $status ${duration}ms user=$userId"
        }
    }
}