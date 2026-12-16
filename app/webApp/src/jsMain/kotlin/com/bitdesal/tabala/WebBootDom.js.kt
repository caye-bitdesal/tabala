package com.bitdesal.tabala

import com.bitdesal.tabala.i18n.LanguagePlatform
import kotlinx.browser.document

actual fun browserLanguagePlatform(): LanguagePlatform = LanguagePlatform.InMemory

actual fun readConfiguredApiBaseUrl(): String? {
    val meta = document.querySelector("meta[name=\"tabala-api-base-url\"]")
    return meta?.getAttribute("content")?.takeIf { it.isNotBlank() }
}

actual fun readConfiguredPrivacyPolicyUrl(): String? {
    val meta = document.querySelector("meta[name=\"tabala-privacy-policy-url\"]")
    return meta?.getAttribute("content")?.takeIf { it.isNotBlank() }
}

actual fun hideBootLoader() {
    document.getElementById("tabala-boot-loader")?.setAttribute("hidden", "true")
}
