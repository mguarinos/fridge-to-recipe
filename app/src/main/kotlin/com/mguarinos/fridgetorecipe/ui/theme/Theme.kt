package com.mguarinos.fridgetorecipe.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// The app has its own colours: wallpaper-derived ones can come out almost monochrome.
private val Light = lightColorScheme(
    primary = Color(0xFF1B7F4B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBDF2CF),
    onPrimaryContainer = Color(0xFF00391C),
    secondary = Color(0xFF4A6B57),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7EEDD),
    onSecondaryContainer = Color(0xFF0E2A1A),
    tertiary = Color(0xFFB4530A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFE0C7),
    onTertiaryContainer = Color(0xFF4A1E00),
    background = Color(0xFFF6FAF5),
    onBackground = Color(0xFF17201A),
    surface = Color(0xFFF6FAF5),
    onSurface = Color(0xFF17201A),
    surfaceVariant = Color(0xFFE1EAE2),
    onSurfaceVariant = Color(0xFF414C44),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF5EE),
    surfaceContainerHigh = Color(0xFFE8F0E9),
    surfaceContainerHighest = Color(0xFFFFFFFF),
    outline = Color(0xFF6F7B72),
    outlineVariant = Color(0xFFC6D1C8)
)

private val Dark = darkColorScheme(
    primary = Color(0xFF6FDB9B),
    onPrimary = Color(0xFF00391C),
    primaryContainer = Color(0xFF0F5C36),
    onPrimaryContainer = Color(0xFFBDF2CF),
    secondary = Color(0xFFB3D0BC),
    onSecondary = Color(0xFF1F3629),
    secondaryContainer = Color(0xFF2C4A38),
    onSecondaryContainer = Color(0xFFD7EEDD),
    tertiary = Color(0xFFFFB77C),
    onTertiary = Color(0xFF4A1E00),
    tertiaryContainer = Color(0xFF6E3200),
    onTertiaryContainer = Color(0xFFFFE0C7),
    background = Color(0xFF0E1611),
    onBackground = Color(0xFFE0E9E1),
    surface = Color(0xFF0E1611),
    onSurface = Color(0xFFE0E9E1),
    surfaceVariant = Color(0xFF2A362E),
    onSurfaceVariant = Color(0xFFBECABF),
    surfaceContainerLowest = Color(0xFF09100C),
    surfaceContainerLow = Color(0xFF17211B),
    surfaceContainer = Color(0xFF1B261F),
    surfaceContainerHigh = Color(0xFF202C24),
    surfaceContainerHighest = Color(0xFF1B261F),
    outline = Color(0xFF899489),
    outlineVariant = Color(0xFF354138)
)

private val Rounded = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val Type = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold)
    )
}

@Composable
fun FridgeTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) Dark else Light,
        shapes = Rounded,
        typography = Type,
        content = content
    )
}
