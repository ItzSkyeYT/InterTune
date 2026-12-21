/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * #355, 0.13.1: "Some songs are refusing to download no matter what. seems to fix itself when relaunching app".
 *
 * The report's log has the song resolved once, its address refused, and the download given up 12 s later with no other
 * address asked for: media3's five more tries, and every Download tapped after them, were handed the one the download
 * remembered for six hours. The player lets go of an address it failed on (StreamAddresses); downloads do now.
 */
class DownloadRefusedAddressTest {

    private val util = File("src/main/java/com/dd3boh/outertune/playback/DownloadUtil.kt").readText()
    private val failed = util.substringAfter("private fun readFailed(id: String?, error: IOException) {").substringBefore("\n    }\n")

    private class Fails(private val error: IOException) : DataSource {
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long = throw error
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = throw error
        override fun getUri(): Uri? = null
        override fun close() = Unit
    }

    @Test
    fun `a failed read is told once and goes on as it was`() {
        val error = IOException("reset")
        val told = mutableListOf<IOException>()
        val reads = ReadsTold(Fails(error)) { _, e -> told += e }
        try {
            reads.read(ByteArray(1), 0, 1)
            fail("the failure was swallowed")
        } catch (e: IOException) {
            assertSame(error, e)
        }
        assertEquals(listOf(error), told)
    }

    @Test
    fun `every download's reads are told of, under its cache, so that an address is judged and not the phone's own files`() {
        val made = util.substringAfter("val downloadManager: DownloadManager =").substringBefore(").apply {")
        assertTrue(made, ".setCache(downloadCache).setUpstreamDataSourceFactory(ReadsTold.Factory(dataSourceFactory, ::readFailed))" in made)
    }

    @Test
    fun `an address at fault goes, its client is asked last, and the next try finds none kept`() {
        val judged = failed.indexOf("if (failedReads.decide(id, error, now, online) != Recovery.Decision.CHANGE_ROUTE) return")
        val gone = failed.indexOf("songUrlCache.remove(id)")
        assertTrue(failed, judged in 0 until gone)
        assertTrue(failed, "downloadRoutes.mark(id, kept.third, now)" in failed)
        // The walk of the next try is told which clients to ask last.
        assertTrue("runBlocking(Dispatchers.IO + wishOf(mediaId, dataSpec.position))" in util)
        assertTrue("avoid = downloadRoutes.avoid(id, SystemClock.elapsedRealtime())" in util)
    }

    @Test
    fun `new addresses are counted, and a song starting again is no address's fault`() {
        assertTrue(failed, failed.indexOf("if (newAddresses.take(id, now) == null) return") in 0 until failed.indexOf("songUrlCache.remove(id)"))
        assertTrue(failed, failed.trimStart().startsWith("if (id == null || error is DownloadStartsAgain) return"))
        val budget = Recovery.Budget()
        assertEquals(listOf<Int?>(1, 2, 3, null), List(4) { budget.take("song", now = 1_000L * it) })
    }

    @Test
    fun `a download that failed leaves no address behind for the next Download`() {
        val last = util.substringAfter("if (download.state == Download.STATE_FAILED) {\n                        runCatching { downloadManager.removeDownload(")
            .substringBefore("\n                    }\n")
        assertTrue(last, "songUrlCache.remove(download.request.id)" in last)
    }

    @Test
    fun `a stand-in's client is not blamed for the song's`() {
        assertTrue("streamed.client.takeIf { played.from == mediaId }," in util)
    }

    @Test
    fun `the log says why without the address`() {
        val line = failed.lines().single { "Log.i(" in it }
        assertTrue(line, "\$why" in line)
        assertFalse(line, "kept" in line || "error" in line)
    }
}
