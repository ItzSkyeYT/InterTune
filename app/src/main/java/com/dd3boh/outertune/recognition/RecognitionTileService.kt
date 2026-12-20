/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recognition

import android.service.quicksettings.Tile

/**
 * "Song around you" in Quick Settings. A tap closes the panel and listens once to the room over
 * the app in front, which stays there, and the song comes as a notification (RoomListenActivity).
 * It used to open the recognition screen, listening, which sent the app in front away. On a
 * locked phone it asks to unlock first, as the song found is shown and opened in the app.
 *
 * The tile is an action, not a switch: it always looks the same, and the listen is stopped from
 * its notification.
 */
class RecognitionTileService : GuardedTileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { open() } else open()
    }

    private fun open() = openCollapsing(RoomListenActivity.intent(this))
}
