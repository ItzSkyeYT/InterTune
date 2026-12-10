/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.zionhuang.innertube

import com.zionhuang.innertube.models.Run
import com.zionhuang.innertube.pages.PageHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A playlist's song count is the part of its header's second line before the length. Somebody's own playlist starts
 * that line with its views, "286K views • 31 tracks • 2 hours, 13 minutes" (PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR,
 * 9 Dec 2026): the views stood where the count goes, and saving the playlist stored 286 songs. Offline.
 */
class PlaylistSongCountTest {
    private fun runs(vararg parts: String): List<Run> =
        parts.flatMapIndexed { i, part -> if (i == 0) listOf(Run(part, null)) else listOf(Run(" • ", null), Run(part, null)) }

    @Test
    fun `somebody's playlist gives its song count, not its views`() {
        assertEquals("31 tracks", PageHelper.songCountIn(runs("286K views", "31 tracks", "2 hours, 13 minutes")))
        assertEquals("31 titres", PageHelper.songCountIn(runs("286 k vues", "31 titres", "2 heures et 13 minutes")))
    }

    @Test
    fun `an album or a YouTube playlist gives its first part as before`() {
        assertEquals("20 songs", PageHelper.songCountIn(runs("20 songs", "59 minutes")))
        assertEquals("100 songs", PageHelper.songCountIn(runs("100 songs", "5 hours, 12 minutes")))
        assertEquals("12 songs", PageHelper.songCountIn(runs("12 songs")))
        assertNull(PageHelper.songCountIn(null))
        assertNull(PageHelper.songCountIn(emptyList()))
    }
}
