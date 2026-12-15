/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.menu

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.extensions.isInternetConnected
import com.dd3boh.outertune.migration.ImportMatcher
import com.dd3boh.outertune.migration.ImportSearch
import com.dd3boh.outertune.migration.Outcome
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.PlayerConnection
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.ui.component.items.YouTubeListItem
import com.dd3boh.outertune.utils.OtherLink
import com.dd3boh.outertune.utils.OtherSongs
import com.dd3boh.outertune.utils.Throttle
import com.dd3boh.outertune.utils.reportException
import com.dd3boh.outertune.utils.urlEncode
import com.zionhuang.innertube.models.SongItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A song of another music service, shared to InterTune or pasted in its search (Unreleased.SHARE_ANY_LINK): found on
 * YouTube Music the way the library import finds a song (ImportMatcher), then its menu, as a YouTube song's link opens it:
 * Play, Share with its intertune.app link, and the rest. Nothing plays by itself (a shared link is often for someone else).
 * Not sure which recording it is, the nearest few to pick from, never the wrong one played as if it were right.
 */
fun openOtherSong(
    other: OtherLink,
    context: Context,
    navController: NavController,
    coroutineScope: CoroutineScope,
    playerConnection: PlayerConnection?,
    snackbarHostState: SnackbarHostState,
    menuState: MenuState?,
) {
    fun say(words: Int, action: Int? = null, onAction: () -> Unit = {}) {
        coroutineScope.launch {
            val answer = snackbarHostState.showSnackbar(
                message = context.getString(words),
                actionLabel = action?.let { context.getString(it) },
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (answer == SnackbarResult.ActionPerformed) onAction()
        }
    }

    fun open(song: SongItem) {
        if (menuState != null) {
            menuState.show { YouTubeSongMenu(song = song, navController = navController, onDismiss = menuState::dismiss) }
        } else {
            playerConnection?.playQueue(ListQueue(title = song.title, items = listOf(song.toMediaMetadata())), origin = PlayOrigin.EXTERNAL)
        }
    }

    coroutineScope.launch {
        // Said while it is looked for: one request to the link's service, one or two searches.
        val looking = launch {
            snackbarHostState.showSnackbar(context.getString(R.string.link_other_finding), duration = SnackbarDuration.Indefinite)
        }
        val track = withContext(Dispatchers.IO) { OtherSongs.read(other) }
        val outcome = track?.let { wanted ->
            try {
                withContext(Dispatchers.IO) {
                    ImportMatcher(search = ImportSearch::songs, backingOff = { Throttle.isBlocked }, answered = ImportSearch::answered).resolve(wanted)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                null
            }
        }
        looking.cancel()
        val words = track?.let { listOf(it.title, it.artists.firstOrNull().orEmpty()).joinToString(" ").trim() }
        when {
            !context.isInternetConnected() && outcome == null -> say(R.string.error_no_internet)
            track == null -> say(R.string.link_other_unreadable)
            outcome is Outcome.Matched -> open(outcome.best.candidate)
            outcome is Outcome.Review && menuState != null -> menuState.show {
                OtherSongChoices(outcome.candidates.map { it.candidate }) { song -> open(song) }
            }
            outcome is Outcome.Review -> open(outcome.candidates.first().candidate)
            else -> say(R.string.link_other_not_found, R.string.search) { navController.navigate("search/${words.orEmpty().urlEncode()}") }
        }
    }
}

/** The nearest few on YouTube Music, when it can't be sure which one the link was: a tap opens that one's menu. */
@Composable
private fun OtherSongChoices(songs: List<SongItem>, onPick: (SongItem) -> Unit) {
    Text(
        stringResource(R.string.link_other_which),
        style = MaterialTheme.typography.titleMedium,
        // In line with the covers of the rows under it.
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
    )
    songs.forEach { song -> YouTubeListItem(item = song, modifier = Modifier.clickable { onPick(song) }) }
}
