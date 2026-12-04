/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * A download that fails says why in the log (failedLine). Until 4 Dec 2026 a failure left only "Invalid download state
 * for <id>. Removing download": #355's report (a signed-in download at max quality) could not say whether YouTube
 * refused the address, the connection dropped or the file could not be written.
 */
class DownloadFailedLineTest {
    /** Only carried by the exception, never read; made without its constructor, as in RecoveryTest. */
    private val spec: DataSpec = run {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, DataSpec::class.java) as DataSpec
    }

    @Test
    fun `a refused address says how far the download got and YouTube's code`() {
        val refused = HttpDataSource.InvalidResponseCodeException(403, "Forbidden", null, emptyMap(), spec, ByteArray(0))
        val line = failedLine("iHwmtVbIwTE", 1_200_000L, 5_460_000L, IOException("the download stopped", refused))
        assertTrue(line, line.startsWith("Download of iHwmtVbIwTE failed after 1.20 MB of 5.46 MB, HTTP 403: "))
        assertTrue(line, "IOException: the download stopped" in line)
        assertTrue(line, "InvalidResponseCodeException" in line)
    }

    @Test
    fun `a stream address in a message never reaches the log`() {
        val line = failedLine(
            "iHwmtVbIwTE", 0L, -1L,
            IOException("Unable to connect to https://rr5---sn-abc.googlevideo.com/videoplayback?expire=1&pot=SECRETTOKEN&sig=XYZ"),
        )
        assertFalse(line, "googlevideo" in line)
        assertFalse(line, "SECRETTOKEN" in line)
        assertTrue(line, "Unable to connect to <an address>" in line)
        assertTrue(line, line.startsWith("Download of iHwmtVbIwTE failed after nothing: "))
    }

    @Test
    fun `a failure with no exception says so`() {
        assertEquals("Download of abc failed after nothing: no reason given", failedLine("abc", 0L, 0L, null))
    }

    @Test
    fun `a cause that is its own cause, or a very long chain, ends`() {
        val selfish = object : IOException("again") {
            override val cause: Throwable get() = this
        }
        val line = failedLine("abc", 10L, 20L, selfish)
        assertTrue(line, line.endsWith(": again"))
        var deep: Throwable = IOException("bottom")
        repeat(20) { deep = IOException("level $it", deep) }
        assertTrue(failedLine("abc", 0L, 0L, deep).split(" <- ").size <= 6)
    }

    @Test
    fun `the download listener writes it when a download fails, beside the report's trail`() {
        val util = File("src/main/java/com/dd3boh/outertune/playback/DownloadUtil.kt").readText()
        assertTrue(util, "if (download.state == Download.STATE_FAILED) ReportTrail.thisRun.downloadFailed()" in util)
        assertTrue(
            "if (download.state == Download.STATE_FAILED) Log.w(TAG, failedLine(download.request.id, download.bytesDownloaded, download.contentLength, finalException))" in util,
        )
    }
}
