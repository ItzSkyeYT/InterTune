/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #424 (a Galaxy A56 on Android 17, 0.13.1): Android started the listening service but refused it
 * the front, the app being in the background by then, and the refusal closed the app. Now the
 * refusal is caught and the listen stops, as a stop by hand does.
 */
class ListenRefusedTheFrontTest {
    private val service = File("src/main/java/com/dd3boh/outertune/recognition/RecognitionService.kt").readText()

    @Test
    fun `every call to startForeground is inside the try that catches the refusal`() {
        val start = service.substringAfter("override fun onStartCommand(").substringBefore("\n    }\n")
        val tryAt = start.indexOf("try {")
        val catchAt = start.indexOf("} catch (e: IllegalStateException) {")
        assertTrue("no try around startForeground", tryAt >= 0 && catchAt > tryAt)
        assertEquals(2, Regex("""startForeground\(""").findAll(start).count())
        Regex("""startForeground\(""").findAll(start).forEach {
            assertTrue("a startForeground outside the try", it.range.first in tryAt..catchAt)
        }
        assertTrue("} catch (e: SecurityException) {" in start)
        assertEquals(2, Regex("""return refused\(e, intent\)""").findAll(start).count())
    }

    @Test
    fun `a refusal stops the listen and the service, and is not restarted`() {
        val refused = service.substringAfter("private fun refused(").substringBefore("\n    }\n")
        assertTrue("engine.stop()" in refused)
        assertTrue("stopSelf()" in refused)
        assertTrue("return START_NOT_STICKY" in refused)
        // No "found nothing" notification for a listen that never started.
        assertTrue("answered = true" in refused)
    }
}
