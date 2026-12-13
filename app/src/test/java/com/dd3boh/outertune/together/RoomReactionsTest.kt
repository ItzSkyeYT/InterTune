/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Reactions in a room (Unreleased.ROOM_REACTIONS, for 0.14): the word that carries one, what a build before them makes of
 * it, and the limits that keep anyone from flooding the room.
 */
class RoomReactionsTest {

    private val niko = "b2".repeat(32)
    private val dvd = "c3".repeat(32)

    private fun fields(text: String) = Json.parseToJsonElement(text).jsonObject.mapValues { it.value.jsonPrimitive.content }

    @Test
    fun `a reaction goes by its name and comes back whole, from its signer alone`() {
        for (reaction in Reaction.entries) {
            val text = TogetherMessage.encode(TogetherMessage.React(reaction), sender = niko)
            assertEquals(TogetherMessage.React(reaction), TogetherMessage.decodeFrom(text, niko))
            assertNull("signed again with another key", TogetherMessage.decodeFrom(text, dvd))
        }
        // Its name, never its emoji, and nothing else: no name of the sender's, which the room has from their Here.
        assertEquals(mapOf("t" to "react", "r" to "heart"), fields(TogetherMessage.encode(TogetherMessage.React(Reaction.HEART))))
    }

    @Test
    fun `the names on the wire never change`() {
        // Two builds in one room must agree on them: one renamed here would be one the other does not know.
        assertEquals(listOf("heart", "fire", "laugh", "wow", "clap"), Reaction.entries.map { it.wire })
        assertEquals(Reaction.entries, Reaction.entries.map { Reaction.ofWire(it.wire) })
    }

    @Test
    fun `a reaction this build does not know is nothing, as is one with none`() {
        // From a later build with more of them: dropped unread, the room goes on as it was.
        assertNull(TogetherMessage.decode("""{"t":"react","r":"party"}"""))
        assertNull(TogetherMessage.decode("""{"t":"react"}"""))
        assertNull(TogetherMessage.decode("""{"t":"react","r":{"x":1}}"""))
    }

    @Test
    fun `a build before reactions drops the word unread`() {
        // The words 0.13.1 (v0.13.1, the last release before reactions) and every build before it know. Any other is null
        // there: its decodeObject ends with else -> null, and its onEvent returns on a null before it counts anyone in, so
        // the room is as it was.
        val before = setOf(
            "state", "ping", "pong", "here", "suggest", "queue", "arrange", "propose", "notnow", "control", "kick", "move", "end", "bye",
        )
        val word = fields(TogetherMessage.encode(TogetherMessage.React(Reaction.FIRE), sender = niko))
        assertFalse(word["t"] in before)
        // The same rule in this build, for a word of a later one.
        assertNull(TogetherMessage.decode("""{"t":"wave","r":"heart"}"""))
        val session = File("src/main/java/com/dd3boh/outertune/together/TogetherSession.kt").readText()
        val onEvent = session.substringAfter("private fun onEvent(").substringBefore("heard[from] = now")
        assertTrue("a word that does not decode is dropped before anything", "?.let { TogetherMessage.decodeFrom(it, from) } ?: return" in onEvent)
    }

    @Test
    fun `a phone sends three in five seconds, and the next once the first is five seconds old`() {
        val gate = ReactionGate(most = 3, windowMs = 5_000)
        assertTrue(gate.take(0))
        assertTrue(gate.take(100))
        assertEquals(200L, gate.opensAt(200))
        assertTrue(gate.take(200))
        assertFalse(gate.take(300))
        assertEquals(5_000L, gate.opensAt(300))
        assertFalse(gate.take(4_999))
        assertTrue(gate.take(5_000))
        // 100, 200 and 5 000 are in the window now
        assertFalse(gate.take(5_050))
        assertTrue(gate.take(5_100))
    }

    @Test
    fun `a clock set back never holds anyone back`() {
        val gate = ReactionGate(most = 3, windowMs = 5_000)
        repeat(3) { assertTrue(gate.take(1_000_000L + it)) }
        assertFalse(gate.take(1_000_010L))
        assertTrue(gate.take(10))
    }

    @Test
    fun `this phone's own show at once, and its buttons rest after three until it may again`() {
        val reactions = RoomReactions()
        assertTrue(reactions.send(Reaction.HEART, 0))
        assertTrue(reactions.send(Reaction.FIRE, 10))
        assertFalse(reactions.resting.value)
        assertTrue(reactions.send(Reaction.CLAP, 20))
        assertTrue(reactions.resting.value)
        assertFalse("a fourth does not go", reactions.send(Reaction.CLAP, 30))
        assertEquals(listOf(Reaction.HEART, Reaction.FIRE, Reaction.CLAP), reactions.shown.value.map { it.reaction })
        assertEquals("this phone's own have no name", listOf(null, null, null), reactions.shown.value.map { it.name })
        // The first goes at three seconds, then the next two; the buttons come back once the first sent is five seconds old.
        assertEquals(3_000L, reactions.nextTickAt(30))
        reactions.tick(3_000)
        assertEquals(listOf(Reaction.FIRE, Reaction.CLAP), reactions.shown.value.map { it.reaction })
        reactions.tick(3_020)
        assertTrue(reactions.shown.value.isEmpty())
        assertEquals(5_000L, reactions.nextTickAt(3_020))
        reactions.tick(4_999)
        assertTrue(reactions.resting.value)
        reactions.tick(5_000)
        assertFalse(reactions.resting.value)
        assertNull("nothing left to do", reactions.nextTickAt(5_000))
        assertTrue(reactions.send(Reaction.WOW, 5_000))
    }

