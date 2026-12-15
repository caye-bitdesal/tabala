package com.bitdesal.tabala.platform

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.js.Js

actual fun createPlatformHttpClientEngine(): HttpClientEngine = Js.create {
    configureRequest {
        credentials = "include"
    }
}
