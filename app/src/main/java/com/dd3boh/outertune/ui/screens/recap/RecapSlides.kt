/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.dd3boh.outertune.recap.Recaps
import com.dd3boh.outertune.recap.WhereFrom
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dd3boh.outertune.R
import com.dd3boh.outertune.recap.AutoFinds
import com.dd3boh.outertune.recap.CountdownLine
import com.dd3boh.outertune.recap.RecapShown
import com.dd3boh.outertune.recap.RecapStory
import com.dd3boh.outertune.recap.Recognitions
import com.dd3boh.outertune.ui.utils.readingDirection
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What a page is drawn from: the year, its words, its colours, and the stage it is on, whose
 * clock its parts read to arrive (RecapMotion's Modifier.enter) and whose shapes sit on its spots.
 */
internal class SlideScope(
    val shown: RecapShown,
    val words: RecapWords,
    val covers: RecapCovers,
    val paper: SlidePaper,
    val stage: RecapStage,
    val page: PageState,
) {
    val still: Boolean get() = stage.still
    val visit: Int get() = page.visit

    /** Pixels for one of the design's: how far things travel as they arrive. */
    val unit: Float get() = stage.unit

    /**
     * How long the page has been up, in ms of the story's clock, up to [ARRIVED_MS]: by then every
     * part has arrived and rests, so what reads it is not drawn again for each frame. Read in
     * drawing only.
     */
    private val sinceUp = derivedStateOf { (stage.clock.now - page.start).coerceAtMost(ARRIVED_MS) }
    fun elapsed(): Float = sinceUp.value.toFloat()

    /** A part that begins at step [at] and takes [ms] to arrive: the page has settled once every part has. */
    fun arrives(at: Float, ms: Int) = stage.arrives(page.visit, (at * RecapMotion.STEP_MS).toLong() + ms)

    /** How long ago the page began to go, 0 while it is on. */
    fun leftFor(): Float {
        stage.leaving?.let { if (it.page.visit == page.visit) return (stage.clock.now - it.since).toFloat().coerceAtLeast(0.01f) }
        if (page.at == 0 && stage.startGoing >= 0) return (stage.clock.now - stage.startGoing).toFloat().coerceAtLeast(0.01f)
        return 0f
    }

    companion object {
        /** Everything on a page has arrived this long after it came up: the latest, Only on InterTune's last line, by about 4 s. */
        const val ARRIVED_MS = 7_000L
    }
}

/**
 * The room a slide has, in the dp it is drawn in (RecapFit): a short one is a phone on its side or large text. [tallFrom] grows
 * with the text size. [fewer]: how many steps fewer a slide that measures itself shows, as it would not fit even at the floor
 * (RecapFit.fitFewer): 0 where all of it fits. [measuring]: laid out only to find how tall it is at least, nothing spread out
 * (what grows into the room left, as the hour's sun, stands at its least). [spare]: the room that measure left over at the size
 * the slide is drawn, which what grows into it may take; 0 where it is not measured, below 0 where it runs past its room.
 */
internal class SlideRoom(
    val width: Dp,
    val height: Dp,
    private val tallFrom: Dp = 540.dp,
    val fewer: Int = 0,
    val measuring: Boolean = false,
    val spare: Dp = 0.dp,
) {
    val tall: Boolean get() = height >= tallFrom
}

/**
 * The Recap on a phone smaller than the one it is laid out for: drawn that much smaller, as the
 * design is zoomed to fill a small phone, rather than cut or made to scroll. Only on a screen held
 * upright, never below [LEAST], and large text never below its usual size; whatever still does not
 * fit (a phone on its side, very large text) scrolls (SlideColumn) or stands one under another
 * (RecapStart).
 */
internal object RecapFit {
    /** The room a slide is laid out for, between the bars at the top and the song at the foot. */
    val ROOM = 600.dp

    /** The start screen is laid out for the design's whole phone, 736 high. */
    val START = 736.dp

    /** Never drawn smaller than this. */
    const val LEAST = 0.7f

    /**
     * What stands under the year's card, top to bottom: its gap, Share this, Save as a playlist,
     * and, where the second choice (the copy on YouTube Music) may appear, its line. Their heights
     * and gaps, kept here so that the card is drawn as large as what is under it leaves room for.
     */
    val PILL = 46.dp
    val CARD_TOP = 2.dp
    val SHARE_GAP = 18.dp
    val SAVE_GAP = 8.dp
    val COPY_GAP = 6.dp
    val COPY = 34.dp

    /** Air kept under the lowest of them, as there was under Share this alone. */
    val CARD_AIR = 18.dp

    /** What the year's card leaves under itself for its buttons: [copy] when the copy on YouTube Music may be offered. */
    fun belowCard(copy: Boolean): Dp =
        CARD_TOP + SHARE_GAP + PILL + SAVE_GAP + PILL + CARD_AIR + if (copy) COPY_GAP + COPY else 0.dp

    /** The year's card is never smaller than this: on a phone on its side its buttons left it a thumbnail. There the slide scrolls. */
    val CARD_LEAST = 200.dp

    /** The year's card: 300 dp across at most, in the 9 to 16 of the picture shared, with its buttons beneath it in what room there is. */
    fun cardWidth(roomWidth: Dp, roomHeight: Dp, copy: Boolean): Dp =
        minOf(300.dp, roomWidth, maxOf(CARD_LEAST, (roomHeight - belowCard(copy)) * (9f / 16f)))

    /** The song's bar: its height, the line each of its two texts has, and how many times larger than usual they can be in it. */
    val BAR = 52.dp
    val BAR_LINE = 24.dp
    const val BAR_MOST = 1.5f

    /**
     * How large, in dp, text of [size] is drawn in a place that can't grow with it: as large as the
     * phone's text size makes it ([asked], in dp), up to [most] times its usual size.
     */
    fun textSize(size: Float, asked: Float, most: Float): Float = min(asked, size * most)

    /** The height of a line in em, for a line [line] dp high under text drawn at [size] dp. */
    fun lineEm(line: Float, size: Float): Float = line / size

    /** How much smaller to draw what needs [need] of height in a space of [width] by [height]: 1 where it fits. */
    fun zoom(width: Dp, height: Dp, need: Dp, fontScale: Float): Float {
        if (width >= height || height >= need) return 1f
        // Larger text than usual is made smaller only as far as its usual size.
        val least = if (fontScale > 1f) maxOf(LEAST, 1f / fontScale) else LEAST
        return (height / need).coerceIn(least, 1f)
    }

    /**
     * How much smaller still to draw a slide that, drawn at [zoom], needs [need] px of height where [room] px are there:
     * just enough for all of it to fit, and no smaller than [zoom] allows (held upright only, never below the floor, large
     * text never below its usual size); what still does not fit scrolls. For a slide that measures itself (SlideColumn's
     * fitContent): on a phone 360 dp wide a full year's Only on InterTune had its last line cut by the screen's edge.
     */
    fun fit(zoom: Float, upright: Boolean, room: Float, need: Float, fontScale: Float): Float {
        if (!upright || need <= room || need <= 0f) return zoom
        val least = if (fontScale > 1f) maxOf(LEAST, 1f / fontScale) else LEAST
        return maxOf(minOf(least, zoom), zoom * room / need)
    }

    /**
     * How many steps fewer a slide shows, [fewest] at most, and how much smaller it is drawn (fit), for all of it to fit
     * [room] px: the first step that fits, measured by [need] at the size it is drawn (settle), once drawn as small as fit
     * allows. Each step costs something the slide shows, so it is taken only where the floor would leave the slide
     * scrolling. Never on its side, where the slide scrolls whatever it leaves out. In French at text size 2.0 on a phone
     * 360 dp wide, a full year's Only on InterTune ran half a line under the song's bar with three tickets; with two, all of
     * it shows (his answer of 3 Dec 2026: "one ticket fewer", never a lower floor). [slack], px at zoom 1: how far a slide
     * may run past its room with nothing seen cut, its last gap ([SLACK]).
     */
    fun fitFewer(zoom: Float, upright: Boolean, room: Float, fontScale: Float, fewest: Int, slack: Float, need: (fewer: Int, at: Float) -> Float): Pair<Int, Float> {
        val last = maxOf(0, fewest)
        for (fewer in 0..last) {
            val drawn = fit(zoom, upright, room, need(fewer, zoom), fontScale)
            if (!upright) return fewer to drawn
            // Drawn smaller, a slide is wider in its own dp and its words wrap less than measured at [zoom]: measured at the
            // size it is drawn, all of it may fit after all. English at 2.0 on a 360 dp phone did, with three tickets, ran
            // past its room only by its last gap, and lost one where the measure said it would not fit (3 Dec 2026).
            val settled = settle(drawn, zoom, room, fontScale, slack) { need(fewer, it) }
            if (fewer == last || need(fewer, settled) <= room + slack * settled) return fewer to settled
        }
        return 0 to zoom // not reached: the last step returns
    }

    /**
     * [drawn], made smaller from [zoom] to fit, measured again at that size ([need]) and made smaller again while it still
     * runs past its room (its last gap, [slack] px at zoom 1, aside), up to [SETTLE_ROUNDS] times, never below the floor.
     * Drawn smaller, a slide is laid out in a taller and wider room, where what is sized from the room grows (the first
     * song's cover, the minutes' chart, the week's bars, the number one's cover), so one measure more fell short: at text
     * size 1.0 to 2.0 on a phone 360 dp wide, five slides drawn after one ran a few dp past the screen, a last line cut at
     * its foot (4 Dec 2026).
     */
    private fun settle(drawn: Float, zoom: Float, room: Float, fontScale: Float, slack: Float, need: (at: Float) -> Float): Float {
        if (drawn >= zoom) return drawn
        var at = drawn
        repeat(SETTLE_ROUNDS) {
            val tall = need(at)
            val most = room + slack * at
            if (tall <= most) return at
            // Aimed as far under its room as it ran past it, a hundredth of the room at most: what grows as the slide is drawn
            // smaller takes back part of each round, and aimed at the room itself it came a few px short round after round.
            val smaller = fit(at, true, most - minOf(tall - most, most * SETTLE_UNDER), tall, fontScale)
            if (smaller >= at) return at // at the floor: it scrolls
            at = smaller
        }
        return at
    }

    /** How many times at most a slide drawn smaller is measured again (settle), and how far under its room each round aims at most. */
    const val SETTLE_ROUNDS = 4
    const val SETTLE_UNDER = 0.01f

    /** How far a slide may run past its room and nothing seen be cut: its last gap, Grow's least (8 dp, a tall room's). */
    val SLACK = 8.dp
}

/**
 * [content] drawn [zoom] times its size: every dp and sp it lays out in, while the pixels round it
 * stay as they are. Always through the same provider, so a zoom that changes (the keyboard opening
 * under the note to next year's you) keeps what is on the slide, the field being typed in included.
 */
@Composable
internal fun Zoomed(zoom: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides if (zoom >= 1f) density else Density(density.density * zoom, density.fontScale), content = content)
}

/** The Recap's type, as the design sets it: a heavy condensed face for what is shouted, the phone's own for the rest. */
internal object RecapType {
    private val display = RecapFaces.Display
    val kick = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 1.3.em, letterSpacing = 0.005.em)
    val h1 = TextStyle(fontFamily = display, fontWeight = FontWeight.Black, fontSize = 46.sp, lineHeight = 0.98.em, letterSpacing = (-0.005).em)
    val h2 = h1.copy(fontSize = 34.sp, lineHeight = 1.em)
    val song = h1.copy(fontSize = 40.sp, lineHeight = 1.em)
    val giant = TextStyle(fontFamily = display, fontWeight = FontWeight.Black, fontSize = 160.sp, lineHeight = 1.em, letterSpacing = (-0.01).em, fontFeatureSettings = "tnum, lnum")
    val unit = TextStyle(fontFamily = display, fontWeight = FontWeight.Black, fontSize = 32.sp, lineHeight = 1.em)
    val line = TextStyle(fontSize = 16.5.sp, lineHeight = 1.42.em)
    val quiet = TextStyle(fontSize = 14.5.sp, lineHeight = 1.42.em)
    val tag = TextStyle(fontFamily = display, fontWeight = FontWeight.Black, fontSize = 17.sp, lineHeight = 1.em)
    val button = TextStyle(fontFamily = display, fontWeight = FontWeight.Black, fontSize = 19.sp, lineHeight = 1.em)
}

/** The size of a text in a place that can't grow with the phone's text size (RecapFit.textSize): never more than [most] times [size]. */
@Composable
internal fun fitted(size: Float, most: Float = 1f): TextUnit =
    with(LocalDensity.current) { fittedDp(size, most).dp.toSp() }

/**
 * A line [height] high for a text of fitted([size], [most]), whatever the phone's text size. In em:
 * since Android 14 larger text doesn't grow in a straight line, and there Compose makes a line height
 * in sp so many times the text's size. 24 dp written in sp was 28 dp at a text size of 1.5.
 */
@Composable
internal fun fittedLine(height: Dp, size: Float, most: Float = 1f): TextUnit = RecapFit.lineEm(height.value, fittedDp(size, most)).em

@Composable
private fun fittedDp(size: Float, most: Float): Float =
    with(LocalDensity.current) { RecapFit.textSize(size, size.sp.toDp().value, most) }

/** A tap on a button of a slide: its own, never also a tap on the story behind it. */
internal fun Modifier.recapClick(onClick: () -> Unit): Modifier = clickable(onClick = onClick)

/** Words in a button of fixed height, in the middle of it. */
internal fun Modifier.wrapCentre(): Modifier = wrapContentHeight(Alignment.CenterVertically)

/**
 * A slide's column: clear of the bars at the top and of the song at the foot. On a phone held
 * upright with less room than [RecapFit.ROOM], drawn smaller to fit (RecapFit). It fills its room
 * when it fits, its gaps ([Grow]) sharing out what is spare, and scrolls where it does not. A slide
 * that measures itself ([fitContent]) may show up to [fewest] steps fewer (SlideRoom.fewer) where
 * even the floor would leave it scrolling; [slack]: how far past its room it may run with nothing
 * seen cut (a last gap left blank, RecapFit.SLACK).
 */
@Composable
internal fun SlideColumn(fitContent: Boolean = false, fewest: Int = 0, slack: Dp = 0.dp, content: @Composable ColumnScope.(SlideRoom) -> Unit) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = SLIDE_TOP, bottom = 76.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val fontScale = LocalDensity.current.fontScale
        val zoom = RecapFit.zoom(maxWidth, maxHeight, RecapFit.ROOM, fontScale)
        if (fitContent) {
            FittedSlide(zoom, maxWidth, maxHeight, fontScale, fewest, slack, content)
            return@BoxWithConstraints
        }
        val width = maxWidth / zoom
        val height = maxHeight / zoom
        Zoomed(zoom) {
            val room = SlideRoom(minOf(width, 480.dp) - 48.dp, height, 540.dp * maxOf(1f, fontScale))
            val scroll = rememberScrollState()
            Column(
                Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    // Only a slide taller than its room answers a drag: one that fits never stretches.
                    .verticalScroll(scroll, enabled = scroll.maxValue > 0)
                    .heightIn(min = height)
                    .padding(horizontal = 24.dp)
            ) { content(room) }
        }
    }
}

/** Where a slide's column starts under the top of the story's room (the bars and the buttons over it). */
internal val SLIDE_TOP = 62.dp

/** What a slide measured itself to need, for the room it was measured in. */
private class Measured {
    var room: Pair<Int, Int>? = null
    var zoom = 1f
    var fewer = 0
    var spare = 0.dp
}

/**
 * A slide that measures itself (SlideColumn's fitContent): laid out once with nothing spread out, to find how tall it is,
 * then drawn as much smaller as that needs to fit its room (RecapFit.fit), once for each size of room. Where even the floor
 * is not enough it is measured again showing a step fewer, [fewest] at most (RecapFit.fitFewer); where that is not enough
 * either, it scrolls, as every slide does.
 */
