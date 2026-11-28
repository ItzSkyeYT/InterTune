/*
 * Cinematic Music design language for InterTune
 *
 * Copyright (C) 2026 InterTune Cinematic UI contributors
 * SPDX-License-Identifier: GPL-3.0
 *
 * Reusable building blocks shared by every redesigned screen. Screens compose these rather
 * than re-declaring colours, radii and type, so a change here reaches the whole app.
 */

package com.dd3boh.outertune.ui.theme.cinematic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The app's atmosphere, translated from the design's `body::before`: a lavender wash from the
 * top-left, a faint cyan breath at the top-right, and a vertical near-black gradient.
 *
 * One implementation paints both the root of the app ([cinematicAppBackground]) and any screen
 * that wants a backdrop of its own ([CinematicBackdrop]), so the two can never drift apart.
 * `drawBehind` costs no layout and no recomposition.
 */
@Composable
fun Modifier.cinematicAppBackground(enabled: Boolean = true): Modifier {
    if (!enabled) return background(MaterialTheme.colorScheme.surface)
    val colors = LocalCinematicColors.current
    // Pure black means pure black: the near-black gradient would make the setting a lie, and
    // OLED owners choose it to switch pixels off, not to get #0A0B12.
    if (colors.isDark && colors.background.luminance() < 0.01f) {
        return drawBehind { drawRect(Color.Black) }
    }
    val top = if (colors.isDark) Color(0xFF0A0B12) else Color(0xFFFBF9FF)
    val middle = colors.background
    val bottom = if (colors.isDark) Color(0xFF06070A) else colors.backgroundSecondary
    val accentWash = colors.accent.copy(alpha = if (colors.isDark) 0.18f else 0.10f)
    val cyanWash = colors.glowCyan.copy(alpha = if (colors.isDark) 0.07f else 0.05f)

    return drawBehind {
        drawRect(Brush.verticalGradient(listOf(top, middle, bottom)))
        drawRect(
            Brush.radialGradient(
                colors = listOf(accentWash, Color.Transparent),
                center = Offset(size.width * 0.12f, -size.height * 0.08f),
                radius = size.maxDimension * 0.95f,
            )
        )
        drawRect(
            Brush.radialGradient(
                colors = listOf(cyanWash, Color.Transparent),
                center = Offset(size.width, 0f),
                radius = size.maxDimension * 0.6f,
            )
        )
    }
}

/** A screen that wants the app's atmosphere inside itself (rather than from the app root). */
@Composable
fun CinematicBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize().cinematicAppBackground(), content = content)
}

/** The small uppercase tracking label that introduces a screen or a section. */
@Composable
fun CinematicEyebrow(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * A screen's opening block: eyebrow, serif title and a short muted line, as the web
 * design's `.screen-head`.
 */
@Composable
fun CinematicScreenHead(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (eyebrow != null) {
            CinematicEyebrow(eyebrow)
            Spacer(Modifier.height(8.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Serif section heading with an optional uppercase action link, as `.section-header`.
 */
@Composable
fun CinematicSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = actionLabel.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier
                    .clip(CircleShape)
                    // 48dp tall, so the label is as easy to hit as the heading beside it.
                    .clickable(role = Role.Button, onClick = onAction)
                    .defaultMinSize(minHeight = CinematicDimens.MinTouchTarget)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** The design's primary action: a lavender pill with a soft violet lift. */
@Composable
fun CinematicPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val colors = LocalCinematicColors.current
    val shape = CircleShape
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        colors.accent.copy(alpha = if (enabled) 1f else 0.4f),
                        colors.accentStrong.copy(alpha = if (enabled) 1f else 0.4f),
                    )
                ),
                shape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = CinematicDimens.MinTouchTarget)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onAccent,
        )
    }
}

/** The quieter action: a hairline pill on the surface, as `.button--ghost`. */
@Composable
fun CinematicGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = LocalCinematicColors.current
    val shape = CircleShape
    Row(
        modifier = modifier
            .clip(shape)
            .background(colors.subtleFill, shape)
            .border(BorderStroke(1.dp, colors.hairline), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = CinematicDimens.MinTouchTarget)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = colors.text,
        )
    }
}

/** A small metadata pill, as `.tag`. */
@Composable
fun CinematicTag(text: String, modifier: Modifier = Modifier) {
    val colors = LocalCinematicColors.current
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = colors.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(CircleShape)
            .border(1.dp, colors.hairline, CircleShape)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

/**
 * The design's empty state: a glowing glyph, a serif line and one line of guidance.
 * Used instead of a bare "no results" string so that every empty screen reads alike.
 */
@Composable
fun CinematicEmptyState(
    icon: ImageVector,
    title: String,
    body: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) = CinematicEmptyStateContent(
    modifier = modifier,
    actionLabel = actionLabel,
    onAction = onAction,
    title = title,
    body = body,
) {
    Icon(icon, contentDescription = null, tint = LocalCinematicColors.current.accent, modifier = Modifier.size(30.dp))
}

/** The same empty state for the many drawable (non-vector) icons the app already ships. */
@Composable
fun CinematicEmptyState(
    painter: Painter,
    title: String,
    body: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) = CinematicEmptyStateContent(
    modifier = modifier,
    actionLabel = actionLabel,
    onAction = onAction,
    title = title,
    body = body,
) {
    Icon(painter, contentDescription = null, tint = LocalCinematicColors.current.accent, modifier = Modifier.size(30.dp))
}

@Composable
private fun CinematicEmptyStateContent(
    title: String,
    body: String?,
    modifier: Modifier,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    glyph: @Composable () -> Unit,
) {
    val colors = LocalCinematicColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.radialGradient(
                        listOf(colors.accent.copy(alpha = 0.26f), colors.accentStrong.copy(alpha = 0.05f)),
                        radius = 220f,
                    )
                )
                .border(1.dp, colors.accentLine, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center,
        ) {
            glyph()
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = colors.text,
            textAlign = TextAlign.Center,
        )
        if (!body.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            CinematicPrimaryButton(text = actionLabel, onClick = onAction)
        }
    }
}

/**
 * The app's masthead on Home: a glowing accent mark, the name in Instrument Serif and a
 * tracked uppercase line under it, as the design's `.brand`.
 */
@Composable
fun CinematicBrandHeader(
    title: String,
    tagline: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalCinematicColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    Brush.linearGradient(
                        listOf(colors.accent.copy(alpha = 0.20f), colors.accentStrong.copy(alpha = 0.05f))
                    )
                )
                .border(1.dp, colors.accentLine, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = tagline.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.6.sp),
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    }
}

/**
 * An elevated panel with the design's soft violet halo: `.hero` / `.shortcut` without the
 * content-specific parts. Used for featured cards and callouts.
 */
@Composable
fun CinematicGlowCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable () -> Unit,
) {
    val colors = LocalCinematicColors.current
    val shape = RoundedCornerShape(CinematicDimens.RadiusXLarge)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        colors.accentContainer.copy(alpha = if (colors.isDark) 0.75f else 0.55f),
                        colors.surface.copy(alpha = 0.9f),
                    )
                ),
                shape,
            )
            .border(1.dp, colors.hairline, shape)
    ) {
        Box(Modifier.padding(contentPadding)) {
            content()
        }
    }
}
