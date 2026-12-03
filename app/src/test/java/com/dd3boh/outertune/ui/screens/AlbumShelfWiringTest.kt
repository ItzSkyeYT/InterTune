/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The row of albums under an album's songs is called what YouTube calls it (#311). It's "Other versions" only for an
 * album that has some; every other album's row was called that too, over other artists' albums. What the parser reads is
 * in AlbumShelfTest.
 */
class AlbumShelfWiringTest {

    private val main = File("src/main/java/com/dd3boh/outertune")

    private fun code(file: File) = file.readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""(^|\s)//.*$""", RegexOption.MULTILINE), "$1")

    @Test
    fun `the album page shows the row's own title over its albums`() {
        val page = code(File(main, "ui/screens/AlbumScreen.kt"))
        val row = page.substringAfter("shelf?.let { shelf ->", missingDelimiterValue = "").take(600)
        assertTrue(row.contains("NavigationTitle(title = shelf.title)"))
        assertTrue(row.contains("items = shelf.albums,"))
        assertTrue(code(File(main, "viewmodels/AlbumViewModel.kt")).contains("shelf.value = it.shelf"))
    }

    @Test
    fun `no row is called Other versions whatever is in it`() {
        val users = main.walkTopDown().filter { it.extension == "kt" }
            .filter { code(it).contains("R.string.other_versions") }.map { it.name }.toList()
        assertEquals(emptyList<String>(), users)
    }
}
