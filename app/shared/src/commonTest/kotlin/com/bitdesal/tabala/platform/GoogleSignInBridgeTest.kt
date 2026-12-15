package com.bitdesal.tabala.platform

import kotlin.test.Test

class GoogleSignInBridgeTest {

    @Test
    fun `default bridge stub handles lifecycle calls safely on JVM`() {
        val bridge = createGoogleSignInBridge()
        bridge.setOverlayVisible(true)
        bridge.renderButton(clientId = "test-client-id", onCredential = {})
        bridge.disableAutoSelect()
        bridge.setOverlayVisible(false)
    }
}
