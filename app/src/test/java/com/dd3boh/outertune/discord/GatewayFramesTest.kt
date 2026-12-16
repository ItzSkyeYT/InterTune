/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What InterTune sends to Discord's gateway, byte for byte, and the little it reads back: three fields of a READY that
 * can run to megabytes, read without building it, a session's status, and of any other event its op, number and name.
 */
class GatewayFramesTest {

    @Test
    fun `the logo in the cover's corner goes with the cover`() {
        val a = PresenceActivity(details = "Never Gonna Give You Up", state = "Rick Astley", start = null, end = null,
            largeImage = "mp:external/abc", largeText = null, smallImage = DiscordApp.LOGO_ASSET, smallText = "InterTune",
            buttons = emptyList(), applicationId = null)
        val frame = GatewayFrames.presence(a, "online")
        assertTrue(frame, frame.contains(""""small_image":"intertune","small_text":"InterTune""""))
    }

    @Test
    fun `IDENTIFY says InterTune, asks for a small READY, and starts away with no activity and a status for Discord to give`() {
        assertEquals(
            """{"op":2,"d":{"token":"T0K3N","capabilities":531,"properties":{"os":"Android","browser":"InterTune","device":""},""" +
                """"presence":{"status":"unknown","since":0,"activities":[],"afk":true},"compress":false,"large_threshold":50}}""",
            GatewayFrames.identify("T0K3N"),
        )
        // Never posing as one of Discord's own apps.
        assertFalse("Discord" in GatewayFrames.identify("x").substringAfter("\"properties\"").substringBefore("}"))
    }

    @Test
    fun `RESUME and the heartbeat`() {
        assertEquals("""{"op":6,"d":{"token":"T","session_id":"S","seq":42}}""", GatewayFrames.resume("T", "S", 42))
        assertEquals("""{"op":1,"d":null}""", GatewayFrames.heartbeat(null))
        assertEquals("""{"op":1,"d":42}""", GatewayFrames.heartbeat(42))
    }

    @Test
    fun `the presence update, byte for byte, and the clear`() {
        val activity = PresenceActivity(
            details = "Never Gonna Give You Up",
            state = "Rick Astley",
            start = 1_000L,
            end = 214_000L,
            largeImage = "mp:external/abc",
            largeText = "Whenever You Need Somebody",
            buttons = listOf(
                PresenceButton("Listen together", "https://intertune.app/together/#K7QXM2PA9DTE"),
                PresenceButton("Open in InterTune", "https://intertune.app/s/v/dQw4w9WgXcQ#t=Never"),
            ),
            applicationId = "123",
        )
        assertEquals(
            """{"op":3,"d":{"since":0,"activities":[{"name":"InterTune","type":2,"status_display_type":2,""" +
                """"details":"Never Gonna Give You Up","state":"Rick Astley","timestamps":{"start":1000,"end":214000},""" +
                """"assets":{"large_image":"mp:external/abc","large_text":"Whenever You Need Somebody"},""" +
                """"buttons":["Listen together","Open in InterTune"],""" +
                """"metadata":{"button_urls":["https://intertune.app/together/#K7QXM2PA9DTE","https://intertune.app/s/v/dQw4w9WgXcQ#t=Never"]},""" +
                """"application_id":"123"}],""" +
                """"status":"online","afk":true}}""",
            GatewayFrames.presence(activity, "online"),
        )
        assertEquals("""{"op":3,"d":{"since":0,"activities":[],"status":"dnd","afk":true}}""", GatewayFrames.presence(null, "dnd"))
        // Without InterTune's application: words and the time bar alone.
        val bare = activity.copy(largeImage = null, largeText = null, buttons = emptyList(), applicationId = null)
        assertEquals(
            """{"op":3,"d":{"since":0,"activities":[{"name":"InterTune","type":2,"status_display_type":2,""" +
                """"details":"Never Gonna Give You Up","state":"Rick Astley","timestamps":{"start":1000,"end":214000}}],""" +
                """"status":"unknown","afk":true}}""",
            GatewayFrames.presence(bare, "unknown"),
        )
    }

    @Test
    fun `a log line shows the buttons' addresses cut at their #, where a room's code is`() {
        val activity = PresenceActivity(
            details = "Song", state = "Artist", start = 1L, end = 2L, largeImage = null, largeText = null,
            buttons = listOf(
                PresenceButton("Listen together", "https://intertune.app/together/#K7QXM2PA9DTE"),
                PresenceButton("Open in InterTune", "https://intertune.app/s/v/dQw4w9WgXcQ#t=Song&a=Artist"),
            ),
            applicationId = "123",
        )
        val logged = GatewayFrames.presence(GatewayFrames.loggable(activity), "online")
        assertFalse(logged, "K7QXM2PA9DTE" in logged)
        assertTrue(logged, "\"button_urls\":[\"https://intertune.app/together/#…\",\"https://intertune.app/s/v/dQw4w9WgXcQ#…\"]" in logged)
        assertTrue(logged, "\"buttons\":[\"Listen together\",\"Open in InterTune\"]" in logged)
        // An address without a # is as it was, and what goes to Discord keeps every address whole.
        val plain = activity.copy(buttons = listOf(PresenceButton("Open in InterTune", "https://intertune.app/s/v/dQw4w9WgXcQ")))
        assertEquals(plain, GatewayFrames.loggable(plain))
        assertTrue("K7QXM2PA9DTE" in GatewayFrames.presence(activity, "online"))
    }

    @Test
    fun `READY's three fields are read from a READY of megabytes, nothing else of it`() {
        val guilds = buildString {
            append('[')
            repeat(16_000) { i ->
                if (i > 0) append(',')
                // Names with quotes, braces and brackets in them, and session ids that are not this session's.
                append("""{"id":"$i","name":"Guild \"$i\" {not a brace} [nor a bracket] \\ é","session_id":"guild-$i",""")
                append(""""channels":[{"id":"c$i","topic":"\" } ] , :"},{"id":"d$i","nsfw":false,"position":$i}],""")
                append(""""sessions":[{"session_id":"nested-$i","status":"dnd"}],"large":true,"member_count":12345.5}""")
            }
            append(']')
        }
        val ready = """{"t":"READY","s":1,"op":0,"d":{"v":10,"guilds":$guilds,"session_id":"abc123",""" +
            """"user":{"id":"1","session_id":"not-this"},"resume_gateway_url":"wss://gateway-us-east1-b.discord.gg",""" +
            """"sessions":[{"session_id":"other","status":"dnd","client_info":{"os":"windows","client":"desktop"},""" +
            """"activities":[{"name":"Game","session_id":"ignored","status":"online"}]},""" +
            """{"session_id":"abc123","status":"idle","activities":[],"active":true}],"read_state":{"entries":[],"partial":false}}}"""
        assertTrue("the READY is not a big one: ${ready.length}", ready.length > 3_000_000)
        val message = GatewayFrames.read(ready)!!
        assertEquals(
            GatewayMessage(
                op = 0,
                seq = 1,
                type = "READY",
                sessionId = "abc123",
                resumeUrl = "wss://gateway-us-east1-b.discord.gg",
                statuses = mapOf("other" to "dnd", "abc123" to "idle"),
            ),
            message,
        )
    }

    @Test
    fun `a message is read whatever the order of its fields`() {
        val ready = """{"d":{"sessions":[{"status":"online","session_id":"s"}],"session_id":"s","resume_gateway_url":"wss://g.discord.gg"},"op":0,"s":3,"t":"READY"}"""
        assertEquals(
            GatewayMessage(op = 0, seq = 3, type = "READY", sessionId = "s", resumeUrl = "wss://g.discord.gg", statuses = mapOf("s" to "online")),
            GatewayFrames.read(ready),
        )
    }

    @Test
    fun `SESSIONS_REPLACE gives each session's status`() {
        val replace = """{"t":"SESSIONS_REPLACE","s":5,"op":0,"d":[{"session_id":"all","status":"online","activities":[{"name":"InterTune"}]},""" +
            """{"session_id":"abc123","status":"dnd","client_info":{"os":"android"}},{"status":"idle"},"junk"]}"""
        assertEquals(
            GatewayMessage(op = 0, seq = 5, type = "SESSIONS_REPLACE", statuses = mapOf("all" to "online", "abc123" to "dnd")),
            GatewayFrames.read(replace),
        )
    }

    @Test
    fun `HELLO, ACK and op 9`() {
        assertEquals(
            GatewayMessage(op = 10, heartbeatInterval = 41_250),
            GatewayFrames.read("""{"t":null,"s":null,"op":10,"d":{"heartbeat_interval":41250,"_trace":["[\"gateway-prd-us-east1-b\",{\"micros\":0.0}]"]}}"""),
        )
        assertEquals(GatewayMessage(op = 11), GatewayFrames.read("""{"t":null,"s":null,"op":11,"d":null}"""))
        assertEquals(GatewayMessage(op = 9, resumable = false), GatewayFrames.read("""{"t":null,"s":null,"op":9,"d":false}"""))
        assertEquals(GatewayMessage(op = 9, resumable = true), GatewayFrames.read("""{"op":9,"d":true}"""))
        assertEquals(GatewayMessage(op = 7), GatewayFrames.read("""{"op":7,"d":null}"""))
    }

    @Test
    fun `other events give only their op, number and name`() {
        val other = """{"t":"MESSAGE_CREATE","s":7,"op":0,"d":{"session_id":"x","heartbeat_interval":5,"resume_gateway_url":"wss://evil.example",""" +
            """"sessions":[{"session_id":"x","status":"dnd"}],"content":"hi"}}"""
        assertEquals(GatewayMessage(op = 0, seq = 7, type = "MESSAGE_CREATE"), GatewayFrames.read(other))
        // A HELLO's data is read only for a HELLO.
        assertEquals(GatewayMessage(op = 11), GatewayFrames.read("""{"op":11,"d":{"heartbeat_interval":1}}"""))
    }

    @Test
    fun `what is not a message of the gateway is nothing`() {
        for (text in listOf("", " ", "null", "[]", "[1,2]", "{", """{"op":""", """{"op":"x"}""", """{"d":{}}""", """{"op":11}junk""", """{"op":11,}""", "\"op\"")) {
            assertNull(text, GatewayFrames.read(text))
        }
    }
}
