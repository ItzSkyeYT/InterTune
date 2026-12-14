/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import com.dd3boh.outertune.constants.PlayerGlassIntensityKey
import com.dd3boh.outertune.utils.rememberPreference
import com.kyant.backdrop.backdrops.LayerBackdrop

/**
 * The app content stack, published as a backdrop for glass panels to refract.
 *
 * Null when liquid glass is off, unsupported on this device, or when the nav rail is in use, so a
 * consumer just checks for null. Deliberately the only backdrop in the app: a lens over a flat fill
 * costs a full offscreen pass and renders nothing, so panels share one source rather than each
 * publishing another.
 *
 * A layer must never contain one of its own readers. Doing so makes RenderNode::prepareTreeImpl
 * recurse until the native stack overflows, which kills the process with no Java exception.
 */
val LocalAppBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * Whether [LocalAppBackdrop] can exist in this window at all, whatever the setting says: Android 13
 * or later, and no navigation rail (MainActivity says why). The backdrop alone cannot tell glass
 * switched off from glass that cannot be drawn here, and the glass settings need to know which, to
 * leave out a sample that could never change and say why it is missing.
 */
val LocalAppBackdropAvailable = staticCompositionLocalOf { false }

/**
 * Liquid glass on where no glass can be drawn (below Android 13), or drawn without the glass on any
 * Android ([LocalGlassPlain]): the dock and the mini player float as plain panes, with the glass's
 * shapes and margins ([GlassPlaces.plainDock]).
 */
val LocalPlainDock = staticCompositionLocalOf { false }

/**
 * Resolved glass parameters, so every surface derives its numbers the same way instead of each
 * hard-coding its own.
 *
 * Both derived from the single intensity slider, which means "how much glass", so turning it up
 * makes the panel MORE glassy: more transparent and more strongly refracted. That direction matters.
 * It used to run the other way, where 100% produced a solid opaque bar, which is the least glassy
 * thing the panel can be. Two separate users read that as the effect being broken and turned the
 * slider down to 0 looking for more glass, getting panels so clear that text behind them collided
 * with the text on them.
 *
 *  - [refraction] is how hard the lens bends the backdrop at the panel rim. Rises with intensity.
 *  - [frost] is how much the panel obscures what is behind it. FALLS as intensity rises.
 */
@Immutable
data class GlassSpec(
    val backdrop: LayerBackdrop,
    /** The user's "glass intensity", 0..1. 0 is almost the solid bar, 1 is as glassy as it gets. */
    val intensity: Float,
    /**
     * Battery use on Saver (BatteryUse.glassStill, [LocalGlassStill]): the panel keeps its shape and
     * its place and is drawn as a still frosted pane, [stillFill], with nothing behind it recorded,
     * blurred or bent. [backdrop] is then never recorded, so it must not be drawn either.
     */
    val still: Boolean = false,
) {
    /**
     * The still pane: the panel's surface, all but opaque. With no blur behind it, anything that
     * showed through would be sharp: at 94% the rows scrolling under the dock read as text under
     * its labels (seen on the emulator, 25 Oct 2026).
     */
    @Composable
    fun stillFill(elevation: Dp = 6.dp): Color =
        MaterialTheme.colorScheme.surfaceColorAtElevation(elevation).copy(alpha = STILL_ALPHA)

    /** Lens strength. More intensity, more bend. */
    val refraction: Float get() = intensity.coerceIn(0f, 1f)

    /**
     * How opaque the panel is. Inverse of intensity, eased so it falls off gently at first: the
     * readability cost of a clear panel arrives well before the lens starts looking strong.
     */
    val frost: Float get() = 1f - kotlin.math.sqrt(intensity.coerceIn(0f, 1f))

    /** Blur behind the panel. More frost, more blur, which is what "frosted" actually means. */
    val blur: Dp get() = lerp(6.dp, 32.dp, frost)

    /**
     * lens() early-returns when either argument is 0, which drops the rounded SDF and leaves an
     * unshaped blurred rectangle. Floored so the panel always keeps its shape even at intensity 0.
     */
    val lensT: Float get() = refraction.coerceIn(0.15f, 1f)

    /**
     * Tint opacity.
     *
     * [min] is the floor at full intensity and is deliberately not near zero. Below roughly 0.5 a
     * section heading behind the panel starts fighting the text on it, and no amount of blur
     * rescues that. The slider controls how glassy it looks, not whether it stays readable.
     */
    fun tintAlpha(min: Float = 0.52f, max: Float = 0.97f): Float = lerp(min, max, frost)

    @Composable
    fun tint(elevation: Dp = 6.dp, min: Float = 0.52f, max: Float = 0.97f): Color =
        MaterialTheme.colorScheme.surfaceColorAtElevation(elevation).copy(alpha = tintAlpha(min, max))

    /**
     * Tint for a button made of glass: the floating button's own container colour, so it still
     * reads as a button rather than as one more pill. Shared so the list screens' floating button
     * and the setup wizard's back and forward buttons cannot drift apart.
     *
     * In dark theme the icon is light, so a thin tint over a pale cover lost it: 0.55 there left it
     * under 3:1. 0.75 keeps it readable over white; light theme's dark icon is fine at 0.55.
     */
    @Composable
    fun buttonTint(): Color {
        val floor = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 0.75f else 0.55f
        return MaterialTheme.colorScheme.primaryContainer.copy(alpha = tintAlpha(min = floor, max = 0.95f))
    }
}

