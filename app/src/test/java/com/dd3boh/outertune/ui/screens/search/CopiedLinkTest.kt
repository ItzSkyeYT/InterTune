/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.search

import com.dd3boh.outertune.ui.screens.search.CopiedLink.Facts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "Link you copied" at the top of an empty search (CopiedLink, Unreleased.YOUTUBE_LINKS), Chrome's rule: a link copied in
 * the last 3 minutes, until it's opened. From Android 12, where reading what was copied puts "InterTune pasted from your
 * clipboard" on screen, only what kind of thing it is decides (the classifier's link score, over 0.99 as Chrome reads
 * it), and the content is read on the tap; Android 8 to 11 read the text and offer a link that opens something; Android 7,
 * which doesn't say when something was copied, never offers one.
 */
class CopiedLinkTest {
    private val now = 1_765_100_000_000L
    private val lecture = "https://youtu.be/3dT8Wm5oI_o?si=AbCdEfGhIjKlMnOp"

    private fun android12(copiedAgoMs: Long = 20_000, score: Float? = 1f, text: Boolean = true, sensitive: Boolean = false, linkType: Boolean = false) =
        Facts(sdk = 31, copiedAt = now - copiedAgoMs, isText = text, isLinkType = linkType, sensitive = sensitive, linkScore = score)

    private fun android11(clip: String?, copiedAgoMs: Long = 20_000, sensitive: Boolean = false) =
        Facts(sdk = 30, copiedAt = now - copiedAgoMs, isText = true, sensitive = sensitive, text = clip)

    @Test
    fun `from Android 12 a link the classifier is sure of is offered, without its words being read`() {
        assertTrue(CopiedLink.offer(android12(), now, usedAt = null))
        assertTrue(CopiedLink.offer(android12(score = 0.995f), now, usedAt = null))
        for (sdk in listOf(31, 32, 33, 34, 35, 36, 37)) assertTrue("$sdk", CopiedLink.offer(android12().copy(sdk = sdk), now, null))
        // Marked a link by the app it came from.
        assertTrue(CopiedLink.offer(android12(score = null, text = false, linkType = true), now, null))
    }

    @Test
    fun `from Android 12 anything less sure, not yet classified, or not text, is not`() {
        assertFalse(CopiedLink.offer(android12(score = 0.99f), now, null))
        assertFalse(CopiedLink.offer(android12(score = 0.5f), now, null))
        assertFalse(CopiedLink.offer(android12(score = 0f), now, null))
        assertFalse("classification not complete", CopiedLink.offer(android12(score = null), now, null))
        assertFalse("an image, say", CopiedLink.offer(android12(text = false), now, null))
        // A text read before Android 12 is not what decides there: the score is.
        assertFalse(CopiedLink.offer(android12(score = null).copy(text = lecture), now, null))
    }

    @Test
    fun `Android 8 to 11 offer a link that opens something, and nothing else`() {
        for (sdk in 26..30) assertTrue("$sdk", CopiedLink.offer(android11(lecture).copy(sdk = sdk), now, null))
        assertTrue(CopiedLink.offer(android11("The lecture: https://www.youtube.com/watch?v=3dT8Wm5oI_o&t=754"), now, null))
        assertTrue(CopiedLink.offer(android11("https://music.youtube.com/playlist?list=PLUl4u3cNGP63"), now, null))
        // Written with no https:// in front, as chats show them, and a room's invite.
        assertTrue(CopiedLink.offer(android11("youtu.be/3dT8Wm5oI_o"), now, null))
        assertTrue(CopiedLink.offer(android11(invite), now, null))
        for (clip in listOf(
            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", "https://www.youtube.com/@LofiGirl",
            "lofi hip hop", "", null,
        )) {
            assertFalse("$clip", CopiedLink.offer(android11(clip), now, null))
        }
    }

    // ---- what a tap opens

    private val invite = "https://intertune.app/together/#K7QXM2PA9DTZ"

    @Test
    fun `a tap opens a link the app opens, a room's invite, and a bare YouTube address with https in front`() {
        assertEquals(lecture, CopiedLink.opens(lecture))
        assertEquals(lecture, CopiedLink.opens("  $lecture\n"))
        // Words around it are the pasted link's to read, as YouTubeLink.parse reads them.
        assertEquals("The lecture: $lecture", CopiedLink.opens("The lecture: $lecture"))
        assertEquals(invite, CopiedLink.opens(invite))
        assertEquals("Join my room on InterTune:\n$invite", CopiedLink.opens("Join my room on InterTune:\n$invite"))
        for (bare in listOf(
            "youtu.be/3dT8Wm5oI_o", "YouTu.be/3dT8Wm5oI_o?si=AbCdEfGhIjKlMnOp", "youtube.com/watch?v=3dT8Wm5oI_o",
            "www.youtube.com/watch?v=3dT8Wm5oI_o&t=754", "m.youtube.com/watch?v=3dT8Wm5oI_o", "music.youtube.com/playlist?list=PLUl4u3cNGP63",
        )) {
            assertEquals(bare, "https://$bare", CopiedLink.opens(bare))
        }
    }

