package com.ccsvip.dhcontrol.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0B1117)
val InkRaised = Color(0xFF121A23)
val Card = Color(0xFF18222E)
val CardAlt = Color(0xFF202D3C)
val Line = Color(0xFF2B3B4D)
val TextMain = Color(0xFFEEF4F8)
val TextMuted = Color(0xFF91A4B8)
val Cyan = Color(0xFF2DD4BF)
val CyanDim = Color(0xFF133432)
val OnCyan = Color(0xFF052E2A)
val Amber = Color(0xFFFBBF24)
val Coral = Color(0xFFF87171)
val OnCoral = Color(0xFF2B0909)
val Blue = Color(0xFF60A5FA)
val Green = Color(0xFF34D399)

private val Colors = darkColorScheme(
    primary = Cyan,
    onPrimary = OnCyan,
    secondary = Amber,
    onSecondary = Color(0xFF2A1C00),
    tertiary = Blue,
    background = Ink,
    onBackground = TextMain,
    surface = InkRaised,
    onSurface = TextMain,
    surfaceVariant = Card,
    onSurfaceVariant = TextMuted,
    error = Coral,
    onError = OnCoral,
    outline = Line,
)

@Composable
fun DhTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
