/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regexes that Android's own engine (ICU) refuses before Android 10, though the JVM these tests run on takes them.
 * 0.13.5's first builds wrote \p{IsLatin} in innertube's PageHelper: on Android 7, 8 and 9 the class could not load
 * (PatternSyntaxException U_ILLEGAL_ARGUMENT_ERROR, then NoClassDefFoundError), so Home's YouTube rows, search and
 * every album, artist and playlist page failed there, and no test here could see it. A script is written
 * \p{sc=Latin}, which both engines read.
 */
class RegexPortabilityTest {
    private val roots = listOf("src/main", "../innertube/src/main").map(::File).filter { it.isDirectory }

    @Test
    fun `no regex names a script the Java way, which Android before 10 cannot compile`() {
        assertTrue("no sources found from ${File(".").absolutePath}", roots.isNotEmpty())
        val javaOnly = Regex("""\\[pP]\{(Is|java)[A-Za-z]""")
        val found = roots.flatMap { root ->
            root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .flatMap { file -> file.readLines().mapIndexedNotNull { i, line -> if (javaOnly.containsMatchIn(line)) "${file.path}:${i + 1}: ${line.trim()}" else null } }
                .toList()
        }
        assertTrue("write \\p{sc=Latin} rather than \\p{IsLatin}:\n" + found.joinToString("\n"), found.isEmpty())
    }

    @Test
    fun `the byline patterns still tell a count from an artist on the JVM`() {
        // The same intersection as PageHelper's, in the form both engines take.
        val notLatinLetter = Regex("""[\p{L}&&[^\p{sc=Latin}]]""")
        assertTrue(notLatinLetter.matches("ä").not())
        assertTrue(notLatinLetter.matches("万"))
        assertTrue(notLatinLetter.matches("и"))
    }
}
