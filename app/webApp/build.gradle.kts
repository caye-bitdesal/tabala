import org.gradle.language.jvm.tasks.ProcessResources
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val defaultApiBaseUrl = "http://localhost:8080/api/v1"
val apiBaseUrlPlaceholder = "__API_BASE_URL__"

val resolvedApiBaseUrl: String = (findProperty("apiBaseUrl") as String?)
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: defaultApiBaseUrl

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
    inputs.property("apiBaseUrl", resolvedApiBaseUrl)
    filesMatching("index.html") {
        filter { line -> line.replace(apiBaseUrlPlaceholder, resolvedApiBaseUrl) }
    }
}
