package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SunaHorrorColorScheme = darkColorScheme(
    primary = HorrorCrimson,
    onPrimary = HorrorBoneText,
    primaryContainer = HorrorCrimsonDark,
    onPrimaryContainer = HorrorBoneText,
    secondary = HorrorAmber,
    onSecondary = HorrorAbyss,
    secondaryContainer = HorrorIronRaised,
    onSecondaryContainer = HorrorAmberGlow,
    tertiary = HorrorSicklyOlive,
    onTertiary = HorrorAbyss,
    background = HorrorAbyss,
    onBackground = HorrorBoneText,
    surface = HorrorIronDark,
    onSurface = HorrorBoneText,
    surfaceVariant = HorrorIronPanel,
    onSurfaceVariant = HorrorMutedAsh,
    outline = HorrorRustBorder,
    outlineVariant = HorrorSteelBorder,
    error = HorrorCrimsonBright,
    onError = HorrorAbyss
)

// Crisp, angular 32-bit retro shapes — minimal corner radius
private val SunaRetroShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(3.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(6.dp)
)

@Composable
fun SunaDetectiveTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SunaHorrorColorScheme,
        typography = SunaTypography,
        shapes = SunaRetroShapes,
        content = content
    )
}
