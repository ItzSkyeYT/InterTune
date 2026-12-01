/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A pin that cannot act for the song playing used to vanish: on a local song six of them went, the row moved, and
 * Niko took them for broken (#testers, 18 Nov 2026). His pick that day: it keeps its place, greyed, and says why.
 */
class PinsGreyedTest {

    private val actions = File("src/main/java/com/dd3boh/outertune/ui/player/PinActions.kt").readText()
    private val player = File("src/main/java/com/dd3boh/outertune/ui/player/Player.kt").readText()

    @Test
    fun `a pin is hidden only where its feature is missing, never for the song playing`() {
        // The cast button also where this player has none to draw (no cast session, or a tablet's two panes, which keep
        // theirs at the top): never for the song playing either.
        assertTrue(actions.contains("shown = { pin -> pinOffered(pin) && (pin != PlayerPin.CAST || cast != null) },"))
        assertFalse("no pin hides for a local song", Regex("""shown = \{[^}]*!local""").containsMatchIn(actions))
        assertTrue(actions.contains("val unavailable: (PlayerPin) -> Int?"))
    }

    @Test
    fun `every place that draws pins greys the ones that cannot act`() {
        assertTrue(player.contains("val pinCircle: @Composable (PlayerPin) -> Unit = { pin -> PinGreyed(pinActions.unavailable(pin)) {"))
        assertTrue(player.contains("val titleSegment: @Composable (PlayerPin, Shape) -> Unit = { pin, shape -> PinGreyed(pinActions.unavailable(pin)) {"))
        assertTrue(player.contains("PinGreyed(pinActions.unavailable(pin)) { when (pin) {"))
    }

    @Test
    fun `each reason is written in English and French`() {
        val en = File("src/main/res/values/strings-ot.xml").readText()
        val fr = File("src/main/res/values-fr/strings-ot.xml").readText()
        val reasons = Regex("""R\.string\.(pin_\w+)""").findAll(actions).map { it.groupValues[1] }.toSet()
        assertTrue("the reasons read", reasons.size >= 5)
        reasons.forEach { name ->
            assertTrue("$name in English", en.contains("name=\"$name\""))
            assertTrue("$name in French", fr.contains("name=\"$name\""))
        }
    }

    /**
     * A cover over the greyed button took it from TalkBack with its name, its long press too, and was a nameless stop
     * of its own; and a fade with a layer of its own cut off the Classic circle, drawn 5 dp below its box (review of
     * 29 Nov 2026). The button is only faded, and its own tap gives the reason.
     */
    @Test
    fun `nothing lies over a greyed button, and its fade has no layer to cut it off`() {
        val greyed = actions.substringAfter("internal fun PinGreyed(")
        assertFalse(greyed, greyed.contains("clickable"))
        assertFalse(greyed, greyed.contains("matchParentSize"))
        assertTrue(greyed, greyed.contains("alpha = 0.38f"))
        assertTrue(greyed, greyed.contains("compositingStrategy = CompositingStrategy.ModulateAlpha"))
        assertFalse("Modifier.alpha clips", actions.contains("import androidx.compose.ui.draw.alpha"))
    }

    /** "Download" was still the name while a song downloaded, and a tap then cancelled the download (review of 29 Nov 2026). */
    @Test
    fun `a download under way is named for what a tap does`() {
        assertTrue(actions.contains("busy -> R.string.cancel_download"))
        assertTrue(actions.contains("busy -> Icons.Rounded.Downloading"))
        assertTrue(actions.contains("val downloading = getDownloadState(download) == Download.STATE_DOWNLOADING"))
        assertTrue(actions.contains("busy = { pin -> pin == PlayerPin.DOWNLOAD && downloading },"))
        assertEquals("in Classic, by the title and in the row", 3, Regex("""pinLabel\(pin, on, busy\)""").findAll(player).count())
        assertEquals(3, Regex("""pinPainter\(pin, on, busy\)""").findAll(player).count())
        assertEquals("every drawn pin says whether it is busy", 3, Regex("""val busy = pinActions\.busy\(pin\)""").findAll(player).count())
    }

    /** Recentre stayed greyed after head tracking had started, as nothing told the screen (review of 29 Nov 2026). */
    @Test
    fun `the screen follows head tracking starting and stopping`() {
        val tracking = File("src/main/java/com/dd3boh/outertune/playback/HeadTracking.kt").readText()
        assertTrue(tracking.contains("private var attached: Sensor? by mutableStateOf(null)"))
    }

    /** With no song, "Not for a local file" was said of one that wasn't there, and a pinned room did nothing (review of 29 Nov 2026). */
    @Test
    fun `with no song there is no reason to give, and Listen together still opens the room`() {
        assertTrue(actions.contains("if (mediaMetadata == null) null else when (pin) {"))
        val run = actions.substringAfter("run = run@{ pin ->")
        assertTrue(run.indexOf("if (pin == PlayerPin.LISTEN_TOGETHER) return@run openRoom()") in 0 until run.indexOf("val song = mediaMetadata ?: return@run"))
    }

    /**
     * The greyed button's tap, TalkBack and a keyboard all reach its action. A greyed Start radio on a local file then
     * replaced the queue (review of 18 Nov 2026). The action itself checks the same reason first.
     */
    @Test
    fun `a greyed pin's action never runs, however it is reached`() {
        assertTrue(actions.contains("unavailable = why,"))
        val run = actions.substringAfter("run = run@{ pin ->").substringBefore("when (pin)")
        assertTrue(run.contains("why(pin)?.let { Toaster.show(context, it); return@run }"))
        val share = player.substringAfter("val shareSong: () -> Unit = {").substringBefore("ActivityLog.note")
        assertTrue(share.contains("if (song.isLocal)"))
        assertTrue(share.contains("R.string.pin_not_for_local"))
    }
}