@Composable
private fun FittedSlide(zoom: Float, maxWidth: Dp, maxHeight: Dp, fontScale: Float, fewest: Int, slack: Dp, content: @Composable ColumnScope.(SlideRoom) -> Unit) {
    val measured = remember { Measured() }
    SubcomposeLayout(Modifier.fillMaxSize()) { constraints ->
        val room = constraints.maxWidth to constraints.maxHeight
        if (measured.room != room) {
            // Each step and size measured once: a slot is composed once in a pass.
            val heights = HashMap<String, Float>()
            val need = { step: Int, at: Float ->
                heights.getOrPut("$step@$at") {
                    subcompose("need$step@$at") { SlideBody(at, maxWidth, maxHeight, fontScale, measuring = true, step, 0.dp, content) }
                        .maxOfOrNull { it.measure(Constraints(maxWidth = constraints.maxWidth)).height }?.toFloat() ?: 0f
                }
            }
            val (fewer, drawn) = RecapFit.fitFewer(zoom, maxWidth < maxHeight, constraints.maxHeight.toFloat(), fontScale, fewest, slack.toPx(), need)
            measured.zoom = drawn
            measured.fewer = fewer
            // What is left of the room with all of it there, in the dp it is drawn in.
            measured.spare = ((constraints.maxHeight - need(fewer, drawn)) / drawn).toDp()
            measured.room = room
        }
        val body = subcompose("body") { SlideBody(measured.zoom, maxWidth, maxHeight, fontScale, measuring = false, measured.fewer, measured.spare, content) }
            .map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) { body.forEach { it.place(0, 0) } }
    }
}

/**
 * A slide's column drawn [zoom] times its size in a room of [maxWidth] by [maxHeight], showing [fewer] steps fewer
 * (SlideRoom.fewer), with [spare] left over (SlideRoom.spare); [measuring], only to find its height: nothing spread out,
 * nothing scrolls.
 */
@Composable
private fun SlideBody(zoom: Float, maxWidth: Dp, maxHeight: Dp, fontScale: Float, measuring: Boolean, fewer: Int, spare: Dp, content: @Composable ColumnScope.(SlideRoom) -> Unit) {
    val width = maxWidth / zoom
    val height = maxHeight / zoom
    Zoomed(zoom) {
        val room = SlideRoom(minOf(width, 480.dp) - 48.dp, height, 540.dp * maxOf(1f, fontScale), fewer, measuring, spare)
        val scroll = rememberScrollState()
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .then(if (measuring) Modifier else Modifier.verticalScroll(scroll, enabled = scroll.maxValue > 0).heightIn(min = height))
                    .padding(horizontal = 24.dp)
            ) { content(room) }
        }
    }
}

/**
 * The design's flexible gap: whatever room is spare, and never less than a small fixed one (larger where the slide is short).
 * Gaps of other [weight]s share the spare room in those parts.
 */
@Composable
internal fun ColumnScope.Grow(room: SlideRoom, weight: Float = 1f) {
    Spacer(Modifier.height(if (room.tall) 8.dp else 18.dp))
    Spacer(Modifier.weight(weight))
}

@Composable
internal fun Kick(text: String, s: SlideScope, at: Float = 0.7f, modifier: Modifier = Modifier) {
    Text(text, style = RecapType.kick, color = s.paper.ink2, modifier = Modifier.padding(bottom = 6.dp).then(modifier).enter(s, Entrance.UP, at))
}

/** [template] with %1$s cut out: what comes before it and after it. */
internal fun around(template: String): Pair<String, String> {
    val i = template.indexOf(MARK)
    return if (i < 0) template to "" else template.substring(0, i) to template.substring(i + MARK.length)
}

internal const val MARK = "⁣"

/**
 * The way [Words] puts its words one after another: the way the sentence reads, whatever the app's own direction is.
 * The sentence's own words say it, and what is on its strip only when they have no letter (a song's title is in its own
 * language). In the English app the words of an Arabic or a Hebrew title came out in the opposite order, and in an Arabic
 * app so did the words of every English heading ("on started you Since", 1 Dec 2026).
 */
internal fun wordsDirection(text: String, strip: String?, after: String, app: LayoutDirection): LayoutDirection =
    readingDirection("$text $after", readingDirection(strip.orEmpty(), app))

/**
 * Words that rise out of their own line one after another, from step [at], [step] steps apart;
 * [strip], when given, sits among them on a strip of the slide's accent, slapped on at [stripAt].
 * Very long words wrap within their own line. Given a name, [behind], confetti passes behind
 * them, each word kept clear as it rises (Modifier.overConfetti).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Words(
    text: String,
    s: SlideScope,
    at: Float,
    style: TextStyle,
    colour: Color,
    modifier: Modifier = Modifier,
    step: Float = 0.22f,
    strip: String? = null,
    after: String = "",
    stripAt: Float = at + 0.9f,
    stripTurn: Float = -2.5f,
    behind: String? = null,
) {
    val before = text.split(' ').filter { it.isNotEmpty() }
    val later = after.split(' ').filter { it.isNotEmpty() }
    val gap = with(LocalDensity.current) { wordGap(style) }
    fun clear(i: Int, from: Float) = if (behind == null) Modifier else Modifier.overConfetti(s, "$behind/$i", from)
    // It only puts the words in order. The lines stay on the app's side of the page, over the lines under them, and what
    // is on the strip (a date, a song's title) is written as it is anywhere else in the app: with this direction on it too,
    // an Arabic date under an English heading came out the other way round, on the other side (RC2, 1 Dec 2026).
    val app = LocalLayoutDirection.current
    val reads = wordsDirection(text, strip, after, app)
    CompositionLocalProvider(LocalLayoutDirection provides reads) {
        FlowRow(
            modifier.clearAndSetSemantics { contentDescription = listOfNotNull(text, strip, after).filter { it.isNotBlank() }.joinToString(" ") },
            horizontalArrangement = Arrangement.spacedBy(gap, if (reads == app) Alignment.Start else Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            before.forEachIndexed { i, word -> RisingWord(word, s, at + i * step, style, colour, clear(i, at + i * step)) }
            if (strip != null) CompositionLocalProvider(LocalLayoutDirection provides app) { Strip(strip, s, stripAt, stripTurn, style) }
            later.forEachIndexed { i, word ->
                val from = stripAt + 0.3f + i * step
                RisingWord(word, s, from, style, colour, clear(before.size + i, from))
            }
        }
    }
}

/**
 * The gap Words leaves between its words: about a quarter of the type as it is drawn. Whatever measures Words' lines takes
 * it from here. Converted from its size in sp, it grew as small text grows with the phone's text size since Android 14:
 * twice as wide at 2.0, while the type itself grew about 1.2 times, "named  by  ear" (3 Dec 2026; his answer: "fix,
 * pictures first").
 */
internal fun Density.wordGap(style: TextStyle): Dp = (style.fontSize.toPx() * 0.24f).toDp()

/**
 * How wide [words] are on one line in [style] as Words lays them out, in px: each word as its Text measures it, and between
 * each two the gap Words leaves (wordGap), rounded as FlowRow rounds it.
 */
internal fun wordsAcross(words: List<String>, style: TextStyle, measurer: TextMeasurer, density: Density): Int = with(density) {
    words.sumOf { measurer.measure(it, style, softWrap = false).size.width } + wordGap(style).roundToPx() * (words.size - 1).coerceAtLeast(0)
}

/**
 * [style], set smaller where the words it is for are wider than [room] px ([across] measures them in a style): just enough
 * for them to keep to one line, as the Thanks slide sets its title, never below [least] of the size, where they had better
 * wrap. Since Android 14 large text does not grow in a straight line, so a size k times smaller is not k times narrower:
 * each try is measured again. A big heading broke as "reconnus à / l'oreille" at text size 2.0, and on a phone 360 dp wide
 * at every size (3 Dec 2026, his answer: "yes, like Thanks").
 */
internal fun oneLine(style: TextStyle, room: Int, least: Float = 0.6f, across: (TextStyle) -> Int): TextStyle {
    var k = 1f
    var wide = across(style)
    var tries = 0
    while (wide > room && k > least && tries < 6) {
        k = maxOf(least, k * room / wide * 0.99f)
        wide = across(style.copy(fontSize = style.fontSize * k))
        tries++
    }
    return if (k == 1f) style else style.copy(fontSize = style.fontSize * k)
}

/** [text] by Words in [style], set smaller where it would wrap, so that it keeps to one line (oneLine). */
@Composable
private fun OneLineWords(text: String, s: SlideScope, at: Float, style: TextStyle) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val room = constraints.maxWidth
        val fitted = remember(text, style, room, density) {
            val words = text.split(' ').filter { it.isNotEmpty() }
            oneLine(style, room) { wordsAcross(words, it, measurer, density) }
        }
        Words(text, s, at = at, style = fitted, colour = s.paper.ink)
    }
}

/** One word coming up out of its line: the line clips it, so it seems to rise from under the words above. */
@Composable
private fun RisingWord(word: String, s: SlideScope, at: Float, style: TextStyle, colour: Color, modifier: Modifier = Modifier) {
    s.arrives(at, if (s.still) RecapMotion.CALM_FADE_MS else RecapMotion.WORD_MS)
    Box(
        modifier.drawWithContent {
            val pad = size.height * 0.06f
            clipRect(-pad, -pad, size.width + pad, size.height * 1.2f) { this@drawWithContent.drawContent() }
        }
    ) {
        Text(
            word, style = style, color = colour,
            modifier = Modifier.graphicsLayer {
                val t = s.elapsed() - at * RecapMotion.STEP_MS
                if (s.still) {
                    alpha = RecapMotion.Ease.transform((t / RecapMotion.CALM_FADE_MS).coerceIn(0f, 1f))
                } else {
                    val e = RecapMotion.Snap.transform((t / RecapMotion.WORD_MS).coerceIn(0f, 1f))
                    translationY = (1f - e) * RecapMotion.WORD_RISE * size.height
                }
            },
        )
    }
}

/** A word or two on a strip of the slide's accent, slapped on a little crooked. */
@Composable
internal fun Strip(text: String, s: SlideScope, at: Float, turn: Float, style: TextStyle) {
    val shape = RoundedCornerShape(5.dp)
    Text(
        text, style = style, color = s.paper.onAccent,
        modifier = Modifier
            .enter(s, Entrance.SLAP, at, turn)
            .drawBehind { drawRoundRect(RecapInk.Ink.copy(alpha = 0.2f), Offset(3.dp.toPx(), 4.dp.toPx()), size, CornerRadius(5.dp.toPx())) }
            .background(s.paper.accent, shape)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** A cover stuck on with a white paper edge, as a sticker: it arrives as [how] says and is thrown off with its slide ([toss]). */
@Composable
internal fun Sticker(
    model: Any?,
    side: Dp,
    s: SlideScope,
    modifier: Modifier = Modifier,
    how: Entrance? = Entrance.FLY,
    at: Float = 0f,
    turn: Float = 0f,
    fx: Float = 0f,
    fy: Float = 300f,
    fr: Float = 30f,
    toss: Toss? = Toss(),
    round: Boolean = false,
) {
    val small = side < 72.dp
    val edge = if (small) 3.dp else 6.dp
    val outer = if (round) CircleShape else RoundedCornerShape(if (small) 9.dp else 18.dp)
    val inner = if (round) CircleShape else RoundedCornerShape(if (small) 6.dp else 12.dp)
    Box(
        modifier
            .then(if (how != null) Modifier.enter(s, how, at, turn, fx, fy, fr, toss) else Modifier.graphicsLayer { rotationZ = turn })
            .size(side)
            .shadow(if (small) 5.dp else 14.dp, outer, ambientColor = RecapInk.Shade, spotColor = RecapInk.Shade)
            .background(RecapInk.White, outer)
            .padding(edge)
    ) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(inner).background(Color(0xFFDDDAD3)),
        )
    }
}

/**
 * Keeps a round badge's words inside its ring. They are any time or date, in any language and in the
 * phone's own condensed face, and the circle is narrow where the first line stands: "6:01 PM" fits,
 * "10:45 PM" and "28 janv." are wider.
 */
internal object BadgeFit {
    /** The badge's white edge, which no letter reaches: its soft inner side leaves about a dp between them. */
    val RING = 4.dp

    /** How wide the small words may be, as a part of the badge: wider than that they take two lines. */
    const val SMALL = 0.72f
    const val STEP = 0.03f
    const val LEAST = 0.55f

    /** How far apart, in px, the points are that stand for a letter's outline. */
    private const val APART = 1.5f

    /**
     * A line of words: points along its letters' outlines, x from its middle and then y from its baseline, and how far
     * its baseline is below the top of all the words it belongs to.
     */
    class Line(val outline: FloatArray, val baseline: Float)

    /**
     * How large to draw the [main] words, as a part of their usual size: the largest at which every letter is within
     * [radius] of the middle, theirs and the [small] words' under them. Both stand in the middle together, [mainHeight]
     * high at the usual size and [smallHeight], which stays. Small words that fit at no size have no say.
     */
    fun size(radius: Float, main: List<Line>, mainHeight: Float, small: List<Line>, smallHeight: Float): Float {
        fun inside(lines: List<Line>, top: Float, k: Float) = lines.all { line ->
            (line.outline.indices step 2).all { hypot(line.outline[it] * k, top + (line.baseline + line.outline[it + 1]) * k) <= radius }
        }
        fun top(k: Float) = -(mainHeight * k + smallHeight) / 2f
        fun mainFits(k: Float) = inside(main, top(k), k)
        fun smallFits(k: Float) = inside(small, top(k) + mainHeight * k, 1f)
        val sizes = generateSequence(1f) { it - STEP }.takeWhile { it > LEAST - STEP / 2f }.toList()
        return sizes.firstOrNull { mainFits(it) && smallFits(it) } ?: sizes.firstOrNull(::mainFits) ?: LEAST
    }

    /** Whether every line of [layout] but the first begins after a space: in Japanese, "1月28日" broke before its last letter. */
    fun breaksAtSpaces(layout: TextLayoutResult, text: String): Boolean =
        betweenWords((1 until layout.lineCount).map { layout.getLineStart(it) }, text)

    /** Whether there is a space right before each of [starts] in [text]. */
    fun betweenWords(starts: List<Int>, text: String): Boolean = starts.all { it in 1..text.length && text[it - 1].isWhitespace() }

    /** The lines [layout] puts [text] on: the words themselves. */
    fun broken(layout: TextLayoutResult, text: String): List<String> =
        (0 until layout.lineCount).map { text.substring(layout.getLineStart(it), layout.getLineEnd(it, visibleEnd = true)).trim() }

    /** Those lines as [face] draws them at [px], each where [layout] has it, [down] px further. */
    fun lines(layout: TextLayoutResult, text: String, face: Typeface, px: Float, spacing: Float = 0f, down: Float = 0f): List<Line> {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px; letterSpacing = spacing }
        return broken(layout, text).mapIndexed { i, words ->
            val path = android.graphics.Path()
            paint.getTextPath(words, 0, words.length, -paint.measureText(words) / 2f, 0f, path)
            Line(points(path), down + layout.getLineBaseline(i))
        }
    }

    /** Points all along [path], x and then y. */
    private fun points(path: android.graphics.Path): FloatArray {
        val found = ArrayList<Float>()
        val measure = PathMeasure(path, false)
        val at = FloatArray(2)
        do {
            var along = 0f
            while (along <= measure.length) {
                if (measure.getPosTan(along, at, null)) {
                    found += at[0]
                    found += at[1]
                }
                along += APART
            }
        } while (measure.nextContour())
        return found.toFloatArray()
    }
}

/**
 * A round lemon badge with a paper edge. It is a picture, so its words don't grow with the phone's text
 * size. [small] takes two lines where one would be wider than the circle ("première écoute"), and
 * [main] is drawn smaller where a letter would touch the ring (BadgeFit), on the lines it has at its
 * usual size.
 */
