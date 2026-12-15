/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.dd3boh.outertune.R
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.engine.RowMix
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The places of the row in the picture: two lines of ten, or one of twenty on a screen with no height to spare. */
internal const val ROW_PLACES = 20
private const val ROW_ACROSS = 10

/** A tile is never larger than this, however wide the window. */
internal const val ROW_TILE_MOST_DP = 40f
/** A window under this height is a phone on its side, or half a split screen. */
private const val ROW_SHORT_SCREEN_DP = 480
private const val ROW_EDGE_DP = 14f
private const val ROW_GAP_DP = 5f

/** How the tiles are laid out in a given width: how many across, and a tile's side, all in dp. */
internal class RowGrid(val across: Int, val tile: Float) {
    val lines: Int get() = ROW_PLACES / across
    val width: Float get() = across * tile + (across - 1) * ROW_GAP_DP
    val height: Float get() = ROW_EDGE_DP * 2 + lines * tile + (lines - 1) * ROW_GAP_DP
}

/**
 * The picture is held in view over its controls, so it must leave them the screen: on a phone on
 * its side two lines of tiles took 130 dp of the 300 under the page's title. Where the screen is
 * [short] the row is one line, and a tile has a most at any width.
 */
internal fun rowGrid(widthDp: Float, short: Boolean): RowGrid {
    val across = if (short) ROW_PLACES else ROW_ACROSS
    val fits = (widthDp - ROW_EDGE_DP * 2 - ROW_GAP_DP * (across - 1)) / across
    return RowGrid(across, fits.coerceIn(1f, ROW_TILE_MOST_DP))
}

/**
 * The order the places are handed out in. Any stretch of it lies evenly over the row, so each kind
 * of card, which takes a stretch, is scattered through the row as the real one is and not stood in
 * a block. And a kind that gains a card takes the place next to its stretch, so one step of a
 * slider turns a few tiles and leaves the others as they were.
 */
internal val ROW_SPREAD = intArrayOf(0, 12, 4, 17, 9, 1, 14, 6, 18, 11, 3, 15, 8, 2, 13, 5, 16, 10, 7, 19)

/** The kinds in the order they take their stretch. Songs new to the listener come last. */
internal val ROW_KINDS = listOf(Lane.RELATED, Lane.AGAIN, Lane.ARTIST, Lane.REDISCOVER, Lane.EXPLORE)

/** How many cards of the kind a choice leads with stand at the head of the row. */
internal const val ROW_HEAD = 4

/**
 * Which kind of card stands in each of the row's places under [mix]. With a choice leading, its
 * kind has the first [ROW_HEAD] places and then the first stretch of what is left.
 */
internal fun rowPlaces(mix: RowMix): List<Lane> {
    val places = arrayOfNulls<Lane>(ROW_PLACES)
    val left = ROW_KINDS.associateWith { mix.cards[it] ?: 0 }.toMutableMap()
    val lead = mix.lead
    if (lead != null) {
        repeat(min(ROW_HEAD, left.getValue(lead))) { place ->
            places[place] = lead
            left[lead] = left.getValue(lead) - 1
        }
    }
    val free = ROW_SPREAD.filter { places[it] == null }.iterator()
    for (kind in listOfNotNull(lead) + ROW_KINDS.filter { it != lead }) {
        repeat(left.getValue(kind)) { if (free.hasNext()) places[free.next()] = kind }
    }
    // The kinds add up to the row, so nothing is left over: this is for a row that somehow is not.
    return places.map { it ?: Lane.RELATED }
}

/** How long a tile takes to turn to its new colour, in milliseconds. */
private const val TURN_MS = 420

/** How much later each further tile starts than the one before, so a change runs along the row. */
private const val STAGGER_MS = 34

/** How far a turning tile swells on the way, as a share of its size. */
private const val SWELL = 0.16f

/**
 * A colour for each kind of card. The kind most of a row is has the theme's own colour, three
 * more stand a quarter of the colour wheel from it and from each other, and old favourites gone
 * quiet are grey. All at the same strength, a little apart in lightness for eyes that tell
 * colours apart badly.
 */
@Composable
internal fun rowColours(): Map<Lane, Color> {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    return remember(scheme.primary, scheme.outline, dark) {
        val own = FloatArray(3)
        ColorUtils.colorToHSL(scheme.primary.toArgb(), own)
        fun turned(by: Float, lift: Float) = Color(
            ColorUtils.HSLToColor(
                floatArrayOf((own[0] + by).mod(360f), own[1].coerceIn(0.5f, 0.8f), (if (dark) 0.68f else 0.46f) + lift)
            )
        )
        mapOf(
            Lane.RELATED to turned(0f, 0f),
            Lane.EXPLORE to turned(90f, 0.04f),
            Lane.AGAIN to turned(180f, -0.06f),
            Lane.ARTIST to turned(270f, 0.02f),
            Lane.REDISCOVER to scheme.outline,
        )
    }
}

