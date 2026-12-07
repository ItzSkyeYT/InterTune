/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.podcasts

import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.PodcastEntity
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.pages.PodcastPage

/**
 * Library's podcasts (Unreleased.PODCASTS): added and taken out on this phone only, from a podcast's page or its row's
 * menu. Nothing is sent to the account: the account's saved podcasts wait for later.
 */
object PodcastLibrary {

    /** The row [show] is kept as, added at [now]. */
    fun row(show: PlaylistItem, now: Long): PodcastEntity {
        val id = PodcastPage.showId(show.id)
        return PodcastEntity(
            id = id,
            title = show.title.ifEmpty { id },
            author = show.author?.name,
            authorId = show.author?.id,
            thumbnailUrl = show.thumbnail,
            savedAt = now,
        )
    }

    /** Adds [show] to the library, or takes it out when [inLibrary]. On the database's writing thread. */
    fun toggle(database: MusicDatabase, show: PlaylistItem, inLibrary: Boolean) {
        val row = row(show, System.currentTimeMillis())
        database.transaction {
            if (inLibrary) deletePodcast(row.id) else insertPodcast(row)
        }
    }
}
