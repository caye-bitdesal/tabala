package com.bitdesal.tabala.http

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.auth.AuthPrincipal
import com.bitdesal.tabala.error.AppException
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.RouteScopedPlugin
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.auth.AuthenticationChecked
import io.ktor.server.auth.principal
import io.ktor.server.response.header
import io.ktor.server.routing.Route
import io.ktor.server.routing.RouteSelector
import io.ktor.server.routing.RouteSelectorEvaluation
import io.ktor.server.routing.RoutingResolveContext
import java.util.EnumMap

private const val RATE_LIMITED_MESSAGE = "Massa peticions. Torna-ho a provar en uns segons."

class RateLimitConfig {
    lateinit var scope: RateLimitScope
    lateinit var store: TokenBucketStore
    var enabled: Boolean = true
}

private val scopedPlugins: EnumMap<RateLimitScope, RouteScopedPlugin<RateLimitConfig>> =
    EnumMap<RateLimitScope, RouteScopedPlugin<RateLimitConfig>>(RateLimitScope::class.java).apply {
        for (scope in RateLimitScope.entries) {
            put(scope, createRateLimitPlugin("RateLimitPlugin-${scope.name}"))
        }
    }

private fun createRateLimitPlugin(pluginName: String): RouteScopedPlugin<RateLimitConfig> =
    createRouteScopedPlugin(
        name = pluginName,
        createConfiguration = ::RateLimitConfig,
    ) {
        val scope = pluginConfig.scope
        val store = pluginConfig.store
        val enabled = pluginConfig.enabled

        when (scope.keyType) {
            RateLimitKeyType.CLIENT_IP -> {
                onCall { call ->
                    call.enforceRateLimit(
                        scope = scope,
                        store = store,
                        key = call.resolvedClientIp(),
                        enabled = enabled,
                    )
                }
            }
            RateLimitKeyType.USER_ID -> {
                on(AuthenticationChecked) { call ->
                    val principal = call.principal<AuthPrincipal>()
                    if (principal != null) {
                        call.enforceRateLimit(
                            scope = scope,
                            store = store,
                            key = principal.userId,
                            enabled = enabled,
                        )
                    }
                }
            }
        }
    }

private class RateLimitRouteSelector(private val scope: RateLimitScope) : RouteSelector() {
    override suspend fun evaluate(
        context: RoutingResolveContext,
        segmentIndex: Int,
    ): RouteSelectorEvaluation = RouteSelectorEvaluation.Transparent

    override fun toString(): String = "(rateLimit:${scope.name})"
}

fun Route.installRateLimit(
    scope: RateLimitScope,
    store: TokenBucketStore,
    enabled: Boolean = true,
) {
    val plugin = requireNotNull(scopedPlugins[scope]) { "Missing RateLimitPlugin for scope $scope" }
    install(plugin) {
        this.scope = scope
        this.store = store
        this.enabled = enabled
    }
}

fun Route.withRateLimit(
    scope: RateLimitScope,
    store: TokenBucketStore,
    enabled: Boolean = true,
    build: Route.() -> Unit,
): Route {
    val child = createChild(RateLimitRouteSelector(scope))
    child.installRateLimit(scope = scope, store = store, enabled = enabled)
    child.build()
    return child
}

fun ApplicationCall.enforceRateLimit(
    scope: RateLimitScope,
    store: TokenBucketStore,
    key: String,
    enabled: Boolean = true,
) {
    if (!enabled) {
        return
    }
    when (val result = store.tryConsume(scope, key)) {
        RateLimitResult.Allowed -> Unit
        is RateLimitResult.Rejected -> {
            response.header(HttpHeaders.RetryAfter, result.retryAfterSeconds.toString())
            throw AppException(
                httpStatus = HttpStatusCode.TooManyRequests,
                errorCode = ErrorCodes.RATE_LIMITED,
                message = RATE_LIMITED_MESSAGE,
            )
        }
    }
}
