/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A line cut at its start or in its middle has no space between its letters before Android 15 (#456). There Compose lays
 * such a line out twice when its letters are spaced, and cuts the text where the phone's layout says its "…" goes,
 * without a check: a Huawei on Android 10 gave it a place outside the text, and the saved queues' names closed the app
 * (StringIndexOutOfBoundsException in AndroidParagraph's constructor, Compose 1.9.4, which 0.13.6 still has; 1.13 does
 * the same). With no spacing that second layout never runs. Compose's own code needs a device; this holds the rule.
 */
class EllipsisSpacingTest {

    @Test
    fun `no space between the letters before Android 15, the style's own from 15`() {
        for (sdk in 24..34) assertEquals("Android API $sdk", 0.sp, ellipsisLetterSpacing(sdk))
        assertEquals(TextUnit.Unspecified, ellipsisLetterSpacing(35))
        assertEquals(TextUnit.Unspecified, ellipsisLetterSpacing(36))
    }

    @Test
    fun `every line cut at its start or in its middle takes that spacing`() {
        val sources = File("src/main/java")
        val cut = Regex("""TextOverflow\.(StartEllipsis|MiddleEllipsis)""")
        val found = mutableListOf<String>()
        val missing = mutableListOf<String>()
        for (file in sources.walkTopDown().filter { it.extension == "kt" }) {
            val lines = file.readLines()
            for (at in lines.indices) {
                val code = lines[at].trim()
                if (code.startsWith("*") || code.startsWith("/*") || code.startsWith("//") || !cut.containsMatchIn(code)) continue
                val where = "${file.relativeTo(sources).path}:${at + 1}"
                found += where
                // The same Text: its arguments sit within a few lines of each other.
                val call = lines.subList(maxOf(0, at - 8), minOf(lines.size, at + 9))
                if (call.none { "letterSpacing = ellipsisLetterSpacing()" in it }) missing += where
            }
        }
        // The saved queues' names and the sign-in page's address at least: a search that finds none has stopped looking.
        assertTrue(found.toString(), found.size >= 2)
        assertEquals(emptyList<String>(), missing)
    }
}
