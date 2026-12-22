/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A text that counts needs its "other" form in every language it is in. Without it, a number whose own form is missing
 * too closes the app: Android doesn't go back to English, since the language has the text. Weblate writes only the
 * forms a translator has filled in, and lint is told to leave Arabic, Czech, Lithuanian and Slovak alone (lint.xml).
 */
class TranslatedPluralsTest {

    @Test
    fun `every counted text has its other form in every language`() {
        val files = File("src/main/res").listFiles { dir -> dir.name.startsWith("values") }!!
            .flatMap { it.listFiles { file -> file.extension == "xml" }!!.toList() }
        val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        var seen = 0
        val unfinished = files.flatMap { file ->
            val plurals = builder.parse(file).getElementsByTagName("plurals")
            (0 until plurals.length).map { plurals.item(it) as Element }.filter { text ->
                seen++
                val items = text.getElementsByTagName("item")
                (0 until items.length).none { (items.item(it) as Element).getAttribute("quantity") == "other" }
            }.map { "${file.parentFile.name}/${file.name}: ${it.getAttribute("name")}" }
        }
        assertTrue("the translations were read ($seen)", seen > 1000)
        assertEquals("finish them, or take them out so the English shows", emptyList<String>(), unfinished)
    }
}
