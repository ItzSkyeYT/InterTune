/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import androidx.compose.animation.core.CubicBezierEasing
import com.dd3boh.outertune.ui.screens.recap.ActorId.A
import com.dd3boh.outertune.ui.screens.recap.ActorId.B
import com.dd3boh.outertune.ui.screens.recap.ActorId.C
import com.dd3boh.outertune.ui.screens.recap.ActorId.D
import com.dd3boh.outertune.ui.screens.recap.ActorId.F
import com.dd3boh.outertune.ui.screens.recap.ActorId.H
import com.dd3boh.outertune.ui.screens.recap.ActorId.Q
import com.dd3boh.outertune.ui.screens.recap.ActorId.R
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Blue
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Cream
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Ink
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Lemon
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Mint
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Orange
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Pink
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Plum
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Red
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Sky
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Sun
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Tomato
import com.dd3boh.outertune.ui.screens.recap.RecapInk.Violet

/** The parts of a slide a piece of paper can sit on. Each slide names its own (Modifier.anchor). */
internal object Spot {
    const val YEAR = "year"
    const val COVER = "cover"
    const val NUMBER = "number"
    const val DIAL = "dial"
    const val FACE = "face"
    const val FOUND = "found"
    const val NUMERAL = "numeral"
    const val STAGE = "stage"
    const val HERO = "hero"
    const val SKIP = "skip"
    const val FROM = "from"
    const val WEEK = "week"
    const val NIGHT = "night"
    const val BACK = "back"

    /** 12 dp under the foot of the tickets' heading: what hangs under it does from there (Choreography.under). */
    const val UNDER_HEADING = "underHeading"

    /** Where the tickets' flower goes beside their lines, as measured (Choreography.clearOf). */
    const val TICKETS_FLOWER = "ticketsFlower"

    /** The thank-you page's burst and squiggle, by its card and its signature (ThanksPieces): a box each, as big as the piece. */
    const val THANKS_BURST = "thanksBurst"
    const val THANKS_SQUIGGLE = "thanksSquiggle"
}

/** The tickets' flower beside their one line, where the mock has it: its place and size, the design's pixels. */
internal object TicketsFlower {
    const val X = 410f
    const val Y = 618f
    const val SIZE = 120f
}

/** How a slide's sheet comes in over the last one. */
internal sealed interface Sheet {
    /** The new paper grows as [shape] out of [at] (the design's pixels), or out of where piece [from] was. */
    data class Grow(val shape: Paper, val at: Pair<Float, Float>? = null, val from: ActorId? = null) : Sheet

    /** The new paper slides in as [strips] strips from alternate sides, or from the top and the foot. */
    data class Strips(val strips: Int, val vertical: Boolean = false) : Sheet

    /** Through the start screen's tunnel: nothing grows; coming back to it from a later slide, [again] does. */
    data class Dive(val again: Grow) : Sheet
}

/**
 * Where the eight pieces of paper sit on each slide, and how its sheet comes in: the calm shapes
 * design's poses (experiments/features/recap/v5-shapes-calm/recap.src.html), slide by slide. The
 * design is 414 by 736; a slide on a phone works those places out on its own size.
 */
internal object Choreography {
    private fun pose(
        sh: Paper = Paper.CIRCLE, x: Float = Float.NaN, y: Float = Float.NaN, s: Float = Float.NaN, r: Float = 0f,
        c: List<androidx.compose.ui.graphics.Color> = emptyList(), k: List<Float> = Pose.DEFAULT_K, o: Float = 1f, spin: Float = 0f,
        w: Float = 6f, at: String? = null, dx: Float = 0f, dy: Float = 0f, dr: Float = Float.NaN, mt: Int = 0,
        me: androidx.compose.animation.core.Easing? = null, fit: Float = Float.NaN,
    ) = Pose(sh, x, y, at, dx, dy, s, r, dr, c, k, o, spin, w, false, mt, me, fit)

    private val hide = Pose.HIDE

