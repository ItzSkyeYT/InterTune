/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import android.content.Context
import com.dd3boh.outertune.models.MediaMetadata
import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The order the providers are asked in, when the lookup stops, and what it waits for. */
class LyricsLookupTest {

    private val query = LyricsQuery(id = "x", title = "Song", artists = listOf("A"), duration = 200)

    private class Fake(
        override val name: String,
        override val offersSynced: Boolean = true,
        override val linesHeldBack: Boolean = false,
        val answer: suspend () -> Result<String>,
    ) : LyricsProvider {
        var calls = 0
        override fun isEnabled(context: Context) = true
        override suspend fun getLyrics(query: LyricsQuery): Result<String> {
            calls++
            return answer()
        }
    }

    private fun failing(name: String) = Fake(name) { Result.failure(IllegalStateException("Lyrics unavailable")) }

    @Test
    fun `every provider is tried until one has synced lyrics`() = runBlocking {
        val a = failing("a"); val b = failing("b")
        val c = Fake("c") { Result.success("[00:01.00]found") }
        val d = Fake("d") { Result.success("[00:01.00]never asked") }
        val failures = mutableListOf<String>()
        val found = LyricsLookup.firstFound(listOf(a, b, c, d), query) { p, _ -> failures += p.name }
        assertEquals("[00:01.00]found", found.lyrics)
        assertTrue(found.answered)
        assertEquals(listOf("a", "b"), failures)
        assertEquals(0, d.calls)
    }

    @Test
    fun `an answer that cannot be read is skipped for the next source, never kept`() = runBlocking {
        val a = Fake("a") { Result.success("<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><p begin=\"later\">x</p></body></tt>") }
        val b = Fake("b") { Result.success("[00:01.00]found") }
        val failures = mutableListOf<String>()
        val found = LyricsLookup.firstFound(listOf(a, b), query, readable = { !it.startsWith("<tt") }) { p, _ -> failures += p.name }
        assertEquals("[00:01.00]found", found.lyrics)
        assertEquals(listOf("a"), failures)
    }

    @Test
    fun `plain words do not stop the search for synced ones`() = runBlocking {
        val a = Fake("a") { Result.success("plain words") }
        val b = Fake("b") { Result.success("[00:01.00]timed") }
        assertEquals("[00:01.00]timed", LyricsLookup.firstFound(listOf(a, b), query) { _, _ -> }.lyrics)
    }

    @Test
    fun `held-back lines come after every later source's timing, but before plain words`() = runBlocking {
        // PATRÃO NO COMANDO by SCHWVFTY (19 Dec 2026): Better Lyrics had plain lines, NetEase the song timed by line.
        val plain = Fake("Better Lyrics") { Result.success("plain words") }
        val held = Fake("NetEase", linesHeldBack = true) { Result.success("[00:00.489]held back lines") }
        val none = failing("LRCLIB")
        assertEquals("[00:00.489]held back lines", LyricsLookup.firstFound(listOf(plain, held, none), query) { _, _ -> }.lyrics)
        assertEquals("the sources after it are still asked", 1, none.calls)

        val later = Fake("LRCLIB") { Result.success("[00:01.00]later timing") }
        assertEquals("[00:01.00]later timing", LyricsLookup.firstFound(listOf(plain, held, later), query) { _, _ -> }.lyrics)

        val plainOnly = Fake("YouTube Music", offersSynced = false) { Result.success("other plain words") }
        assertEquals("[00:00.489]held back lines", LyricsLookup.firstFound(listOf(held, plainOnly), query) { _, _ -> }.lyrics)
        assertEquals("a plain-only source is not asked once held-back lines are in hand", 0, plainOnly.calls)
    }

    @Test
    fun `words timed one by one from a source that holds its lines back are taken at once`() = runBlocking {
        val ttml = "<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div><p begin=\"00:01.000\" end=\"00:02.000\">x</p></div></body></tt>"
        val held = Fake("NetEase", linesHeldBack = true) { Result.success(ttml) }
        val later = Fake("LRCLIB") { Result.success("[00:01.00]later timing") }
        assertEquals(ttml, LyricsLookup.firstFound(listOf(held, later), query) { _, _ -> }.lyrics)
        assertEquals(0, later.calls)
    }

    @Test
    fun `plain words are kept when nobody has synced ones, and a plain-only provider is not asked again`() = runBlocking {
        val a = Fake("a") { Result.success("plain words") }
        val b = failing("b")
        val c = Fake("c", offersSynced = false) { Result.success("other plain words") }
        assertEquals("plain words", LyricsLookup.firstFound(listOf(a, b, c), query) { _, _ -> }.lyrics)
        assertEquals(1, b.calls)
        assertEquals(0, c.calls)
    }

    @Test
    fun `nothing anywhere is null, with each failure reported once`() = runBlocking {
        val providers = listOf(failing("a"), failing("b"), Fake("c") { Result.success("  ") })
        val failures = mutableListOf<String>()
        val outcome = LyricsLookup.firstFound(providers, query) { p, _ -> failures += p.name }
        assertNull(outcome.lyrics)
        assertEquals(listOf("a", "b", "c"), failures)
    }

    /**
     * Every provider unreachable: nobody actually said "no lyrics for this song", so the caller
     * must not remember that as the answer. A network failure is the IOException family, and
     * UnknownHostException, from no DNS, is one of its subclasses.
     */
    @Test
    fun `every provider unreachable is not answered`() = runBlocking {
        val a = Fake("a") { Result.failure(IOException("no route to host")) }
        val b = Fake("b") { Result.failure(UnknownHostException("lrclib.net")) }
        val outcome = LyricsLookup.firstFound(listOf(a, b), query) { _, _ -> }
        assertNull(outcome.lyrics)
        assertFalse(outcome.answered)
    }