    @Test
    fun `a song of another music service opens, as a YouTube song's link does`() {
        // Unreleased.SHARE_ANY_LINK: found on YouTube Music once opened (openOtherSong).
        val song = "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"
        assertEquals(song, CopiedLink.opens(song))
        assertTrue(CopiedLink.offer(android11(song), now, null))
    }

    @Test
    fun `a tap opens nothing for anything else, which is said and never searched as words`() {
        for (clip in listOf(
            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", "https://www.youtube.com/@LofiGirl", "www.youtube.com/@LofiGirl",
            "https://news.example.com/story", "example.com/page", "youtube.com", "lofi hip hop", "", "   ",
            // An invite whose code doesn't read.
            "https://intertune.app/together/#NOPE", "https://intertune.app/",
        )) {
            assertNull(clip, CopiedLink.opens(clip))
        }
        // Where there are no rooms, an invite opens nothing.
        assertNull(CopiedLink.opens(invite, rooms = false))
    }

    @Test
    fun `Android 7 never offers one, nor a clip with no time`() {
        assertFalse(CopiedLink.offer(android11(lecture).copy(sdk = 24), now, null))
        assertFalse(CopiedLink.offer(android11(lecture).copy(sdk = 25), now, null))
        assertFalse(CopiedLink.offer(android12().copy(copiedAt = 0), now, null))
        assertFalse(CopiedLink.offer(android11(lecture).copy(copiedAt = 0), now, null))
    }

    @Test
    fun `three minutes after the copy, and not a clip from the future`() {
        assertTrue(CopiedLink.offer(android12(copiedAgoMs = 0), now, null))
        assertTrue(CopiedLink.offer(android12(copiedAgoMs = 3 * 60_000), now, null))
        assertFalse(CopiedLink.offer(android12(copiedAgoMs = 3 * 60_000 + 1), now, null))
        assertFalse(CopiedLink.offer(android11(lecture, copiedAgoMs = 10 * 60_000), now, null))
        assertFalse("the clock went back", CopiedLink.offer(android12(copiedAgoMs = -5_000), now, null))
        assertEquals(180_000L, CopiedLink.FRESH_MS)
    }

    @Test
    fun `what an app marked sensitive is never offered`() {
        assertFalse(CopiedLink.offer(android12(sensitive = true), now, null))
        assertFalse(CopiedLink.offer(android11(lecture, sensitive = true), now, null))
    }

    @Test
    fun `a clip opened once is not offered again, and the next copy is`() {
        val clip = android12()
        assertFalse(CopiedLink.offer(clip, now, usedAt = clip.copiedAt))
        assertTrue(CopiedLink.offer(clip.copy(copiedAt = clip.copiedAt + 1_000), now, usedAt = clip.copiedAt))
    }

    // ---- the source, where the clipboard is read

    private val source = File("src/main/java/com/dd3boh/outertune/ui/screens/search/CopiedLink.kt").readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `what was copied is read in one place, called on a tap and before Android 12 only`() {
        // getPrimaryClip, the read that Android 12 and later say on screen: once, in read().
        val reads = Regex("""\.primaryClip\b(?!Description)""").findAll(source).toList()
        assertEquals(1, reads.size)
        val readFun = source.substringAfter("fun read(clipboard: ClipboardManager): String? {").substringBefore("\n    }")
        assertTrue(".primaryClip?" in readFun)
        // Its callers: the look before Android 12, and the offer's read, on a tap.
        assertEquals(2, Regex("""\bread\(clipboard\)""").findAll(source).count())
        assertTrue("fun read(): String? = text ?: CopiedLink.read(clipboard)" in source)
        // The look itself asks only for the description from Android 12.
        assertTrue("val description = clipboard.primaryClipDescription ?: return null" in source)
    }

