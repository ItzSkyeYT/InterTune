/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recognition

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A listen started from Quick Settings leaves the app in front where it is, playing (his rule of 20 Dec 2026, for
 * everyone: "YT should stay in foreground always and never be minimised by the listening being started"). On his
 * S25U the choice tile's "On this device" opened PhoneListenActivity with Android's leave hook on YouTube: it went
 * into its small window, closed it, the Short stopped, and the listen found nothing.
 */
class TilesKeepTheAppInFrontTest {
    private fun source(path: String) = File("src/main/$path").readText()
    private fun recognition(name: String) = source("java/com/dd3boh/outertune/recognition/$name.kt")

    private fun between(text: String, from: String, to: String): String {
        val start = text.indexOf(from)
        assertTrue("no \"$from\"", start >= 0)
        val end = text.indexOf(to, start)
        assertTrue("no \"$to\" after \"$from\"", end > start)
        return text.substring(start, end)
    }

    @Test
    fun `a tile's screen opens without telling the app in front that it is left, in a task of its own, unanimated`() {
        assertEquals(Intent.FLAG_ACTIVITY_NO_USER_ACTION, OVER_THE_APP and Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, OVER_THE_APP and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertEquals(Intent.FLAG_ACTIVITY_NO_ANIMATION, OVER_THE_APP and Intent.FLAG_ACTIVITY_NO_ANIMATION)
        // Nothing that would bring a task of ours forward or clear one.
        for (flag in listOf(Intent.FLAG_ACTIVITY_CLEAR_TASK, Intent.FLAG_ACTIVITY_REORDER_TO_FRONT, Intent.FLAG_ACTIVITY_CLEAR_TOP)) {
            assertEquals(0, OVER_THE_APP and flag)
        }
        for (screen in listOf("PhoneListenActivity", "RoomListenActivity")) {
            val intent = between(recognition(screen), "fun intent(context: Context): Intent", "\n    }")
            assertTrue("$screen opens otherwise", ".addFlags(OVER_THE_APP)" in intent)
            assertEquals("$screen adds other flags", 1, Regex("""addFlags\(""").findAll(intent).count())
        }
    }

    @Test
    fun `every tile listens through those two screens, and none opens the app`() {
        val room = recognition("RecognitionTileService")
        assertTrue("openCollapsing(RoomListenActivity.intent(this))" in room)
        val phone = recognition("PhoneSongTileService")
        assertTrue("openCollapsing(PhoneListenActivity.intent(this))" in phone)
        val choice = recognition("RecognitionChoiceTileService")
        assertTrue("openCollapsing(if (which == 0) RoomListenActivity.intent(this) else PhoneListenActivity.intent(this))" in choice)
        assertTrue("if (!PhoneAudio.supported) return openCollapsing(RoomListenActivity.intent(this))" in choice)
        for ((name, tile) in listOf("room" to room, "phone" to phone, "choice" to choice)) {
            assertFalse("the $name tile opens the app", "RecognitionShortcut" in tile || "MainActivity" in tile)
            assertFalse("the $name tile starts an activity its own way", "startActivity(" in tile || "PendingIntent" in tile)
        }
    }

    @Test
    fun `the room's screen is ours alone, out of recents, in no task of ours, and shows nothing`() {
        val manifest = source("AndroidManifest.xml")
        for (screen in listOf("PhoneListenActivity", "RoomListenActivity")) {
            val from = manifest.indexOf("android:name=\".recognition.$screen\"")
            assertTrue("no $screen", from >= 0)
            val entry = manifest.substring(from, manifest.indexOf("/>", from))
            for (attribute in listOf(
                "android:exported=\"false\"",
                "android:excludeFromRecents=\"true\"",
                "android:taskAffinity=\"\"",
                "android:theme=\"@android:style/Theme.Translucent.NoTitleBar\"",
            )) assertTrue("$screen without $attribute", attribute in entry)
        }
    }

    @Test
    fun `the room's screen starts the listen only with the microphone allowed, and closes at once`() {
        val screen = recognition("RoomListenActivity")
        val onCreate = between(screen, "override fun onCreate(", "\n    }\n")
        assertTrue("missing.isNotEmpty() -> permissions.launch(missing.toTypedArray())" in onCreate)
        assertTrue("Manifest.permission.RECORD_AUDIO" in between(screen, "private fun needed()", "\n    }\n"))
        assertTrue("Manifest.permission.POST_NOTIFICATIONS" in between(screen, "private fun needed()", "\n    }\n"))
        val answer = between(screen, "private val permissions = registerForActivityResult(", "\n    }\n")
        assertTrue("granted[Manifest.permission.RECORD_AUDIO] == false -> refuseWithoutMicrophone()" in answer)
        // One place starts it, and only listen() calls it, after the checks.
        assertEquals(1, Regex("""RecognitionService\.startInRoom\(""").findAll(screen).count())
        val listen = between(screen, "private fun listen()", "\n    }\n")
        assertTrue("RecognitionService.startInRoom(this)" in listen)
        // Nothing suspends between the start and the close, so nothing is left over the app in front.
        assertFalse("launch {" in listen)
        assertTrue("the screen stays", listen.trimEnd().endsWith("finish()"))
        assertTrue("the service may take the engine's not running yet for the end", "PhoneAudio.awaitingStart = true" in listen)
        assertTrue(listen.indexOf("PhoneAudio.awaitingStart = true") < listen.indexOf("RecognitionService.startInRoom(this)"))
        // A listen already going carries on.
        assertTrue("if (engine.running.value) {" in listen)
        val refuse = between(screen, "private fun refuseWithoutMicrophone()", "\n    }\n")
        assertTrue("R.string.recognition_room_needs_permission" in refuse)
        assertTrue("MicrophoneSettings.open(this, ownTask = true)" in refuse)
    }

    @Test
    fun `the service listens to the room once for a tile, and gives the song or its absence as a notification`() {
        val service = recognition("RecognitionService")
        val start = between(service, "override fun onStartCommand(", "\n    }\n")
        assertTrue("val roomTile = consent == null && intent?.getBooleanExtra(EXTRA_HEADLESS, false) == true" in start)
        assertTrue("if (consent == null) headless = roomTile" in start)
        val room = between(start, "if (roomTile) {", "// Not sticky on purpose.")
        assertTrue("one listen only", "engine.start(null, continuous = false)" in room)
        assertTrue("the microphone unchecked", "checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)" in room)
        assertTrue("PhoneAudio.awaitingStart = false" in room)
        // Watched only once it listens: a listen that did not start neither keeps the service nor gives an old answer.
        assertTrue("if (engine.running.value) watchForTheSong() else stopSelf()" in room)
        assertTrue(room.indexOf("engine.start(null, continuous = false)") < room.indexOf("watchForTheSong()"))
        // Started only once Android has put the service in front, with the microphone's type.
        assertTrue(start.indexOf("startForeground(") < start.indexOf("if (roomTile) {"))
        val watch = between(service, "private fun watchForTheSong()", "\n    }\n")
        assertTrue("if ((phoneListen || headless) && !answered && state is RecognitionEngine.State.Found) {" in watch)
        val stopRule = service.substring(service.indexOf("engine.running.collect"))
        assertTrue("if (!answered && (headless || phoneListen && !appInFront())) notifyNothing()" in stopRule.substring(0, 300))
        val nothing = between(service, "private fun notifyNothing()", "\n    }\n")
        assertTrue("else -> R.string.recognition_room_nothing" in nothing)
        assertTrue("R.string.recognition_heard_nothing" in between(service, "private fun nothingHint()", "\n    }\n"))
        val startInRoom = between(service, "fun startInRoom(context: Context)", "\n        }\n")
        assertTrue(".putExtra(EXTRA_HEADLESS, true)" in startInRoom)
        assertFalse("the room's listen carries a projection", "EXTRA_CONSENT" in startInRoom)
    }

    @Test
    fun `the room's words, in English and French`() {
        val en = source("res/values/strings-ot.xml")
        val fr = source("res/values-fr/strings-ot.xml")
        for ((name, english, french) in listOf(
            Triple("recognition_room_nothing", "No song found around you", "Aucun titre trouvé autour de vous"),
            Triple("recognition_room_needs_permission", "InterTune needs the microphone to listen around you.", "InterTune a besoin du micro pour écouter autour de vous."),
        )) {
            assertTrue(name, "<string name=\"$name\">$english</string>" in en)
            assertTrue(name, "<string name=\"$name\">$french</string>" in fr)
        }
    }
}
