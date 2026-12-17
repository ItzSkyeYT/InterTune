/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the Tester app (the beta type, on the testers' line) has of Unreleased.kt: every flag his Preview has, his word of
 * 15 Dec 2026 ("next test build should have everything with the RPC too"), but those kept from testers by name, each with
 * its why in experiments/preview-builds/FLAGS-testers-0141.md. A flag that a merge brings in for the debug app or his
 * Preview alone fails here with its name: whether testers get it is a decision each time. Read from the source, as
 * ReleasedFlagsTest does, since a flag is a constant of the build.
 */
class TesterFlagsTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names a flag is not taken for a flag. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    /** Every flag with what it is set to, as written. */
    private val flags: Map<String, String> =
        Regex("""^\s*val ([A-Z][A-Z0-9_]*) = (.+?)\s*$""", RegexOption.MULTILINE)
            .findAll(code(File(sources, "constants/Unreleased.kt").readText()))
            .associate { it.groupValues[1] to it.groupValues[2] }

    /** The forms on in the Tester app: in every build, and the preview features, which the beta type has. */
    private val onForTesters = setOf("true", "BuildConfig.PREVIEW_FEATURES")

    private val keptFromTesters = setOf(
        // His "nah disable it" of 26 Oct 2026: the mixer, its editor, and Crossfade, which plays on its stage.
        "AUTOMIX", "AUTOMIX_EDITOR", "CROSSFADE",
        // Its Remove deleted whole songs on a tester's phone (30 Nov 2026).
        "DOWNLOAD_COPIES_CLEANUP",
        // Trials picked in the developer options, which the Tester app has not: no text of their own.
        "LYRICS_BLUR", "LYRICS_WORDS_LOOKS",
        // Home's loading rewritten, until it is measured on a phone.
        "HOME_PIPELINE",
        // Shown by a release and the debug app alone (UpdateFirst.ownBuild): nothing for the Tester app.
        "UPDATE_FIRST",
        // His word of 10 Dec 2026: "Only on my preview. Never on any other public builds."
        "SETTING_LINKS",
        // The page held still for One UI's long screenshot (17 Dec 2026): his S25U first; it asks for a permission the
        // Tester app would show, and whether One UI tells the app is not known yet.
        "SCREENSHOT_HOLD",
    )

    @Test
    fun `the Tester app has every flag but those kept from testers by name`() {
        assertTrue("the flags of Unreleased.kt could not be read", flags.size > 100)
        val off = flags.filterValues { it !in onForTesters }.keys
        assertEquals(keptFromTesters.sorted(), off.sorted())
    }

    @Test
    fun `the beta type has the preview features, and neither DEV_BUILD nor a debugger`() {
        val gradle = File("build.gradle.kts").readText()
        val beta = gradle.substringAfter("\n        create(\"beta\") {").substringBefore("\n        }")
        assertTrue(beta, "initWith(getByName(\"preview\"))" in beta)
        assertTrue(beta, "buildConfigField(\"boolean\", \"PREVIEW_FEATURES\", \"true\")" in beta)
        assertTrue(beta, "isDebuggable = false" in beta)
        // DEV_BUILD is the debug app's and the Preview's by their names (DevBuildTest): the developer rows stay out.
        assertTrue("val devBuildTypes = setOf(\"debug\", \"preview\")" in gradle.lines())
    }
}
