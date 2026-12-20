/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.dialog

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.together.RoomColours
import com.dd3boh.outertune.together.TogetherSession
import com.dd3boh.outertune.ui.player.emojiStyle
import com.dd3boh.outertune.ui.utils.Animations
import kotlinx.coroutines.channels.Channel
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Where each emoji's button stands on the room's screen, for the one just tapped to fly from under the finger. */
internal class RisingSpots {
    private val buttons = HashMap<String, LayoutCoordinates>()

    fun place(emoji: String, button: LayoutCoordinates) {
        buttons[emoji] = button
    }

    /** The middle of [emoji]'s button, as [layer] measures; null where there is none on screen. */
    fun middleOf(emoji: String, layer: LayoutCoordinates): Offset? {
        val button = buttons[emoji]?.takeIf { it.isAttached && layer.isAttached } ?: return null
        return layer.localPositionOf(button, Offset(button.size.width / 2f, button.size.height / 2f))
    }
}

/**
 * The room's emojis flying up its screen (his word of 14 Dec 2026: "we should be able to spam them in the room and like they
 * float up", "for everyone in the room screen"): this phone's from the button tapped, everyone else's from the bottom, the
 * first of a run with the name of who sends them, on their colour with Unreleased.ROOM_PROFILE. Over the whole page and never
 * in the way of a tap.
 *
 * All of them in one drawing, which alone is drawn again each frame, and only while something flies: with a composable
 * each, a room having fun would be the slowest screen of the app.
 */
@Composable
internal fun RisingReactions(room: TogetherSession, spots: RisingSpots, modifier: Modifier = Modifier) {
    if (!Unreleased.ROOM_REACTIONS) return
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val picture = emojiStyle(Flight.SIZE.dp)
    val nameStyle = MaterialTheme.typography.labelSmall
    val nameBack = MaterialTheme.colorScheme.inverseSurface
    val nameColor = MaterialTheme.colorScheme.inverseOnSurface
    val flights = remember(room) { Flights() }
    val pictures = remember(density) { HashMap<String, TextLayoutResult>() }
    val names = remember(density, nameStyle) { HashMap<String, TextLayoutResult>() }
    // Each sender's photo as the drawing takes it, made once a photo.
    val faces = remember(room) { HashMap<Bitmap, ImageBitmap>() }
    val layer = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val frame = remember { mutableLongStateOf(0L) }
    val off = remember(room) { Channel<Unit>(Channel.CONFLATED) }
    // Whose colour each pill takes (Unreleased.ROOM_PROFILE): the sender's as the room knows it now.
    val status by room.status.collectAsState()
    LaunchedEffect(room, density) {
        room.risingReactions.collect { rising ->
            val page = layer[0]?.takeIf { it.isAttached } ?: return@collect
            val wait = (rising.at - System.currentTimeMillis()).coerceIn(0L, MOST_WAIT_MS)
            val set = flights.add(
                rising.emoji, rising.name, SystemClock.uptimeMillis() + wait, own = rising.own, key = rising.key,
                from = if (rising.own) spots.middleOf(rising.emoji, page) else null,
                page = Size(page.size.width.toFloat(), page.size.height.toFloat()), dp = density.density, still = Animations.off,
            )
            if (set) off.trySend(Unit)
        }
    }
    LaunchedEffect(room) {
        for (one in off) while (flights.any) withFrameMillis { now ->
            flights.land(now)
            frame.longValue = now
        }
    }
    // A layer of its own, or each frame would draw the whole sheet again.
    Canvas(modifier.onGloballyPositioned { layer[0] = it }.graphicsLayer().clearAndSetSemantics { }) {
        val now = frame.longValue
        val looks = if (Unreleased.ROOM_PROFILE) status.members else emptyList()
        flights.forEach { flight ->
            val t = (now - flight.startMs) / 1000f
            if (t < 0f || t > flight.seconds) return@forEach
            if (pictures.size > MOST_PICTURES) pictures.clear()
            val drawn = pictures.getOrPut(flight.emoji) { measurer.measure(flight.emoji, picture) }
            val at = flight.at(t)
            val alpha = flight.alpha(t)
            val size = flight.scale(t)
            withTransform({
                translate(at.x, at.y)
                rotate(flight.tilt(t), pivot = Offset.Zero)
                scale(size, size, pivot = Offset.Zero)
            }) {
                // An emoji keeps its own colours whatever the text's is, but with none at all it would not fade either.
                drawText(drawn, color = Color.Black, topLeft = Offset(-drawn.size.width / 2f, -drawn.size.height / 2f), alpha = alpha)
            }
            val name = flight.name ?: return@forEach
            if (names.size > MOST_PICTURES) names.clear()
            val label = names.getOrPut(name) {
                measurer.measure(name, nameStyle, overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = 120.dp.roundToPx()))
            }
            // The sender's colour (RoomColours) and their photo before their name, as their circle has them; the plain pill
            // for someone gone by now.
            val sender = flight.key?.let { key -> looks.firstOrNull { it.key == key } }
            val colour = sender?.colour
            if (faces.size > MOST_PICTURES) faces.clear()
            val face = sender?.photo?.let { bitmap -> faces.getOrPut(bitmap) { bitmap.asImageBitmap() } }
            val dot = if (face != null) label.size.height.toFloat() else 0f
            val before = if (face != null) 3.dp.toPx() + dot + 4.dp.toPx() else 7.dp.toPx()
            val pill = Size(before + label.size.width + 7.dp.toPx(), label.size.height + 4.dp.toPx())
            val left = (at.x - pill.width / 2).coerceIn(0f, (this.size.width - pill.width).coerceAtLeast(0f))
            val top = at.y + drawn.size.height * size / 2 + 1.dp.toPx()
            val back = colour?.let { Color(RoomColours.FILLS[it]) } ?: nameBack
            drawRoundRect(back, Offset(left, top), pill, CornerRadius(pill.height / 2), alpha = alpha * (if (colour != null) 1f else 0.85f))
            if (face != null) {
                val x = left + 3.dp.toPx()
                val y = top + 2.dp.toPx()
                clipPath(Path().apply { addOval(Rect(x, y, x + dot, y + dot)) }) {
                    drawImage(
                        face, srcOffset = IntOffset.Zero, srcSize = IntSize(face.width, face.height),
                        dstOffset = IntOffset(x.roundToInt(), y.roundToInt()), dstSize = IntSize(dot.roundToInt(), dot.roundToInt()), alpha = alpha,
                    )
                }
            }
            drawText(label, color = colour?.let { Color(RoomColours.INKS[it]) } ?: nameColor, topLeft = Offset(left + before, top + 2.dp.toPx()), alpha = alpha)
        }
    }
}

