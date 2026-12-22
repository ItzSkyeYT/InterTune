/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The switch that stops the listening history from going to YouTube Music says so in every language. Its English was
 * "Share listen history" until March 2025, then "Pause sharing". Four languages kept the old words, so there the switch
 * said the opposite of what it does, and a listener who left "share" off was sharing.
 */
class PausedSharingTextTest {

    /** How each language says that something stops, as its own title for the switch has it. */
    private val stops = mapOf(
        "values" to "Pause", "values-ar" to "إيقاف", "values-bg" to "Пауза", "values-de" to "pausieren", "values-es" to "Pausar",
        "values-fa" to "متوقف", "values-fr" to "Suspendre", "values-hi" to "रोकें", "values-in" to "Jeda", "values-it" to "Interrompi",
        "values-iw" to "השהיית", "values-ja" to "一時停止", "values-ko" to "일시 중지", "values-pl" to "Zatrzymaj", "values-pt" to "Pausar",
        "values-pt-rBR" to "Pausar", "values-ru" to "Не делиться", "values-sr" to "Pauziraj", "values-uk" to "Призупиніть",
        "values-zh-rCN" to "暂停",
    )

    private fun title(folder: String): String? = listOf("strings.xml", "strings-ot.xml")
        .map { File("src/main/res/$folder", it) }.filter { it.exists() }
        .firstNotNullOfOrNull { Regex("""<string name="pause_remote_listen_history">(.*?)</string>""").find(it.readText())?.groupValues?.get(1) }

    @Test
    fun `the switch says that sharing stops, in every language read so far`() {
        for ((folder, word) in stops) {
            val title = title(folder) ?: continue // a language without its own words shows the English
            assertTrue("$folder says \"$title\"", word in title)
        }
    }
}
