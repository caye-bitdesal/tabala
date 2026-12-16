package com.bitdesal.tabala.platform

import com.bitdesal.tabala.feature.members.MemberImage

fun interface MemberImagePicker {
    fun open(onSelected: (MemberImage?) -> Unit)
}

internal expect val memberImagePicker: MemberImagePicker?
