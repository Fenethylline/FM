package app.nova.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nova.core.common.ColorMath

/** Every screen reads its colours and depth from here; nothing is hardcoded in features. */
@Immutable
data class NovaTokens(
    val background: Color,
    val onBackground: Color,
    val accent: Color,
    val lightShadow: Color,
    val darkShadow: Color,
    val depth: Dp,
    val corner: Dp,
    /** See ThemeSpec: 0 neumorphic ... 13 hybrid neo-glass. */
    val style: Int = 0,
    val secondary: Color = Color.Unspecified,
    /** Strength of the bright edge on raised surfaces; 1 is normal. */
    val highlight: Float = 1f,
    /** Second background colour for a gradient backdrop; Unspecified for none. */
    val gradient: Color = Color.Unspecified,
)

/** Styles whose surfaces are translucent and so want a coloured glow behind them. */
fun NovaTokens.wantsGlow() = style in setOf(1, 5, 6, 13)

fun rgb(value: Int): Color = Color(0xFF000000.toInt() or value)

fun novaTokens(
    dark: Boolean,
    accent: Int = 0x6C7CFF,
    background: Int = if (dark) 0x161721 else 0xE6E9F0,
    shadowIntensity: Float = 1f,
    depth: Dp = 6.dp,
    corner: Dp = 24.dp,
    highlightIntensity: Float = 1f,
): NovaTokens {
    // Dark: the light-side shadow is only a faint lift, never a bright glow. Light: soft and natural.
    val lightMix = if (dark) 0.06f else 0.8f
    val darkMix = if (dark) 0.5f else 0.16f
    return NovaTokens(
        background = rgb(background),
        onBackground = rgb(ColorMath.onColor(background)),
        // An accent that would vanish into the background is nudged until it can be read.
        accent = rgb(ColorMath.readable(accent, background, 3.0)),
        lightShadow = rgb(ColorMath.mix(background, 0xFFFFFF, (lightMix * highlightIntensity).coerceIn(0f, 1f))),
        darkShadow = rgb(ColorMath.mix(background, 0x000000, (darkMix * shadowIntensity).coerceIn(0f, 1f))),
        depth = depth,
        corner = corner,
        highlight = highlightIntensity,
    )
}

/** Whether pressing a card gives a light vibration. */
val LocalNovaHaptics = staticCompositionLocalOf { true }

val LocalNovaTokens = staticCompositionLocalOf { novaTokens(dark = true) }

@Composable
fun NovaTheme(target: NovaTokens, dark: Boolean, animate: Boolean = true, content: @Composable () -> Unit) {
    val time = if (animate) 450 else 0
    val background by animateColorAsState(target.background, tween(time), label = "background")
    val accent by animateColorAsState(target.accent, tween(time), label = "accent")
    val tokens = target.copy(background = background, accent = accent)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val bg = tokens.background.toArgb() and 0xFFFFFF
    val ac = tokens.accent.toArgb() and 0xFFFFFF
    val ink = tokens.onBackground
    val second = if (tokens.secondary == Color.Unspecified) tokens.accent else tokens.secondary
    // Every Material colour is derived from the theme so no widget falls back to a clashing default.
    val scheme = base.copy(
        primary = tokens.accent,
        onPrimary = rgb(ColorMath.onColor(ac)),
        primaryContainer = rgb(ColorMath.mix(bg, ac, 0.28f)),
        onPrimaryContainer = ink,
        secondary = second,
        onSecondary = rgb(ColorMath.onColor(second.toArgb() and 0xFFFFFF)),
        secondaryContainer = rgb(ColorMath.mix(bg, ac, 0.22f)),
        onSecondaryContainer = ink,
        tertiary = second,
        background = tokens.background,
        surface = tokens.background,
        surfaceVariant = rgb(ColorMath.mix(bg, if (dark) 0xFFFFFF else 0x000000, 0.08f)),
        onSurfaceVariant = ink.copy(alpha = 0.78f),
        surfaceContainer = rgb(ColorMath.mix(bg, if (dark) 0xFFFFFF else 0x000000, 0.05f)),
        surfaceContainerHigh = rgb(ColorMath.mix(bg, if (dark) 0xFFFFFF else 0x000000, 0.09f)),
        surfaceContainerHighest = rgb(ColorMath.mix(bg, if (dark) 0xFFFFFF else 0x000000, 0.12f)),
        outline = ink.copy(alpha = 0.5f),
        outlineVariant = ink.copy(alpha = 0.22f),
        onBackground = ink,
        onSurface = ink,
        inverseSurface = ink,
        inverseOnSurface = tokens.background,
    )
    CompositionLocalProvider(LocalNovaTokens provides tokens, LocalContentColor provides tokens.onBackground) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
