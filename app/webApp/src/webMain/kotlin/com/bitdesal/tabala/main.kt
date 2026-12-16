package com.bitdesal.tabala

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.di.DEFAULT_API_BASE_URL
import com.bitdesal.tabala.di.DEFAULT_PRIVACY_POLICY_URL
import com.bitdesal.tabala.di.sharedModules
import com.bitdesal.tabala.platform.ensureGoogleSignInOverlayDom
import org.jetbrains.compose.resources.configureWebResources
import org.koin.core.context.startKoin

private const val UNREPLACED_API_TOKEN_MARKER = "@API_BASE_URL@"
private const val UNREPLACED_PRIVACY_TOKEN_MARKER = "@PRIVACY_POLICY_URL@"

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    // Relative resource URLs would resolve under /members/ after opening /members/{id}.
    configureWebResources {
        resourcePathMapping { path -> "/$path" }
    }

    val configuredBaseUrl = readConfiguredApiBaseUrl()
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.contains(UNREPLACED_API_TOKEN_MARKER) }
        ?: DEFAULT_API_BASE_URL

    val configuredPrivacyPolicyUrl = readConfiguredPrivacyPolicyUrl()
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.contains(UNREPLACED_PRIVACY_TOKEN_MARKER) }
        ?: DEFAULT_PRIVACY_POLICY_URL

    startKoin {
        modules(
            sharedModules(
                languagePlatform = browserLanguagePlatform(),
                apiConfig = ApiConfig(
                    apiBaseUrl = configuredBaseUrl,
                    privacyPolicyUrl = configuredPrivacyPolicyUrl,
                ),
            ),
        )
    }

    hideBootLoader()

    ComposeViewport {
        TabalaApp()
    }

    // Compose may replace body children; re-attach GIS host after viewport mounts.
    ensureGoogleSignInOverlayDom()
}
