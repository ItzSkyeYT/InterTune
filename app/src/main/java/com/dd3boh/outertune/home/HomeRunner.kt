/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One run for every way into Home: step 1 of the rewrite of Home's loading for 0.14 (experiments/features/speed-1203/
 * HOME-PATHS.md, "Proposal: one pipeline"; Unreleased.HOME_PIPELINE, which nothing reads yet). Home's [shelves] come top
 * to bottom, as Home draws them. For each trigger ([run]):
 * - every kept copy is on screen at once: read as the runner is made, each shown as soon as it is read, never over an
 *   answer;
 * - every shelf the trigger asks starts at once, in structured concurrency (children of [scope]); a shelf that depends
 *   on others starts as soon as they have answered, and not at all when one of them failed;
 * - a newer trigger that asks a shelf again cancels its older ask, whose answer never lands, even if it still comes;
 *   the shelves it does not ask go on with what they were doing;
 * - each answer goes through [tidy], then onto the screen by today's rule (KeptQuickPicks.swapsNow): the same cards at
 *   once, different ones only with no finger on Home ([held] false); with [keptStaysForVisit], his pick of 4 Dec 2026,
 *   an answer that came by itself ([Trigger.asked] false) is kept for the next start instead of taking a kept copy's
 *   place;
 * - an ask that fails leaves its shelf as it was, and the others go on;
 * - one [ShelfState.loading] per shelf, and one [done] for the shelves on screen.
 *
 * [run] and the states may be used from any thread; the work of an answer is its shelf's, on the dispatcher its
 * [Shelf.fetch] picks. The runner lives as long as [scope].
 */
