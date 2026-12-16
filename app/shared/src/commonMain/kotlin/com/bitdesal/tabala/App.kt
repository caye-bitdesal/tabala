package com.bitdesal.tabala

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.feature.profile.ConsentSetupScreen
import com.bitdesal.tabala.feature.profile.ProfileScreen
import com.bitdesal.tabala.feature.profile.ProfileViewModel
import com.bitdesal.tabala.i18n.LanguageEnvironment
import com.bitdesal.tabala.navigation.AppNavigation
import com.bitdesal.tabala.platform.GoogleSignInBridge
import com.bitdesal.tabala.platform.WebHistoryController
import com.bitdesal.tabala.session.AuthViewModel
import com.bitdesal.tabala.shell.SessionsScreen
import com.bitdesal.tabala.shell.SessionsViewModel
import com.bitdesal.tabala.ui.components.ErrorRetryBanner
import com.bitdesal.tabala.ui.theme.TabalaTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.app_name
import tabala.app.shared.generated.resources.app_subtitle
import tabala.app.shared.generated.resources.language_sync_failed

@Composable
fun TabalaApp() {
    val authViewModel = koinViewModel<AuthViewModel>()
    val languages = authViewModel.languages
    val locale by languages.language.collectAsStateWithLifecycle()
    val failed by languages.syncFailed.collectAsStateWithLifecycle()
    val syncing by languages.isSyncing.collectAsStateWithLifecycle()
    LanguageEnvironment(locale, authViewModel::selectLanguage, syncing) {
        val name = stringResource(Res.string.app_name)
        val subtitle = stringResource(Res.string.app_subtitle)
        LaunchedEffect(locale, name, subtitle) {
            if (name.isNotBlank() && subtitle.isNotBlank()) languages.updateDocument("$name — $subtitle")
        }
        TabalaTheme {
            Column {
                if (failed) {
                    ErrorRetryBanner(
                        message = stringResource(Res.string.language_sync_failed),
                        onRetry = authViewModel::syncLanguage,
                    )
                }
                AppContent(authViewModel)
            }
        }
    }
}

@Composable
private fun AppContent(authViewModel: AuthViewModel) {
    val apiConfig = koinInject<ApiConfig>()
    val profileViewModel = koinViewModel<ProfileViewModel>()
    val googleSignInBridge = koinInject<GoogleSignInBridge>()
    val historyController = koinInject<WebHistoryController>()

    AppNavigation(
        authViewModel = authViewModel,
        googleSignInBridge = googleSignInBridge,
        historyController = historyController,
        onExportMyData = profileViewModel::exportMyData,
        consentSetupContent = { me, onMeUpdated, onLogout ->
            ConsentSetupScreen(
                me = me,
                viewModel = profileViewModel,
                onMeUpdated = onMeUpdated,
                onLogout = onLogout,
                privacyPolicyUrl = apiConfig.privacyPolicyUrl,
            )
        },
        profileContent = { me, onMeUpdated ->
            ProfileScreen(
                me = me,
                viewModel = profileViewModel,
                onMeUpdated = onMeUpdated,
            )
        },
        sessionsContent = { onSessionRevoked ->
            val sessionsViewModel = koinViewModel<SessionsViewModel>()
            SessionsScreen(
                viewModel = sessionsViewModel,
                onCurrentSessionRevoked = onSessionRevoked,
            )
        },
    )
}

/**
 * Minimal entry-point stub retained for out-of-v1-scope Android/Desktop hosts so all
 * Gradle subprojects stay green until native clients are specified.
 * Callers must initialize Koin (`initTabalaKoin()`) in their platform entry point first.
 */
@Composable
fun App() {
    TabalaApp()
}
