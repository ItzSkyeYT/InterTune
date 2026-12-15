/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

/** What counts as one emoji in a room (OneEmoji): any the phone's keyboard has, and never a word. */
class OneEmojiTest {

    private val whole = listOf(
        "❤️", "🔥", "😂", "😮", "👏", "🤮", "💀", "🫠", "⚡", "✨", "☺️", "✂️", "©️",
        "👍🏽", "✌🏿", "👩‍🚀", "👨‍👩‍👧‍👦", "👩🏻‍❤️‍💋‍👩🏿", "❤️‍🔥", "🏳️‍🌈", "🏴‍☠️", "🧑🏾‍🦽‍➡️", "🇫🇷", "🇯🇵", "🏴󠁧󠁢󠁷󠁬󠁳󠁿", "1️⃣", "#️⃣",
    )

    @Test
    fun `any emoji of a keyboard is one, whole`() {
        for (emoji in whole) {
            assertEquals(emoji, OneEmoji.of(emoji))
            assertEquals("among letters", emoji, OneEmoji.firstIn("ab 3$emoji!"))
        }
        // The first of several, whole as well: the next one's parts never join it.
        for (a in whole) for (b in whole) assertEquals(a, OneEmoji.firstIn(a + b))
    }

    @Test
    fun `a word, a sign or two emojis are never one`() {
        val never = listOf(
            "", " ", "a", "Bo", "7", "#", "12", "é", "ß", "中", "♪♪", "✂", "©", "→", "🔥🔥", "🔥a", "a🔥", " 🔥", "🏽", "🇫", "🇫a",
            "️", "‍", "🔥‍", "👩‍abc", "1️", "\uD83D", "🏴󠁧",
        )
        for (text in never) assertNull("«$text»", OneEmoji.of(text))
        for (text in listOf("", "hello", "123 #", "é ß", "🏽", "🇫", "\uD83D")) assertNull("«$text»", OneEmoji.firstIn(text))
    }

    @Test
    fun `nobody chains emojis into one long one`() {
        assertNull(OneEmoji.of(List(6) { "😀" }.joinToString("‍")))
        assertNull(OneEmoji.of(List(200) { "😀" }.joinToString("‍")))
    }

    @Test
    fun `the list is Unicode's own`() {
        // Java 21 knows which characters are emojis; the Android these tests compile against may not, so it is asked by name.
        val isEmoji = runCatching { Character::class.java.getMethod("isEmoji", Int::class.javaPrimitiveType) }.getOrNull()
        val byItself = runCatching { Character::class.java.getMethod("isEmojiPresentation", Int::class.javaPrimitiveType) }.getOrNull()
        assumeTrue("needs Java 21", isEmoji != null && byItself != null)
        val skins = 0x1F3FB..0x1F3FF
        val flagLetters = 0x1F1E6..0x1F1FF
        for (c in 0xA0..0x1FFFF) {
            if (c in 0xD800..0xDFFF || c in skins || c in flagLetters) continue
            val text = String(Character.toChars(c))
            val known = isEmoji!!.invoke(null, c) as Boolean
            if (known) assertEquals("U+%X".format(c), "$text️", OneEmoji.of("$text️"))
            if (byItself!!.invoke(null, c) as Boolean) assertEquals("U+%X".format(c), text, OneEmoji.of(text))
            // And nothing else goes by itself, but for what Unicode has added, or keeps room for, since that Java.
            else if (!known && c !in 0x1FA70..0x1FAFF && c != 0x1F6D8) assertNull("U+%X".format(c), OneEmoji.of(text))
        }
    }
}
