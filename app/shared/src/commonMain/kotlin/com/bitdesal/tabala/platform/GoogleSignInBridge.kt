package com.bitdesal.tabala.platform

data class GoogleCredentialPayload(
    val idToken: String,
    val nonce: String,
)

interface GoogleSignInBridge {
    /**
     * Generates a fresh cryptographic `nonce`, initializes Google Identity Services with
     * [clientId], renders the official Google Sign-In button into `#google-signin-button`,
     * and invokes [onCredential] with `(idToken, nonce)` on sign-in.
     */
    fun renderButton(
        clientId: String,
        locale: String = "ca",
        onCredential: (GoogleCredentialPayload) -> Unit,
        onError: (String) -> Unit = {},
    )

    /** Toggles visibility of `#google-signin-overlay` (shown only on `/entra`). */
    fun setOverlayVisible(visible: Boolean, pushBelowErrorBanner: Boolean = false)

    /** Invokes `google.accounts.id.disableAutoSelect()` on logout or account switch. */
    fun disableAutoSelect()
}

expect fun createGoogleSignInBridge(): GoogleSignInBridge

/**
 * Creates `#google-signin-overlay` / `#google-signin-button` if missing.
 * On wasm web, Compose viewport setup can replace `document.body` children,
 * so nodes from `index.html` may not exist in the live DOM after startup.
 */
expect fun ensureGoogleSignInOverlayDom()
