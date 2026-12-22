package com.bitdesal.tabala.di

import com.bitdesal.tabala.attendance.AttendanceService
import com.bitdesal.tabala.auth.AccountLinkingService
import com.bitdesal.tabala.auth.ActiveSessionValidator
import com.bitdesal.tabala.auth.BootstrapAdmin
import com.bitdesal.tabala.auth.GoogleIdTokenService
import com.bitdesal.tabala.auth.JwksGoogleIdTokenService
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.files.FileAccessPolicy
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.files.ImagePipeline
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.contracts.ContractService
import com.bitdesal.tabala.events.EventService
import com.bitdesal.tabala.groups.AchievementService
import com.bitdesal.tabala.figures.FigureService
import com.bitdesal.tabala.figures.FigureTemplateService
import com.bitdesal.tabala.figures.LineupService
import com.bitdesal.tabala.figures.PositionTypeService
import com.bitdesal.tabala.groups.GroupService
import com.bitdesal.tabala.inventory.InventoryService
import com.bitdesal.tabala.mapping.ContractMapper
import com.bitdesal.tabala.mapping.EventMapper
import com.bitdesal.tabala.mapping.FigureMapper
import com.bitdesal.tabala.mapping.GroupAchievementMapper
import com.bitdesal.tabala.mapping.InventoryMapper
import com.bitdesal.tabala.mapping.OrgChartMapper
import com.bitdesal.tabala.mapping.UserMapper
import com.bitdesal.tabala.orgchart.OrgChartService
import com.bitdesal.tabala.mapping.UserSelfMapper
import com.bitdesal.tabala.users.AccountAdminService
import com.bitdesal.tabala.users.UserService
import com.bitdesal.tabala.me.MeExportService
import com.bitdesal.tabala.routes.UserSelfLoader
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.koin.dsl.module
import java.time.Clock

@OptIn(ExperimentalSerializationApi::class)
fun serverModules(
    config: EnvConfig,
    databaseAccess: DatabaseAccess,
    clock: Clock = Clock.systemUTC(),
) = module {
    single { config }
    single { databaseAccess }
    single<Clock> { clock }
    single {
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
            isLenient = false
        }
    }
    single<GoogleIdTokenService> { JwksGoogleIdTokenService(config = get(), clock = get()) }
    single { JwtService(config = get(), clock = get()) }
    single { SessionService(databaseAccess = get(), clock = get()) }
    single<ActiveSessionValidator> { get<SessionService>() }
    single { AccountLinkingService(databaseAccess = get(), clock = get()) }
    single { BootstrapAdmin(databaseAccess = get(), clock = get()) }
    single { ImagePipeline() }
    single {
        FileStorageService(
            config = get(),
            databaseAccess = get(),
            imagePipeline = get(),
            clock = get(),
        )
    }
    single { FileAccessPolicy(databaseAccess = get(), clock = get()) }
    single {
        UserSelfMapper(
            databaseAccess = get(),
            clock = get(),
            publicBaseUrl = get<EnvConfig>().publicBaseUrl,
        )
    }
    single<UserSelfLoader> { get<UserSelfMapper>() }
    single { EventMapper(config.publicBaseUrl) }
    single { EventService(get(), get(), get(), get()) }
    single { AttendanceService(get(), config.publicBaseUrl, get()) }
    single { OrgChartMapper(config.publicBaseUrl) }
    single { OrgChartService(get(), get(), get()) }
    single { InventoryMapper(config.publicBaseUrl) }
    single { InventoryService(get(), get(), get(), get()) }
    single { ContractMapper() }
    single {
        ContractService(
            access = get(),
            mapper = get(),
            events = get(),
            dipuCatalogLimit = get<EnvConfig>().dipuCatalogLimit,
            clock = get(),
        )
    }
    single { FigureMapper(get()) }
    single { FigureService(get(), get(), get(), get()) }
    single { FigureTemplateService(get(), get(), get(), get()) }
    single { LineupService(get(), get(), get()) }
    single { PositionTypeService(get(), get()) }
    single { GroupAchievementMapper(config.publicBaseUrl) }
    single { GroupService(get(), get(), get(), get()) }
    single { AchievementService(get(), get(), get(), get()) }
    single { UserMapper(get(), config.publicBaseUrl) }
    single { UserService(get(), get(), get(), get(), get()) }
    single { AccountAdminService(get(), get(), get(), get(), get()) }
    single {
        MeExportService(
            databaseAccess = get(),
            userSelfMapper = get(),
            clock = get(),
            publicBaseUrl = get<EnvConfig>().publicBaseUrl,
        )
    }
    single { TokenBucketStore(clock = get()) }
}