@Composable
internal fun Badge(main: String, s: SlideScope, at: Float, turn: Float, side: Dp, modifier: Modifier = Modifier, small: String? = null, size: Float = 26f) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val centre = androidx.compose.ui.text.style.TextAlign.Center
    val usual = fittedDp(size, 1f)
    val smallSize = fittedDp(11f, 1f)
    // The half dp between its letters that the app's text has, in em: in sp it would grow.
    val spacing = 0.5f / 11f
    val smallStyle = LocalTextStyle.current.merge(
        TextStyle(fontSize = fitted(11f), lineHeight = fittedLine(13.dp, 11f), fontWeight = FontWeight.Bold, letterSpacing = spacing.em, textAlign = centre)
    )
    val smallLayout = remember(small, smallStyle, side, density) {
        small?.let { measurer.measure(it, smallStyle, maxLines = 2, constraints = Constraints(maxWidth = with(density) { (side * BadgeFit.SMALL).roundToPx() })) }
    }
    // One line stands where it always did, in the middle of 24 dp. Two are set closer, which leaves the words above them more of the circle.
    val (above, under) = if ((smallLayout?.lineCount ?: 0) > 1) 5.dp to 2.dp else 8.5.dp to 5.5.dp
    fun mainStyle(k: Float) = with(density) { RecapType.tag.copy(fontSize = (usual * k).dp.toSp(), lineHeight = 0.95.em, textAlign = centre) }
    val (words, fit) = remember(main, smallLayout, side, usual, density) {
        with(density) {
            val wrapped = measurer.measure(main, mainStyle(1f), maxLines = 2, constraints = Constraints(maxWidth = side.roundToPx()))
            // On two lines only where a space is between them, and otherwise on one, however wide.
            val layout = if (BadgeFit.breaksAtSpaces(wrapped, main)) wrapped else measurer.measure(main, mainStyle(1f), softWrap = false, maxLines = 1)
            val fit = BadgeFit.size(
                radius = (side / 2 - BadgeFit.RING).toPx(),
                main = BadgeFit.lines(layout, main, RecapFaces.typeface(900), usual.dp.toPx()),
                mainHeight = layout.size.height.toFloat(),
                small = smallLayout?.let { BadgeFit.lines(it, small.orEmpty(), Typeface.DEFAULT_BOLD, smallSize.dp.toPx(), spacing, above.toPx()) }.orEmpty(),
                smallHeight = smallLayout?.let { above.toPx() + it.size.height + under.toPx() } ?: 0f,
            )
            // Smaller words would fit on fewer lines, where they would have to be smaller still.
            BadgeFit.broken(layout, main).joinToString("\n") to fit
        }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .enter(s, Entrance.SLAP, at, turn)
            .size(side)
            .shadow(9.dp, CircleShape, ambientColor = RecapInk.Shade, spotColor = RecapInk.Shade)
            .background(RecapInk.Lemon, CircleShape)
            .border(BadgeFit.RING, RecapInk.White, CircleShape),
    ) {
        Text(words, style = mainStyle(fit), color = RecapInk.Ink, maxLines = 2, softWrap = false)
        if (small != null) Text(
            small, style = smallStyle, color = RecapInk.Ink, maxLines = 2,
            modifier = Modifier.widthIn(max = side * BadgeFit.SMALL).padding(top = above, bottom = under),
        )
    }
}

/** A label of ink on a slant, its paper's shadow hard behind it. */
@Composable
internal fun Tag(text: String, s: SlideScope, at: Float, turn: Float, modifier: Modifier = Modifier) {
    Text(
        text, style = RecapType.tag, color = RecapInk.Cream, maxLines = 1, softWrap = false,
        modifier = modifier
            .enter(s, Entrance.SLAP, at, turn)
            .drawBehind { drawRoundRect(RecapInk.Ink.copy(alpha = 0.22f), Offset(2.dp.toPx(), 3.dp.toPx()), size, CornerRadius(8.dp.toPx())) }
            .background(RecapInk.Ink, RoundedCornerShape(8.dp))
            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 7.dp),
    )
}

/** A note on white paper with its grain, taped on and a little crooked. */
@Composable
internal fun PaperNote(s: SlideScope, at: Float, turn: Float, modifier: Modifier = Modifier, fy: Float = 260f, fr: Float = -10f, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current.density
    val grain = remember(density) { PaperGrain.brush(density) }
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier
            .enter(s, Entrance.FLY, at, turn, fy = fy, fr = fr)
            .drawWithContent {
                drawContent()
                // The tape across its top edge.
                rotate(-3f, Offset(size.width / 2, 1.dp.toPx())) {
                    drawRect(Color.White.copy(alpha = 0.55f), Offset(size.width / 2 - 32.dp.toPx(), -9.dp.toPx()), Size(64.dp.toPx(), 20.dp.toPx()))
                }
            }
            .shadow(10.dp, shape, ambientColor = RecapInk.Shade, spotColor = RecapInk.Shade)
            .background(RecapInk.White, shape)
            .drawBehind { drawRect(grain) }
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 15.dp),
        content = content,
    )
}

/** The button that shares a card: in the slide's accent, popping on at [at]. */
@Composable
internal fun ShareButton(s: SlideScope, busy: Boolean, at: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    RecapPill(Icons.Rounded.Share, stringResource(R.string.recap_share), s.paper, busy, onClick, modifier.enter(s, Entrance.POP, at))
}

/** A pill in the slide's accent with an icon and a word: the look of the buttons under the year's card. */
@Composable
internal fun RecapPill(icon: ImageVector, text: String, c: SlidePaper, busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .height(RecapFit.PILL)
            .shadow(8.dp, RoundedCornerShape(23.dp))
            .clip(RoundedCornerShape(23.dp))
            .background(c.accent)
            .recapClick(onClick)
            .padding(start = 16.dp, end = 20.dp)
            .graphicsLayer { alpha = if (busy) 0.6f else 1f },
    ) {
        Icon(icon, null, tint = c.onAccent, modifier = Modifier.size(20.dp))
        Text(text, style = RecapType.button, color = c.onAccent, maxLines = 1, softWrap = false)
    }
}

/**
 * A number that counts up once, from step [at] until it lands at step [land], fast then slowing,
 * with one small swell as it lands; then it stays still. The final number sits unseen underneath
 * and holds the space, so nothing round it moves while it counts. With [fit] it is made as large
 * as the width lets it be, up to [style]'s size. [spot] names it for the shapes to sit on.
 */
@Composable
internal fun Counted(
    target: Long,
    s: SlideScope,
    at: Float,
    land: Float,
    style: TextStyle,
    colour: Color,
    format: (Long) -> String,
    modifier: Modifier = Modifier,
    fit: Boolean = false,
    spot: String? = null,
) {
    val final = remember(target) { format(target) }
    if (s.still) s.arrives(at, RecapMotion.CALM_FADE_MS) else s.arrives(land, RecapMotion.LAND_MS)
    val live by remember(s.visit, target) {
        derivedStateOf { if (s.still) final else format(RecapMotion.counted(target, at, land, s.elapsed())) }
    }
    @Composable
    fun Number(sized: TextStyle) {
        val fontPx = with(LocalDensity.current) { sized.fontSize.toPx() }
        Box(
            (if (spot != null) Modifier.anchor(s, spot) else Modifier)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0.75f)
                    val t = s.elapsed() - at * RecapMotion.STEP_MS
                    if (s.still) {
                        alpha = RecapMotion.Ease.transform((t / RecapMotion.CALM_FADE_MS).coerceIn(0f, 1f))
                        return@graphicsLayer
                    }
                    val e = RecapMotion.CountInEasing.transform((t / RecapMotion.COUNT_IN_MS).coerceIn(0f, 1f))
                    alpha = e
                    translationY = (1f - e) * 0.12f * fontPx
                    var scale = 0.9f + 0.1f * e
                    val q = (s.elapsed() - land * RecapMotion.STEP_MS) / RecapMotion.LAND_MS
                    if (q in 0f..1f) scale *= if (q < 0.3f) 1f + 0.07f * RecapMotion.LandEasing.transform(q / 0.3f)
                    else 1.07f - 0.07f * RecapMotion.LandEasing.transform((q - 0.3f) / 0.7f)
                    scaleX = scale
                    scaleY = scale
                }
                .semantics { contentDescription = final }
        ) {
            Text(final, style = sized, color = colour, maxLines = 1, softWrap = false, modifier = Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics { })
            Text(live, style = sized, color = colour, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics { })
        }
    }
    if (!fit) {
        Box(modifier) { Number(style) }
        return
    }
    BoxWithConstraints(modifier) {
        val measurer = rememberTextMeasurer()
        val room = constraints.maxWidth
        val sized = remember(final, style, room) {
            var size = style.fontSize.value
            while (size > 40f && measurer.measure(final, style.copy(fontSize = size.sp)).size.width > room) size -= 4f
            style.copy(fontSize = size.sp)
        }
        Number(sized)
    }
}

// ---- 1: since you started

@Composable
internal fun SinceSlide(s: SlideScope) {
    val r = s.shown.recap
    val c = s.paper
    val w = s.words
    val song = s.shown.song(r.firstSong.songId)
    // Measured to fit (SlideColumn's fitContent): at text size 2.0 a first song with a four-line title ran the last line under
    // the screen (4 Dec 2026).
    SlideColumn(fitContent = true) { room ->
        Kick(stringResource(if (r.firstYear) R.string.recap_first_kick else R.string.recap_year_kick), s)
        val (before, after) = around(stringResource(if (r.firstYear) R.string.recap_first_title else R.string.recap_year_title, MARK))
        Words(before, s, at = 1f, style = RecapType.h1, colour = c.ink, strip = if (r.firstYear) w.dayOnLines(r.sinceDay) else r.year.toString(), after = after, stripAt = 1.9f)
        val side = minOf(236.dp, room.width * 0.64f, room.height * 0.34f)
        val badge = side * 0.415f
        Box(Modifier.padding(top = 18.dp).fillMaxWidth().height(side + 26.dp)) {
            Sticker(
                song?.cover, side, s, Modifier.padding(start = 22.dp, top = 10.dp).anchor(s, Spot.COVER),
                at = 2.3f, turn = -5f, fx = 240f, fy = 320f, fr = 40f, toss = Toss(-320f, 120f, -40f),
            )
            Badge(
                if (r.firstYear) w.timeOnLines(r.firstSong.minute) else w.dayShort(r.firstSong.day), s, at = 3.4f, turn = 11f, side = badge,
                modifier = Modifier.offset(x = 22.dp + side - badge * 0.37f, y = (-2).dp), small = stringResource(R.string.recap_badge_first_play),
                // Its time on two lines and "first play" under them, inside its circle at any size.
                size = (badge.value * 0.3f).coerceIn(18f, 30f),
            )
        }
        Text(
            if (r.firstYear) stringResource(R.string.recap_first_song_at, w.time(r.firstSong.minute)) else stringResource(R.string.recap_first_song_on, w.day(r.firstSong.day)),
            style = RecapType.kick, color = c.ink2, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp).enter(s, Entrance.UP, 3.9f),
        )
        Words(song?.title.orEmpty(), s, at = 4.1f, style = RecapType.song, colour = c.ink)
        Text(song?.artists.orEmpty(), style = RecapType.line, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp).enter(s, Entrance.UP, 4.5f))
        Grow(room)
        Text(
            if (r.firstYear) pluralStringResource(R.plurals.recap_days_since, r.days, w.number(r.days)) else stringResource(R.string.recap_this_year_here),
            style = RecapType.quiet, color = c.ink2, modifier = Modifier.enter(s, Entrance.UP, 5.4f),
        )
    }
}

// ---- 2: minutes

@Composable
internal fun MinutesSlide(s: SlideScope) {
    val r = s.shown.recap
    val c = s.paper
    val w = s.words
    val minutes = w.minutes(r.playedMs)
    // Measured to fit (SlideColumn's fitContent): a long title or line at large text ran its last words under the screen.
    SlideColumn(fitContent = true) { room ->
        Kick(if (r.firstYear) stringResource(R.string.recap_minutes_kick_since, w.day(r.sinceDay)) else stringResource(R.string.recap_minutes_kick_year, r.year.toString()), s)
        Counted(minutes, s, at = 1f, land = 4f, style = RecapType.giant, colour = c.ink, format = { w.number(it) }, fit = true, spot = Spot.NUMBER, modifier = Modifier.offset(x = (-3).dp))
        Text(
            pluralStringResource(R.plurals.recap_minutes_unit, minutes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()),
            style = RecapType.unit, color = c.ink, modifier = Modifier.padding(top = 2.dp).enter(s, Entrance.UP, 2f),
        )
        Grow(room)
        Sky(s, Modifier.fillMaxWidth().height(minOf(196.dp, room.height * 0.3f)))
        Grow(room)
        val days = minutes / 1440.0
        val half = Math.round(days * 2) / 2.0
        val hours = Recaps.wholeHours(minutes)
        val time = when {
            days < 1 -> hours?.let { pluralStringResource(R.plurals.recap_minutes_hours, it, w.number(it)) }
            half % 1.0 == 0.0 -> pluralStringResource(R.plurals.recap_minutes_days, half.toInt(), w.number(half.toInt()))
            else -> {
                val whole = floor(half).toInt()
                pluralStringResource(R.plurals.recap_minutes_days_half, whole, w.number(whole))
            }
        }
        val most = r.mostTime?.let { m ->
            val songMinutes = w.minutes(m.ms)
            w.boldPlural(R.plurals.recap_minutes_top, w.quantity(songMinutes), w.number(songMinutes) to true, s.shown.song(m.songId)?.title.orEmpty() to true)
        }
        val line = when {
            time == null -> most
            most == null -> AnnotatedString(time)
            else -> AnnotatedString("$time ") + most
        }
        if (line != null) Text(line, style = RecapType.line, color = c.ink, modifier = Modifier.enter(s, Entrance.UP, 4.6f))
    }
}

/** Listening on each day, a bar each in ink, the biggest day in lemon with its flag; the months under it. */
@Composable
private fun Sky(s: SlideScope, modifier: Modifier) {
    val r = s.shown.recap
    val c = s.paper
    val w = s.words
    val measurer = rememberTextMeasurer()
    val flag = stringResource(R.string.recap_flag, w.dayShort(r.biggestDay.day), w.length(r.biggestDay.ms))
    val months = remember(r) { (r.sinceDay..r.lastDay).filter { LocalDate.ofEpochDay(it).dayOfMonth == 1 } }
    val monthWords = months.map { w.monthShort(it) }
    if (s.still) s.arrives(2f, RecapMotion.CALM_FADE_MS)
    else s.arrives(RecapMotion.BAR_FROM, (r.msByDay.size * RecapMotion.BAR_GAP_MS).toInt() + RecapMotion.BAR_MS)
    s.arrives(2.3f, RecapMotion.FADE_MS)
    BoxWithConstraints(modifier.semantics { contentDescription = flag }) {
        val ticks = 24.dp
        val chart = maxHeight - ticks
        val n = r.msByDay.size
        val most = (r.msByDay.maxOrNull() ?: 0L).coerceAtLeast(1L)
        Canvas(Modifier.fillMaxWidth().height(chart)) {
            val el = s.elapsed()
            val gap = if (n > 120) 0f else 1.dp.toPx()
            val bar = (size.width - gap * (n - 1)) / n
            val corner = CornerRadius(minOf(bar / 2, 1.5.dp.toPx()))
            for ((k, ms) in r.msByDay.withIndex()) {
                if (ms <= 0) continue
                val grown = if (s.still) RecapMotion.Ease.transform(((el - 2 * RecapMotion.STEP_MS) / RecapMotion.CALM_FADE_MS).coerceIn(0f, 1f))
                else RecapMotion.BarEasing.transform(((el - RecapMotion.BAR_FROM * RecapMotion.STEP_MS - k * RecapMotion.BAR_GAP_MS) / RecapMotion.BAR_MS).coerceIn(0f, 1f))
                if (grown <= 0f) continue
                val full = max(1.dp.toPx(), ms.toFloat() / most * size.height)
                val h = if (s.still) full else full * grown
                val biggest = r.sinceDay + k == r.biggestDay.day
                val alpha = if (s.still) grown else 1f
                val top = Offset(k * (bar + gap), size.height - h)
                if (biggest) {
                    val ring = 1.5.dp.toPx()
                    drawRoundRect(RecapInk.Ink, Offset(top.x - ring, top.y - ring), Size(bar + 2 * ring, h + ring), corner, alpha = alpha)
                    drawRoundRect(RecapInk.Lemon, top, Size(bar, h), corner, alpha = alpha)
                } else drawRoundRect(RecapInk.Ink, top, Size(bar, h), corner, alpha = alpha)
            }
        }
        // The flag over the biggest day, turned to the side with more room.
        val bx = ((r.biggestDay.day - r.sinceDay) + 0.5f) / n
        val barTop = chart * (1f - r.biggestDay.ms.toFloat() / most)
        Tag(
            flag, s, at = 3.6f, turn = -4f,
            modifier = Modifier.layout { m, cs ->
                val p = m.measure(cs.copy(minWidth = 0, minHeight = 0))
                val width = cs.maxWidth
                val x = if (bx > 0.6f) ((bx + 0.04f) * width - p.width) else bx * width
                val y = barTop.roundToPx() - 10.dp.roundToPx() - p.height
                layout(p.width, p.height) { p.place(x.roundToInt().coerceIn(0, max(0, width - p.width)), y.coerceAtLeast(0)) }
            },
        )
        // The months under it.
        Canvas(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(ticks).graphicsLayer {
            alpha = RecapMotion.Ease.transform(((s.elapsed() - 2.3f * RecapMotion.STEP_MS) / RecapMotion.FADE_MS).coerceIn(0f, 1f))
        }) {
            drawLine(RecapInk.Ink, Offset(0f, 1.dp.toPx()), Offset(size.width, 1.dp.toPx()), 2.dp.toPx())
            val style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink2)
            var lastEnd = -1f
            months.forEachIndexed { i, d ->
                val x = (d - r.sinceDay).toFloat() / n * size.width
                val layout = measurer.measure(monthWords[i], style)
                if (x < lastEnd || x + layout.size.width > size.width) return@forEachIndexed
                drawText(layout, topLeft = Offset(x, 6.dp.toPx()))
                lastEnd = x + layout.size.width + 6.dp.toPx()
            }
        }
    }
}