    /** The start screen: the big blob round the year, a tunnel of three papers. */
    val start = listOf(
        Poses(
            0f, mapOf(
                A to pose(Paper.BLOB, at = Spot.YEAR, s = 424f, c = listOf(Pink, Lemon, Blue), k = listOf(1f, 0.85f, 0.73f)),
                B to pose(Paper.BURST, 38f, 640f, 86f, c = listOf(Lemon), spin = 60f),
                C to pose(Paper.TRI, 382f, 644f, 92f, -14f, listOf(Cream, Ink), listOf(1f, 0.46f)),
                D to pose(Paper.CIRCLE, 356f, 116f, 50f, c = listOf(Ink, Lemon), k = listOf(1f, 0.44f)),
                F to pose(Paper.PILL, 40f, 330f, 120f, -62f, listOf(Blue)),
                R to pose(at = Spot.YEAR, s = 440f, w = 3f, c = listOf(Ink), o = 0.5f),
                Q to pose(x = 66f, y = 112f, s = 84f, r = -8f, c = listOf(Ink)),
                H to pose(x = 392f, y = 312f, s = 110f, c = listOf(Ink), o = 0.3f),
            )
        )
    )

    /** The sheet each slide comes in on. */
    fun sheet(kind: SlideKind, step: Int): Sheet = when (kind) {
        SlideKind.SINCE -> Sheet.Dive(Sheet.Grow(Paper.TRI, at = 207f to 380f))
        SlideKind.NOTE_READ -> Sheet.Grow(Paper.FLOWER, at = 207f to 420f)
        SlideKind.MINUTES -> Sheet.Grow(Paper.BURST, from = B)
        // A strip a season.
        SlideKind.SEASONS -> Sheet.Strips(4)
        SlideKind.HOUR -> Sheet.Grow(Paper.CIRCLE, from = A)
        // The night comes up from below the hour's dome.
        SlideKind.NIGHT -> Sheet.Grow(Paper.CIRCLE, at = 207f to 800f)
        SlideKind.STREAK -> Sheet.Strips(7)
        // A strip a day, up and down, as the week's days stand on it.
        SlideKind.WEEK -> Sheet.Strips(7, vertical = true)
        SlideKind.ARTISTS -> Sheet.Grow(Paper.BLOB, at = -40f to 780f)
        SlideKind.ONLY_HERE -> Sheet.Grow(Paper.STAR8, from = A)
        SlideKind.WHERE_FROM -> Sheet.Grow(Paper.BLOB2, from = A)
        SlideKind.SKIPPED -> Sheet.Strips(6, vertical = true)
        // Coming back in from the side it went.
        SlideKind.CAME_BACK -> Sheet.Grow(Paper.FLOWER, at = -20f to 420f)
        SlideKind.COUNTDOWN -> if (step == 0) Sheet.Grow(Paper.SEAL, at = 207f to 368f) else Sheet.Strips(5, vertical = step % 2 == 1)
        SlideKind.NUMBER_ONE -> Sheet.Grow(Paper.CIRCLE, at = 207f to 300f)
        SlideKind.CARD -> Sheet.Grow(Paper.BURST, at = 207f to 214f)
        SlideKind.NOTE_WRITE -> Sheet.Strips(5)
        SlideKind.THANKS -> Sheet.Grow(Paper.BLOB2, at = 207f to 780f)
    }

    /** The tickets' burst, its size in the design's pixels: smaller where the lines under the tickets are many. */
    fun ticketBurst(fewLines: Boolean): Float = if (fewLines) 56f else 40f

    /**
     * How far under a spot the shape of [paper] at [size], the piece [id], has its middle, in the design's pixels: its reach,
     * whatever its turn, and as far again as it drifts down at rest. Hung so from a spot 12 dp under the tickets' heading
     * (Spot.UNDER_HEADING), no letter of the heading comes nearer to it than that, in any language and at any text size.
     * Beside the heading's last line, as the mock had the burst, "reconnus à l'oreille" ran into it in French (3 Dec 2026).
     */
    fun under(paper: Paper, size: Float, id: ActorId): Float = PaperShapes.reach(paper) * size + RecapMotion.Rest.drift.getValue(id).ay

