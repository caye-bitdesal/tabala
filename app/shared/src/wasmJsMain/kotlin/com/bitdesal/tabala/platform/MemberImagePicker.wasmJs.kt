@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package com.bitdesal.tabala.platform

import com.bitdesal.tabala.feature.members.MemberImage
import kotlin.io.encoding.Base64

private fun selectImage(maxBytes: Int, done: (String, String, String) -> Unit): Unit = js(
    """(() => {
        const input = document.createElement('input');
        input.type = 'file';
        input.accept = 'image/jpeg,image/png,image/webp';
        input.onchange = () => {
            const file = input.files[0];
            if (!file) return;
            if (!file.size || file.size > maxBytes || !input.accept.split(',').includes(file.type)) {
                done('', '', '');
                return;
            }
            const reader = new FileReader();
            reader.onload = () => done(file.name, file.type, reader.result.split(',')[1]);
            reader.onerror = () => done('', '', '');
            reader.readAsDataURL(file);
        };
        input.click();
    })()""",
)

internal actual val memberImagePicker: MemberImagePicker? = MemberImagePicker { maxBytes, result ->
    selectImage(maxBytes) { name, type, data ->
        result(if (data.isEmpty()) null else MemberImage(Base64.decode(data), name, type))
    }
}
