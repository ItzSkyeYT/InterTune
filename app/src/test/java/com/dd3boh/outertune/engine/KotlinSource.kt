/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import java.io.File

/**
 * The app's Kotlin as tests that guard a rule read it: the code with its comments and string literals blanked, and the
 * string literals apart (where the SQL is), each with its line. Comments nest, string templates are code, and a quote in
 * a character literal starts no string, so a URL's // or a mime type's /\* in a string hides nothing.
 */
internal object KotlinSource {
    /** A string literal's text, `${...}` templates as " ? ", and the line it starts on. */
    class Literal(val line: Int, val text: String)

    /** [code] keeps every line of the file, so a line number found in it is the file's. */
    class Split(val code: String, val literals: List<Literal>) {
        fun lineOf(index: Int): Int = code.substring(0, index).count { it == '\n' } + 1
    }

    /** The main source files of the app and of the :recs module, wherever the tests run from. */
    fun mainFiles(): List<File> {
        val app = File("src/main/java").takeIf { it.isDirectory } ?: File("app/src/main/java")
        val recs = File("../recs/src/main/kotlin").takeIf { it.isDirectory } ?: File("recs/src/main/kotlin")
        return listOf(app, recs).flatMap { root -> root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    }

    fun split(text: String): Split = Reader(text).run()

    private class Reader(private val t: String) {
        private var i = 0
        private var line = 1
        private val code = StringBuilder(t.length)
        private val literals = ArrayList<Literal>()

        fun run(): Split {
            readCode(inTemplate = false)
            return Split(code.toString(), literals)
        }

        /** One character to [into]; a line's end to the code as well, wherever it falls, so the code keeps every line. */
        private fun step(into: StringBuilder?) {
            val c = t[i++]
            if (c == '\n') { line++; code.append('\n'); if (into !== code) into?.append('\n') } else into?.append(c)
        }

        /** Code to the end, or to the brace that closes the template it is in. */
        private fun readCode(inTemplate: Boolean) {
            var depth = 0
            while (i < t.length) {
                when {
                    t.startsWith("//", i) -> while (i < t.length && t[i] != '\n') i++
                    t.startsWith("/*", i) -> comment()
                    t.startsWith("\"\"\"", i) -> { i += 3; literal(raw = true) }
                    t[i] == '"' -> { i++; literal(raw = false) }
                    t[i] == '\'' -> character()
                    t[i] == '{' -> { depth++; step(code) }
                    t[i] == '}' -> { if (inTemplate && depth == 0) { i++; return }; depth--; step(code) }
                    else -> step(code)
                }
            }
        }

        private fun comment() {
            var nest = 0
            while (i < t.length) {
                when {
                    t.startsWith("/*", i) -> { nest++; i += 2 }
                    t.startsWith("*/", i) -> { nest--; i += 2; if (nest == 0) return }
                    else -> step(null)
                }
            }
        }

        private fun character() {
            i++
            while (i < t.length && t[i] != '\'' && t[i] != '\n') { if (t[i] == '\\') i++; i++ }
            if (i < t.length && t[i] == '\'') i++
            code.append(' ')
        }

        private fun literal(raw: Boolean) {
            val start = line
            val s = StringBuilder()
            code.append("\"\"")
            while (i < t.length) {
                when {
                    raw && t.startsWith("\"\"\"", i) -> { i += 3; while (i < t.length && t[i] == '"') { s.append('"'); i++ }; break }
                    !raw && t[i] == '"' -> { i++; break }
                    !raw && t[i] == '\n' -> break
                    !raw && t[i] == '\\' -> { s.append(t[i]); i++; if (i < t.length) step(s) }
                    t.startsWith("\${", i) -> { i += 2; s.append(" ? "); readCode(inTemplate = true) }
                    else -> step(s)
                }
            }
            literals += Literal(start, s.toString())
        }
    }
}
