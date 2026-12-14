/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException

/**
 * A download the player cannot read (#327, #397): a song read from its download, the app's own or its file in a download
 * folder, that failed as no container the player can parse.
 *
 * 0.12.11 could join two streams in one download (fixed in 0.13, DownloadResumeStreamTest), and such a download failed at
 * every play with "None of the available extractors ... could read the stream". The error said that what came back was
 * not audio and blamed a VPN or an ad blocker, for a song that never left the phone (the report's "stream client:
 * unknown"), and nothing said the download itself was the trouble. 0.13 makes no more of them, but the ones saved stay,
 * and nothing takes them away: BadCachedCopy throws out the song cache's copies only, a download being the person's, kept
 * on purpose.
 *
 * Now the error says the download is damaged, with Download again ([again]): on that tap, and only then, the download is
 * removed the way Remove download removes it (DownloadUtil.removeDownload, where a file in a download folder goes only
 * when DownloadOwnership proves it InterTune's), and the song is downloaded again the usual way. A song read from a
 * stream, the song cache or the person's own files keeps the error it had. No Android in here, so it is tested.
 */
object DamagedDownload {
    /** Where the player read a song from, as its resolver gave it (MusicService.SongResolver). */
    enum class Source {
        /** A file of the person's own on the phone, found by the scan. */
        LOCAL_FILE,

        /** The song's file in a download folder. */
        FOLDER_FILE,

        /** The app's own download, in the download cache. */
        DOWNLOAD,

        /** The song cache: a copy kept from playing the song. */
        SONG_CACHE,

        /** A stream from YouTube. */
        STREAM,
    }

    /**
     * Where [resolved] reads the song from. The caches' answer stands for both: it is the download's when [inDownload]
     * says the download cache holds what is read, as the resolver asked it before giving that answer. [inDownload] is
     * asked for that answer only.
     */
    fun sourceOf(resolved: ResolvedSong, inDownload: () -> Boolean): Source = when (resolved) {
        is ResolvedSong.LocalFile -> Source.LOCAL_FILE
        is ResolvedSong.Downloaded -> Source.FOLDER_FILE
        ResolvedSong.Cached -> if (inDownload()) Source.DOWNLOAD else Source.SONG_CACHE
        is ResolvedSong.KnownStream, is ResolvedSong.NewStream -> Source.STREAM
    }

    /** Whether [error] is the player not able to read the song's bytes: a parsing error (3001 to 3004), however it is wrapped. */
    fun isUnreadable(error: PlaybackException): Boolean =
        error.errorCode in PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED..PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ||
            generateSequence<Throwable>(error) { it.cause }.take(10).any { it is ParserException }

    /**
     * Whether the song that failed with [error] is a damaged download: read from [source], one of its downloads, which has
     * landed ([downloaded], not one on its way), and unreadable ([isUnreadable]).
     */
    fun isIt(source: Source?, downloaded: Boolean, error: PlaybackException): Boolean =
        downloaded && (source == Source.DOWNLOAD || source == Source.FOLDER_FILE) && isUnreadable(error)

    /**
     * Download again, in its order, once the person has tapped it: the download removed through Remove download
     * ([remove]); once that has gone through ([removed], false when the download stays: its file not proven InterTune's,
     * in a folder that is only read, or refused), the song downloaded again the usual way ([download]); and once that
     * download is under way, the old one's bytes gone ([underWay]), [then]. Nothing is downloaded over a download that
     * stays. True when the song was downloaded again.
     */
    suspend fun again(
        remove: () -> Unit,
        removed: suspend () -> Boolean,
        download: () -> Unit,
        underWay: suspend () -> Boolean,
        then: () -> Unit,
    ): Boolean {
        remove()
        if (!removed()) return false
        download()
        if (underWay()) then()
        return true
    }
}
