/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One listen writes one row, in a room or out of one, read from the source as the other wiring tests do, since no player
 * runs on the JVM. media3's play-time counter reports by session, not by play (17 Dec 2026, the room walks in
 * experiments/features/room-plays/proof-1217): one play reported twice wrote a second whole row, counted, with an event, a
 * play count, a scrobble to Last.fm and ListenBrainz and a ping to YouTube's history. The rule is DoubleReportsTest's.
 */
class DoublePlayWiringTest {
    /** The source without its comments, so a sentence that names a call is not taken for one. */
    private val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""(^|\s)//.*$""", RegexOption.MULTILINE), "$1")

    private val stats = blockAfter(service, "override fun onPlaybackStatsReady(")

    /** Everything a counted play writes or sends, and the row itself. */
    private val writes = listOf("logListen(", "incrementPlayCount(", "Event(", "scrobbler.scrobble(", "YouTube.registerPlayback(", "insertExclusion(")

    @Test
    fun `media3's second report of one play goes no further than where it comes in`() {
        val check = stats.indexOf("doubleReports.repeats(")
        assertTrue("onPlaybackStatsReady asks nothing of DoubleReports", check >= 0)
        assertTrue("asked on another thread than the one the reports come in on, in their order", check < stats.indexOf("offloadScope.launch {"))
        val drop = blockAfter(stats, "doubleReports.repeats(")
        assertTrue(drop, Regex("""\breturn\s*$""").containsMatchIn(drop.trim()))
        for (write in writes) assertTrue("$write comes before the second report is let go", stats.indexOf(write) > check)
    }

    @Test
    fun `a report that finds no play of its song left in the book writes nothing, counts nothing and sends nothing`() {
        val none = stats.indexOf("closed.play ?: run {")
        assertTrue("the play the stats close is not asked for", none >= 0)
        assertTrue("return@launch" in blockAfter(stats, "closed.play ?: run {"))
        // The whole row written for a report with no play left, counted, came after this.
        for (write in writes) assertTrue("$write comes before a report with no play left is let go", stats.indexOf(write) > none)
    }

    /** The block that the one [head] in [text] opens, between its braces. */
    private fun blockAfter(text: String, head: String): String {
        val at = text.indexOf(head)
        assertTrue("no $head", at >= 0)
        assertEquals("more than one $head", -1, text.indexOf(head, at + 1))
        val open = text.indexOf('{', at)
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(open + 1, i)
            }
        }
        throw AssertionError("the block of $head never closes")
    }
}
