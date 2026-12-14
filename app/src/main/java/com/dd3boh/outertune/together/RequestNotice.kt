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
import android.os.SystemClock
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

/**
 * Through whose Discord profile the request came: the person's own, or a guest's in their room. Only the asker says which, so a
 * guest is named only where one is there ([DoorDesk.Request.elsewhere]).
 */
internal fun listenRequestFrom(context: Context, request: DoorDesk.Request): String = when {
    request.via != null -> context.getString(R.string.listen_request_from_guest, request.via)
    request.elsewhere -> context.getString(R.string.listen_request_from_somewhere)
    else -> context.getString(R.string.listen_request_from_you)
}

/**
 * Those who ask to listen together while InterTune is not in front: a notification each, with a Let in and a Not now of its own,
 * which do what the Listen together sheet's do (ListenRequests). One for all, with its buttons passed on to the next, let in
 * somebody nobody had seen at a second tap (the review of 14 Dec 2026). A tap opens the app on that sheet. Never without
 * Android's leave to post: the sheet has the requests either way.
 */
internal class RequestNotice(private val context: Context) {
    /** When each was put up, by the asker's key, whether Android let it or the person has swiped it away since: never twice. */
    private val shown = HashMap<String, Long>()

    /** How many were put up: each has buttons that are no other's. */
    private var count = 0

    fun follow(waiting: List<DoorDesk.Request>, inFront: Boolean) {
        val wanted = if (inFront) emptyList() else waiting.take(MOST)
        (shown.keys - wanted.mapTo(HashSet()) { it.from }).forEach { from ->
            shown.remove(from)
            runCatching { NotificationManagerCompat.from(context).cancel(from, NOTIFICATION_ID) }
        }
        wanted.filter { it.from !in shown }.forEach(::show)
    }

    /** Whether the notification of [request] came up this moment, under a finger on its way to something else. */
    fun justShown(request: DoorDesk.Request): Boolean = shown[request.from]?.let { SystemClock.elapsedRealtime() - it < TAP_GUARD_MS } == true

    private fun show(request: DoorDesk.Request) {
        shown[request.from] = SystemClock.elapsedRealtime()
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
        val buttons = REQUEST_BUTTONS + 2 * count++
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.small_icon)
            .setContentTitle(context.getString(R.string.listen_request_title, request.name))
            .setContentText(listenRequestFrom(context, request))
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // There to be answered, and no sound: past what a few friends make, or turned away a moment ago (DoorDesk).
            .setSilent(request.quiet)
            // Gone with the request, also if the app no longer runs to take it down.
            .setTimeoutAfter(DoorDesk.PATIENCE_MS)
            // Whoever holds the locked phone lets nobody in.
            .addAction(
                NotificationCompat.Action.Builder(0, context.getString(R.string.listen_request_let_in), answer(LET_IN, request, buttons))
                    .setAuthenticationRequired(true).build()
            )
            .addAction(0, context.getString(R.string.together_proposal_later), answer(NOT_NOW, request, buttons + 1))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(request.from, NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            // The leave taken back a moment ago, or a refusal of the system's.
            Log.w(TAG, "The request to listen could not be posted", e)
        }
    }

    /** All taken down, with those from before a restart of the app, whose names aren't known here. */
    fun clear() {
        shown.clear()
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.activeNotifications?.filter { it.id == NOTIFICATION_ID }?.forEach { manager.cancel(it.tag, it.id) }
        }
    }

    /** A button's broadcast to the app's own receiver ([action]), naming the request it answers, by the [number] of its own. */
    private fun answer(what: String, request: DoorDesk.Request, number: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        number,
        Intent(action(context)).setPackage(context.packageName).putExtra(EXTRA_ANSWER, what).putExtra(EXTRA_FROM, request.from),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL_ID = "listen_requests"

        /** Its own, with the asker's key as its tag: no other notification of the app has it (NotificationIdsTest). */
        const val NOTIFICATION_ID = 4264

        /** What a button answers, [LET_IN] or [NOT_NOW], and the request it answers, by [DoorDesk.Request.from]. */
        const val EXTRA_ANSWER = "answer"
        const val EXTRA_FROM = "from"
        const val LET_IN = "let_in"
        const val NOT_NOW = "not_now"

        /** At once at most: the rest wait on the sheet. Those that were heard come first (DoorDesk.waiting). */
        private const val MOST = 4
        private const val TAP_GUARD_MS = 600L

        private const val REQUEST_OPEN = 4264

        /** The first pair of buttons' number, and from there on two for each notification. */
        private const val REQUEST_BUTTONS = 42_640
        private const val TAG = "Together"

        /** The buttons' broadcast, per build: the debug and preview apps have their own package. */
        fun action(context: Context): String = context.packageName + ".LISTEN_REQUEST"
    }
}
