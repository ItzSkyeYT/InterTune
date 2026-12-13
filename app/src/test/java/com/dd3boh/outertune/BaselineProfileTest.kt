/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The app ships a baseline profile of its own: the classes and methods its start, its tabs, search, the player, the
 * queue and a long playlist run, which Android compiles ahead of time instead of interpreting them (the speed baseline
 * of 3 Dec 2026, on a Pixel 5: cold start 331 ms uncompiled, as after every install and update, 251 compiled).
 *
 * The rules are written by a test on a device (:baselineprofile) and committed, so that every build, F-Droid's
 * included, puts them in the APK with no device at hand. These tests hold the build to that: the rules are there and
 * name the app's own screens, the build reads them and never asks for a device, and the generator stays out of the app.
 */
class BaselineProfileTest {
    private val profiles = File("src/main/generated/baselineProfiles")
    private val rule = Regex("""^[HSP]*L[^;\s]+;(->[^\s(]+\([^\s)]*\)\S+)?$""")

    private fun rules(name: String): List<String> {
        val file = File(profiles, name)
        assertTrue("$file is missing: generate it (baselineprofile/build.gradle.kts says how)", file.isFile)
        return file.readLines().filter { it.isNotBlank() }
    }

    @Test
    fun `the baseline profile is committed and names the app's own main paths`() {
        val lines = rules("baseline-prof.txt")
        lines.forEach { assertTrue("not a profile rule: $it", rule.matches(it)) }
        val own = lines.filter { it.trimStart('H', 'S', 'P').startsWith("Lcom/dd3boh/outertune/") }
        assertTrue("only ${own.size} rules for the app's own code", own.size > 2000)
        // What the generator walks: the start, Home, the tabs, search, the player and its queue, a playlist.
        for (place in listOf(
            "Lcom/dd3boh/outertune/MainActivity;",
            "Lcom/dd3boh/outertune/App;",
            "Lcom/dd3boh/outertune/ui/screens/HomeScreenKt",
            "Lcom/dd3boh/outertune/ui/screens/search/",
            "Lcom/dd3boh/outertune/ui/player/PlayerKt",
            "Lcom/dd3boh/outertune/ui/player/QueueKt",
            "Lcom/dd3boh/outertune/ui/player/MiniPlayerKt",
            "Lcom/dd3boh/outertune/ui/screens/playlist/",
            "Lcom/dd3boh/outertune/playback/MusicService",
        )) {
            assertTrue("no rule for $place", own.any { it.trimStart('H', 'S', 'P').startsWith(place) })
        }
    }

    @Test
    fun `the startup profile names the start, so R8 puts it first`() {
        val lines = rules("startup-prof.txt")
        lines.forEach { assertTrue("not a profile rule: $it", rule.matches(it)) }
        assertTrue(lines.any { it.trimStart('H', 'S', 'P').startsWith("Lcom/dd3boh/outertune/MainActivity;->onCreate(") })
    }

    @Test
    fun `the build reads the committed rules and never needs a device`() {
        val build = File("build.gradle.kts").readText()
        assertTrue(build.contains("""id("androidx.baselineprofile")"""))
        assertTrue(Regex("""automaticGenerationDuringBuild\s*=\s*false""").containsMatchIn(build))
        assertTrue(Regex("""mergeIntoMain\s*=\s*true""").containsMatchIn(build))
        // Installs the profile on the first start where no store does it (GitHub, F-Droid, Obtainium).
        assertTrue(build.contains("implementation(libs.profileinstaller)"))
        // And the APK keeps it: no switch turns the ART profile off.
        assertFalse(File("../gradle.properties").readLines().any { it.trim().startsWith("android.enableArtProfiles=false") })
    }

    @Test
    fun `the release and the Preview carry the profile where Android 15 reads it at the install`() {
        val build = File("build.gradle.kts").readText()
        // assets/art-profile/baseline.prof, from the dex metadata AGP writes for Android 12 and later (format 015).
        assertTrue(build.contains("""resolve("art-profile")"""))
        assertTrue(build.contains("""map.getProperty("31")"""))
        assertTrue(build.contains("""variant.sources.assets?.addGeneratedSourceDirectory(embed, EmbedArtProfile::assets)"""))
        // The Preview too since it is not debuggable (12 Dec 2026), unless built debuggable (AGP has no profile for one).
        assertTrue(build.contains("""for (type in if (debuggablePreview) listOf("release") else listOf("release", "preview")) {"""))
        assertTrue(build.contains("""onVariants(selector().withBuildType(type)) { variant ->"""))
    }

    @Test
    fun `the generator is a test APK and never part of the app`() {
        val build = File("build.gradle.kts").readLines().map { it.trim() }
            .filterNot { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }
        // The app names the module once, as where its rules come from, and never as code it carries.
        assertEquals(listOf("""baselineProfile(project(":baselineprofile"))"""), build.filter { ":baselineprofile" in it })
        val generator = File("../baselineprofile/build.gradle.kts").readText()
        assertTrue(generator.contains("""id("com.android.test")"""))
        assertTrue(generator.contains("""targetProjectPath = ":app""""))
        // Its test libraries are its own: none of them is the app's.
        for (library in listOf("benchmark.macro", "uiautomator", "androidx.test.ext")) {
            assertFalse("the app depends on $library", build.any { library in it })
        }
    }
}