private const val MOST_WAIT_MS = 1_500L
private const val MOST_PICTURES = 60

/** What flies now, the first off first. Main thread. */
internal class Flights(private val chance: Random = Random.Default) {
    private val flying = ArrayList<Flight>()

    val any: Boolean get() = flying.isNotEmpty()
    val size: Int get() = flying.size

    fun forEach(each: (Flight) -> Unit) {
        for (i in flying.indices) each(flying[i])
    }

    /** Those that have arrived at [now] are gone. */
    fun land(now: Long) {
        flying.removeAll { now - it.startMs > it.seconds * 1000 }
    }

    /**
     * One more, off at [startMs] over a [page] of so many pixels, [dp] of them to a dp: [from] its button, or from the bottom.
     * With the sky full another phone's is left out, and one's own takes the oldest one's place. [still]: animations are off,
     * so it only shows for a moment and goes.
     */
    fun add(emoji: String, name: String?, startMs: Long, own: Boolean, from: Offset?, page: Size, dp: Float, still: Boolean, key: String? = null): Boolean {
        if (page.width <= 0f || page.height <= 0f) return false
        if (flying.size >= MOST) if (own) flying.removeAt(0) else return false
        val half = Flight.SIZE * dp / 2
        val x = from?.x ?: (page.width * between(0.12f, 0.88f))
        // From a button scrolled off the page, as from the bottom: in from just under the edge.
        val y = (from?.y ?: Float.MAX_VALUE).coerceIn(0f, page.height + half)
        val rise = if (still) 0f else (y * between(0.8f, 1f)).coerceAtLeast(Flight.LEAST_RISE * dp)
        flying += Flight(
            emoji, name, startMs, key = key,
            from = if (still) Offset(x, (if (from != null) y - 56 * dp else page.height * between(0.45f, 0.8f)).coerceAtLeast(half)) else Offset(x, y),
            rise = rise,
            seconds = if (still) Flight.STILL_SECONDS else (rise / dp / Flight.DP_A_SECOND).coerceIn(1.7f, 3.4f) * between(0.9f, 1.2f),
            size = between(0.85f, 1.25f),
            drift = if (still) 0f else between(-36f, 36f) * dp,
            sway = if (still) 0f else between(6f, 20f) * dp,
            turns = between(0.35f, 0.7f),
            phase = between(0f, 1f),
            still = still,
        )
        return true
    }

    private fun between(from: Float, to: Float) = from + chance.nextFloat() * (to - from)

    companion object {
        /** As many as still read as emojis and not as a wall of them. */
        const val MOST = 90
    }
}

/** One emoji's way up: where it is, how big and how clear, so many seconds after it set off. In pixels. */
internal class Flight(
    val emoji: String,
    val name: String?,
    val startMs: Long,
    /** Who sent it, by their key in the room, for their colour under it; null for this phone's own. */
    val key: String? = null,
    private val from: Offset,
    private val rise: Float,
    val seconds: Float,
    private val size: Float,
    private val drift: Float,
    private val sway: Float,
    private val turns: Float,
    private val phase: Float,
    private val still: Boolean,
) {
    /** Off quickly, slower the higher it gets, swaying as it goes: straight up from the button at first. */
    fun at(t: Float): Offset {
        val done = (t / seconds).coerceIn(0f, 1f)
        val up = 1f - (1f - done).pow(1.4f)
        val loose = (t / 0.5f).coerceIn(0f, 1f)
        return Offset(from.x + drift * done + sway * loose * wave(t), from.y - rise * up)
    }

    /** It pops out a little too big, and settles. */
    fun scale(t: Float): Float = size * when {
        still -> 1f
        t < POP -> 0.4f + (1.18f - 0.4f) * (t / POP)
        t < 2 * POP -> 1.18f - 0.18f * ((t - POP) / POP)
        else -> 1f
    }

    /** Clear for most of the way, gone at its end. */
    fun alpha(t: Float): Float = ((1f - t / seconds) / 0.35f).coerceIn(0f, 1f)

    fun tilt(t: Float): Float = if (still) 0f else 10f * wave(t)

    private fun wave(t: Float) = sin(2 * PI.toFloat() * (turns * t + phase))

    companion object {
        /** In dp. */
        const val SIZE = 34
        const val DP_A_SECOND = 250f
        const val LEAST_RISE = 140f
        const val STILL_SECONDS = 1.3f
        private const val POP = 0.11f
    }
}
