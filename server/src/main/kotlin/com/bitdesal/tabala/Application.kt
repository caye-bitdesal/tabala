package com.bitdesal.tabala

import com.bitdesal.tabala.attendance.AttendanceService
import com.bitdesal.tabala.auth.AccountLinkingService
import com.bitdesal.tabala.auth.BootstrapAdmin
import com.bitdesal.tabala.auth.GoogleIdTokenService
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionService
import com.bitdesal.tabala.auth.installConsentRequired
import com.bitdesal.tabala.auth.installJwtAuthentication
import com.bitdesal.tabala.config.EnvConfig
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.di.serverModules
import com.bitdesal.tabala.error.installErrorHandling
import com.bitdesal.tabala.files.FileAccessPolicy
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.http.JsonBodyLimitPlugin
import com.bitdesal.tabala.http.RateLimitScope
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.TrustedProxyPlugin
import com.bitdesal.tabala.http.configureCredentialedCors
import com.bitdesal.tabala.http.configurePublicGetCors
import com.bitdesal.tabala.http.configureRequestLogging
import com.bitdesal.tabala.http.installRateLimit
import com.bitdesal.tabala.http.withRateLimit
import com.bitdesal.tabala.mapping.UserSelfMapper
import com.bitdesal.tabala.me.MeExportService
import com.bitdesal.tabala.contracts.ContractService
import com.bitdesal.tabala.events.EventService
import com.bitdesal.tabala.groups.AchievementService
import com.bitdesal.tabala.figures.FigureService
import com.bitdesal.tabala.figures.FigureTemplateService
import com.bitdesal.tabala.figures.LineupService
import com.bitdesal.tabala.figures.PositionTypeService
import com.bitdesal.tabala.groups.GroupService
import com.bitdesal.tabala.inventory.InventoryService
import com.bitdesal.tabala.orgchart.OrgChartService
import com.bitdesal.tabala.routes.registerAttendanceRoutes
import com.bitdesal.tabala.routes.registerAuthRoutes
import com.bitdesal.tabala.routes.registerContractRoutes
import com.bitdesal.tabala.routes.registerEventRoutes
import com.bitdesal.tabala.routes.registerInventoryRoutes
import com.bitdesal.tabala.routes.registerOrgChartRoutes
import com.bitdesal.tabala.routes.registerFigureRoutes
import com.bitdesal.tabala.routes.registerGroupAchievementRoutes
import com.bitdesal.tabala.routes.registerPublicFigures
import com.bitdesal.tabala.routes.registerPublicEvents
import com.bitdesal.tabala.routes.registerPublicGroups
import com.bitdesal.tabala.routes.registerPublicOrgChart
import com.bitdesal.tabala.routes.registerFileRoutes
import com.bitdesal.tabala.routes.registerHealthRoutes
import com.bitdesal.tabala.routes.registerMeExportRoutes
import com.bitdesal.tabala.routes.registerMeRoutes
import com.bitdesal.tabala.routes.registerOpenApiRoutes
import com.bitdesal.tabala.routes.registerPublicMembers
import com.bitdesal.tabala.routes.registerUserRoutes
import com.bitdesal.tabala.users.AccountAdminService
import com.bitdesal.tabala.users.UserService
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.koin.ktor.ext.inject
import org.koin.ktor.plugin.Koin
import org.koin.logger.slf4jLogger
import java.time.Clock

private const val SERVER_VERSION = "1.0.0"

fun main() {
    val config = EnvConfig.fromEnv()
    val server = embeddedServer(Netty, host = config.host, port = config.port) {
        module(config)
    }
    Runtime.getRuntime().addShutdownHook(
        Thread {
            server.stop(gracePeriodMillis = 1_000, timeoutMillis = 5_000)
        },
    )
    server.start(wait = true)
}