// ---- 3: the hour

@Composable
internal fun HourSlide(s: SlideScope) {
    val r = s.shown.recap
    val c = s.paper
    val w = s.words
    SlideColumn(fitContent = true) { room ->
        Kick(stringResource(R.string.recap_hour_kick), s)
        Counted(r.peakHour.toLong(), s, at = 1f, land = 3f, style = RecapType.giant, colour = c.ink, format = { w.hour(it.toInt()) }, fit = true, modifier = Modifier.offset(x = (-3).dp))
        Grow(room)
        // The design's 320, or what the room allows: the sun the shapes put in its middle, and the
        // ring round it, are sized from it (Choreography, Pose.fit). The slide measures itself with
        // the sun at its least and draws it as large as the room the words leave allows: at text
        // size 2.0 on a phone 360 dp wide, the sun at its share of the room left the note cut at the
        // foot (4 Dec 2026).
        val most = minOf(320.dp, room.width, room.height * 0.42f)
        val least = minOf(most, SUN_LEAST)
        Dial(s, if (room.measuring) least else minOf(most, least + maxOf(0.dp, room.spare)), room.width, Modifier.align(Alignment.CenterHorizontally))
        Grow(room)
        val peakMinutes = w.minutes(r.msByHour[r.peakHour])
        PaperNote(s, at = 3.8f, turn = -1.2f) {
            Text(
                w.boldPlural(
                    R.plurals.recap_hour_line, w.quantity(peakMinutes),
                    w.hour(r.peakHour) to false,
                    w.hour((r.peakHour + 1) % 24) to false,
                    w.number(peakMinutes) to true,
                    s.shown.song(r.peakSong.songId)?.title.orEmpty() to true,
                ),
                style = RecapType.line, color = RecapInk.Ink,
            )
            r.lateNights?.let { late ->
                Box(Modifier.padding(top = 8.dp).fillMaxWidth()) {
                    Text(
                        pluralStringResource(R.plurals.recap_late_nights, late.nights, w.number(late.nights), w.time(late.latestMinute)),
                        style = RecapType.quiet, color = RecapInk.Ink.copy(alpha = 0.74f), modifier = Modifier.padding(end = 46.dp),
                    )
                    Moon(Modifier.align(Alignment.BottomEnd).offset(x = 8.dp, y = 6.dp).size(46.dp))
                }
            }
        }
    }
}

/** The hour's sun at its least: at text size 2.0 its hours (12 sp, 24 dp there) keep clear of each other and of its rays. */
private val SUN_LEAST = 200.dp

/** The day as a sun: a ray for each hour, as long as its listening, the listening hour in full ink. */
@Composable
private fun Dial(s: SlideScope, side: Dp, roomWidth: Dp, modifier: Modifier) {
    val r = s.shown.recap
    val w = s.words
    val measurer = rememberTextMeasurer()
    // The quarters of the day as a clock face marks them, in every language.
    val labels = listOf("00", "06", "12", "18")
    val hourStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = RecapInk.Ink)
    val density = LocalDensity.current
    // Half the width of the hour on the sun's left, "18", as the phone's text size draws it: the minutes' tag keeps clear of it.
    val leftHourHalf = remember(measurer, density) { measurer.measure(labels[3], hourStyle).size.width / 2f }
    val most = (r.msByHour.maxOrNull() ?: 0L).coerceAtLeast(1L)
    if (s.still) s.arrives(2f, RecapMotion.CALM_FADE_MS) else s.arrives(RecapMotion.RAY_FROM, (23 * RecapMotion.RAY_GAP_MS).toInt() + RecapMotion.RAY_MS)
    s.arrives(1.6f, 500)
    Box(modifier.size(side).anchor(s, Spot.DIAL)) {
        Canvas(Modifier.fillMaxSize()) {
            val k = size.minDimension / 320f
            val el = s.elapsed()
            val r0 = 72f * k
            for (h in 0 until 24) {
                val a = h / 24.0 * 2 * PI - PI / 2
                val len = max(4f, r.msByHour[h].toFloat() / most * 58f) * k
                val peak = h == r.peakHour
                val (shown, alpha) = if (s.still) {
                    1f to RecapMotion.Ease.transform(((el - 2 * RecapMotion.STEP_MS) / RecapMotion.CALM_FADE_MS).coerceIn(0f, 1f))
                } else {
                    RecapMotion.RayEasing.transform(((el - RecapMotion.RAY_FROM * RecapMotion.STEP_MS - h * RecapMotion.RAY_GAP_MS) / RecapMotion.RAY_MS).coerceIn(0f, 1f)) to 1f
                }
                if (shown <= 0f || alpha <= 0f) continue
                val start = Offset(center.x + (cos(a) * r0).toFloat(), center.y + (sin(a) * r0).toFloat())
                val end = Offset(center.x + (cos(a) * (r0 + len * shown)).toFloat(), center.y + (sin(a) * (r0 + len * shown)).toFloat())
                drawLine(RecapInk.Ink.copy(alpha = if (peak) 1f else 0.42f), start, end, (if (peak) 13f else 9f) * k, StrokeCap.Round, alpha = alpha)
            }
            val labelAlpha = RecapMotion.Ease.transform(((el - (if (s.still) 2f else 1.6f) * RecapMotion.STEP_MS) / 500f).coerceIn(0f, 1f))
            listOf(0 to -1, 1 to 0, 0 to 1, -1 to 0).forEachIndexed { i, (dx, dy) ->
                val layout = measurer.measure(labels[i], hourStyle)
                drawText(layout, topLeft = Offset(center.x + dx * 44f * k - layout.size.width / 2f, center.y + dy * 44f * k - layout.size.height / 2f), alpha = labelAlpha)
            }
        }
        // The hour's minutes on a tag, to the left, level with the end of its ray.
        val k = side / 320f
        val pa = r.peakHour / 24.0 * 2 * PI - PI / 2
        val reach = (72f + r.msByHour[r.peakHour].toFloat() / most * 58f)
        val y = ((160f + sin(pa).toFloat() * reach - 76f) * k.value).dp
        Tag(
            stringResource(R.string.recap_minutes_only, w.number(w.minutes(r.msByHour[r.peakHour]))), s, at = 3.2f, turn = -6f,
            // 37 dp left of a 320 dp sun, as the design has it. Where large text makes it wider than a smaller sun leaves room
            // for, further left: its right end 6 dp clear of the hour "18", never past the slide's side. At text size 2.0 it
            // covered "18" (4 Dec 2026).
            modifier = Modifier.layout { measurable, constraints ->
                // On one line however small the sun: it stands out of the sun's box as it always did.
                val tag = measurable.measure(Constraints())
                val design = -(37f * k.value).dp.toPx()
                val clear = (116f * k.value).dp.toPx() - leftHourHalf - 6.dp.toPx() - tag.width
                val edge = -((roomWidth - side) / 2).toPx()
                layout(minOf(tag.width, constraints.maxWidth), minOf(tag.height, constraints.maxHeight)) {
                    tag.place(maxOf(edge, minOf(design, clear)).roundToInt(), y.roundToPx())
                }
            },
        )
    }
}

private val MOON_PATH by lazy { PathParser().parsePathString("M38 6a24 24 0 1 0 16 38A20 20 0 0 1 38 6z").toPath() }
private val MOON_STAR by lazy { PathParser().parsePathString("M48 12l1.6 3.6 3.6 1.6-3.6 1.6L48 22.4l-1.6-3.6-3.6-1.6 3.6-1.6z").toPath() }

/** The late nights' moon, in plum with a paper edge, and a little lemon star. */
@Composable
private fun Moon(modifier: Modifier) {
    Canvas(modifier.graphicsLayer { rotationZ = -8f }) {
        scale(size.width / 60f, size.height / 60f, Offset.Zero) {
            drawPath(MOON_PATH, RecapInk.Plum)
            drawPath(MOON_PATH, RecapInk.White, style = Stroke(3.5f))
            drawPath(MOON_STAR, RecapInk.Lemon)
        }
    }
}

// ---- 4: the streak

@Composable
internal fun StreakSlide(s: SlideScope) {
    val r = s.shown.recap
    val streak = r.streak ?: return
    val c = s.paper
    val w = s.words
    SlideColumn(fitContent = true) { room ->
        Kick(stringResource(R.string.recap_streak_kick), s)
        Counted(streak.days.toLong(), s, at = 1f, land = 3f, style = RecapType.giant, colour = c.ink, format = { w.number(it) }, fit = true, modifier = Modifier.offset(x = (-3).dp))
        Text(pluralStringResource(R.plurals.recap_streak_unit, streak.days), style = RecapType.unit, color = c.ink, modifier = Modifier.padding(top = 2.dp).enter(s, Entrance.UP, 2f))
        Grow(room)
        Calendar(s, room)
        Grow(room)
        Text(stringResource(R.string.recap_streak_line, w.day(streak.firstDay), w.day(streak.lastDay)), style = RecapType.line, color = c.ink, modifier = Modifier.enter(s, Entrance.UP, 4.6f))
        Text(
            w.boldPlural(R.plurals.recap_streak_song, streak.songDays, s.shown.song(streak.songId)?.title.orEmpty() to true, w.number(streak.songDays) to false),
            style = RecapType.quiet, color = c.ink2, modifier = Modifier.padding(top = 6.dp).enter(s, Entrance.UP, 5f),
        )
    }
}

/** Where the streak's two labels go under the calendar, in pixels: near their weeks, never over each other, never past its sides. */
internal object StreakTags {
    /** Kept between them: they are turned a little, so their corners stick out by about 2 dp. */
    val GAP = 10.dp

    /**
     * The left edges of "Day 1" and of "Day N", [first] and [last] wide, which would like to be at [firstAt] and [lastAt].
     * Too close, they go side by side, "Day 1" on the left; where [width] has no room for both, only "Day N" is shown.
     */
    fun places(firstAt: Int, lastAt: Int, first: Int, last: Int, width: Int, gap: Int): Pair<Int?, Int> {
        val a = firstAt.coerceIn(0, max(0, width - first))
        val b = lastAt.coerceIn(0, max(0, width - last))
        val missing = a + first + gap - b
        if (missing <= 0) return a to b
        val both = first + gap + last
        if (both > width) return null to b
        val left = (a - missing / 2).coerceIn(0, width - both)
        return left to left + first + gap
    }

    /**
     * Where the squares start under the months' names, [names] tall as the phone's text size draws them: 16 dp down, as the
     * design has them, or lower where the names are taller, 1.5 dp clear of their feet.
     */
    fun gridTop(names: Dp): Dp = maxOf(16.dp, names + 1.5.dp)
}

/** Every day of the Recap as a square, a column a week from Monday: the streak in violet, laid in one after another, other days with music in faint ink. */
@Composable
private fun Calendar(s: SlideScope, room: SlideRoom) {
    val r = s.shown.recap
    val streak = r.streak ?: return
    val c = s.paper
    val w = s.words
    val measurer = rememberTextMeasurer()
    val monday = r.sinceDay - Math.floorMod(r.sinceDay + 3, 7L)
    val weeks = ((r.lastDay - monday) / 7 + 1).toInt()
    val cell = minOf(15.dp, room.width / (weeks + (weeks - 1) * 0.2f))
    val gap = cell * 0.2f
    val months = remember(r) { (r.sinceDay..r.lastDay).filter { LocalDate.ofEpochDay(it).dayOfMonth == 1 || it == r.sinceDay } }
    val monthWords = months.map { w.monthShort(it) }
    val spread = minOf(RecapMotion.TILE_GAP_MS, RecapMotion.TILES_SPREAD_MS / max(1, streak.days))
    val firstCol = ((streak.firstDay - monday) / 7).toInt()
    val lastCol = ((streak.lastDay - monday) / 7).toInt()
    val gridHeight = cell * 7 + gap * 6
    // The months' names over the squares, as tall as the phone's text size draws them: the squares start under them. At
    // text size 2.0 the first row of squares covered them, under a fixed 16 dp (4 Dec 2026).
    val labelStyle = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink2)
    val density = LocalDensity.current
    val top = remember(monthWords, labelStyle, density) {
        val tallest = monthWords.maxOfOrNull { measurer.measure(it, labelStyle).size.height } ?: 0
        StreakTags.gridTop(with(density) { tallest.toDp() })
    }
    s.arrives(2f, RecapMotion.FADE_MS)
    if (s.still) s.arrives(2f, RecapMotion.CALM_FADE_MS) else s.arrives(RecapMotion.TILE_FROM, (max(0, streak.days - 1) * spread).toInt() + RecapMotion.TILE_MS)
    Box(Modifier.fillMaxWidth().height(top + gridHeight + 44.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val el = s.elapsed()
            val px = cell.toPx()
            val g = gap.toPx()
            val gridTop = top.toPx()
            val fade = RecapMotion.Ease.transform(((el - 2 * RecapMotion.STEP_MS) / RecapMotion.FADE_MS).coerceIn(0f, 1f))
            var lastEnd = -1f
            months.forEachIndexed { i, d ->
                val x = ((d - monday) / 7) * (px + g)
                if (x < lastEnd) return@forEachIndexed
                val layout = measurer.measure(monthWords[i], labelStyle)
                if (x + layout.size.width > size.width) return@forEachIndexed
                drawText(layout, topLeft = Offset(x, 0f), alpha = fade)
                lastEnd = x + layout.size.width + 6.dp.toPx()
            }
            var k = 0
            val corner = CornerRadius(px * 0.27f)
            for (d in monday until monday + weeks * 7L) {
                if (d < r.sinceDay || d > r.lastDay) continue
                val col = ((d - monday) / 7).toInt()
                val row = Math.floorMod(d + 3, 7L).toInt()
                val at = Offset(col * (px + g), gridTop + row * (px + g))
                val ms = r.msByDay[(d - r.sinceDay).toInt()]
                val inStreak = d in streak.firstDay..streak.lastDay
                when {
                    ms <= 0 -> {
                        val inset = 0.75.dp.toPx()
                        drawRoundRect(RecapInk.Ink.copy(alpha = 0.28f), at + Offset(inset, inset), Size(px - 2 * inset, px - 2 * inset), corner, style = Stroke(1.5.dp.toPx()), alpha = fade)
                    }
                    inStreak -> {
                        val t = if (s.still) fade else RecapMotion.TileEasing.transform(((el - RecapMotion.TILE_FROM * RecapMotion.STEP_MS - k++ * spread) / RecapMotion.TILE_MS).coerceIn(0f, 1f))
                        if (t > 0f) {
                            val mid = at + Offset(px / 2, px / 2)
                            rotate(if (s.still) 0f else -40f * (1f - t), mid) {
                                scale(if (s.still) 1f else t, if (s.still) 1f else t, mid) {
                                    drawRoundRect(RecapInk.Ink.copy(alpha = 0.25f), at + Offset(0f, 2.dp.toPx()), Size(px, px), corner, alpha = if (s.still) t else 1f)
                                    drawRoundRect(c.accent, at, Size(px, px), corner, alpha = if (s.still) t else 1f)
                                }
                            }
                        }
                    }
                    else -> drawRoundRect(RecapInk.Ink.copy(alpha = 0.24f), at, Size(px, px), corner, alpha = fade)
                }
            }
        }
        // "Day 1" under the streak's first week, "Day 64" under its last.
        val pinTop = top + gridHeight + 8.dp
        Layout(
            content = {
                Tag(stringResource(R.string.recap_streak_day_first), s, at = 3.2f, turn = -6f)
                Tag(stringResource(R.string.recap_streak_day_n, w.number(streak.days)), s, at = 4.2f, turn = 5f)
            },
            modifier = Modifier.fillMaxSize(),
        ) { tags, cs ->
            val (first, last) = tags.map { it.measure(cs.copy(minWidth = 0, minHeight = 0)) }
            fun under(col: Int) = ((cell + gap) * col - 20.dp).roundToPx()
            val (firstX, lastX) = StreakTags.places(under(firstCol), under(lastCol), first.width, last.width, cs.maxWidth, StreakTags.GAP.roundToPx())
            // place, not placeRelative: the squares are drawn from the left in every language.
            layout(cs.maxWidth, cs.maxHeight) {
                firstX?.let { first.place(it, pinTop.roundToPx()) }
                last.place(lastX, pinTop.roundToPx())
            }
        }
    }
}

