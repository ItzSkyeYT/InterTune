/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

/**
 * One emoji, whole, as the room's reactions take it (RoomReactions): picked on the phone's own keyboard, or said by another
 * phone. Never anything else, since it goes over everyone's screen: a word from another phone can't put its own text there.
 *
 * In plain Kotlin, by Unicode's own grammar for an emoji: Android knows which characters are emojis only from Android 9.
 */
object OneEmoji {
    /** [text] when it is one emoji and nothing more; null otherwise. */
    fun of(text: String): String? = text.takeIf { it.isNotEmpty() && lengthAt(it, 0) == it.length }

    /** The first emoji in [text], whatever is around it; null for none. */
    fun firstIn(text: String): String? {
        var i = 0
        while (i < text.length) {
            val length = lengthAt(text, i)
            if (length > 0) return text.substring(i, i + length)
            i += Character.charCount(text.codePointAt(i))
        }
        return null
    }

    /** How many chars the emoji that starts at [start] takes; 0 when none does. */
    private fun lengthAt(text: String, start: Int): Int {
        val first = text.codePointAt(start)
        // A key: 1️⃣
        if (first in DIGITS || first == '#'.code || first == '*'.code) {
            var i = start + 1
            if (text.at(i) == PICTURE) i++
            return if (text.at(i) == KEY) i + 1 - start else 0
        }
        // A country's flag, two letters of its own kind: 🇫🇷
        if (first in FLAG_LETTERS) return if (text.at(start + 2) in FLAG_LETTERS) 4 else 0
        // A flag spelled in tags: 🏴󠁧󠁢󠁷󠁬󠁳󠁿
        if (first == BLACK_FLAG && text.at(start + 2) in TAGS) {
            var i = start + 2
            while (i - start < LONGEST && text.at(i) in TAGS) i += 2
            return if (text.at(i) == LAST_TAG) i + 2 - start else 0
        }
        // One picture, or several held together as one: 👩‍🚀
        var i = start
        var pictures = 0
        var plain = true
        while (true) {
            val picture = text.at(i)
            if (!isPicture(picture) || ++pictures > MOST_PICTURES) return 0
            i += Character.charCount(picture)
            val bare = i
            if (text.at(i) == PICTURE) i++
            if (text.at(i) in SKINS) i += 2
            // One of the old signs, drawn as a letter is unless it is asked for as a picture: ✂ and ✂️.
            plain = plain && bare == i && !isPictureByItself(picture)
            if (text.at(i) != JOINS) break
            i++
        }
        return if (plain && pictures == 1) 0 else i - start
    }

    private fun String.at(i: Int): Int = if (i < length) codePointAt(i) else -1

    private fun isPicture(c: Int) = c !in SKINS && (SIGNS.any { c in it } || PICTURES.any { c in it })

    private fun isPictureByItself(c: Int) = c > 0xFFFF || SIGNS_AS_PICTURES.any { c in it }

    private const val PICTURE = 0xFE0F
    private const val JOINS = 0x200D
    private const val KEY = 0x20E3
    private const val BLACK_FLAG = 0x1F3F4
    private const val LAST_TAG = 0xE007F
    private val DIGITS = '0'.code..'9'.code
    private val SKINS = 0x1F3FB..0x1F3FF
    private val FLAG_LETTERS = 0x1F1E6..0x1F1FF
    private val TAGS = 0xE0020..0xE007E

    /** Two people, the heart and the kiss between them, and one to spare: the most any emoji holds together. */
    private const val MOST_PICTURES = 5
    private const val LONGEST = 40