/**
 * The Best recommendations row as twenty small tiles, each in the colour of its kind of card, as
 * the settings under it leave it: drag a slider or change the choice and the tiles that change
 * kind turn to their new colour, one after the other along the row and each with a small swell,
 * so that a change of two cards in twenty is seen. Under the tiles a key names each colour
 * ([ROW_LEGEND]): the testers could not tell the colours apart from the controls alone (15 Dec 2026).
 *
 * Nothing moves while nothing changes, so a picture left on screen draws nothing. On a phone with
 * animations off the tiles change at once.
 */
@Composable
fun RowPicturePanel(mix: RowMix, modifier: Modifier = Modifier) {
    val places = remember(mix) { rowPlaces(mix) }
    val colours = rowColours()
    // Each tile's colour and how far through its turn it is, read where the picture is drawn and
    // nowhere else: a turning tile draws the picture again and composes nothing.
    val shown = remember { List(ROW_PLACES) { Animatable(colours.getValue(places[it])) } }
    val turn = remember { List(ROW_PLACES) { Animatable(1f) } }
    val before = remember { arrayOfNulls<Lane>(ROW_PLACES) }
    LaunchedEffect(places, colours) {
        var waiting = 0
        places.forEachIndexed { place, kind ->
            val to = colours.getValue(kind)
            val changed = before[place] != null && before[place] != kind
            before[place] = kind
            if (changed) {
                // A change of kind: after the tiles that changed before it in the row.
                val wait = waiting++ * STAGGER_MS.toLong()
                launch {
                    delay(wait)
                    launch { shown[place].animateTo(to, tween(TURN_MS, easing = FastOutSlowInEasing)) }
                    turn[place].snapTo(0f)
                    turn[place].animateTo(1f, tween(TURN_MS + 140, easing = FastOutSlowInEasing))
                }
            } else if (shown[place].value != to || turn[place].value != 1f) {
                // Caught half way by the next change, or the theme changed under it: on to where it was going.
                launch { shown[place].animateTo(to, tween(TURN_MS, easing = FastOutSlowInEasing)) }
                launch { turn[place].animateTo(1f, tween(TURN_MS, easing = FastOutSlowInEasing)) }
            }
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val edge = ROW_EDGE_DP.dp
        val gap = ROW_GAP_DP.dp
        // The window's height, which is what the picture is held in: half a split screen is short too.
        val high = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        val grid = rowGrid(maxWidth.value, short = high < ROW_SHORT_SCREEN_DP.dp)
        val tile = grid.tile.dp
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(grid.height.dp)
                    // A picture of what the lines under the sliders say in numbers: a screen reader is read those.
                    .clearAndSetSemantics { }
            ) {
                val side = tile.toPx()
                val step = side + gap.toPx()
                // Tiles at their most leave room at the sides: the row stands in the middle.
                val left = (size.width - grid.width.dp.toPx()) / 2
                for (place in 0 until ROW_PLACES) {
                    // Born and gone at nothing, so the swell has no start and no end to see.
                    val through = turn[place].value
                    val grown = side * (1f + SWELL * 4f * through * (1f - through))
                    val centre = Offset(
                        x = left + (place % grid.across) * step + side / 2,
                        y = edge.toPx() + (place / grid.across) * step + side / 2,
                    )
                    drawRoundRect(
                        color = shown[place].value,
                        topLeft = Offset(centre.x - grown / 2, centre.y - grown / 2),
                        size = Size(grown, grown),
                        cornerRadius = CornerRadius(grown * 0.24f),
                    )
                }
            }
            RowLegend(colours, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
    }
}

/** The key under the tiles: each kind of card, in the order Why these counts them, with the words it uses for them. */
internal val ROW_LEGEND: List<Pair<Lane, Int>> = listOf(
    Lane.RELATED to R.string.row_legend_related,
    Lane.AGAIN to R.string.row_legend_again,
    Lane.ARTIST to R.string.row_legend_artist,
    Lane.REDISCOVER to R.string.row_legend_rediscover,
    Lane.EXPLORE to R.string.row_legend_explore,
)

/** The colours of [RowPicturePanel]'s tiles, named: a small tile of each and its words, centred, as many to a line as fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowLegend(colours: Map<Lane, Color>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for ((lane, words) in ROW_LEGEND) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colours.getValue(lane)))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(words), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
