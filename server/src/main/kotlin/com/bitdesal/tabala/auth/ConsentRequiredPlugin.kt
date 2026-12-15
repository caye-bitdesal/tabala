package com.bitdesal.tabala.auth

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.database.DatabaseAccess
import com.bitdesal.tabala.db.TabalaDatabase
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.model.enums.AccountRole
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.auth.AuthenticationChecked
import io.ktor.server.auth.principal
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.routing.Route

class ConsentRequiredConfig {
    lateinit var databaseAccess: DatabaseAccess
}

val ConsentRequiredPlugin = createRouteScopedPlugin(
    name = "ConsentRequiredPlugin",
    createConfiguration = ::ConsentRequiredConfig,
) {
    val databaseAccess = pluginConfig.databaseAccess

    on(AuthenticationChecked) { call ->
        val principal = call.principal<AuthPrincipal>() ?: return@on
        if (isConsentAllowlisted(call.request.httpMethod, call.request.path())) {
            return@on
        }
        val accepted = databaseAccess.read { driver ->
            TabalaDatabase(driver).authQueries
                .findConsentDataProcessingByUserId(principal.userId)
                .executeAsOneOrNull() == 1L
        }
        if (!accepted) {
            throw AppException(
                httpStatus = HttpStatusCode.Forbidden,
                errorCode = ErrorCodes.CONSENT_REQUIRED,
                message = "Cal acceptar la política de privacitat per continuar.",
            )
        }
    }
}

fun Route.installConsentRequired(databaseAccess: DatabaseAccess) {
    install(ConsentRequiredPlugin) {
        this.databaseAccess = databaseAccess
    }
}

fun ApplicationCall.requireRole(vararg allowedRoles: AccountRole): AuthPrincipal {
    val principal = requireAuthPrincipal()
    if (principal.role !in allowedRoles) {
        throw AppException(
            httpStatus = HttpStatusCode.Forbidden,
            errorCode = ErrorCodes.FORBIDDEN,
            message = "No tens permisos per fer aquesta acció.",
        )
    }
    return principal
}

internal fun isConsentAllowlisted(method: HttpMethod, rawPath: String): Boolean {
    val path = rawPath.trimEnd('/')
    return when {
        method == HttpMethod.Get && path == "/api/v1/me" -> true
        method == HttpMethod.Patch && path == "/api/v1/me" -> true
        method == HttpMethod.Get && path == "/api/v1/me/export" -> true
        method == HttpMethod.Get && path == "/api/v1/me/sessions" -> true
        method == HttpMethod.Delete && isMeSessionDeletePath(path) -> true
        method == HttpMethod.Post && path == "/api/v1/auth/logout" -> true
        method == HttpMethod.Post && path == "/api/v1/auth/logout-all" -> true
        else -> false
    }
}

private fun isMeSessionDeletePath(path: String): Boolean {
    val prefix = "/api/v1/me/sessions/"
    if (!path.startsWith(prefix)) return false
    val segment = path.removePrefix(prefix)
    return segment.isNotEmpty() && '/' !in segment
}
