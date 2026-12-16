package com.bitdesal.tabala.platform

private class InMemoryWebHistoryController : WebHistoryController {
    private var path: String = "/"

    override fun currentPath(): String = path

    override fun pushPath(path: String) {
        this.path = path
    }

    override fun replacePath(path: String) {
        this.path = path
    }

    override fun addPopStateListener(listener: (String) -> Unit): () -> Unit = {}
}

actual fun createWebHistoryController(): WebHistoryController = InMemoryWebHistoryController()
