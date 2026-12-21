/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.R
import com.dd3boh.outertune.playback.downloadManager.DownloadCopies
import com.dd3boh.outertune.utils.rememberPreference

/** How many songs [DownloadsNotWholeNote] said when Not now was tapped, and when. */
val DownloadsNotWholePutOffKey = intPreferencesKey("downloadsNotWholePutOff")
val DownloadsNotWholePutOffAtKey = longPreferencesKey("downloadsNotWholePutOffAt")

/**
 * The downloads found not to be all there (DownloadUtil.notWhole, #496), over the lists of downloaded songs they are no
 * longer in: how many, or the one song's name, and Download, which asks for them all again, offline too, where they wait
 * for the network. All in words the app and media3 had already. Not now keeps it down as it does the extra copies' card
 * (DownloadCopiesNote): a week, or until there are more.
 */
@Composable
fun DownloadsNotWholeNote(modifier: Modifier = Modifier) {
    val downloadUtil = LocalDownloadUtil.current
    val songs by downloadUtil.notWhole.collectAsState()
    var putOff by rememberPreference(DownloadsNotWholePutOffKey, defaultValue = 0)
    var putOffAt by rememberPreference(DownloadsNotWholePutOffAtKey, defaultValue = 0L)
    if (!DownloadCopies.cardShows(songs.size, putOff, putOffAt, now = System.currentTimeMillis())) return
    NoteCard(
        icon = Icons.Rounded.Download,
        title = stringResource(androidx.media3.exoplayer.R.string.exo_download_failed),
        body = songs.singleOrNull()?.title ?: pluralStringResource(R.plurals.n_song, songs.size, songs.size),
        modifier = modifier,
    ) {
        NoteButton(stringResource(R.string.dl_copies_not_now)) {
            putOff = songs.size
            putOffAt = System.currentTimeMillis()
        }
        NoteButton(stringResource(R.string.action_download), downloadUtil::downloadNotWhole)
    }
}
