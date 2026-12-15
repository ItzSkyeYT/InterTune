/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.search

/**
 * Local files in the search (Unreleased.LOCAL_FILES_SEARCH, Chauuyyy's ask, his yes of 10 Dec 2026): when the library's
 * search shows On this phone and when it keeps to it, with no Android in them, so they are tested (LocalFilesSearchTest).
 * When a failed search offers the library is WhyStopped.noConnection.
 */
object LocalFilesSearch {

    /**
     * Whether the library's search has On this phone at the end of its chips: with the flag, once the library holds a
     * music file of the phone. A library of YouTube Music alone never gets a chip that can only find nothing.
     */
    fun chipOffered(flag: Boolean, phoneFiles: Boolean): Boolean = flag && phoneFiles

    /**
     * Whether the search keeps to what is on the phone: the chip there and lit. Lit before the last file left the
     * library, it keeps to nothing once it has gone from the row.
     */
    fun phoneOnly(flag: Boolean, lit: Boolean, phoneFiles: Boolean): Boolean = chipOffered(flag, phoneFiles) && lit
}
