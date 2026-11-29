/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * What a room leaves behind: its queue plays on when it is over, and the songs others put in it still teach nothing.
 * Until 29 Nov 2026 each of them taught as this phone's own pick from the moment the room ended.
 */
class AfterRoomTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, AfterRoom.FILE) }

    @Test
    fun `the songs others put in stay theirs in the queue the room left, and only there`() {
        val after = AfterRoom(file)
        assertFalse("nothing before a room", after.isTheirs(7L, "host1"))
        after.over(7L, theirs = listOf("host1", "host2"), mine = listOf("mine1"))
        assertTrue(after.isTheirs(7L, "host1"))
        assertFalse("this phone's own", after.isTheirs(7L, "mine1"))
        assertFalse("another queue", after.isTheirs(8L, "host1"))
        assertFalse("no queue", after.isTheirs(null, "host1"))
    }

    @Test
    fun `it is still known after a restart`() {
        AfterRoom(file).over(7L, theirs = listOf("host1", "a-B_9"), mine = emptyList())
        val again = AfterRoom(file)
        assertTrue(again.isTheirs(7L, "host1"))
        assertTrue(again.isTheirs(7L, "a-B_9"))
        assertFalse(again.isTheirs(7L, "host2"))
    }

    @Test
    fun `a later room in the same queue adds to it, and a song this phone put in is its own from then on`() {
        val after = AfterRoom(file)
        after.over(7L, theirs = listOf("host1", "host2"), mine = emptyList())
        after.over(7L, theirs = listOf("guest1", "both"), mine = listOf("host1", "both"))
        assertEquals(
            listOf(false, true, true, false),
            listOf("host1", "host2", "guest1", "both").map { after.isTheirs(7L, it) },
        )
        assertEquals(listOf(false, true, true, false), listOf("host1", "host2", "guest1", "both").map { AfterRoom(file).isTheirs(7L, it) })
    }

    @Test
    fun `a room of this phone's own songs leaves nothing`() {
        AfterRoom(file).over(7L, theirs = emptyList(), mine = listOf("mine1"))
        assertFalse(file.exists())
    }

    @Test
    fun `a file it cannot read, or an id that is none, says nothing`() {
        file.writeText("no equals sign\nseven=host1\n9=host9 bad/id\n")
        val after = AfterRoom(file)
        assertTrue(after.isTheirs(9L, "host9"))
        assertFalse(after.isTheirs(9L, "bad/id"))
        assertFalse(after.isTheirs(7L, "host1"))
        after.over(10L, theirs = listOf("two words", "line\nbreak", "good"), mine = emptyList())
        assertEquals(listOf(true, false), listOf("good", "two words").map { AfterRoom(file).isTheirs(10L, it) })
    }

    @Test
    fun `only so many queues and songs are kept, the oldest forgotten first`() {
        val after = AfterRoom(file)
        for (queue in 1L..AfterRoom.QUEUES + 1L) after.over(queue, theirs = listOf("host$queue"), mine = emptyList())
        assertFalse(after.isTheirs(1L, "host1"))
        assertTrue(after.isTheirs(2L, "host2"))
        after.over(99L, theirs = (0..WhoAdded.KEPT).map { "s$it" }, mine = emptyList())
        assertFalse(after.isTheirs(99L, "s0"))
        assertTrue(after.isTheirs(99L, "s${WhoAdded.KEPT}"))
    }

    // The wiring.

    private val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()

    private fun body(start: String) = service.substringAfter(start).substringBefore("\n    }\n")

    @Test
    fun `everyone asks one question, of the room that is on and of the ones that are over`() {
        val asks = service.substringAfter("private fun roomTeaches(songId: String): Boolean? =").substringBefore("\n\n")
        assertTrue(asks, "afterRoom.isTheirs(queueBoard.getCurrentQueue()?.id, songId)" in asks && "together.value?.learnsFrom(songId)" in asks)
        assertEquals("nobody asks the room alone", 1, Regex("""learnsFrom\(""").findAll(service).count())
        assertEquals("the play, the like, the swipe out and the queue's run, twice", 5, Regex("""(?<!fun )roomTeaches\(""").findAll(service).count())
    }

    @Test
    fun `whose the songs are is kept before every end of a room, and not for one that only moves`() {
        val stop = body("fun stopTogether()")
        assertTrue(stop, stop.indexOf("keepWhose(together.value)") in 0 until stop.indexOf("together.value?.stop()"))
        val pause = body("private fun pauseTogether()")
        assertTrue(pause, pause.indexOf("keepWhose(together.value)") in 0 until pause.indexOf("together.value?.stop()"))
        val start = body("fun startTogether(")
        assertTrue(start, start.indexOf("if (!moving) keepWhose(together.value)") in 0 until start.indexOf("it.closeNow()"))
    }
}
