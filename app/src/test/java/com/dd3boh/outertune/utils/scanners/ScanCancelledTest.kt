/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils.scanners

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Cancel on the scanner's card in Settings, whichever scan is running: the card shows it for the scan at launch too, whose
 * state it reads. The scan then stops with a [ScannerAbortException], which is no Exception: each scan has to catch it by name.
 */
class ScanCancelledTest {
    private val src = File("src/main/java/com/dd3boh/outertune")

    /** What the scan started in [text] does when it is cancelled: its own catch, the last one before the scanner is let go. */
    private fun cancelled(text: String) = text.substringBefore("destroyScanner(SCANNER_OWNER_LM)")
        .substringAfterLast("catch (e: ScannerAbortException)")

    @Test
    fun `a scan stops this way only when it was cancelled`() {
        val scanner = File(src, "utils/scanners/LocalMediaScanner.kt").readText()
        val thrown = Regex("""throw ScannerAbortException\(""").findAll(scanner).count()
        assertTrue(thrown > 0)
        assertEquals(thrown, Regex("""if \(scannerRequestCancel\) \{[^}]*throw ScannerAbortException\(""").findAll(scanner).count())
    }

    @Test
    fun `the scan at launch, cancelled from the card, leaves the app open`() {
        // It caught Exception alone, and the cancel closed the app.
        val launch = File(src, "MainActivityUtils.kt").readText().substringAfter("LocalMediaScanner.getScanner(")
        val stopped = cancelled(launch)
        assertTrue("the catch is the artist linking's, not the scan's own", "catch (e: Exception)" in stopped)
        // Not announced as complete, nor as failed.
        assertTrue("scanFailed = true" in stopped.substringBefore("catch (e: Exception)"))
        assertFalse("R.string" in stopped.substringBefore("catch (e: Exception)"))
    }
}
