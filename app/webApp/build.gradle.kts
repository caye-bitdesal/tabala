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
            implementation(libs.compose.components.resources)
            implementation(libs.compose.ui)
            implementation(libs.koin.core)
        }
    }
}

tasks.withType<ProcessResources>().configureEach {
    // The HTML filter must capture plain values, not the Gradle script instance.
    val apiBaseUrl = apiBaseUrlProvider.get()
    val privacyPolicyUrl = privacyPolicyUrlProvider.get()
    inputs.property("apiBaseUrl", apiBaseUrl)
    inputs.property("privacyPolicyUrl", privacyPolicyUrl)
    filesMatching("index.html") {
        filter { line ->
            line
                .replace("@API_BASE_URL@", apiBaseUrl)
                .replace("@PRIVACY_POLICY_URL@", privacyPolicyUrl)
        }
    }
}
