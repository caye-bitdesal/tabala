package com.bitdesal.tabala

import com.bitdesal.tabala.i18n.LanguagePlatform

expect fun browserLanguagePlatform(): LanguagePlatform

expect fun readConfiguredApiBaseUrl(): String?

expect fun readConfiguredPrivacyPolicyUrl(): String?

expect fun hideBootLoader()
