/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils.cipher

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #466 (17 Dec 2026): on a phone whose WebView is 90, "the solver did not load: line 1782", Object.hasOwn in
 * yt.solver.lib.js, which WebView has from 93 on and the solver calls as it loads; so nothing YouTube's web player gives
 * could be deciphered, and songs refused everywhere else stayed refused. The page stands in for it first.
 */
class SolverOldWebViewTest {
    private val source = File("src/main/java/com/dd3boh/outertune/utils/cipher/WebViewChallengeSolver.kt").readText()

    @Test
    fun `the page gives an older WebView the Object hasOwn the solver calls as it loads`() {
        val page = source.substringAfter("private val PAGE = ").substringBefore("\"\"\".trimIndent()")
        val stand = "if (!Object.hasOwn) Object.hasOwn = function (o, k) { return Object.prototype.hasOwnProperty.call(o, k); };"
        assertTrue(page, stand in page)
        assertTrue("before anything of the page's own", page.indexOf(stand) in 0 until page.indexOf("function \$ASK(id)"))
    }
}
