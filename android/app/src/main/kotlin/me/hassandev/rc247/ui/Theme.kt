package me.hassandev.rc247.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF14694A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBDC),
    onPrimaryContainer = Color(0xFF07301F),
    secondaryContainer = Color(0xFFCDEBDC),
    onSecondaryContainer = Color(0xFF07301F),
    background = Color(0xFFF6F7F5),
    onBackground = Color(0xFF171C19),
    surface = Color(0xFFF6F7F5),
    onSurface = Color(0xFF171C19),
    onSurfaceVariant = Color(0xFF56605A),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE6EAE7),
    outline = Color(0xFF7C8780),
    outlineVariant = Color(0xFFDDE2DE),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FE3B8),
    onPrimary = Color(0xFF053824),
    primaryContainer = Color(0xFF14523A),
    onPrimaryContainer = Color(0xFFCDEBDC),
    secondaryContainer = Color(0xFF14523A),
    onSecondaryContainer = Color(0xFFCDEBDC),
    background = Color(0xFF101412),
    onBackground = Color(0xFFE3E8E4),
    surface = Color(0xFF101412),
    onSurface = Color(0xFFE3E8E4),
    onSurfaceVariant = Color(0xFFA0ABA4),
    surfaceContainerLow = Color(0xFF1A201D),
    surfaceContainer = Color(0xFF1A201D),
    surfaceContainerHigh = Color(0xFF222925),
    surfaceContainerHighest = Color(0xFF2B332E),
    outline = Color(0xFF7C8780),
    outlineVariant = Color(0xFF2E3631),
)

@Composable
fun Rc247Theme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
