package com.bitdesal.tabala

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.di.DEFAULT_API_BASE_URL
import com.bitdesal.tabala.di.sharedModules
import org.koin.core.context.startKoin

private const val UNREPLACED_TOKEN_MARKER = "@API_BASE_URL@"

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val configuredBaseUrl = readConfiguredApiBaseUrl()
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.contains(UNREPLACED_TOKEN_MARKER) }
        ?: DEFAULT_API_BASE_URL

    startKoin {
        modules(sharedModules(apiConfig = ApiConfig(apiBaseUrl = configuredBaseUrl)))
    }

    hideBootLoader()

    ComposeViewport {
        TabalaApp()
    }
}