    /** The old signs that have a picture, when one is asked for: arrows, clocks, suits, weather, marks. */
    private val SIGNS = listOf(
        0xA9..0xA9, 0xAE..0xAE, 0x203C..0x203C, 0x2049..0x2049, 0x2122..0x2122, 0x2139..0x2139, 0x2194..0x2199, 0x21A9..0x21AA,
        0x231A..0x231B, 0x2328..0x2328, 0x23CF..0x23CF, 0x23E9..0x23F3, 0x23F8..0x23FA, 0x24C2..0x24C2, 0x25AA..0x25AB,
        0x25B6..0x25B6, 0x25C0..0x25C0, 0x25FB..0x25FE, 0x2600..0x27BF, 0x2934..0x2935, 0x2B05..0x2B07, 0x2B1B..0x2B1C,
        0x2B50..0x2B50, 0x2B55..0x2B55, 0x3030..0x3030, 0x303D..0x303D, 0x3297..0x3297, 0x3299..0x3299,
    )

    /** Those of them that are pictures without being asked: ⌚ ⚡ ⛄ ✨ ❌ ⭐. */
    private val SIGNS_AS_PICTURES = listOf(
        0x231A..0x231B, 0x23E9..0x23EC, 0x23F0..0x23F0, 0x23F3..0x23F3, 0x25FD..0x25FE, 0x2614..0x2615, 0x2648..0x2653,
        0x267F..0x267F, 0x2693..0x2693, 0x26A1..0x26A1, 0x26AA..0x26AB, 0x26BD..0x26BE, 0x26C4..0x26C5, 0x26CE..0x26CE,
        0x26D4..0x26D4, 0x26EA..0x26EA, 0x26F2..0x26F3, 0x26F5..0x26F5, 0x26FA..0x26FA, 0x26FD..0x26FD, 0x2705..0x2705,
        0x270A..0x270B, 0x2728..0x2728, 0x274C..0x274C, 0x274E..0x274E, 0x2753..0x2755, 0x2757..0x2757, 0x2795..0x2797,
        0x27B0..0x27B0, 0x27BF..0x27BF, 0x2B1B..0x2B1C, 0x2B50..0x2B50, 0x2B55..0x2B55,
    )

    /** The pictures proper. The last block whole: Unicode keeps it for the ones still to come. */
    private val PICTURES = listOf(
        0x1F004..0x1F004, 0x1F0CF..0x1F0CF, 0x1F170..0x1F171, 0x1F17E..0x1F17F, 0x1F18E..0x1F18E, 0x1F191..0x1F19A,
        0x1F201..0x1F202, 0x1F21A..0x1F21A, 0x1F22F..0x1F22F, 0x1F232..0x1F23A, 0x1F250..0x1F251, 0x1F300..0x1F321,
        0x1F324..0x1F393, 0x1F396..0x1F397, 0x1F399..0x1F39B, 0x1F39E..0x1F3F0, 0x1F3F3..0x1F3F5, 0x1F3F7..0x1F4FD,
        0x1F4FF..0x1F53D, 0x1F549..0x1F54E, 0x1F550..0x1F567, 0x1F56F..0x1F570, 0x1F573..0x1F57A, 0x1F587..0x1F587,
        0x1F58A..0x1F58D, 0x1F590..0x1F590, 0x1F595..0x1F596, 0x1F5A4..0x1F5A5, 0x1F5A8..0x1F5A8, 0x1F5B1..0x1F5B2,
        0x1F5BC..0x1F5BC, 0x1F5C2..0x1F5C4, 0x1F5D1..0x1F5D3, 0x1F5DC..0x1F5DE, 0x1F5E1..0x1F5E1, 0x1F5E3..0x1F5E3,
        0x1F5E8..0x1F5E8, 0x1F5EF..0x1F5EF, 0x1F5F3..0x1F5F3, 0x1F5FA..0x1F64F, 0x1F680..0x1F6C5, 0x1F6CB..0x1F6D2,
        0x1F6D5..0x1F6D8, 0x1F6DC..0x1F6E5, 0x1F6E9..0x1F6E9, 0x1F6EB..0x1F6EC, 0x1F6F0..0x1F6F0, 0x1F6F3..0x1F6FC,
        0x1F7E0..0x1F7EB, 0x1F7F0..0x1F7F0, 0x1F90C..0x1F93A, 0x1F93C..0x1F945, 0x1F947..0x1F9FF, 0x1FA70..0x1FAFF,
    )
}
