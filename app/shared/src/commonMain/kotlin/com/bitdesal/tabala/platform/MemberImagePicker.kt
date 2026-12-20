package com.bitdesal.tabala.platform

import com.bitdesal.tabala.feature.members.MemberImage

fun interface MemberImagePicker {
    fun open(maxBytes: Int, onSelected: (MemberImage?) -> Unit)
    fun open(onSelected: (MemberImage?) -> Unit) = open(5 * 1024 * 1024, onSelected)
}

internal expect val memberImagePicker: MemberImagePicker?
