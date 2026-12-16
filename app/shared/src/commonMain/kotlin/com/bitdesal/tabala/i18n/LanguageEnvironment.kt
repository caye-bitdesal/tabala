// Compose Resources 1.13 has no public per-composition locale override. Keep this adapter
// isolated and verify the resource selection test when upgrading Compose.
@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")
@file:OptIn(org.jetbrains.compose.resources.InternalResourceApi::class)

package com.bitdesal.tabala.i18n

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import com.bitdesal.tabala.model.enums.PreferredLocale
import org.jetbrains.compose.resources.ComposeEnvironment
import org.jetbrains.compose.resources.DensityQualifier
import org.jetbrains.compose.resources.LanguageQualifier
import org.jetbrains.compose.resources.LocalComposeEnvironment
import org.jetbrains.compose.resources.RegionQualifier
import org.jetbrains.compose.resources.ResourceEnvironment
import org.jetbrains.compose.resources.ScriptQualifier
import org.jetbrains.compose.resources.ThemeQualifier

val LocalLanguage = compositionLocalOf { PreferredLocale.CA }
val LocalSelectLanguage = compositionLocalOf<(PreferredLocale) -> Unit> { {} }
internal val LocalLanguageSyncing = compositionLocalOf { false }

@Composable
internal fun LanguageEnvironment(
    locale: PreferredLocale,
    onSelect: (PreferredLocale) -> Unit,
    syncing: Boolean,
    content: @Composable () -> Unit,
) {
    val environment = remember(locale) { LanguageResources(locale) }
    CompositionLocalProvider(
        LocalLanguage provides locale,
        LocalSelectLanguage provides onSelect,
        LocalLanguageSyncing provides syncing,
        LocalComposeEnvironment provides environment,
        content = content,
    )
}

// Override resource selection, not the composition identity: keep navigation and remembered UI state.
private class LanguageResources(private val locale: PreferredLocale) : ComposeEnvironment {
    @Composable
    override fun rememberEnvironment(): ResourceEnvironment {
        val density = LocalDensity.current.density
        val dark = isSystemInDarkTheme()
        return remember(locale, density, dark) { languageResources(locale, density, dark) }
    }
}

internal fun languageResources(locale: PreferredLocale, density: Float, dark: Boolean) =
    ResourceEnvironment(
        LanguageQualifier(locale.code),
        ScriptQualifier(""),
        RegionQualifier(if (locale == PreferredLocale.EN) "GB" else "ES"),
        ThemeQualifier.selectByValue(dark),
        DensityQualifier.selectByDensity(density),
    )
