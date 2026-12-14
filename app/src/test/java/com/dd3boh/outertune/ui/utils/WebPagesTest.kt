/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A web page is never drawn into a layer for Liquid glass, which ends the app where Android draws with Vulkan (WebPages). */
class WebPagesTest {
    private val main = File("src/main/java/com/dd3boh/outertune")

    @Test
    fun `every web view on a screen is a web page the glass holds still for`() {
        val screens = main.walkTopDown().filter { it.extension == "kt" }
            .filter { file -> file.readText().let { "AndroidView(" in it && Regex("""\bWebView\(""").containsMatchIn(it) } }.toList()
        assertTrue("no screen with a web page: this test reads nothing", screens.size >= 2)
        for (file in screens) {
            val lines = file.readLines().map { it.trim() }
            val bare = lines.indices.filter { lines[it].startsWith("AndroidView(") && lines[it - 1] != "WebPages.Page {" }
            assertEquals("${file.name}: a web view outside WebPages.Page, at lines ${bare.map { it + 1 }}", emptyList<Int>(), bare)
        }
    }

    @Test
    fun `the glass is still while one is on screen, and the page waits for that`() {
        assertTrue("val glassStill = BatteryUse.glassStill(batteryMode) || WebPages.onScreen" in File(main, "MainActivity.kt").readText())
        val page = File(main, "ui/utils/GlassBackdrop.kt").readText().substringAfter("object WebPages {")
        assertTrue(page, "if (LocalGlassStill.current) page()" in page)
        assertTrue(page, "onDispose { showing-- }" in page)
    }
}
