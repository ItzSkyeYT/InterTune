/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A room's invite pasted in the search, copied, or shared with words before it joins the room (RoomCode.inviteIn,
 * Unreleased.YOUTUBE_LINKS): before, the search told it "InterTune can't open this kind of link", which was false. The
 * navigator hands it to MainActivity's own link handling, which asks first, as for a tapped invite.
 */
class RoomInviteInTextTest {
    private val code = RoomCode.parse("K7QXM2PA9DTZ")!!

    @Test
    fun `every invite the app sends is found, alone or with the words Share puts before it`() {
        for (link in listOf(code.webLink, code.appLink, "https://intertune.app/together/K7QXM2PA9DTZ")) {
            assertEquals(link, RoomCode.inviteIn(link))
            assertEquals(link, RoomCode.inviteIn("  $link\n"))
        }
        // together_invite_line, as Share sends it.
        assertEquals(code.webLink, RoomCode.inviteIn("Join my room on InterTune:\n${code.webLink}"))
        assertEquals(code.webLink, RoomCode.inviteIn("Rejoins mon salon sur InterTune :\n${code.webLink}"))
        // The end of a sentence after it.
        assertEquals("https://intertune.app/together/K7QXM2PA9DTZ", RoomCode.inviteIn("Come in: https://intertune.app/together/K7QXM2PA9DTZ."))
        // The code typed with its dashes and spaces, the whole text the invite.
        assertEquals("https://intertune.app/together/#K7QX-M2PA 9DTZ", RoomCode.inviteIn("https://intertune.app/together/#K7QX-M2PA 9DTZ"))
    }

    @Test
    fun `no invite, or one whose code doesn't read, is none`() {
        for (text in listOf(
            "https://intertune.app/together/#NOPE", "https://intertune.app/together/", "https://intertune.app/",
            "https://intertune.app/s/v/3dT8Wm5oI_o", "https://youtu.be/3dT8Wm5oI_o", "K7QXM2PA9DTZ", "lofi hip hop", "",
        )) {
            assertNull(text, RoomCode.inviteIn(text))
        }
    }

    @Test
    fun `what it finds MainActivity opens as an invite, so it never comes back to the navigator`() {
        // MainActivity takes a link as an invite when it starts like one and its code reads: anything else it hands to
        // youtubeNavigator, which would hand it on again for ever.
        for (text in listOf(code.webLink, code.appLink, "Join my room on InterTune:\n${code.webLink}", "Come in: ${code.webLink}.")) {
            val found = RoomCode.inviteIn(text)!!
            assertTrue(found, RoomCode.isInviteLink(found) && RoomCode.parse(found) == code)
        }
        val main = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
        assertTrue("val invite = if (togetherAvailable && RoomCode.isInviteLink(link)) RoomCode.parse(link) else null" in main)
        val navigator = File("src/main/java/com/dd3boh/outertune/MainActivityUtils.kt").readText()
        assertTrue("val invite = if (togetherAvailable) RoomCode.inviteIn(uri.toString()) else null" in navigator)
        assertTrue("Intent(Intent.ACTION_VIEW, Uri.parse(invite), context, MainActivity::class.java)" in navigator)
    }
}
