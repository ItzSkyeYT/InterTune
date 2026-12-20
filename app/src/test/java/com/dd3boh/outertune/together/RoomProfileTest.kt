/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A room profile's name and colour (Unreleased.ROOM_PROFILE, his pick of 20 Dec 2026): the name is cleaned both ways, as it
 * goes and as it comes, since everyone with a room's code can write in it; the colour is one of eight, and a phone that says
 * none, or one that is not one of them, gets one from its name.
 */
class RoomProfileTest {

    @Test
    fun `an ordinary name is kept as it is, in any script`() {
        for (name in listOf("Ana", "Leo B", "Zoë", "Анна", "李雷", "سارا", "प्रिया", "Nguyễn Thị Hà", "ส้ม", "Skye 🎧", "O'Neil-Smith")) {
            assertEquals(name, RoomName.clean(name))
        }
    }

    @Test
    fun `spaces are one space, never at the ends, and a line break is a space`() {
        assertEquals("Ana B", RoomName.clean("  Ana   B  "))
        assertEquals("Ana B C", RoomName.clean("Ana\nB\tC"))
        assertEquals("Ana B", RoomName.clean("Ana\r\nB"))
        assertEquals("Ana B", RoomName.clean("Ana B"))
        assertEquals("Ana B", RoomName.clean("　Ana B "))
        assertEquals("", RoomName.clean("   \n\t  "))
        assertEquals("", RoomName.clean(null))
    }

    @Test
    fun `control characters are taken out`() {
        assertEquals("Ana", RoomName.clean("\u0000\u0007Ana\u001B"))
        assertEquals("Ana", RoomName.clean("A\u0000n\u007Fa\u009B"))
        assertEquals("Ana", RoomName.clean("\u0085Ana"))
    }

    @Test
    fun `direction overrides and other invisible marks are taken out`() {
        // RLO would show "Ana" as "anA" and turn round whatever follows it in a line ("Ana joined the room").
        assertEquals("anA", RoomName.clean("‮anA"))
        assertEquals("Anax", RoomName.clean("Ana⁦x⁩"))
        for (c in listOf('؜', '‎', '‏', '‪', '‫', '‬', '‭', '‮', '⁦', '⁧', '⁨', '⁩')) {
            assertEquals("U+%04X".format(c.code), "AnaLeo", RoomName.clean("Ana${c}Leo"))
        }
        // Zero-width spaces, word joiners, the byte order mark, a soft hyphen, annotation marks.
        for (c in listOf('​', '⁠', '⁡', '⁤', '﻿', '­', '￹', '￻', '᠎', '⁪')) {
            assertEquals("U+%04X".format(c.code), "AnaLeo", RoomName.clean("Ana${c}Leo"))
        }
        // Private use and non-characters draw nothing anyone can read.
        assertEquals("AnaLeo", RoomName.clean("Ana￾￿﷐Leo"))
        // Nor do the blank letters a name made to look empty is typed with.
        assertEquals("AnaLeo", RoomName.clean("Anaㅤﾠᅟᅠ⠀Leo"))
        assertEquals("", RoomName.clean("ㅤㅤ"))
    }

    @Test
    fun `what emojis and scripts need to join is kept`() {
        val family = "👨‍👩‍👧"
        assertEquals(family, RoomName.clean(family))
        // England's flag: a black flag and tag characters.
        val england = "🏴󠁧󠁢󠁥󠁮󠁧󠁿"
        assertEquals(england, RoomName.clean(england))
        // Persian needs its zero-width non-joiner, a keycap its marks.
        assertEquals("می‌خواهم", RoomName.clean("می‌خواهم"))
        assertEquals("1️⃣", RoomName.clean("1️⃣"))
    }

    @Test
    fun `a pile of accents on one letter is cut to a few`() {
        val zalgo = "Ana" + "́".repeat(60)
        assertEquals("Ana" + "́".repeat(4), RoomName.clean(zalgo))
        // An accent with no letter before it is left out.
        assertEquals("Ana", RoomName.clean("́́Ana"))
    }

    @Test
    fun `a name is 40 at most, and never half an emoji`() {
        assertEquals("x".repeat(40), RoomName.clean("x".repeat(500)))
        val faces = RoomName.clean("😀".repeat(30))
        assertEquals("😀".repeat(20), faces)
        assertEquals("x".repeat(39), RoomName.clean("x".repeat(39) + "😀"))
        // A half of an emoji on its own is never shown.
        assertEquals("ab", RoomName.clean("a\uD800b"))
        assertEquals("ab", RoomName.clean("a\uDC00b"))
        assertEquals("a", RoomName.clean("a\uD83D"))
    }

    @Test
    fun `a name is cleaned as a word comes in`() {
        val here = TogetherMessage.decode("""{"t":"here","name":"‮ana\n\u0007","owner":false}""") as TogetherMessage.Here
        assertEquals("ana", here.name)
        val suggest = TogetherMessage.decode("""{"t":"suggest","song":"dQw4w9WgXcQ","title":"T","artist":"A","thumb":"","by":"‏Leo⁦"}""")
            as TogetherMessage.Suggest
        assertEquals("Leo", suggest.by)
        val propose = TogetherMessage.decode("""{"t":"propose","pos":0,"by":"Zoe\u0000","songs":[]}""") as TogetherMessage.Propose
        assertEquals("Zoe", propose.by)
        val long = TogetherMessage.decode("""{"t":"here","name":"${"y".repeat(400)}","owner":false}""") as TogetherMessage.Here
        assertEquals(40, long.name.length)
    }

