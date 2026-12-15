package com.bitdesal.tabala.platform

interface WebHistoryController {
    fun currentPath(): String
    fun pushPath(path: String)
    fun replacePath(path: String)
    fun addPopStateListener(listener: (String) -> Unit): () -> Unit
}

expect fun createWebHistoryController(): WebHistoryController
