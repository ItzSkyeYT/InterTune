/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import com.dd3boh.outertune.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * BuildConfig.DEV_BUILD (devBuildTypes in app/build.gradle.kts): true in the debug app and the Preview, false in every
 * other build. A feature, a developer row or a test switch reads it. BuildConfig.DEBUG only says whether a build is
 * debuggable, and only the debugging aids listed here read it: a new read of DEBUG fails here with its file, so that
 * nothing the debug app or the Preview shows hangs on the build being debuggable.
 */
class DevBuildTest {
    private val gradle = File("build.gradle.kts").readText()

    /** The text without its comments, as ReleasedFlagsTest reads it. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    /**
     * Where BuildConfig.DEBUG is read, and how many times. Debugging aids, which no feature depends on:
     * - kotlinx.coroutines' debug mode (App): each coroutine's name in its thread's, stack traces stitched across them,
     *   for a debugger. It renames the thread at every resume, which a release never pays for.
     * - The saved state's size (MainActivity, #107): in the log at info level, for adb logcat, from a parcel of the
     *   whole state written at every leave.
     * - Switches read from a file in the app's own folder that only run-as can put there, and run-as needs a debuggable
     *   app: the account ListenBrainz's picks are shown for, a recording in place of the microphone, the albums YouTube
     *   is made to refuse, Samsung's Auto Blocker pretended (two files), the news's hosts and a poll in their place, an
     *   update pretended, the country YouTube is told.
     * - The test kit's relays for rooms (TogetherDialog): plain http on the development machine, which only the debug
     *   app may reach (src/debug's network rules), from a setting that only run-as or a debug app's backup sets.
     */
    private val debuggingAids = mapOf(
        "App.kt" to 1,
        "MainActivity.kt" to 1,
        "listenbrainz/ListenBrainzRecs.kt" to 1,
        "recognition/MicrophoneListener.kt" to 1,
        "utils/AlbumAnswerPretend.kt" to 1,
        "utils/AutoBlocker.kt" to 1,
        "utils/UpdateInstaller.kt" to 2,
        "utils/PollChecker.kt" to 2,
        "utils/YouTubeRegion.kt" to 1,
        "ui/dialog/TogetherDialog.kt" to 1,
    )

    @Test
    fun `only the debugging aids read BuildConfig DEBUG`() {
        val src = File("src")
        val reads = src.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java") }
            .filter { it.relativeTo(src).path.substringBefore('/') !in setOf("test", "androidTest") }
            .associate { file ->
                file.relativeTo(src).path.removePrefix("main/java/com/dd3boh/outertune/") to
                    Regex("""\bBuildConfig\.DEBUG\b""").findAll(code(file.readText())).count()
            }
            .filterValues { it > 0 }
        assertEquals(
            "a feature, a developer row or a test switch reads BuildConfig.DEV_BUILD (the debug app and the Preview), not DEBUG, " +
                "which is off in a build that is not debuggable; a debugging aid that only a debuggable app can use may read DEBUG: " +
                "add it to debuggingAids with why",
            debuggingAids.toSortedMap(), reads.toSortedMap(),
        )
    }

    @Test
    fun `DEV_BUILD is the debug app's and the Preview's, by their names, in one place`() {
        assertTrue("val devBuildTypes = setOf(\"debug\", \"preview\")" in gradle.lines())
        // The onVariants block that sets it: the testers' line has another before it, for the Testers page's notes.
        val set = code(gradle).split("onVariants { variant ->").drop(1).map { it.substringBefore("\n}") }
            .single { "\"DEV_BUILD\"" in it }
        assertTrue(set, "\"DEV_BUILD\"," in set && "(variant.buildType in devBuildTypes).toString()" in set)
        // Never a build type's buildConfigField: initWith would carry it into a type made from that one (the Tester app is
        // made from the Preview).
        assertEquals(1, Regex("\"DEV_BUILD\"").findAll(code(gradle)).count())
        assertEquals(BuildConfig.BUILD_TYPE in setOf("debug", "preview"), BuildConfig.DEV_BUILD)
    }

    @Test
    fun `the Preview is not debuggable, and keeps its name, its key and readable traces`() {
        val preview = gradle.substringAfter("\n        create(\"preview\") {").substringBefore("\n        }")
        // Compiled ahead of time: not debuggable unless asked for (-PpreviewDebuggable=true), profileable when it is not.
        assertTrue(preview, "isDebuggable = providers.gradleProperty(\"previewDebuggable\").orNull == \"true\"" in preview)
        assertTrue(preview, "isProfileable = !isDebuggable" in preview)
        // His phone's package, another only when asked for (two Previews side by side on a test phone).
        assertTrue(preview, "applicationIdSuffix = providers.gradleProperty(\"previewAppSuffix\").orNull ?: \".preview\"" in preview)
        // This PC's debug key and the debug type's fields, from initWith; never shrunk, so his reports' traces read.
        assertTrue(preview, "initWith(getByName(\"debug\"))" in preview)
        for (never in listOf("signingConfig", "isMinifyEnabled", "isShrinkResources", "proguardFiles")) {
            assertTrue("$never in the preview type", never !in preview)
        }
        assertTrue("isMinifyEnabled" !in gradle.substringAfter("\n        debug {").substringBefore("\n        }"))
    }
}
