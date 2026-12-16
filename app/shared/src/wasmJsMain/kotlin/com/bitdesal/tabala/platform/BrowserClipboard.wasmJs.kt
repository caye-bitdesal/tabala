@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bitdesal.tabala.platform

private fun jsCopyText(text: String): Unit = js(
    """(() => {
        if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(text);
        }
    })()""",
)

actual fun copyTextToClipboard(text: String) {
    jsCopyText(text)
}