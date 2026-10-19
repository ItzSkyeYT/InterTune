/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The words on the watch: English and French from the start, and no em dash in either. */
class WordsTest {

    private fun names(file: File): Set<String> =
        Regex("""<(?:string|plurals) name="([^"]+)"(?![^>]*translatable="false")""").findAll(file.readText()).map { it.groupValues[1] }.toSet()

    private val english = File("src/main/res/values/strings.xml")
    private val french = File("src/main/res/values-fr/strings.xml")

    @Test
    fun `every English line has its French one, and no more`() {
        assertEquals(names(english), names(french))
    }

    @Test
    fun `no em dash anywhere`() {
        for (file in listOf(english, french)) assertTrue("an em dash in $file", '\u2014' !in file.readText())
    }
}
