/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils.scanners

/**
 * What a scan has to say to the person who started it. No Android in here, so it is tested.
 *
 * A scan that found nothing said nothing: "0/0 songs processed" and the Scan button again. Four
 * different things sit behind that, and each has its own way out:
 *  - a folder the scan could not open at all (its access is gone, or the card was swapped): add it
 *    again;
 *  - songs the system scanner had nothing for, in a folder where the library has songs: Android
 *    does not list a folder with a .nomedia file in it, and the songs there are left as they are;
 *  - songs found but refused when the app tried to read them: Android keeps a file out of an app's
 *    reach when it has not indexed it, which is what a .nomedia file in the folder does, and
 *    playing such a file fails the same way (EACCES);
 *  - songs found in a folder picked from a place whose files have no path the scanner can open
 *    (#243: Downloads on Android 9): add the folder again from the phone's storage;
 *  - a folder with no music in it.
 */
object ScanReport {

    /**
     * One scan folder as the scan met it: its name, whether it could be looked in, the songs found
     * in it, and whether the songs the library already has there were left alone because the scan
     * could not tell (MediaStoreAnswer). [excluded] are the songs met in it and left out as on
     * Excluded scan paths, where Remove from library puts a file: not among [found], and counted
     * for the report only (ScanCount).
     */
    data class Folder(val name: String, val listed: Boolean, val found: Int, val kept: Boolean = false, val excluded: Int = 0)

    sealed interface Note {
        /** Folders that could not be opened. */
        data class Unreadable(val names: List<String>) : Note

        /** Folders the system scanner had nothing for, whose songs in the library were left as they are. */
        data class Kept(val names: List<String>) : Note

        /** Songs that were found and could not be read. Said without a count: the way out is the same for one. */
        data object Blocked : Note

        /**
         * Songs found in a folder picked from a place of the picker whose files have no path to open (#243). Before
         * [Blocked], whose words blame a .nomedia file: here the folder has to be added again from the phone's storage.
         */
        data object Elsewhere : Note

        /** Every folder opened and none held a song. */
        data class Empty(val names: List<String>) : Note
    }

    /**
     * The one thing to say after a scan, or null when there is nothing to add. A folder that
     * cannot be opened comes first, since adding it again is the fix, then songs left as they are,
     * then songs that were refused, then a scan in which no folder held a song. Folders without
     * songs among others that had some are an ordinary scan and say nothing.
     *
     * @param blocked how many songs were found and could not be read
     * @param elsewhere how many songs were found with no file path to open them by
     */
    fun noteFor(folders: List<Folder>, blocked: Int, elsewhere: Int = 0): Note? {
        val closed = folders.filterNot { it.listed }
        if (closed.isNotEmpty()) return Note.Unreadable(names(closed))
        val kept = folders.filter { it.kept }
        if (kept.isNotEmpty()) return Note.Kept(names(kept))
        if (elsewhere > 0) return Note.Elsewhere
        if (blocked > 0) return Note.Blocked
        if (folders.isNotEmpty() && folders.all { it.found == 0 }) return Note.Empty(names(folders))
        return null
    }

    /** Each name once: two folders called Music on two cards are one word in the note. */
    private fun names(folders: List<Folder>) = folders.map { it.name }.distinct()
}
