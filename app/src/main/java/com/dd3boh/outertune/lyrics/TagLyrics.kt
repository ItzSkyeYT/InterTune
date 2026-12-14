/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import android.os.ParcelFileDescriptor
import android.util.Log
import com.kyant.taglib.TagLib
import java.io.File

/**
 * The lyrics kept inside a song's own file, in its tags (#449): an MP3's USLT frame, an M4A's ©lyr, LYRICS in FLAC and
 * Ogg, as LRCGET and most tag editors write them. Read after a lyrics file beside the song, and before anything online.
 */
object TagLyrics {
    private const val TAG = "TagLyrics"

    /** Where they can be, by TagLib's names. An MP3 may have several, each under "LYRICS:" and its own description. */
    private val NAMES = listOf("SYNCEDLYRICS", "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS")

    /** A line's time, as in [01:23.45]. */
    private val TIME = Regex("""\[\d{1,3}:\d{2}([.:]\d{1,3})?]""")

    /** The lyrics in the tags of the file at [path]; null for none, or for a file that can't be read. */
    fun read(path: String): String? = try {
        val file = File(path)
        if (!file.isFile) {
            null
        } else {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                // TagLib closes the descriptor it is given, so it gets one of its own.
                TagLib.getMetadata(fd.dup().detachFd(), readPictures = false)?.let { pick(it.propertyMap) }
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "The tags can't be read: ${e.javaClass.simpleName}")
        null
    }

    /** The best lyrics among a file's [tags]: timed ones before plain ones, then in the order of [NAMES]. */
    internal fun pick(tags: Map<String, Array<String>>): String? {
        val found = tags.entries
            .mapNotNull { (name, values) ->
                val known = name.uppercase()
                val place = NAMES.indexOf(known).takeIf { it >= 0 } ?: if (known.startsWith("LYRICS:")) NAMES.size else return@mapNotNull null
                place to (values.firstOrNull { it.isNotBlank() } ?: return@mapNotNull null)
            }
            .sortedBy { it.first }
            .map { it.second }
        return found.firstOrNull { TIME.containsMatchIn(it) } ?: found.firstOrNull()
    }
}
