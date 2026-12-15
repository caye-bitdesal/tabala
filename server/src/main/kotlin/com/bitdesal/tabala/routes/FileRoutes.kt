package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.auth.AUTH_JWT_PROVIDER
import com.bitdesal.tabala.auth.ActiveSessionValidator
import com.bitdesal.tabala.auth.AuthPrincipal
import com.bitdesal.tabala.auth.JwtService
import com.bitdesal.tabala.auth.SessionValidationResult
import com.bitdesal.tabala.auth.extractBearerToken
import com.bitdesal.tabala.auth.requireAuthPrincipal
import com.bitdesal.tabala.error.AppException
import com.bitdesal.tabala.files.FileAccessDecision
import com.bitdesal.tabala.files.FileAccessPolicy
import com.bitdesal.tabala.files.FileStorageService
import com.bitdesal.tabala.http.RateLimitScope
import com.bitdesal.tabala.http.RequestUserIdKey
import com.bitdesal.tabala.http.TokenBucketStore
import com.bitdesal.tabala.http.enforceRateLimit
import com.bitdesal.tabala.http.resolvedClientIp
import com.bitdesal.tabala.http.withRateLimit
import com.bitdesal.tabala.model.FileRef
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.http.encodeURLPathPart
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.http.content.LocalPathContent
import io.ktor.server.request.contentType
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route

private const val CACHE_CONTROL_PUBLIC_IMMUTABLE = "public, max-age=31536000, immutable"
private const val CACHE_CONTROL_PRIVATE_NO_STORE = "private, no-store"
private const val NOSNIFF_HEADER = "X-Content-Type-Options"
private const val NOSNIFF_VALUE = "nosniff"
private const val MULTIPART_FILE_FIELD = "file"

