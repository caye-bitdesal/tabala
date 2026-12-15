package com.bitdesal.tabala.openapi

import com.bitdesal.tabala.database.openDatabaseAccess
import com.bitdesal.tabala.module
import com.bitdesal.tabala.testEnvConfig
import io.ktor.server.application.plugin
import io.ktor.server.routing.HttpMethodRouteSelector
import io.ktor.server.routing.PathSegmentConstantRouteSelector
import io.ktor.server.routing.PathSegmentOptionalParameterRouteSelector
import io.ktor.server.routing.PathSegmentParameterRouteSelector
import io.ktor.server.routing.PathSegmentTailcardRouteSelector
import io.ktor.server.routing.PathSegmentWildcardRouteSelector
import io.ktor.server.routing.RoutingNode
import io.ktor.server.routing.RoutingRoot
import io.ktor.server.routing.getAllRoutes
import io.ktor.server.testing.testApplication
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private const val OPENAPI_RESOURCE_PATH = "openapi/openapi.yaml"

private val VALID_OPENAPI_HTTP_METHODS = setOf(
    "get",
    "put",
    "post",
    "delete",
    "options",
    "head",
    "patch",
    "trace",
)

private val EXCLUDED_DOC_PATHS = setOf(
    "/api/v1/openapi.yaml",
    "/api/v1/docs",
)

private const val EXCLUDED_DOC_PREFIX = "/api/v1/docs/"
private const val KTOR_CORS_WILDCARD_PARAM = "cors-options-wildcard"

data class ApiRouteKey(
    val method: String,
    val path: String,
) : Comparable<ApiRouteKey> {
    override fun compareTo(other: ApiRouteKey): Int =
        compareValuesBy(this, other, ApiRouteKey::path, ApiRouteKey::method)

    override fun toString(): String = "$method $path"
}

data class RouteParityDiff(
    val missingFromOpenApi: List<ApiRouteKey>,
    val extraInOpenApi: List<ApiRouteKey>,
) {
    val isInSync: Boolean get() = missingFromOpenApi.isEmpty() && extraInOpenApi.isEmpty()

    fun formatFailureMessage(): String = buildString {
        appendLine("OpenAPI spec and Ktor routes are out of sync:")
        if (missingFromOpenApi.isNotEmpty()) {
            appendLine("  Missing from openapi.yaml (registered in Ktor):")
            missingFromOpenApi.forEach { appendLine("    - $it") }
        }
        if (extraInOpenApi.isNotEmpty()) {
            appendLine("  Extra in openapi.yaml (not registered in Ktor):")
            extraInOpenApi.forEach { appendLine("    - $it") }
        }
    }.trimEnd()
}

internal fun computeRouteParityDiff(
    ktorRoutes: Set<ApiRouteKey>,
    openApiRoutes: Set<ApiRouteKey>,
): RouteParityDiff = RouteParityDiff(
    missingFromOpenApi = (ktorRoutes - openApiRoutes).sorted(),
    extraInOpenApi = (openApiRoutes - ktorRoutes).sorted(),
)

internal fun assertRouteParity(
    ktorRoutes: Set<ApiRouteKey>,
    openApiRoutes: Set<ApiRouteKey>,
) {
    val diff = computeRouteParityDiff(ktorRoutes, openApiRoutes)
    if (!diff.isInSync) {
        throw AssertionError(diff.formatFailureMessage())
    }
}

private fun isExcludedDocRoute(path: String): Boolean =
    path in EXCLUDED_DOC_PATHS || path.startsWith(EXCLUDED_DOC_PREFIX)

private fun normalizePath(rawPath: String): String {
    val collapsed = rawPath.replace(Regex("/+"), "/")
    val withLeadingSlash = if (collapsed.startsWith('/')) collapsed else "/$collapsed"
    return if (withLeadingSlash.length > 1) withLeadingSlash.trimEnd('/') else withLeadingSlash
}

private fun collectKtorApiRoutes(root: RoutingRoot): Set<ApiRouteKey> {
    val routes = linkedSetOf<ApiRouteKey>()

    for (leaf in root.getAllRoutes()) {
        val chain = generateSequence<RoutingNode>(leaf) { it.parent }.toList().asReversed()
        val segments = mutableListOf<String>()
        var method: String? = null

        for (node in chain) {
            when (val selector = node.selector) {
                is PathSegmentConstantRouteSelector -> segments += selector.value
                is PathSegmentParameterRouteSelector -> segments += "{${selector.name}}"
                is PathSegmentOptionalParameterRouteSelector -> segments += "{${selector.name}}"
                is PathSegmentWildcardRouteSelector -> segments += "*"
                is PathSegmentTailcardRouteSelector -> {
                    segments += if (selector.name.isEmpty()) "{...}" else "{${selector.name}...}"
                }
                is HttpMethodRouteSelector -> method = selector.method.value.uppercase()
                else -> Unit
            }
        }

        val resolvedMethod = method ?: continue
        val isSyntheticCorsPreflight = resolvedMethod == "OPTIONS" && chain.any { node ->
            val selector = node.selector
            selector is PathSegmentTailcardRouteSelector && selector.name == KTOR_CORS_WILDCARD_PARAM
        }
        if (isSyntheticCorsPreflight) continue

        val path = normalizePath("/" + segments.joinToString("/"))
        if (!isExcludedDocRoute(path)) {
            routes += ApiRouteKey(method = resolvedMethod, path = path)
        }
    }

    return routes
}

