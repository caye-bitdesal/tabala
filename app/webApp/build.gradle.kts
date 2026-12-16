import org.gradle.language.jvm.tasks.ProcessResources
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val apiBaseUrlProvider = providers.gradleProperty("apiBaseUrl")
    .map { it.trim() }
    .orElse("http://localhost:8081/api/v1")

val privacyPolicyUrlProvider = providers.gradleProperty("privacyPolicyUrl")
    .map { it.trim() }
    .orElse("https://muixerangadelx.com/privacitat")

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

private fun resolvedApiBaseUrl(): String =
    apiBaseUrlProvider.orNull?.trim().orEmpty().ifEmpty { "http://localhost:8081/api/v1" }

private fun resolvedPrivacyPolicyUrl(): String =
    privacyPolicyUrlProvider.orNull?.trim().orEmpty().ifEmpty { "https://muixerangadelx.com/privacitat" }

tasks.withType<ProcessResources>().configureEach {
    inputs.property("apiBaseUrl", apiBaseUrlProvider)
    inputs.property("privacyPolicyUrl", privacyPolicyUrlProvider)
    filesMatching("index.html") {
        filter { line ->
            line
                .replace("@API_BASE_URL@", resolvedApiBaseUrl())
                .replace("@PRIVACY_POLICY_URL@", resolvedPrivacyPolicyUrl())
        }
    }
}