    @Test
    fun `a clip is read as text or a link only, never the file it points at`() {
        // coerceToText opens what a content:// clip points at, a file: never called.
        assertFalse("coerceToText" in source)
        val readFun = source.substringAfter("fun read(clipboard: ClipboardManager): String? {").substringBefore("\n    }")
        assertTrue("val text = item.text?.toString() ?: item.uri?.takeIf { it.scheme?.lowercase() in LINK_SCHEMES }?.toString()" in readFun)
        assertTrue("private val LINK_SCHEMES = setOf(\"http\", \"https\", YouTubeLink.OWN_SCHEME)" in source)
        // Before Android 12, only a clip that says it's a text or a link is read as the search opens.
        assertTrue("text = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && (isText || isLinkType)) read(clipboard) else null," in source)
    }

    @Test
    fun `the clipboard is read off the main thread, and a tap takes the offer either way in`() {
        assertTrue("withContext(Dispatchers.IO) { runCatching { CopiedLink.look(clipboard) }.getOrNull() }" in source)
        val search = File("src/main/java/com/dd3boh/outertune/ui/screens/search/SearchScreen.kt").readText()
        // The row's tap and the arrow's.
        assertEquals(2, Regex("""withContext\(Dispatchers\.IO\) \{ offer\.read\(\) \}""").findAll(search).count())
        // Taken by the arrow too, so a link put in the field isn't offered again.
        val slot = source.substringAfter("fun CopiedLinkSlot(").substringBefore("fun CopiedLinkRow(")
        assertTrue("onOpen = { offer?.let { it.take(); onOpen(it) } }," in slot)
        assertTrue("onFill = { offer?.let { it.take(); onFill(it) } }," in slot)
        val take = source.substringAfter("fun take() {").substringBefore("}")
        assertTrue("CopiedLink.usedAt = copiedAt" in take && "gone = true" in take)
    }

    @Test
    fun `a tap opens only what opens something, and says the line for the rest with the search kept open`() {
        val search = File("src/main/java/com/dd3boh/outertune/ui/screens/search/SearchScreen.kt").readText()
        val open = search.substringAfter("onOpen = { offer ->").substringBefore("onFill = { offer ->")
        assertTrue("val link = copied?.let { CopiedLink.opens(it, rooms = togetherAvailable) }" in open)
        // Once, on a link that opens: never the words copied, which the search would keep in its history.
        assertEquals(1, Regex("""searchOnline\(""").findAll(open).count())
        assertTrue(Regex("""if \(link != null\) \{\s*searchOnline\(link\)\s*} else \{""").containsMatchIn(open))
        val otherwise = open.substringAfter("} else {")
        assertTrue("focusManager.clearFocus()" in otherwise)
        assertTrue("R.string.link_kind_not_opened" in otherwise)
        assertFalse("the search stays open", "onSearchActiveChange" in otherwise)
    }

    @Test
    fun `the arrow has a name for TalkBack, here and on the history's rows`() {
        val row = source.substringAfter("fun CopiedLinkRow(")
        assertTrue("contentDescription = stringResource(R.string.edit)" in row.substringAfter("onClick = onFill,"))
        val history = File("src/main/java/com/dd3boh/outertune/ui/screens/search/OnlineSearchScreen.kt").readText()
            .substringAfter("fun SuggestionItem(")
        assertTrue("contentDescription = stringResource(R.string.edit)" in history.substringAfter("onClick = onFillTextField,"))
    }

    @Test
    fun `the clipboard is looked at only while the search is open, and only with the flag`() {
        val search = File("src/main/java/com/dd3boh/outertune/ui/screens/search/SearchScreen.kt").readText()
        assertEquals(1, Regex("""\brememberCopiedLink\(\)""").findAll(search).count())
        // Inside the search bar's content, which is composed only while the search is open, in the flag's check with
        // nothing but the row's slot between them.
        val content = search.substringAfter("focusRequester = searchBarFocusRequester,\n        ) {")
        val flag = content.indexOf("if (Unreleased.YOUTUBE_LINKS) {")
        val look = content.indexOf("offer = rememberCopiedLink(),")
        assertTrue(flag in 0 until look && look < content.indexOf("Crossfade("))
        assertEquals(listOf("CopiedLinkSlot("), content.substring(flag, look).lines().drop(1).map { it.trim() }.filter { it.isNotEmpty() })
        // Nowhere else in the app.
        val readers = File("src/main/java/com/dd3boh/outertune").walkTopDown()
            .filter { it.extension == "kt" && it.name != "CopiedLink.kt" && "rememberCopiedLink(" in it.readText() }
            .map { it.name }.toList()
        assertEquals(listOf("SearchScreen.kt"), readers)
    }
}