private fun parseOpenApiDocument(): Map<String, Any?> {
    val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(OPENAPI_RESOURCE_PATH)
        ?: error("Missing classpath resource: $OPENAPI_RESOURCE_PATH")
    val yaml = Yaml(SafeConstructor(LoaderOptions()))
    val parsed = stream.use { yaml.load<Any>(it) }
    @Suppress("UNCHECKED_CAST")
    return parsed as? Map<String, Any?> ?: error("$OPENAPI_RESOURCE_PATH root must be a YAML mapping")
}

private fun validateOpenApi31Structure(doc: Map<String, Any?>): Set<ApiRouteKey> {
    val version = doc["openapi"]?.toString()
        ?: error("Missing required top-level 'openapi' field")
    assertTrue(version.startsWith("3.1."), "Expected OpenAPI 3.1.x version, got '$version'")

    @Suppress("UNCHECKED_CAST")
    val info = doc["info"] as? Map<String, Any?>
        ?: error("Missing required top-level 'info' mapping")
    assertTrue(info["title"]?.toString()?.isNotBlank() == true, "info.title must not be blank")
    assertTrue(info["version"]?.toString()?.isNotBlank() == true, "info.version must not be blank")

    @Suppress("UNCHECKED_CAST")
    val paths = doc["paths"] as? Map<String, Any?>
        ?: error("Missing required top-level 'paths' mapping")
    assertTrue(paths.isNotEmpty(), "paths must define at least one API path")

    validateInternalRefs(doc, doc)

    val operations = linkedSetOf<ApiRouteKey>()
    for ((rawPath, pathItemRaw) in paths) {
        val normalizedPath = normalizePath(rawPath)
        @Suppress("UNCHECKED_CAST")
        val pathItem = pathItemRaw as? Map<String, Any?>
            ?: error("Path item '$rawPath' must be a YAML mapping")
        for ((key, opRaw) in pathItem) {
            val lowerKey = key.lowercase()
            if (lowerKey !in VALID_OPENAPI_HTTP_METHODS) continue
            @Suppress("UNCHECKED_CAST")
            val op = opRaw as? Map<String, Any?>
                ?: error("Operation '${lowerKey.uppercase()} $rawPath' must be a YAML mapping")
            @Suppress("UNCHECKED_CAST")
            val responses = op["responses"] as? Map<String, Any?>
            assertTrue(
                !responses.isNullOrEmpty(),
                "Operation '${lowerKey.uppercase()} $rawPath' must declare at least one response",
            )
            operations += ApiRouteKey(method = lowerKey.uppercase(), path = normalizedPath)
        }
    }
    return operations
}

private fun validateInternalRefs(root: Map<String, Any?>, node: Any?) {
    when (node) {
        is Map<*, *> -> {
            val ref = node["\$ref"]?.toString()
            if (ref != null && ref.startsWith("#/")) {
                val pointerParts = ref.removePrefix("#/").split('/')
                var cursor: Any? = root
                for (part in pointerParts) {
                    val map = cursor as? Map<*, *>
                        ?: error("Broken JSON pointer '$ref' at segment '$part'")
                    if (!map.containsKey(part)) {
                        error("Broken JSON pointer '$ref': missing key '$part'")
                    }
                    cursor = map[part]
                }
            }
            node.values.forEach { validateInternalRefs(root, it) }
        }
        is List<*> -> node.forEach { validateInternalRefs(root, it) }
    }
}

class OpenApiRouteSyncTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun dbPath() = tempFolder.root.resolve("app.db").absolutePath

    @Test
    fun `openapi yaml is valid OpenAPI 3_1 and matches registered Ktor routes`() = testApplication {
        lateinit var routingRoot: RoutingRoot
        val config = testEnvConfig(dbPath()).copy(enableApiDocs = true)
        application {
            module(config, openDatabaseAccess(config.dbPath))
            routingRoot = plugin(RoutingRoot)
        }
        startApplication()

        val doc = parseOpenApiDocument()
        val openApiRoutes = validateOpenApi31Structure(doc)
        val ktorRoutes = collectKtorApiRoutes(routingRoot)

        assertTrue(ktorRoutes.isNotEmpty(), "Expected Ktor routing tree to expose API routes")
        assertRouteParity(ktorRoutes = ktorRoutes, openApiRoutes = openApiRoutes)
    }

    @Test
    fun `route parity check reports clear missing and extra diff on mismatch`() {
        val ktorRoutes = setOf(
            ApiRouteKey("GET", "/api/health"),
            ApiRouteKey("GET", "/api/v1/undocumented"),
        )
        val openApiRoutes = setOf(
            ApiRouteKey("GET", "/api/health"),
            ApiRouteKey("POST", "/api/v1/stale-operation"),
        )

        val diff = computeRouteParityDiff(ktorRoutes = ktorRoutes, openApiRoutes = openApiRoutes)
        assertEquals(listOf(ApiRouteKey("GET", "/api/v1/undocumented")), diff.missingFromOpenApi)
        assertEquals(listOf(ApiRouteKey("POST", "/api/v1/stale-operation")), diff.extraInOpenApi)

        val error = assertFailsWith<AssertionError> {
            assertRouteParity(ktorRoutes = ktorRoutes, openApiRoutes = openApiRoutes)
        }
        val message = error.message.orEmpty()
        assertTrue(message.contains("Missing from openapi.yaml"), "Expected missing section in:\n$message")
        assertTrue(message.contains("GET /api/v1/undocumented"), "Expected missing route in:\n$message")
        assertTrue(message.contains("Extra in openapi.yaml"), "Expected extra section in:\n$message")
        assertTrue(message.contains("POST /api/v1/stale-operation"), "Expected extra route in:\n$message")
    }
}
