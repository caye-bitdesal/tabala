package com.bitdesal.tabala.platform

private class NoOpGoogleSignInBridge : GoogleSignInBridge {
    override fun renderButton(
        clientId: String,
        locale: String,
        onCredential: (GoogleCredentialPayload) -> Unit,
        onError: (String) -> Unit,
    ) = Unit

    override fun setOverlayVisible(visible: Boolean, pushBelowErrorBanner: Boolean) = Unit

    override fun disableAutoSelect() = Unit
}

actual fun ensureGoogleSignInOverlayDom() = Unit

actual fun createGoogleSignInBridge(): GoogleSignInBridge = NoOpGoogleSignInBridge()
