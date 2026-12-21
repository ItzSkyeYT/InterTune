/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.exoplayer.offline.Downloader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.TreeSet

/**
 * #496, 0.13.6, offline: "This song is marked as downloaded, but its file is missing or incomplete on this phone."
 *
 * A download stopped partway and taken up again with another stream drops the part it had. media3 went on from the
 * place it remembered, and the download ended as finished without its start. Now each try starts from what the phone
 * holds, nothing is read past a start that is gone, and a download with a part missing is not moved into the folder.
 */
class DownloadMissingStartTest {

    private val util = File("src/main/java/com/dd3boh/outertune/playback/DownloadUtil.kt").readText()

    /** A download of ten pieces that keeps its place from one try to the next, as media3's CacheWriter does. */
    private class KeepsItsPlace(private val held: MutableSet<Int>, private val read: (Int) -> Unit) : Downloader {
        private var next = 0
        var stops = 0

        override fun download(progressListener: Downloader.ProgressListener?) {
            while (next < PIECES) {
                if (next !in held) {
                    read(next)
                    held += next
                }
                next++
            }
        }

        override fun cancel() {
            stops++
        }

        override fun remove() = held.clear()
    }

    /** media3's own loop: the same downloader is tried again after a failure. */
    private fun downloadWith(downloader: Downloader, tries: Int = 6) {
        repeat(tries) {
            try {
                return downloader.download(null)
            } catch (_: IOException) {
            }
        }
        throw AssertionError("the download never ended")
    }

    /** The first three pieces are another stream's: the first read past them drops them and fails, as the resolver does. */
    private fun takenUpWithAnotherStream(held: MutableSet<Int>): (Int) -> Unit {
        var dropped = false
        return { piece ->
            if (!dropped && piece > 0) {
                dropped = true
                held.clear()
                throw DownloadStartsAgain("another stream's")
            }
        }
    }

    @Test
    fun `the premise, a downloader that keeps its place ends without the start`() {
        val held = mutableSetOf(0, 1, 2)
        downloadWith(KeepsItsPlace(held, takenUpWithAnotherStream(held)))
        assertEquals((3 until PIECES).toSet(), held)
    }

    @Test
    fun `with a fresh one for each try the song is downloaded whole`() {
        val held = mutableSetOf(0, 1, 2)
        val read = takenUpWithAnotherStream(held)
        downloadWith(FreshDownloader { KeepsItsPlace(held, read) })
        assertEquals((0 until PIECES).toSet(), held)
    }

    @Test
    fun `a stop reaches the try under way, and none starts after it`() {
        val made = mutableListOf<KeepsItsPlace>()
        val held = mutableSetOf<Int>()
        lateinit var fresh: FreshDownloader
        fresh = FreshDownloader {
            KeepsItsPlace(held) { piece ->
                if (piece == 4) {
                    fresh.cancel()
                    throw IOException("stopped")
                }
            }.also { made += it }
        }
        downloadWith(fresh)
        assertEquals("stopped once, and no second try made", listOf(1), made.map { it.stops })
        assertEquals("what it had stays for later", (0 until 4).toSet(), held)
    }

    @Test
    fun `a removal is media3's own`() {
        val held = mutableSetOf(0, 1)
        FreshDownloader { KeepsItsPlace(held) {} }.remove()
        assertTrue(held.isEmpty())
    }

    @Test
    fun `the download manager is given them, made as media3 makes its own`() {
        val made = util.substringAfter("val downloadManager: DownloadManager =").substringBefore(").apply {")
        assertTrue(made, "DefaultDownloadIndex(databaseProvider)" in made)
        assertTrue(made, "FreshDownloader.Factory(" in made)
        assertTrue(made, "DefaultDownloaderFactory(" in made)
        assertTrue(made, "CacheDataSource.Factory().setCache(downloadCache).setUpstreamDataSourceFactory(" in made)
    }

