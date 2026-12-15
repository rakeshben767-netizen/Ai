package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val RexDarkColorScheme = darkColorScheme(
    primary = RexElectricBlue,
    onPrimary = Color(0xFF001822),
    primaryContainer = RexElectricBlueContainer,
    onPrimaryContainer = Color(0xFFB3F2FF),
    secondary = RexNeonPurple,
    onSecondary = Color(0xFF1E0038),
    secondaryContainer = RexPurpleContainer,
    onSecondaryContainer = Color(0xFFE9CCFF),
    tertiary = RexCyanMint,
    onTertiary = Color(0xFF002116),
    tertiaryContainer = Color(0xFF064E3B),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = RexVoidNavy,
    onBackground = RexTextPrimaryDark,
    surface = RexDeepNavy,
    onSurface = RexTextPrimaryDark,
    surfaceVariant = RexSurfaceCard,
    onSurfaceVariant = RexTextSecondaryDark,
    surfaceContainerLowest = RexVoidNavy,
    surfaceContainerLow = RexDeepNavy,
    surfaceContainer = RexSurfaceCard,
    surfaceContainerHigh = RexSurfaceElevated,
    surfaceContainerHighest = RexSurfaceHighest,
    outline = RexOutlineDark,
    outlineVariant = Color(0xFF1E293B),
    error = RexErrorCoral,
    onError = Color.White,
    errorContainer = Color(0xFF450A0A),
    onErrorContainer = Color(0xFFFECACA)
)

private val RexLightColorScheme = lightColorScheme(
    primary = RexLightBluePrimary,
    onPrimary = Color.White,
    primaryContainer = RexLightBlueContainer,
    onPrimaryContainer = Color(0xFF002B5C),
    secondary = RexLightPurpleSecondary,
    onSecondary = Color.White,
    secondaryContainer = RexLightPurpleContainer,
    onSecondaryContainer = Color(0xFF3C096C),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = RexLightBg,
    onBackground = RexTextPrimaryLight,
    surface = RexLightSurface,
    onSurface = RexTextPrimaryLight,
    surfaceVariant = RexLightSurfaceVariant,
    onSurfaceVariant = RexTextSecondaryLight,
    surfaceContainerLow = RexLightBg,
    surfaceContainer = RexLightSurface,
    surfaceContainerHigh = RexLightSurfaceVariant,
    outline = RexLightOutline,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White
)

val RexShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RexAiTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) RexDarkColorScheme else RexLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = RexTypography,
        shapes = RexShapes,
        content = content
    )
}