    /** The thank-you page's play triangle, high on the left (C): its middle 98 down of the design's 736, 78 across. Its title starts under it. */
    const val THANKS_TRI_Y = 98f
    const val THANKS_TRI_SIZE = 78f

    /**
     * Where a shape of [reach] stands down the page, all in px: at [y], its place, unless the words of what stands beside it
     * ([top] to [bottom], its words ending at [wordsRight]) would come within [air] of it, its drift ([driftX], [driftY])
     * counted; then under those, as far as its reach, its drift and [air] need. The tickets' flower beside their one line:
     * at text size 2.0 the line's words ran under it.
     */
    fun clearOf(x: Float, y: Float, reach: Float, driftX: Float, driftY: Float, air: Float, top: Float, bottom: Float, wordsRight: Float): Float {
        val across = x - reach - driftX < wordsRight + air
        val down = y - reach - driftY < bottom + air && y + reach + driftY > top - air
        return if (across && down) bottom + air + reach + driftY else y
    }

    /**
     * Only on InterTune with its tickets (3 Dec 2026, the mock's A): the flower leaves the middle to them. With one line or
     * none under the tickets it sits low on the right, beside that line, and the pill by the tickets; with more lines, which
     * fill the foot, it goes up by the first ticket's end and the pill is put away. Across, each stands where the mock has it;
     * down, what could meet words is measured: the burst, the triangle and the upper flower hang 12 dp and their own reach
     * under the heading's foot (Spot.UNDER_HEADING, [under]), and the flower beside the one line keeps clear of its words
     * ([clearOf]), at any text size and in any language.
     */
    private fun onlyTickets(fewLines: Boolean) = listOf(
        Poses(
            0f, if (fewLines) mapOf(
                A to pose(Paper.FLOWER, x = TicketsFlower.X, s = TicketsFlower.SIZE, r = 8f, c = listOf(Blue, Sky), k = listOf(1f, 0f), at = Spot.TICKETS_FLOWER),
                B to pose(Paper.BURST, x = 372f, s = ticketBurst(true), c = listOf(Lemon), spin = 60f, at = Spot.UNDER_HEADING, dy = under(Paper.BURST, ticketBurst(true), B)),
                C to pose(Paper.TRI, x = 24f, s = 50f, r = 12f, c = listOf(Ink, Cream), k = listOf(1f, 0.42f), at = Spot.UNDER_HEADING, dy = under(Paper.TRI, 50f, C)),
                D to hide,
                F to pose(Paper.PILL, 416f, 350f, 92f, 28f, listOf(Blue)),
                R to hide,
                Q to hide,
                H to hide,
            ) else mapOf(
                A to pose(Paper.FLOWER, x = 414f, s = 116f, r = 8f, c = listOf(Blue, Sky), k = listOf(1f, 0f), at = Spot.UNDER_HEADING, dy = under(Paper.FLOWER, 116f, A)),
                B to pose(Paper.BURST, x = 380f, s = ticketBurst(false), c = listOf(Lemon), spin = 60f, at = Spot.UNDER_HEADING, dy = under(Paper.BURST, ticketBurst(false), B)),
                C to pose(Paper.TRI, x = 14f, s = 44f, r = 12f, c = listOf(Ink, Cream), k = listOf(1f, 0.42f), at = Spot.UNDER_HEADING, dy = under(Paper.TRI, 44f, C)),
                D to hide,
                F to hide,
                R to hide,
                Q to hide,
                H to hide,
            )
        )
    )

