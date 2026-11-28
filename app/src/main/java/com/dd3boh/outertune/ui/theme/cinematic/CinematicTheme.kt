/*
 * Cinematic Music design language for InterTune
 *
 * Copyright (C) 2026 InterTune Cinematic UI contributors
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.theme.cinematic

import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * The Cinematic look's own tokens, for values Material 3's ColorScheme has no slot for
 * (glows, accent lines, gradients). Screens read them with [LocalCinematicColors].
 */
@Immutable
data class CinematicColors(
    val background: Color,
    val backgroundSecondary: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val accentStrong: Color,
    val divider: Color,
    val accentContainer: Color,
    val accentSoft: Color,
    val accentLine: Color,
    val onAccent: Color,
    val glowCyan: Color,
    val rose: Color,
    val success: Color,
    /** Hairline borders that read on this appearance (white on dark, ink on light). */
    val hairline: Color,
    val hairlineStrong: Color,
    /** A barely-there fill for ghost buttons and tags. */
    val subtleFill: Color,
    val isDark: Boolean,
)

/**
 * Whether the Cinematic appearance is the active one. Components that share a file with upstream
 * styling use it to keep Material You exactly as it was; colour alone cannot answer this, because
 * [LocalCinematicColors] is valid in both appearances.
 */
val LocalCinematicActive = staticCompositionLocalOf { false }

val LocalCinematicColors = staticCompositionLocalOf {
    CinematicColors(
        background = CinematicPalette.Background,
        backgroundSecondary = CinematicPalette.BackgroundSecondary,
        surface = CinematicPalette.Surface,
        surfaceElevated = CinematicPalette.SurfaceElevated,
        text = CinematicPalette.Text,
        textMuted = CinematicPalette.TextMuted,
        accent = CinematicPalette.Accent,
        accentStrong = CinematicPalette.AccentStrong,
        divider = CinematicPalette.Divider,
        accentContainer = CinematicPalette.AccentContainer,
        accentSoft = CinematicPalette.AccentSoft,
        accentLine = CinematicPalette.AccentLine,
        onAccent = CinematicPalette.OnAccent,
        glowCyan = CinematicPalette.CyanGlow,
        rose = CinematicPalette.Rose,
        success = CinematicPalette.Success,
        hairline = CinematicPalette.Hairline,
        hairlineStrong = CinematicPalette.HairlineStrong,
        subtleFill = CinematicPalette.SubtleFill,
        isDark = true,
    )
}

/**
 * The Cinematic tokens for any Material scheme.
 *
 * The design components are used outside the Cinematic appearance too (the Home masthead and every
 * empty state). Without this mapping they fell back to the dark palette while Material You was in
 * its light appearance, drawing near-white text on a near-white page. `OuterTuneTheme` provides
 * this in the Material You branch, so `LocalCinematicColors` always describes the active theme.
 */
fun cinematicColorsFor(scheme: ColorScheme): CinematicColors = CinematicColors(
    background = scheme.background,
    backgroundSecondary = scheme.surface,
    surface = scheme.surfaceVariant,
    surfaceElevated = scheme.surfaceContainerHighest,
    text = scheme.onBackground,
    textMuted = scheme.onSurfaceVariant,
    accent = scheme.primary,
    // Not inversePrimary: in Material You's light scheme that can be a pastel that all but
    // disappears in the masthead well. The mapped tokens only decorate, never carry text.
    accentStrong = scheme.primary,
    divider = scheme.outlineVariant,
    accentContainer = scheme.primaryContainer,
    accentSoft = scheme.primary.copy(alpha = 0.12f),
    accentLine = scheme.primary.copy(alpha = 0.22f),
    onAccent = scheme.onPrimary,
    glowCyan = scheme.tertiary,
    rose = scheme.error,
    success = scheme.tertiary,
    hairline = scheme.outlineVariant,
    hairlineStrong = scheme.outline,
    subtleFill = scheme.onSurface.copy(alpha = 0.03f),
    isDark = scheme.background.luminance() < 0.5f,
)

