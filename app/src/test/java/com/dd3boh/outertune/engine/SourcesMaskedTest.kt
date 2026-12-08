/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every reader of impression.sources, and of a card's sources, masks it with the bits it means (PLAN-1203.md, "Before
 * step 3 writes origins into the log"). Since the 0.14 engine's step 3 the column also holds each card's origins from 16
 * up (CardImpressions), so a reader comparing the whole value, `sources == 1` or `sources IN (1, 2)`, would take a row
 * with origins for another row. This reads the app's code and the SQL in it and fails on any such comparison, so a
 * reader written later can't change what the old ones read: SourceMix, EngineSql's evidence query, the assembly's
 * split, EngineRow's split check and RowBuildCodec all mask today.
 */
class SourcesMaskedTest {
    // Kotlin: a comparison after the operand or before it. An infix mask (`and`) binds tighter than any of them, so
    // `x.sources and LISTS == 0` and `bits and x.sources == 0` are masked; `&&` and `||` bind looser, so they are not.
    private val compare = Regex("""^(===?|!==?|<=|>=|<(?![<=])|>(?![>=]))""")
    private val compareBefore = Regex("""(===?|!==?|<=|>=|(?<![-<>])<|(?<![-<>=])>)$""")
    private val maskAfter = Regex("""^(and|or|xor|shl|shr|ushr)\b|^[.(\[]""")
    private val maskBefore = Regex("""\b(and|or|xor)$""")
    private val receiver = Regex("""[\w\])?!.]*$""")
    private val word = Regex("""\bsources\b""")

    // SQL: SQLite's & and | bind tighter than its comparisons, so `(sources & 4) != 0` and `4 & sources = 4` are masked.
    private val looksLikeSql = Regex("""\b(SELECT|WHERE|UPDATE|DELETE|INSERT|JOIN)\b""", RegexOption.IGNORE_CASE)
    private val sqlCompare = Regex("""^(==?|!=|<>|<=|>=|<|>|IN\b|NOT\s+IN\b|BETWEEN\b|IS\b|LIKE\b|GLOB\b)""", RegexOption.IGNORE_CASE)
    private val sqlCompareBefore = Regex("""(==?|!=|<>|<=|>=|<|>|GROUP\s+BY)$""", RegexOption.IGNORE_CASE)
    private val sqlMaskBefore = Regex("""[&|]$|\bSET$""", RegexOption.IGNORE_CASE)
    private val sqlMaskAfter = Regex("""^([&|]|<<|>>)""")
    private val wordSql = Regex("""\bsources\b""", RegexOption.IGNORE_CASE)

    /** Every whole-value comparison of `sources` in [text], as "line: what". */
    private fun unmasked(text: String): List<String> {
        val split = KotlinSource.split(text)
        val found = ArrayList<String>()
        val code = split.code
        for (m in word.findAll(code)) {
            // The receiver (`card?.`, `it.`, `rows[0].`) is part of the operand.
            val left = code.substring(maxOf(0, m.range.first - 200), m.range.first).replace(receiver, "").trimEnd()
            val right = code.substring(m.range.last + 1, minOf(code.length, m.range.last + 201)).trimStart()
            val forward = compare.containsMatchIn(right) && !Regex("""^[!=]==?\s*null\b""").containsMatchIn(right) && !maskBefore.containsMatchIn(left)
            val within = Regex("""^!?in\b""").containsMatchIn(right) && !Regex("""\bfor\s*\($""").containsMatchIn(left)
            val backward = compareBefore.containsMatchIn(left) && !maskAfter.containsMatchIn(right)
            val whole = Regex("""\bwhen\s*\($""").containsMatchIn(left) && right.startsWith(")")
            if (forward || within || backward || whole) {
                val line = split.lineOf(m.range.first)
                found += "$line: ${code.lineSequence().drop(line - 1).first().trim()}"
            }
        }
        for (lit in split.literals) {
            if (!looksLikeSql.containsMatchIn(lit.text)) continue
            for (m in wordSql.findAll(lit.text)) {
                val left = lit.text.substring(0, m.range.first).trimEnd()
                val right = lit.text.substring(m.range.last + 1).trimStart()
                val forward = sqlCompare.containsMatchIn(right) && !sqlMaskBefore.containsMatchIn(left)
                val backward = sqlCompareBefore.containsMatchIn(left) && !sqlMaskAfter.containsMatchIn(right)
                if (forward || backward) found += "${lit.line}: ${lit.text.trim().lines().joinToString(" ") { it.trim() }}"
            }
        }
        return found
    }

