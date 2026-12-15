/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.R
import com.dd3boh.outertune.utils.YouTubeRefusal.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A song YouTube itself refuses says why on the player's error screen, with its way out, and has no Report there
 * (Unreleased.REFUSALS_SAY_WHY, his decision of 7 Dec 2026). A failure on our side keeps Report as it was. Which is
 * which is YouTubeRefusalTest's; here, the flag's line and what the screen does with it, read from the source with
 * the comments taken out, as ReleasedFlagsTest reads the flags, and the texts.
 */
class RefusalSaysWhyTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private val screen = code(File(sources, "ui/player/ThumbnailPlaybackError.kt").readText())

    @Test
    fun `the flag is held back from a release, on for testers on their line, and read once, where the error is drawn`() {
        val flags = code(File(sources, "constants/Unreleased.kt").readText())
        assertTrue(
            "REFUSALS_SAY_WHY is not written as held back (the testers' line: on in the Tester app too, off in a release)",
            Regex("""^\s*val REFUSALS_SAY_WHY = BuildConfig\.PREVIEW_FEATURES\s*$""", RegexOption.MULTILINE).containsMatchIn(flags),
        )
        val readers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .filter { "Unreleased.REFUSALS_SAY_WHY" in code(it.readText()) }
            .map { it.relativeTo(sources).path }
            .toSet()
        assertEquals(setOf("ui/player/ThumbnailPlaybackError.kt"), readers)
        assertEquals(1, Regex("""Unreleased\.REFUSALS_SAY_WHY""").findAll(screen).count())
        assertTrue("val refusal = remember(error) { if (Unreleased.REFUSALS_SAY_WHY) YouTubeRefusal.of(error) else null }" in screen)
    }

    @Test
    fun `without a refusal the screen is what it was, Report included`() {
        // Every change hangs on the refusal, which is null without the flag.
        assertTrue("if (refusal == null) TextButton(onClick = { if (onReport != null) onReport(playerErrorReport(error, song)) else reporting = true })" in screen)
        assertTrue("goneLine(refusal)?.let { stringResource(it) } ?: stringResource(R.string.err_song_unavailable)" in screen)
        assertTrue("} else if (refusal == YouTubeRefusal.Kind.TURNED_AWAY) {" in screen)
        assertTrue("val otherRefusal = refusal?.takeIf { !isYouTubeBusy && !isAgeGated }" in screen)
        assertNull("without the flag a song gone has the line it always had", goneLine(null))
        // Report is left out in one place, and only there.
        assertEquals(1, Regex("""refusal == null""").findAll(screen).count())
    }

    @Test
    fun `a refusal has its line and its way out`() {
        assertEquals(R.string.err_song_region, goneLine(Kind.REGION))
        assertEquals(R.string.err_song_removed, goneLine(Kind.REMOVED))
        assertEquals(R.string.err_song_paid, goneLine(Kind.PAID))
        // No more than gone keeps its line; the others are not drawn in the gone line at all.
        for (kind in listOf(Kind.UNAVAILABLE, Kind.SIGN_IN, Kind.AGE, Kind.TURNED_AWAY)) assertNull(kind.name, goneLine(kind))
        // A connection turned away says what its toast says (ConnectionTurnedAwayTest), where it showed the raw error.
        val turnedAway = screen.substringAfter("} else if (refusal == YouTubeRefusal.Kind.TURNED_AWAY) {").substringBefore("} else if (isNotAudio) {")
        assertTrue(turnedAway, "stringResource(R.string.error_connection_turned_away)" in turnedAway)
        // The ways out of the refusals the row of a sign-in wanted does not draw: Log in for who is signed out, the proxy setting.
        assertTrue("val refusalSignIn = otherRefusal != null && !signedIn && YouTubeRefusal.signInHelps(otherRefusal)" in screen)
        assertTrue("val refusalProxy = otherRefusal != null && YouTubeRefusal.proxyHelps(otherRefusal)" in screen)
        assertTrue("if (refusalSignIn) WayOut(Icons.Rounded.AccountCircle, R.string.action_login, textColor, onSignIn)" in screen)
        assertTrue("if (refusalProxy) WayOut(Icons.Rounded.Public, R.string.region_note_proxy, textColor, onProxy)" in screen)
        // Before Retry, as the row of a sign-in wanted is.
        assertTrue(screen.indexOf("WayOut(Icons.Rounded.Public") < screen.indexOf("onClick = retry"))
    }

    @Test
    fun `its texts are held from translators, short, plain, in English and in French`() {
        for (folder in listOf("values", "values-fr")) {
            val text = File("src/main/res/$folder/strings-ot.xml").readText()
            for (name in listOf("err_song_region", "err_song_removed", "err_song_paid")) {
                val line = Regex("""<string name="$name" translatable="false">(.*?)</string>""").find(text)?.groupValues?.get(1)
                assertTrue("$folder has no $name held from translators", line != null)
                assertTrue("$folder/$name does not name YouTube", "YouTube" in line!!)
                assertFalse("$folder/$name has a dash", "—" in line || "–" in line)
                assertTrue("$folder/$name runs past two sentences", line.split(Regex("""(?<=[.!?])\s+""")).count { it.isNotBlank() } <= 2)
            }
        }
        // Why they are held, above them.
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val before = english.substringBefore("<string name=\"err_song_region\"").substringAfterLast("<string ")
        assertTrue(before, "<!--" in before && "Unreleased.REFUSALS_SAY_WHY" in before && "held from translators" in before)
    }
}