// ---- 5: your artists

/** The flower outline of a face, from the shapes' own. */
internal val FlowerShape = GenericShape { size, _ ->
    val pts = PaperShapes.of(Paper.FLOWER)
    for (p in 0 until PaperShapes.N) {
        val x = pts[2 * p] / 100f * size.width
        val y = pts[2 * p + 1] / 100f * size.height
        if (p == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** How far inside the flower its round shadow is, as a part of the face: the circle is where the petals are on average, and the flower hides it. */
internal const val FLOWER_SHADOW_IN = 0.04f

@Composable
internal fun ArtistsSlide(s: SlideScope) {
    val r = s.shown.recap
    val first = r.topArtists.firstOrNull() ?: return
    val c = s.paper
    val w = s.words
    fun picture(id: String, songId: String) = s.shown.artists[id]?.picture ?: s.shown.song(songId)?.cover
    SlideColumn(fitContent = true) { room ->
        Kick(stringResource(R.string.recap_artists_kick), s)
        val face = minOf(150.dp, room.width * 0.4f)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)) {
            Box(Modifier.size(face).anchor(s, Spot.FACE)) {
                Box(Modifier.fillMaxSize().enter(s, Entrance.POP, 1.2f, -4f)) {
                    // Its shadow is a circle's, just inside the flower. Android works out a flower's point by point, and at some
                    // of the sizes this one grows through it looked for the same point in two outlines that had none in common,
                    // for twenty seconds and more: the page froze, and the app was closed (#319). A circle's is drawn another way.
                    Box(Modifier.matchParentSize().padding(face * FLOWER_SHADOW_IN).shadow(10.dp, CircleShape, ambientColor = RecapInk.Shade, spotColor = RecapInk.Shade))
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(RecapInk.White, FlowerShape)
                            .padding(7.dp)
                    ) {
                        AsyncImage(picture(first.artistId, first.topSongId), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(FlowerShape).background(Color(0xFFDDDAD3)))
                    }
                }
                Badge(
                    stringResource(R.string.recap_badge_number_one), s, at = 2.2f, turn = 12f, side = face * 0.41f, size = 19f,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 14.dp, y = (-8).dp),
                )
            }
            Column {
                Words(s.shown.artists[first.artistId]?.name.orEmpty(), s, at = 1.6f, style = RecapType.song, colour = c.ink, modifier = Modifier.padding(bottom = 8.dp))
                Text(
                    pluralStringResource(R.plurals.recap_artist_minutes, w.minutes(first.ms).toInt(), w.plays(first.plays), w.number(w.minutes(first.ms))) + "\n" +
                        stringResource(R.string.recap_most_played, s.shown.song(first.topSongId)?.title.orEmpty()),
                    style = RecapType.quiet, color = c.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.enter(s, Entrance.UP, 2.4f),
                )
            }
        }
        Column(Modifier.padding(top = 14.dp)) {
            r.topArtists.drop(1).forEachIndexed { i, a ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .enter(s, Entrance.FLY, 3.2f + i * 0.4f, fx = if (i % 2 == 1) -360f else 360f, fy = 0f, fr = if (i % 2 == 1) -12f else 12f),
                ) {
                    Text("${i + 2}", style = RecapType.tag.copy(fontSize = 24.sp), color = c.accent, modifier = Modifier.width(22.dp))
                    Sticker(picture(a.artistId, a.topSongId), 44.dp, s, how = null, turn = listOf(-6f, 5f, -3f, 7f)[i % 4], round = true)
                    Text(s.shown.artists[a.artistId]?.name.orEmpty(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(w.plays(a.plays), fontSize = 14.sp, color = c.ink2)
                }
            }
        }
        Grow(room)
        r.newArtists?.let { found ->
            val count = if (found.afterFirstMonth) R.plurals.recap_new_artists_first else R.plurals.recap_new_artists_year
            // "The best of them" only where there were several to choose from.
            val sentence = pluralStringResource(count, found.count, w.number(found.count)) +
                (if (found.bestFind != null && found.count > 1) " " + stringResource(R.string.recap_best_of_them) else "")
            val best = found.bestFind
            PaperNote(s, at = 5.2f, turn = 1.2f, fy = 280f, fr = 12f, modifier = Modifier.padding(top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (best != null) {
                        val artist = s.shown.artists[best.artistId]
                        Sticker(artist?.picture ?: s.shown.song(best.topSongId)?.cover, 64.dp, s, how = null, turn = -5f, round = true)
                    }
                    Column {
                        Text(sentence, style = RecapType.quiet, color = RecapInk.Ink.copy(alpha = 0.74f))
                        if (best != null) {
                            Text(s.shown.artists[best.artistId]?.name.orEmpty(), style = RecapType.tag.copy(fontSize = 24.sp), color = RecapInk.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
                            Text(stringResource(R.string.recap_best_find_line, w.day(best.firstDay), w.plays(best.plays)), style = RecapType.quiet, color = RecapInk.Ink.copy(alpha = 0.74f))
                        }
                    }
                }
            }
        }
    }
}

// ---- 6: only on InterTune

/**
 * What only InterTune did in the year, as its plan has it (OnlyPlan): the songs named by ear as ticket stubs under a heading
 * that counts them (his pick of 3 Dec 2026, after tester Ti-Die's year showed a paper flower and one line for 12 s: "that's
 * all on that screen?? it feels useless"), or else Auto's find on its flower, or else the rooms' huddle; then a line for
 * each other thing, under hairlines.
 */
@Composable
internal fun OnlySlide(s: SlideScope, plan: OnlyPlan) {
    val r = s.shown.recap
    // Measured to fit: a full year on a small phone has more to show than its room (RecapFit.fit). Where three tickets don't
    // fit even at the floor, the two newest stand alone (RecapFit.fitFewer); their numbers stay their places in the year.
    SlideColumn(fitContent = true, fewest = if (plan.tickets.size > 2) 1 else 0, slack = RecapFit.SLACK) { room ->
        Kick(stringResource(R.string.recap_only_kick), s)
        val heard = r.recognition
        val auto = r.auto
        when {
            plan.top == OnlyTop.TICKETS && heard != null -> {
                // The spare room shared out as the mock has it: a little more above the tickets than under them, less at the foot.
                TicketsHeading(heard, plan.big, s)
                Grow(room, if (plan.big) 1f else 1.05f)
                Tickets(if (room.fewer > 0) plan.tickets.take(2) else plan.tickets, plan.big, s)
                Grow(room, if (plan.big) 0.93f else 1f)
                val words = remember(s.visit) { LineWordsReach() }
                val laid = LocalDensity.current.density
                val real = LocalContext.current.resources.displayMetrics.density
                Column(Modifier.fillMaxWidth().onGloballyPositioned { c -> markTicketsFlower(c.boundsInRoot(), words.widest, s, laid, real) }) {
                    OnlyLines(plan.lines, s, from = if (plan.big) 4.2f else 4f, words = words)
                }
                if (plan.lines.isNotEmpty()) Grow(room, if (plan.big) 0.78f else 0.66f)
            }
            plan.top == OnlyTop.AUTO && auto != null -> {
                AutoFind(auto, s, room, lines = plan.lines.size)
                OnlyLines(plan.lines, s, from = 6.2f, step = 0.4f)
            }
            else -> {
                OnlyHero(s, room)
                OnlyLines(plan.lines, s, from = 2.2f, step = 0.4f)
                // The huddle and its lines are one group in the middle (OnlyHero takes the room above it).
                Grow(room)
            }
        }
    }
}

/** Auto's find on its sticker with its plays counted up, what Auto found you, and a dot for every song it brought. */
@Composable
private fun ColumnScope.AutoFind(auto: AutoFinds, s: SlideScope, room: SlideRoom, lines: Int) {
    val c = s.paper
    val w = s.words
    val song = s.shown.song(auto.stuck.songId)
    val side = minOf(132.dp, room.width * 0.36f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)) {
        Box(Modifier.size(side + 10.dp)) {
            Sticker(song?.cover, side, s, at = 1.2f, turn = -6f, fx = -260f, fy = 120f, fr = -30f)
            Tag(stringResource(R.string.recap_auto_chip), s, at = 2.2f, turn = -9f, modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 2.dp))
        }
        Column(Modifier.anchor(s, Spot.FOUND)) {
            Counted(auto.stuck.plays.toLong(), s, at = 1.6f, land = 4f, style = RecapType.giant.copy(fontSize = 118.sp), colour = c.ink, format = { w.number(it) }, fit = true)
            Text(pluralStringResource(R.plurals.recap_auto_plays_since, auto.stuck.plays, w.day(auto.stuckFirstDay)), style = RecapType.tag.copy(fontSize = 19.sp, lineHeight = 1.05.em), color = c.ink, modifier = Modifier.padding(top = 2.dp).enter(s, Entrance.UP, 2.4f))
        }
    }
    val (before, after) = around(stringResource(R.string.recap_auto_title, MARK))
    Words(before, s, at = 2.6f, style = RecapType.h2, colour = c.ink, strip = song?.title.orEmpty(), after = after, stripAt = 3.4f, stripTurn = -3f, modifier = Modifier.padding(bottom = 6.dp))
    Text(stringResource(R.string.recap_auto_line, w.day(auto.stuckFirstDay)), style = RecapType.line, color = c.ink, modifier = Modifier.enter(s, Entrance.UP, 3.8f))
    Grow(room)
    val brought = auto.sinceDay?.let { pluralStringResource(R.plurals.recap_auto_brought_since, auto.songs, w.number(auto.songs), w.day(it)) }
        ?: pluralStringResource(R.plurals.recap_auto_brought, auto.songs, w.number(auto.songs))
    Text(brought + " " + stringResource(R.string.recap_auto_kept, w.number(auto.kept), w.number(auto.liked)), style = RecapType.quiet, color = c.ink2, modifier = Modifier.enter(s, Entrance.UP, 4.4f))
    // Each line under the dots takes a little of their room, so that the slide still fits.
    Dots(auto, s, Modifier.fillMaxWidth().padding(top = 8.dp), maxHeight = minOf(150.dp, room.height * (0.18f - 0.025f * lines)))
    Grow(room)
}

/**
 * How many songs were named by ear, on a strip, the rest of the heading rising after it; under it, from when to when, where
 * the days differ. Big, the strip stands alone and the words go on the line under it, as the mock has them: in one row they
 * broke after "named by" and left "ear" alone on the second line. Words under the strip keep to one line, a little smaller
 * where they would wrap (OneLineWords). The heading's measured foot marks the spot 12 dp under it
 * that the burst, the triangle and the upper flower hang from (Spot.UNDER_HEADING, Choreography.under): no letter of it
 * comes nearer to them, on any phone, in any language, at any text size.
 */
@Composable
private fun TicketsHeading(heard: Recognitions, big: Boolean, s: SlideScope) {
    val w = s.words
    val strip = pluralStringResource(R.plurals.recap_by_ear_strip, heard.count, w.number(heard.count))
    val after = pluralStringResource(R.plurals.recap_by_ear_after, heard.count)
    // Real px: 12 dp also on a slide drawn smaller to fit a small phone (RecapFit.zoom).
    val air = SHAPE_AIR.value * LocalContext.current.resources.displayMetrics.density
    Column(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { c ->
                // Its foot is its last line's box, which holds every letter, descenders included.
                val b = c.boundsInRoot()
                s.stage.anchors.put(s.visit, Spot.UNDER_HEADING, Rect(b.right - 1f, b.bottom + air - 0.5f, b.right, b.bottom + air + 0.5f))
            },
    ) {
        if (big) {
            Words("", s, at = 1.2f, style = RecapType.h1, colour = s.paper.ink, strip = strip, stripAt = 1.2f, stripTurn = -2.5f, modifier = Modifier.padding(top = 6.dp))
            OneLineWords(after, s, at = 1.5f, style = RecapType.h1)
        } else {
            // One line where the strip and the words fit across, as measured; else the strip alone and the words under it, so
            // that no word is left alone on a line of its own (at text size 2.0, "[14 songs] named by / ear").
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val measurer = rememberTextMeasurer()
                val density = LocalDensity.current
                val room = constraints.maxWidth
                val across = remember(strip, after, room, density) {
                    with(density) {
                        // As Words lays them out: the strip with its padding, 6 dp a side, the gap before the first word, then
                        // the words and their gaps (wordsAcross). Measured as one string, the words' own spaces came out narrower
                        // than Words' gap at text size 1.3, and the French broke as "[14 titres] reconnus à / l'oreille" (3 Dec 2026).
                        val words = after.split(' ').filter { it.isNotEmpty() }
                        measurer.measure(strip, RecapType.h2, softWrap = false).size.width + 2 * 6.dp.roundToPx() +
                            wordGap(RecapType.h2).roundToPx() + wordsAcross(words, RecapType.h2, measurer, density)
                    }
                }
                if (across <= room) {
                    Words("", s, at = 1.5f, style = RecapType.h2, colour = s.paper.ink, strip = strip, after = after, stripAt = 1.2f, stripTurn = -2.5f, modifier = Modifier.padding(top = 4.dp))
                } else Column {
                    Words("", s, at = 1.2f, style = RecapType.h2, colour = s.paper.ink, strip = strip, stripAt = 1.2f, stripTurn = -2.5f, modifier = Modifier.padding(top = 4.dp))
                    OneLineWords(after, s, at = 1.5f, style = RecapType.h2)
                }
            }
        }
        if (heard.firstDay != heard.lastDay) Text(
            stringResource(R.string.recap_by_ear_from_to, w.day(heard.firstDay), w.day(heard.lastDay)),
            fontSize = 15.sp, lineHeight = 1.35.em, color = s.paper.ink2,
            modifier = Modifier.padding(top = 8.dp).enter(s, Entrance.UP, 1.9f),
        )
    }
}

/** The least air between the words of the tickets' slide and its shapes. */
internal val SHAPE_AIR = 12.dp

/** How far the words of the slide's lines reach across, in px, the widest of them (Text's onTextLayout). */
internal class LineWordsReach {
    var widest = 0
}

/**
 * Marks where the tickets' flower goes (Spot.TICKETS_FLOWER), given the lines' box in the root, [lines], and how far their
 * words reach, [widest] px: where the mock has it, beside the one line, unless the words would come within 12 dp of it, its
 * drift at rest counted; then under the lines (Choreography.clearOf). At text size 2.0, and in French at 1.3, "of your own
 * files" ran under it. [laid]: the px of a dp the slide is laid out in (smaller on a small phone, RecapFit.zoom); [real]:
 * the screen's own, for the air.
 */
private fun markTicketsFlower(lines: Rect, widest: Int, s: SlideScope, laid: Float, real: Float) {
    val stage = s.stage
    if (stage.size.width <= 0f) return
    val origin = stage.anchors.origin
    val box = lines.translate(-origin)
    val unit = stage.unit
    val reach = PaperShapes.reach(Paper.FLOWER) * TicketsFlower.SIZE * unit
    val drift = RecapMotion.Rest.drift.getValue(ActorId.A)
    val x = TicketsFlower.X / 414f * stage.size.width
    val y = Choreography.clearOf(
        x, stage.pieceY(TicketsFlower.Y), reach, drift.ax * unit, drift.ay * unit, SHAPE_AIR.value * real,
        box.top, box.bottom, box.left + (LEAD + LEAD_GAP).value * laid + widest,
    )
    stage.anchors.put(s.visit, Spot.TICKETS_FLOWER, Rect(x - 0.5f, y - 0.5f, x + 0.5f, y + 0.5f).translate(origin))
}

/** The tickets' papers, the latest first. */
private val TICKET_PAPERS = listOf(RecapInk.Lemon, RecapInk.Cream, RecapInk.Sky)

/** How far every other ticket sits to the right of the one above: the tickets are this much narrower than the slide. */
private val TICKET_STEP = 22.dp

/**
 * The latest songs named by ear as a loose pile of ticket stubs, the latest on top of the pile's paper: each turned a little
 * less than the one above and every other one [TICKET_STEP] to the right, so that they overlap at their stubs, and each
 * notch shows the ticket under it. They fly in one after another, from alternate sides, and are thrown off with the slide.
 */