    /** One provider actually answering is enough, even while another is merely unreachable. */
    @Test
    fun `one real answer counts, even if another provider was only unreachable`() = runBlocking {
        val a = Fake("a") { Result.failure(IOException("offline")) }
        val b = Fake("b") { Result.success("") }
        val outcome = LyricsLookup.firstFound(listOf(a, b), query) { _, _ -> }
        assertNull(outcome.lyrics)
        assertTrue(outcome.answered)
    }

    /** A failure that is not a network problem is still a real answer. */
    @Test
    fun `a non-network failure still counts as answered`() = runBlocking {
        val outcome = LyricsLookup.firstFound(listOf(failing("a")), query) { _, _ -> }
        assertNull(outcome.lyrics)
        assertTrue(outcome.answered)
    }

    /**
     * KuGou skipping itself, with no length to check its timings against, is no more an answer
     * than a network failure is: it made no request either. Only KuGou fails that way; the others
     * fail with an IOException when there is no connection.
     */
    @Test
    fun `KuGou's no-length precondition is not answered, same as a network failure`() = runBlocking {
        val a = Fake("a") { Result.failure(IOException("offline")) }
        val offline = LyricsQuery(id = "x", title = "Song", artists = listOf("A"), duration = -1)
        val outcome = LyricsLookup.firstFound(listOf(a, KuGouLyricsProvider), offline) { _, _ -> }
        assertNull(outcome.lyrics)
        assertFalse(outcome.answered)
    }

    @Test
    fun `a provider that throws is a failure, not the end of the lookup`() = runBlocking {
        val a = Fake("a") { throw IllegalStateException("boom") }
        val b = Fake("b") { Result.success("[00:01.00]found") }
        assertEquals("[00:01.00]found", LyricsLookup.firstFound(listOf(a, b), query) { _, _ -> }.lyrics)
    }

    @Test
    fun `a cancelled lookup stops, instead of reporting every later provider as a failure`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        // Like the real providers, it wraps its request in runCatching, which also catches the
        // cancellation and hands it back as a failure.
        val a = Fake("a") { runCatching { started.complete(Unit); never.await(); "unreachable" } }
        val b = Fake("b") { Result.success("[00:01.00]should not be asked") }
        val failures = mutableListOf<String>()
        val lookup = async(Dispatchers.Default) { LyricsLookup.firstFound(listOf(a, b), query) { p, _ -> failures += p.name } }
        started.await()
        lookup.cancel()
        val outcome = runCatching { lookup.await() }
        assertTrue(outcome.exceptionOrNull() is CancellationException)
        yield()
        assertEquals(0, b.calls)
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun `a length the player has is used at once`() = runBlocking {
        assertEquals(230, LyricsLookup.awaitLength(230, flow { fail("the database was asked") }, waitMs = 1_000))
    }

    @Test
    fun `a song tapped in search waits for the length the stream brings`() = runBlocking {
        // The row starts at -1 and recoverSong writes the real length once the stream is resolved.
        val lengths = flow { emit(-1); delay(30); emit(0); delay(30); emit(230); awaitCancellation() }
        assertEquals(230, LyricsLookup.awaitLength(-1, lengths, waitMs = 5_000))
    }

    @Test
    fun `no length within the wait is -1, and so is a source that ends without one`() = runBlocking {
        val start = System.nanoTime()
        assertEquals(-1, LyricsLookup.awaitLength(-1, flow { emit(-1); awaitCancellation() }, waitMs = 100))
        assertTrue((System.nanoTime() - start) / 1_000_000 >= 100)
        assertEquals(-1, LyricsLookup.awaitLength(-1, flowOf(-1, 0), waitMs = 5_000))
    }

    @Test
    fun `a second copy of the song playing does not restart its lookup`() = runBlocking {
        fun song(id: String) = MediaMetadata(id = id, title = id, artists = emptyList(), duration = 200, genre = null)
        val first = song("a")
        val copy = song("a")
        // The random field every MediaMetadata carries makes them unequal, as a rebuilt queue's copy is.
        assertNotEquals(first, copy)

        val metadata = MutableStateFlow<MediaMetadata?>(first)
        val seen = Channel<MediaMetadata?>(Channel.UNLIMITED)
        val results = Channel<String>(Channel.UNLIMITED)
        val started = mutableListOf<String>()
        val cancelled = mutableListOf<String>()
        val release = CompletableDeferred<Unit>()
        val collector = launch {
            LyricsLookup.bySong(metadata.onEach { seen.send(it) }) { song ->
                started += song.id
                try {
                    if (song.id == "a") release.await()
                } catch (e: CancellationException) {
                    cancelled += song.id
                    throw e
                }
                "lyrics of ${song.id}"
            }.collect { results.send(it) }
        }
        assertEquals(first, seen.receive())
        metadata.value = copy
        assertEquals(copy, seen.receive())
        yield()
        release.complete(Unit)
        assertEquals("lyrics of a", results.receive())
        metadata.value = song("b")
        assertEquals("lyrics of b", results.receive())
        collector.cancel()

        assertEquals(listOf("a", "b"), started)
        assertEquals(emptyList<String>(), cancelled)
    }
}
