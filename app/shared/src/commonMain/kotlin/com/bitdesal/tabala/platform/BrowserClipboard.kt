package com.bitdesal.tabala.platform

/** Copies [text] to the system clipboard (wasmJs); no-op on other targets until needed. */
expect fun copyTextToClipboard(text: String)