package io.github.nikarmo.autotpms.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nikarmo.autotpms.Formatter
import io.github.nikarmo.autotpms.core.Accent
import io.github.nikarmo.autotpms.core.Config
import io.github.nikarmo.autotpms.core.ThemeMode
import io.github.nikarmo.autotpms.draw.ArtColors
import kotlin.math.max

val LocalArt = staticCompositionLocalOf { ArtColors.Dark }
val LocalFormatter = staticCompositionLocalOf<Formatter> { error("No formatter") }

fun accentColor(accent: Accent, dark: Boolean): Color = when (accent) {
    Accent.SKY, Accent.DYNAMIC -> if (dark) Color(0xFF8AB4F8) else Color(0xFF1A66D0)
    Accent.SAGE -> if (dark) Color(0xFF7ADBA7) else Color(0xFF146C43)
    Accent.AMBER -> if (dark) Color(0xFFF6B76B) else Color(0xFF9A4F0A)
    Accent.VIOLET -> if (dark) Color(0xFFC5B4FF) else Color(0xFF6A4CCB)
}

/** Card fill in dark mode, after the One UI media widget: navy light from the top centre sinking into black. */
private object NightCard : ShaderBrush() {
    override fun createShader(size: Size): Shader = RadialGradientShader(
        center = Offset(size.width / 2, 0f),
        radius = max(size.width * 0.62f, size.height).coerceAtLeast(1f),
        colors = listOf(Color(0xFF101A2C), Color(0xFF0A111D), Color(0xFF05070C)),
        colorStops = listOf(0f, 0.5f, 1f),
    )
}

/** The same light over a whole page. */
private object NightPage : ShaderBrush() {
    override fun createShader(size: Size): Shader = RadialGradientShader(
        center = Offset(size.width / 2, 0f),
        radius = (size.height * 0.62f).coerceAtLeast(1f),
        colors = listOf(Color(0xFF101A2C), Color(0xFF0A111D), Color.Black),
        colorStops = listOf(0f, 0.5f, 1f),
    )
}

@Composable
fun Modifier.nightPage(): Modifier = if (MaterialTheme.colorScheme.background == Color.Black) background(NightPage) else this

@Composable
fun Modifier.card(shape: Shape): Modifier =
    if (MaterialTheme.colorScheme.background == Color.Black) {
        // The hairline keeps the dark end of the gradient apart from the black page.
        clip(shape).background(NightCard).border(1.dp, Color(0x14FFFFFF), shape)
    } else clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)

@Composable
fun isDark(config: Config) = when (config.theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

@Composable
fun TpmsTheme(config: Config, content: @Composable () -> Unit) {
    val dark = isDark(config)
    val context = LocalContext.current
    val accent = if (config.accent == Accent.DYNAMIC && Build.VERSION.SDK_INT >= 31) {
        (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
    } else accentColor(config.accent, dark)
    val scheme = if (dark) darkColorScheme(
        primary = accent, onPrimary = Color(0xFF0B111C),
        background = Color.Black, onBackground = Color(0xFFF1F3F8),
        surface = Color.Black, onSurface = Color(0xFFF1F3F8), onSurfaceVariant = Color(0xFF9AA3B3),
        surfaceContainer = Color(0xFF0B111D), surfaceContainerHigh = Color(0xFF1B2029), surfaceContainerHighest = Color(0xFF282E39),
        surfaceContainerLow = Color(0xFF0B111D),
        outlineVariant = Color(0xFF262B35), error = Color(0xFFFF6B68),
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White,
        background = Color(0xFFF1F2F6), onBackground = Color(0xFF14171D),
        surface = Color(0xFFF1F2F6), onSurface = Color(0xFF14171D), onSurfaceVariant = Color(0xFF5D6573),
        surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEEF0F5), surfaceContainerHighest = Color(0xFFE1E4EB),
        surfaceContainerLow = Color.White,
        outlineVariant = Color(0xFFE4E7EE), error = Color(0xFFD0302F),
    )
    val base = if (dark) ArtColors.Dark else ArtColors.Light
    val art = remember(dark, accent) { base.copy(accent = accent.toArgb()) }
    val formatter = remember(context, config) { Formatter(context, config) }
    val d = Typography()
    MaterialTheme(
        colorScheme = scheme,
        typography = d.copy(
            headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
            titleMedium = d.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
        ),
    ) {
        CompositionLocalProvider(LocalArt provides art, LocalFormatter provides formatter, content = content)
    }
}