    /** The pieces' places on a slide: the first set at once, any others later. [only]: Only on InterTune's parts, on its slide. */
    fun of(kind: SlideKind, step: Int, only: OnlyPlan? = null): List<Poses> = when (kind) {
        SlideKind.SINCE -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB2, 420f, 744f, 190f, 20f, listOf(Pink, Orange), listOf(1f, 0.56f)),
                    B to pose(Paper.BURST, at = Spot.COVER, dx = 106f, dy = -84f, s = 196f, c = listOf(Lemon, Orange), k = listOf(1f, 0.6f), spin = 64f),
                    C to pose(Paper.TRI, 396f, 372f, 76f, -16f, listOf(Sky)),
                    D to pose(Paper.CIRCLE, 384f, 470f, 40f, c = listOf(Lemon)),
                    F to pose(Paper.PILL, 392f, 150f, 118f, 58f, listOf(Pink)),
                    R to pose(at = Spot.COVER, s = 300f, w = 3f, c = listOf(Cream), o = 0.35f),
                    Q to pose(x = 330f, y = 528f, s = 96f, r = -6f, c = listOf(Lemon)),
                    H to pose(x = 14f, y = 690f, s = 110f, c = listOf(Cream), o = 0.28f),
                )
            )
        )
        // Last year's note: a flower at the foot, a burst behind the title, the paper on its own in the middle.
        SlideKind.NOTE_READ -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.FLOWER, 360f, 640f, 190f, 10f, listOf(Lemon, Cream), listOf(1f, 0.5f), spin = 50f),
                    B to pose(Paper.BURST, 46f, 120f, 60f, c = listOf(Blue), spin = 60f),
                    C to pose(Paper.TRI, 372f, 470f, 60f, 10f, listOf(Ink)),
                    D to pose(Paper.CIRCLE, 380f, 110f, 30f, c = listOf(Lemon)),
                    F to hide,
                    R to hide,
                    Q to hide,
                    H to pose(x = 330f, y = 380f, s = 90f, c = listOf(Ink), o = 0.14f),
                )
            )
        )
        SlideKind.MINUTES -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB, at = Spot.NUMBER, dx = 6f, dy = 6f, s = 300f, r = -10f, c = listOf(Lemon, Orange), k = listOf(1f, 0f)),
                    B to pose(Paper.STAR8, 380f, 248f, 76f, c = listOf(Violet), spin = 56f),
                    C to pose(Paper.TRI, 34f, 700f, 84f, -24f, listOf(Orange, Lemon), listOf(1f, 0.5f)),
                    D to hide,
                    F to pose(Paper.PILL, 384f, 690f, 150f, -24f, listOf(Violet)),
                    R to hide,
                    Q to hide,
                    H to pose(x = 24f, y = 322f, s = 96f, c = listOf(Ink), o = 0.22f),
                )
            )
        )
        // The seasons' pieces at the corners and the edges, clear of the months and the rows: summer's sun low on the right,
        // winter's flake at the foot, autumn's orange on the left.
        SlideKind.SEASONS -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.CIRCLE, 426f, 664f, 150f, c = listOf(Lemon, Sun), k = listOf(1f, 0.66f)),
                    B to pose(Paper.STAR6, 34f, 690f, 56f, c = listOf(Cream), spin = 60f),
                    C to hide,
                    D to hide,
                    F to pose(Paper.PILL, -22f, 556f, 118f, -36f, listOf(Orange)),
                    R to hide,
                    Q to hide,
                    H to hide,
                )
            )
        )
        // The night: a full moon and two stars at the top, a cloud at the side, the morning's sun by its note at the foot.
        SlideKind.NIGHT -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.CIRCLE, 356f, 150f, 104f, c = listOf(Cream)),
                    B to pose(Paper.STAR4, 272f, 96f, 30f, c = listOf(Lemon), spin = 50f),
                    C to pose(Paper.STAR4, 398f, 318f, 22f, 20f, listOf(Cream)),
                    D to pose(Paper.CIRCLE, 384f, 566f, 70f, c = listOf(Sun, Orange), k = listOf(1f, 0.62f)),
                    F to pose(Paper.PILL, -10f, 430f, 110f, 8f, listOf(Sky)),
                    R to hide,
                    Q to hide,
                    H to pose(x = 360f, y = 520f, s = 100f, c = listOf(Cream), o = 0.24f),
                )
            )
        )
        // The week: a burst behind its count, the rest round the edges, clear of the days and the line under them.
        SlideKind.WEEK -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BURST, at = Spot.WEEK, dx = -24f, dy = 16f, s = 176f, r = -6f, c = listOf(Lemon, Orange), k = listOf(1f, 0.55f), spin = 70f),
                    B to pose(Paper.STAR6, 396f, 712f, 46f, c = listOf(Lemon), spin = 50f),
                    C to hide,
                    D to pose(Paper.CIRCLE, 392f, 98f, 28f, c = listOf(Plum)),
                    F to pose(Paper.PILL, -14f, 700f, 104f, 50f, listOf(Plum)),
                    R to hide,
                    Q to hide,
                    H to hide,
                )
            )
        )
        SlideKind.HOUR -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.DOME, 207f, 820f, 560f, c = listOf(Plum, Pink, Lemon), k = listOf(1f, 0.78f, 0.56f)),
                    B to pose(Paper.STAR4, 390f, 262f, 52f, c = listOf(Cream), spin = 48f),
                    C to pose(Paper.TRI, 38f, 504f, 62f, 22f, listOf(Plum)),
                    // The sun inside the dial and the ring round it, the design's 128 and 300 to the dial's 320, whatever size the dial is drawn.
                    D to pose(Paper.CIRCLE, at = Spot.DIAL, s = 128f, fit = 128f / 320f, c = listOf(Lemon, Sun), k = listOf(1f, 0.74f)),
                    F to pose(Paper.PILL, 400f, 420f, 120f, 36f, listOf(Pink)),
                    R to pose(at = Spot.DIAL, s = 300f, fit = 300f / 320f, w = 2.5f, c = listOf(Ink), o = 0.3f),
                    Q to hide,
                    H to pose(x = 36f, y = 420f, s = 96f, c = listOf(Plum), o = 0.3f),
                )
            )
        )
        SlideKind.STREAK -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.SQUARE, 316f, 176f, 178f, 12f, listOf(Violet, Plum, Lemon), listOf(1f, 0.66f, 0.3f)),
                    B to pose(Paper.STAR6, 34f, 690f, 70f, c = listOf(Lemon), spin = 52f),
                    C to pose(Paper.TRI, 390f, 694f, 84f, -36f, listOf(Blue)),
                    D to pose(Paper.CIRCLE, 236f, 112f, 40f, c = listOf(Lemon)),
                    F to pose(Paper.PILL, -6f, 342f, 110f, -64f, listOf(Violet)),
                    R to pose(x = 316f, y = 176f, s = 250f, w = 3f, c = listOf(Ink), o = 0.4f),
                    Q to pose(x = 376f, y = 300f, s = 70f, r = 70f, c = listOf(Violet)),
                    H to pose(x = 392f, y = 470f, s = 92f, c = listOf(Ink), o = 0.2f),
                )
            )
        )
        SlideKind.ARTISTS -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB, at = Spot.FACE, dx = -6f, dy = 16f, s = 196f, r = 30f, c = listOf(Pink, Lemon), k = listOf(1f, 0f)),
                    B to pose(Paper.STAR8, 384f, 98f, 60f, c = listOf(Lemon), spin = 50f),
                    C to pose(Paper.TRI, 396f, 548f, 84f, 18f, listOf(Sky)),
                    D to pose(Paper.CIRCLE, 30f, 640f, 58f, c = listOf(Orange)),
                    F to pose(Paper.PILL, 416f, 236f, 120f, -38f, listOf(Violet)),
                    R to pose(x = 384f, y = 98f, s = 96f, w = 3f, c = listOf(Lemon), o = 0.7f),
                    Q to pose(x = 312f, y = 312f, s = 74f, r = -4f, c = listOf(Pink), o = 0f),
                    H to pose(x = 392f, y = 690f, s = 104f, c = listOf(Cream), o = 0.2f),
                )
            )
        )
        SlideKind.ONLY_HERE -> if (only?.top == OnlyTop.TICKETS) onlyTickets(fewLines = only.lines.size <= 1) else listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.FLOWER, at = Spot.FOUND, dx = -4f, dy = -10f, s = 206f, r = 8f, c = listOf(Cream, Lemon), k = listOf(1f, 0f)),
                    B to pose(Paper.BURST, 398f, 196f, 62f, c = listOf(Blue), spin = 60f),
                    C to pose(Paper.TRI, 380f, 88f, 62f, 0f, listOf(Ink, Cream), listOf(1f, 0.42f)),
                    D to hide,
                    F to pose(Paper.PILL, 410f, 610f, 110f, 28f, listOf(Blue)),
                    R to hide,
                    Q to hide,
                    H to hide,
                )
            )
        )
        SlideKind.WHERE_FROM -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB2, at = Spot.FROM, dx = -6f, dy = 6f, s = 230f, r = -8f, c = listOf(Lemon, Cream), k = listOf(1f, 0.5f), spin = 70f),
                    B to pose(Paper.STAR6, 392f, 300f, 46f, c = listOf(Plum), spin = 50f),
                    C to pose(Paper.TRI, 30f, 120f, 54f, 30f, listOf(Ink)),
                    D to pose(Paper.CIRCLE, 386f, 92f, 30f, c = listOf(Blue)),
                    F to pose(Paper.PILL, 404f, 640f, 104f, -24f, listOf(Plum)),
                    R to hide,
                    Q to hide,
                    H to pose(x = 28f, y = 660f, s = 90f, c = listOf(Ink), o = 0.14f),
                )
            )
        )
        SlideKind.SKIPPED -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB2, at = Spot.SKIP, s = 330f, r = -12f, c = listOf(Tomato, Orange), k = listOf(1f, 0.55f), spin = 80f),
                    B to pose(Paper.STAR6, 388f, 352f, 48f, c = listOf(Sky), spin = 50f),
                    C to pose(Paper.TRI, 372f, 470f, 66f, 90f, listOf(Ink)),
                    D to pose(Paper.CIRCLE, 376f, 96f, 34f, c = listOf(Tomato)),
                    F to pose(Paper.PILL, 26f, 128f, 92f, 40f, listOf(Sky)),
                    R to pose(at = Spot.SKIP, s = 300f, w = 3f, c = listOf(Ink), o = 0.28f),
                    Q to hide,
                    H to pose(x = 384f, y = 650f, s = 96f, c = listOf(Ink), o = 0.16f),
                )
            )
        )
        // The one you came back to: a blob and a ring behind its cover, the app's play triangle turned back the way it came.
        SlideKind.CAME_BACK -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB, at = Spot.BACK, dy = 6f, s = 250f, r = -10f, c = listOf(Lemon, Cream), k = listOf(1f, 0.5f)),
                    B to pose(Paper.STAR8, 40f, 118f, 44f, c = listOf(Violet), spin = 50f),
                    C to pose(Paper.TRI, 388f, 436f, 64f, 180f, listOf(Plum)),
                    D to pose(Paper.CIRCLE, 382f, 110f, 28f, c = listOf(Lemon)),
                    F to pose(Paper.PILL, -14f, 700f, 96f, -30f, listOf(Violet)),
                    R to pose(at = Spot.BACK, s = 250f, w = 3f, c = listOf(Ink), o = 0.3f),
                    Q to hide,
                    H to hide,
                )
            )
        )
        SlideKind.COUNTDOWN -> {
            val st = COUNTDOWN_COLOURS[step.coerceIn(0, COUNTDOWN_COLOURS.lastIndex)]
            listOf(
                Poses(
                    0f, mapOf(
                        A to pose(if (step % 2 == 1) Paper.BLOB2 else Paper.BLOB, at = Spot.NUMERAL, dx = 8f, dy = 14f, s = 210f, r = step * 40f, c = st.blob, k = listOf(1f, 0.6f)),
                        B to pose(if (step % 2 == 1) Paper.STAR6 else Paper.STAR8, 380f, 90f, 66f, c = listOf(st.star), spin = 54f),
                        C to pose(Paper.TRI, 396f, 330f, 64f, 20f + step * 30f, listOf(st.bits)),
                        D to pose(Paper.CIRCLE, 196f, 96f, 30f, c = listOf(st.bits)),
                        F to pose(Paper.PILL, 404f, 704f, 100f, -30f + step * 8f, listOf(st.pill)),
                        R to pose(at = Spot.STAGE, s = 236f, w = 3f, c = listOf(Ink), o = 0.35f),
                        Q to hide,
                        H to hide,
                    )
                )
            )
        }
        SlideKind.NUMBER_ONE -> {
            val cols = listOf(Lemon, Pink, Blue)
            // Placed round the cover, which the design has at (207, 237): the pieces draw in towards it.
            listOf(
                Poses(
                    0f, mapOf(
                        A to pose(Paper.BURST, at = Spot.HERO, s = 70f, c = cols, k = listOf(1f, 0.78f, 0.56f)),
                        B to pose(Paper.STAR8, at = Spot.HERO, dx = -87f, dy = -15f, s = 30f, c = listOf(Pink)),
                        C to pose(Paper.TRI, at = Spot.HERO, dx = 87f, dy = -15f, s = 30f, r = 0f, c = listOf(Sky)),
                        D to pose(Paper.CIRCLE, at = Spot.HERO, dy = -97f, s = 22f, c = listOf(Lemon)),
                        F to pose(Paper.PILL, at = Spot.HERO, dy = 67f, s = 40f, r = 0f, c = listOf(Violet)),
                        R to pose(at = Spot.HERO, s = 120f, w = 3f, c = listOf(Cream), o = 0.5f),
                        Q to hide,
                        H to pose(at = Spot.HERO, s = 160f, c = listOf(Cream), o = 0.18f),
                    )
                ),
                // The wind-up, one breath in: the burst grows and turns back against the way it will
                // go, the little pieces draw in towards it, and it all holds for a moment.
                Poses(
                    0.3f, mapOf(
                        A to pose(Paper.BURST, at = Spot.HERO, s = 172f, dr = -40f, c = cols, k = listOf(1f, 0.78f, 0.56f)),
                        B to pose(Paper.STAR8, at = Spot.HERO, dx = -61f, dy = -7f, s = 26f, dr = 25f, c = listOf(Pink)),
                        C to pose(Paper.TRI, at = Spot.HERO, dx = 61f, dy = -7f, s = 26f, dr = -20f, c = listOf(Sky)),
                        D to pose(Paper.CIRCLE, at = Spot.HERO, dy = -71f, s = 18f, c = listOf(Lemon)),
                        F to pose(Paper.PILL, at = Spot.HERO, dy = 49f, s = 34f, dr = 20f, c = listOf(Violet)),
                        R to pose(at = Spot.HERO, s = 150f, w = 3f, c = listOf(Cream), o = 0.6f),
                        Q to hide,
                        H to pose(at = Spot.HERO, s = 196f, c = listOf(Cream), o = 0.2f),
                    ),
                    mt = 1250, me = CubicBezierEasing(0.45f, 0f, 0.4f, 1f), stagger = 0,
                ),
                // The drop, with the cover: all of it let go at once. The burst opens past its size and
                // settles behind the cover, the pieces fly out to their places turning as they go, the
                // ring runs out and fades. Then everything rests; the burst turns about once a minute.
                Poses(
                    3f, mapOf(
                        A to pose(Paper.BURST, at = Spot.HERO, dy = -6f, s = 326f, dr = 75f, c = cols, k = listOf(1f, 0.8f, 0.62f), spin = 70f, me = RecapMotion.Bouncy, mt = 1300),
                        B to pose(Paper.STAR8, 34f, 330f, 46f, c = listOf(Pink), spin = 50f),
                        C to pose(Paper.TRI, 372f, 476f, 70f, 22f, listOf(Sky)),
                        D to pose(Paper.CIRCLE, 378f, 92f, 36f, c = listOf(Lemon)),
                        F to pose(Paper.PILL, 24f, 120f, 96f, 44f, listOf(Violet)),
                        R to pose(at = Spot.HERO, s = 760f, w = 2f, c = listOf(Cream), o = 0f, mt = 950, me = CubicBezierEasing(0.15f, 0.7f, 0.3f, 1f)),
                        Q to hide,
                        H to pose(x = 380f, y = 640f, s = 96f, c = listOf(Cream), o = 0.14f),
                    ),
                    mt = 1200, stagger = 28,
                ),
            )
        }
        SlideKind.CARD -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB, 58f, 196f, 230f, 40f, listOf(Blue, Sky), listOf(1f, 0.56f)),
                    B to pose(Paper.BURST, 360f, 560f, 150f, c = listOf(Lemon, Orange), k = listOf(1f, 0.6f), spin = 64f),
                    C to pose(Paper.TRI, 380f, 140f, 92f, -22f, listOf(Pink)),
                    D to pose(Paper.CIRCLE, 36f, 520f, 58f, c = listOf(Red)),
                    F to pose(Paper.PILL, 60f, 680f, 150f, -16f, listOf(Mint)),
                    R to pose(x = 360f, y = 560f, s = 200f, w = 3f, c = listOf(Ink), o = 0.35f),
                    Q to pose(x = 340f, y = 74f, s = 80f, r = 6f, c = listOf(Violet)),
                    H to pose(x = 40f, y = 330f, s = 100f, c = listOf(Ink), o = 0.16f),
                )
            )
        )
        // The note to next year's you: the shapes keep to the edges, clear of the paper and the keyboard.
        SlideKind.NOTE_WRITE -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB, 380f, 120f, 170f, 20f, listOf(Sky, Cream), listOf(1f, 0.5f), spin = 60f),
                    B to pose(Paper.STAR6, 40f, 640f, 52f, c = listOf(Plum), spin = 40f),
                    C to pose(Paper.TRI, 372f, 600f, 60f, 70f, listOf(Ink)),
                    D to pose(Paper.CIRCLE, 30f, 150f, 28f, c = listOf(Tomato)),
                    F to pose(Paper.PILL, 410f, 380f, 96f, 30f, listOf(Plum)),
                    R to hide,
                    Q to hide,
                    H to pose(x = 300f, y = 700f, s = 90f, c = listOf(Ink), o = 0.14f),
                )
            )
        )
        SlideKind.THANKS -> listOf(
            Poses(
                0f, mapOf(
                    A to pose(Paper.BLOB2, 350f, 2f, 296f, -20f, listOf(Pink, Orange, Lemon), listOf(1f, 0.72f, 0.44f)),
                    // By the card (ThanksPieces): placed on the design's 736, at text size 2.0 on a small phone the burst
                    // covered the see-you line and the squiggle the words' last line (4 Dec 2026).
                    B to pose(Paper.BURST, s = ThanksPieces.BURST, c = listOf(Lemon), spin = 60f, at = Spot.THANKS_BURST, fit = 1f),
                    C to pose(Paper.TRI, 42f, THANKS_TRI_Y, THANKS_TRI_SIZE, 16f, listOf(Cream, Ink), listOf(1f, 0.44f)),
                    D to hide,
                    F to pose(Paper.PILL, 400f, 690f, 140f, -20f, listOf(Blue)),
                    R to hide,
                    Q to pose(s = ThanksPieces.SQUIGGLE, r = -8f, c = listOf(Lemon), at = Spot.THANKS_SQUIGGLE, fit = 1f),
                    H to pose(x = 24f, y = 410f, s = 96f, c = listOf(Ink), o = 0.18f),
                )
            )
        )
    }
}
