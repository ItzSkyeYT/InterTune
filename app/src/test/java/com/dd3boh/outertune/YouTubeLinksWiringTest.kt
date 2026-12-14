/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * How YouTube links are wired (Unreleased.YOUTUBE_LINKS), where a test can only read the source: what a refusal's line
 * offers to tap, the menu a link's video opens, and Play from a link's time. The rules themselves are plain Kotlin and
 * tested apart (LinkVideoTest, YouTubeLinkTimeTest, CopiedLinkTest, QueueStartTest).
 */
class YouTubeLinksWiringTest {
    private val src = File("src/main/java/com/dd3boh/outertune")
    private val navigator = File(src, "MainActivityUtils.kt").readText().let { text ->
        text.substring(text.indexOf("fun youtubeNavigator("), text.indexOf("suspend fun scanInit("))
    }
    private val openVideo = navigator.substringAfter("fun openVideo(").substringBefore("when (link)")

    @Test
    fun `a refusal says why with the button that gets past it, as the player's error card does`() {
        // His rule (2 Nov 2026): an error says why and offers the fix. The line's button, and what a tap on it does.
        val say = navigator.substringAfter("fun say(").substringBefore("\n    }\n")
        assertTrue(say, say.startsWith("@StringRes words: Int, @StringRes action: Int? = null, onAction: () -> Unit = {})"))
        assertTrue("actionLabel = action?.let { context.getString(it) }," in say)
        assertTrue("if (answer == SnackbarResult.ActionPerformed) onAction()" in say)
        // Signed out: the app's sign-in. Signed in, turned away: the same link again.
        assertTrue("LinkVideo.Fix.SIGN_IN -> say(words, R.string.action_login) { navController.navigate(\"login\") }" in openVideo)
        val retry = openVideo.substringAfter("LinkVideo.Fix.RETRY -> say(words, R.string.retry) {").substringBefore("}")
        assertTrue(retry, "youtubeNavigator(context, navController, coroutineScope, playerConnection, snackbarHostState, uri, menuState)" in retry)
        assertTrue("null -> say(words)" in openVideo)
        // Which one is LinkVideo.fix's to say, from the same why and sign-in as the words.
        assertTrue("when (LinkVideo.fix(found.why, signedIn))" in openVideo)
        assertTrue("val words = LinkVideo.words(found.why, signedIn)" in openVideo)
        // A refusal nobody knows is a link that didn't open, with its Retry.
        assertTrue("failed(LinkVideo.NotOpened(answer.playabilityStatus))" in openVideo)
    }

    @Test
    fun `a link's video opens its menu as a plain video, from the link's time`() {
        assertTrue("is LinkVideo.Answer.Song -> offer(found.song, start, plainVideo = true, playNow = video.playNow)" in openVideo)
        val offer = navigator.substringAfter("fun offer(").substringBefore("fun openVideo(")
        assertTrue("startSeconds = start, plainVideo = plainVideo," in offer)
        // The video YouTube Music doesn't carry is asked of the player only with the flag, its time too.
        val none = navigator.substringAfter("if (s == null) {").substringBefore("} else if (start != null")
        assertTrue(none, Regex("""if \(Unreleased\.YOUTUBE_LINKS\) \{\s*(//[^\n]*\s*)*openVideo\(link, start\)""").containsMatchIn(none))
    }

    @Test
    fun `Play from starts the song at the link's time, resuming, and a guest in a room is asked first`() {
        val menu = File(src, "ui/menu/YouTubeSongMenu.kt").readText()
        val play = menu.substringAfter("title = R.string.play,").substringBefore("GridMenuItem(")
        assertTrue("label = playFrom," in play)
        // The list starts there, read only by a play that resumes (QueueStart).
        assertTrue("position = startMs," in play)
        assertTrue("shouldResume = startMs > 0," in play)
        assertTrue("origin = PlayOrigin.MENU," in play)
        // On the song playing already, a seek; never on a phone that only listens in a room, whose seek bar is off and
        // whose Play asks to leave the room first (playQueue).
        assertTrue(
            "if (startMs > 0 && !playerConnection.roomListens.value && playerConnection.player.currentMediaItem?.mediaId == song.id) {" in play
        )
        assertTrue("val startMs = LinkVideo.playFromMs(startSeconds, song.duration)" in menu)
        // QueueStart keeps the time only on a play that resumes, the one that reads it.
        val start = File(src, "playback/QueueStart.kt").readText()
        assertTrue("if (full != null && shouldResume && initialStatus.position > 0) full.lastSongPos = initialStatus.position" in start)
        assertEquals(1, Regex("""\.lastSongPos = initialStatus\.position""").findAll(start).count())
    }
}
