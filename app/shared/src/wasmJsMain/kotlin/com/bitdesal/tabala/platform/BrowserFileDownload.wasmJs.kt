@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package com.bitdesal.tabala.platform

import kotlin.io.encoding.Base64

private fun jsDownloadBase64(filename: String, mimeType: String, base64: String): Unit = js(
    """(() => {
        const binary = atob(base64);
        const bytes = new Uint8Array(binary.length);
        for (let i = 0; i < binary.length; i++) {
            bytes[i] = binary.charCodeAt(i);
        }
        const blob = new Blob([bytes], { type: mimeType });
        const url = URL.createObjectURL(blob);
        const anchor = document.createElement('a');
        anchor.href = url;
        anchor.download = filename;
        anchor.style.display = 'none';
        document.body.appendChild(anchor);
        anchor.click();
        document.body.removeChild(anchor);
        window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    })()""",
)

actual fun downloadBytes(filename: String, mimeType: String, bytes: ByteArray) {
    jsDownloadBase64(
        filename = filename,
        mimeType = mimeType,
        base64 = Base64.encode(bytes),
    )
}
