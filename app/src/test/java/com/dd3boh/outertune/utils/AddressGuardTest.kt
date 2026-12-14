/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * InterTune's own addresses are written in one place in the app's code, the address book's defaults (AddressBook),
 * so a signed book moves every one of them (his words of 3 Dec 2026: "always have an easy way off a platform if they
 * ban us"). An address written anywhere else would stay where it was after a move, out of the book's reach. The code
 * is read without its comments, which may name the sites freely.
 */
class AddressGuardTest {

    /** InterTune's own places: its domain, its accounts, its server, its gist, its counter, its mirrors, its pages. */
    private val project = listOf(
        "intertune.app",
        "github.com/ItzSkyeYT",
        "discord.gg",
        "discord.com/invite",
        "gist.github",
        "workers.dev",
        "gitlab.com/itzskyeyt",
        "api.github.com/repos/ItzSkyeYT",
        "raw.githubusercontent.com/ItzSkyeYT",
        "github.com/sponsors",
        "ko-fi.com/intertune",
        "weblate.org/engage/intertune",
        "intertune.dev@",
    )

    /** Where one may be written all the same, and why. */
    private val allowed = mapOf(
        // The book's own defaults: today's addresses.
        "utils/AddressBook.kt" to null,
        // The credits name the people who made the app, each by their own page: his among them, as the others'.
        "ui/screens/settings/AttributionScreen.kt" to setOf("https://github.com/ItzSkyeYT"),
        // Discord presence (Unreleased.DISCORD_PRESENCE) talks to Discord's own gateway, on Discord's domain discord.gg,
        // and its sign-in page loads Discord's hosts: Discord's addresses, not InterTune's invite, which is the book's.
        "discord/DiscordApp.kt" to setOf("wss://gateway.discord.gg/?v=10&encoding=json", "discord.gg", ".discord.gg"),
        "utils/PageFilter.kt" to setOf("discord.gg"),
    )

    private val root = File("src/main/java/com/dd3boh/outertune")

    @Test
    fun `no project address is written anywhere in the app's code but the address book`() {
        val found = mutableListOf<String>()
        File("src/main/java").walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java") }.forEach { file ->
            val name = file.relativeTo(root).path
            if (name in allowed && allowed[name] == null) return@forEach
            for ((line, literal) in literals(file.readText(), kotlin = file.extension == "kt")) {
                if (project.none { literal.contains(it, ignoreCase = true) }) continue
                if (allowed[name]?.contains(literal) == true) continue
                found += "${file.path}:$line: \"$literal\""
            }
        }
        assertTrue("written outside the address book (AddressBook):\n${found.joinToString("\n")}", found.isEmpty())
    }

    @Test
    fun `the book's defaults are there, and the credits link only to his page`() {
        val book = literals(File(root, "utils/AddressBook.kt").readText()).map { it.second }
        for (pattern in listOf("github.com/ItzSkyeYT", "intertune.app", "discord.gg", "ko-fi.com/intertune", "github.com/sponsors",
            "api.github.com/repos/ItzSkyeYT", "raw.githubusercontent.com/ItzSkyeYT", "weblate.org/engage/intertune", "intertune.dev@")) {
            assertTrue("the book has no default with $pattern", book.any { it.contains(pattern, ignoreCase = true) })
        }
        val credits = literals(File(root, "ui/screens/settings/AttributionScreen.kt").readText()).map { it.second }
            .filter { literal -> project.any { literal.contains(it, ignoreCase = true) } }
        assertEquals(listOf("https://github.com/ItzSkyeYT"), credits)
    }

    @Test
    fun `the reading finds what is in the code and leaves the comments`() {
        val code = """
            // https://intertune.app/in-a-comment
            /* a block /* nested */ https://discord.gg/also-a-comment */
            val a = "https://intertune.app/s/" // after a string
            val b = "${'$'}{x("https://gitlab.com/itzskyeyt/inside-a-template")} and ${'$'}y"
            val c = ""${'"'}raw https://ko-fi.com/intertune""${'"'}
            val d = '"'
            val e = "a \" quote and https://workers.dev"
            val f = "//not a comment"
        """.trimIndent()
        val found = literals(code)
        assertEquals(
            listOf(
                3 to "https://intertune.app/s/",
                4 to "https://gitlab.com/itzskyeyt/inside-a-template",
                5 to "raw https://ko-fi.com/intertune",
                7 to "a \\\" quote and https://workers.dev",
                8 to "//not a comment",
            ),
            found.filter { it.second.isNotBlank() && (it.second.contains("://") || it.second.startsWith("//")) },
        )
    }

    /**
     * Every string in [source], with the line it starts on: comments skipped (nested block comments too), and in
     * Kotlin ([kotlin]) the code of a template (`${'$'}{...}`) read as code, its own strings included.
     */
    private fun literals(source: String, kotlin: Boolean = true): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        // What is open, innermost last: the file's code, a string, a template's code inside it, and so on.
        val stack = ArrayDeque<Any>().apply { addLast(Code()) }
        var i = 0
        var line = 1
        fun at(s: String) = source.startsWith(s, i)
        while (i < source.length) {
            val c = source[i]
            when (val top = stack.last()) {
                is Code -> when {
                    at("//") -> { while (i < source.length && source[i] != '\n') i++; continue }
                    at("/*") -> {
                        var depth = 0
                        while (i < source.length) {
                            if (source.startsWith("/*", i)) { depth++; i += 2; continue }
                            if (source.startsWith("*/", i)) { depth--; i += 2; if (depth == 0) break; continue }
                            if (source[i] == '\n') line++
                            i++
                        }
                        continue
                    }
                    at("\"\"\"") -> { stack.addLast(Text(raw = true, line = line)); i += 3; continue }
                    c == '"' -> { stack.addLast(Text(raw = false, line = line)); i++; continue }
                    c == '\'' -> {
                        // A character: 'x', '\'' or '\u0041'.
                        i++
                        while (i < source.length && source[i] != '\'') { if (source[i] == '\\') i++; i++ }
                        i++
                        continue
                    }
                    c == '{' -> top.depth++
                    // The end of a template: back in its string.
                    c == '}' && top.depth == 0 && stack.size > 1 -> { stack.removeLast(); i++; continue }
                    c == '}' -> top.depth--
                }
                is Text -> when {
                    !top.raw && c == '\\' -> { top.text.append(c).append(source.getOrElse(i + 1) { ' ' }); i += 2; continue }
                    kotlin && at("\${") -> { stack.addLast(Code()); i += 2; continue }
                    !top.raw && c == '"' -> { out += top.line to top.text.toString(); stack.removeLast(); i++; continue }
                    top.raw && at("\"\"\"") && !at("\"\"\"\"") -> { out += top.line to top.text.toString(); stack.removeLast(); i += 3; continue }
                    else -> top.text.append(c)
                }
            }
            if (c == '\n') line++
            i++
        }
        return out
    }

    private class Code(var depth: Int = 0)
    private class Text(val raw: Boolean, val line: Int, val text: StringBuilder = StringBuilder())
}
