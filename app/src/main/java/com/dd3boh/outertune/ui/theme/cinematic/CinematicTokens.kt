/*
 * Cinematic Music design language for InterTune
 *
 * Copyright (C) 2026 InterTune Cinematic UI contributors
 * SPDX-License-Identifier: GPL-3.0
 *
 * The palette and shapes are translated from the Cinematic Music web application
 * (https://github.com/Adeeb-muhammad/App-project), whose own stylesheets are the source
 * of truth for these values. Nothing here is copied from a third-party asset: the two
 * typefaces ship under the SIL Open Font License, see res/font and NOTICE.
 */

package com.dd3boh.outertune.ui.theme.cinematic

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Every colour the Cinematic look uses. Screens must read these through MaterialTheme's
 * ColorScheme (or [CinematicColors]) rather than hard-code hex values, so that changing the
 * accent or the depth of the surfaces is a one-file change.
 */
object CinematicPalette {
    // Cinematic Music's :root palette.
    val Background = Color(0xFF08090D)
    val BackgroundSecondary = Color(0xFF11131A)
    val Surface = Color(0xFF191B25)
    val SurfaceElevated = Color(0xFF1F2130)
    val Text = Color(0xFFF4F1F8)
    val TextMuted = Color(0xFFA3A0AE)
    val Accent = Color(0xFFA78BFA)
    val AccentStrong = Color(0xFF7C6BFF)
    val Divider = Color(0xFF282936)

    // Derived tones, used for containers and states. They are Alpha-composited by hand onto
    // the surface so that "20% accent" is the same colour everywhere, whatever is behind it.
    val AccentContainer = Color(0xFF2E2A47)
    val AccentSoft = Color(0x1FA78BFA)      // accent at 12%: chips, icon wells
    val AccentLine = Color(0x38A78BFA)      // accent at 22%: borders on accent cards
    val SurfaceHover = Color(0x0AFFFFFF)    // white at 4%: row hover / press
    val SurfaceOutline = Color(0x14FFFFFF)  // white at 8%: hairlines on cards
    /**
     * Theme-aware hairlines. Components must use these rather than `Color.White.copy(...)`: a
     * white line is invisible on the light appearance, which is how the phase-one buttons and
     * tags lost their edges there.
     */
    val Hairline = Color(0x1AFFFFFF)        // white at 10% on dark
    val HairlineStrong = Color(0x29FFFFFF)  // white at 16% on dark
    val SubtleFill = Color(0x08FFFFFF)      // white at 3% on dark
    val OnAccent = Color(0xFF0A0713)
    val CyanGlow = Color(0xFF22D3EE)
    val Rose = Color(0xFFFF7F9C)
    val Success = Color(0xFF7BE0B5)
    val Error = Color(0xFFFF8A9B)
    val ErrorContainer = Color(0xFF3A1A26)
    val OnErrorContainer = Color(0xFFFFD9DE)

    // Light adaptation. Cinematic Music is a dark-first design; these keep its hues and
    // hierarchy for people who choose the light appearance.
    val LightBackground = Color(0xFFF6F4FA)
    val LightBackgroundSecondary = Color(0xFFEFECF6)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceElevated = Color(0xFFF3F0FA)
    val LightText = Color(0xFF15121C)
    val LightTextMuted = Color(0xFF666274)
    val LightAccent = Color(0xFF6D4DE0)
    val LightAccentStrong = Color(0xFF5A3BD0)
    val LightDivider = Color(0xFFE1DCEA)
    val LightAccentContainer = Color(0xFFE7DFFF)
    val LightHairline = Color(0x1F15121C)        // ink at 12% on light
    val LightHairlineStrong = Color(0x3315121C)  // ink at 20% on light
    val LightSubtleFill = Color(0x0A15121C)      // ink at 4% on light
}

/**
 * Spacing, shape and motion values taken from the web design's CSS custom properties.
 * The names mirror the CSS tokens where one exists, which keeps the two projects
 * comparable when the design is next revised.
 */
object CinematicDimens {
    /** --gutter */
    val Gutter = 20.dp
    val GutterWide = 32.dp
    val ScreenMaxWidth = 1180.dp

    /** --radius-sm / md / lg / xl */
    val RadiusSmall = 14.dp
    val RadiusMedium = 20.dp
    val RadiusLarge = 28.dp
    val RadiusXLarge = 34.dp
    val RadiusPill = 999.dp

    /** --nav-height */
    val NavHeight = 66.dp

    val RowThumbnail = 46.dp
    val MiniPlayerArt = 42.dp
    val SectionGap = 30.dp
    val ContentTopPadding = 10.dp
    val ContentBottomPadding = 48.dp
    val RailItemWidth = 148.dp
    val GridGap = 14.dp

    /** The smallest touch target Android's own guidance allows; every tappable token uses it. */
    val MinTouchTarget = 48.dp
    val SettingsIconWell = 34.dp
    val PlayerCircle = 36.dp
    val SeekThumb = 14.dp
}

/**
 * Motion constants. --ease is cubic-bezier(0.22, 1, 0.36, 1), a fast-out, soft-settle curve.
 */
object CinematicMotion {
    const val EaseX1 = 0.22f
    const val EaseY1 = 1f
    const val EaseX2 = 0.36f
    const val EaseY2 = 1f
    const val DurationMs = 380
    const val ShortDurationMs = 200
}
