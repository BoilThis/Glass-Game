package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val GlassEstateColorScheme = darkColorScheme(
    primary = GlassCyan,
    onPrimary = AbyssSlate,
    primaryContainer = GlassCyanDim,
    onPrimaryContainer = SpecularIce,
    secondary = ChampagneGold,
    onSecondary = AbyssSlate,
    secondaryContainer = BrushedBrass,
    onSecondaryContainer = SpecularIce,
    tertiary = StabilizerMint,
    onTertiary = AbyssSlate,
    background = AbyssSlate,
    onBackground = SpecularIce,
    surface = DeepGlassSurface,
    onSurface = SpecularIce,
    surfaceVariant = FrostedPanelSurface,
    onSurfaceVariant = MutedGlassText,
    outline = SlateOutline,
    error = AlertCrimson,
    onError = AbyssSlate
)

@Composable
fun GlassEstateTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = GlassEstateColorScheme,
        typography = GlassEstateTypography,
        content = content
    )
}
