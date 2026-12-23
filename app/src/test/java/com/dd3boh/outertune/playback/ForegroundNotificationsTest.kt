/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue #350 (0.13.1, Infinix X6728, Android 15) and #154 (0.12.9, Galaxy M06, Android 16):
 * CannotPostForegroundServiceNotificationException, "Bad notification for startForeground", with no frame of the app's.
 *
 * Android posts the notification given to startForeground a moment later, on its own thread, and closes the app when
 * that post fails (Android 15: ServiceRecord.postNotification, then ActiveServices.killMisbehavingService). Its own
 * reasons: a channel the app does not have ("invalid channel for service notification"), no small icon, or anything
 * NotificationManagerService.enqueueNotificationInternal throws (a content address the app cannot share, a binder
 * token it did not hand out, a notification fixNotification cannot fix). The why is in the phone's log only.
 *
 * The rule held here: every startForeground of the app posts a notification the app built itself, on a channel made
 * right before it, never the copy Android hands back (NotificationManager.activeNotifications), which carries whatever
 * the phone's system put in it.
 */
class ForegroundNotificationsTest {

    private val root = File("src/main/java/com/dd3boh/outertune")

    /** Comments blanked out, line breaks kept. */
    private fun code(source: String): String {
        val blank = { m: MatchResult -> m.value.replace(Regex("[^\n]"), " ") }
        return source
            .replace(Regex("(?s)/\\*.*?\\*/"), blank)
            .replace(Regex("(?m)(^|\\s)//.*$"), blank)
    }

    private fun file(path: String) = code(File(root, path).readText())

    /** The body of the function that starts at [start], to the brace that closes it. */
    private fun body(code: String, start: String): String {
        val at = code.indexOf(start)
        assertTrue("not found: $start", at >= 0)
        val open = code.indexOf('{', at)
        var depth = 0
        for (i in open until code.length) {
            if (code[i] == '{') depth++
            if (code[i] == '}' && --depth == 0) return code.substring(open, i + 1)
        }
        error("not closed: $start")
    }

    private val ask = Regex("""\bstartForeground\s*\(""")

    @Test
    fun `four services ask for the foreground, and no other file`() {
        val asking = root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { ask.containsMatchIn(code(it.readText())) }
            .map { it.relativeTo(root).path }
            .sorted().toList()
        assertEquals(
            "a new caller of startForeground is checked here too",
            listOf(
                "playback/ExoDownloadService.kt",
                "playback/MusicService.kt",
                "playback/downloadManager/ConvertHoldService.kt",
                "recognition/RecognitionService.kt",
            ),
            asking,
        )
    }

    @Test
    fun `no notification Android handed back is posted again`() {
        for (path in listOf(
            "playback/MusicService.kt",
            "playback/ExoDownloadService.kt",
            "playback/downloadManager/ConvertHoldService.kt",
            "recognition/RecognitionService.kt",
        )) {
            assertFalse("$path reads Android's copies of its notifications", "activeNotifications" in file(path))
        }
    }

    @Test
    fun `the player asks only with the plain notification, its channel made as it is built`() {
        val service = file("playback/MusicService.kt")
        val asks = Regex("""ServiceCompat\.startForeground\(""").findAll(service).count()
        val plain = Regex(
            """ServiceCompat\.startForeground\(\s*this,\s*(?:RESTART_NOTIFICATION_ID|NOTIFICATION_ID),\s*MediaButtonStart\.placeholder\(this, CHANNEL_ID\),\s*ServiceInfo\.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,?\s*\)""",
        ).findAll(service).count()
        assertTrue("the player asks for the foreground itself", asks >= 4)
        assertEquals("every ask of the player's own is the plain notification", asks, plain)
        assertFalse("and no other way", Regex("""(?<!ServiceCompat\.)\bstartForeground\s*\(""").containsMatchIn(service))

        val start = file("playback/MediaButtonStart.kt")
        val placeholder = body(start, "fun placeholder(context: Context, channelId: String): Notification")
        val made = placeholder.indexOf("channel(context, channelId)")
        assertTrue(placeholder, made >= 0 && made < placeholder.indexOf("NotificationCompat.Builder(context, channelId)"))
        val channel = body(start, "fun channel(context: Context, channelId: String)")
        assertTrue(channel, "createNotificationChannel(" in channel && "NotificationManager.IMPORTANCE_LOW" in channel)
        assertTrue(channel, "R.string.music_player" in channel)
    }

