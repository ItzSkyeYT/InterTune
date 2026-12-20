/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Whom a phone in a room says has joined it (Arrivals): whoever comes after it, and nobody who was there before. */
class ArrivalsTest {

    /** A phone's room as TogetherSession runs it: who it has heard and not lost since, and who it said had joined. */
    private class Phone(val host: Boolean) {
        val arrivals = Arrivals()
        val heard = RoomPresence(45_000)
        val said = mutableSetOf<String>()
        val joined = mutableListOf<String>()

        fun word(from: String, now: Long, here: Boolean = false, theHost: Boolean = false) {
            heard[from] = now
            heard.dropQuiet(now)
            arrivals.heard(now)
            if (here && said.add(from) && !theHost && arrivals.isNew(now, host)) joined += from
            said.retainAll(heard.keys)
        }
    }

    /** The room from [from] to [to]: the host's beat every six seconds (BeatPace), and each of [people] there every ten. */
    private fun Phone.play(from: Long, to: Long, people: List<String>, theHost: String? = "host") {
        for (now in from..to step 1_000) {
            if (theHost != null && now % BeatPace.STEADY_MS == 0L) word(theHost, now)
            if (theHost != null && now % 10_000 == 0L) word(theHost, now, here = true, theHost = true)
            people.forEachIndexed { i, who -> if ((now + i * 1_000) % 10_000 == 0L) word(who, now, here = true) }
        }
    }

    @Test
    fun `the host sees everyone come, the first at once`() {
        val host = Phone(host = true)
        host.word("bo", 1_000, here = true)
        host.word("ana", 1_500, here = true)
        assertEquals(listOf("bo", "ana"), host.joined)
        host.play(2_000, 60_000, listOf("bo", "ana"), theHost = null)
        assertEquals("once", listOf("bo", "ana"), host.joined)
    }

    @Test
    fun `a guest isn't told of those who were there, and is told of each who comes after`() {
        val guest = Phone(host = false)
        guest.play(1_000, 60_000, listOf("bo", "ana"))
        assertEquals(emptyList<String>(), guest.joined)
        guest.word("cat", 60_500, here = true)
        assertEquals(listOf("cat"), guest.joined)
        guest.play(61_000, 120_000, listOf("bo", "ana", "cat"))
        assertEquals(listOf("cat"), guest.joined)
    }

    @Test
    fun `nobody has just joined once a phone's own line was away`() {
        val guest = Phone(host = false)
        guest.play(1_000, 60_000, listOf("bo", "ana"))
        // A minute in a tunnel: everyone came off its list, and is heard for the first time again.
        guest.play(120_000, 180_000, listOf("bo", "ana"))
        assertEquals(emptyList<String>(), guest.joined)
        guest.word("cat", 180_500, here = true)
        assertEquals(listOf("cat"), guest.joined)
    }

    @Test
    fun `a clock set back tells nobody's coming by mistake`() {
        val guest = Phone(host = false)
        guest.play(1_000_000, 1_060_000, listOf("bo"))
        guest.word("ana", 500_000, here = true)
        assertEquals(emptyList<String>(), guest.joined)
    }

    @Test
    fun `the room asks it at each word, and never of the host or in a locked room`() {
        val session = File("src/main/java/com/dd3boh/outertune/together/TogetherSession.kt").readText()
        val event = session.substringAfter("private fun onEvent(event: NostrEvent) {").substringBefore("\n    }\n\n")
        assertTrue(event.indexOf("arrivals.heard(now)") in 0 until event.indexOf("if (message is TogetherMessage.Here) {"))
        assertTrue("val joined = newcomer && !message.owner && !roomLock.locked && arrivals.isNew(now, host = owner)" in event)
    }
}
