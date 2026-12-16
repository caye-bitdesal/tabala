package com.bitdesal.tabala.api.client

import com.bitdesal.tabala.api.ApiErrorDetail
import com.bitdesal.tabala.api.ApiErrorResponse
import com.bitdesal.tabala.api.AuthConfigResponse
import com.bitdesal.tabala.api.AuthTokenResponse
import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.api.GoogleAuthRequest
import com.bitdesal.tabala.api.HealthResponse
import com.bitdesal.tabala.api.MeExportResponse
import com.bitdesal.tabala.api.MeResponse
import com.bitdesal.tabala.api.RefreshRequest
import com.bitdesal.tabala.api.SessionSummary
import com.bitdesal.tabala.api.TabalaJson
import com.bitdesal.tabala.model.FileRef
import com.bitdesal.tabala.model.UserPatchMe
import com.bitdesal.tabala.model.UserSelf
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerializationException

class ApiClientException(
    val status: HttpStatusCode,
    val errorResponse: ApiErrorResponse,
    cause: Throwable? = null,
) : RuntimeException(
    "API error ${status.value} (${errorResponse.code}): ${errorResponse.message}",
    cause,
)

fun HttpClientConfig<*>.installTabalaJson() {
    install(ContentNegotiation) {
        json(TabalaJson)
    }
}

fun createTabalaHttpClient(
    engine: HttpClientEngine,
    configure: HttpClientConfig<*>.() -> Unit = {},
): HttpClient = HttpClient(engine) {
    expectSuccess = false
    installTabalaJson()
    configure()
}

class MuixerangaApi(
    baseUrl: String,
    val httpClient: HttpClient,
    private val accessTokenProvider: suspend () -> String? = { null },
) {
    val normalizedBaseUrl: String = baseUrl.trimEnd('/')

    fun endpointUrl(path: String): String = "$normalizedBaseUrl/${path.trimStart('/')}"

    suspend fun health(): HealthResponse {
        val response = httpClient.get(endpointUrl("/api/health"))
        return decodeOrThrow(response)
    }

    suspend fun authConfig(): AuthConfigResponse {
        val response = httpClient.get(endpointUrl("/api/v1/auth/config"))
        return decodeOrThrow(response)
    }

    suspend fun authGoogle(request: GoogleAuthRequest): AuthTokenResponse {
        val response = httpClient.post(endpointUrl("/api/v1/auth/google")) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        return decodeOrThrow(response)
    }

    suspend fun authRefresh(request: RefreshRequest? = null): AuthTokenResponse {
        val response = httpClient.post(endpointUrl("/api/v1/auth/refresh")) {
            if (request != null) {
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        }
        return decodeOrThrow(response)
    }

    suspend fun authLogout(request: RefreshRequest? = null) {
        val response = httpClient.post(endpointUrl("/api/v1/auth/logout")) {
            applyBearerAuth()
            if (request != null) {
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        }
        ensureSuccess(response)
    }

    suspend fun authLogoutAll() {
        val response = httpClient.post(endpointUrl("/api/v1/auth/logout-all")) {
            applyBearerAuth()
        }
        ensureSuccess(response)
    }

    suspend fun getMe(): MeResponse {
        val response = httpClient.get(endpointUrl("/api/v1/me")) {
            applyBearerAuth()
        }
        return decodeOrThrow(response)
    }

    suspend fun patchMe(patch: UserPatchMe): UserSelf {
        val response = httpClient.patch(endpointUrl("/api/v1/me")) {
            applyBearerAuth()
            contentType(ContentType.Application.Json)
            setBody(patch)
        }
        return decodeOrThrow(response)
    }

    suspend fun exportMe(): MeExportResponse {
        val response = httpClient.get(endpointUrl("/api/v1/me/export")) {
            applyBearerAuth()
        }
        return decodeOrThrow(response)
    }

    suspend fun getMeSessions(): List<SessionSummary> {
        val response = httpClient.get(endpointUrl("/api/v1/me/sessions")) {
            applyBearerAuth()
        }
        return decodeOrThrow(response)
    }

    suspend fun deleteMeSession(sessionId: String) {
        val encodedId = sessionId.encodeURLPathPart()
        val response = httpClient.delete(endpointUrl("/api/v1/me/sessions/$encodedId")) {
            applyBearerAuth()
        }
        ensureSuccess(response)
    }

    suspend fun uploadMyAvatar(
        bytes: ByteArray,
        filename: String,
        contentType: String = ContentType.Application.OctetStream.toString(),
    ): FileRef = uploadAvatar("/api/v1/me/avatar", bytes, filename, contentType)

    internal suspend fun uploadAvatar(path: String, bytes: ByteArray, filename: String, contentType: String): FileRef {
        val safeFilename = filename
            .replace("\"", "_")
            .replace("\r", "")
            .replace("\n", "")
            .ifBlank { "avatar.bin" }
        val response = httpClient.put(endpointUrl(path)) {
            applyBearerAuth()
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append(
                            key = "file",
                            value = bytes,
                            headers = Headers.build {
                                append(HttpHeaders.ContentType, contentType)
                                append(HttpHeaders.ContentDisposition, "filename=\"$safeFilename\"")
                            },
                        )
                    },
                ),
            )
        }
        return decodeOrThrow(response)
    }

    suspend fun deleteMyAvatar() {
        val response = httpClient.delete(endpointUrl("/api/v1/me/avatar")) {
            applyBearerAuth()
        }
        ensureSuccess(response)
    }

    internal suspend fun HttpRequestBuilder.applyBearerAuth() {
        val token = accessTokenProvider()
        if (!token.isNullOrBlank()) {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    internal suspend inline fun <reified T> decodeOrThrow(response: HttpResponse): T {
        ensureSuccess(response)
        return response.body()
    }

    internal suspend fun ensureSuccess(response: HttpResponse) {
        if (!response.status.isSuccess()) {
            val rawBody = response.bodyAsText()
            val errorResponse = parseErrorResponse(rawBody, response.status)
            throw ApiClientException(response.status, errorResponse)
        }
    }

    private fun parseErrorResponse(rawBody: String, status: HttpStatusCode): ApiErrorResponse {
        if (rawBody.isNotBlank()) {
            try {
                return TabalaJson.decodeFromString<ApiErrorResponse>(rawBody)
            } catch (_: SerializationException) {
                // Fall back to a synthetic error envelope for non-JSON upstream errors.
            }
        }
        return ApiErrorResponse(
            error = ApiErrorDetail(
                code = ErrorCodes.INTERNAL_ERROR,
                message = rawBody.ifBlank { status.description },
            ),
        )
    }
}
