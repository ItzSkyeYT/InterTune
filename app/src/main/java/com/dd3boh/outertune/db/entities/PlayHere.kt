/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import java.time.LocalDateTime

/** A play the history holds, with its song's title and first artist: what a history brought in leaves out (HistorySync). */
data class PlayHere(val songId: String, val timestamp: LocalDateTime, val playTime: Long, val title: String, val artist: String?)
