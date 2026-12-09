/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils.scanners

import com.dd3boh.outertune.constants.ScannerMatchCriteria

/**
 * What a local scan did with the files it found, in numbers: how many it found, how many are in the library once it is
 * done, and why each of the others was left out. Report a problem shows the last scan's in a line, and the scan writes
 * it to the log. No Android in here, so it is tested.
 *
 * #413 (9 Dec 2026): some songs of a folder never reached the library while the others did, and nothing said why. A scan
 * counts two files whose tags name the same song as one, by Scanner sensitivity (title and artists by default), and keeps
 * one of them: the first it meets, or the one a song the library already has moves to, so the next scan can keep the
 * other one. Nothing in the app or in a report said so.
 *
 * Numbers and the setting's own words only: never a title, an artist, a file's name or its folder, as reports are filed
 * in public. The paths of the files left out go to the debug log alone (LocalMediaScanner.countScan).
 */
data class ScanCount(
    /** Every file found, each once, with a path or without one, and those met on Excluded scan paths. */
    val found: Int,
    /** Found, and in the library once the scan is done, whatever the scan did with it on the way. */
    val kept: Int,
    /** Counted as the same song as another file, of this scan or of a song the library had, by [matching]. */
    val sameSong: Int,
    /** Met in a scan folder and left out as on Excluded scan paths, where Remove from library puts a file (LocalRemoval). */
    val excluded: Int,
    /** Could not be read: gone, refused (ScanReport.Note.Blocked), or not in a format the tag reader takes. */
    val unreadable: Int,
    /** Found with no file path the scanner can open (#243). */
    val noPath: Int,
    /** Left out for none of the reasons above. The scanner's own reasons are all put down, so this says one was missed. */
    val other: Int,
    /** The sensitivity the scan matched songs by, in its setting's words: see [matching]. */
    val matching: String,
) {
    /** Why a file found is not in the library after the scan, the first that holds in this order. */
    enum class Why { UNREADABLE, SAME_SONG, OTHER }

    /** "214 files, 209 kept, 5 counted as the same song as another (Match title and artists)": each reason only when it holds. */
    fun describe(): String = buildString {
        append(if (found == 1) "1 file" else "$found files").append(", $kept kept")
        if (sameSong > 0) append(", $sameSong counted as the same song as another ($matching)")
        if (excluded > 0) append(", $excluded in Excluded scan paths")
        if (unreadable > 0) append(", $unreadable could not be read")
        if (noPath > 0) append(", $noPath with no file path")
        if (other > 0) append(", $other left out for another reason")
    }

    companion object {
        /**
         * The last scan's, while the app runs: the scanner writes it as a scan ends, Report a problem reads it. Null while
         * a scan runs, after one that failed or was stopped, and after one with no folder to look in.
         */
        @Volatile
        var last: ScanCount? = null

        /**
         * A scan's numbers. [found] are the paths of the files it found that have one (a path found twice is one file).
         * [unreadable] are the paths it could not read, [merged] those it counted as the same song as another file.
         * [library] are the paths of the local songs in the library once the scan is done: a file found is kept when its
         * path is there, and is otherwise put down to its reason ([leftOut]). [noPath] are the files it found with no
         * path, and [excluded] those it met on Excluded scan paths, both left out and counted apart.
         */
        fun of(
            found: Collection<String>,
            unreadable: Set<String>,
            merged: Set<String>,
            library: Set<String>,
            matching: String,
            noPath: Int = 0,
            excluded: Int = 0,
        ): ScanCount {
            val files = found.toSet()
            val out = leftOut(files, unreadable, merged, library)
            return ScanCount(
                found = files.size + noPath + excluded,
                kept = files.size - out.size,
                sameSong = out.count { it.second == Why.SAME_SONG },
                excluded = excluded,
                unreadable = out.count { it.second == Why.UNREADABLE },
                noPath = noPath,
                other = out.count { it.second == Why.OTHER },
                matching = matching,
            )
        }

        /** The paths of [found] that are not in [library], each once and in the order found, with why. */
        fun leftOut(found: Collection<String>, unreadable: Set<String>, merged: Set<String>, library: Set<String>): List<Pair<String, Why>> =
            found.distinct().filterNot { it in library }.map { path ->
                path to when (path) {
                    in unreadable -> Why.UNREADABLE
                    in merged -> Why.SAME_SONG
                    else -> Why.OTHER
                }
            }

        /**
         * The sensitivity in use, in the words of its setting in English (values/strings-ot.xml, held to them by the
         * test): the report is read in English, whatever the phone's language. With file paths matched, the sensitivity
         * and strict file names do not count, and the settings grey them out.
         */
        fun matching(criteria: ScannerMatchCriteria, strictFileNames: Boolean, strictFilePaths: Boolean): String {
            if (strictFilePaths) return "Match file paths instead of metadata"
            val level = when (criteria) {
                ScannerMatchCriteria.LEVEL_1 -> "Match title"
                ScannerMatchCriteria.LEVEL_2 -> "Match title and artists"
                ScannerMatchCriteria.LEVEL_3 -> "Match title, artists, albums"
            }
            return if (strictFileNames) "$level, with strict file names" else level
        }
    }
}
