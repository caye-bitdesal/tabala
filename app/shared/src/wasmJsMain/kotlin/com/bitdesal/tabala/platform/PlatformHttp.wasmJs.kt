@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bitdesal.tabala.platform

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.js.Js
import io.ktor.client.fetch.RequestInit
import org.w3c.fetch.Response
import kotlin.js.Promise

private fun jsFetchWithAuthCredentials(input: String, init: RequestInit?): Promise<Response> = js(
    """(() => {
        const opts = Object.assign({}, init || {});
        if (input.indexOf('/api/v1/auth/') !== -1) {
            opts.credentials = 'include';
        }
        return window.fetch(input, opts);
    })()""",
)

actual fun createPlatformHttpClientEngine(): HttpClientEngine = Js.create {
    fetch = ::jsFetchWithAuthCredentials
}
