/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The visits' file (VisitLog): what goes in comes out, a line that does not read is skipped, and it stays small. */
class VisitLogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun visit(at: Long, seen: List<String> = listOf("dQw4w9WgXcQ", "LSabcdEFGH"), taps: List<VisitTap> = listOf(VisitTap(at + 5000, "dQw4w9WgXcQ"))) =
        Visit(at, at + 60_000, ENGINE_ROW_KEY, 5, seen, taps)

    @Test
    fun `a visit reads back as it was written, whatever its songs' ids hold`() {
        val odd = visit(now, seen = listOf("a,b", "c:d", "e\tf", "g h", "100%", "été", "x+y"), taps = listOf(VisitTap(now + 1, "a,b"), VisitTap(now + 2, "c:d")))
        assertEquals(odd, VisitLog.decode(VisitLog.encode(odd)))
        val bare = Visit(now, now + 1, YOUTUBE_ROW_KEY, 0, emptyList(), emptyList())
        assertEquals(bare, VisitLog.decode(VisitLog.encode(bare)))
        assertFalse("one line", '\n' in VisitLog.encode(odd))
    }

    @Test
    fun `a line that does not read is skipped, the others kept`() {
        val dir = folder.newFolder("engine")
        val good = visit(now - day)
        File(dir, VisitLog.FILE).writeText(
            "2\t1\t2\t1\t0\t\t\n" +          // a later version's line
                "1\tnot a number\t2\t1\t0\t\t\n" +
                "1\t5\n" +
                VisitLog.encode(good) + "\n" +
                "1\t${now}\t${now + 1}\t1\t0\ta\t99:",     // cut off while written
        )
        assertNull(VisitLog.decode("1\t${now}\t${now + 1}\t1\t0\ta\tnot-a-moment:x"))
        assertNull("a tap cut before its song", VisitLog.decode("1\t${now}\t${now + 1}\t1\t0\ta\t99"))
        assertEquals(listOf(good), VisitLog.read(dir, now))
    }

    @Test
    fun `appended visits are read oldest first, only the last sixty days, and a missing file is none`() {
        val dir = File(folder.root, "engine")
        assertTrue(VisitLog.read(dir, now).isEmpty())
        val old = visit(now - (VisitLog.KEEP_DAYS + 1) * day)
        val b = visit(now - 2 * day)
        val a = visit(now - 3 * day)
        for (v in listOf(old, b, a)) VisitLog.append(dir, v, now)
        assertEquals(listOf(a, b), VisitLog.read(dir, now))
        VisitLog.clear(dir)
        assertTrue(VisitLog.read(dir, now).isEmpty())
        assertFalse(File(dir, VisitLog.FILE).exists())
    }

    @Test
    fun `at most so many visits are read, and past its size the file is written again with the newest in half of it`() {
        val dir = folder.newFolder("engine")
        val small = List(VisitLog.MAX + 10) { visit(now - day + it * 1000L, seen = emptyList(), taps = emptyList()) }
        File(dir, VisitLog.FILE).writeText(small.joinToString("") { VisitLog.encode(it) + "\n" })
        assertEquals(small.takeLast(VisitLog.MAX), VisitLog.read(dir, now))

        val old = List(50) { visit(now - (VisitLog.KEEP_DAYS + 5) * day + it) }
        val many = List(6000) { visit(now - day + it * 1000L, seen = List(20) { s -> "song${s}xxxxxx" }) }
        File(dir, VisitLog.FILE).writeText((old + many).joinToString("") { VisitLog.encode(it) + "\n" })
        assertTrue(File(dir, VisitLog.FILE).length() > VisitLog.TRIM_AT_BYTES)
        val last = visit(now)
        VisitLog.append(dir, last, now)
        val file = File(dir, VisitLog.FILE)
        assertTrue(file.length() <= VisitLog.TRIM_AT_BYTES / 2)
        val kept = file.readLines().map { VisitLog.decode(it)!! }
        assertEquals(last, kept.last())
        assertEquals("the newest, in order", (many + last).takeLast(kept.size), kept)
        assertTrue("the old ones went first", kept.none { it in old })
        assertFalse(File(dir, "${VisitLog.FILE}.tmp").exists())
    }
}