@Composable
private fun Tickets(tickets: List<Ticket>, big: Boolean, s: SlideScope) {
    val turns = if (big) listOf(2f, -1.2f) else listOf(1.5f, 0f, -1.5f)
    val lap = if (big) 12.dp else 6.dp
    Column(Modifier.fillMaxWidth()) {
        tickets.forEachIndexed { i, t ->
            val right = i % 2 == 1
            TicketStub(
                t, big, TICKET_PAPERS[i % TICKET_PAPERS.size], s, at = 2.2f + i * (if (big) 0.6f else 0.4f), turn = turns.getOrElse(i) { 0f }, fromRight = right,
                covered = if (i < tickets.lastIndex) lap else 0.dp,
                modifier = Modifier
                    .padding(start = if (right) TICKET_STEP else 0.dp, end = if (right) 0.dp else TICKET_STEP)
                    .then(if (i > 0) Modifier.overlapAbove(lap) else Modifier),
            )
        }
    }
}

/**
 * A line of a ticket's stub with its baseline [baseline] below its top, in a box [height] tall, whatever the face's own line
 * spacing. The phone's condensed face set the day and the month so far apart that on the first ticket the month ran under
 * the ticket laid over it (3 Dec 2026, on the emulator).
 */
private fun Modifier.baselineAt(baseline: Dp, height: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val first = placeable[FirstBaseline]
    val y = if (first == AlignmentLine.Unspecified) 0 else baseline.roundToPx() - first
    layout(placeable.width, height.roundToPx()) { placeable.place(0, y) }
}

/** Drawn [by] higher than its place, over what is above it, and taking that much less room: a ticket on the pile. */
private fun Modifier.overlapAbove(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = by.roundToPx()
    layout(placeable.width, (placeable.height - up).coerceAtLeast(0)) { placeable.place(0, -up) }
}

/**
 * A ticket's outline: a card with round corners and a round bite out of its top and bottom edges at [stubX], where its
 * stub is torn off.
 */
internal fun ticketOutline(size: Size, stubX: Float, corner: Float, bite: Float): Path {
    val card = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(corner))) }
    val bites = Path().apply {
        addOval(Rect(Offset(stubX, 0f), bite))
        addOval(Rect(Offset(stubX, size.height), bite))
    }
    return Path().apply { op(card, bites, PathOperation.Difference) }
}

/**
 * A ticket's soft plum shadow: its own outline lower, in rings a little wider and fainter each, which is what a blur looks
 * like, and once just under its edge. Never Android's: the outline is concave, and a concave shadow froze the Recap (#319).
 */
private fun DrawScope.ticketShadow(outline: Path) {
    translate(0f, 1.dp.toPx()) { drawPath(outline, RecapInk.Shade.copy(alpha = 0.16f)) }
    translate(0f, 8.dp.toPx()) {
        val step = 2.4.dp.toPx()
        for (i in 1..5) drawPath(outline, RecapInk.Shade.copy(alpha = 0.035f), style = Stroke(width = i * step, join = StrokeJoin.Round))
        drawPath(outline, RecapInk.Shade.copy(alpha = 0.1f))
    }
}

/**
 * A song named by ear as a paper ticket stub on [paper]: its place in the year, its title and its artist, and on the stub,
 * past a dashed perforation, the sound bars over the day it was named. Its words are a picture's, as the badge's are, but
 * with large text the ticket grows with them. They stand in the middle of what the ticket laid over it leaves to be seen,
 * [covered] at its foot.
 */
@Composable
private fun TicketStub(t: Ticket, big: Boolean, paper: Color, s: SlideScope, at: Float, turn: Float, fromRight: Boolean, covered: Dp, modifier: Modifier = Modifier) {
    val w = s.words
    val density = LocalDensity.current.density
    val grain = remember(density) { PaperGrain.brush(density) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val stub = if (big) 82.dp else 80.dp
    val daySize = fittedDp(if (big) 54f else 40f, 1f)
    val monthSize = fittedDp(18f, 1f)
    val number = stringResource(R.string.recap_ticket_number, w.number(t.number))
    val said = listOf(number, t.title, t.artist, w.day(t.day)).filter { it.isNotBlank() }.joinToString(", ")
    Row(
        modifier
            .enter(s, Entrance.FLY, at, turn, fx = if (fromRight) 320f else -320f, fy = 40f, fr = if (fromRight) 16f else -16f, toss = Toss(if (fromRight) 60f else -60f))
            .fillMaxWidth()
            .heightIn(min = if (big) 146.dp else 104.dp)
            .drawWithCache {
                val stubX = if (rtl) stub.toPx() else size.width - stub.toPx()
                val outline = ticketOutline(size, stubX, 12.dp.toPx(), 8.dp.toPx())
                val dashes = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                onDrawBehind {
                    ticketShadow(outline)
                    drawPath(outline, paper)
                    drawPath(outline, grain)
                    drawLine(RecapInk.Ink.copy(alpha = 0.3f), Offset(stubX, 16.dp.toPx()), Offset(stubX, size.height - 16.dp.toPx()), 2.dp.toPx(), pathEffect = dashes)
                }
            }
            .clearAndSetSemantics { contentDescription = said }
            .padding(bottom = covered),
    ) {
        Column(Modifier.weight(1f).align(Alignment.CenterVertically).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
            Text(number, fontSize = 12.sp, lineHeight = 1.em, fontWeight = FontWeight.Bold, letterSpacing = 0.01.em, color = RecapInk.Ink.copy(alpha = 0.62f), maxLines = 1)
            FitText(
                t.title, RecapType.h2.copy(lineHeight = 0.98.em), RecapInk.Ink, size = if (big) 34f else 27f, most = 1.2f,
                least = if (big) 24f / 34f else 20f / 27f, lines = if (big) 2 else 1, modifier = Modifier.padding(top = if (big) 5.dp else 4.dp),
            )
            if (t.artist.isNotBlank()) FitText(
                t.artist, TextStyle(lineHeight = 1.25.em), RecapInk.Ink.copy(alpha = 0.74f), size = if (big) 16f else 15f, most = 2f,
                least = 0.75f, lines = 1, modifier = Modifier.padding(top = if (big) 4.dp else 3.dp),
            )
        }
        // The day and its month on baselines of their own, as close as the mock sets them: 97 dp in all on a big ticket.
        Column(Modifier.width(stub).align(Alignment.CenterVertically).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.GraphicEq, null, tint = RecapInk.Ink.copy(alpha = 0.78f), modifier = Modifier.size(if (big) 20.dp else 17.dp))
            Text(
                w.number(LocalDate.ofEpochDay(t.day).dayOfMonth), style = RecapType.giant.copy(fontSize = fitted(if (big) 54f else 40f)),
                color = RecapInk.Ink, maxLines = 1, softWrap = false,
                modifier = Modifier.padding(top = if (big) 5.dp else 4.dp).baselineAt((daySize * 0.8f).dp, (daySize * 0.89f).dp),
            )
            Text(
                w.monthShort(t.day), style = RecapType.tag.copy(fontSize = fitted(18f)), color = RecapInk.Ink, maxLines = 1, softWrap = false,
                modifier = Modifier.padding(top = 3.dp).baselineAt((monthSize * 0.94f).dp, (monthSize * 1.17f).dp),
            )
        }
    }
}

/**
 * A ticket's words on at most [lines] lines: as large as [size] grows with the phone's text size, up to [most] times it, and
 * set smaller, down to [least] of that, where they would not fit, then only cut. On a phone 360 dp wide "Nothing's Gonna
 * Hurt You Baby" was cut to "Nothing's / Gonna Hurt …", and at text size 2.0 "Cigarettes After Sex" to "Cigarettes A…"
 * (3 Dec 2026). Lines break at spaces, as the text's own do.
 */
@Composable
private fun FitText(text: String, style: TextStyle, colour: Color, size: Float, most: Float, least: Float, lines: Int, modifier: Modifier = Modifier) {
    val largest = fittedDp(size, most)
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val measurer = rememberTextMeasurer()
        val room = constraints.maxWidth
        val fits = remember(text, style, room, largest, density) {
            var dp = largest
            while (dp > largest * least && measurer.measure(text, style.copy(fontSize = with(density) { dp.dp.toSp() }), constraints = Constraints(maxWidth = room)).lineCount > lines) dp -= 0.5f
            dp
        }
        Text(text, style = style.copy(fontSize = with(density) { fits.dp.toSp() }), color = colour, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

/** The year's other things only InterTune does, a line each under hairlines, from step [from], [step] apart. [words] hears how far their words reach. */
@Composable
private fun OnlyLines(lines: List<OnlyLine>, s: SlideScope, from: Float, step: Float = 0.3f, words: LineWordsReach? = null) {
    val r = s.shown.recap
    val w = s.words
    lines.forEachIndexed { i, line ->
        Extra(s, at = from + i * step, first = i == 0) {
            when (line) {
                OnlyLine.AUTO -> r.auto?.let { auto ->
                    val song = s.shown.song(auto.stuck.songId)
                    Lead { Sticker(song?.cover, 42.dp, s, how = null, turn = -5f) }
                    LineWords(
                        stringResource(R.string.recap_auto_title, song?.title.orEmpty()),
                        pluralStringResource(R.plurals.recap_auto_plays_since_line, auto.stuck.plays, w.number(auto.stuck.plays), w.day(auto.stuckFirstDay)), s, words,
                    )
                }
                OnlyLine.ROOMS -> r.rooms?.let { rooms ->
                    Lead { People(Modifier.size(44.dp, 38.dp)) }
                    LineWords(
                        pluralStringResource(R.plurals.recap_rooms, rooms.rooms, w.number(rooms.rooms), pluralStringResource(R.plurals.recap_people, rooms.people, w.number(rooms.people))),
                        stringResource(R.string.recap_listen_together), s, words,
                    )
                }
                OnlyLine.OWN_FILES -> r.localPlays?.let { plays ->
                    Lead { InkDisc(Icons.Rounded.SdCard) }
                    LineWords(pluralStringResource(R.plurals.recap_own_files, plays, w.number(plays)), stringResource(R.string.recap_own_files_line), s, words)
                }
                OnlyLine.WIDGET -> r.widgetPlays?.let { plays ->
                    Lead { InkDisc(Icons.Rounded.Widgets) }
                    LineWords(pluralStringResource(R.plurals.recap_widget_plays, plays, w.number(plays)), stringResource(R.string.recap_widget_line), s, words)
                }
            }
        }
    }
}

/**
 * The rooms' huddle on the paper flower, for a year with rooms and neither a song named by ear nor an Auto find. The spare
 * room goes above it and under the slide's last line (OnlySlide): the huddle and its lines stand together in the middle.
 */
@Composable
private fun ColumnScope.OnlyHero(s: SlideScope, room: SlideRoom) {
    val side = minOf(168.dp, room.width * 0.46f)
    Grow(room)
    Box(Modifier.fillMaxWidth().padding(vertical = 20.dp).height(side + 20.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(side).anchor(s, Spot.FOUND), contentAlignment = Alignment.Center) {
            Box(Modifier.enter(s, Entrance.UP, 1.2f).graphicsLayer { scaleX = 2.4f; scaleY = 2.4f }) { People(Modifier.size(44.dp, 38.dp)) }
        }
    }
}

/**
 * One more thing only InterTune does, on a line of its own under a hairline of ink: its picture in a slot of the same width
 * on every line ([Lead]), so that their words start in one place, and its words ([LineWords]).
 */
@Composable
private fun Extra(s: SlideScope, at: Float, first: Boolean, content: @Composable RowScope.() -> Unit) {
    Column(Modifier.enter(s, Entrance.UP, at)) {
        if (!first) Box(Modifier.fillMaxWidth().height(2.dp).background(RecapInk.Ink.copy(alpha = 0.18f)))
        // At least 6 dp over and under its words, which can take three lines with large text: at 1.3 in French two-line
        // words stood 5 dp from the hairline under them.
        Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LEAD_GAP),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(vertical = 6.dp), content = content,
        )
    }
}

/** A line's picture's slot, and the gap after it: where every line's words start. */
private val LEAD = 44.dp
private val LEAD_GAP = 14.dp

/** A line's picture, in its 44 dp slot. */
@Composable
private fun Lead(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.size(LEAD), contentAlignment = Alignment.Center, content = content)
}

/** An icon in lemon on a disc of ink, as the sound bars were. */
@Composable
private fun InkDisc(icon: ImageVector) {
    Box(Modifier.size(40.dp).background(RecapInk.Ink, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = RecapInk.Lemon, modifier = Modifier.size(21.dp))
    }
}

/**
 * A line's words: what it counts, in bold, and a quieter line under it, each on two lines where one is too short (at text
 * size 2.0 "of your own files" and "depuis le 15 octobre" were cut). [words] hears how far they reach across.
 */
@Composable
private fun RowScope.LineWords(main: String, quiet: String, s: SlideScope, words: LineWordsReach? = null) {
    val heard: (TextLayoutResult) -> Unit = { words?.let { w -> w.widest = maxOf(w.widest, it.size.width) } }
    Column(Modifier.weight(1f)) {
        Text(main, fontSize = 16.sp, lineHeight = 1.2.em, fontWeight = FontWeight.Bold, color = s.paper.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, onTextLayout = heard)
        Text(quiet, fontSize = 13.5.sp, lineHeight = 1.25.em, color = s.paper.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp), onTextLayout = heard)
    }
}

/** Three faces in a huddle, for the rooms: no one's in particular. */
@Composable
private fun People(modifier: Modifier) {
    Box(modifier) {
        listOf(RecapInk.Lemon to Offset(0f, 0f), RecapInk.Sky to Offset(20f, 3f), RecapInk.Mint to Offset(10f, 13f)).forEach { (colour, at) ->
            Box(Modifier.offset(at.x.dp, at.y.dp).size(24.dp).border(2.dp, RecapInk.White, CircleShape).padding(2.dp).background(colour, CircleShape))
        }
    }
}

/** Every song Auto brought, one dot each in the order they came, coming in once: kept ones in cream and bigger, liked ones ringed. */
@Composable
private fun Dots(auto: AutoFinds, s: SlideScope, modifier: Modifier, maxHeight: Dp) {
    BoxWithConstraints(modifier) {
        val n = auto.marks.size
        val width = maxWidth
        // As far apart as the room allows: 5.6 dp in the design's year of 1,733 songs, closer for
        // more, and bigger for a few, up to 12 dp.
        val fitting = sqrt(width.value * maxHeight.value / max(1, n)).dp
        val step = minOf(12.dp, maxOf(2.4.dp, fitting))
        val cols = max(1, floor(width / step).toInt())
        val rows = ceil(n / cols.toFloat()).toInt()
        s.arrives(RecapMotion.DOTS_FROM, if (s.still) 0 else (RecapMotion.DOTS_STEPS * RecapMotion.STEP_MS).toInt())
        Canvas(Modifier.fillMaxWidth().height(step * rows)) {
            val el = s.elapsed()
            val p = step.toPx()
            val k = p / 5.6.dp.toPx()
            val shown = if (s.still) (if (el > RecapMotion.DOTS_FROM * RecapMotion.STEP_MS) 1f else 0f)
            else ((el - RecapMotion.DOTS_FROM * RecapMotion.STEP_MS) / (RecapMotion.DOTS_STEPS * RecapMotion.STEP_MS)).coerceIn(0f, 1f)
            val upto = (shown * n).roundToInt()
            for (i in 0 until upto) {
                val m = auto.marks[i]
                val centre = Offset((i % cols) * p + p / 2, (i / cols) * p + p / 2)
                val fresh = if (s.still) 0f else max(0f, 1f - (upto - i) / 160f)
                if (m and AutoFinds.MARK_KEPT != 0) drawCircle(RecapInk.Cream, (2.35f + fresh * 1.6f) * k * density, centre)
                else drawCircle(RecapInk.Ink.copy(alpha = 0.3f), (1.45f + fresh) * k * density, centre)
                if (m and AutoFinds.MARK_LIKED != 0) drawCircle(RecapInk.Ink, 2.9f * k * density, centre, style = Stroke(1.3f * k * density))
            }
        }
    }
}

// ---- 6b: the one skipped most

/**
 * The song moved on from most often (Recap.mostSkipped), its own song playing under it, in
 * number one's layout but lighter (no wind-up, no confetti): the cover with a stamp on its corner,
 * its title, the skips counting up in the slide's plum, whether it was ever let play to the end,
 * and the next ones skipped most. Added 22 Nov 2026, the mock's v3 (his "feels empty underneath").
 */
