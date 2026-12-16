@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bitdesal.tabala

import com.bitdesal.tabala.i18n.LanguagePlatform

// Accessing localStorage itself can throw when browser storage is disabled.
private fun readLanguage(): String = js(
    """(() => { try { return localStorage.getItem('tabala.locale') || ''; } catch (_) { return ''; } })()""",
)

private fun saveLanguage(code: String): Unit = js(
    """(() => { try { localStorage.setItem('tabala.locale', code); } catch (_) {} })()""",
)

private fun updatePage(code: String, title: String): Unit = js(
    """(() => { document.documentElement.lang = code; document.title = title; })()""",
)

actual fun browserLanguagePlatform(): LanguagePlatform = object : LanguagePlatform {
    override fun readCode() = readLanguage()
    override fun saveCode(code: String) = saveLanguage(code)
    override fun updateDocument(code: String, title: String) = updatePage(code, title)
}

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
