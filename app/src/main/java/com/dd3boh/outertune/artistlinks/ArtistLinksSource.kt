/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.artistlinks

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * An artist's links for the Socials and support screen (Unreleased.ARTIST_LINKS): the answer kept on the phone while it
 * is recent, else MusicBrainz's. One for the whole app, so that its one request a second holds whichever screen asks.
 */
@Singleton
class ArtistLinksSource @Inject constructor(@ApplicationContext context: Context) {
    private val musicBrainz by lazy { MusicBrainz(MusicBrainz.http()) }
    private val kept = ArtistLinksKept(File(context.cacheDir, "artist-links.json"))

    /** The answer kept for [channels], or null when MusicBrainz is to be asked. Reads a file: off the main thread. */
    fun kept(channels: ArtistChannels): ArtistLinks? = kept.of(channels)

    /** MusicBrainz's answer, kept for the next time. Throws as [MusicBrainz.linksOf] does, and then nothing is kept. */
    suspend fun ask(channels: ArtistChannels, name: String): ArtistLinks =
        musicBrainz.linksOf(channels, name).also { kept.keep(channels, it) }

    /** Asks MusicBrainz again the next time the artist is opened. Writes a file: off the main thread. */
    fun forget(channels: ArtistChannels) = kept.forget(channels)
}