@Composable
internal fun SkippedSlide(s: SlideScope) {
    val r = s.shown.recap
    val k = r.mostSkipped ?: return
    val c = s.paper
    val w = s.words
    val song = s.shown.song(k.songId)
    SlideColumn { room ->
        Kick(stringResource(R.string.recap_skipped_kick), s, at = 0.6f)
        val side = minOf(240.dp, room.width * 0.62f, room.height * 0.3f)
        Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp).height(side + 28.dp), contentAlignment = Alignment.Center) {
            // In from the side, as a skipped song goes, and the stamp lands on its corner.
            Sticker(song?.cover, side, s, Modifier.anchor(s, Spot.SKIP), how = Entrance.FLY, at = 1.2f, turn = 4f, fx = 420f, fy = 0f, fr = 24f)
            Tag(
                stringResource(R.string.recap_skipped_stamp), s, at = 2.4f, turn = -10f,
                modifier = Modifier.align(Alignment.BottomCenter).offset(x = side * 0.3f, y = (-4).dp),
            )
        }
        Words(song?.title.orEmpty(), s, at = 2.6f, step = 0.2f, style = RecapType.h1.copy(fontSize = 33.sp, lineHeight = 1.em), colour = c.ink)
        Text(
            song?.artists.orEmpty(), fontSize = 16.sp, lineHeight = 1.3.em, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp).enter(s, Entrance.UP, 3.2f),
        )
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            Counted(k.skips.toLong(), s, at = 3.4f, land = 5f, style = RecapType.giant.copy(fontSize = 92.sp), colour = c.accent, format = { w.number(it) })
            Text(
                pluralStringResource(R.plurals.recap_skipped_times, k.skips),
                fontSize = 28.sp, fontWeight = FontWeight.Black, color = c.ink, modifier = Modifier.padding(bottom = 14.dp).enter(s, Entrance.UP, 3.6f),
            )
        }
        Text(
            if (k.finished > 0) pluralStringResource(R.plurals.recap_skipped_finished, k.finished, w.number(k.finished.toLong()))
            else stringResource(R.string.recap_skipped_never),
            style = RecapType.line, color = c.ink, modifier = Modifier.enter(s, Entrance.UP, 4.2f),
        )
        // The next ones, as the artists slide lists its next four.
        if (k.more.isNotEmpty()) Column(Modifier.padding(top = 14.dp)) {
            k.more.forEachIndexed { i, m ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .enter(s, Entrance.FLY, 4.6f + i * 0.4f, fx = if (i % 2 == 1) -360f else 360f, fy = 0f, fr = if (i % 2 == 1) -12f else 12f),
                ) {
                    Text("${i + 2}", style = RecapType.tag.copy(fontSize = 24.sp), color = c.accent, modifier = Modifier.width(22.dp))
                    Sticker(s.shown.song(m.songId)?.cover, 44.dp, s, how = null, turn = listOf(-5f, 4f, -3f)[i % 3])
                    Text(s.shown.song(m.songId)?.title.orEmpty(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(w.skips(m.skips), fontSize = 14.sp, color = c.ink2)
                }
            }
        }
        Grow(room)
    }
}

// ---- 6, for someone with nothing only InterTune does: where the songs came from

/**
 * Where the year's plays came from (Recap.whereFrom), in Only on InterTune's place when there is
 * nothing for it, the first source's song playing under it: that source's share counting up beside
 * the song played most from it, "Mostly from" it on the accent's strip, a bar for each source with
 * the song played most from it, and since when, where the where-from began after the Recap's first
 * day. Added 22 Nov 2026, the mock's s6w; built for a listener of their own files as for anyone (his
 * "intertune has a lot of local music users").
 */
@Composable
internal fun WhereFromSlide(s: SlideScope) {
    val f = s.shown.recap.whereFrom ?: return
    val c = s.paper
    val w = s.words
    val percents = remember(f) { f.percents() }
    val first = f.rows.first()
    val song = s.shown.song(first.songId)
    SlideColumn { room ->
        Kick(stringResource(R.string.recap_from_kick), s, at = 0.6f)
        val side = minOf(112.dp, room.width * 0.28f)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.weight(1f)) {
                Counted(
                    percents.first().toLong(), s, at = 1.2f, land = 3f, style = RecapType.giant.copy(fontSize = 150.sp), colour = c.ink,
                    format = { w.number(it) }, fit = true, spot = Spot.FROM,
                )
                Text(
                    stringResource(R.string.recap_from_percent_mark), style = RecapType.giant.copy(fontSize = 60.sp), color = c.ink,
                    modifier = Modifier.padding(start = 2.dp, bottom = 20.dp).enter(s, Entrance.UP, 2.6f),
                )
            }
            Sticker(song?.cover, side, s, at = 2.0f, turn = 7f, fx = 300f, fy = -80f, fr = 30f)
        }
        val (before, after) = around(stringResource(R.string.recap_from_mostly, MARK))
        Words(
            before, s, at = 2.4f, style = RecapType.h2, colour = c.ink, strip = stringResource(headlineOf(first.source)), after = after,
            stripAt = 3.1f, stripTurn = -3f, modifier = Modifier.padding(bottom = 8.dp),
        )
        Text(
            w.bold(R.string.recap_from_top, song?.title.orEmpty() to true, w.plays(first.songPlays) to false),
            style = RecapType.line, color = c.ink, modifier = Modifier.enter(s, Entrance.UP, 3.5f),
        )
        Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            f.rows.forEachIndexed { i, row ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .enter(s, Entrance.FLY, 3.9f + i * 0.28f, fx = if (i % 2 == 1) -360f else 360f, fy = 0f, fr = 0f),
                ) {
                    Sticker(s.shown.song(row.songId)?.cover, 44.dp, s, how = null, turn = listOf(-5f, 4f, -3f, 5f, -4f)[i % 5])
                    Text(
                        stringResource(labelOf(row.source)), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(minOf(126.dp, room.width * 0.34f)),
                    )
                    // The first source's bar in the accent, the others in ink, each as long as its share of the first's.
                    Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(RecapInk.Ink.copy(alpha = 0.13f))) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((percents[i].toFloat() / percents.first().coerceAtLeast(1)).coerceIn(0.04f, 1f))
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (i == 0) c.accent else RecapInk.Ink),
                        )
                    }
                    Text(
                        stringResource(R.string.recap_from_percent, w.number(percents[i].toLong())), style = RecapType.tag.copy(fontSize = 21.sp),
                        color = c.ink, maxLines = 1, softWrap = false,
                    )
                }
            }
        }
        f.sinceDay?.let { since ->
            Text(
                stringResource(R.string.recap_from_since, w.day(since)), style = RecapType.quiet, color = c.ink2,
                modifier = Modifier.padding(top = 14.dp).enter(s, Entrance.UP, 5.6f),
            )
        }
        Grow(room)
    }
}

/** A source's name on its row. */
private fun labelOf(source: WhereFrom.Source): Int = when (source) {
    WhereFrom.Source.PLAYLISTS -> R.string.recap_from_playlists
    WhereFrom.Source.RADIOS -> R.string.recap_from_radios
    WhereFrom.Source.SEARCH -> R.string.recap_from_search
    WhereFrom.Source.LIBRARY -> R.string.recap_from_library
    WhereFrom.Source.HOME -> R.string.recap_from_home
    WhereFrom.Source.REST -> R.string.recap_from_rest
}

/** A source as the headline's "Mostly from" names it. */
private fun headlineOf(source: WhereFrom.Source): Int = when (source) {
    WhereFrom.Source.PLAYLISTS -> R.string.recap_from_in_playlists
    WhereFrom.Source.RADIOS -> R.string.recap_from_in_radios
    WhereFrom.Source.SEARCH -> R.string.recap_from_in_search
    WhereFrom.Source.LIBRARY -> R.string.recap_from_in_library
    WhereFrom.Source.HOME -> R.string.recap_from_in_home
    WhereFrom.Source.REST -> R.string.recap_from_in_rest
}

// ---- 7: the countdown

@Composable
internal fun CountdownSlide(s: SlideScope, step: Int) {
    val r = s.shown.recap
    val c = s.paper
    val w = s.words
    val rank = r.topSongs.size - step
    val song = s.shown.song(r.topSongs[rank - 1].songId)
    val density = LocalDensity.current
    SlideColumn(fitContent = true) { room ->
        Kick(stringResource(R.string.recap_top_songs_kick), s, at = 0.6f)
        val stage = minOf(200.dp, room.height * 0.28f)
        val side = minOf(190.dp, room.width * 0.52f, stage - 10.dp)
        val odd = step % 2 == 1
        Box(Modifier.fillMaxWidth().height(stage).padding(bottom = 0.dp)) {
            Text(
                "$rank",
                style = RecapType.giant.copy(
                    fontSize = with(density) { (stage * 1.25f).toSp() },
                    shadow = Shadow(RecapInk.White, Offset(with(density) { 6.dp.toPx() }, with(density) { 7.dp.toPx() }), 0f),
                ),
                color = RecapInk.Ink,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
                // Taller than its stage, as the design's is: measured at its own height, so that its foot is not cut.
                modifier = Modifier
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .offset(x = (-6).dp, y = -(stage * 0.14f))
                    .anchor(s, Spot.NUMERAL)
                    .enter(s, Entrance.SLAP, 1f, -4f),
            )
            Sticker(
                song?.cover, side, s, Modifier.align(Alignment.TopEnd).padding(end = 2.dp, top = 4.dp).anchor(s, Spot.STAGE),
                at = 1.5f, turn = if (odd) -5f else 5f, fx = 280f, fy = -60f, fr = if (odd) -40f else 40f,
                toss = Toss(if (odd) -300f else -360f, if (odd) 300f else -200f, 40f),
            )
        }
        Spacer(Modifier.height(12.dp))
        // Measured, every step's song stands here at once and the tallest decides: each step is drawn at the same size, so
        // that the list under them stays where it is from one step to the next (steadyCountdown), at any text size.
        if (room.measuring) Box { for (k in 0 until r.topSongs.size - 1) Column { CountdownSong(s, k) } }
        else CountdownSong(s, step)
        Grow(room)
        // The list comes in once, at its first step; after that it stays where it is and only the row revealed
        // now pops in (steadyCountdown). The step going hides its copy, so no fading, growing one shows behind.
        val steady = steadyCountdown(s.page)
        Column(Modifier.graphicsLayer {
            val going = s.stage.leaving?.page?.visit == s.page.visit
            alpha = if (going && steadyCountdown(s.stage.current)) 0f else 1f
        }) {
            for (place in 1..r.topSongs.size) {
                val other = r.topSongs[place - 1]
                val now = place == rank
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .then(
                            when {
                                !steady -> Modifier.enter(s, Entrance.UP, 4.4f + (place - 1) * 0.12f)
                                now -> Modifier.enter(s, Entrance.POP, 0.6f)
                                else -> Modifier
                            }
                        )
                        .fillMaxWidth()
                        // 32 dp, or as tall as larger text needs: at text size 2.0 a fixed 32 cut the feet off its letters
                        // ("plays" read "plavs", 4 Dec 2026). Its lines are set in em, as the phone's text size draws them.
                        .heightIn(min = 32.dp)
                        .then(if (now) Modifier.background(RecapInk.Ink, RoundedCornerShape(8.dp)) else Modifier)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    val ink = if (now) RecapInk.Cream else c.ink
                    Text("$place", style = RecapType.tag.copy(fontSize = 18.sp), color = ink, modifier = Modifier.width(16.dp))
                    if (place < rank) {
                        // Still to come: hidden, a blur and a bar.
                        Box(Modifier.size(26.dp).clip(RoundedCornerShape(5.dp))) {
                            AsyncImage(
                                s.shown.song(other.songId)?.cover, null, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(6.dp) else Modifier.graphicsLayer { alpha = 0.3f }),
                            )
                        }
                        Box(Modifier.fillMaxWidth(listOf(0.44f, 0.56f, 0.36f, 0.5f)[(place - 1) % 4]).height(9.dp).background(RecapInk.Ink.copy(alpha = 0.2f), RoundedCornerShape(5.dp)))
                    } else {
                        AsyncImage(s.shown.song(other.songId)?.cover, null, contentScale = ContentScale.Crop, modifier = Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFDDDAD3)))
                        Text(s.shown.song(other.songId)?.title.orEmpty(), fontSize = 14.5.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Medium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(w.plays(other.plays), fontSize = 12.5.sp, lineHeight = 1.25.em, color = if (now) RecapInk.Cream.copy(alpha = 0.75f) else c.ink2, maxLines = 1)
                    }
                }
            }
        }
        @Composable
        fun TapFor(rank: Int) = Text(
            if (rank > 2) stringResource(R.string.recap_tap_for_number, w.number(rank - 1)) else stringResource(R.string.recap_tap_for_one),
            fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink2, modifier = Modifier.padding(top = 10.dp).enter(s, Entrance.FADE, 5.2f),
        )
        // Measured, the taller of what it says at each step, as the songs above.
        if (room.measuring) Box { TapFor(3); TapFor(2) } else TapFor(rank)
    }
}

/** A step's song under its number: its title, its artists, its plays and the line about it. */
@Composable
private fun CountdownSong(s: SlideScope, step: Int) {
    val r = s.shown.recap
    val c = s.paper
    val w = s.words
    val top = r.topSongs[r.topSongs.size - step - 1]
    val song = s.shown.song(top.songId)
    val line = remember(r) { RecapStory.countdown(r.topSongs) }.getOrNull(step)
    Words(song?.title.orEmpty(), s, at = 2.1f, step = 0.18f, style = RecapType.h1.copy(fontSize = 31.sp, lineHeight = 1.em), colour = c.ink)
    Text(song?.artists.orEmpty(), fontSize = 15.5.sp, lineHeight = 1.3.em, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp, bottom = 8.dp).enter(s, Entrance.UP, 2.9f))
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp).enter(s, Entrance.UP, 3.1f)) {
        Counted(top.plays.toLong(), s, at = 3.1f, land = 4f, style = RecapType.giant.copy(fontSize = 38.sp), colour = c.ink, format = { w.number(it) })
        Text(pluralStringResource(R.plurals.recap_plays_unit, top.plays), style = RecapType.tag.copy(fontSize = 26.sp), color = c.ink, modifier = Modifier.padding(bottom = 4.dp))
    }
    line?.let { Text(countdownWords(it, w), style = RecapType.line, color = c.ink, modifier = Modifier.enter(s, Entrance.UP, 3.6f)) }
}

@Composable
private fun countdownWords(line: CountdownLine, w: RecapWords): String = when (line) {
    // "57 of its 62 plays": the plural follows the song's plays in all.
    is CountdownLine.Month -> pluralStringResource(R.plurals.recap_line_month, line.of, w.number(line.plays), w.number(line.of), w.month(line.month))
    is CountdownLine.Days -> pluralStringResource(R.plurals.recap_line_days, line.days, w.number(line.days))
    is CountdownLine.Minutes -> pluralStringResource(R.plurals.recap_line_minutes, w.quantity(line.minutes), w.number(line.minutes))
    is CountdownLine.FoundDay -> pluralStringResource(R.plurals.recap_line_found_day, line.plays, w.number(line.plays), w.day(line.day))
    is CountdownLine.InARow -> pluralStringResource(R.plurals.recap_line_in_a_row, line.times, w.number(line.times), w.day(line.day))
    is CountdownLine.BestDay -> pluralStringResource(R.plurals.recap_line_best_day, line.plays, w.number(line.plays), w.day(line.day))
    is CountdownLine.FirstHeard -> stringResource(R.string.recap_line_first, w.day(line.day))
}

