/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.Player
import androidx.media3.common.util.Util
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/**
 * Play in Android's media controls played the last song of an ended queue again, where the app, the widget and the mini
 * player start it from its first song (the end-to-end test of 29 Nov 2026). Those controls ask the session to play and
 * press no key, so EndedQueuePress never sees them: media3 answers with a seek to the start of the item the player
 * stands on, and a play. Run on the JVM through media3's own code (Util.handlePlayButtonAction) against a player of the
 * test's own.
 */
class SessionPlayerEndedTest {
    /** A player in [state] with [songs] songs that takes every command and writes down what it is asked to do. */
    private class Inner(val state: Int, val songs: Int) {
        val asked = mutableListOf<String>()
        val player: Player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getPlaybackState" -> state
                "getMediaItemCount" -> songs
                "isCommandAvailable" -> true
                "prepare", "play", "pause", "seekToDefaultPosition", "seekTo" -> {
                    asked += method.name + args.orEmpty().joinToString(", ", "(", ")")
                    null
                }
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    else -> null
                }
            }
        } as Player
    }

    private fun playOn(inner: Inner, startsOver: Boolean = true): List<String> {
        val session = SessionPlayer(inner.player)
        session.startsOverWhenEnded = { startsOver }
        Util.handlePlayButtonAction(session)
        return inner.asked
    }

    @Test
    fun `play on an ended queue starts it from its first song`() {
        assertEquals(listOf("seekTo(0, 0)", "play()"), playOn(Inner(Player.STATE_ENDED, songs = 5)))
    }

    @Test
    fun `a guest who only listens in a room, and an empty player, keep media3's own way`() {
        assertEquals(listOf("seekToDefaultPosition()", "play()"), playOn(Inner(Player.STATE_ENDED, songs = 5), startsOver = false))
        assertEquals(listOf("seekToDefaultPosition()", "play()"), playOn(Inner(Player.STATE_ENDED, songs = 0)))
    }

    @Test
    fun `a queue that has not ended plays on where it is`() {
        assertEquals(listOf("play()"), playOn(Inner(Player.STATE_READY, songs = 5)))
        assertEquals(listOf("prepare()", "play()"), playOn(Inner(Player.STATE_IDLE, songs = 5)))
        // A seek to the start of the song asked for while it plays is that song's.
        val playing = Inner(Player.STATE_READY, songs = 5)
        SessionPlayer(playing.player).seekToDefaultPosition()
        assertEquals(listOf("seekToDefaultPosition()"), playing.asked)
    }

    @Test
    fun `the service says who only listens, as EndedQueuePress asks it`() {
        val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
        assertTrue(service.contains("sessionPlayer.startsOverWhenEnded = { together.value?.listens != true }"))
    }
}
