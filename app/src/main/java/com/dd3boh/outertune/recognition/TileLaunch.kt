/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recognition

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService

/**
 * How a tile opens the screen with nothing on it that starts a listen ([PhoneListenActivity],
 * [RoomListenActivity]): over the app in front, which stays there, playing, and is what comes back
 * when the screen closes. His rule of 20 Dec 2026, for everyone: "YT should stay in foreground
 * always and never be minimised by the listening being started".
 *
 * NO_USER_ACTION is what keeps it. Without it Android tells the app in front that the person is
 * leaving it (onUserLeaveHint), and a video app answers by going picture in picture or to the
 * background: YouTube on his S25U went into its small window as the tile's screen opened, closed it
 * a moment later, and the Short it played stopped, so the listen heard nothing.
 */
internal const val OVER_THE_APP =
    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_USER_ACTION

/** Closes the Quick Settings panel and opens [intent]. */
@SuppressLint("StartActivityAndCollapseDeprecated")
internal fun TileService.openCollapsing(intent: Intent) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        // Android 14 takes only a PendingIntent here and throws on the plain intent.
        startActivityAndCollapse(
            PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        )
    } else {
        @Suppress("DEPRECATION")
        startActivityAndCollapse(intent)
    }
}
