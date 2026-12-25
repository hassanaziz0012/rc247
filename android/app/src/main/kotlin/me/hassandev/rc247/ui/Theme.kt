package me.hassandev.rc247.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import me.hassandev.rc247.R

// Material tonal palettes: cobalt for actions, violet for the rest, and lime (tertiary), which only
// ever means "running".
private val Light = lightColorScheme(
    primary = Color(0xFF2D3EFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E0FF),
    onPrimaryContainer = Color(0xFF0018E4),
    primaryFixed = Color(0xFFE0E0FF),
    primaryFixedDim = Color(0xFFBDC2FF),
    onPrimaryFixed = Color(0xFF000668),
    onPrimaryFixedVariant = Color(0xFF0018E4),
    secondary = Color(0xFF6E4E9D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEDDCFF),
    onSecondaryContainer = Color(0xFF563683),
    secondaryFixed = Color(0xFFEDDCFF),
    secondaryFixedDim = Color(0xFFD7BAFF),
    onSecondaryFixed = Color(0xFF280055),
    onSecondaryFixedVariant = Color(0xFF563683),
    tertiary = Color(0xFF516600),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC7F32D),
    onTertiaryContainer = Color(0xFF3C4D00),
    tertiaryFixed = Color(0xFFC7F32D),
    tertiaryFixedDim = Color(0xFFACD600),
    onTertiaryFixed = Color(0xFF161E00),
    onTertiaryFixedVariant = Color(0xFF3C4D00),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFFBF8FF),
    surface = Color(0xFFFBF8FF),
    surfaceDim = Color(0xFFDAD8E5),
    surfaceBright = Color(0xFFFBF8FF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F2FF),
    surfaceContainer = Color(0xFFEFECF9),
    surfaceContainerHigh = Color(0xFFE9E7F3),
    surfaceContainerHighest = Color(0xFFE3E1EE),
    onBackground = Color(0xFF1A1B24),
    onSurface = Color(0xFF1A1B24),
    inverseSurface = Color(0xFF2F3039),
    inverseOnSurface = Color(0xFFF1EFFC),
    surfaceVariant = Color(0xFFE1E0F6),
    onSurfaceVariant = Color(0xFF454556),
    outline = Color(0xFF757688),
    outlineVariant = Color(0xFFC5C5D9),
    inversePrimary = Color(0xFFBDC2FF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFBDC2FF),
    onPrimary = Color(0xFF000EA4),
    primaryContainer = Color(0xFF0018E4),
    onPrimaryContainer = Color(0xFFE0E0FF),
    primaryFixed = Color(0xFFE0E0FF),
    primaryFixedDim = Color(0xFFBDC2FF),
    onPrimaryFixed = Color(0xFF000668),
    onPrimaryFixedVariant = Color(0xFF0018E4),
    secondary = Color(0xFFD7BAFF),
    onSecondary = Color(0xFF3E1D6B),
    secondaryContainer = Color(0xFF563683),
    onSecondaryContainer = Color(0xFFEDDCFF),
    secondaryFixed = Color(0xFFEDDCFF),
    secondaryFixedDim = Color(0xFFD7BAFF),
    onSecondaryFixed = Color(0xFF280055),
    onSecondaryFixedVariant = Color(0xFF563683),
    tertiary = Color(0xFFACD600),
    onTertiary = Color(0xFF293500),
    tertiaryContainer = Color(0xFF3C4D00),
    onTertiaryContainer = Color(0xFFC7F32D),
    tertiaryFixed = Color(0xFFC7F32D),
    tertiaryFixedDim = Color(0xFFACD600),
    onTertiaryFixed = Color(0xFF161E00),
    onTertiaryFixedVariant = Color(0xFF3C4D00),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF12131B),
    surface = Color(0xFF12131B),
    surfaceDim = Color(0xFF12131B),
    surfaceBright = Color(0xFF383842),
    surfaceContainerLowest = Color(0xFF0D0E16),
    surfaceContainerLow = Color(0xFF1A1B24),
    surfaceContainer = Color(0xFF1E1F28),
    surfaceContainerHigh = Color(0xFF292932),
    surfaceContainerHighest = Color(0xFF34343E),
    onBackground = Color(0xFFE3E1EE),
    onSurface = Color(0xFFE3E1EE),
    inverseSurface = Color(0xFFE3E1EE),
    inverseOnSurface = Color(0xFF2F3039),
    surfaceVariant = Color(0xFF454556),
    onSurfaceVariant = Color(0xFFC5C5D9),
    outline = Color(0xFF8F8FA2),
    outlineVariant = Color(0xFF454556),
    inversePrimary = Color(0xFF2D3EFF),
)

/** Google Sans Flex, with its rounded ends turned on. [width] over 100 is wider than normal. */
@OptIn(ExperimentalTextApi::class)
private fun sans(width: Float) = FontFamily(
    listOf(400, 500, 700).map { weight ->
        Font(
            R.font.google_sans_flex,
            FontWeight(weight),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(weight),
                FontVariation.width(width),
                FontVariation.Setting("ROND", 100f),
            ),
        )
    },
)

private val Plain = sans(100f)

/** For names and headlines. */
private val Brand = sans(118f)

private val Type = Typography(fontFamily = Plain).run {
    fun TextStyle.brand() = copy(fontFamily = Brand, fontWeight = FontWeight.Bold)
    copy(
        // Material's top bars and dialogs use these.
        displaySmall = displaySmall.brand(),
        headlineMedium = headlineMedium.brand(),
        headlineSmall = headlineSmall.brand(),
        titleLarge = titleLarge.brand(),
        displaySmallEmphasized = displaySmallEmphasized.brand(),
        headlineMediumEmphasized = headlineMediumEmphasized.brand(),
        headlineSmallEmphasized = headlineSmallEmphasized.brand(),
        titleLargeEmphasized = titleLargeEmphasized.brand(),
    )
}

@Composable
fun Rc247Theme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        motionScheme = MotionScheme.expressive(),
        typography = Type,
        content = content,
    )
}
