/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.content.Intent
import android.provider.MediaStore
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.opensForItsOwn
import com.dd3boh.outertune.recognition.RecognitionShortcut
import com.dd3boh.outertune.widget.WidgetCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Start playing when the app opens" starts the last queue as the app opens, and not when Android brings the player's
 * service up by itself: System UI does, seconds after a phone that restarted is unlocked, and the music began aloud.
 */
class StartWithAppTest {
    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `the last queue starts with the app or a car, never with the service alone`() {
        assertEquals(true, StartWithApp.starts(opened = true, car = false, playing = false))
        // Android Auto brings the player up without the app's screen: it has started the music there since the switch exists.
        assertEquals(true, StartWithApp.starts(opened = false, car = true, playing = false))
        // System UI after a restart, or any app that asks the phone's players what they have: it waits for the app.
        assertNull(StartWithApp.starts(opened = false, car = false, playing = false))
        // Something played meanwhile, from a headset or the widget: a pause after it is the listener's, and stands.
        for (opened in listOf(false, true)) for (car in listOf(false, true)) assertEquals(false, StartWithApp.starts(opened, car, playing = true))
    }

    @Test
    fun `the service asks before it touches the player, and the wait ends with it`() {
        val service = source("playback/MusicService.kt")
        val resume = service.substringAfter("private suspend fun resumeOnLaunchIfAsked() {").substringBefore("\n    }\n")
        assertTrue(resume, resume.indexOf("if (!dataStore.get(ResumePlaybackOnLaunchKey, false)) return") in 0 until resume.indexOf("scope.launch {"))
        val waits = resume.indexOf("combine(StartWithApp.opened, carHere, playingNow) { app, car, playing -> StartWithApp.starts(app, car, playing) }")
        val leaves = resume.indexOf("if (!starts) return@launch")
        assertTrue(resume, waits > resume.indexOf("scope.launch {") && leaves > waits)
        for (touch in listOf("queueBoard.setCurrQueue(shouldResume = true)", "activePlayer.prepare()", "activePlayer.play()")) assertTrue(touch, resume.indexOf(touch) > leaves)
        // The service's scope is cancelled as it goes: a wait of a service that is gone starts nothing.
        assertTrue("scope.cancel()" in service.substringAfter("override fun onDestroy() {"))
        // A car's connection is told where the service hears of it.
        val car = service.substringAfter("private val carWatch = androidx.lifecycle.Observer<Int> { type ->").substringBefore("\n    }\n")
        assertTrue(car, "carConnected = now\n            carHere.value = now" in car)
    }

    @Test
    fun `the app says it is open as it starts, unless it was opened for something of its own`() {
        // Its own music, or a listen to the room, which music starting on the speaker breaks off (RecognitionScreen).
        for (action in listOf(MainActivity.ACTION_PLAY_LIKED, WidgetCommands.ACTION_PLAY_SONG, MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, RecognitionShortcut.ACTION)) {
            assertTrue(action, opensForItsOwn(action, fresh = true))
            // Opened again from recents, or restored: the same intent, and nothing of its own to play.
            assertFalse(action, opensForItsOwn(action, fresh = false))
        }
        for (action in listOf(null, Intent.ACTION_MAIN, Intent.ACTION_VIEW, MainActivity.ACTION_SEARCH, MainActivity.ACTION_SONGS)) assertFalse("$action", opensForItsOwn(action, fresh = true))

        val activity = source("MainActivity.kt")
        assertTrue("bringsItsOwn = opensForItsOwn(intent?.action, freshLaunch(savedInstanceState != null, intent?.flags ?: 0))" in
            activity.substringAfter("override fun onCreate(savedInstanceState: Bundle?) {").substringBefore("lifecycle.addObserver(controllerViewModel)"))
        // At each start but that launch's own, so that coming back to the app later is opening it. The controller that brings
        // the service up hears of a start once onStart has returned.
        val start = activity.substringAfter("override fun onStart() {").substringBefore("\n    }\n")
        assertTrue(start, "if (bringsItsOwn) bringsItsOwn = false else StartWithApp.opened.value = true" in start)
        // Said there and nowhere else: a receiver, a worker or the service itself is not the app opening.
        val said = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.sumOf { file -> Regex("""StartWithApp\.opened\.value = """).findAll(file.readText()).count() }
        assertEquals(1, said)
    }
}
