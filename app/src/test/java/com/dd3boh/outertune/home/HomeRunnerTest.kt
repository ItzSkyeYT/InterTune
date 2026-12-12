/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home's one run (HomeRunner, Unreleased.HOME_PIPELINE, step 1 of HOME-PATHS.md's "one pipeline"): the kept copies
 * first, every source at once, a shelf that needs others after exactly those, an older ask's answer never over a newer
 * one, today's swap rule, a failure kept to its shelf, and one "done" for the shelves on screen.
 *
 * One thread, the test's: each shelf's ask waits until the test answers it, so what overlaps and what waits is told by
 * the order things happen in, never by a clock.
 */
class HomeRunnerTest {

    /** What the shelves did, in order: "A asked", "A answered", "A cancelled". */
    private val log = mutableListOf<String>()

    /** A shelf of cards whose every ask waits until the test answers it. */
    private inner class Fake(
        name: String,
        private val keptCopy: List<String>? = null,
        override val dependsOn: Set<ShelfKey<*>> = emptySet(),
        override val waitsOn: Set<ShelfKey<*>> = emptySet(),
        private val answersTo: (Trigger) -> Boolean = { true },
        /** Holds the kept copy back until the test opens it, as a slow disk would. */
        private val keptRead: CompletableDeferred<Unit>? = null,
        /** Goes on once cancelled and answers anyway, as a request nothing can call back. */
        private val stubborn: Boolean = false,
        /** Cards added after the ones on screen move nothing, as a page of the feed scrolled in. */
        private val grows: Boolean = false,
        override val key: ShelfKey<List<String>> = ShelfKey(name),
    ) : Shelf<List<String>> {
        override fun extends(shown: List<String>, next: List<String>) =
            grows && next.size > shown.size && next.subList(0, shown.size) == shown

        val asks = mutableListOf<CompletableDeferred<List<String>>>()
        val inputs = mutableListOf<ShelfInput>()

        /** Everything it was given to keep, on screen or for the next start. */
        val keeps = mutableListOf<List<String>>()

        override suspend fun kept(): List<String>? {
            keptRead?.await()
            return keptCopy
        }

        override suspend fun fetch(input: ShelfInput): List<String> {
            val gate = CompletableDeferred<List<String>>()
            asks += gate
            inputs += input
            log += "$key asked"
            try {
                val cards = if (stubborn) withContext(NonCancellable) { gate.await() } else gate.await()
                log += "$key answered"
                return cards
            } catch (e: CancellationException) {
                log += "$key cancelled"
                throw e
            }
        }

        override fun answers(trigger: Trigger) = answersTo(trigger)

        override suspend fun keep(shown: List<String>) {
            keeps += shown
        }

        fun answer(vararg cards: String) {
            asks.last().complete(cards.toList())
        }

        fun fail() {
            asks.last().completeExceptionally(IllegalStateException("no network"))
        }
    }

