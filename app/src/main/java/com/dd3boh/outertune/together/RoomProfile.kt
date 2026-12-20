/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

/**
 * The eight colours a room profile can have (Unreleased.ROOM_PROFILE, his pick of 20 Dec 2026): the 0.13 store picture's
 * room, which he saw, each a dark fill with a light ink for the letters on it, so that it reads in both themes. One fills
 * the person's circle and the pill under their emojis. The first time, one is picked at random and kept (RoomProfileStore);
 * someone on an InterTune before profiles says none, and gets one from their name, so that nobody is grey.
 */
object RoomColours {
    const val COUNT = 8

    /** As ARGB, in the order the box shows them: red, brown, green, teal, steel, blue, purple, slate. */
    val FILLS: List<Long> = listOf(0xFFA83343, 0xFF805A31, 0xFF4F6B3A, 0xFF1F6F69, 0xFF3F617F, 0xFF2F55B0, 0xFF64479C, 0xFF5B616D)
    val INKS: List<Long> = listOf(0xFFFFDADC, 0xFFFFE3C4, 0xFFE3F2D2, 0xFFC9F3EE, 0xFFD3E8FB, 0xFFDCE5FF, 0xFFEBDDFF, 0xFFE8ECF4)

    /** [said] when it is one of the eight, else null: a word can say anything. */
    fun valid(said: Int?): Int? = said?.takeIf { it in 0 until COUNT }

    /** The colour of someone who says none: one from their name, the same in every room and on every phone. */
    fun fromName(name: String): Int {
        var hash = 0
        for (c in name.trim().lowercase()) hash = 31 * hash + c.code
        return Math.floorMod(hash, COUNT)
    }

    /** The colour someone shows: the one they said, or the one from their name. */
    fun of(said: Int?, name: String): Int = valid(said) ?: fromName(name)
}

/**
 * A name as a room shows it, cleaned as it goes out and again as it comes in: everyone with a room's code can write in it, and
 * a name goes on everyone's screen, in a line with other words ("Ana joined the room"). Kept: letters, digits, marks and
 * symbols of any script, emojis whole (the joiners and tags they are made with too). Taken out: control characters, the marks
 * that turn the direction of a line round (a name could turn "joined the room" round with it), and the other invisible ones
 * (zero-width spaces, the byte order mark), private-use characters and halves of emojis. Spaces of any kind and line breaks
 * are one plain space, none at the ends. At most [MARKS_MOST] accents running on one letter, and [MOST] UTF-16 units in all,
 * as the box takes them, never cutting an emoji in half.
 */
object RoomName {
    const val MOST = 40
    private const val MARKS_MOST = 4

    fun clean(raw: String?): String {
        if (raw == null) return ""
        val out = StringBuilder()
        var space = false
        var marks = 0
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            i += Character.charCount(cp)
            val type = Character.getType(cp)
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                space = out.isNotEmpty()
                marks = 0
                continue
            }
            if (!shown(cp, type)) continue
            val mark = type == Character.NON_SPACING_MARK.toInt() || type == Character.ENCLOSING_MARK.toInt()
            if (mark) {
                // An accent with no letter before it, or one too many on the same letter.
                if (out.isEmpty() || space || ++marks > MARKS_MOST) continue
            } else {
                marks = 0
            }
            val room = MOST - out.length - (if (space) 1 else 0)
            if (Character.charCount(cp) > room) break
            if (space) out.append(' ')
            space = false
            out.appendCodePoint(cp)
        }
        return out.toString()
    }

    /** Whether [cp], of Unicode [type], is drawn as something one can read: see [clean]. */
    private fun shown(cp: Int, type: Int): Boolean = when (type) {
        Character.CONTROL.toInt(), Character.SURROGATE.toInt(), Character.PRIVATE_USE.toInt() -> false
        // Invisible: the direction marks and overrides among them. Emojis need the joiners and the tag characters.
        Character.FORMAT.toInt() -> cp == ZWNJ || cp == ZWJ || cp in TAGS
        else -> !nonCharacter(cp) && cp !in BLANK
    }

    private fun nonCharacter(cp: Int) = cp in 0xFDD0..0xFDEF || (cp and 0xFFFE) == 0xFFFE

    private const val ZWNJ = 0x200C
    private const val ZWJ = 0x200D
    private val TAGS = 0xE0020..0xE007F

    /** Letters that draw nothing: Hangul's fillers and the blank Braille cell, which a name made to look empty is typed with. */
    private val BLANK = setOf(0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800)
}

/**
 * What each person in the room shows of themselves beyond their name (Unreleased.ROOM_PROFILE): the colour they said in their
 * Here, by their key in the room. Only for those still in it ([keep]).
 */
internal class RoomFaces {
    private val colours = HashMap<String, Int>()

    /** [key]'s word that says they are there named [colour], or none. */
    fun said(key: String, colour: Int?) {
        val valid = RoomColours.valid(colour)
        if (valid != null) colours[key] = valid else colours.remove(key)
    }

    /** The colour [key], named [name], shows. */
    fun colourOf(key: String, name: String): Int = colours[key] ?: RoomColours.fromName(name)

    /** Only those in [keys] are kept: the others have gone. */
    fun keep(keys: Set<String>) {
        colours.keys.retainAll(keys)
    }
}
