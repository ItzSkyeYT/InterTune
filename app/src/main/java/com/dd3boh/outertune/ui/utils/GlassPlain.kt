/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Where Liquid glass puts the app's floating panels, worked out apart from how they are drawn (his ask of 21 Nov 2026:
 * Liquid glass's layout without the glass, Unreleased.GLASS_LAYOUT_PLAIN). Where a panel stands and how big it is go by
 * Liquid glass's switch and the window alone; how it is drawn is its skin: the glass, the glass drawn still (Battery use
 * on Saver, [LocalGlassStill]) or plain ([plain]). Plain Kotlin, so a test works the places out as MainActivity does.
 */
data class GlassPlaces(
    /**
     * The app's layer for glass can exist in this window, whatever the switches say: Android 13 or later, which lens()
     * needs (a RuntimeShader), and no tablet's rail ([LocalAppBackdropAvailable]).
     */
    val backdropAvailable: Boolean,
    /** The app's layer is recorded and the dock, the mini player, the top bar's shapes and the search pill are glass. */
    val navGlass: Boolean,
    /** The dock and the mini player float in the glass's places as plain panels ([LocalPlainDock]). */
    val plainDock: Boolean,
    /** Liquid glass drawn without the glass: every panel in its place and at its size, drawn plain ([LocalGlassPlain]). */
    val plain: Boolean,
) {
    companion object {
        /**
         * The places for this window. [plainSwitch] is the switch under Liquid glass, false where the flag is off; it
         * changes nothing while Liquid glass itself is off. [landscape] is a phone on its side (Landscape.active), which
         * has the rail too.
         */
        fun of(liquidGlass: Boolean, plainSwitch: Boolean, sdk: Int, useNavRail: Boolean, landscape: Boolean): GlassPlaces {
            // !useNavRail because playerAwareWindowInsets reserves left = 80dp on tablets, so nothing ever scrolls
            // behind the rail and a glass rail would be a full offscreen pass refracting the flat surface fill. A phone
            // on its side has the rail too, and still has the page scrolling behind its search pill and its mini
            // player, so those two keep their glass there; the rail itself stays solid.
            val backdropAvailable = sdk >= Build.VERSION_CODES.TIRAMISU && (!useNavRail || landscape)
            val plain = liquidGlass && plainSwitch
            val navGlass = liquidGlass && backdropAvailable && !plain
            // Below Android 13 there is no glass to draw, but the floating dock is only a shape: with Liquid glass on
            // there, the bar keeps the dock's shape and margins with a plain fill (Mesh Raj's ask of 7 Nov 2026, on a
            // Galaxy M30s with Android 11). Drawn without the glass, the panels float where Android 13 floats the glass,
            // on any Android: the dock, and on a phone on its side the mini player over the page; a tablet's rail
            // stays the rail.
            val plainDock = liquidGlass && !navGlass && sdk < Build.VERSION_CODES.TIRAMISU && !useNavRail ||
                plain && (!useNavRail || landscape)
            return GlassPlaces(backdropAvailable = backdropAvailable, navGlass = navGlass, plainDock = plainDock, plain = plain)
        }
    }
}

/**
 * Liquid glass drawn without the glass, the switch under it in Look and feel ([GlassPlaces.plain]). MainActivity then
 * records no layer for glass and every panel keeps its place and size: the dock and the mini player float as the plain
 * dock does ([LocalPlainDock]), the player's bar of five buttons and the queue's bar are drawn with [plainPanel], and every
 * other glass surface takes its look with Liquid glass off. False with the switch off, with Liquid glass off, and in a
 * build without the flag.
 */
val LocalGlassPlain = staticCompositionLocalOf { false }

/**
 * One of Liquid glass's floating panels drawn plain: a soft shadow under the theme's surface, the way Android 11 and 12
 * draw the dock. The one recipe for the dock, the mini player, the player's bar and the queue's bar, so they match; in the
 * player that is the song's colours wherever the theme follows the cover. Round and rounded shapes only: an elevation
 * shadow on a hand-drawn shape can freeze Android (#319).
 */
@Composable
fun Modifier.plainPanel(shape: Shape, shadow: Dp = 6.dp): Modifier =
    this.shadow(shadow, shape).background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp), shape)
