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
 * A new toast takes the place of the one showing instead of waiting behind it (his word, 4 Nov
 * 2026). Read from the source, as the flag tests are: a toast made anywhere but Toaster would
 * queue again.
 */
class ToasterTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    @Test
    fun `every toast of the app goes through Toaster`() {
        val direct = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Toaster.kt" }
            .filter { "Toast.makeText(" in it.readText() }
            .map { it.relativeTo(sources).path }
            .toList()
        assertEquals(emptyList<String>(), direct)
    }

    @Test
    fun `Toaster puts the one showing away before it shows the next`() {
        val toaster = File(sources, "utils/Toaster.kt").readText()
        val cancel = toaster.indexOf("showing?.cancel()")
        val show = toaster.indexOf("toast.show()")
        assertTrue(cancel >= 0 && show > cancel)
        assertTrue("it keeps no screen alive", "context.applicationContext" in toaster)
    }

    @Test
    fun `on Android 7_1 a toast whose window comes too late is let go, not a crash`() {
        // #480 and #489 (a ZTE 701ZT on 7.1.2): BadTokenException in Toast$TN.handleShow, Android's frames only. A toast's
        // window token lasts as long as the toast; a main thread busy past that hands the toast a dead one. Android 8 lets
        // it go by itself, 7.1 closes the app.
        val toaster = File(sources, "utils/Toaster.kt").readText()
        val show = toaster.substringAfter("fun show(context: Context, text: CharSequence?").substringBefore("toast.show()")
        assertTrue("guarded on 7.1 only", Regex("""SDK_INT == Build\.VERSION_CODES\.N_MR1\) SafeToast\.guard\(toast\)""").containsMatchIn(show))
        val add = toaster.substringAfter("override fun addView(").substringBefore("\n        }\n")
        assertTrue("the one failure is let go", "catch (e: WindowManager.BadTokenException)" in add)
        assertTrue("and nothing else", "catch (e: Exception)" !in add && "catch (e: Throwable)" !in add)
    }
}
