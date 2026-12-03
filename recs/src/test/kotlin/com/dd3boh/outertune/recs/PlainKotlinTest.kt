/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The module's code stays plain Kotlin, as his rule of 2 Dec 2026 asks of every new piece of the engine: no Android, no
 * API only the JVM has, and no dependency, so it can move to a Kotlin Multiplatform core unchanged
 * (experiments/features/kmp/PLAN.md). The tests may use the JVM; src/main may not.
 */
class PlainKotlinTest {
    private val main = File("src/main/kotlin")

    /** The code without its comments, which may name anything; a comment's lines stay, empty, so line numbers hold. */
    private fun code(file: File): String = file.readText()
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)) { m -> "\n".repeat(m.value.count { it == '\n' }) }
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `no Android and nothing only the JVM has in the module's code`() {
        val files = main.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("the module's sources are where this test looks: ${main.absolutePath}", files.size >= 2)
        // Imports from these, or names written out with them.
        val packages = listOf("android.", "androidx.", "java.", "javax.", "kotlin.jvm.", "sun.", "dalvik.")
        // Calls that compile on the JVM without an import but exist nowhere else.
        val jvmOnly = listOf(
            Regex("\\bMath\\."), Regex("\\bSystem\\."), Regex("\\bThread\\b"), Regex("\\bsynchronized\\s*\\("),
            Regex("@Synchronized"), Regex("@Volatile"), Regex("\\.format\\("), Regex("::class\\.java\\b"),
            Regex("\\bClass\\.forName"), Regex("\\bRuntime\\."), Regex("\\bInteger\\."), Regex("\\bLong\\.toHexString"),
        )
        val found = ArrayList<String>()
        for (f in files) {
            for ((n, line) in code(f).lines().withIndex()) {
                val t = line.trim()
                if (t.startsWith("import ") && packages.any { t.removePrefix("import ").startsWith(it) }) found += "${f.name}:${n + 1}: $t"
                else if (packages.any { p -> Regex("(?<![\\w.])" + Regex.escape(p)).containsMatchIn(t) } && !t.startsWith("package ")) found += "${f.name}:${n + 1}: $t"
                jvmOnly.filter { it.containsMatchIn(t) }.forEach { found += "${f.name}:${n + 1}: ${it.pattern} in $t" }
            }
        }
        assertEquals("plain Kotlin only in src/main", emptyList<String>(), found)
    }

    @Test
    fun `the module depends on nothing but its tests' JUnit`() {
        val build = File("build.gradle.kts").readText()
        val deps = Regex("dependencies\\s*\\{(.*?)\\n}", RegexOption.DOT_MATCHES_ALL).find(build)?.groupValues?.get(1).orEmpty()
        val lines = deps.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }
        assertEquals(listOf("testImplementation(libs.junit)"), lines)
        assertTrue("a plain Kotlin module, not an Android one", "kotlin(\"jvm\")" in build && "com.android" !in build)
    }
}
