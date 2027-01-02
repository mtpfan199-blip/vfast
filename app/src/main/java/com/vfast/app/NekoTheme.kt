package com.vfast.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class NekoColors(
    val page: Color,
    val card: Color,
    val chosen: Color,
    val ink: Color,
    val text: Color,
    val soft: Color,
    val accent: Color,
    val good: Color,
    val bad: Color,
    val field: Color,
    val gold: Color,
    val pink: Color,
    val mint: Color,
    val sky: Color,
    val on: Color = Color(0xFF3B2310),
    val shine: Color = Color(0x90FFFFFF),
) {
    // The usage card keeps its light colours in both themes, as Neko does.
    val usageText: Color get() = Color(0xFF52405E)
    val usageLabel: Color get() = Color(0xFF7A4300)
    val usageValue: Color get() = Color(0xFF2A1830)
    val usageAlarm: Color get() = Color(0xFFB3152F)
    val usageSite: Color get() = Color(0xFF0B4F94)
    val usageBorder: Color get() = Color(0xFFFFC21A)
    val usageBg: Color get() = Color(0xCCFFFFFF)
    val ratesBg: Color get() = Color(0xFF2A1830)
    val ratesText: Color get() = Color(0xFFFFF7E3)
    val ratesSoft: Color get() = Color(0xFFD8C8E2)
    val ratesLine: Color get() = Color(0x2EFFFFFF)
}

val LightNeko = NekoColors(
    page = Color(0xFFD9ECFF),
    card = Color(0xFFFFF7E3),
    chosen = Color(0xFFFFE9A8),
    ink = Color(0xFF3B2A4A),
    text = Color(0xFF3B2A4A),
    soft = Color(0xFF6B5272),
    accent = Color(0xFF8A3A66),
    good = Color(0xFF14704A),
    bad = Color(0xFFA51931),
    field = Color(0xFFFFFDF6),
    gold = Color(0xFFFFD34D),
    pink = Color(0xFFFF9CC2),
    mint = Color(0xFF6FF0B4),
    sky = Color(0xFF8FD3FF),
    on = Color(0xFF3B2310),
)

val DarkNeko = NekoColors(
    page = Color(0xFF1A1F4B),
    card = Color(0xFF2A2F6B),
    chosen = Color(0xFF4A4390),
    ink = Color(0xFF0D1030),
    text = Color(0xFFFFF7E3),
    soft = Color(0xFFBFC3EE),
    accent = Color(0xFFFFD34D),
    good = Color(0xFF6FF0B4),
    bad = Color(0xFFFF8A9B),
    field = Color(0xFF1A1F4B),
    gold = Color(0xFFFFD34D),
    pink = Color(0xFFFF9CC2),
    mint = Color(0xFF6FF0B4),
    sky = Color(0xFF8FD3FF),
    on = Color(0xFF3B2310),
    shine = Color(0x40FFFFFF),
)

val LocalNekoColors = staticCompositionLocalOf { LightNeko }

val NekoFont: FontFamily = FontFamily(
    Font(R.font.vt323, FontWeight.Normal),
)

val NekoStyle = TextStyle(fontFamily = NekoFont, fontSize = 20.sp, lineHeight = 23.sp)

@Composable
fun NekoTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) DarkNeko else LightNeko
    val scheme = if (dark) darkColorScheme(primary = colors.accent, background = colors.page, surface = colors.card)
    else lightColorScheme(primary = colors.accent, background = colors.page, surface = colors.card)
    val typography = Typography(
        bodyLarge = NekoStyle,
        bodyMedium = NekoStyle,
        bodySmall = NekoStyle.copy(fontSize = 17.sp, lineHeight = 20.sp),
        titleLarge = NekoStyle.copy(fontSize = 26.sp, lineHeight = 30.sp),
        labelLarge = NekoStyle,
    )
    CompositionLocalProvider(LocalNekoColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