/** The dark scheme that the Cinematic Music design is built for. */
fun cinematicDarkColorScheme(pureBlack: Boolean = false): ColorScheme {
    val background = if (pureBlack) Color.Black else CinematicPalette.Background
    val surface = if (pureBlack) Color.Black else CinematicPalette.BackgroundSecondary
    val container = if (pureBlack) CinematicPalette.BackgroundSecondary else CinematicPalette.Surface

    return darkColorScheme(
        primary = CinematicPalette.Accent,
        onPrimary = CinematicPalette.OnAccent,
        primaryContainer = CinematicPalette.AccentContainer,
        onPrimaryContainer = CinematicPalette.Text,
        inversePrimary = CinematicPalette.AccentStrong,
        secondary = CinematicPalette.TextMuted,
        onSecondary = CinematicPalette.OnAccent,
        // Selected rows, the navigation indicator and the player's mode chips all use this pair.
        secondaryContainer = Color(0xFF232536),
        onSecondaryContainer = Color(0xFFE9E6F2),
        tertiary = CinematicPalette.CyanGlow,
        onTertiary = CinematicPalette.OnAccent,
        tertiaryContainer = Color(0xFF10303A),
        onTertiaryContainer = Color(0xFFCFF9FF),
        background = background,
        onBackground = CinematicPalette.Text,
        surface = surface,
        onSurface = CinematicPalette.Text,
        surfaceVariant = container,
        onSurfaceVariant = CinematicPalette.TextMuted,
        surfaceTint = CinematicPalette.Accent,
        inverseSurface = CinematicPalette.Text,
        inverseOnSurface = CinematicPalette.BackgroundSecondary,
        error = CinematicPalette.Error,
        onError = CinematicPalette.OnAccent,
        errorContainer = CinematicPalette.ErrorContainer,
        onErrorContainer = CinematicPalette.OnErrorContainer,
        outline = Color(0xFF3A3B4A),
        outlineVariant = CinematicPalette.Divider,
        scrim = Color.Black,
        surfaceBright = Color(0xFF2A2C3A),
        surfaceDim = background,
        surfaceContainer = surface,
        surfaceContainerHigh = container,
        surfaceContainerHighest = CinematicPalette.SurfaceElevated,
        surfaceContainerLow = Color(0xFF0D0F15),
        surfaceContainerLowest = background,
        primaryFixed = CinematicPalette.Accent,
        primaryFixedDim = CinematicPalette.AccentStrong,
        onPrimaryFixed = CinematicPalette.OnAccent,
        onPrimaryFixedVariant = Color(0xFF2A1F55),
        secondaryFixed = CinematicPalette.TextMuted,
        secondaryFixedDim = Color(0xFF8C8998),
        onSecondaryFixed = CinematicPalette.OnAccent,
        tertiaryFixed = CinematicPalette.CyanGlow,
        tertiaryFixedDim = Color(0xFF19A9C0),
        onTertiaryFixed = Color(0xFF00252C),
    )
}

/**
 * Cinematic Music is dark-first. This is the light adaptation: the same lavender accent and
 * hierarchy on the design's warm off-white, for people who pick the light appearance.
 */
fun cinematicLightColorScheme(): ColorScheme = lightColorScheme(
    primary = CinematicPalette.LightAccent,
    onPrimary = Color.White,
    primaryContainer = CinematicPalette.LightAccentContainer,
    onPrimaryContainer = Color(0xFF221457),
    inversePrimary = CinematicPalette.Accent,
    secondary = CinematicPalette.LightTextMuted,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE8F8),
    onSecondaryContainer = Color(0xFF2A2438),
    tertiary = Color(0xFF0E7C8C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC9F3F9),
    onTertiaryContainer = Color(0xFF00333A),
    background = CinematicPalette.LightBackground,
    onBackground = CinematicPalette.LightText,
    surface = CinematicPalette.LightBackground,
    onSurface = CinematicPalette.LightText,
    surfaceVariant = CinematicPalette.LightSurfaceElevated,
    onSurfaceVariant = CinematicPalette.LightTextMuted,
    surfaceTint = CinematicPalette.LightAccent,
    inverseSurface = Color(0xFF232029),
    inverseOnSurface = CinematicPalette.LightBackground,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF7A7589),
    outlineVariant = CinematicPalette.LightDivider,
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = CinematicPalette.LightBackgroundSecondary,
    surfaceContainer = CinematicPalette.LightSurface,
    surfaceContainerHigh = CinematicPalette.LightSurfaceElevated,
    surfaceContainerHighest = Color(0xFFEAE5F3),
    surfaceContainerLow = Color(0xFFFBF9FF),
    surfaceContainerLowest = Color.White,
)

