/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The two ways to Discord side by side, as DiscordPresence runs them: both hear the same settings and the same player, a
 * sign-in is kept and the add-on is installed, and only the way chosen does anything (DiscordWay). Changing it ends the
 * other at once.
 */
class BothWaysTest {

    private var playing = PlayerSnapshot(null, false, PlayState.IDLE, 0, 0, 1f, 0, null)

    /** InterTune's own line to Discord: what it opened, showed and closed. */
    private inner class Line : PresenceDriver.Host {
        val did = mutableListOf<String>()
        var following = false
        var socket = 0L
        var up = false
        var asked = 0

        override fun follow(on: Boolean) {
            following = on
        }

        override fun player() = playing

        override fun open(url: String) {
            did += "open"
            socket++
        }

        override fun send(text: String): Boolean {
            if (!up) return false
            val frame = Json.parseToJsonElement(text).jsonObject
            if (frame["op"]!!.jsonPrimitive.int == GatewayFrames.PRESENCE_UPDATE) {
                val activity = (frame["d"]!!.jsonObject["activities"] as JsonArray).firstOrNull()?.jsonObject
                did += activity?.get("details")?.jsonPrimitive?.content ?: "clear"
            }
            return true
        }

        override fun close(code: Int) {
            did += "close $code"
            socket++
            up = false
        }

        override fun isCurrent(socket: Long) = socket == this.socket
        override fun wake(key: Any, at: Long, input: PresenceDriver.Input) = Unit
        override fun cancelWakes() = Unit
        override fun readToken(asked: Int) {
            this.asked = asked
        }

        override fun cachedCover(url: String): String? = null
        override fun askCover(url: String, token: String) = Unit
        override fun cachedArt(name: String): String? = name
        override fun askArt() = Unit
        override fun refused() = Unit
        override fun notKept() = Unit
    }

    /** The add-on: bound, handed songs, let go. */
    private inner class Addon : AddonDriver.Host {
        val did = mutableListOf<String>()
        var following = false

        override fun follow(on: Boolean) {
            following = on
        }

        override fun player() = playing

        override fun bind() {
            did += "bind"
        }

        override fun unbind() {
            did += "unbind"
        }

        override fun send(activity: PresenceActivity?): Boolean {
            did += activity?.details ?: "clear"
            return true
        }

        override fun wake(key: Any, at: Long, input: AddonDriver.Input) = Unit
        override fun cancelWakes() = Unit
    }

    private val labels = PresenceLabels(listenTogether = "Listen together", listenTogetherWith = "Listen together · %d in the room", openInApp = "Open in InterTune")
    private val line = Line()
    private val addon = Addon()
    private val lineDriver = PresenceDriver(line, labels, GatewayMachine(Random(3)), applicationId = "123")
    private val addonDriver = AddonDriver(addon, labels)
    private var now = 0L

    /** The person picks [way], with a sign-in kept and the add-on there all along: both are told, as by the settings. */
    private fun pick(way: DiscordWay) {
        lineDriver.handle(PresenceDriver.Input.Settings(way.forSignIn(signedIn = true, historyPaused = false)), now)
        addonDriver.handle(AddonDriver.Input.Changed(way.forAddon(ready = true, historyPaused = false)), now)
    }

    /** Discord answers the line: the sign-in read, the socket open, the session ready. */
    private fun lineComesUp() {
        lineDriver.handle(PresenceDriver.Input.Token("a.b.c", failed = false, asked = line.asked), now)
        line.up = true
        for (heard in listOf(
            DiscordGateway.Heard.Opened,
            DiscordGateway.Heard.Message(GatewayMessage(op = 10, heartbeatInterval = 41_250)),
            DiscordGateway.Heard.Message(GatewayMessage(op = 0, seq = 1, type = "READY", sessionId = "s1", resumeUrl = null)),
        )) lineDriver.handle(PresenceDriver.Input.Heard(line.socket, heard), now)
    }

    private fun song() = PlayerSnapshot(
        song = PresenceSong("dQw4w9WgXcQ", "Song", listOf("Artist"), "Album", cover = null, page = null, local = false, knownLengthMs = 0),
        meansToPlay = true, state = PlayState.READY, positionMs = 0, durationMs = 200_000, speed = 1f, readAt = 1_700_000_000_000 + now, pausedAt = null,
    )

    @Test
    fun `only the way chosen does anything, and picking the other ends it at once`() {
        playing = song()
        // Off: neither follows the player, opens or binds anything, though both could.
        pick(DiscordWay.OFF)
        assertFalse(line.following || addon.following)
        assertTrue(line.did.isEmpty() && addon.did.isEmpty())
        assertEquals("the sign-in is not even read", 0, line.asked)

        // Signed in: the line shows the song, and the add-on is never bound.
        pick(DiscordWay.SIGNED_IN)
        lineComesUp()
        assertEquals(listOf("open", "Song"), line.did)
        assertFalse(addon.following)
        assertEquals(emptyList<String>(), addon.did)

        // The Discord app instead: the line clears and closes at once, and the add-on is handed the song.
        now = 30_000
        pick(DiscordWay.APP)
        assertEquals(listOf("open", "Song", "clear", "close 1000"), line.did)
        assertFalse(line.following)
        addonDriver.handle(AddonDriver.Input.Connected, now)
        assertEquals(listOf("bind", "Song"), addon.did)

        // Music goes on: the line stays closed, its sign-in unread.
        val asked = line.asked
        now = 60_000
        for (driver in 1..3) {
            lineDriver.handle(PresenceDriver.Input.Played, now)
            lineDriver.handle(PresenceDriver.Input.Tick, now)
        }
        assertEquals(asked, line.asked)
        assertEquals(4, line.did.size)

        // Back to the sign-in: the add-on clears and is let go at once, and the line opens again.
        pick(DiscordWay.SIGNED_IN)
        assertEquals(listOf("bind", "Song", "clear", "unbind"), addon.did)
        assertFalse(addon.following)
        lineComesUp()
        assertEquals(listOf("open", "Song"), line.did.drop(4))

        // Off: both are still.
        now = 90_000
        pick(DiscordWay.OFF)
        assertEquals("close 1000", line.did.last())
        assertFalse(line.following || addon.following)
        addonDriver.handle(AddonDriver.Input.Played, now)
        assertEquals(4, addon.did.size)
    }

    @Test
    fun `Pause listen history stops either way`() {
        playing = song()
        for (way in listOf(DiscordWay.SIGNED_IN, DiscordWay.APP)) {
            lineDriver.handle(PresenceDriver.Input.Settings(way.forSignIn(signedIn = true, historyPaused = true)), now)
            addonDriver.handle(AddonDriver.Input.Changed(way.forAddon(ready = true, historyPaused = true)), now)
        }
        assertFalse(line.following || addon.following)
        assertTrue(line.did.isEmpty() && addon.did.isEmpty())
    }
}
