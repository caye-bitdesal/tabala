package com.bitdesal.tabala.platform

/**
 * Triggers a client-side file download of [bytes] with the suggested [filename] and [mimeType].
 * On `wasmJs`, creates a browser `Blob` and clicks a temporary `<a download>` element.
 * Non-web targets provide compile-safe no-op implementations until native export is specified.
 */
expect fun downloadBytes(filename: String, mimeType: String, bytes: ByteArray)
