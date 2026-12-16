package com.bitdesal.tabala.platform

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO

actual fun createPlatformHttpClientEngine(): HttpClientEngine = CIO.create()
