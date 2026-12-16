package com.bitdesal.tabala.platform

actual fun downloadBytes(filename: String, mimeType: String, bytes: ByteArray) {
    // JS target is out of v1 scope; wasmJsMain holds the production browser implementation.
}
