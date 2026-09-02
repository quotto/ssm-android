package com.simplesubscriptionmanager

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val AppLightColorScheme = lightColorScheme(
    primary = Color(0xFF006D77),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA4F1F3),
    onPrimaryContainer = Color(0xFF001F23),
    secondary = Color(0xFF4A6365),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE7E9),
    onSecondaryContainer = Color(0xFF051F21),
    tertiary = Color(0xFF3D6370),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC0E9F8),
    onTertiaryContainer = Color(0xFF001F29),
    background = Color(0xFFFAFDFC),
    onBackground = Color(0xFF191C1C),
    surface = Color(0xFFFAFDFC),
    onSurface = Color(0xFF191C1C),
    surfaceVariant = Color(0xFFDBE4E4),
    onSurfaceVariant = Color(0xFF404949),
    outline = Color(0xFF707979),
    outlineVariant = Color(0xFFC0C9C9),
    inverseSurface = Color(0xFF2D3131),
    inverseOnSurface = Color(0xFFEFF1F0),
    inversePrimary = Color(0xFF83DDE0),
    scrim = Color(0xFF000000),
    surfaceTint = Color(0xFF006D77),
    surfaceDim = Color(0xFFD9DBDA),
    surfaceBright = Color(0xFFFAFDFC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F5F4),
    surfaceContainer = Color(0xFFEDEFEF),
    surfaceContainerHigh = Color(0xFFE7E9E8),
    surfaceContainerHighest = Color(0xFFE1E3E2),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

internal val AppDarkColorScheme = darkColorScheme(
    primary = Color(0xFF83DDE0),
    onPrimary = Color(0xFF00373B),
    primaryContainer = Color(0xFF1D5559),
    onPrimaryContainer = Color(0xFFA4F1F3),
    secondary = Color(0xFFB1CBCE),
    onSecondary = Color(0xFF1C3436),
    secondaryContainer = Color(0xFF324B4D),
    onSecondaryContainer = Color(0xFFCCE7E9),
    tertiary = Color(0xFFA4CDDC),
    onTertiary = Color(0xFF073541),
    tertiaryContainer = Color(0xFF244B57),
    onTertiaryContainer = Color(0xFFC0E9F8),
    background = Color(0xFF191C1C),
    onBackground = Color(0xFFE0E3E2),
    surface = Color(0xFF101414),
    onSurface = Color(0xFFE0E3E2),
    surfaceVariant = Color(0xFF404949),
    onSurfaceVariant = Color(0xFFC0C9C9),
    outline = Color(0xFF8A9393),
    outlineVariant = Color(0xFF404949),
    inverseSurface = Color(0xFFE0E3E2),
    inverseOnSurface = Color(0xFF2D3131),
    inversePrimary = Color(0xFF006D77),
    scrim = Color(0xFF000000),
    surfaceTint = Color(0xFF83DDE0),
    surfaceDim = Color(0xFF101414),
    surfaceBright = Color(0xFF363A3A),
    surfaceContainerLowest = Color(0xFF0B0F0F),
    surfaceContainerLow = Color(0xFF191C1C),
    surfaceContainer = Color(0xFF1D2020),
    surfaceContainerHigh = Color(0xFF272A2A),
    surfaceContainerHighest = Color(0xFF323535),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val AppTypography = Typography()

private val AppShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

@Composable
fun SubscriptionManagerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) AppDarkColorScheme else AppLightColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
