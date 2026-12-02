package com.rovyn.owner.ui.theme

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
data class RovynPalette(
    val canvas: Color,
    val recess: Color,
    val card: Color,
    val cardHigh: Color,
    val forest: Color,
    val onForest: Color,
    val accent: Color,
    val onAccent: Color,
    val copper: Color,
    val olive: Color,
    val divider: Color,
    val text: Color,
    val textDim: Color,
    val critical: Color,
    val water: Color,
    val park: Color,
    val road: Color,
    val isDark: Boolean
)

val LightRovynPalette = RovynPalette(
    canvas = Color(0xFFF3F0E8),
    recess = Color(0xFFEAE7DE),
    card = Color(0xFFFAF9F5),
    cardHigh = Color(0xFFFFFFFF),
    forest = Color(0xFF34483B),
    onForest = Color(0xFFFAF9F5),
    accent = Color(0xFF52664F),
    onAccent = Color(0xFFFAF9F5),
    copper = Color(0xFF8A6438),
    olive = Color(0xFF6C7861),
    divider = Color(0xFFD8D5CA),
    text = Color(0xFF252A24),
    textDim = Color(0xFF5B6158),
    critical = Color(0xFFA34A3D),
    water = Color(0xFFDCE5DC),
    park = Color(0xFFE2EAD6),
    road = Color(0xFFFBFAF6),
    isDark = false
)

val DarkRovynPalette = RovynPalette(
    canvas = Color(0xFF171913),
    recess = Color(0xFF23261F),
    card = Color(0xFF20231C),
    cardHigh = Color(0xFF2B2F26),
    forest = Color(0xFF3A5540),
    onForest = Color(0xFFF1F2E5),
    accent = Color(0xFFA9C0A3),
    onAccent = Color(0xFF171913),
    copper = Color(0xFFD3A777),
    olive = Color(0xFFA7B199),
    divider = Color(0xFF3A3E34),
    text = Color(0xFFF1F2E5),
    textDim = Color(0xFFB4B8AB),
    critical = Color(0xFFE59C8E),
    water = Color(0xFF22302C),
    park = Color(0xFF293123),
    road = Color(0xFF3B3E35),
    isDark = true
)

val LocalRovynPalette = staticCompositionLocalOf { LightRovynPalette }

object RovynType {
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
        fontSize = 26.sp,
        lineHeight = 32.sp,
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
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    )
    val label = TextStyle(
        fontFamily = sans,
        fontSize = 13.sp,
        lineHeight = 18.sp,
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
        fontSize = 27.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.5).sp
    )
    val monoSmall = TextStyle(
        fontFamily = monoFamily,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    )
}

private val RovynMaterialTypography = Typography(
    displayLarge = RovynType.display,
    headlineLarge = RovynType.headline,
    headlineMedium = RovynType.headline,
    titleLarge = RovynType.title,
    titleMedium = RovynType.title,
    bodyLarge = RovynType.body,
    bodyMedium = RovynType.body,
    bodySmall = RovynType.bodySmall,
    labelLarge = RovynType.bodySmall,
    labelMedium = RovynType.label,
    labelSmall = RovynType.label
)

@Composable
fun RovynOwnerTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val palette = if (darkTheme) DarkRovynPalette else LightRovynPalette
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
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.forest,
            onPrimaryContainer = palette.onForest,
            secondary = palette.copper,
            onSecondary = palette.canvas,
            background = palette.canvas,
            onBackground = palette.text,
            surface = palette.card,
            onSurface = palette.text,
            surfaceVariant = palette.recess,
            onSurfaceVariant = palette.textDim,
            outline = palette.divider,
            error = palette.critical,
            onError = palette.canvas
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.forest,
            onPrimaryContainer = palette.onForest,
            secondary = palette.copper,
            onSecondary = palette.canvas,
            background = palette.canvas,
            onBackground = palette.text,
            surface = palette.card,
            onSurface = palette.text,
            surfaceVariant = palette.recess,
            onSurfaceVariant = palette.textDim,
            outline = palette.divider,
            error = palette.critical,
            onError = palette.canvas
        )
    }

    CompositionLocalProvider(LocalRovynPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = RovynMaterialTypography,
            content = content
        )
    }
}

val rovynPalette: RovynPalette
    @Composable get() = LocalRovynPalette.current
