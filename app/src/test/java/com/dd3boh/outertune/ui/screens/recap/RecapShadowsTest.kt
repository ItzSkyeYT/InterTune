/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The shadows Android draws for the app are cast by circles and rounded rectangles only, never by a shape drawn point by
 * point. The first face on the Recap's artists page had its paper flower's, and at some of the sizes the flower grows
 * through as it comes in, Android never finished drawing that shadow: the page froze, and the app was closed (#319).
 */
class RecapShadowsTest {

    private val sources = File("src/main/java").walk().filter { it.extension == "kt" }.associate { it.name to it.readText() }

    /** The names of the shapes drawn point by point. */
    private val byHand = sources.values
        .flatMap { text -> Regex("""va[lr] (\w+)[^=\n]*=\s*GenericShape\b""").findAll(text).map { it.groupValues[1] } }.toSet()

    /** What each `.shadow(` in [text] is given, up to its own closing bracket. */
    private fun shadows(text: String): List<String> = Regex("""\.shadow\(""").findAll(text).map { found ->
        var depth = 1
        var end = found.range.last + 1
        while (end < text.length && depth > 0) {
            if (text[end] == '(') depth++ else if (text[end] == ')') depth--
            end++
        }
        text.substring(found.range.last + 1, end - 1)
    }.toList()

    @Test
    fun `no shadow is cast by a shape drawn point by point`() {
        assertTrue("the flower is one of them: $byHand", "FlowerShape" in byHand)
        assertTrue("the app's shadows were found", sources.values.sumOf { shadows(it).size } >= 10)
        val wrong = sources.flatMap { (name, text) ->
            shadows(text).filter { given -> "GenericShape" in given || byHand.any { Regex("""\b$it\b""").containsMatchIn(given) } }.map { "$name: $it" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `the flower is only filled and cut out, also by a layer or a surface`() {
        val uses = sources.flatMap { (name, text) -> text.lines().filter { "FlowerShape" in it && "val FlowerShape" !in it }.map { "$name: ${it.trim()}" } }
        assertTrue("it's used: $uses", uses.isNotEmpty())
        val other = uses.filterNot { Regex("""\.(background\([^()]*, FlowerShape\)|clip\(FlowerShape\))""").containsMatchIn(it) }
        assertEquals(emptyList<String>(), other)
    }

    @Test
    fun `the first face still has its shadow, a circle's just inside the flower`() {
        val slide = sources.getValue("RecapSlides.kt").substringAfter("internal fun ArtistsSlide(").substringBefore("\n}\n")
        assertTrue(slide, ".padding(face * FLOWER_SHADOW_IN).shadow(10.dp, CircleShape, ambientColor = RecapInk.Shade, spotColor = RecapInk.Shade)" in slide)
    }
}
