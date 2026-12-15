/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * InterTune's application id at Discord stays out of the public source, as Discord's developer terms ask, and out of every
 * build but the debug app, the Preview and, on the testers' line, the Tester app, so that a release is the same file whoever
 * builds it (DiscordApp.APPLICATION_ID).
 */
class DiscordIdStaysOutTest {
    private val id = Regex("(?<![0-9A-Za-z])[0-9]{17,20}(?![0-9A-Za-z])")

    /**
     * A channel's link, discord.com/channels/<server>/<channel>: the testers' line links #testers from the gate and the Testers
     * page. A server's and a channel's ids, which everyone in the server sees, never the application's: left out of the search.
     */
    private val channelLink = Regex("https://discord\\.com/channels/[0-9]{17,20}/[0-9]{17,20}(?![0-9A-Za-z])")

    @Test
    fun `no file that speaks of Discord holds a number as long as its ids, but in a channel's link`() {
        val files = (File("src").walkTopDown() + File("..").listFiles().orEmpty().asSequence() + File("build.gradle.kts"))
            .filter { it.isFile && it.name != "local.properties" && it.extension in setOf("kt", "kts", "java", "xml", "jsonl", "json", "properties", "md") }
            .filter { it.readText().contains("discord", ignoreCase = true) }.toList()
        assertTrue("this test reads nothing", files.any { it.name == "DiscordApp.kt" } && files.any { it.name == "build.gradle.kts" })
        assertEquals(emptyList<String>(), files.filter { id.containsMatchIn(channelLink.replace(it.readText(), "")) }.map { it.path })
    }

    @Test
    fun `it comes from the machine that builds, for the debug app, the Preview and the Tester app alone`() {
        val build = File("build.gradle.kts").readText()
        assertTrue("localProperties.getProperty(\"discord.applicationId\")" in build)
        // The testers' line: the Tester app (beta) has it too, read the same way (his word of 15 Dec 2026). Never a release.
        assertTrue("val discordIdBuildTypes = devBuildTypes + \"beta\"" in build.lines())
        assertTrue("if (variant.buildType in discordIdBuildTypes) discordApplicationId else \"\"" in build)
        assertEquals("set in one place", 1, Regex("\"DISCORD_APPLICATION_ID\"").findAll(build).count())
        assertTrue("discord.applicationId" !in File("../services.properties").readText())
    }
}
