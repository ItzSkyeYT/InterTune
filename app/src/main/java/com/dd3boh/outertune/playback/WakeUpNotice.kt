/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.R
import java.util.Date

/**
 * Says that a wake-up's music could not start ([WakeUp]). His choice of 13 Dec 2026: a notification and nothing else, so
 * it makes no sound, and nothing plays in the music's place.
 */
internal object WakeUpNotice {
    private const val CHANNEL_ID = "wake_up"
    private const val NOTIFICATION_ID = 4350

    enum class Why { NO_INTERNET, NOTHING_TO_PLAY, NO_ALARMS, OTHER }

    /** What kept the music from starting, as far as the phone can tell. */
    fun why(context: Context): Why =
        if (context.getSystemService(ConnectivityManager::class.java)?.activeNetwork == null) Why.NO_INTERNET else Why.OTHER

    fun show(context: Context, why: Why, atMs: Long) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.wake_up), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
            )
        }
        val clock = DateFormat.getTimeFormat(context).format(Date(atMs))
        val text = when (why) {
            Why.NO_INTERNET -> context.getString(R.string.wake_failed_no_internet, clock)
            Why.NOTHING_TO_PLAY -> context.getString(R.string.wake_failed_nothing)
            Why.NO_ALARMS -> context.getString(R.string.wake_failed_alarms)
            Why.OTHER -> context.getString(R.string.wake_failed_other, clock)
        }
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.bedtime)
            .setContentTitle(context.getString(R.string.wake_failed_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try {
            manager.notify(NOTIFICATION_ID, note)
        } catch (_: SecurityException) {
            // Notifications turned off in between: nothing to say it with.
        }
    }

    fun hide(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
}
