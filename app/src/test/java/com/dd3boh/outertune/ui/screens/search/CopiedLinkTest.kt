/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.search

import com.dd3boh.outertune.ui.screens.search.CopiedLink.Facts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        for (clip in listOf(
            "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC", "https://www.youtube.com/@LofiGirl",
            "lofi hip hop", "", null,
        )) {
            assertFalse("$clip", CopiedLink.offer(android11(clip), now, null))
        }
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
        val readFun = source.substringAfter("fun read(clipboard: ClipboardManager, context: Context): String? =")
        assertTrue(".primaryClip?" in readFun.substringBefore("\n}"))
        // Its callers: the look before Android 12, and the offer's open and fill, which are taps.
        val calls = Regex("""\bread\(clipboard, context\)""").findAll(source).count()
        assertEquals(3, calls)
        assertTrue("text = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) read(clipboard, context) else null," in source)
        val offer = source.substringAfter("class CopiedLinkOffer").substringBefore("fun rememberCopiedLink(")
        assertEquals(2, Regex("""\bread\(clipboard, context\)""").findAll(offer).count())
        assertTrue("fun open(): String? {" in offer && "fun fill(): String? = text ?: CopiedLink.read(clipboard, context)" in offer)
        // The look itself asks only for the description from Android 12.
        assertTrue("val description = clipboard.primaryClipDescription ?: return null" in source)
    }

    @Test
    fun `the clipboard is looked at only while the search is open, and only with the flag`() {
        val search = File("src/main/java/com/dd3boh/outertune/ui/screens/search/SearchScreen.kt").readText()
        assertTrue("val copiedLink = if (Unreleased.YOUTUBE_LINKS) rememberCopiedLink() else null" in search)
        assertEquals(1, Regex("""\brememberCopiedLink\(\)""").findAll(search).count())
        // Inside the search bar's content, which is composed only while the search is open.
        val content = search.substringAfter("focusRequester = searchBarFocusRequester,\n        ) {")
        assertTrue("rememberCopiedLink()" in content)
        // Nowhere else in the app.
        val readers = File("src/main/java/com/dd3boh/outertune").walkTopDown()
            .filter { it.extension == "kt" && it.name != "CopiedLink.kt" && "rememberCopiedLink(" in it.readText() }
            .map { it.name }.toList()
        assertEquals(listOf("SearchScreen.kt"), readers)
    }
}
