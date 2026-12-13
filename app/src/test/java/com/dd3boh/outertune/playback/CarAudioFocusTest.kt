/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A car plays only the app that holds audio focus. A 0.13.5 user's car (a Renault Captur, Android Auto, mail of 13 Dec 2026)
 * stayed silent while the phone said InterTune played, with Spotify fine: Let other apps play at the same time was the cause.
 * On the desktop head unit, with the setting on the app held no focus and the car never got an audio stream; off, the head
 * unit's "Audio start". So while a car is connected the player takes focus, in every build. Read from the source, as the
 * other wiring tests do: the car's connection needs a car.
 */
class CarAudioFocusTest {
    private val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()

    /** The text without its comments, so a sentence that names a call is not taken for the call. */
    private val code = service
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `the car is watched in every build, not only with the car rework`() {
        assertEquals(1, Regex("""(?m)^\s*carType\.observeForever\(carWatch\)\s*$""").findAll(code).count())
        assertEquals(1, Regex("""(?m)^\s*carType\.removeObserver\(carWatch\)\s*$""").findAll(code).count())
        assertFalse("the watch hangs on a flag again", Regex("""if \([^)]*\) carType\.(observeForever|removeObserver)""").containsMatchIn(code))
    }

    @Test
    fun `in a car the player holds audio focus, whatever the setting says`() {
        assertTrue("exoPlayer.setAudioAttributes(musicAudioAttributes, !sharesFocus || carConnected)" in code)
        // Every change of focus after the start goes through that one place: the setting's switch and the car's coming and going.
        assertEquals(1, Regex("""setAudioAttributes\(musicAudioAttributes, """).findAll(code).count())
        val watch = code.substringAfter("private val carWatch = androidx.lifecycle.Observer<Int> { type ->").substringBefore("\n    }\n")
        assertTrue(watch, "carConnected = now" in watch && "applyAudioFocus()" in watch)
        val switch = code.substringAfter(".map { it[ShareAudioFocusKey] ?: false }").substringBefore("\n                }\n")
        assertTrue(switch, "sharesFocus = share" in switch && "applyAudioFocus()" in switch)
        // The starting value, before any car is known, as the setting says.
        assertTrue("!dataStore.get(ShareAudioFocusKey, false).also { sharesFocus = it }" in code)
    }

    @Test
    fun `the driver's row of buttons stays the car rework's`() {
        val watch = code.substringAfter("private val carWatch = androidx.lifecycle.Observer<Int> { type ->").substringBefore("\n    }\n")
        assertTrue(watch, "val shown = Unreleased.AUTO_REWORK && now" in watch)
        assertTrue(watch, "inCar = shown" in watch)
    }
}
