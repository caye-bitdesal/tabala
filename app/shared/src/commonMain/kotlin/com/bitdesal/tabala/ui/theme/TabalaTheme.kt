package com.bitdesal.tabala.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import org.jetbrains.compose.resources.Font
import tabala.app.shared.generated.resources.Res
import tabala.app.shared.generated.resources.roboto_bold
import tabala.app.shared.generated.resources.roboto_medium
import tabala.app.shared.generated.resources.roboto_regular

object TabalaColors {
    val Red = Color(0xFFBB2029)
    val RedDark = Color(0xFF991820)
    val RedSoft = Color(0xFFFDF0F1)
    val Navy = Color(0xFF14005E)
    val NavyPill = Color(0xFF14005E)
    val NavyAvatar = Color(0xFF230E73)
    val Yellow = Color(0xFFFFC432)
    val CreamHighlight = Color(0xFFFFF8E6)
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)
    val InkPrimary = Color(0xFF111315)
    val InkSecondary = Color(0xFF5A5F66)
    val SurfaceMuted = Color(0xFFF6F6F7)
    val BorderLight = Color(0xFFE3E5E8)
    val Scrim = Color(0x66000000)
    val SuccessGreen = Color(0xFF1E7E34)
    val SuccessSoft = Color(0xFFEBF7EE)
}

private val TabalaLightColorScheme = lightColorScheme(
    primary = TabalaColors.Red,
    onPrimary = TabalaColors.White,
    primaryContainer = TabalaColors.RedSoft,
    onPrimaryContainer = TabalaColors.RedDark,
    secondary = TabalaColors.Navy,
    onSecondary = TabalaColors.White,
    secondaryContainer = TabalaColors.CreamHighlight,
    onSecondaryContainer = TabalaColors.Navy,
    tertiary = TabalaColors.Yellow,
    onTertiary = TabalaColors.Black,
    background = TabalaColors.White,
    onBackground = TabalaColors.Black,
    surface = TabalaColors.White,
    onSurface = TabalaColors.Black,
    surfaceVariant = TabalaColors.SurfaceMuted,
    onSurfaceVariant = TabalaColors.InkSecondary,
    outline = TabalaColors.BorderLight,
    outlineVariant = TabalaColors.BorderLight,
    error = TabalaColors.Red,
    onError = TabalaColors.White,
    errorContainer = TabalaColors.RedSoft,
    onErrorContainer = TabalaColors.RedDark,
)

private val TabalaShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

@Composable
fun tabalaRobotoFontFamily(): FontFamily = FontFamily(
    Font(Res.font.roboto_regular, FontWeight.Normal),
    Font(Res.font.roboto_medium, FontWeight.Medium),
    Font(Res.font.roboto_bold, FontWeight.Bold),
)

@Composable
private fun tabalaTypography(fontFamily: FontFamily): Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp,
    ),
)

@Composable
fun TabalaTheme(content: @Composable () -> Unit) {
    val fontFamily = tabalaRobotoFontFamily()
    MaterialTheme(
        colorScheme = TabalaLightColorScheme,
        typography = tabalaTypography(fontFamily),
        shapes = TabalaShapes,
        content = content,
    )
}
