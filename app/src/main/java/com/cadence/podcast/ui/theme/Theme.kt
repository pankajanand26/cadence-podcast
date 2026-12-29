package com.cadence.podcast.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cadence.podcast.data.model.ThemeMode
import kotlin.math.abs

/**
 * Hardware-inspired editorial color tokens:
 * - Pure Gallery White (#FFFFFF) / Matte Carbon Black (#0A0A0A)
 * - Electric Volt (#B8F200 / #C8FF00) tactile primary key with jet-black ink
 * - Signal Red (#E63228 / #FF3B30) live tape playhead & REC indicator
 * - Zero blue, zero pink, zero purple, zero cliché orange-on-white.
 */
data class CadencePalette(
    val isDark: Boolean,
    val hairline: Color,
    val keySurface: Color,
    val volt: Color,
    val onVolt: Color,
    val signalRed: Color,
    val emerald: Color,
    val warning: Color,
    val deckSurface: Color,
    val deckInk: Color,
    val deckMuted: Color,
    val deckRule: Color
)

val LocalCadencePalette = staticCompositionLocalOf {
    CadencePalette(
        isDark = false,
        hairline = Color(0xFFE2E2DC),
        keySurface = Color(0xFFF2F2EE),
        volt = Color(0xFFB8F200),
        onVolt = Color(0xFF0D0D0D),
        signalRed = Color(0xFFE63228),
        emerald = Color(0xFF00A859),
        warning = Color(0xFFD99A00),
        deckSurface = Color(0xFF101010),
        deckInk = Color(0xFFF7F7F2),
        deckMuted = Color(0xFF8C8C84),
        deckRule = Color(0xFF282825)
    )
}

/**
 * High-contrast Swiss/Bauhaus poster ink specifications for generative podcast cover art.
 * Each show renders a distinct geometric vinyl/poster composition (no boring 2-letter boxes).
 */
data class PosterSpec(
    val bg: Color,
    val fg: Color,
    val accent: Color,
    val patternIndex: Int
)

private val BauhausPosterPalettes: List<Triple<Color, Color, Color>> = listOf(
    Triple(Color(0xFFFFD400), Color(0xFF111111), Color(0xFFE63228)), // Taxi Yellow / Black / Signal Red
    Triple(Color(0xFF141414), Color(0xFFB8F200), Color(0xFFF5F5F0)), // Carbon / Electric Volt / Chalk
    Triple(Color(0xFFE63228), Color(0xFFF7F5EF), Color(0xFF111111)), // Signal Red / Ivory / Black
    Triple(Color(0xFF00A859), Color(0xFF0D0D0D), Color(0xFFFFD400)), // Kelly Emerald / Black / Yellow
    Triple(Color(0xFFEBE5D5), Color(0xFF141414), Color(0xFFE63228)), // Warm Chalk / Ink / Signal Red
    Triple(Color(0xFFB8F200), Color(0xFF0D0D0D), Color(0xFFFFFFFF))  // Electric Volt / Black / White
)

fun posterSpecFor(seed: String): PosterSpec {
    val hash = abs(seed.hashCode())
    val (bg, fg, accent) = BauhausPosterPalettes[hash % BauhausPosterPalettes.size]
    return PosterSpec(bg = bg, fg = fg, accent = accent, patternIndex = (hash / 7) % 6)
}

private val GalleryLightScheme = lightColorScheme(
    primary = Color(0xFF0D0D0D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB8F200),
    onPrimaryContainer = Color(0xFF0D0D0D),
    secondary = Color(0xFFE63228),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF00A859),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF0D0D0D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0D0D0D),
    surfaceVariant = Color(0xFFF2F2EE),
    onSurfaceVariant = Color(0xFF63635E),
    outline = Color(0xFFCCCCCC),
    outlineVariant = Color(0xFFE2E2DC)
)

private val CarbonDarkScheme = darkColorScheme(
    primary = Color(0xFFC8FF00),
    onPrimary = Color(0xFF0A0A0A),
    primaryContainer = Color(0xFF222900),
    onPrimaryContainer = Color(0xFFC8FF00),
    secondary = Color(0xFFFF3B30),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF00C972),
    background = Color(0xFF0A0A0A),
    onBackground = Color(0xFFF5F5F0),
    surface = Color(0xFF141414),
    onSurface = Color(0xFFF5F5F0),
    surfaceVariant = Color(0xFF1E1E1C),
    onSurfaceVariant = Color(0xFF8F8F88),
    outline = Color(0xFF333330),
    outlineVariant = Color(0xFF242422)
)

val MonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Medium,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.4.sp,
    fontFeatureSettings = "tnum"
)

private val CadenceTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 36.sp,
        letterSpacing = (-1.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.8).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.5).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.3).sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun CadenceTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }

    val (colors, extra) = if (isDark) {
        CarbonDarkScheme to CadencePalette(
            isDark = true,
            hairline = Color(0xFF242422),
            keySurface = Color(0xFF1E1E1C),
            volt = Color(0xFFC8FF00),
            onVolt = Color(0xFF0A0A0A),
            signalRed = Color(0xFFFF3B30),
            emerald = Color(0xFF00C972),
            warning = Color(0xFFFFD400),
            deckSurface = Color(0xFF171715),
            deckInk = Color(0xFFF5F5F0),
            deckMuted = Color(0xFF8F8F88),
            deckRule = Color(0xFF2B2B28)
        )
    } else {
        GalleryLightScheme to CadencePalette(
            isDark = false,
            hairline = Color(0xFFE2E2DC),
            keySurface = Color(0xFFF2F2EE),
            volt = Color(0xFFB8F200),
            onVolt = Color(0xFF0D0D0D),
            signalRed = Color(0xFFE63228),
            emerald = Color(0xFF00A859),
            warning = Color(0xFFD99A00),
            deckSurface = Color(0xFF111111),
            deckInk = Color(0xFFF7F7F2),
            deckMuted = Color(0xFF94948C),
            deckRule = Color(0xFF2A2A27)
        )
    }

    CompositionLocalProvider(LocalCadencePalette provides extra) {
        MaterialTheme(
            colorScheme = colors,
            typography = CadenceTypography,
            content = content
        )
    }
}