fun Route.registerFileRoutes(
    fileStorageService: FileStorageService,
    fileAccessPolicy: FileAccessPolicy,
    jwtService: JwtService,
    activeSessionValidator: ActiveSessionValidator,
    rateLimitStore: TokenBucketStore = TokenBucketStore(),
    rateLimitingEnabled: Boolean = true,
) {
    route("/files") {
        get("/{id}/thumb/{filename}") {
            serveStoredFile(
                call = call,
                thumbnail = true,
                fileStorageService = fileStorageService,
                fileAccessPolicy = fileAccessPolicy,
                jwtService = jwtService,
                activeSessionValidator = activeSessionValidator,
                rateLimitStore = rateLimitStore,
                rateLimitingEnabled = rateLimitingEnabled,
            )
        }

        get("/{id}/{filename}") {
            serveStoredFile(
                call = call,
                thumbnail = false,
                fileStorageService = fileStorageService,
                fileAccessPolicy = fileAccessPolicy,
                jwtService = jwtService,
                activeSessionValidator = activeSessionValidator,
                rateLimitStore = rateLimitStore,
                rateLimitingEnabled = rateLimitingEnabled,
            )
        }
    }

    authenticate(AUTH_JWT_PROVIDER) {
        route("/me/avatar") {
            withRateLimit(RateLimitScope.UPLOAD, rateLimitStore, rateLimitingEnabled) {
                put {
                    val principal = call.requireAuthPrincipal()
                    val contentType = call.request.contentType().withoutParameters()
                    if (!contentType.match(ContentType.MultiPart.FormData)) {
                        throw AppException(
                            httpStatus = HttpStatusCode.BadRequest,
                            errorCode = ErrorCodes.BAD_REQUEST,
                            message = "Expected multipart/form-data request.",
                        )
                    }

                    val multipart = call.receiveMultipart()
                    var storedRef: FileRef? = null
                    multipart.forEachPart { part ->
                        try {
                            if (storedRef == null && part is PartData.FileItem && part.name == MULTIPART_FILE_FIELD) {
                                storedRef = fileStorageService.storeUserAvatar(principal.userId, part)
                            }
                        } finally {
                            part.release()
                        }
                    }

                    val fileRef = storedRef ?: throw AppException(
                        httpStatus = HttpStatusCode.BadRequest,
                        errorCode = ErrorCodes.BAD_REQUEST,
                        message = "Missing multipart file field '$MULTIPART_FILE_FIELD'.",
                    )
                    call.respond(HttpStatusCode.OK, fileRef)
                }
            }

            delete {
                val principal = call.requireAuthPrincipal()
                fileStorageService.deleteUserAvatar(principal.userId)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

private suspend fun serveStoredFile(
    call: ApplicationCall,
    thumbnail: Boolean,
    fileStorageService: FileStorageService,
    fileAccessPolicy: FileAccessPolicy,
    jwtService: JwtService,
    activeSessionValidator: ActiveSessionValidator,
    rateLimitStore: TokenBucketStore,
    rateLimitingEnabled: Boolean,
) {
    val principal = resolveOptionalPrincipal(call, jwtService, activeSessionValidator)
    if (principal != null) {
        call.enforceRateLimit(
            scope = RateLimitScope.PRIVATE,
            store = rateLimitStore,
            key = principal.userId,
            enabled = rateLimitingEnabled,
        )
    } else {
        call.enforceRateLimit(
            scope = RateLimitScope.PUBLIC,
            store = rateLimitStore,
            key = call.resolvedClientIp(),
            enabled = rateLimitingEnabled,
        )
    }

    val fileId = call.parameters["id"]?.takeIf { it.isNotBlank() } ?: throw notFoundException()
    val storedFile = fileStorageService.findStoredFile(fileId) ?: throw notFoundException()

    val decision = fileAccessPolicy.evaluate(storedFile, principal)
    if (decision == FileAccessDecision.Denied) {
        throw notFoundException()
    }

    val storageKey = if (thumbnail) {
        storedFile.thumb_storage_key ?: throw notFoundException()
    } else {
        storedFile.storage_key
    }
    val blobPath = fileStorageService.resolveBlobPath(storageKey) ?: throw notFoundException()

    val cacheControl = when (decision) {
        FileAccessDecision.Public -> CACHE_CONTROL_PUBLIC_IMMUTABLE
        is FileAccessDecision.PrivateAllowed -> CACHE_CONTROL_PRIVATE_NO_STORE
        FileAccessDecision.Denied -> throw notFoundException()
    }
    val isAttachment = decision is FileAccessDecision.PrivateAllowed && decision.attachment && !thumbnail

    call.response.header(NOSNIFF_HEADER, NOSNIFF_VALUE)
    call.response.header(HttpHeaders.CacheControl, cacheControl)
    call.response.header(
        HttpHeaders.ContentDisposition,
        buildContentDispositionHeader(
            dispositionType = if (isAttachment) "attachment" else "inline",
            filename = storedFile.original_name,
        ),
    )

    val parsedContentType = runCatching { ContentType.parse(storedFile.content_type) }
        .getOrDefault(ContentType.Application.OctetStream)
    call.respond(LocalPathContent(blobPath, parsedContentType))
}

private suspend fun resolveOptionalPrincipal(
    call: ApplicationCall,
    jwtService: JwtService,
    activeSessionValidator: ActiveSessionValidator,
): AuthPrincipal? {
    val rawToken = call.extractBearerToken() ?: return null
    val verified = jwtService.verify(rawToken) ?: return null
    val validation = activeSessionValidator.validate(verified.sessionId, verified.userId, verified.role)
    val active = validation as? SessionValidationResult.Active ?: return null
    call.attributes.put(RequestUserIdKey, verified.userId)
    return AuthPrincipal(
        userId = verified.userId,
        role = active.role,
        sessionId = verified.sessionId,
    )
}

internal fun buildContentDispositionHeader(
    dispositionType: String,
    filename: String,
): String {
    val asciiFallback = buildString {
        for (ch in filename) {
            if (ch.code in 0x20..0x7E && ch != '"' && ch != '\\' && ch != ';') {
                append(ch)
            } else if (ch.code > 0x7E) {
                append('_')
            }
        }
    }.trim().ifEmpty { "file" }
    val utf8Encoded = filename.encodeURLPathPart()
    return "$dispositionType; filename=\"$asciiFallback\"; filename*=UTF-8''$utf8Encoded"
}

private fun notFoundException(): AppException = AppException(
    httpStatus = HttpStatusCode.NotFound,
    errorCode = ErrorCodes.NOT_FOUND,
    message = "File not found.",
)
