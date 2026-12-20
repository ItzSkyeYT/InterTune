/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recognition

import android.app.AlertDialog
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.dd3boh.outertune.R

/**
 * "What's playing?" in Quick Settings, asking first which sound: a small question over the panel
 * with the two choices, and the tap on one starts it (his idea, 16 Oct 2026). Its neighbours go
 * straight to one each: [RecognitionTileService] around you, [PhoneSongTileService] this phone.
 * Below Android 10 the phone's own sound cannot be had, so there is nothing to ask.
 *
 * Either answer listens over the app in front, which stays there and goes on playing, the song
 * coming as a notification ([RoomListenActivity], [PhoneListenActivity]): on his S25U (20 Dec
 * 2026) "On this device" sent YouTube into its small window, the Short stopped, and nothing was
 * found.
 */
class RecognitionChoiceTileService : GuardedTileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { ask() } else ask()
    }

    private fun ask() {
        if (!PhoneAudio.supported) return openCollapsing(RoomListenActivity.intent(this))
        val choices = arrayOf(getString(R.string.recognition_source_room), getString(R.string.recognition_source_phone))
        val dialog = AlertDialog.Builder(PhoneAudio.dialogContext(this))
            .setTitle(R.string.recognise)
            .setSingleChoiceItems(choices, -1) { shown, which ->
                shown.dismiss()
                openCollapsing(if (which == 0) RoomListenActivity.intent(this) else PhoneListenActivity.intent(this))
            }
            .create()
        // The panel's window is lent for this tap only: a tap reached once the panel has closed is dropped (#257).
        unlessPanelGone { showDialog(dialog) }
    }
}
