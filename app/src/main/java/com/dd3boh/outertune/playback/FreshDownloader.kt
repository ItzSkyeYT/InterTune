/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.offline.DownloaderFactory
import java.io.IOException

/**
 * A download whose every try looks at what the phone holds of the song from its first byte (#496).
 *
 * media3 tries a failed download again with the same downloader, and that one goes on from where it had got to
 * (CacheWriter keeps its place from one try to the next), even when what came before is gone. And it can be gone: a
 * download taken up partway with another stream drops the part it had (DownloadUtil's resolver), "so that the next try
 * takes the song from its start". The next try took it from the middle, and the download ended without its start,
 * counted as finished. Online the song streamed and nobody could tell; offline it said that its file was missing or
 * incomplete, and moved into a download folder it was a file nothing could read.
 *
 * So each try is given a downloader of its own by [make], which is media3's.
 */
@OptIn(UnstableApi::class)
class FreshDownloader(private val make: () -> Downloader) : Downloader {
    private var current: Downloader? = null
    private var stopped = false

    override fun download(progressListener: Downloader.ProgressListener?) {
        val fresh = synchronized(this) {
            if (stopped) return
            make().also { current = it }
        }
        fresh.download(progressListener)
    }

    /** Asked from the manager's thread while a try runs on the download's own, and at most once. */
    override fun cancel() {
        val running = synchronized(this) {
            stopped = true
            current
        }
        running?.cancel()
    }

    override fun remove() = make().remove()

    /** [made]'s downloaders, a fresh one for each try of a download. */
    class Factory(private val made: DownloaderFactory) : DownloaderFactory {
        override fun createDownloader(request: DownloadRequest): Downloader = FreshDownloader { made.createDownloader(request) }
    }
}

/**
 * What the phone holds of a download cannot be gone on from: its start is gone, or it is another stream's. Thrown for
 * the try to end there; the next one starts the song again ([FreshDownloader]).
 */
class DownloadStartsAgain(message: String) : IOException(message)
