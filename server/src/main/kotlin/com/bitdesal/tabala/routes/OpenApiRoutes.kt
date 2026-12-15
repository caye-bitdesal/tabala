package com.bitdesal.tabala.routes

import com.bitdesal.tabala.api.ErrorCodes
import com.bitdesal.tabala.error.AppException
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route

private const val OPENAPI_RESOURCE_PATH = "openapi/openapi.yaml"
private const val SWAGGER_INDEX_RESOURCE_PATH = "swagger-ui/index.html"
private const val SWAGGER_BUNDLE_ASSET = "swagger-ui-bundle.js"
private const val SWAGGER_CSS_ASSET = "swagger-ui.css"
private const val NOSNIFF_HEADER = "X-Content-Type-Options"
private const val NOSNIFF_VALUE = "nosniff"
private const val CACHE_CONTROL_DOCS_HTML = "no-cache"
private const val CACHE_CONTROL_SWAGGER_ASSETS = "public, max-age=86400"

private val APPLICATION_YAML_UTF8 = ContentType("application", "yaml").withCharset(Charsets.UTF_8)
private val TEXT_HTML_UTF8 = ContentType.Text.Html.withCharset(Charsets.UTF_8)
private val APPLICATION_JS_UTF8 = ContentType.Application.JavaScript.withCharset(Charsets.UTF_8)
private val TEXT_CSS_UTF8 = ContentType.Text.CSS.withCharset(Charsets.UTF_8)

private data class StaticDocAsset(
    val bytes: ByteArray,
    val contentType: ContentType,
    val cacheControl: String,
)

private fun loadClasspathResource(resourcePath: String): ByteArray {
    val classLoader = Thread.currentThread().contextClassLoader ?: Route::class.java.classLoader
    return classLoader.getResourceAsStream(resourcePath)?.use { it.readBytes() }
        ?: error("Missing required classpath resource: $resourcePath")
}

private suspend fun ApplicationCall.respondDocAsset(asset: StaticDocAsset) {
    response.header(NOSNIFF_HEADER, NOSNIFF_VALUE)
    response.header(HttpHeaders.CacheControl, asset.cacheControl)
    respondBytes(bytes = asset.bytes, contentType = asset.contentType, status = HttpStatusCode.OK)
}

private fun docsDisabledException(): AppException = AppException(
    httpStatus = HttpStatusCode.NotFound,
    errorCode = ErrorCodes.NOT_FOUND,
    message = "Documentació no disponible.",
)

fun Route.registerOpenApiRoutes(enableApiDocs: Boolean) {
    val openApiAsset = StaticDocAsset(
        bytes = loadClasspathResource(OPENAPI_RESOURCE_PATH),
        contentType = APPLICATION_YAML_UTF8,
        cacheControl = CACHE_CONTROL_DOCS_HTML,
    )
    val swaggerIndexAsset = StaticDocAsset(
        bytes = loadClasspathResource(SWAGGER_INDEX_RESOURCE_PATH),
        contentType = TEXT_HTML_UTF8,
        cacheControl = CACHE_CONTROL_DOCS_HTML,
    )
    val swaggerStaticAssets = mapOf(
        SWAGGER_BUNDLE_ASSET to StaticDocAsset(
            bytes = loadClasspathResource("swagger-ui/$SWAGGER_BUNDLE_ASSET"),
            contentType = APPLICATION_JS_UTF8,
            cacheControl = CACHE_CONTROL_SWAGGER_ASSETS,
        ),
        SWAGGER_CSS_ASSET to StaticDocAsset(
            bytes = loadClasspathResource("swagger-ui/$SWAGGER_CSS_ASSET"),
            contentType = TEXT_CSS_UTF8,
            cacheControl = CACHE_CONTROL_SWAGGER_ASSETS,
        ),
    )

    get("/openapi.yaml") {
        call.respondDocAsset(openApiAsset)
    }

    route("/docs") {
        get {
            if (!enableApiDocs) throw docsDisabledException()
            call.respondDocAsset(swaggerIndexAsset)
        }

        get("/{asset}") {
            if (!enableApiDocs) throw docsDisabledException()
            val assetName = call.parameters["asset"]
            val asset = swaggerStaticAssets[assetName] ?: throw docsDisabledException()
            call.respondDocAsset(asset)
        }
    }
}
