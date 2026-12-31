package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

val InterFont: FontFamily = FontFamily.SansSerif
val JetBrainsMonoFont: FontFamily = FontFamily.Monospace

data class S5Palette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val barSurface: Color,
    val rowSurface: Color,
    val cardSurface: Color,
    val cardElevated: Color,
    val cardPressed: Color,
    val cardRecessed: Color,
    val divider: Color,
    val borderSubtle: Color,
    val glassHighlight: Color,
    val canvasBackdrop: Color,
    val canvasCheckerDark: Color,
    val canvasCheckerLight: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val onPrimaryAction: Color,
    val accentBlue: Color,
    val accentBlueBright: Color,
    val accentBlueDeep: Color,
    val accentBlueSurface: Color,
    val accentBlueGlow: Color,
    val successGreen: Color,
    val successGreenSurface: Color,
    val dangerRed: Color,
    val dangerRedSurface: Color
) {
    val backgroundBrush: Brush
        get() = Brush.verticalGradient(colors = listOf(bgTop, bgBottom))
    val cardGlassBrush: Brush
        get() = Brush.verticalGradient(colors = listOf(cardSurface, cardSurface))
    val recessedBrush: Brush
        get() = Brush.verticalGradient(colors = listOf(cardRecessed, cardRecessed))
    val accentBrush: Brush
        get() = Brush.verticalGradient(colors = listOf(accentBlue, accentBlue))
}

val LightS5Palette = S5Palette(
    isDark = false,
    bgTop = Color(0xFFF6F8FA),
    bgBottom = Color(0xFFF6F8FA),
    barSurface = Color(0xFFFFFFFF),
    rowSurface = Color(0xFFE8ECF2),
    cardSurface = Color(0xFFFFFFFF),
    cardElevated = Color(0xFFEBEEF3),
    cardPressed = Color(0xFFDCE2EC),
    cardRecessed = Color(0xFFE8ECF2),
    divider = Color(0xFFE2E7EF),
    borderSubtle = Color(0xFFD5DCE6),
    glassHighlight = Color(0x14181D27),
    canvasBackdrop = Color(0xFFECEFF4),
    canvasCheckerDark = Color(0xFFE2E7EE),
    canvasCheckerLight = Color(0xFFF8FAFC),
    textPrimary = Color(0xFF181D27),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    onPrimaryAction = Color(0xFFFFFFFF),
    accentBlue = Color(0xFF2563EB),
    accentBlueBright = Color(0xFF2563EB),
    accentBlueDeep = Color(0xFF1D4ED8),
    accentBlueSurface = Color(0xFFE8F0FE),
    accentBlueGlow = Color(0x222563EB),
    successGreen = Color(0xFF16A34A),
    successGreenSurface = Color(0xFFE6F6EC),
    dangerRed = Color(0xFFDC2626),
    dangerRedSurface = Color(0xFFFDEAEA)
)

val DarkS5Palette = S5Palette(
    isDark = true,
    bgTop = Color(0xFF000000),
    bgBottom = Color(0xFF000000),
    barSurface = Color(0xFF000000),
    rowSurface = Color(0xFF1A1A1D),
    cardSurface = Color(0xFF141416),
    cardElevated = Color(0xFF232327),
    cardPressed = Color(0xFF2E2E33),
    cardRecessed = Color(0xFF1A1A1D),
    divider = Color(0xFF1C1C1F),
    borderSubtle = Color(0xFF2A2A2F),
    glassHighlight = Color(0x1FFFFFFF),
    canvasBackdrop = Color(0xFF000000),
    canvasCheckerDark = Color(0xFF0E0E10),
    canvasCheckerLight = Color(0xFF18181B),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA1A1AA),
    textMuted = Color(0xFF71717A),
    onPrimaryAction = Color(0xFFFFFFFF),
    accentBlue = Color(0xFF3B82F6),
    accentBlueBright = Color(0xFF3B82F6),
    accentBlueDeep = Color(0xFF2563EB),
    accentBlueSurface = Color(0x2E3B82F6),
    accentBlueGlow = Color(0x333B82F6),
    successGreen = Color(0xFF4ADE80),
    successGreenSurface = Color(0xFF12281C),
    dangerRed = Color(0xFFF87171),
    dangerRedSurface = Color(0xFF2E1416)
)

val LocalS5Palette = staticCompositionLocalOf { DarkS5Palette }

@Composable
fun ProvideSaon5Palette(
    darkTheme: Boolean = StudioStyleTheme.colors.isDark,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkS5Palette else LightS5Palette
    CompositionLocalProvider(LocalS5Palette provides palette, content = content)
}
