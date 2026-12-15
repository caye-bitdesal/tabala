import org.apache.tools.ant.filters.ReplaceTokens
import org.gradle.language.jvm.tasks.ProcessResources
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val apiBaseUrlProvider = providers.gradleProperty("apiBaseUrl")
    .map { it.trim() }
    .orElse("http://localhost:8080/api/v1")

kotlin {
    js {
        browser()
        binaries.executable()
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":app:shared"))
            implementation(libs.compose.ui)
            implementation(libs.koin.core)
        }
    }
}

tasks.withType<ProcessResources>().configureEach {
    val resolvedUrl = apiBaseUrlProvider.get().ifEmpty { "http://localhost:8080/api/v1" }
    inputs.property("apiBaseUrl", resolvedUrl)
    filesMatching("index.html") {
        filter(mapOf("tokens" to mapOf("API_BASE_URL" to resolvedUrl)), ReplaceTokens::class.java)
    }
}