    @Test
    fun `nobody floods the screen - three at once at most, and another phone's while they show is dropped, never kept`() {
        val reactions = RoomReactions()
        assertTrue(reactions.heard(Reaction.HEART, niko, "Niko", 0))
        assertTrue(reactions.heard(Reaction.FIRE, dvd, "dvd", 10))
        assertTrue(reactions.heard(Reaction.LAUGH, niko, "Niko", 20))
        assertFalse(reactions.heard(Reaction.CLAP, dvd, "dvd", 30))
        assertEquals(listOf("Niko", "dvd", "Niko"), reactions.shown.value.map { it.name })
        // Once the first has gone, there is room again, and what was dropped does not come back.
        reactions.tick(3_000)
        assertTrue(reactions.heard(Reaction.WOW, dvd, "dvd", 3_000))
        assertEquals(listOf(Reaction.FIRE, Reaction.LAUGH, Reaction.WOW), reactions.shown.value.map { it.reaction })
    }

    @Test
    fun `this phone's own takes the oldest one's place when three show`() {
        val reactions = RoomReactions()
        reactions.heard(Reaction.HEART, niko, "Niko", 0)
        reactions.heard(Reaction.FIRE, dvd, "dvd", 10)
        reactions.heard(Reaction.LAUGH, niko, "Niko", 20)
        assertTrue(reactions.send(Reaction.CLAP, 30))
        assertEquals(listOf("dvd", "Niko", null), reactions.shown.value.map { it.name })
        assertEquals(RoomReactions.SHOWN_AT_ONCE, reactions.shown.value.size)
    }

    @Test
    fun `one phone shows four in five seconds at most, even with room on screen, and the others still show`() {
        val reactions = RoomReactions()
        // A phone that ignores its own limit (not one of ours): one a second, each shown while there is room.
        for (t in listOf(0L, 1_000L, 2_000L, 3_000L)) {
            reactions.tick(t)
            assertTrue("at $t", reactions.heard(Reaction.FIRE, niko, "Niko", t))
        }
        reactions.tick(4_000)
        assertEquals("room for one more", 2, reactions.shown.value.size)
        assertFalse("a fifth in five seconds", reactions.heard(Reaction.FIRE, niko, "Niko", 4_000))
        // Someone else is not held back by it.
        assertTrue(reactions.heard(Reaction.HEART, dvd, "dvd", 4_000))
        // And the first phone shows again once its first is five seconds old.
        reactions.tick(5_000)
        assertTrue(reactions.heard(Reaction.FIRE, niko, "Niko", 5_000))
    }

    @Test
    fun `a phone no longer heard in the room is no longer counted`() {
        val reactions = RoomReactions()
        repeat(RoomReactions.TAKE_MOST) { reactions.heard(Reaction.FIRE, niko, "Niko", it.toLong()) }
        assertFalse(reactions.heard(Reaction.FIRE, niko, "Niko", 10))
        reactions.keepOnly(setOf(dvd))
        reactions.tick(3_000)
        assertTrue("forgotten with the rest of what was heard of it", reactions.heard(Reaction.FIRE, niko, "Niko", 3_000))
    }

    @Test
    fun `reactions are behind ROOM_REACTIONS in debug builds, sent and taken only with it, never from before`() {
        val flags = File("src/main/java/com/dd3boh/outertune/constants/Unreleased.kt").readText()
        assertTrue("val ROOM_REACTIONS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\"" in flags)
        val session = File("src/main/java/com/dd3boh/outertune/together/TogetherSession.kt").readText()
        assertTrue("is TogetherMessage.React -> if (Unreleased.ROOM_REACTIONS) reacted(message.reaction, from, now)" in session)
        val react = session.substringAfter("fun react(reaction: Reaction) {").substringBefore("\n    }\n")
        assertTrue(react.trim().startsWith("if (!Unreleased.ROOM_REACTIONS) return"))
        // Its word goes as every other, sealed with this phone's key (RoomSenderBoundTest).
        assertTrue("send(TogetherMessage.React(reaction))" in react)
        // A reaction a relay kept from before this phone came is never shown: only who made the room and its end are.
        val before = session.substringAfter("private fun fromBefore(").substringBefore("\n    }\n")
        assertFalse("React" in before)
        for (path in listOf("ui/player/RoomReactionsOnCover.kt", "ui/dialog/RoomReactionRow.kt")) {
            val ui = File("src/main/java/com/dd3boh/outertune/$path").readText()
            assertTrue("$path is drawn without the flag", "if (!Unreleased.ROOM_REACTIONS) return" in ui)
        }
        val sheet = File("src/main/java/com/dd3boh/outertune/ui/dialog/TogetherDialog.kt").readText()
        assertTrue("if (Unreleased.ROOM_REACTIONS && status.others > 0) {" in sheet)
    }

    @Test
    fun `its words are held from translators, with French beside them`() {
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        val names = listOf("together_react") + Reaction.entries.map { "together_reaction_${it.wire}" }
        for (name in names) {
            assertTrue("$name is not held in English", "<string name=\"$name\" translatable=\"false\">" in english)
            assertTrue("$name has no French", "<string name=\"$name\">" in french)
        }
    }
}