/**
 * The glass spec for this composition, or null when glass is off or unavailable.
 *
 * Reading this is all a surface needs; the gating, the backdrop and the numbers all arrive together.
 */
@Composable
fun rememberGlassSpec(): GlassSpec? {
    val backdrop = LocalAppBackdrop.current ?: return null
    val intensity = LocalGlassIntensity.current ?: run {
        val stored by rememberPreference(PlayerGlassIntensityKey, defaultValue = 1f)
        stored
    }
    return GlassSpec(backdrop, intensity.coerceIn(0f, 1f), still = LocalGlassStill.current)
}

/** How opaque a still pane is: see [GlassSpec.stillFill]. */
const val STILL_ALPHA = 0.98f

/**
 * A pane of glass drawn still, for Battery use's Saver ([LocalGlassStill]): the glass's own rim
 * and shadow in [shape], drawn over an empty backdrop, so nothing behind the pane is recorded,
 * blurred or bent, and the pane is drawn again only when it changes itself. The caller lays its
 * fill over it ([GlassSpec.stillFill]), as the live glass lays its tint.
 */
fun Modifier.stillGlass(shape: () -> Shape): Modifier = drawBackdrop(backdrop = emptyBackdrop(), shape = shape, effects = {})

/**
 * Whether the glass is drawn still, as Battery use on Saver has it (BatteryUse.glassStill):
 * MainActivity says so. Every layer recorded for glass and every panel drawn from one asks this,
 * the recording to be skipped and the panel to be drawn as [GlassSpec.stillFill], so nothing reads
 * a layer that was not recorded.
 */
val LocalGlassStill = staticCompositionLocalOf { false }

/**
 * A web page on screen (a sign-in page), under Liquid glass. The glass records the pages into layers for its panels to
 * read, and a web view drawn into a layer ends the whole app where Android draws the app's windows with Vulkan: a native
 * crash in the web view's drawVk (his S25U on Android 17, 14 Dec 2026, and the Pixel 5 set to Vulkan, glass on alone).
 *
 * So the glass holds still for as long as one is there, as it does on Saver ([LocalGlassStill], MainActivity.glassStill),
 * and the page itself is only made once it does: not for one frame is a web view recorded. Its way out counts as there.
 */
object WebPages {
    private var showing by mutableIntStateOf(0)

    val onScreen: Boolean get() = showing > 0

    @Composable
    fun Page(page: @Composable () -> Unit) {
        DisposableEffect(Unit) {
            showing++
            onDispose { showing-- }
        }
        if (LocalGlassStill.current) page()
    }
}

/**
 * The glass intensity, handed down by MainActivity, which already reads the preference.
 *
 * Reading it through rememberPreference in every glass surface meant a blocking DataStore read on
 * the main thread each time one entered composition, and a floating button re-enters on every
 * scroll back up. Dynamic rather than static, so dragging the intensity slider recomposes only the
 * surfaces that read it, not the whole app.
 */
val LocalGlassIntensity = compositionLocalOf<Float?> { null }
