/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.R

/** InterTune on screen and in front: it asks there, and no notification is needed. */
internal fun appInFront(): Boolean {
    val info = ActivityManager.RunningAppProcessInfo()
    ActivityManager.getMyMemoryState(info)
    return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
}

/** Through whose Discord profile the request came: the person's own, or a guest's in their room. */
internal fun listenRequestFrom(context: Context, request: DoorDesk.Request): String =
    request.via?.let { context.getString(R.string.listen_request_from_guest, it) } ?: context.getString(R.string.listen_request_from_you)

/**
 * Somebody asks to listen together while InterTune is not in front: who, with Let in and Not now, which do what the Listen
 * together sheet's do (ListenRequests). A tap opens the app on that sheet. Never without Android's leave to post: the
 * sheet has the request either way.
 */
internal class RequestNotice(private val context: Context) {
    /** The request it was shown for, whether Android let it or the person has swiped it away since: never shown twice. */
    private var shown: DoorDesk.Request? = null

    fun follow(request: DoorDesk.Request?, inFront: Boolean) {
        if (request == null || inFront) {
            if (shown != null) clear()
        } else if (request !== shown) show(request)
    }

    private fun show(request: DoorDesk.Request) {
        shown = request
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            Log.i(TAG, "No leave to post notifications: the request to listen waits in the app alone")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Made each time, for its name in the app's language now (ChannelNames). High: it waits for an answer.
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.listen_requests_channel), NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            context, REQUEST_OPEN, Intent(Intent.ACTION_VIEW, ListenRequests.OPEN_LINK.toUri(), context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.small_icon)
            .setContentTitle(context.getString(R.string.listen_request_title, request.name))
            .setContentText(listenRequestFrom(context, request))
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // Gone with the request, also if the app no longer runs to take it down.
            .setTimeoutAfter(DoorDesk.PATIENCE_MS)
            .addAction(0, context.getString(R.string.listen_request_let_in), answer(LET_IN, request))
            .addAction(0, context.getString(R.string.together_proposal_later), answer(NOT_NOW, request))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            // The leave taken back a moment ago, or a refusal of the system's.
            Log.w(TAG, "The request to listen could not be posted", e)
        }
    }

    /** Taken down: answered, over, or asked in the app. One from before a restart of the app goes too. */
    fun clear() {
        shown = null
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    /** A button's broadcast to the app's own receiver ([action]), naming the request it answers. */
    private fun answer(what: String, request: DoorDesk.Request): PendingIntent = PendingIntent.getBroadcast(
        context,
        if (what == LET_IN) REQUEST_LET_IN else REQUEST_NOT_NOW,
        Intent(action(context)).setPackage(context.packageName).putExtra(EXTRA_ANSWER, what).putExtra(EXTRA_FROM, request.from),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_ID = "listen_requests"

        /** Its own: no other notification of the app has it (NotificationIdsTest). */
        const val NOTIFICATION_ID = 4264

        /** What a button answers, [LET_IN] or [NOT_NOW], and the request it answers, by [DoorDesk.Request.from]. */
        const val EXTRA_ANSWER = "answer"
        const val EXTRA_FROM = "from"
        const val LET_IN = "let_in"
        const val NOT_NOW = "not_now"

        private const val REQUEST_OPEN = 4264
        private const val REQUEST_LET_IN = 4265
        private const val REQUEST_NOT_NOW = 4266
        private const val TAG = "Together"

        /** The buttons' broadcast, per build: the debug and preview apps have their own package. */
        fun action(context: Context): String = context.packageName + ".LISTEN_REQUEST"
    }
}