    @Test
    fun `and as it goes out`() {
        val word = Json.parseToJsonElement(TogetherMessage.encode(TogetherMessage.Here("Ana‮\n", owner = false))).jsonObject
        assertEquals("\"Ana\"", word["name"].toString())
        val suggest = TogetherMessage.encode(TogetherMessage.Suggest("dQw4w9WgXcQ", "T", "A", "", by = "⁧Leo"))
        assertTrue(suggest, "\"by\":\"Leo\"" in suggest)
    }

    @Test
    fun `the colours are eight, each a fill and its ink`() {
        assertEquals(8, RoomColours.COUNT)
        assertEquals(RoomColours.COUNT, RoomColours.FILLS.size)
        assertEquals(RoomColours.COUNT, RoomColours.INKS.size)
        // The store picture's eight, in the order the dots show them.
        assertEquals(0xFFA83343L, RoomColours.FILLS[0])
        assertEquals(0xFF5B616DL, RoomColours.FILLS[7])
        assertEquals(RoomColours.COUNT, RoomColours.FILLS.toSet().size)
    }

    @Test
    fun `a colour said is one of the eight or none`() {
        for (c in 0 until RoomColours.COUNT) assertEquals(c, RoomColours.valid(c))
        for (c in listOf(-1, 8, 9, 255, Int.MAX_VALUE, Int.MIN_VALUE)) assertNull("$c", RoomColours.valid(c))
        assertNull(RoomColours.valid(null))
    }

    @Test
    fun `someone who says no colour gets one from their name, the same every time`() {
        for (name in listOf("Ana", "Leo", "Zoe", "", "Galaxy S25 Ultra", "李雷", "😀")) {
            val colour = RoomColours.fromName(name)
            assertTrue(name, colour in 0 until RoomColours.COUNT)
            assertEquals(name, colour, RoomColours.fromName(name))
            assertEquals(name, colour, RoomColours.of(null, name))
            assertEquals(name, colour, RoomColours.of(42, name))
        }
        // Not everyone the same.
        assertTrue(listOf("Ana", "Leo", "Zoe", "Mel", "Niko", "Ti-Die", "dvd", "Skye").map(RoomColours::fromName).toSet().size > 2)
        // A colour said wins.
        assertEquals(3, RoomColours.of(3, "Ana"))
    }

    @Test
    fun `the colour goes in the word that says you're there, and only when there is one`() {
        val with = TogetherMessage.encode(TogetherMessage.Here("Ana", owner = false, colour = 5))
        assertTrue(with, "\"colour\":5" in with)
        val without = TogetherMessage.encode(TogetherMessage.Here("Ana", owner = false))
        assertFalse(without, "\"colour\"" in without)
        assertEquals(5, (TogetherMessage.decode(with) as TogetherMessage.Here).colour)
        assertNull((TogetherMessage.decode(without) as TogetherMessage.Here).colour)
    }

    @Test
    fun `a colour that is not one of the eight is read as none, and the word is still read`() {
        for (c in listOf("-1", "8", "99", "2.5", "\"3\"", "true", "null", "[1]", "{}", "99999999999")) {
            val here = TogetherMessage.decode("""{"t":"here","name":"Ana","owner":false,"colour":$c}""") as TogetherMessage.Here?
            assertEquals(c, "Ana", here?.name)
            assertNull(c, here?.colour)
        }
    }

    @Test
    fun `an older InterTune reads the word as before`() {
        // What a build before profiles reads of a Here is unchanged: the colour is one more field, which it never looks at.
        val word = Json.parseToJsonElement(
            TogetherMessage.encode(TogetherMessage.Here("Ana", owner = true, lead = "ab12", leadSince = 5, arranges = true, colour = 2))
        ).jsonObject
        assertEquals(setOf("t", "name", "owner", "lead", "since", "arranges", "colour"), word.keys)
        assertEquals(TogetherMessage.Here("Ana", owner = true, lead = "ab12", leadSince = 5, arranges = true, colour = 2), TogetherMessage.decode(word.toString()))
    }

    @Test
    fun `whose colour is whose, said or from the name, and forgotten when they go`() {
        val faces = RoomFaces<String>()
        faces.said("ana", colour = 4)
        faces.said("leo", colour = null)
        assertEquals(4, faces.colourOf("ana", "Ana"))
        assertEquals(RoomColours.fromName("Leo"), faces.colourOf("leo", "Leo"))
        // Said again without one: back to the name's.
        faces.said("ana", colour = null)
        assertEquals(RoomColours.fromName("Ana"), faces.colourOf("ana", "Ana"))
        faces.said("ana", colour = 6)
        faces.keep(setOf("leo"))
        assertEquals(RoomColours.fromName("Ana"), faces.colourOf("ana", "Ana"))
    }
}
