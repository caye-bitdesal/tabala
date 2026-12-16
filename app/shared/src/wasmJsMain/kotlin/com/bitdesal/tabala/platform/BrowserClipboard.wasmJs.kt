@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bitdesal.tabala.platform

private fun jsCopyText(text: String): Unit = js(
    """((t) => {
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(t);
        }
    })""",
)

actual fun copyTextToClipboard(text: String) {
    jsCopyText(text)
}