package com.bitdesal.tabala.platform

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.util.AttributeKey

val IncludeBrowserCredentialsKey: AttributeKey<Boolean> = AttributeKey("TabalaIncludeBrowserCredentials")

expect fun createPlatformHttpClientEngine(): HttpClientEngine

/**
 * Marks a request to include browser cookies (`credentials: "include"`),
 * required for `/api/v1/auth/` endpoints on Web.
 */
fun HttpRequestBuilder.includeBrowserCredentials() {
    attributes.put(IncludeBrowserCredentialsKey, true)
}
