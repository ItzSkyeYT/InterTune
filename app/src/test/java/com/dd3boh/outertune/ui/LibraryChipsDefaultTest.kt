/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui

import com.dd3boh.outertune.constants.DEFAULT_ENABLED_FILTERS
import com.dd3boh.outertune.ui.screens.Screens
import com.dd3boh.outertune.ui.screens.Screens.LibraryFilter
import org.junit.Assert.assertEquals
import org.junit.Test

/** The cached songs were behind a chip nobody had on (9 Dec 2026): Offline is one of the Library's chips from the start now. */
class LibraryChipsDefaultTest {

    @Test
    fun `the Library starts with Albums, Artists, Playlists and Offline`() {
        assertEquals(
            listOf(LibraryFilter.ALBUMS, LibraryFilter.ARTISTS, LibraryFilter.PLAYLISTS, LibraryFilter.CACHED),
            Screens.getFilters(DEFAULT_ENABLED_FILTERS),
        )
    }
}
