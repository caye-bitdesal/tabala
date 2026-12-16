package com.bitdesal.tabala

import androidx.compose.runtime.Composable
import com.bitdesal.tabala.di.ApiConfig
import com.bitdesal.tabala.feature.profile.ConsentSetupScreen
import com.bitdesal.tabala.feature.profile.ProfileScreen
import com.bitdesal.tabala.feature.profile.ProfileViewModel
import com.bitdesal.tabala.navigation.AppNavigation
import com.bitdesal.tabala.platform.GoogleSignInBridge
import com.bitdesal.tabala.platform.WebHistoryController
import com.bitdesal.tabala.session.AuthViewModel
import com.bitdesal.tabala.shell.SessionsScreen
import com.bitdesal.tabala.shell.SessionsViewModel
import com.bitdesal.tabala.ui.theme.TabalaTheme
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun TabalaApp() {
    TabalaTheme {
        val apiConfig = koinInject<ApiConfig>()
        val authViewModel = koinViewModel<AuthViewModel>()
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
