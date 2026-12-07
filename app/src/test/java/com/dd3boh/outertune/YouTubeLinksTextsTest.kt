/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune

import com.dd3boh.outertune.utils.makeTimeString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The words of YouTube links (Unreleased.YOUTUBE_LINKS): "Link you copied", "Play from 1:30", and the three lines a link
 * that can't play says. Held from translators until he has seen them, the French beside the English and his to check
 * before it ships (6 Dec 2026). Short and plain, as the app's words are (TASTE.md).
 */
class YouTubeLinksTextsTest {
    private val names = listOf("copied_link", "play_from_time", "link_live_video", "link_not_started", "link_kind_not_opened")

    private fun texts(folder: String): Map<String, String> {
        val file = File("src/main/res/$folder/strings-ot.xml").readText()
        return names.associateWith { name ->
            val found = Regex("""<string name="$name" translatable="false">([^<]*)</string>""").find(file)
            assertNotNull("$folder: $name is missing or open to translators", found)
            found!!.groupValues[1]
        }
    }

    @Test
    fun `the five are held from translators, in English and in French`() {
        assertEquals(names.size, texts("values").size)
        assertEquals(names.size, texts("values-fr").size)
    }

    @Test
    fun `each is two short sentences at most, with no dash or semicolon`() {
        for (folder in listOf("values", "values-fr")) {
            for ((name, text) in texts(folder)) {
                assertTrue("$folder $name: $text", text.count { it == '.' } <= 2 && text.length <= 90)
                assertFalse("$folder $name: $text", text.contains('—') || text.contains('–') || text.contains(';'))
            }
        }
    }

    @Test
    fun `the French is French, not the English again`() {
        val english = texts("values")
        val french = texts("values-fr")
        for (name in names) assertNotEquals(name, english[name], french[name])
    }

    @Test
    fun `Play from names the time, as the player writes it`() {
        assertEquals("Play from %1\$s", texts("values")["play_from_time"])
        assertEquals("Lire à partir de %1\$s", texts("values-fr")["play_from_time"])
        assertEquals("Play from 12:34", "Play from %1\$s".format(makeTimeString(754_000L)))
        assertEquals("Play from 1:02:03", "Play from %1\$s".format(makeTimeString(3_723_000L)))
    }

    @Test
    fun `the English says it plainly`() {
        val english = texts("values")
        assertEquals("Link you copied", english["copied_link"])
        assertEquals("InterTune can\\'t play live videos.", english["link_live_video"])
        assertEquals("This video hasn\\'t started yet.", english["link_not_started"])
        assertEquals("InterTune can\\'t open this kind of link.", english["link_kind_not_opened"])
    }

    @Test
    fun `no other language has them yet, where translators would find them`() {
        val others = File("src/main/res").listFiles { f -> f.isDirectory && f.name.startsWith("values-") && f.name != "values-fr" }!!
        for (dir in others) {
            val file = File(dir, "strings-ot.xml").takeIf { it.exists() } ?: continue
            val text = file.readText()
            for (name in names) assertFalse("${dir.name} has $name", "name=\"$name\"" in text)
        }
    }
}
