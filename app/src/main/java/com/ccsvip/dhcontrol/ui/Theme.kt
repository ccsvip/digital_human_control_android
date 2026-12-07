package com.ccsvip.dhcontrol.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF071018)
val InkRaised = Color(0xFF101A24)
val Card = Color(0xFF162632)
val CardAlt = Color(0xFF1C3040)
val Line = Color(0xFF2A4254)
val TextMain = Color(0xFFE7F2F8)
val TextMuted = Color(0xFF8EABC0)
val Cyan = Color(0xFF3EE0C5)
val CyanDim = Color(0xFF123E3A)
val Amber = Color(0xFFF0B429)
val Coral = Color(0xFFFF6B7A)
val Blue = Color(0xFF7EB6FF)
val Green = Color(0xFF5DDE9A)

private val Colors = darkColorScheme(
    primary = Cyan,
    onPrimary = Color(0xFF04221E),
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
    onError = Color(0xFF2A060C),
    outline = Line,
)

@Composable
fun DhTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
