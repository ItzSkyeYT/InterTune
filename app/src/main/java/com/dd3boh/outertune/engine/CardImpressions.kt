/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.db.entities.Impression
import com.dd3boh.outertune.recs.Origin
import java.util.Locale

/**
 * What the impression log keeps of a card, written in one place for every impression the app makes from one.
 *
 * Its `sources` (his yes of 3 Dec 2026, so the engine can learn on the phone which source works for whom; nothing of it
 * leaves the phone): the card's [Provenance] bits as they always were, 1 YouTube's list proposed it, 2 Last.fm's, 8
 * ListenBrainz's, 4 contested, on related and explore cards; and the card's origins from 16 up (Card.origins): a
 * YouTube radio page 16, the library 32, the listen log 64, a played artist's songs 128, a new release 256. The related
 * lists' own origins (1, 2, 8) are not added, since in the log those bits say which list proposed the card in its
 * build, which the share under Both reads, and no origin is 4. Every reader masks (SourcesMaskedTest), so a row with
 * origins reads as it would without them, and a row written before them holds none.
 */
object CardImpressions {
    /** The origins the log keeps beside Provenance's bits: every origin but the related lists', from 16 up. */
    val ORIGIN_BITS: Int = Origin.ALL_BITS and (Provenance.LISTS or Provenance.CONTESTED).inv()

    /** impression.sources for [card]. */
    fun sources(card: Card): Int = card.sources or (card.origins and ORIGIN_BITS)

    /** The origins a stored impression.sources holds: 0 for one written before them. */
    fun origins(sources: Int): Int = sources and ORIGIN_BITS

    /** A card seen on screen: with the engine's record of it, [card], when the engine placed it, and null for another source's. */
    fun shown(buildId: Long, songId: String, slot: Int, team: Int, at: Long, card: Card?): Impression = Impression(
        buildId = buildId, songId = songId, slot = slot, team = team, visibleAt = at,
        lane = card?.lane?.ordinal?.plus(1) ?: 0, sampled = card?.sampled ?: false, p = card?.p?.toFloat(),
        features = card?.features?.joinToString(",") { String.format(Locale.ROOT, "%.4f", it) },
        reasons = card?.reasons?.joinToString(","),
        sources = card?.let { sources(it) } ?: 0,
    )
}
