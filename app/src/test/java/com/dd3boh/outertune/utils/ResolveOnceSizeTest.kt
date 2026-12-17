/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The stream walk stays in functions a debug build can run.
 *
 * YTPlayerUtils.resolveOnce was one function of 586 lines of code, and 69,638 dex code units in a
 * debug build: past the 65,535 that the interpreter of a debuggable app goes into one function.
 * Resumed far into it after a wait, a debug app died natively in libart, at 19 of 20 cold starts on
 * the emulator (14 Dec 2026, experiments/bugs/art-crash-1214.py). Releases go through R8 and were
 * at 28,000 to 30,000, so no listener had it; every debug app and emulator walk did.
 *
 * Since 17 Dec resolveOnce chooses the chain and a Walk asks it, each client's turn a function of
 * its own. In a debug build resolveOnce is now 2,776 units and none of the walk's functions has
 * 4,000 (experiments/bugs/method_size.py). Units can't be counted in a test, lines can: about 25
 * units a line now, where the one function it was came to 120. Even at 120 a line, the most this
 * allows is 30,000. A function of the walk that grows past it is cut again.
 */
class ResolveOnceSizeTest {
    private val source = File("src/main/java/com/dd3boh/outertune/utils/YTPlayerUtils.kt").readLines()

    /** How many of [lines] are code: neither blank nor a comment. */
    private fun code(lines: List<String>): Int = lines.count { line ->
        val text = line.trim()
        text.isNotEmpty() && !text.startsWith("//") && !text.startsWith("*") && !text.startsWith("/*")
    }

    /** The lines from the one that starts with [head] to the first after it that is [end] and nothing else. */
    private fun block(head: String, end: String): List<String> {
        val start = source.indexOfFirst { it.startsWith(head) }
        assertTrue("`${head.trim()}` was not found", start >= 0)
        val stop = (start until source.size).first { source[it] == end }
        return source.subList(start, stop + 1)
    }

    /**
     * The functions declared in [body] at the depth of a class's members, each with its lines of
     * code: from its head to the brace that closes it at that depth, or its one line.
     */
    private fun functionsOf(body: List<String>): Map<String, Int> {
        val head = Regex("""^ {8}(?:suspend )?fun (?:<[^>]+> )?([\w.<>?]+)\(""")
        val found = mutableMapOf<String, Int>()
        for ((at, line) in body.withIndex()) {
            val name = head.find(line)?.groupValues?.get(1) ?: continue
            val end = if (line.trimEnd().endsWith("{") || line.trimEnd().endsWith("(")) (at until body.size).first { body[it] == "        }" } else at
            found[name] = code(body.subList(at, end + 1))
        }
        return found
    }

    @Test
    fun `resolveOnce chooses the chain and leaves the walk to a class of its own`() {
        val resolve = block("    private suspend fun resolveOnce(", "    }")
        assertTrue("resolveOnce has ${code(resolve)} lines of code", code(resolve) <= MOST)
        assertTrue("resolveOnce no longer hands the chain to a Walk", resolve.any { it.trim() == "Walk(" })
        assertTrue("the clients are walked in resolveOnce again", resolve.none { "clients.withIndex()" in it })
    }

    @Test
    fun `each client's turn is a function of its own, and none of the walk's is long`() {
        val walk = block("    private class Walk(", "    }")
        val loop = walk.indexOfFirst { it.trim() == "for ((clientIndex, client) in clients.withIndex()) {" }
        assertTrue("the walk's loop was not found", loop >= 0)
        assertEquals("if (!turn(clientIndex, client)) break", walk[loop + 1].trim())
        assertEquals("}", walk[loop + 2].trim())
        val functions = functionsOf(walk)
        for (step in listOf("walk", "turn", "served", "ended", "chainDone")) assertTrue("$step was not found", step in functions)
        for ((name, lines) in functions) assertTrue("$name has $lines lines of code", lines <= MOST)
    }

    private companion object {
        /** The most lines of code of any of them. None had more than 175 on 17 Dec 2026. */
        const val MOST = 250
    }
}