/** The design's radii: 14 / 20 / 28 / 34, mapped onto Material's five shape slots. */
val CinematicShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(CinematicDimens.RadiusSmall),
    medium = RoundedCornerShape(CinematicDimens.RadiusMedium),
    large = RoundedCornerShape(CinematicDimens.RadiusLarge),
    extraLarge = RoundedCornerShape(CinematicDimens.RadiusXLarge),
)

/**
 * A softer ripple than Material's default, matching the design's quiet press states.
 *
 * The focused state keeps upstream's raised 0.30: on a small D-pad phone the focus ring is the
 * only way to see where input will go, and the design's quiet press must not dim it.
 */
private val CinematicRipple = RippleConfiguration(
    rippleAlpha = RippleAlpha(
        draggedAlpha = 0.14f,
        focusedAlpha = 0.30f,
        hoveredAlpha = 0.06f,
        pressedAlpha = 0.10f,
    )
)

/**
 * Installs the Cinematic Music design system: palette, typography and shape.
 *
 * This sits alongside InterTune's existing dynamic-colour theme rather than replacing it,
 * so the Material You appearance stays available. Which one runs is decided in
 * OuterTuneTheme from the "Cinematic look" preference.
 */
@Composable
fun CinematicTheme(
    darkTheme: Boolean,
    pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = remember(darkTheme, pureBlack) {
        if (darkTheme) cinematicDarkColorScheme(pureBlack) else cinematicLightColorScheme()
    }
    // pureBlack is a key: without it, toggling the setting while the Cinematic look was on kept
    // the old backdrop (black in the scheme, not in LocalCinematicColors) until a process restart.
    val colors = remember(darkTheme, pureBlack) {
        if (darkTheme) {
            CinematicColors(
                background = if (pureBlack) Color.Black else CinematicPalette.Background,
                backgroundSecondary = CinematicPalette.BackgroundSecondary,
                surface = if (pureBlack) Color.Black else CinematicPalette.BackgroundSecondary,
                surfaceElevated = CinematicPalette.SurfaceElevated,
                text = CinematicPalette.Text,
                textMuted = CinematicPalette.TextMuted,
                accent = CinematicPalette.Accent,
                accentStrong = CinematicPalette.AccentStrong,
                divider = CinematicPalette.Divider,
                accentContainer = CinematicPalette.AccentContainer,
                accentSoft = CinematicPalette.AccentSoft,
                accentLine = CinematicPalette.AccentLine,
                onAccent = CinematicPalette.OnAccent,
                glowCyan = CinematicPalette.CyanGlow,
                rose = CinematicPalette.Rose,
                success = CinematicPalette.Success,
                hairline = CinematicPalette.Hairline,
                hairlineStrong = CinematicPalette.HairlineStrong,
                subtleFill = CinematicPalette.SubtleFill,
                isDark = true,
            )
        } else {
            CinematicColors(
                background = CinematicPalette.LightBackground,
                backgroundSecondary = CinematicPalette.LightBackgroundSecondary,
                surface = CinematicPalette.LightSurface,
                surfaceElevated = CinematicPalette.LightSurfaceElevated,
                text = CinematicPalette.LightText,
                textMuted = CinematicPalette.LightTextMuted,
                accent = CinematicPalette.LightAccent,
                accentStrong = CinematicPalette.LightAccentStrong,
                divider = CinematicPalette.LightDivider,
                accentContainer = CinematicPalette.LightAccentContainer,
                accentSoft = Color(0x146D4DE0),
                accentLine = Color(0x336D4DE0),
                onAccent = Color.White,
                glowCyan = Color(0xFF0E7C8C),
                rose = Color(0xFFC2185B),
                success = Color(0xFF1B7F5A),
                hairline = CinematicPalette.LightHairline,
                hairlineStrong = CinematicPalette.LightHairlineStrong,
                subtleFill = CinematicPalette.LightSubtleFill,
                isDark = false,
            )
        }
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = CinematicTypography,
        shapes = CinematicShapes,
    ) {
        CompositionLocalProvider(
            LocalCinematicColors provides colors,
            LocalCinematicActive provides true,
            LocalRippleConfiguration provides CinematicRipple,
            content = content,
        )
    }
}
