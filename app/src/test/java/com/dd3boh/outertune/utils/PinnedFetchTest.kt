/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * The played-together file's download (PinnedFetch, Unreleased.PLAYED_TOGETHER) against a server on this machine, never
 * the real release: it is fetched to a part file, carried on from where a cut left it, started over by a server that
 * sends the whole file again, refused when it is not the pinned file, and unpacked only into the pinned one.
 */
class PinnedFetchTest {
    /** A small HTTP server: one file, Range requests (unless [ranges] is false), and a cut after [cutAfter] bytes. */
    private class Server(val body: ByteArray, var ranges: Boolean = true, var cutAfter: Int = -1, var status: Int = 200) : AutoCloseable {
        private val socket = ServerSocket(0)
        val url = "http://127.0.0.1:${socket.localPort}/together.gz"
        val rangesAsked = ArrayList<String?>()

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) { answer(client) }
                }
            }
        }

        private fun answer(client: Socket) = client.use {
            val reader = client.getInputStream().bufferedReader()
            val lines = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            val range = lines.firstOrNull { it.startsWith("Range:", ignoreCase = true) }?.substringAfter(':')?.trim()
            synchronized(rangesAsked) { rangesAsked += range }
            val out = client.getOutputStream()
            if (status != 200) {
                out.write("HTTP/1.1 $status No\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                return@use
            }
            val from = if (ranges && range != null) range.removePrefix("bytes=").substringBefore('-').toInt() else 0
            val part = from > 0
            val head = if (part) "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $from-${body.size - 1}/${body.size}\r\n"
            else "HTTP/1.1 200 OK\r\n"
            out.write((head + "Content-Length: ${body.size - from}\r\nConnection: close\r\n\r\n").toByteArray())
            val send = if (cutAfter >= 0) minOf(body.size - from, cutAfter) else body.size - from
            out.write(body, from, send)
            out.flush()
        }

        override fun close() = socket.close()
    }

    private val dir: File = Files.createTempDirectory("pinned-fetch").toFile()
    private val client = OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build()

    @After
    fun tidy() {
        dir.deleteRecursively()
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun gz(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()

    private val content = Random(20261220).nextBytes(300_000)
    private val packed = gz(content)

    @Test
    fun `a whole download is checked and unpacked into place`() = Server(packed).use { server ->
        val part = File(dir, "f.gz.part")
        val seen = ArrayList<Long>()
        assertEquals(PinnedFetch.Outcome.DONE, PinnedFetch.fetch(client, server.url, part, packed.size.toLong(), sha(packed)) { seen += it })
        assertEquals(packed.size.toLong(), seen.last())
        val target = File(dir, "f")
        assertTrue(PinnedFetch.unpack(part, target, content.size.toLong(), sha(content)))
        assertTrue(content.contentEquals(target.readBytes()))
        assertFalse("the download is gone once unpacked", part.exists())
        assertEquals(listOf<String?>(null), server.rangesAsked)
    }

    @Test
    fun `a cut keeps what came, and the next try asks for the rest only`() = Server(packed, cutAfter = 100_000).use { server ->
        val part = File(dir, "f.gz.part")
        assertEquals(PinnedFetch.Outcome.CUT, PinnedFetch.fetch(client, server.url, part, packed.size.toLong(), sha(packed)))
        assertEquals(100_000L, part.length())
        server.cutAfter = -1
        assertEquals(PinnedFetch.Outcome.DONE, PinnedFetch.fetch(client, server.url, part, packed.size.toLong(), sha(packed)))
        assertEquals(listOf(null, "bytes=100000-"), server.rangesAsked)
        assertTrue(packed.contentEquals(part.readBytes()))
    }

    @Test
    fun `a server that sends the whole file again starts it over`() = Server(packed, ranges = false, cutAfter = 50_000).use { server ->
        val part = File(dir, "f.gz.part")
        assertEquals(PinnedFetch.Outcome.CUT, PinnedFetch.fetch(client, server.url, part, packed.size.toLong(), sha(packed)))
        server.cutAfter = -1
        assertEquals(PinnedFetch.Outcome.DONE, PinnedFetch.fetch(client, server.url, part, packed.size.toLong(), sha(packed)))
        assertTrue(packed.contentEquals(part.readBytes()))
    }

    @Test
    fun `a file that is not the pinned one is deleted, never kept`() = Server(packed).use { server ->
        val part = File(dir, "f.gz.part")
        assertEquals(PinnedFetch.Outcome.WRONG, PinnedFetch.fetch(client, server.url, part, packed.size.toLong(), sha(content)))
        assertFalse(part.exists())
        // Longer than pinned: not it either, and nothing of it stays.
        assertEquals(PinnedFetch.Outcome.WRONG, PinnedFetch.fetch(client, server.url, part, packed.size - 10L, sha(packed)))
        assertFalse(part.exists())
    }

    @Test
    fun `a refusal is told apart from a cut`() = Server(packed, status = 404).use { server ->
        val part = File(dir, "f.gz.part")
        assertEquals(PinnedFetch.Outcome.REFUSED, PinnedFetch.fetch(client, server.url, part, packed.size.toLong(), sha(packed)))
        assertEquals(PinnedFetch.Outcome.CUT, PinnedFetch.fetch(client, "http://127.0.0.1:1/none", part, packed.size.toLong(), sha(packed)))
    }

    @Test
    fun `a download that does not unpack to the pinned file puts nothing in place`() {
        val gzFile = File(dir, "f.gz.part").also { it.writeBytes(gz("not the lists".toByteArray())) }
        val target = File(dir, "f")
        assertFalse(PinnedFetch.unpack(gzFile, target, content.size.toLong(), sha(content)))
        assertFalse(target.exists())
        assertFalse(gzFile.exists())
        assertTrue(dir.listFiles()!!.isEmpty())
    }
}
