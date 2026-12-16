package com.bitdesal.tabala.api

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

@OptIn(ExperimentalSerializationApi::class)
val TabalaJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}
