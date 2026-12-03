/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the player says for a song YouTube age-restricts (#330 and #347, 2 and 3 Dec 2026). Signed out, the only way
 * to play it is to sign in: the screen said "without an account old enough to see it" and offered nothing but Retry,
 * which fails the same way. It now says to sign in and offers Log in, as it does when YouTube wants a sign-in. Signed
 * in, the sentence that was there stands: the account was asked already.
 */
class AgeGateSaysSoTest {
    private val screen = File("src/main/java/com/dd3boh/outertune/ui/player/ThumbnailPlaybackError.kt").readText()

    @Test
    fun `signed out it says to sign in and offers Log in, signed in the old sentence stands`() {
        val branch = screen.substringAfter("} else if (isAgeGated) {").substringBefore("} else if (isGone) {")
        assertTrue(branch, "if (signedIn) stringResource(R.string.err_age_restricted) else stringResource(R.string.err_age_sign_in)" in branch)
        // The row of ways out is drawn for an age-restricted song when signed out; Log in in it is for the one signed out.
        assertTrue(screen.contains("if (isYouTubeBusy || (isAgeGated && !signedIn)) {"))
        val logIn = screen.indexOf("onClick = onSignIn")
        assertTrue(screen.substring(maxOf(0, logIn - 160), logIn).contains("if (!signedIn) {"))
        // The proxy setting is for a network YouTube turns away, never for the age gate.
        val proxy = screen.indexOf("onClick = onProxy")
        assertTrue("the proxy setting is shown for an age-restricted song", screen.substring(maxOf(0, proxy - 120), proxy).contains("if (isYouTubeBusy) {"))
    }

    @Test
    fun `the words are in English and in French, short, without a dash`() {
        for (folder in listOf("values", "values-fr")) {
            val text = File("src/main/res/$folder/strings-ot.xml").readText()
            val line = Regex("""<string name="err_age_sign_in"[^>]*>(.*?)</string>""").find(text)?.groupValues?.get(1)
            assertTrue("$folder has no err_age_sign_in", line != null)
            assertFalse("$folder/err_age_sign_in has a dash", "—" in line!! || "–" in line)
            assertTrue("$folder/err_age_sign_in is one sentence", line.split(Regex("""(?<=[.!?])\s+""")).count { it.isNotBlank() } == 1)
        }
    }
}
