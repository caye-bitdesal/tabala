package com.bitdesal.tabala.di

import com.bitdesal.tabala.platform.GoogleSignInBridge
import com.bitdesal.tabala.platform.createGoogleSignInBridge
import org.koin.core.module.Module
import org.koin.dsl.module

const val DEFAULT_API_BASE_URL = "http://localhost:8080/api/v1"
private const val API_V1_SUFFIX = "/api/v1"

data class ApiConfig(
    val apiBaseUrl: String = DEFAULT_API_BASE_URL,
) {
    /**
     * Origin passed to [com.bitdesal.tabala.api.client.MuixerangaApi], whose endpoint paths
     * already start with `/api/v1/...` or `/api/health`.
     */
    val serverOrigin: String = normalizeServerOrigin(apiBaseUrl)

    companion object {
        fun normalizeServerOrigin(rawUrl: String): String {
            val trimmed = rawUrl.trim().trimEnd('/')
            return if (trimmed.endsWith(API_V1_SUFFIX, ignoreCase = true)) {
                trimmed.dropLast(API_V1_SUFFIX.length)
            } else {
                trimmed
            }
        }
    }
}

fun sharedModules(apiConfig: ApiConfig = ApiConfig()): List<Module> = listOf(
    module {
        single { apiConfig }
        single<GoogleSignInBridge> { createGoogleSignInBridge() }
    },
)
