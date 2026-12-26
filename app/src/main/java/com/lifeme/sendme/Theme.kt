package com.lifeme.sendme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val BrandPrimary = Color(0xFF5B4BFF)
val BrandAccent = Color(0xFF00C2A8)
val BrandOrange = Color(0xFFFF7A45)
val BrandPink = Color(0xFFFF4D8D)

val SendBrush = Brush.linearGradient(listOf(Color(0xFF5B4BFF), Color(0xFF8E6BFF)))
val RecvBrush = Brush.linearGradient(listOf(Color(0xFF00A88F), Color(0xFF00D6C0)))
val HomeBrush = Brush.verticalGradient(listOf(Color(0xFFF3F2FF), Color(0xFFFFFFFF)))

private val LightColors = lightColorScheme(
    primary = BrandPrimary,
    onPrimary = Color.White,
    secondary = BrandAccent,
    onSecondary = Color.White,
    tertiary = BrandOrange,
    background = Color(0xFFF6F7FF),
    onBackground = Color(0xFF14142B),
    surface = Color.White,
    onSurface = Color(0xFF14142B),
    surfaceVariant = Color(0xFFEDEDF7),
    onSurfaceVariant = Color(0xFF5A5A72),
    outline = Color(0xFFD6D6E7)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9C8DFF),
    onPrimary = Color(0xFF14142B),
    secondary = BrandAccent,
    onSecondary = Color(0xFF14142B),
    tertiary = BrandOrange,
    background = Color(0xFF0E0E1A),
    onBackground = Color(0xFFF2F2FA),
    surface = Color(0xFF181828),
    onSurface = Color(0xFFF2F2FA),
    surfaceVariant = Color(0xFF252538),
    onSurfaceVariant = Color(0xFFB9B9CC),
    outline = Color(0xFF3A3A52)
)

@Composable
fun ShareMeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}