// ---- 8: number one

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NumberOneSlide(s: SlideScope, sharing: Boolean, onShare: () -> Unit) {
    val r = s.shown.recap
    val top = r.topSongs.first()
    val c = s.paper
    val w = s.words
    val song = s.shown.song(top.songId)
    // Measured to fit: at text size 2.0 the line about the day it was found ran under the screen (4 Dec 2026).
    SlideColumn(fitContent = true) { room ->
        // Its confetti passes behind every line of its words (Modifier.overConfetti): falling over them, it made them hard to
        // read. Each layout of the slide (measured, drawn) keeps its own.
        val foundLines = remember { TextLines() }
        Kick(stringResource(R.string.recap_number_one_kick), s, at = 0.6f, modifier = Modifier.overConfetti(s, "kick", 0.6f))
        val side = minOf(260.dp, room.width * 0.72f, room.height * 0.36f)
        Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp).height(side + 28.dp), contentAlignment = Alignment.Center) {
            Sticker(song?.cover, side, s, Modifier.anchor(s, Spot.HERO), how = Entrance.BOOM, at = 3f, turn = -3f, toss = Toss(0f, 600f, 40f))
        }
        Words(song?.title.orEmpty(), s, at = 3.8f, step = 0.2f, style = RecapType.h1.copy(fontSize = 33.sp, lineHeight = 1.em), colour = c.ink, behind = "title")
        Text(
            song?.artists.orEmpty(), fontSize = 16.sp, lineHeight = 1.3.em, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp).overConfetti(s, "artists", 4.6f).enter(s, Entrance.UP, 4.6f),
        )
        // The plays and Share this on one line where they fit, the button under them where they do not.
        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Counted(
                    top.plays.toLong(), s, at = 4.8f, land = 6f, style = RecapType.giant.copy(fontSize = 92.sp), colour = c.accent, format = { w.number(it) },
                    modifier = Modifier.overConfetti(s, "plays", 4.8f),
                )
                Text(
                    pluralStringResource(R.plurals.recap_plays_unit, top.plays), style = RecapType.tag.copy(fontSize = 28.sp), color = c.ink,
                    modifier = Modifier.padding(bottom = 14.dp).overConfetti(s, "unit", 5f).enter(s, Entrance.UP, 5f),
                )
            }
            ShareButton(s, sharing, at = 6.4f, onClick = onShare, modifier = Modifier.padding(bottom = 12.dp))
        }
        // Played in the log's first days, it may have been known for years: then only when it was first played here.
        val found = if (top.fromTheStart) {
            stringResource(R.string.recap_line_first, w.day(top.firstHeardDay))
        } else {
            stringResource(R.string.recap_found_on, w.day(top.firstHeardDay), w.time(top.firstHeardMinute))
        }
        val day = RecapStory.numberOneDay(top)?.let {
            " " + pluralStringResource(if (it.inARow) R.plurals.recap_in_a_row_on else R.plurals.recap_times_on, it.times, w.day(it.day), w.number(it.times))
        }.orEmpty()
        Text(
            found + day, style = RecapType.line, color = c.ink, onTextLayout = { foundLines.layout = it },
            modifier = Modifier.overConfetti(s, "found", 5.6f) { foundLines.layout }.enter(s, Entrance.UP, 5.6f),
        )
        Grow(room)
    }
}

// ---- 9: the year on one card

@Composable
internal fun CardSlide(s: SlideScope, card: Bitmap?, sharing: Boolean, onShare: () -> Unit, playlist: PlaylistFlow, onOpenPlaylist: (String) -> Unit) {
    SlideColumn { room ->
        val width = RecapFit.cardWidth(room.width, room.height, playlist.copyMayBeOffered)
        Box(
            Modifier
                .padding(top = RecapFit.CARD_TOP)
                .align(Alignment.CenterHorizontally)
                .enter(s, Entrance.DROP, 0.8f, -2f)
                .width(width)
                .aspectRatio(9f / 16f)
                .shadow(18.dp, RoundedCornerShape(14.dp), ambientColor = RecapInk.Shade, spotColor = RecapInk.Shade)
                .background(RecapInk.White, RoundedCornerShape(14.dp))
                .padding(5.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(RecapInk.Blue),
        ) {
            card?.let { Image(it.asImageBitmap(), stringResource(R.string.recap_card_described), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        ShareButton(s, sharing, at = 3f, onClick = onShare, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = RecapFit.SHARE_GAP))
        // Save as a playlist goes under Share this, which stays directly under the card.
        PlaylistRows(s, playlist, onOpenPlaylist)
    }
}

// ---- 10: thank you

/**
 * The thank-you words and the see-you line at most this many times their usual size, at the steps the Thanks slide takes
 * where the floor is not enough: drawn at the floor (RecapFit.LEAST), still a little larger than usual.
 */
internal const val THANKS_MOST = 1.45f

/** The size the design draws the thank-you title at, on one line. */
internal val THANKS_TITLE_SIZE = 84.sp

/**
 * The thank-you title's hard shadow, as much smaller as the title is drawn than the design's [THANKS_TITLE_SIZE]: 5 dp
 * across and 6 down at that size. Where the slide draws the title at a heading's size to fit, the full offset left the
 * words looking printed twice ("Merci" in French at text size 1.3 on a 360 dp phone, 5 Dec 2026).
 */
internal fun thanksTitleShadow(size: TextUnit, density: Density): Shadow {
    val scale = size.value / THANKS_TITLE_SIZE.value
    return Shadow(RecapInk.Ink, with(density) { Offset(5.dp.toPx() * scale, 6.dp.toPx() * scale) }, 0f)
}

@Composable
internal fun ThanksSlide(s: SlideScope, onAgain: () -> Unit, onDone: () -> Unit) {
    val r = s.shown.recap
    val first = s.shown.song(r.firstSong.songId)?.title.orEmpty()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val title = stringResource(R.string.recap_thanks_title)
    // Real px: the burst and the squiggle keep 4 dp clear on a slide drawn smaller to fit too.
    val air = 4f * LocalContext.current.resources.displayMetrics.density
    // Measured to fit, so that "See you next December", Watch again and Done are on the screen: at text size 2.0 they were
    // under it (4 Dec 2026). Where even the floor leaves them under it (French at 2.0 on a phone 360 dp wide), a step fewer:
    // the title at the size of every slide's heading, and the thank-you words and the see-you line at most THANKS_MOST times
    // their usual size. Where a first song's long title makes the see-you line four lines even so, a second (tight): the
    // card's gaps and the lines of its words closer, the gaps round the see-you line at their least (5 Dec 2026).
    SlideColumn(fitContent = true, fewest = 2) { room ->
        val tight = room.fewer > 1
        // The title starts under the play triangle the shapes hang high on the left (Choreography, THANKS: C), 8 dp clear of
        // its lowest point at any size the slide is drawn: drawn smaller to fit at text size 2.0, the title rose under it and
        // the triangle covered its first letter (4 Dec 2026).
        val drawn = LocalDensity.current.density / density.density
        val stage = s.stage
        val clear = with(density) {
            (stage.pieceY(Choreography.THANKS_TRI_Y) + Choreography.under(Paper.TRI, Choreography.THANKS_TRI_SIZE, ActorId.C) * stage.unit - stage.top).toDp()
        } - SLIDE_TOP + 8.dp
        Spacer(Modifier.height(maxOf(if (room.tall) 8.dp else 18.dp, clear / drawn)))
        Spacer(Modifier.weight(1f))
        // The design's 84 sp, on one line: a little smaller where the words and the gap Words puts
        // between them are wider than the slide. Wrapped on a 393 dp phone, "Thank you" took two
        // lines and pushed the signed words down onto the squiggle under "Mel" (notes of 25 Oct 2026).
        fun titled(size: TextUnit) = RecapType.h1.copy(fontSize = size, lineHeight = 0.92.em, shadow = thanksTitleShadow(size, density))
        val big = titled(if (room.fewer > 0) RecapType.h1.fontSize else THANKS_TITLE_SIZE)
        val roomPx = with(density) { room.width.toPx() }
        val wide = remember(title, roomPx, density, room.fewer) {
            val words = title.split(' ').filter { it.isNotEmpty() }
            val gap = with(density) { wordGap(big).toPx() }
            words.sumOf { measurer.measure(it, big, maxLines = 1, softWrap = false).size.width } + gap * (words.size - 1).coerceAtLeast(0)
        }
        Words(
            title, s, at = 1f, step = 0.35f,
            style = if (wide <= roomPx) big else titled(big.fontSize * (roomPx / wide * 0.98f)),
            colour = RecapInk.Cream,
        )
        // Where the card and the see-you line rest, for the burst and the squiggle to sit by them (ThanksPieces), on the
        // layout drawn only (one measured is never placed).
        val spots = remember { ThanksSpots() }
        val zoomed = LocalDensity.current
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val inside = with(zoomed) { ThanksInside(18.dp.toPx(), (if (tight) 12.dp else 18.dp).toPx(), (if (tight) 6.dp else 10.dp).toPx()) }
        fun place() {
            val card = spots.card ?: return
            if (spots.seeYouTop.isNaN() || spots.mel.height == 0) return
            val mel = ThanksPieces.mel(card, spots.mel.width.toFloat(), spots.mel.height.toFloat(), inside, rtl)
            val burst = ThanksPieces.burst(card, mel.top - inside.gap, spots.seeYouTop, stage.unit, drawn, air, rtl)
            s.stage.anchors.put(s.visit, Spot.THANKS_BURST, burst)
            s.stage.anchors.put(s.visit, Spot.THANKS_SQUIGGLE, ThanksPieces.squiggle(card, mel, burst, spots.seeYouTop, stage.unit, drawn, air, rtl))
        }
        // The thank-you words, signed, in the design's box.
        Column(
            Modifier
                .padding(top = if (tight) 16.dp else 22.dp, bottom = if (tight) 8.dp else 14.dp)
                // Where it rests, before it flies in.
                .onGloballyPositioned { spots.card = it.boundsInRoot(); place() }
                .enter(s, Entrance.FLY, 2f, -1.2f, fy = 300f, fr = 8f)
                .fillMaxWidth()
                .drawBehind {
                    drawRoundRect(
                        RecapInk.Ink.copy(alpha = 0.55f),
                        cornerRadius = CornerRadius(8.dp.toPx()),
                        style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))),
                    )
                }
                .background(RecapInk.Cream.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                .padding(start = 18.dp, end = 18.dp, top = if (tight) 14.dp else 20.dp, bottom = if (tight) 12.dp else 18.dp)
        ) {
            Text(stringResource(R.string.recap_thanks_words), fontSize = if (room.fewer > 0) fitted(18f, THANKS_MOST) else 18.sp, lineHeight = if (tight) 1.3.em else 1.45.em, color = RecapInk.Ink)
            Text(
                stringResource(R.string.recap_thanks_signature), style = RecapType.tag.copy(fontSize = 24.sp), color = RecapInk.Ink,
                modifier = Modifier.padding(top = if (tight) 6.dp else 10.dp).onGloballyPositioned { spots.mel = it.size; place() },
            )
        }
        if (tight) {
            Spacer(Modifier.height(8.dp))
            Spacer(Modifier.weight(1f))
        } else {
            Grow(room)
        }
        Text(
            stringResource(if (r.firstYear) R.string.recap_see_you_first else R.string.recap_see_you_year, first),
            style = when {
                tight -> RecapType.quiet.copy(fontSize = fitted(14.5f, THANKS_MOST), lineHeight = 1.3.em)
                room.fewer > 0 -> RecapType.quiet.copy(fontSize = fitted(14.5f, THANKS_MOST))
                else -> RecapType.quiet
            },
            color = s.paper.ink2,
            modifier = Modifier
                .onGloballyPositioned { spots.seeYouTop = it.boundsInRoot().top; place() }
                .enter(s, Entrance.UP, 3.4f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 14.dp).enter(s, Entrance.UP, 3.8f)) {
            Text(
                stringResource(R.string.recap_watch_again), style = RecapType.button, color = RecapInk.Ink,
                modifier = Modifier
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(RecapInk.Ink.copy(alpha = 0.14f))
                    .border(2.dp, RecapInk.Ink, RoundedCornerShape(23.dp))
                    .recapClick(onAgain)
                    .padding(horizontal = 22.dp)
                    .wrapCentre(),
            )
            Text(
                stringResource(R.string.recap_done), style = RecapType.button, color = RecapInk.Cream,
                modifier = Modifier
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(RecapInk.Ink)
                    .recapClick(onDone)
                    .padding(horizontal = 22.dp)
                    .wrapCentre(),
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Where the thank-you page's card, its signature and its see-you line were laid out, in px (ThanksSlide). */
private class ThanksSpots {
    var card: Rect? = null
    var mel = IntSize.Zero
    var seeYouTop = Float.NaN
}

/** The card's padding at its side and its foot, and the gap over the signature, in px as the card is drawn. */
internal class ThanksInside(val side: Float, val foot: Float, val gap: Float)

/**
 * Where the thank-you page's burst (B) and squiggle (Q) go, by its card, as the design has them (Choreography's THANKS): on a
 * phone of the design's size the burst's middle [BURST_IN] in from the card's right edge and [BURST_DOWN] under its foot, the
 * squiggle's [SQUIGGLE_IN] in from its left edge and [SQUIGGLE_DOWN] under it (the design's pixels), drawn as much smaller as
 * the slide is. Where the room under the card is short (large text, a small phone), the burst rises onto the card's corner,
 * smaller where the room between the words and the see-you line needs it, and the squiggle goes beside the signature: placed
 * on the design's 736, the burst covered the see-you line and the squiggle the words' last line (360 dp, text size 2.0,
 * 4 Dec 2026). Each a box in px, whose middle is the piece's and whose width its size (Pose.fit). On a page that reads from
 * the right, the other way round.
 */
internal object ThanksPieces {
    const val BURST = 92f
    const val BURST_IN = 38f
    const val BURST_DOWN = 33f
    const val SQUIGGLE = 90f
    const val SQUIGGLE_IN = 86f
    const val SQUIGGLE_DOWN = 25f

    /** How far the squiggle reaches up or down from its middle, for each px of its width: its curve and its stroke, turned -8 degrees and 4 more at rest. */
    const val SQUIGGLE_HALF = 0.16f

    /** How far it reaches to either side, for each px of its width. */
    const val SQUIGGLE_SIDE = 0.49f

    /** The burst and the squiggle never smaller than these shares of their size: below them, they would read as specks. */
    const val BURST_LEAST = 0.5f
    const val SQUIGGLE_LEAST = 0.4f

    /** The signature's box: at the foot of the card, on the side the page starts from, [width] by [height] px. */
    fun mel(card: Rect, width: Float, height: Float, inside: ThanksInside, rtl: Boolean): Rect {
        val bottom = card.bottom - inside.foot
        val left = if (rtl) card.right - inside.side - width else card.left + inside.side
        return Rect(left, bottom - height, left + width, bottom)
    }

    /**
     * The burst's box: [card] the card, [wordsFoot] the foot of the thank-you words, [seeYouTop] the top of the see-you line,
     * [unit] px for one of the design's, [drawn] how much smaller the slide is drawn, [air] px kept clear; all in px.
     */
    fun burst(card: Rect, wordsFoot: Float, seeYouTop: Float, unit: Float, drawn: Float, air: Float, rtl: Boolean): Rect {
        val reach = PaperShapes.reach(Paper.BURST)
        val drift = RecapMotion.Rest.drift.getValue(ActorId.B).ay * unit
        val most = BURST * unit * drawn
        val top = wordsFoot + air + drift
        val bottom = seeYouTop - air - drift
        val side = minOf(most, (bottom - top) / (2f * reach)).coerceAtLeast(most * BURST_LEAST)
        val x = if (rtl) card.left + BURST_IN * unit * drawn else card.right - BURST_IN * unit * drawn
        val y = minOf(card.bottom + BURST_DOWN * unit * drawn, bottom - reach * side)
        return Rect(x - side / 2f, y - side / 2f, x + side / 2f, y + side / 2f)
    }

    /**
     * The squiggle's box: under the card where the room above the see-you line ([seeYouTop]) holds it, as the design has
     * it; else beside the signature ([mel]), on its line, never as far as the [burst]. All in px, as for [burst].
     */
    fun squiggle(card: Rect, mel: Rect, burst: Rect, seeYouTop: Float, unit: Float, drawn: Float, air: Float, rtl: Boolean): Rect {
        val most = SQUIGGLE * unit * drawn
        val d = RecapMotion.Rest.drift.getValue(ActorId.Q)
        val half = SQUIGGLE_HALF * most + d.ay * unit
        val under = card.bottom + SQUIGGLE_DOWN * unit * drawn
        if (under + half <= seeYouTop - air) {
            val x = if (rtl) card.right - SQUIGGLE_IN * unit * drawn else card.left + SQUIGGLE_IN * unit * drawn
            return box(x, under, most)
        }
        // Beside the signature: from its end, as far as the burst leaves room for, the drift of both counted.
        val way = if (rtl) -1f else 1f
        val burstReach = PaperShapes.reach(Paper.BURST) * burst.width + RecapMotion.Rest.drift.getValue(ActorId.B).ax * unit
        val start = (if (rtl) mel.left else mel.right) + way * (air + d.ax * unit)
        val end = burst.center.x - way * (burstReach + air + d.ax * unit)
        val width = minOf(most, way * (end - start) / (2f * SQUIGGLE_SIDE)).coerceAtLeast(most * SQUIGGLE_LEAST)
        return box(start + way * SQUIGGLE_SIDE * width, mel.center.y, width)
    }

    private fun box(x: Float, y: Float, width: Float) = Rect(x - width / 2f, y - width * 22f / 150f, x + width / 2f, y + width * 22f / 150f)
}
