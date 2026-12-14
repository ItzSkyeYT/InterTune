/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Emojis in a room (Unreleased.ROOM_REACTIONS, for 0.14): the word that carries them, what a build before them makes of it,
 * how fast they go out, and the limits that keep anyone from flooding the others.
 */
class RoomReactionsTest {

    private val niko = "b2".repeat(32)
    private val dvd = "c3".repeat(32)
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)

    @After
    fun done() {
        scope.coroutineContext[Job]?.cancel()
    }

    /** What flies, as the room's sheet hears it. */
    private fun RoomReactions.flying(): MutableList<RoomReactions.Rising> = ArrayList<RoomReactions.Rising>().also { seen ->
        scope.launch { rising.collect { seen += it } }
    }

    private fun fields(text: String) = Json.parseToJsonElement(text).jsonObject.mapValues { it.value.jsonPrimitive.content }

    @Test
    fun `what was tapped comes back whole and in order, from its signer alone`() {
        val word = TogetherMessage.React(listOf("❤️", "❤️", "🤮", "🇫🇷", "🇯🇵", "👩‍🚀", "🔥"))
        val text = TogetherMessage.encode(word, sender = niko)
        assertEquals(word, TogetherMessage.decodeFrom(text, niko))
        assertNull("signed again with another key", TogetherMessage.decodeFrom(text, dvd))
        // The emojis and nothing else: no name of the sender's, which the room has from their Here.
        assertEquals(mapOf("t" to "react", "e" to "🔥 🤮"), fields(TogetherMessage.encode(TogetherMessage.React(listOf("🔥", "🤮")))))
    }

    @Test
    fun `nobody's text goes over the others' screens`() {
        assertNull(TogetherMessage.decode("""{"t":"react","e":"hello you"}"""))
        assertNull(TogetherMessage.decode("""{"t":"react","e":""}"""))
        assertNull(TogetherMessage.decode("""{"t":"react"}"""))
        assertNull(TogetherMessage.decode("""{"t":"react","e":{"x":1}}"""))
        assertEquals(TogetherMessage.React(listOf("🔥", "👏")), TogetherMessage.decode("""{"t":"react","e":"🔥 buy 🔥🔥 http://x 👏"}"""))
        // Nor more of them in a word than one carries, however long it is.
        val long = TogetherMessage.decode("""{"t":"react","e":"${List(5_000) { "🔥" }.joinToString(" ")}"}""") as TogetherMessage.React
        assertEquals(RoomReactions.WORD_MOST, long.emojis.size)
    }

    @Test
    fun `a build before reactions drops the word unread`() {
        // The words 0.13.1 (v0.13.1, the last release before reactions) and every build before it know. Any other is null
        // there: its decodeObject ends with else -> null, and its onEvent returns on a null before it counts anyone in, so
        // the room is as it was.
        val before = setOf(
            "state", "ping", "pong", "here", "suggest", "queue", "arrange", "propose", "notnow", "control", "kick", "move", "end", "bye",
        )
        assertFalse(fields(TogetherMessage.encode(TogetherMessage.React(listOf("🔥")), sender = niko))["t"] in before)
        // The same rule in this build, for a word of a later one.
        assertNull(TogetherMessage.decode("""{"t":"wave","e":"🔥"}"""))
        val session = File("src/main/java/com/dd3boh/outertune/together/TogetherSession.kt").readText()
        val onEvent = session.substringAfter("private fun onEvent(").substringBefore("heard[from] = now")
        assertTrue("a word that does not decode is dropped before anything", "?.let { TogetherMessage.decodeFrom(it, from) } ?: return" in onEvent)
    }

    @Test
    fun `tapped as fast as one likes, each flies here at once, and they go out together once a second`() {
        val reactions = RoomReactions()
        val flying = reactions.flying()
        assertTrue(reactions.tap("🔥", 10_000))
        assertEquals("the first goes at once", listOf("🔥"), reactions.due(10_000))
        // Ten a second for two seconds more.
        val words = mutableListOf<List<String>>()
        for (now in 10_100L..12_000L step 100) {
            assertTrue("at $now", reactions.tap(if (now < 11_000) "🤮" else "👏", now))
            reactions.due(now)?.let { words += it }
        }
        assertEquals(21, flying.size)
        assertTrue(flying.all { it.own && it.name == null })
        assertEquals("two words for twenty taps", 2, words.size)
        assertEquals(List(9) { "🤮" } + List(11) { "👏" }, words.flatten())
        assertNull("nothing left", reactions.due(20_000))
    }

    @Test
    fun `the last ones tapped go out by themselves`() {
        val reactions = RoomReactions()
        reactions.tap("🔥", 10_000)
        reactions.due(10_000)
        reactions.tap("👏", 10_300)
        assertNull(reactions.due(10_300))
        assertEquals("when to look again", 11_000L, reactions.nextAt(10_300))
        assertEquals(listOf("👏"), reactions.due(11_000))
        assertEquals("then only the pill is left", 13_300L, reactions.nextAt(11_000))
        reactions.tick(13_300)
        assertNull(reactions.nextAt(13_300))
        // A clock set back holds nothing back.
        reactions.tap("👏", 500)
        assertEquals(listOf("👏"), reactions.due(500))
    }

    @Test
    fun `another phone's word looks as it was tapped, with its name on the first now and then`() {
        val reactions = RoomReactions()
        val flying = reactions.flying()
        assertEquals(4, reactions.heard(listOf("🔥", "🔥", "🤮", "👏"), niko, "Niko", 10_000))
        assertEquals(listOf("🔥", "🔥", "🤮", "👏"), flying.map { it.emoji })
        assertEquals("over the second they were tapped in", listOf(10_000L, 10_250L, 10_500L, 10_750L), flying.map { it.at })
        assertEquals(listOf("Niko", null, null, null), flying.map { it.name })
        assertTrue(flying.none { it.own })
        flying.clear()
        reactions.heard(listOf("🔥"), niko, "Niko", 11_000)
        reactions.heard(listOf("❤️"), dvd, "dvd", 11_100)
        reactions.heard(listOf("🔥"), niko, "Niko", 12_600)
        assertEquals("each person's own", listOf(null, "dvd", "Niko"), flying.map { it.name })
    }

    @Test
    fun `a phone that floods shows so much and no more, and the others still show`() {
        val reactions = RoomReactions()
        val flying = reactions.flying()
        // Not one of ours: a full word ten times a second, for three seconds.
        for (now in 10_000L until 13_000L step 100) reactions.heard(List(500) { "💩" }, niko, "Niko", now)
        assertEquals(RoomReactions.TAKE_MOST, flying.size)
        assertEquals(1, reactions.heard(listOf("❤️"), dvd, "dvd", 13_000 - 1))
        assertTrue("and again once that is past", reactions.heard(listOf("💩"), niko, "Niko", 13_000) > 0)
        // Gone from the room, it is no longer counted.
        reactions.heard(List(20) { "💩" }, niko, "Niko", 13_050)
        reactions.keepOnly(setOf(dvd))
        assertEquals(20, reactions.heard(List(20) { "💩" }, niko, "Niko", 13_060))
    }

    @Test
    fun `nobody taps faster than two thumbs can`() {
        val reactions = RoomReactions()
        val taps = (0 until 3_000L step 10).count { reactions.tap("🔥", 10_000 + it) }
        assertEquals(RoomReactions.SEND_MOST, taps)
        assertTrue("past what anyone taps", RoomReactions.SEND_MOST * 1000 / RoomReactions.WINDOW_MS >= 15)
        assertTrue("a phone takes all that another of ours sends", RoomReactions.TAKE_MOST >= RoomReactions.SEND_MOST)
        assertTrue("and a word holds a second of it", RoomReactions.WORD_MOST >= RoomReactions.SEND_MOST * RoomReactions.SEND_EVERY_MS / RoomReactions.WINDOW_MS)
    }

    @Test
    fun `the cover has one pill a person, with their newest, and three at most`() {
        val reactions = RoomReactions()
        reactions.heard(listOf("🔥"), niko, "Niko", 10_000)
        reactions.heard(listOf("❤️"), dvd, "dvd", 10_100)
        reactions.heard(listOf("🤮", "👏"), niko, "Niko", 11_000)
        assertEquals("in their places", listOf("Niko" to "👏", "dvd" to "❤️"), reactions.shown.value.map { it.name to it.emoji })
        reactions.heard(listOf("😮"), "a1", "Ana", 11_100)
        reactions.heard(listOf("😮"), "e5", "Eve", 11_200)
        assertEquals("a fourth is left out", listOf("Niko", "dvd", "Ana"), reactions.shown.value.map { it.name })
        // This phone's own always shows, in the first one's place.
        reactions.tap("😂", 11_300)
        assertEquals(listOf("dvd", "Ana", null), reactions.shown.value.map { it.name })
        // Each goes three seconds after their last.
        assertEquals(listOf("😂"), reactions.due(11_300))
        assertEquals(13_100L, reactions.nextAt(11_300))
        reactions.tick(13_100)
        assertEquals(listOf("Ana", null), reactions.shown.value.map { it.name })
    }

    @Test
    fun `one's own emojis - added once, the oldest goes when there are too many, and any can be taken out`() {
        var stored = ""
        for (emoji in listOf("🦆", "🇫🇷", "🦆", "🔥")) stored = RoomEmojis.with(stored, emoji)
        assertEquals("once, and none that everyone has", listOf("🦆", "🇫🇷"), RoomEmojis.own(stored))
        stored = RoomEmojis.without(stored, "🦆")
        assertEquals(listOf("🇫🇷"), RoomEmojis.own(stored))
        val many = listOf("🍕", "🍔", "🍟", "🌭", "🍿", "🥓", "🥚")
        for (emoji in many) stored = RoomEmojis.with(stored, emoji)
        assertEquals(many, RoomEmojis.own(stored))
        // From a backup that was changed by hand: only emojis come through.
        assertEquals(listOf("🍕"), RoomEmojis.own("hello 🍕 <b> 🍕🍕"))
        assertEquals(emptyList<String>(), RoomEmojis.own(null))
        // With the button that adds one, everyone's are as long a line as the most of one's own.
        assertEquals(RoomEmojis.OWN_MOST, RoomEmojis.EVERYONES.size + 1)
        assertTrue("🤮" in RoomEmojis.EVERYONES)
        assertTrue(RoomEmojis.EVERYONES.all { OneEmoji.of(it) == it })
    }

    @Test
    fun `reactions are behind ROOM_REACTIONS in debug builds, sent and taken only with it, never from before`() {
        val flags = File("src/main/java/com/dd3boh/outertune/constants/Unreleased.kt").readText()
        assertTrue("val ROOM_REACTIONS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\"" in flags)
        val session = File("src/main/java/com/dd3boh/outertune/together/TogetherSession.kt").readText()
        assertTrue("is TogetherMessage.React -> if (Unreleased.ROOM_REACTIONS) reacted(message.emojis, from, now)" in session)
        val react = session.substringAfter("fun react(emoji: String) {").substringBefore("\n    }\n")
        assertTrue(react.trim().startsWith("if (!Unreleased.ROOM_REACTIONS) return"))
        // They go as every other word, sealed with this phone's key (RoomSenderBoundTest), and only when it is time.
        assertTrue("reactions.due(now)?.let { send(TogetherMessage.React(it)) }" in session)
        // A reaction a relay kept from before this phone came is never shown: only who made the room and its end are.
        val before = session.substringAfter("private fun fromBefore(").substringBefore("\n    }\n")
        assertFalse("React" in before)
        for (path in listOf("ui/player/RoomReactionsOnCover.kt", "ui/dialog/RoomReactionRow.kt", "ui/dialog/RisingReactions.kt")) {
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
        for (name in listOf("together_react", "together_add_emoji")) {
            assertTrue("$name is not held in English", "<string name=\"$name\" translatable=\"false\">" in english)
            assertTrue("$name has no French", "<string name=\"$name\">" in french)
        }
    }
}
