package com.nova.asistente.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val VexiaColorScheme = darkColorScheme(
    primary = ReactorGold,
    onPrimary = GoldInk,
    primaryContainer = ReactorGoldDeep,
    onPrimaryContainer = ReactorGoldBright,
    secondary = ArcCyan,
    onSecondary = VoidBlack,
    secondaryContainer = PanelDark,
    onSecondaryContainer = ArcIce,
    tertiary = SignalMint,
    onTertiary = VoidBlack,
    background = VoidBlack,
    onBackground = TextPrimary,
    surface = VoidDeep,
    onSurface = TextPrimary,
    surfaceVariant = PanelDark,
    onSurfaceVariant = TextMuted,
    outline = HairlineCool,
    outlineVariant = HairlineGold,
    error = SignalRose,
    onError = VoidBlack
)

@Composable
fun VexiaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VexiaColorScheme,
        typography = VexiaTypography,
        content = content
    )
}
