/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.Origin
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The 0.14 engine's tags (the :recs module's Origin) agree with the impression log's source bits (Provenance), so a
 * card's origins could go into impression.sources with the column and the meaning of its old bits unchanged, and what
 * SourceMix reads from it ((sources & 11), (sources & 4)) still means what it did. ListenBrainz's similar songs have
 * carried their own bit there since 3 Dec 2026 (ListenBrainzOwnBitTest).
 */
class OriginBitsTest {
    @Test
    fun `YouTube's, Last_fm's and ListenBrainz's origins are the impression log's own bits, and no origin is the contested flag`() {
        assertEquals(Provenance.YOUTUBE, Origin.YOUTUBE_RELATED.bit)
        assertEquals(Provenance.LASTFM, Origin.LASTFM_SIMILAR.bit)
        assertEquals(Provenance.SOURCES, Origin.YOUTUBE_RELATED.bit or Origin.LASTFM_SIMILAR.bit)
        assertEquals(Provenance.LISTENBRAINZ, Origin.LISTENBRAINZ_SIMILAR.bit)
        // The played-together lists' (20 Dec 2026) are a list's bit too, 512, never the second source's.
        assertEquals(Provenance.TOGETHER, Origin.PLAYED_TOGETHER.bit)
        assertEquals(Provenance.LISTS, Origin.bitsOf(listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR, Origin.PLAYED_TOGETHER)))
        assertEquals(0, Provenance.TOGETHER and Provenance.SECOND)
        assertEquals(Provenance.CONTESTED, Origin.CONTESTED_BIT)
        assertEquals(0, Origin.ALL_BITS and Provenance.CONTESTED)
        // Every other origin lies outside the bits the log uses, so its readers see none of them.
        for (o in Origin.entries - Origin.YOUTUBE_RELATED - Origin.LASTFM_SIMILAR - Origin.LISTENBRAINZ_SIMILAR - Origin.PLAYED_TOGETHER) {
            assertEquals("${o.name} clear of the log's bits", 0, o.bit and (Provenance.LISTS or Provenance.CONTESTED))
            assertEquals(false, Provenance.isEvidence(o.bit or Provenance.CONTESTED))
        }
    }
}
