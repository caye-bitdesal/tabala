@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bitdesal.tabala.platform

private fun jsCurrentPathname(): String = js("window.location.pathname || '/'")

private fun jsPushPath(path: String): Unit = js(
    """(() => {
        if (window.location.pathname !== path) {
            window.history.pushState({ tabalaRoute: path }, '', path);
        }
    })()""",
)

private fun jsReplacePath(path: String): Unit = js(
    """(() => {
        window.history.replaceState({ tabalaRoute: path }, '', path);
    })()""",
)

private fun jsRegisterPopStateListener(id: String, callback: (String) -> Unit): Unit = js(
    """(() => {
        window.__tabalaPopListeners = window.__tabalaPopListeners || {};
        const handler = function () {
            callback(window.location.pathname || '/');
        };
        window.__tabalaPopListeners[id] = handler;
        window.addEventListener('popstate', handler);
    })()""",
)

private fun jsUnregisterPopStateListener(id: String): Unit = js(
    """(() => {
        if (window.__tabalaPopListeners && window.__tabalaPopListeners[id]) {
            window.removeEventListener('popstate', window.__tabalaPopListeners[id]);
            delete window.__tabalaPopListeners[id];
        }
    })()""",
)

private class WasmWebHistoryController : WebHistoryController {
    private var nextListenerId = 0

    override fun currentPath(): String = jsCurrentPathname()

    override fun pushPath(path: String) {
        jsPushPath(path)
    }

    override fun replacePath(path: String) {
        jsReplacePath(path)
    }

    override fun addPopStateListener(listener: (String) -> Unit): () -> Unit {
        val id = "pop-${nextListenerId++}"
        jsRegisterPopStateListener(id, listener)
        return { jsUnregisterPopStateListener(id) }
    }
}

actual fun createWebHistoryController(): WebHistoryController = WasmWebHistoryController()