fun Application.module(
    config: EnvConfig,
    databaseAccess: DatabaseAccess = openDatabaseAccess(config.dbPath),
    clock: Clock = Clock.systemUTC(),
) {
    install(Koin) {
        slf4jLogger()
        modules(serverModules(config, databaseAccess, clock))
    }

    val json by inject<Json>()
    val googleIdTokenService by inject<GoogleIdTokenService>()
    val jwtService by inject<JwtService>()
    val sessionService by inject<SessionService>()
    val accountLinkingService by inject<AccountLinkingService>()
    val bootstrapAdmin by inject<BootstrapAdmin>()
    val userSelfMapper by inject<UserSelfMapper>()
    val users by inject<UserService>()
    val accounts by inject<AccountAdminService>()
    val meExportService by inject<MeExportService>()
    val tokenBucketStore by inject<TokenBucketStore>()
    val fileStorageService by inject<FileStorageService>()
    val fileAccessPolicy by inject<FileAccessPolicy>()
    val eventService by inject<EventService>()
    val attendanceService by inject<AttendanceService>()
    val orgChartService by inject<OrgChartService>()
    val inventoryService by inject<InventoryService>()
    val contractService by inject<ContractService>()
    val figures by inject<FigureService>()
    val figureTemplates by inject<FigureTemplateService>()
    val lineups by inject<LineupService>()
    val positionTypes by inject<PositionTypeService>()
    val groupService by inject<GroupService>()
    val achievementService by inject<AchievementService>()

    runBlocking {
        bootstrapAdmin.runIfNeeded(config.bootstrapAdminEmail)
    }
    val purgeJob = sessionService.startPurgeJob(this)
    val rateLimitEvictionJob = tokenBucketStore.startEvictionJob(this)

    monitor.subscribe(ApplicationStopped) {
        purgeJob.cancel()
        rateLimitEvictionJob.cancel()
        databaseAccess.close()
    }

    install(TrustedProxyPlugin)
    configureRequestLogging(config.logLevel)
    install(ContentNegotiation) {
        json(json)
    }
    install(JsonBodyLimitPlugin)
    installErrorHandling()
    installJwtAuthentication(jwtService, sessionService)

    routing {
        route("/api/v1/public") {
            configurePublicGetCors()
            installRateLimit(
                scope = RateLimitScope.PUBLIC,
                store = tokenBucketStore,
                enabled = config.rateLimitingEnabled,
            )
            registerPublicMembers(users)
            registerPublicEvents(eventService)
            registerPublicOrgChart(orgChartService)
            registerPublicGroups(groupService, achievementService)
            registerPublicFigures(figures, positionTypes)
            get {
                call.respond(HttpStatusCode.NoContent)
            }
        }

        route("/api") {
            configureCredentialedCors(config)
            registerHealthRoutes(databaseAccess, SERVER_VERSION)
            route("/v1") {
                installRateLimit(
                    scope = RateLimitScope.PRIVATE,
                    store = tokenBucketStore,
                    enabled = config.rateLimitingEnabled,
                )
                installConsentRequired(databaseAccess)
                registerAuthRoutes(
                    config = config,
                    googleIdTokenService = googleIdTokenService,
                    accountLinkingService = accountLinkingService,
                    sessionService = sessionService,
                    jwtService = jwtService,
                    userSelfLoader = userSelfMapper,
                    rateLimitStore = tokenBucketStore,
                )
                registerUserRoutes(users, accounts, tokenBucketStore, config.rateLimitingEnabled)
                registerEventRoutes(eventService, tokenBucketStore, config.rateLimitingEnabled)
                registerAttendanceRoutes(attendanceService)
                registerOrgChartRoutes(orgChartService)
                registerInventoryRoutes(inventoryService, tokenBucketStore, config.rateLimitingEnabled)
                registerContractRoutes(contractService)
                registerFigureRoutes(
                    figures, figureTemplates, lineups, positionTypes, tokenBucketStore, config.rateLimitingEnabled,
                )
                registerGroupAchievementRoutes(
                    groupService,
                    achievementService,
                    tokenBucketStore,
                    config.rateLimitingEnabled,
                )
                registerMeRoutes(
                    databaseAccess = databaseAccess,
                    userSelfMapper = userSelfMapper,
                    sessionService = sessionService,
                    clock = clock,
                )
                registerMeExportRoutes(
                    meExportService = meExportService,
                    clock = clock,
                )
                registerFileRoutes(
                    fileStorageService = fileStorageService,
                    fileAccessPolicy = fileAccessPolicy,
                    jwtService = jwtService,
                    activeSessionValidator = sessionService,
                    rateLimitStore = tokenBucketStore,
                    rateLimitingEnabled = config.rateLimitingEnabled,
                )
                withRateLimit(
                    scope = RateLimitScope.PUBLIC,
                    store = tokenBucketStore,
                    enabled = config.rateLimitingEnabled,
                ) {
                    registerOpenApiRoutes(enableApiDocs = config.enableApiDocs)
                }
            }
        }
    }
}