    private fun test(block: suspend (CoroutineScope) -> Unit): Unit = runBlocking {
        // Home's scope: its own job, ended at the close of each test.
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            block(scope)
        } finally {
            scope.cancel()
        }
    }

    /** Lets every coroutine that can go on do so, on the test's one thread. */
    private suspend fun settle() = repeat(50) { yield() }

    private fun runner(
        scope: CoroutineScope,
        vararg shelves: Shelf<*>,
        held: MutableStateFlow<Boolean> = MutableStateFlow(false),
        keptStaysForVisit: Boolean = false,
        tidy: ShelfTidy = ShelfTidy.NONE,
        failures: MutableList<String> = mutableListOf(),
    ) = HomeRunner(scope, shelves.toList(), tidy, held, keptStaysForVisit) { key, e -> failures += "$key: ${e.message}" }

    private fun shown(vararg cards: String) = ShelfState(shown = cards.toList(), kept = false, loading = false, failed = false)

    @Test
    fun `every kept copy is on screen at once, before any source has answered`() = test { scope ->
        val picks = Fake("Quick picks", keptCopy = listOf("p0"))
        val discover = Fake("Discover", keptCopy = listOf("d0"))
        val forgotten = Fake("Forgotten favourites")
        val home = runner(scope, picks, discover, forgotten)
        home.run(Trigger.START)
        settle()
        assertEquals(listOf("Quick picks asked", "Discover asked", "Forgotten favourites asked"), log)
        assertEquals(ShelfState(shown = listOf("p0"), kept = true, loading = true, failed = false), home.state(picks.key).value)
        assertEquals(ShelfState(shown = listOf("d0"), kept = true, loading = true, failed = false), home.state(discover.key).value)
        // No kept copy: the skeleton, until its answer.
        assertEquals(ShelfState<List<String>>(shown = null, kept = false, loading = true, failed = false), home.state(forgotten.key).value)
        discover.answer("d1")
        settle()
        assertEquals(shown("d1"), home.state(discover.key).value)
        assertEquals(ShelfState(shown = listOf("p0"), kept = true, loading = true, failed = false), home.state(picks.key).value)
    }

    @Test
    fun `a kept copy read after the answer never goes over it`() = test { scope ->
        val disk = CompletableDeferred<Unit>()
        val picks = Fake("Quick picks", keptCopy = listOf("old"), keptRead = disk)
        val home = runner(scope, picks)
        home.run(Trigger.START)
        settle()
        picks.answer("new")
        settle()
        disk.complete(Unit)
        settle()
        assertEquals(shown("new"), home.state(picks.key).value)
    }

    @Test
    fun `independent sources are all asked at once, and each shelf takes its own answer as it comes`() = test { scope ->
        val picks = Fake("Quick picks")
        val playlists = Fake("Your playlists")
        val explore = Fake("Explore")
        val home = runner(scope, picks, playlists, explore)
        home.run(Trigger.START)
        settle()
        // All three in flight together: none waits for another.
        assertEquals(listOf("Quick picks asked", "Your playlists asked", "Explore asked"), log)
        explore.answer("e1")
        settle()
        assertEquals(shown("e1"), home.state(explore.key).value)
        assertTrue(home.state(picks.key).value.loading && home.state(playlists.key).value.loading)
        picks.answer("p1")
        playlists.answer("y1")
        settle()
        assertEquals(shown("p1"), home.state(picks.key).value)
        assertEquals(shown("y1"), home.state(playlists.key).value)
    }

    @Test
    fun `every ask is a child of Home's scope and ends with it`() = test { scope ->
        val feed = Fake("Feed")
        val rows = Fake("Feed rows", dependsOn = setOf(feed.key))
        val home = runner(scope, feed, rows)
        home.run(Trigger.START)
        settle()
        scope.cancel()
        settle()
        assertEquals(listOf("Feed asked", "Feed cancelled"), log)
    }

    @Test
    fun `a shelf that depends on others starts as soon as exactly those have answered`() = test { scope ->
        val feed = Fake("Feed")
        val engine = Fake("Engine")
        // YouTube's Quick picks needs the feed's first answer; Try both, the engine's row and YouTube's shelf.
        val ytPicks = Fake("YouTube's picks", dependsOn = setOf(feed.key))
        val tryBoth = Fake("Try both", dependsOn = setOf(engine.key, ytPicks.key))
        // In Home's order, not in the order they depend on each other.
        val home = runner(scope, tryBoth, ytPicks, feed, engine)
        home.run(Trigger.START)
        settle()
        assertEquals(setOf("Feed asked", "Engine asked"), log.toSet())
        feed.answer("f1")
        settle()
        // Asked with the feed's answer while the engine is still building: it waits for the feed and nothing else.
        assertEquals(listOf("Feed answered", "YouTube's picks asked"), log.drop(2))
        assertEquals(listOf("f1"), ytPicks.inputs.single()[feed.key])
        ytPicks.answer("y1")
        settle()
        assertFalse("Try both was asked before the engine answered", "Try both asked" in log)
        engine.answer("e1")
        settle()
        assertEquals("Try both asked", log.last())
        val input = tryBoth.inputs.single()
        assertEquals(listOf("e1"), input[engine.key])
        assertEquals(listOf("y1"), input[ytPicks.key])
        // Only what it said it needs.
        assertThrows(IllegalArgumentException::class.java) { input[feed.key] }
        assertEquals(Trigger.START, input.trigger)
    }

    @Test
    fun `a newer trigger cancels the older ask, and an old answer that still comes never lands after the new one`() = test { scope ->
        val picks = Fake("Quick picks", keptCopy = listOf("kept"), stubborn = true)
        val rows = Fake("Rows")
        val home = runner(scope, picks, rows)
        home.run(Trigger.START)
        settle()
        home.run(Trigger.PULL)
        settle()
        // The start's rows are called back; its Quick picks request cannot be, and goes on.
        assertTrue("Rows cancelled" in log)
        assertFalse("Quick picks cancelled" in log)
        assertEquals(2, picks.asks.size)
        assertEquals(2, rows.asks.size)
        assertTrue(picks.inputs.last().trigger.fresh)
        picks.asks[1].complete(listOf("new"))
        settle()
        assertEquals(shown("new"), home.state(picks.key).value)
        picks.asks[0].complete(listOf("old"))
        settle()
        assertEquals("the start's request answered all the same", 2, log.count { it == "Quick picks answered" })
        assertEquals(shown("new"), home.state(picks.key).value)
        assertEquals("the old answer was kept for the next start", listOf(listOf("new")), picks.keeps)
    }

    @Test
    fun `an old answer that comes before the new one is dropped too, and the shelf stays loading`() = test { scope ->
        val picks = Fake("Quick picks", keptCopy = listOf("kept"), stubborn = true)
        val home = runner(scope, picks)
        home.run(Trigger.START)
        settle()
        home.run(Trigger.PULL)
        settle()
        picks.asks[0].complete(listOf("old"))
        settle()
        assertEquals(ShelfState(shown = listOf("kept"), kept = true, loading = true, failed = false), home.state(picks.key).value)
        assertFalse(home.done.value)
        picks.asks[1].complete(listOf("new"))
        settle()
        assertEquals(shown("new"), home.state(picks.key).value)
        assertTrue(home.done.value)
    }

    @Test
    fun `a mood chip asks again only the shelves that answer it and those depending on them, and leaves the rest going`() = test { scope ->
        val picks = Fake("Quick picks", answersTo = { it.why != Trigger.Why.CHIP })
        val feed = Fake("Feed")
        val rows = Fake("Feed rows", dependsOn = setOf(feed.key), answersTo = { it.why == Trigger.Why.START })
        val home = runner(scope, picks, feed, rows)
        home.run(Trigger.START)
        settle()
        feed.answer("f1")
        settle()
        rows.answer("r1")
        settle()
        home.run(Trigger.chip("energize"))
        settle()
        // The start's Quick picks is still building and is left to; the feed is asked again for the chip, its rows after it.
        assertEquals(1, picks.asks.size)
        assertFalse("Quick picks cancelled" in log)
        assertEquals(2, feed.asks.size)
        assertEquals("energize", feed.inputs.last().trigger.chip)
        assertEquals(1, rows.asks.size)
        assertTrue(home.state(rows.key).value.loading)
        feed.answer("f2")
        settle()
        assertEquals(2, rows.asks.size)
        assertEquals(listOf("f2"), rows.inputs.last()[feed.key])
        rows.answer("r2")
        settle()
        assertEquals(shown("r2"), home.state(rows.key).value)
        // And the start's Quick picks lands when it comes.
        picks.answer("p1")
        settle()
        assertEquals(shown("p1"), home.state(picks.key).value)
    }

    @Test
    fun `the same cards go on screen at once, even under a finger`() = test { scope ->
        val finger = MutableStateFlow(true)
        val picks = Fake("Quick picks", keptCopy = listOf("a", "b"))
        val home = runner(scope, picks, held = finger)
        home.run(Trigger.START)
        settle()
        picks.answer("a", "b")
        settle()
        assertEquals(shown("a", "b"), home.state(picks.key).value)
        assertTrue(home.done.value)
    }

    @Test
    fun `different cards wait for no finger on Home, and an empty place takes its answer at once`() = test { scope ->
        val finger = MutableStateFlow(true)
        val picks = Fake("Quick picks", keptCopy = listOf("a", "b"))
        val discover = Fake("Discover")
        val home = runner(scope, picks, discover, held = finger)
        home.run(Trigger.START)
        settle()
        discover.answer("x")
        settle()
        assertEquals(shown("x"), home.state(discover.key).value)
        picks.answer("c", "d")
        settle()
        assertEquals(ShelfState(shown = listOf("a", "b"), kept = true, loading = true, failed = false), home.state(picks.key).value)
        assertFalse("done while a row waits to go on screen", home.done.value)
        finger.value = false
        settle()
        assertEquals(shown("c", "d"), home.state(picks.key).value)
        assertTrue(home.done.value)
        // An answer over an answer waits the same way; the same cards still go at once.
        finger.value = true
        home.run(Trigger.PULL)
        settle()
        picks.answer("e")
        discover.answer("x")
        settle()
        assertEquals(ShelfState(shown = listOf("c", "d"), kept = false, loading = true, failed = false), home.state(picks.key).value)
        assertEquals(shown("x"), home.state(discover.key).value)
        finger.value = false
        settle()
        assertEquals(shown("e"), home.state(picks.key).value)
    }

    @Test
    fun `with his pick, a kept copy stays for the visit and an answer that came by itself is kept for the next start`() = test { scope ->
        assertFalse(Trigger.START.asked || Trigger.RETURN.asked)
        assertTrue(Trigger.PULL.asked && Trigger.chip(null).asked && Trigger.change(fresh = false).asked)
        val picks = Fake("Quick picks", keptCopy = listOf("k"))
        val discover = Fake("Discover")
        val home = runner(scope, picks, discover, keptStaysForVisit = true)
        home.run(Trigger.START)
        settle()
        picks.answer("n1")
        discover.answer("d1")
        settle()
        assertEquals(ShelfState(shown = listOf("k"), kept = true, loading = false, failed = false), home.state(picks.key).value)
        assertEquals(listOf(listOf("n1")), picks.keeps)
        // A shelf with no kept copy on screen takes its answer as ever.
        assertEquals(shown("d1"), home.state(discover.key).value)
        assertTrue(home.done.value)
        // Back to Home: the same row.
        home.run(Trigger.RETURN)
        settle()
        picks.answer("n2")
        discover.answer("d1")
        settle()
        assertEquals(listOf("k"), home.state(picks.key).value.shown)
        assertEquals(listOf(listOf("n1"), listOf("n2")), picks.keeps)
        // A pull is the listener asking: the new row takes its place.
        home.run(Trigger.PULL)
        settle()
        picks.answer("n3")
        discover.answer("d2")
        settle()
        assertEquals(shown("n3"), home.state(picks.key).value)
        // Let go for the rest of the visit: what comes by itself now shows.
        home.run(Trigger.RETURN)
        settle()
        picks.answer("n4")
        discover.answer("d2")
        settle()
        assertEquals(shown("n4"), home.state(picks.key).value)
    }

    @Test
    fun `a failing source leaves its shelf and the shelves needing it on their kept copies, and the others go on`() = test { scope ->
        val failures = mutableListOf<String>()
        val picks = Fake("Quick picks", keptCopy = listOf("p0"))
        val feed = Fake("Feed", keptCopy = listOf("f0"))
        val rows = Fake("Feed rows", keptCopy = listOf("r0"), dependsOn = setOf(feed.key))
        val home = runner(scope, picks, feed, rows, failures = failures)
        home.run(Trigger.START)
        settle()
        feed.fail()
        settle()
        assertEquals(ShelfState(shown = listOf("f0"), kept = true, loading = false, failed = true), home.state(feed.key).value)
        assertEquals(ShelfState(shown = listOf("r0"), kept = true, loading = false, failed = true), home.state(rows.key).value)
        assertFalse("the rows were asked without the feed", "Feed rows asked" in log)
        assertEquals(listOf("Feed: no network"), failures)
        assertTrue(home.state(picks.key).value.loading)
        assertFalse(home.done.value)
        picks.answer("p1")
        settle()
        assertEquals(shown("p1"), home.state(picks.key).value)
        assertTrue("done waits for no answer that will not come", home.done.value)
        // The next pull asks again, and an answer clears the failure.
        home.run(Trigger.PULL)
        settle()
        feed.answer("f1")
        settle()
        rows.answer("r1")
        picks.answer("p1")
        settle()
        assertEquals(shown("f1"), home.state(feed.key).value)
        assertEquals(shown("r1"), home.state(rows.key).value)
    }

    @Test
    fun `a source timing out inside is a failure, not a cancellation, and its shelf stops loading`() = test { scope ->
        val failures = mutableListOf<String>()
        val similar = Fake("Similar to", keptCopy = listOf("s0"))
        val home = runner(scope, similar, failures = failures)
        home.run(Trigger.START)
        settle()
        similar.asks.last().completeExceptionally(CancellationException("timed out"))
        settle()
        assertEquals(ShelfState(shown = listOf("s0"), kept = true, loading = false, failed = true), home.state(similar.key).value)
        assertEquals(listOf("Similar to: timed out"), failures)
        assertTrue(home.done.value)
    }

    @Test
    fun `done comes when the shelves on screen are in, whatever the shelves below them are doing`() = test { scope ->
        val picks = Fake("Quick picks", keptCopy = listOf("p0"))
        val discover = Fake("Discover")
        val explore = Fake("Explore")
        val home = runner(scope, picks, discover, explore)
        val onScreen = setOf(picks.key, discover.key)
        assertTrue("nothing asked yet", home.done.value)
        home.run(Trigger.START, onScreen)
        settle()
        assertFalse(home.done.value)
        picks.answer("p1")
        settle()
        assertFalse(home.done.value)
        discover.answer("d1")
        settle()
        assertTrue(home.done.value)
        assertTrue(home.state(explore.key).value.loading)
        // A pull: not done again until the shelves on screen are in.
        home.run(Trigger.PULL, onScreen)
        settle()
        assertFalse(home.done.value)
        picks.answer("p2")
        discover.answer("d2")
        settle()
        assertTrue(home.done.value)
        // One loading per shelf: Explore's own, still on.
        assertTrue(home.state(explore.key).value.loading)
        assertFalse(home.state(picks.key).value.loading || home.state(discover.key).value.loading)
    }

    @Test
    fun `every answer is tidied against what the shelves above it show, top to bottom, and kept as it was shown`() = test { scope ->
        val seen = mutableListOf<String>()
        // No song twice, as today's pass has it: a card shown higher up leaves the row.
        val noTwice = object : ShelfTidy {
            @Suppress("UNCHECKED_CAST")
            override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T {
                seen += "$key under ${above.keys}"
                val higher = above.keys.flatMap { (above[it] as? List<*>).orEmpty() }.toSet()
                return (answer as List<String>).filter { it !in higher } as T
            }
        }
        val picks = Fake("Quick picks")
        val discover = Fake("Discover")
        val forgotten = Fake("Forgotten favourites")
        val home = runner(scope, picks, discover, forgotten, tidy = noTwice)
        home.run(Trigger.START)
        settle()
        picks.answer("1", "2")
        settle()
        discover.answer("2", "3")
        settle()
        assertEquals(shown("3"), home.state(discover.key).value)
        forgotten.answer("1", "3", "4")
        settle()
        assertEquals(shown("4"), home.state(forgotten.key).value)
        assertEquals(
            listOf("Quick picks under []", "Discover under [Quick picks]", "Forgotten favourites under [Quick picks, Discover]"),
            seen,
        )
        assertEquals(listOf(listOf("3")), discover.keeps)
    }

    @Test
    fun `a tidy that fails is its shelf's failure, and the shelf keeps what it shows`() = test { scope ->
        val failures = mutableListOf<String>()
        val broken = object : ShelfTidy {
            override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T =
                if (key.name == "Discover") throw IllegalStateException("tidy broke") else answer
        }
        val picks = Fake("Quick picks")
        val discover = Fake("Discover", keptCopy = listOf("d0"))
        val home = runner(scope, picks, discover, tidy = broken, failures = failures)
        home.run(Trigger.START)
        settle()
        picks.answer("p1")
        discover.answer("d1")
        settle()
        assertEquals(shown("p1"), home.state(picks.key).value)
        assertEquals(ShelfState(shown = listOf("d0"), kept = true, loading = false, failed = true), home.state(discover.key).value)
        assertEquals(listOf("Discover: tidy broke"), failures)
        assertTrue(discover.keeps.isEmpty())
    }

    @Test
    fun `shelves in a circle, a shelf needing one that is not there, and two shelves under one key are refused`() = test { scope ->
        val feed = Fake("Feed")
        val rows = Fake("Feed rows", dependsOn = setOf(feed.key))
        assertThrows(IllegalArgumentException::class.java) { runner(scope, rows) }
        assertThrows(IllegalArgumentException::class.java) { runner(scope, feed, feed) }
        val x = ShelfKey<List<String>>("X")
        val y = ShelfKey<List<String>>("Y")
        assertThrows(IllegalArgumentException::class.java) {
            runner(scope, Fake("X", key = x, dependsOn = setOf(y)), Fake("Y", key = y, dependsOn = setOf(x)))
        }
        assertThrows(IllegalArgumentException::class.java) { runner(scope, Fake("X", key = x, dependsOn = setOf(x))) }
        // And a trigger names only shelves of this Home as on screen.
        val home = runner(scope, feed, rows)
        assertThrows(IllegalArgumentException::class.java) { home.run(Trigger.START, setOf(x)) }
    }

    // ---- Step 2: what Home's shelves needed of the runner.

    /** A shelf that reads [on], which it only waits on, once it is asked, and shows what it read. */
    private inner class Reads(
        name: String,
        private val on: ShelfKey<List<String>>,
        private val answersTo: (Trigger) -> Boolean = { true },
        override val key: ShelfKey<List<String>> = ShelfKey(name),
    ) : Shelf<List<String>> {
        override val waitsOn: Set<ShelfKey<*>> = setOf(on)
        override suspend fun kept(): List<String>? = null
        override fun answers(trigger: Trigger) = answersTo(trigger)
        override suspend fun fetch(input: ShelfInput): List<String> {
            log += "$key asked"
            val read = input.await(on)
            log += "$key read $read"
            return listOf("q") + read.orEmpty()
        }
    }

    @Test
    fun `a shelf that waits on another starts at once, reads it when it must, and is given nothing for a failure`() = test { scope ->
        val shelf = Fake("YouTube's shelf")
        val picks = Reads("Quick picks", shelf.key)
        val home = runner(scope, picks, shelf)
        home.run(Trigger.START)
        settle()
        // Both asked at once: Quick picks does not wait to start.
        assertEquals(setOf("YouTube's shelf asked", "Quick picks asked"), log.toSet())
        assertTrue(home.state(picks.key).value.loading)
        shelf.answer("y1")
        settle()
        assertEquals(shown("q", "y1"), home.state(picks.key).value)
        assertTrue("Quick picks read [y1]" in log)
        home.run(Trigger.PULL)
        settle()
        shelf.fail()
        settle()
        assertEquals(shown("q"), home.state(picks.key).value)
        assertTrue("Quick picks read null" in log)
        // Never asked counts as a failure too: nothing.
        log.clear()
        val never = Fake("Feed", answersTo = { false })
        val reads = Reads("Rows", never.key)
        val other = runner(scope, reads, never)
        other.run(Trigger.START)
        settle()
        assertEquals(listOf("Rows asked", "Rows read null"), log)
        assertEquals(shown("q"), other.state(reads.key).value)
    }

    @Test
    fun `a trigger that asks a shelf again asks again every shelf waiting on it`() = test { scope ->
        val feed = Fake("Feed", answersTo = { it.why == Trigger.Why.PULL })
        val picks = Reads("Quick picks", feed.key, answersTo = { it.why == Trigger.Why.START })
        val home = runner(scope, feed, picks)
        home.run(Trigger.START)
        settle()
        assertEquals(listOf("Quick picks asked", "Quick picks read null"), log)
        log.clear()
        home.run(Trigger.PULL)
        settle()
        // Quick picks does not answer a pull itself; the feed it waits on does, so it is asked again with it.
        assertEquals(setOf("Feed asked", "Quick picks asked"), log.toSet())
        feed.answer("f1")
        settle()
        assertEquals(shown("q", "f1"), home.state(picks.key).value)
        // A circle through what a shelf waits on is refused as one through what it depends on, and so is waiting on a
        // shelf that is not there.
        val x = ShelfKey<List<String>>("X")
        val y = ShelfKey<List<String>>("Y")
        assertThrows(IllegalArgumentException::class.java) { runner(scope, Reads("X", on = y, key = x), Reads("Y", on = x, key = y)) }
        assertThrows(IllegalArgumentException::class.java) { runner(scope, Reads("X", on = y, key = x)) }
    }

    @Test
    fun `retidy tidies every answer again from what came, and a kept copy stays under his pick`() = test { scope ->
        val banned = HashSet<String>()
        val ban = object : ShelfTidy {
            @Suppress("UNCHECKED_CAST")
            override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T = (answer as List<String>).filter { it !in banned } as T
        }
        val picks = Fake("Quick picks", keptCopy = listOf("k"))
        val discover = Fake("Discover")
        val explore = Fake("Explore")
        val home = runner(scope, picks, discover, explore, tidy = ban, keptStaysForVisit = true)
        home.run(Trigger.START)
        settle()
        picks.answer("a", "b")
        discover.answer("b", "c")
        settle()
        assertEquals(listOf("k"), home.state(picks.key).value.shown)
        assertEquals(shown("b", "c"), home.state(discover.key).value)
        // A song turned down: every row loses it at once, from what each source answered, with nothing asked again.
        banned += "c"
        banned += "a"
        home.retidy()
        settle()
        assertEquals(shown("b"), home.state(discover.key).value)
        // The kept row stays for the visit; the row kept for the next start is tidied again too.
        assertEquals(ShelfState(shown = listOf("k"), kept = true, loading = false, failed = false), home.state(picks.key).value)
        assertEquals(listOf(listOf("a", "b"), listOf("b")), picks.keeps)
        // A shelf still loading is left to its answer.
        assertTrue(home.state(explore.key).value.loading)
        assertEquals(1, picks.asks.size)
        assertEquals(1, discover.asks.size)
    }

    @Test
    fun `retidy waits for no finger on Home before a row changes`() = test { scope ->
        val finger = MutableStateFlow(false)
        val banned = HashSet<String>()
        val ban = object : ShelfTidy {
            @Suppress("UNCHECKED_CAST")
            override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T = (answer as List<String>).filter { it !in banned } as T
        }
        val picks = Fake("Quick picks")
        val home = runner(scope, picks, tidy = ban, held = finger)
        home.run(Trigger.START)
        settle()
        picks.answer("a", "b")
        settle()
        finger.value = true
        banned += "a"
        home.retidy()
        settle()
        assertEquals(shown("a", "b"), home.state(picks.key).value)
        finger.value = false
        settle()
        assertEquals(shown("b"), home.state(picks.key).value)
    }

    @Test
    fun `a chip tapped during a pull leaves the circle turning until the pull's row is in`() = test { scope ->
        val picks = Fake("Quick picks", answersTo = { it.why != Trigger.Why.CHIP })
        val rows = Fake("Feed rows", answersTo = { it.why == Trigger.Why.CHIP || it.why == Trigger.Why.START })
        val home = runner(scope, picks, rows)
        home.run(Trigger.START, setOf(picks.key))
        settle()
        picks.answer("p1")
        rows.answer("r1")
        settle()
        assertTrue(home.done.value)
        home.run(Trigger.PULL, setOf(picks.key))
        settle()
        assertFalse(home.done.value)
        // The chip waits on nothing on screen, but the pull's Quick picks is still loading.
        home.run(Trigger.chip("energize"), emptySet())
        settle()
        assertFalse(home.done.value)
        rows.answer("r2")
        settle()
        assertFalse(home.done.value)
        picks.answer("p2")
        settle()
        assertTrue(home.done.value)
        // And once it is in, a chip alone turns nothing.
        home.run(Trigger.chip(null), emptySet())
        settle()
        assertTrue(home.done.value)
    }

    @Test
    fun `run's job ends once the trigger's asks have begun, busy follows every shelf and keptRead every kept copy`() = test { scope ->
        val disk = CompletableDeferred<Unit>()
        val picks = Fake("Quick picks", keptCopy = listOf("k"), keptRead = disk)
        val explore = Fake("Explore")
        val home = runner(scope, picks, explore)
        assertFalse("a kept copy still being read", home.keptRead.value)
        assertFalse(home.busy.value)
        home.run(Trigger.START, setOf(picks.key)).join()
        assertTrue(home.state(picks.key).value.loading && home.state(explore.key).value.loading)
        assertTrue(home.busy.value)
        disk.complete(Unit)
        settle()
        assertTrue(home.keptRead.value)
        picks.answer("p1")
        settle()
        assertTrue(home.done.value)
        // Explore, below the fold, still loading: the shimmer at Home's foot stays.
        assertTrue(home.busy.value)
        explore.answer("e1")
        settle()
        assertFalse(home.busy.value)
        // No shelf at all has nothing to read.
        assertTrue(runner(scope).keptRead.value)
    }

    // ---- Step 3: each shelf tidied on its own, the shelves below an answer again only when it changes them, and
    // nothing moved under a finger.

    /**
     * No song twice down the page, as today's pass has it: a row shows its first two cards and takes every card it kept,
     * as a row of twenty takes its whole pool, and each shelf it tidies is logged. A row shown from before (a kept copy)
     * takes what it shows. [readBelow] names the shelves whose rows the tidy of the rows below reads (all by default).
     */
    private inner class NoTwice(private val readBelow: Set<String>? = null) : ShelfTidy {
        val tidied = mutableListOf<String>()

        override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T = tidyTaking(key, answer, above).shown

        @Suppress("UNCHECKED_CAST")
        override suspend fun <T> tidyTaking(key: ShelfKey<T>, answer: T, above: Above): Tidied<T> {
            tidied += key.name
            val higher = above.keys.flatMap { (above.taken(it) as? List<String>) ?: (above[it] as? List<String>).orEmpty() }.toSet()
            val kept = (answer as List<String>).filter { it !in higher }
            return Tidied(kept.take(2) as T, kept)
        }

        override fun tidiesBelow(key: ShelfKey<*>) = readBelow?.let { key.name in it } ?: true
    }

    @Test
    fun `an answer tidies again only the shelves below it, and writes only the rows it changes`() = test { scope ->
        val tidy = NoTwice()
        val picks = Fake("Quick picks")
        val discover = Fake("Discover")
        val forgotten = Fake("Forgotten favourites")
        val explore = Fake("Explore")
        val home = runner(scope, picks, discover, forgotten, explore, tidy = tidy)
        home.run(Trigger.START)
        settle()
        forgotten.answer("1", "2")
        settle()
        assertEquals(listOf("Forgotten favourites"), tidy.tidied)
        assertEquals(shown("1", "2"), home.state(forgotten.key).value)
        tidy.tidied.clear()
        discover.answer("3", "4")
        settle()
        // Discover, then the one row below it with an answer in; never Quick picks, above it.
        assertEquals(listOf("Discover", "Forgotten favourites"), tidy.tidied)
        tidy.tidied.clear()
        val discoverBefore = home.state(discover.key).value
        val forgottenBefore = home.state(forgotten.key).value
        picks.answer("2", "5")
        settle()
        assertEquals(listOf("Quick picks", "Discover", "Forgotten favourites"), tidy.tidied)
        // Discover keeps its cards: the same state, not written again, nothing redrawn.
        assertSame(discoverBefore, home.state(discover.key).value)
        // Forgotten favourites loses the 2 Quick picks now shows, and only it changes.
        assertEquals(shown("1"), home.state(forgotten.key).value)
        assertNotSame(forgottenBefore, home.state(forgotten.key).value)
        // The last shelf has nothing below it.
        tidy.tidied.clear()
        explore.answer("e")
        settle()
        assertEquals(listOf("Explore"), tidy.tidied)
    }

    @Test
    fun `what a row takes goes to the rows below it, its cards past the ones it shows too`() = test { scope ->
        val tidy = NoTwice()
        val picks = Fake("Quick picks")
        val discover = Fake("Discover")
        val home = runner(scope, picks, discover, tidy = tidy)
        home.run(Trigger.START)
        settle()
        picks.answer("1", "2", "3", "4")
        settle()
        assertEquals(shown("1", "2"), home.state(picks.key).value)
        // 3 is not on screen in Quick picks, but it is in what Quick picks took: Discover does not show it.
        discover.answer("3", "5", "6")
        settle()
        assertEquals(shown("5", "6"), home.state(discover.key).value)
    }

    @Test
    fun `a shelf whose rows no tidy reads tidies none below it`() = test { scope ->
        val tidy = NoTwice(readBelow = setOf("Quick picks", "Discover"))
        val feed = Fake("Feed")
        val picks = Fake("Quick picks")
        val discover = Fake("Discover")
        val home = runner(scope, feed, picks, discover, tidy = tidy)
        home.run(Trigger.START)
        settle()
        picks.answer("1")
        discover.answer("2")
        settle()
        tidy.tidied.clear()
        feed.answer("1", "2")
        settle()
        assertEquals(listOf("Feed"), tidy.tidied)
        assertEquals(shown("1"), home.state(picks.key).value)
        assertEquals(shown("2"), home.state(discover.key).value)
    }

    @Test
    fun `nothing moves under a finger, a row below that an answer changes waits for it too`() = test { scope ->
        val finger = MutableStateFlow(false)
        val tidy = NoTwice()
        val picks = Fake("Quick picks")
        // Asked at a start only: at the pull below, its row changes only by what Quick picks takes.
        val discover = Fake("Discover", answersTo = { it.why == Trigger.Why.START })
        val home = runner(scope, picks, discover, held = finger, tidy = tidy)
        home.run(Trigger.START)
        settle()
        picks.answer("a", "b")
        discover.answer("c", "d", "e")
        settle()
        assertEquals(shown("c", "d"), home.state(discover.key).value)
        finger.value = true
        home.run(Trigger.PULL)
        settle()
        // The same cards on screen go at once, under the finger; what they take now leaves Discover a different row.
        picks.answer("a", "b", "c")
        settle()
        assertEquals(shown("a", "b"), home.state(picks.key).value)
        assertTrue(home.done.value)
        // Discover's new row waits: its cards stay under the finger, and it is not loading, as nothing asked it.
        assertEquals(shown("c", "d"), home.state(discover.key).value)
        finger.value = false
        settle()
        assertEquals(shown("d", "e"), home.state(discover.key).value)
        // A different answer above waits too, and so does the row below it, both in once the finger lifts.
        finger.value = true
        home.run(Trigger.PULL)
        settle()
        picks.answer("d", "x")
        settle()
        assertEquals(listOf("a", "b"), home.state(picks.key).value.shown)
        assertEquals(shown("d", "e"), home.state(discover.key).value)
        finger.value = false
        settle()
        assertEquals(shown("d", "x"), home.state(picks.key).value)
        assertEquals(shown("c", "e"), home.state(discover.key).value)
    }

    @Test
    fun `a row tidied again while its shelf is asked again keeps loading until its own answer`() = test { scope ->
        val tidy = NoTwice()
        val picks = Fake("Quick picks")
        val discover = Fake("Discover")
        val home = runner(scope, picks, discover, tidy = tidy)
        home.run(Trigger.START)
        settle()
        picks.answer("a")
        discover.answer("b", "c")
        settle()
        home.run(Trigger.PULL)
        settle()
        picks.answer("b")
        settle()
        // Its last answer, tidied against the new Quick picks at once; still loading, its new answer still to come.
        assertEquals(ShelfState(shown = listOf("c"), kept = false, loading = true, failed = false), home.state(discover.key).value)
        assertFalse(home.done.value)
        discover.answer("b", "d")
        settle()
        assertEquals(shown("d"), home.state(discover.key).value)
        assertTrue(home.done.value)
    }

    @Test
    fun `a kept copy takes its own cards from the rows below, even one read after they came`() = test { scope ->
        val tidy = NoTwice()
        val disk = CompletableDeferred<Unit>()
        val picks = Fake("Quick picks", keptCopy = listOf("a"), keptRead = disk)
        val discover = Fake("Discover")
        val home = runner(scope, picks, discover, tidy = tidy)
        home.run(Trigger.START)
        settle()
        discover.answer("a", "b")
        settle()
        assertEquals(shown("a", "b"), home.state(discover.key).value)
        disk.complete(Unit)
        settle()
        assertEquals(listOf("a"), home.state(picks.key).value.shown)
        assertEquals(shown("b"), home.state(discover.key).value)
    }

    @Test
    fun `a page scrolled in goes on screen at once under a finger, and any other change waits for it`() = test { scope ->
        val finger = MutableStateFlow(false)
        val rows = Fake("Feed rows", grows = true)
        val home = runner(scope, rows, held = finger)
        home.run(Trigger.START)
        settle()
        rows.answer("r1", "r2")
        settle()
        finger.value = true
        home.extend(rows.key) { it + "r3" }
        settle()
        assertEquals(shown("r1", "r2", "r3"), home.state(rows.key).value)
        // Nothing to grow: nothing happens.
        home.extend(rows.key) { null }
        settle()
        assertEquals(shown("r1", "r2", "r3"), home.state(rows.key).value)
        home.extend(rows.key) { listOf("x") + it }
        settle()
        assertEquals(shown("r1", "r2", "r3"), home.state(rows.key).value)
        finger.value = false
        settle()
        assertEquals(shown("x", "r1", "r2", "r3"), home.state(rows.key).value)
        assertEquals(1, rows.asks.size)
    }
}
