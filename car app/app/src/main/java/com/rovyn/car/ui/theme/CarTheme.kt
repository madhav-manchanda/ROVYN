package com.rovyn.car.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

@Immutable
data class CarPalette(
    val canvas: Color,
    val surface: Color,
    val elevated: Color,
    val recess: Color,
    val sand: Color,
    val olive: Color,
    val warning: Color,
    val critical: Color,
    val text: Color,
    val textDim: Color,
    val divider: Color,
    val onSand: Color,
    val water: Color,
    val park: Color,
    val road: Color,
    val isDark: Boolean
)

val DarkCarPalette = CarPalette(
    canvas = Color(0xFF0F1110),
    surface = Color(0xFF171913),
    elevated = Color(0xFF20231C),
    recess = Color(0xFF262A22),
    sand = Color(0xFFB8A68C),
    olive = Color(0xFF969D85),
    warning = Color(0xFFC1A174),
    critical = Color(0xFFBE7C70),
    text = Color(0xFFF1F2E5),
    textDim = Color(0xFFB4B8AB),
    divider = Color(0xFF3A3E34),
    onSand = Color(0xFF171913),
    water = Color(0xFF182A2E),
    park = Color(0xFF243020),
    road = Color(0xFF2B2E27),
    isDark = true
)

val LightCarPalette = CarPalette(
    canvas = Color(0xFFF0EEE7),
    surface = Color(0xFFFAF9F5),
    elevated = Color(0xFFFFFFFF),
    recess = Color(0xFFE8E5DC),
    sand = Color(0xFF8A6F50),
    olive = Color(0xFF5C6B54),
    warning = Color(0xFF9A6B32),
    critical = Color(0xFFA34A3D),
    text = Color(0xFF252A24),
    textDim = Color(0xFF5B6158),
    divider = Color(0xFFD8D5CA),
    onSand = Color(0xFFFAF9F5),
    water = Color(0xFFDCE5DC),
    park = Color(0xFFE2EAD6),
    road = Color(0xFFFBFAF6),
    isDark = false
)

val LocalCarPalette = staticCompositionLocalOf { DarkCarPalette }

object CarType {
    private val sans = FontFamily.SansSerif
    private val monoFamily = FontFamily.Monospace

    val display = TextStyle(
        fontFamily = sans,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.5).sp
    )
    val headline = TextStyle(
        fontFamily = sans,
        fontSize = 27.sp,
        lineHeight = 33.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp
    )
    val title = TextStyle(
        fontFamily = sans,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Medium
    )
    val body = TextStyle(
        fontFamily = sans,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    )
    val bodySmall = TextStyle(
        fontFamily = sans,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    )
    val label = TextStyle(
        fontFamily = sans,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.sp
    )
    val mono = TextStyle(
        fontFamily = monoFamily,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.2).sp
    )
    val monoLarge = TextStyle(
        fontFamily = monoFamily,
        fontSize = 29.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.5).sp
    )
    val monoSmall = TextStyle(
        fontFamily = monoFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    )
}

private val CarMaterialTypography = Typography(
    displayLarge = CarType.display,
    headlineLarge = CarType.headline,
    headlineMedium = CarType.headline,
    titleLarge = CarType.title,
    titleMedium = CarType.title,
    bodyLarge = CarType.body,
    bodyMedium = CarType.body,
    bodySmall = CarType.bodySmall,
    labelLarge = CarType.bodySmall,
    labelMedium = CarType.label,
    labelSmall = CarType.label
)

@Composable
fun CarAppTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val palette = if (darkTheme) DarkCarPalette else LightCarPalette
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.sand,
            onPrimary = palette.onSand,
            secondary = palette.olive,
            onSecondary = palette.canvas,
            background = palette.canvas,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.recess,
            onSurfaceVariant = palette.textDim,
            outline = palette.divider,
            error = palette.critical,
            onError = palette.canvas
        )
    } else {
        lightColorScheme(
            primary = palette.sand,
            onPrimary = palette.onSand,
            secondary = palette.olive,
            onSecondary = palette.canvas,
            background = palette.canvas,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.recess,
            onSurfaceVariant = palette.textDim,
            outline = palette.divider,
            error = palette.critical,
            onError = palette.canvas
        )
    }

    CompositionLocalProvider(LocalCarPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CarMaterialTypography,
            content = content
        )
    }
}

val carPalette: CarPalette
    @Composable get() = LocalCarPalette.current
