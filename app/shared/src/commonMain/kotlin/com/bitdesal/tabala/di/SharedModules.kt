package com.bitdesal.tabala.di

import com.bitdesal.tabala.api.client.MuixerangaApi
import com.bitdesal.tabala.api.Permission
import com.bitdesal.tabala.feature.attendance.AttendanceRepository
import com.bitdesal.tabala.feature.attendance.AttendanceViewModel
import com.bitdesal.tabala.feature.attendance.AttendanceVmParams
import com.bitdesal.tabala.feature.attendance.DefaultAttendanceRepository
import com.bitdesal.tabala.feature.calendar.CalendarViewModel
import com.bitdesal.tabala.feature.contracts.ContractsRepository
import com.bitdesal.tabala.feature.contracts.ContractsViewModel
import com.bitdesal.tabala.feature.contracts.DefaultContractsRepository
import com.bitdesal.tabala.feature.calendar.DefaultCalendarRepository
import com.bitdesal.tabala.feature.inventory.DefaultInventoryRepository
import com.bitdesal.tabala.feature.inventory.InventoryRepository
import com.bitdesal.tabala.feature.figures.DefaultFiguresRepository
import com.bitdesal.tabala.feature.figures.DefaultLineupsRepository
import com.bitdesal.tabala.feature.figures.DefaultTemplatesRepository
import com.bitdesal.tabala.feature.figures.FigureEditorViewModel
import com.bitdesal.tabala.feature.figures.FiguresRepository
import com.bitdesal.tabala.feature.figures.FiguresViewModel
import com.bitdesal.tabala.feature.figures.LineupEditorViewModel
import com.bitdesal.tabala.feature.figures.LineupPanelViewModel
import com.bitdesal.tabala.feature.figures.LineupsRepository
import com.bitdesal.tabala.feature.figures.TemplateEditorViewModel
import com.bitdesal.tabala.feature.figures.TemplatesRepository
import com.bitdesal.tabala.feature.inventory.InventoryViewModel
import com.bitdesal.tabala.feature.members.DefaultMembersRepository
import com.bitdesal.tabala.feature.members.MembersRepository
import com.bitdesal.tabala.feature.members.MembersViewModel
import com.bitdesal.tabala.feature.orgchart.DefaultOrgChartRepository
import com.bitdesal.tabala.feature.orgchart.OrgChartRepository
import com.bitdesal.tabala.feature.orgchart.OrgChartViewModel
import com.bitdesal.tabala.feature.profile.DefaultProfileRepository
import com.bitdesal.tabala.feature.profile.ProfileRepository
import com.bitdesal.tabala.feature.profile.ProfileViewModel
import com.bitdesal.tabala.i18n.LanguageManager
import com.bitdesal.tabala.i18n.LanguagePlatform
import com.bitdesal.tabala.platform.GoogleSignInBridge
import com.bitdesal.tabala.platform.WebHistoryController
import com.bitdesal.tabala.platform.createGoogleSignInBridge
import com.bitdesal.tabala.platform.createPlatformHttpClientEngine
import com.bitdesal.tabala.platform.createWebHistoryController
import com.bitdesal.tabala.session.AuthViewModel
import com.bitdesal.tabala.session.SessionManager
import com.bitdesal.tabala.shell.SessionsViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

const val DEFAULT_API_BASE_URL = "http://localhost:8080/api/v1"
const val DEFAULT_PRIVACY_POLICY_URL = "https://muixerangadelx.com/privacitat"
private const val API_V1_SUFFIX = "/api/v1"

data class ApiConfig(
    val apiBaseUrl: String = DEFAULT_API_BASE_URL,
    val privacyPolicyUrl: String = DEFAULT_PRIVACY_POLICY_URL,
) {
    /**
     * Origin passed to [MuixerangaApi], whose endpoint paths already start with
     * `/api/v1/...` or `/api/health`.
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

fun sharedModules(
    apiConfig: ApiConfig = ApiConfig(),
    httpClientEngine: HttpClientEngine? = null,
    languagePlatform: LanguagePlatform = LanguagePlatform.InMemory,
): List<Module> = listOf(
    module {
        single { apiConfig }
        single<HttpClientEngine> { httpClientEngine ?: createPlatformHttpClientEngine() }
        single { SessionManager(apiConfig = get(), engine = get()) }
        single<HttpClient> { get<SessionManager>().httpClient }
        single<MuixerangaApi> { get<SessionManager>().api }
        single { LanguageManager(api = get(), platform = languagePlatform) }
        single<GoogleSignInBridge> { createGoogleSignInBridge() }
        single<WebHistoryController> { createWebHistoryController() }
        single<ProfileRepository> { DefaultProfileRepository(api = get(), sessionManager = get()) }
        viewModel { AuthViewModel(sessionManager = get(), googleSignInBridge = get(), languages = get()) }
        viewModel { SessionsViewModel(api = get()) }
        viewModel { ProfileViewModel(repository = get()) }
        single<MembersRepository> { DefaultMembersRepository(get()) }
        single<FiguresRepository> { DefaultFiguresRepository(get(), get()) }
        single<TemplatesRepository> { DefaultTemplatesRepository(get()) }
        single<LineupsRepository> { DefaultLineupsRepository(get(), get(), get()) }
        viewModel { params -> FiguresViewModel(get(), get(), params.get<Collection<String>>()) }
        viewModel { params ->
            FigureEditorViewModel(get(), get(), params.get<Collection<String>>(), params.get<String>())
        }
        viewModel { params ->
            TemplateEditorViewModel(get(), params.get<Collection<String>>(), params.get<String>())
        }
        viewModel { params ->
            LineupEditorViewModel(get(), params.get<Collection<String>>(), params.get<String>())
        }
        viewModel { params ->
            LineupPanelViewModel(get(), params.get<Collection<String>>(), params.get<String>())
        }
        single<OrgChartRepository> { DefaultOrgChartRepository(get()) }
        single<InventoryRepository> { DefaultInventoryRepository(get(), get()) }
        single<ContractsRepository> { DefaultContractsRepository(get()) }
        single<AttendanceRepository> { DefaultAttendanceRepository(api = get(), members = get()) }
        viewModel { params ->
            val args = params.get<AttendanceVmParams>()
            AttendanceViewModel(
                repository = get(),
                permissions = args.permissions,
                eventId = args.eventId,
                currentUserId = args.currentUserId,
                currentUserName = args.currentUserName,
            )
        }
        viewModel { params -> MembersViewModel(get(), params.get<Collection<String>>()) }
        viewModel { params -> OrgChartViewModel(get(), params.get<Collection<String>>()) }
        viewModel { params -> InventoryViewModel(get(), params.get<Collection<String>>()) }
        viewModel { params -> ContractsViewModel(get(), params.get<Collection<String>>()) }
        viewModel { params ->
            val permissions = params.get<Collection<String>>()
            CalendarViewModel(
                repository = DefaultCalendarRepository(
                    api = get(),
                    staffView = Permission.EVENTS_WRITE in permissions,
                    members = get(),
                ),
                apiConfig = get(),
                permissions = permissions,
            )
        }
    },
)

/**
 * Starts Koin idempotently for application entry points (`webApp`, and non-web stubs).
 */
fun initTabalaKoin(apiConfig: ApiConfig = ApiConfig()) {
    if (GlobalContext.getOrNull() == null) {
        startKoin {
            modules(sharedModules(apiConfig = apiConfig))
        }
    }
}
