/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A podcast added to the library on this phone (Unreleased.PODCASTS), by its playlist id on YouTube Music (PL..., OL...):
 * its page is MPSP and that id. A row is a podcast in Library's Podcasts; removing it deletes the row. Not the account's
 * saved podcasts: nothing here is sent to YouTube.
 */
@Immutable
@Entity(tableName = "podcast")
data class PodcastEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String? = null,
    /** The maker's channel, for the link under the title. */
    val authorId: String? = null,
    val thumbnailUrl: String? = null,
    /** When it was added, for Library's Date added. */
    val savedAt: Long,
)