    @Test
    fun `nothing is read past a start that is gone, before anything else is asked`() {
        val resolver = util.substringAfter("private val dataSourceFactory = ResolvingDataSource.Factory(").substringBefore("val downloadNotificationHelper")
        val guard = resolver.indexOf("if (dataSpec.position > 0L && !downloadCache.isCached(mediaId, 0L, dataSpec.position)) {")
        assertTrue(guard in 0 until resolver.indexOf("val (asked, playing) = qualitiesNow()"))
        assertTrue(resolver.substring(guard).substringAfter("{").trimStart().startsWith("throw DownloadStartsAgain("))
    }

    /** A cache holding [spans] of "song" (each from, to), its length recorded as [length] or not at all. */
    private fun cache(length: Long?, vararg spans: LongRange): Cache {
        val held = spans.mapTo(TreeSet<CacheSpan>()) { CacheSpan("song", it.first, it.last - it.first) }
        val metadata = object : ContentMetadata {
            override fun get(key: String, defaultValue: ByteArray?): ByteArray? = defaultValue
            override fun get(key: String, defaultValue: String?): String? = defaultValue
            override fun get(key: String, defaultValue: Long): Long =
                if (key == ContentMetadata.KEY_CONTENT_LENGTH && length != null) length else defaultValue
            override fun contains(key: String): Boolean = key == ContentMetadata.KEY_CONTENT_LENGTH && length != null
        }
        return Proxy.newProxyInstance(Cache::class.java.classLoader, arrayOf(Cache::class.java)) { _, method, _ ->
            when (method.name) {
                "getCachedSpans" -> held
                "getContentMetadata" -> metadata
                else -> throw AssertionError("not asked for: ${method.name}")
            }
        } as Cache
    }

    @Test
    fun `a download with something missing is known, and one that is whole is never taken for it`() {
        assertFalse(cache(900, 0L..500L, 500L..900L).missesPart("song"))
        assertTrue("its start", cache(900, 500L..900L).missesPart("song"))
        assertTrue("a piece in the middle", cache(900, 0L..300L, 500L..900L).missesPart("song"))
        assertTrue("its end", cache(900, 0L..500L).missesPart("song"))
        assertTrue("all of it", cache(null).missesPart("song"))
        assertFalse("no length recorded: nothing proves that its end is missing", cache(null, 0L..500L).missesPart("song"))
    }

    @Test
    fun `a download with something missing does not go into the folder, and its copy in the app stays`() {
        val migrate = util.substringAfter("suspend fun migrateDownloads(").substringBefore("private suspend fun saveSongFile(")
        val skip = migrate.indexOf("if (downloadCache.missesPart(s.key)) {")
        assertTrue(skip in 0 until migrate.indexOf("openFromCache(downloadCache, s.key)"))
        val skipped = migrate.substring(skip).substringBefore("\n                }\n")
        assertTrue(skipped, "return@forEach" in skipped)
        assertFalse(skipped, "removeResource" in skipped || "removeDownload" in skipped)
    }

    @Test
    fun `a finished download with something missing is not counted as downloaded by any scan, and nothing of it is deleted`() {
        val rescan = util.substringAfter("private suspend fun rescanDownloadsLocked()").substringBefore("suspend fun scanDownloads()")
        val passed = rescan.indexOf("if (download.state == Download.STATE_COMPLETED && partMissing(download.request.id)) {")
        assertTrue("before media3's index keeps the song", passed in 0 until rescan.indexOf("missingFiles.removeIf { it.id == download.request.id }"))
        assertTrue("its own file in a folder is still looked at before it goes", passed < rescan.indexOf("localMgr.lookAgain("))
        val scan = util.substringAfter("private suspend fun scanDownloadsLocked()").substringBefore("companion object")
        assertTrue("?.takeUnless { partMissing(download.request.id) }" in scan)
        for (part in listOf(rescan, scan)) assertFalse("removeResource(" in part || "removeDownload(" in part)
    }

    @Test
    fun `a download cache that did not open calls nothing missing`() {
        assertTrue("private fun partMissing(id: String): Boolean = insideOpens && downloadCache.missesPart(id)" in util)
        assertTrue("private val insideOpens by lazy { runCatching { downloadCache.checkInitialization() }.isSuccess }" in util)
    }

    private companion object {
        const val PIECES = 10
    }
}