    @Test
    fun `a press that plays nothing is met with the plain notification, and the player's own stays as it was`() {
        val met = body(file("playback/MusicService.kt"), "private fun meetPressThatPlaysNothing()")
        val up = met.indexOf("RESTART_NOTIFICATION_ID,")
        val away = met.indexOf("ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)")
        assertTrue(met, up >= 0 && away > up)
        assertFalse("never under the player's id, which would take its notification away", "NOTIFICATION_ID," in met.replace("RESTART_NOTIFICATION_ID,", ""))
        assertFalse(met, "STOP_FOREGROUND_DETACH" in met)
    }

    @Test
    fun `recognition makes its channels right before it asks`() {
        val command = body(file("recognition/RecognitionService.kt"), "override fun onStartCommand(")
        val made = command.lastIndexOf("createChannel()", command.indexOf("startForeground("))
        assertTrue(command, made >= 0)
        assertTrue("before the first ask", Regex("""\bstartForeground\s*\(""").findAll(command).all { it.range.first > made })
    }

    @Test
    fun `downloads make their channel right before they ask`() {
        val update = body(file("playback/ExoDownloadService.kt"), "private fun update(")
        val ask = update.indexOf("startForeground(")
        val made = update.lastIndexOf("NotificationUtil.createNotificationChannel(this, CHANNEL_ID,", ask)
        assertTrue(update, ask >= 0 && made >= 0 && made > update.indexOf("} else {"))
    }

    @Test
    fun `each service says in the report's steps that it went into the foreground, so a refused notification has a name`() {
        val roads = mapOf(
            "playback/ExoDownloadService.kt" to "DOWNLOADS",
            "playback/downloadManager/ConvertHoldService.kt" to "CONVERSION",
            "recognition/RecognitionService.kt" to "RECOGNITION",
        )
        for ((path, name) in roads) {
            val text = file(path)
            val said = text.indexOf("ReportTrail.thisRun.inForeground(ReportTrail.Service.$name)")
            assertTrue("$path, after it asked", said > text.lastIndexOf(" startForeground("))
        }
        val player = body(file("playback/MusicService.kt"), "override fun onUpdateNotification(")
        assertTrue(player, player.indexOf("sayForeground(") in 0 until player.indexOf("super.onUpdateNotification("))
    }

    @Test
    fun `the conversion's hold makes its channel right before it asks, with the notice the app put up`() {
        val command = body(file("playback/downloadManager/ConvertHoldService.kt"), "override fun onStartCommand(")
        val made = command.indexOf("ConvertNotice.makeChannel(this)")
        assertTrue(command, made >= 0 && made < command.indexOf("startForeground("))
        assertTrue(command, "ConvertNotice.ongoing ?: plain(" in command)

        val notice = file("playback/downloadManager/ConvertNotice.kt")
        val post = body(notice, "fun post(manager: NotificationManagerCompat, id: Int, notification: android.app.Notification)")
        assertTrue("kept only when it went up", "if (id == ONGOING_ID) ongoing = notification.takeIf { shown }" in post)
        val down = body(notice, "fun takeDown(manager: NotificationManagerCompat)")
        assertTrue(down, "ongoing = null" in down && "manager.cancel(ONGOING_ID)" in down)
        assertTrue("the conversion's end takes it down", "takeDown(manager)" in body(notice, "fun finish()"))
        assertTrue("a stale one is forgotten", "ongoing = null" in body(notice, "fun clearStale(context: Context)"))
        val move = file("playback/downloadManager/MoveNotice.kt")
        assertTrue("the move's end takes it down", "ConvertNotice.takeDown(manager)" in body(move, "fun finish(moved: Int, held: Int = 0)"))
    }
}
