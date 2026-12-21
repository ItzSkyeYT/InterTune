/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.menu

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.utils.BuiltInKeys
import com.dd3boh.outertune.utils.ShareLink
import com.dd3boh.outertune.utils.ShareLinks
import com.dd3boh.outertune.utils.SharedPlaylist
import com.dd3boh.outertune.utils.SharedPlaylistLink
import com.dd3boh.outertune.utils.SharedSong
import com.dd3boh.outertune.utils.Toaster
import com.dd3boh.outertune.utils.shareSheet
import java.text.NumberFormat

/**
 * The songs of a playlist as its link carries them (SharedPlaylistLink): a song from a file by its name and its length,
 * any other by its id.
 */
fun sharedSongs(songs: List<Song>): List<SharedSong> = songs.map { song ->
    if (song.song.isLocal) SharedSong.File(song.song.title, song.artists.joinToString(", ") { it.name }, song.song.duration.coerceAtLeast(0))
    else SharedSong.Id(song.id)
}

/**
 * Share for a playlist (Unreleased.SHARE_PLAYLIST), on its page and in its menu: the songs in the link
 * (SharedPlaylistLink), so it opens for anyone, a playlist made here and its songs from files too. One on YouTube Music
 * goes as "Links you share" says, as a song does: its YouTube Music link, or the page with its songs; the first share
 * asks when nothing is chosen yet. Call the result from a click, with what closes the menu the click came from.
 *
 * Null where there is no such Share: without the flag, and in a build that is not InterTune's own, which leaves the
 * share page alone (BuiltInKeys.official); there a playlist on YouTube Music shares its own link, as before.
 */
@Composable
fun rememberSharePlaylist(): ((name: String, songs: List<Song>, youTubeMusic: String?, done: () -> Unit) -> Unit)? {
    if (!Unreleased.SHARE_PLAYLIST || !BuiltInKeys.official) return null
    val context = LocalContext.current
    val shareLink = rememberShareLink()
    return { name, songs, youTubeMusic, done ->
        val title = SharedPlaylistLink.clean(name, SharedPlaylistLink.MAX_NAME).ifEmpty { context.getString(R.string.share_playlist_untitled) }
        val shared = SharedPlaylist(title, sharedSongs(songs))
        val page = SharedPlaylistLink.link(ShareLinks.PAGE, shared)
        // What the link holds, read back as the app reads it: the songs it could carry, at most a thousand.
        val carried = SharedPlaylistLink.read(page.substringAfter('#'))?.songs?.size ?: 0
        if (carried == 0) {
            // Nothing to put in a link (no song, or none it can carry): YouTube Music's own link, where there is one.
            if (youTubeMusic != null) {
                done()
                context.sendText(youTubeMusic)
            }
        } else {
            val caption = "$title · " + context.resources.getQuantityString(R.plurals.n_song, carried, carried)
            if (shared.songs.size > SharedPlaylistLink.MAX_SONGS) {
                val most = NumberFormat.getIntegerInstance().format(SharedPlaylistLink.MAX_SONGS)
                Toaster.show(context, context.getString(R.string.share_playlist_first_songs, most), Toast.LENGTH_LONG)
            }
            if (youTubeMusic != null) {
                shareLink(ShareLink(youTubeMusic = youTubeMusic, page = page, caption = caption), done)
            } else {
                done()
                context.sendText("$caption\n$page")
            }
        }
    }
}

/** Android's share sheet for [text], InterTune left out of it (shareSheet). */
internal fun Context.sendText(text: String) {
    val intent = Intent().apply {
        action = Intent.ACTION_SEND
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    startActivity(shareSheet(intent))
}
