@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bitdesal.tabala

private fun jsReadApiBaseUrlMeta(): String = js(
    """(() => {
        const meta = document.querySelector('meta[name="tabala-api-base-url"]');
        return meta ? (meta.getAttribute('content') || '') : '';
    })()""",
)

private fun jsReadPrivacyPolicyUrlMeta(): String = js(
    """(() => {
        const meta = document.querySelector('meta[name="tabala-privacy-policy-url"]');
        return meta ? (meta.getAttribute('content') || '') : '';
    })()""",
)

private fun jsHideBootLoader(): Unit = js(
    """(() => {
        const loader = document.getElementById('tabala-boot-loader');
        if (loader) {
            loader.hidden = true;
        }
    })()""",
)

actual fun readConfiguredApiBaseUrl(): String? = jsReadApiBaseUrlMeta().takeIf { it.isNotBlank() }

actual fun readConfiguredPrivacyPolicyUrl(): String? = jsReadPrivacyPolicyUrlMeta().takeIf { it.isNotBlank() }

actual fun hideBootLoader() {
    jsHideBootLoader()
}
