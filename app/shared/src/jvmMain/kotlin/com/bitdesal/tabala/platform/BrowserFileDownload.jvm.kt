package com.bitdesal.tabala.platform

actual fun downloadBytes(filename: String, mimeType: String, bytes: ByteArray) {
    // Desktop JVM target is out of v1 scope; compile-safe no-op.
}
