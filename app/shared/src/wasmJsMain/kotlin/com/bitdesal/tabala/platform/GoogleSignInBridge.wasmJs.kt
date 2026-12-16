@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.bitdesal.tabala.platform

private const val MAX_GIS_LOAD_ATTEMPTS = 50
private const val GIS_POLL_INTERVAL_MS = 200

private fun jsEnsureGisOverlayDom(): Unit = js(
    """(() => {
        let overlay = document.getElementById('google-signin-overlay');
        if (!overlay) {
            overlay = document.createElement('div');
            overlay.id = 'google-signin-overlay';
            overlay.className = 'gis-overlay';
            overlay.hidden = true;
            overlay.setAttribute('aria-hidden', 'true');
            document.body.appendChild(overlay);
        }
        let host = document.getElementById('google-signin-button');
        if (!host) {
            host = document.createElement('div');
            host.id = 'google-signin-button';
            host.className = 'gis-button-host';
            overlay.appendChild(host);
        }
    })()""",
)

private fun jsGenerateNonceHex(): String = js(
    """(() => {
        const bytes = new Uint8Array(16);
        window.crypto.getRandomValues(bytes);
        return Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
    })()""",
)

private fun jsSetOverlayVisible(visible: Boolean, pushBelowErrorBanner: Boolean): Unit = js(
    """(() => {
        const overlay = document.getElementById('google-signin-overlay');
        if (!overlay) return;
        if (visible) {
            document.body.appendChild(overlay);
        }
        overlay.classList.toggle('gis-overlay--below-error', !!pushBelowErrorBanner);
        overlay.hidden = !visible;
        overlay.setAttribute('aria-hidden', visible ? 'false' : 'true');
        if (!visible && window.__tabalaGisTimerId) {
            window.clearTimeout(window.__tabalaGisTimerId);
            window.__tabalaGisTimerId = null;
        }
    })()""",
)

private fun jsDisableAutoSelect(): Unit = js(
    """(() => {
        try {
            if (window.google && window.google.accounts && window.google.accounts.id) {
                window.google.accounts.id.disableAutoSelect();
            }
        } catch (_err) {
            // GIS script may not be loaded yet; safe to ignore on logout.
        }
    })()""",
)

private fun jsRenderGisButton(
    clientId: String,
    nonce: String,
    locale: String,
    maxAttempts: Int,
    pollIntervalMs: Int,
    onToken: (String) -> Unit,
    onError: (String) -> Unit,
): Unit = js(
    """(() => {
        if (window.__tabalaGisTimerId) {
            window.clearTimeout(window.__tabalaGisTimerId);
            window.__tabalaGisTimerId = null;
        }
        let attempts = 0;
        function tryInit() {
            const host = document.getElementById('google-signin-button');
            const gis = window.google && window.google.accounts && window.google.accounts.id;
            if (!host || !gis) {
                attempts += 1;
                if (attempts >= maxAttempts) {
                    onError('gis_script_unavailable');
                    return;
                }
                window.__tabalaGisTimerId = window.setTimeout(tryInit, pollIntervalMs);
                return;
            }
            try {
                host.innerHTML = '';
                gis.initialize({
                    client_id: clientId,
                    nonce: nonce,
                    use_fedcm_for_prompt: true,
                    callback: function (response) {
                        if (response && response.credential) {
                            onToken(response.credential);
                        } else {
                            onError('gis_missing_credential');
                        }
                    }
                });
                gis.renderButton(host, {
                    theme: 'outline',
                    size: 'large',
                    text: 'signin_with',
                    locale: locale,
                    width: 280
                });
            } catch (err) {
                onError(String(err));
            }
        }
        tryInit();
    })()""",
)

private class WasmGoogleSignInBridge : GoogleSignInBridge {

    override fun renderButton(
        clientId: String,
        locale: String,
        onCredential: (GoogleCredentialPayload) -> Unit,
        onError: (String) -> Unit,
    ) {
        ensureGoogleSignInOverlayDom()
        val nonce = jsGenerateNonceHex()
        jsRenderGisButton(
            clientId = clientId,
            nonce = nonce,
            locale = locale,
            maxAttempts = MAX_GIS_LOAD_ATTEMPTS,
            pollIntervalMs = GIS_POLL_INTERVAL_MS,
            onToken = { idToken ->
                onCredential(GoogleCredentialPayload(idToken = idToken, nonce = nonce))
            },
            onError = onError,
        )
    }

    override fun setOverlayVisible(visible: Boolean, pushBelowErrorBanner: Boolean) {
        ensureGoogleSignInOverlayDom()
        jsSetOverlayVisible(visible, pushBelowErrorBanner)
    }

    override fun disableAutoSelect() {
        jsDisableAutoSelect()
    }
}

actual fun ensureGoogleSignInOverlayDom() {
    jsEnsureGisOverlayDom()
}

actual fun createGoogleSignInBridge(): GoogleSignInBridge = WasmGoogleSignInBridge()