class HomeRunner(
    private val scope: CoroutineScope,
    shelves: List<Shelf<*>>,
    private val tidy: ShelfTidy,
    /** A finger on Home, or a list of it moving: a different answer waits until this is false. */
    private val held: StateFlow<Boolean>,
    /**
     * His pick of 4 Dec 2026 (Unreleased.KEPT_QUICK_PICKS, HomeViewModel.keptRowHeld): a kept copy on screen stays for the
     * whole visit, the answers that come by themselves kept for the next start, until the listener asks for something
     * new.
     */
    private val keptStaysForVisit: Boolean,
    /** A source, a tidy or a write that failed, for the report. Its shelf keeps what it shows. */
    private val onFailure: (ShelfKey<*>, Throwable) -> Unit = { _, _ -> },
) {
    /** How an ask ended: its answer as fetched, or a failure, its own or that of a shelf it needs. */
    private class Outcome(val ok: Boolean, val value: Any?)

    private class Slot<T>(val shelf: Shelf<T>, val index: Int) {
        val state = MutableStateFlow(ShelfState<T>(shown = null, kept = false, loading = false, failed = false))
        val view: StateFlow<ShelfState<T>> = state.asStateFlow()

        /** Counts its asks, so a late one can tell it is no longer the latest. */
        var ask = 0
        var job: Job? = null

        /**
         * The latest ask's answer as fetched, as soon as it is in (before it goes on screen): what an ask of a shelf
         * depending on this one is given, or its failure.
         */
        var answer: CompletableDeferred<Outcome>? = null

        /** An answer of this runner went on screen or was kept for the next start: no kept copy goes over it. */
        var answered = false
    }

    private val slots: List<Slot<*>> = shelves.mapIndexed { index, shelf -> Slot(shelf, index) }
    private val byKey: Map<ShelfKey<*>, Slot<*>> = slots.associateBy { it.shelf.key }

    init {
        require(byKey.size == slots.size) { "two shelves share a key" }
        for (slot in slots) for (parent in slot.shelf.dependsOn) {
            require(parent in byKey) { "${slot.shelf.key} depends on $parent, which is not one of these shelves" }
        }
    }

    /** Every shelf after the shelves it depends on: the order a trigger asks in. */
    private val order: List<Slot<*>> = parentsFirst()

    /** Every change of state, and every answer's way onto the screen, one at a time. */
    private val lock = Mutex()

    /** The asks: children of [scope], each failure kept to its own shelf. */
    private val asks = SupervisorJob(scope.coroutineContext[Job])

    private val failedOutcome = Outcome(ok = false, value = null)

    /** The shelves on screen as the last trigger came: what [done] waits for. */
    private var onScreen: Set<ShelfKey<*>> = byKey.keys

    private val doneNow = MutableStateFlow(true)

    /** No shelf on screen is loading: the pull's circle stops. True until the first trigger, as nothing is asked yet. */
    val done: StateFlow<Boolean> = doneNow.asStateFlow()

    /** Kept copies, written one at a time in the order their answers settled. */
    private val keeps = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch(asks) { for (write in keeps) write() }
        for (slot in slots) scope.launch(asks) { showKept(slot) }
    }

    /** What the screen draws of [key]'s shelf. */
    fun <T> state(key: ShelfKey<T>): StateFlow<ShelfState<T>> = slotOf(key).view

    /**
     * Home loads for [trigger]: the shelves that answer it ([Shelf.answers]), and every shelf depending on one of them,
     * are asked again at once, each older ask of theirs cancelled; the others go on as they were. [onScreen] is what
     * [done] waits for: on a pull, Quick picks and the rows above the fold.
     */
    fun run(trigger: Trigger, onScreen: Set<ShelfKey<*>> = byKey.keys) {
        require(byKey.keys.containsAll(onScreen)) { "not shelves of this Home: ${onScreen - byKey.keys}" }
        val screen = onScreen.toSet()
        scope.launch(asks, start = CoroutineStart.UNDISPATCHED) { lock.withLock { begin(trigger, screen) } }
    }

    /** Under [lock]. */
    private fun begin(trigger: Trigger, screen: Set<ShelfKey<*>>) {
        onScreen = screen
        val asked = HashSet<ShelfKey<*>>()
        for (slot in order) {
            if (answers(slot.shelf, trigger) || slot.shelf.dependsOn.any { it in asked }) asked += slot.shelf.key
        }
        for (slot in order) if (slot.shelf.key in asked) ask(slot, trigger)
        refreshDone()
    }

    private fun answers(shelf: Shelf<*>, trigger: Trigger): Boolean = try {
        shelf.answers(trigger)
    } catch (e: Exception) {
        onFailure(shelf.key, e)
        false
    }

    /** A new ask of [slot]'s shelf, its older one cancelled. Under [lock]. */
    private fun <T> ask(slot: Slot<T>, trigger: Trigger) {
        slot.job?.cancel()
        slot.answer?.cancel()
        val ask = ++slot.ask
        val answer = CompletableDeferred<Outcome>()
        slot.answer = answer
        slot.state.value = slot.state.value.copy(loading = true)
        // What it needs: each parent's latest ask, this trigger's or an older one, still going or ended. Its answer, or
        // its failure; a parent never asked counts as failed.
        val needs: List<Pair<ShelfKey<*>, Deferred<Outcome>>> = slot.shelf.dependsOn.map { key ->
            key to (byKey.getValue(key).answer ?: CompletableDeferred(failedOutcome))
        }
        slot.job = scope.launch(asks) { answerOf(slot, ask, trigger, needs, answer) }
    }

    private suspend fun <T> answerOf(
        slot: Slot<T>,
        ask: Int,
        trigger: Trigger,
        needs: List<Pair<ShelfKey<*>, Deferred<Outcome>>>,
        answer: CompletableDeferred<Outcome>,
    ) {
        val parents = LinkedHashMap<ShelfKey<*>, Any?>()
        for ((key, need) in needs) {
            val got = try {
                need.await()
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
                failedOutcome
            }
            if (!got.ok) {
                answer.complete(failedOutcome)
                lock.withLock { if (slot.ask == ask) failed(slot) }
                return
            }
            parents[key] = got.value
        }
        val value: T = try {
            slot.shelf.fetch(ShelfInput(trigger, parents))
        } catch (e: Throwable) {
            // This ask cancelled goes on being cancelled; a cancellation from inside the fetch (a timeout) is a failure.
            if (cancelled(e)) throw e
            answer.complete(failedOutcome)
            onFailure(slot.shelf.key, e)
            lock.withLock { if (slot.ask == ask) failed(slot) }
            return
        }
        answer.complete(Outcome(ok = true, value = value))
        show(slot, ask, trigger, value)
    }

    /** [value] tidied, then on screen by today's rule, unless a newer ask of the shelf has come meanwhile. */
    private suspend fun <T> show(slot: Slot<T>, ask: Int, trigger: Trigger, value: T) {
        val waits = lock.withLock {
            if (slot.ask != ask) return
            val tidied = tidied(slot, value).getOrElse { e -> failedTidy(slot, e); return }
            val now = slot.state.value
            when {
                keptStaysForVisit && now.kept && !trigger.asked -> { put(slot, tidied, keepOnly = true); false }
                swapsNow(slot, now.shown, tidied) -> { put(slot, tidied, keepOnly = false); false }
                else -> true
            }
        }
        if (!waits) return
        held.first { !it }
        lock.withLock {
            if (slot.ask != ask) return
            // Tidied again: the shelves above may have changed while the finger was down.
            val tidied = tidied(slot, value).getOrElse { e -> failedTidy(slot, e); return }
            put(slot, tidied, keepOnly = false)
        }
    }

    /**
     * Today's rule (KeptQuickPicks.swapsNow): at once onto an empty place, for an answer of nothing, for the same cards,
     * or with no finger on Home.
     */
    private fun <T> swapsNow(slot: Slot<T>, shown: T?, next: T): Boolean =
        shown == null || next == null || slot.shelf.same(shown, next) || !held.value

    /** Under [lock]. */
    private suspend fun <T> tidied(slot: Slot<T>, value: T): Result<T> = try {
        Result.success(tidy.tidy(slot.shelf.key, value, above(slot)))
    } catch (e: Throwable) {
        if (cancelled(e)) throw e
        Result.failure(e)
    }

    /** What the shelves above [slot] show now, top to bottom. */
    private fun above(slot: Slot<*>): Above {
        val shown = LinkedHashMap<ShelfKey<*>, Any?>()
        for (other in slots) {
            if (other.index >= slot.index) break
            shown[other.shelf.key] = other.state.value.shown
        }
        return Above(shown)
    }

    /**
     * [tidied] on screen; or, with [keepOnly], kept for the next start while the kept copy stays on screen (his pick of
     * 4 Dec 2026). Either way it is what the shelf keeps. Under [lock].
     */
    private fun <T> put(slot: Slot<T>, tidied: T, keepOnly: Boolean) {
        slot.answered = true
        slot.state.value = if (keepOnly) slot.state.value.copy(loading = false, failed = false)
        else ShelfState(shown = tidied, kept = false, loading = false, failed = false)
        val shelf = slot.shelf
        keeps.trySend {
            try {
                shelf.keep(tidied)
            } catch (e: Throwable) {
                if (cancelled(e)) throw e
                onFailure(shelf.key, e)
            }
        }
        refreshDone()
    }

    /** Its ask failed: it keeps what it shows. Under [lock]. */
    private fun <T> failed(slot: Slot<T>) {
        slot.state.value = slot.state.value.copy(loading = false, failed = true)
        refreshDone()
    }

    /** Under [lock]. */
    private fun <T> failedTidy(slot: Slot<T>, e: Throwable) {
        onFailure(slot.shelf.key, e)
        failed(slot)
    }

    /** The copy the shelf showed last, unless an answer is on screen already. */
    private suspend fun <T> showKept(slot: Slot<T>) {
        val kept: T = try {
            slot.shelf.kept()
        } catch (e: Throwable) {
            if (cancelled(e)) throw e
            onFailure(slot.shelf.key, e)
            null
        } ?: return
        lock.withLock {
            if (slot.answered) return
            slot.state.value = slot.state.value.copy(shown = kept, kept = true)
        }
    }

    /** Under [lock]. */
    private fun refreshDone() {
        doneNow.value = onScreen.none { byKey.getValue(it).state.value.loading }
    }

    /** Whether [e] is this coroutine being cancelled, rather than a failure that looks like one (a timeout inside). */
    private suspend fun cancelled(e: Throwable): Boolean = e is CancellationException && !currentCoroutineContext().isActive

    @Suppress("UNCHECKED_CAST")
    private fun <T> slotOf(key: ShelfKey<T>): Slot<T> =
        requireNotNull(byKey[key]) { "$key is not one of these shelves" } as Slot<T>

    private fun parentsFirst(): List<Slot<*>> {
        val out = ArrayList<Slot<*>>()
        val placed = HashSet<ShelfKey<*>>()
        val placing = LinkedHashSet<ShelfKey<*>>()
        fun place(slot: Slot<*>) {
            val key = slot.shelf.key
            if (key in placed) return
            require(placing.add(key)) { "$key depends on itself, through ${placing.joinToString()}" }
            for (parent in slot.shelf.dependsOn) place(byKey.getValue(parent))
            placing -= key
            placed += key
            out += slot
        }
        slots.forEach { place(it) }
        return out
    }
}