    @Test
    fun `the reading of the code finds a whole comparison wherever it is written, and passes every masked one`() {
        val whole = listOf(
            "if (c.sources == Provenance.YOUTUBE) x()",
            "val ok = r.sources != 0",
            "if (card.sources in 1..3) x()",
            "when (card.sources) { 1 -> a() }",
            "val y = Provenance.LASTFM == it.sources",
            "val z = 1 == c.sources || other",
            "if (c.sources > 0) x()",
            "if (rows[0].sources >= 16) x()",
            // Text that only looks like a comment or a string: a quote in a character literal, a URL's //.
            "val q = '\"'; if (c.sources == 1) x()",
            "val url = \"https://example.org/a\"; if (c.sources == 1) x()",
            "const val Q = \"\"\"SELECT * FROM impression WHERE sources = 1\"\"\"",
            "@Query(\"SELECT id FROM impression WHERE sources IN (1, 2)\")",
            "const val Q = \"\"\"\n    SELECT id FROM impression\n    WHERE team = 1 AND sources\n      NOT IN (0)\n\"\"\"",
            "@Query(\"SELECT id FROM impression WHERE 1 = sources\")",
            "@Query(\"SELECT sources, COUNT(*) FROM impression GROUP BY sources\")",
            "@Query(\"SELECT id FROM impression WHERE sources > 0\")",
        )
        for (text in whole) assertEquals(text, 1, unmasked(text).size)
        val fine = listOf(
            "if (c.sources and Provenance.LISTS == 0) x()",
            "val k = x == c.sources and Provenance.SOURCES",
            "val n = bits and c.sources == 0",
            "Impression(buildId = 1, sources = card?.sources ?: 0)",
            "val sources = when (lane) { Lane.RELATED -> 1; else -> 0 }",
            "Candidate(id, lane, f, z, seed, artist, group, sources)",
            "if (sources == null) return",
            "for (sources in lists) x()",
            "if (x.sources.size == 0) x()",
            "val s = \"\${c.sources}\"",
            "// c.sources == 1, in a comment\n/* sources IN (1, 2) /* nested */ sources == 4 */ val a = 1",
            "/** A KDoc: `sources == 1` means nothing here. */ val a = 1",
            "Log.d(TAG, \"sources == 1 is not SQL\")",
            "const val Q = \"\"\"SELECT id FROM impression WHERE (sources & 4) != 0 AND (sources & 11) IN (1, 2, 8)\"\"\"",
            "const val Q = \"\"\"SELECT songId, CASE r.source WHEN 0 THEN 1 ELSE 0 END AS sources\nFROM related_song_map r\"\"\"",
            "const val Q = \"\"\"UPDATE impression SET sources = sources | 16 WHERE id = 1\"\"\"",
            "@Query(\"SELECT id FROM impression WHERE 4 & sources = 4\")",
        )
        for (text in fine) assertEquals(text, emptyList<String>(), unmasked(text))
    }

    @Test
    fun `no reader of the app compares sources whole, in its code or in its SQL`() {
        val files = KotlinSource.mainFiles()
        assertTrue("the app's sources are where this test looks", files.size > 500 && files.any { it.name == "EngineSql.kt" } && files.any { it.name == "Origin.kt" })
        val found = files.flatMap { f -> unmasked(f.readText()).map { "${f.name}:$it" } }
        assertEquals("compare only what a mask leaves, as SourceMix and EngineSql do", emptyList<String>(), found)
        // It read the readers it is meant to hold: the evidence query's SQL and the code that masks a card's bits.
        val sql = files.first { it.name == "EngineSql.kt" }.let { KotlinSource.split(it.readText()).literals }
        assertTrue(sql.any { "(sources & 4) != 0" in it.text })
        val lanes = KotlinSource.split(files.first { it.name == "Lanes.kt" }.readText()).code
        assertTrue(word.findAll(lanes).count() >= 3)
    }
}
