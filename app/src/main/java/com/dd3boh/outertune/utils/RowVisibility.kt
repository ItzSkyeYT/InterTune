/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

/** A card in a horizontal row, in the row's own coordinates. */
data class CardBox(val index: Int, val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * Which cards of a row the listener can actually see: at least half of the card, both ways, inside
 * the row's own viewport and inside the screen the row is scrolling through. The row's grid only
 * knows its own viewport, so a row half pushed off the top of Home would otherwise count every
 * card in its hidden half as passed over.
 *
 * @param rowTop where the row starts, in the outer list's coordinates
 * @param screenTop the outer list's visible span, in the same coordinates
 */
fun seenSlots(
    cards: List<CardBox>,
    rowViewportStart: Int,
    rowViewportEnd: Int,
    rowTop: Int,
    screenTop: Int,
    screenBottom: Int,
): Set<Int> = cards.filter { card ->
    if (card.width <= 0 || card.height <= 0) return@filter false
    val visibleWidth = minOf(card.x + card.width, rowViewportEnd) - maxOf(card.x, rowViewportStart)
    val top = rowTop + card.y
    val visibleHeight = minOf(top + card.height, screenBottom) - maxOf(top, screenTop)
    visibleWidth * 2 >= card.width && visibleHeight * 2 >= card.height
}.map { it.index }.toSet()

/** Time a card of build [buildId], in [slot], stayed on screen, to add to its impression's visibleMs. */
data class TimeShown(val buildId: Long, val slot: Int, val ms: Long)

/**
 * How long each card of a row stays on screen (0.13.5's recorder, impression.visibleMs): told the cards in view each
 * time the row settles ([seenSlots], the same settled sets that mark a card seen), it starts a card's time when it comes
 * into view and gives it back when the card leaves, when the row is another build's, or when Home goes out of sight
 * ([close]). A card that comes back starts again, and its times add up on the impression. Not thread-safe: Home calls
 * it on the database's transaction queue, one call at a time, after the inserts of the cards it times. No Android in
 * here, so it is tested (VisibleTimeTest).
 */
class VisibleTime {
    private var buildId = 0L
    private val since = HashMap<Int, Long>()

    /** The row of [buildId] has [slots] in view since [at]: the time of every card that left, or of the build before. */
    fun update(buildId: Long, slots: Set<Int>, at: Long): List<TimeShown> {
        val out = if (buildId != this.buildId) close(at) else {
            val left = since.keys.filter { it !in slots }
            left.map { slot -> TimeShown(this.buildId, slot, (at - since.remove(slot)!!).coerceAtLeast(0L)) }
        }
        this.buildId = buildId
        for (slot in slots) since.putIfAbsent(slot, at)
        return out.filter { it.buildId != 0L && it.ms > 0L }
    }

    /** Nothing in view from [at] (Home left, the row gone): the time of every card that was. */
    fun close(at: Long): List<TimeShown> {
        val out = since.map { (slot, from) -> TimeShown(buildId, slot, (at - from).coerceAtLeast(0L)) }
        since.clear()
        return out.filter { it.buildId != 0L && it.ms > 0L }
    }
}
