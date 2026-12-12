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
import java.util.concurrent.atomic.AtomicInteger

/**
 * One run for every way into Home: the rewrite of Home's loading for 0.14 (experiments/features/speed-1203/HOME-PATHS.md,
 * "Proposal: one pipeline"; Unreleased.HOME_PIPELINE: HomeViewModel's shelves, home/HomeShelves.kt). Home's [shelves]
 * come top to bottom, as Home draws them. For each trigger ([run]):
 * - every kept copy is on screen at once: read as the runner is made, each shown as soon as it is read, never over an
 *   answer;
 * - every shelf the trigger asks starts at once, in structured concurrency (children of [scope]); a shelf that depends
 *   on others starts as soon as they have answered, and not at all when one of them failed; one that only waits on
 *   others ([Shelf.waitsOn]) starts at once and reads them when it must;
 * - a newer trigger that asks a shelf again cancels its older ask, whose answer never lands, even if it still comes;
 *   the shelves it does not ask go on with what they were doing;
 * - each answer goes through [tidy] against what the shelves above it show, then onto the screen by today's rule
 *   (KeptQuickPicks.swapsNow): the same cards at once, different ones only with no finger on Home ([held] false); with
 *   [keptStaysForVisit], his pick of 4 Dec 2026, an answer that came by itself ([Trigger.asked] false) is kept for the
 *   next start instead of taking a kept copy's place;
 * - a shelf whose row or what it took changes has the shelves below it tidied again from their own answers
 *   ([ShelfTidy.tidiesBelow]), and only those whose row changes go on screen again, by the same rule: nothing above it
 *   is touched, nothing that stays the same is written, and nothing moves under a finger (step 3, STEP3.md);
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

        /**
         * The answer behind what it shows, as fetched, with the ask it answered: what it is tidied again from. With
         * [rawShown] false, the one behind the row kept for the next start while the kept copy stays (his pick). Null for
         * a kept copy or nothing, which are never tidied again: they are what was shown, tidied then.
         */
        var raw: Raw<T>? = null
        var rawShown = false

        /** What the tidy of what it shows took from the shelves below ([Tidied.taken]). */
        var taken: Any? = null

        /** The latest ask's answer, in and not yet on screen: it waits for no finger on Home. */
        var incoming: Incoming<T>? = null

        /** What it shows was tidied against shelves above, or rules, that have changed since: to be tidied again. */
        var stale = false

        /** The row kept for the next start ([raw], his pick) to be tidied and kept again: [retidy]. */
        var rekeep = false
    }

    private class Raw<T>(val value: T, val ask: Int)

    private class Incoming<T>(val value: T, val ask: Int, val asked: Boolean)

    private val slots: List<Slot<*>> = shelves.mapIndexed { index, shelf -> Slot(shelf, index) }
    private val byKey: Map<ShelfKey<*>, Slot<*>> = slots.associateBy { it.shelf.key }

    init {
        require(byKey.size == slots.size) { "two shelves share a key" }
        for (slot in slots) for (parent in slot.shelf.dependsOn + slot.shelf.waitsOn) {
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

    private val busyNow = MutableStateFlow(false)

    /** Some shelf, on screen or not, is loading: the shimmer at the foot of Home. */
    val busy: StateFlow<Boolean> = busyNow.asStateFlow()

    private val keptLeft = AtomicInteger(slots.size)
    private val keptReadNow = MutableStateFlow(slots.isEmpty())

    /** Every kept copy has been read, shown or found missing: until then a shelf with none keeps its place empty. */
    val keptRead: StateFlow<Boolean> = keptReadNow.asStateFlow()

    /** Kept copies, written one at a time in the order their answers settled. */
    private val keeps = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch(asks) { for (write in keeps) write() }
        for (slot in slots) scope.launch(asks) {
            try {
                showKept(slot)
            } finally {
                if (keptLeft.decrementAndGet() == 0) keptReadNow.value = true
            }
        }
    }

    /** What the screen draws of [key]'s shelf. */
    fun <T> state(key: ShelfKey<T>): StateFlow<ShelfState<T>> = slotOf(key).view

    /**
     * Home loads for [trigger]: the shelves that answer it ([Shelf.answers]), and every shelf depending on or waiting on
     * one of them, are asked again at once, each older ask of theirs cancelled; the others go on as they were.
     * [onScreen] is what [done] waits for (on a pull, Quick picks and the rows above the fold), beside the shelves an
     * earlier trigger waited for that are still loading: a chip tapped during a pull does not stop the pull's circle.
     * The job returned ends once the trigger's asks have begun.
     */
    fun run(trigger: Trigger, onScreen: Set<ShelfKey<*>> = byKey.keys): Job {
        require(byKey.keys.containsAll(onScreen)) { "not shelves of this Home: ${onScreen - byKey.keys}" }
        val screen = onScreen.toSet()
        return scope.launch(asks, start = CoroutineStart.UNDISPATCHED) { lock.withLock { begin(trigger, screen) } }
    }

    /** Under [lock]. */
    private fun begin(trigger: Trigger, screen: Set<ShelfKey<*>>) {
        onScreen = screen + onScreen.filter { byKey.getValue(it).state.value.loading }
        val asked = HashSet<ShelfKey<*>>()
        for (slot in order) {
            val shelf = slot.shelf
            if (answers(shelf, trigger) || shelf.dependsOn.any { it in asked } || shelf.waitsOn.any { it in asked }) asked += shelf.key
        }
        for (slot in order) if (slot.shelf.key in asked) ask(slot, trigger)
        refreshDone()
    }

    /**
     * Every shelf of [keys] that shows an answer is tidied again from that answer, as it came, top to bottom, and goes on
     * screen again only if its row changes, by the same rule as an answer: for what changed on every row at once without a
     * source asked again, a setting that hides songs, a song turned down, the just-played list. A shelf still loading
     * shows its last answer, which is tidied again too; its new one is tidied when it comes. Under his pick, a kept copy
     * on screen stays and the answer kept for the next start is tidied and kept again. The job returned ends once each is
     * on screen, or waits for the finger.
     */
    fun retidy(keys: Set<ShelfKey<*>> = byKey.keys): Job = scope.launch(asks, start = CoroutineStart.UNDISPATCHED) {
        lock.withLock {
            for (slot in slots) if (slot.shelf.key in keys && slot.raw != null) {
                if (slot.rawShown) slot.stale = true else slot.rekeep = true
            }
            sweep()
        }
    }

    /**
     * [key]'s answer behind what it shows, grown by [grow] (a page of the feed scrolled in under its rows), tidied and laid
     * as an answer is: at once when it only adds after what is on screen ([Shelf.extends]), else with no finger on Home.
     * Nothing when [grow] gives null, or the shelf shows no answer of this runner.
     */
    fun <T> extend(key: ShelfKey<T>, grow: (T) -> T?): Job = scope.launch(asks, start = CoroutineStart.UNDISPATCHED) {
        val slot = slotOf(key)
        lock.withLock {
            val raw = slot.raw?.takeIf { slot.rawShown } ?: return@withLock
            val grown = try {
                grow(raw.value)
            } catch (e: Exception) {
                onFailure(key, e)
                null
            } ?: return@withLock
            slot.raw = Raw(grown, raw.ask)
            slot.stale = true
            sweep()
        }
    }

    private fun answers(shelf: Shelf<*>, trigger: Trigger): Boolean = try {
        shelf.answers(trigger)
    } catch (e: Exception) {
        onFailure(shelf.key, e)
        false
    }

    /** A new ask of [slot]'s shelf, its older one cancelled, and its answer waiting for the finger dropped. Under [lock]. */
    private fun <T> ask(slot: Slot<T>, trigger: Trigger) {
        slot.job?.cancel()
        slot.answer?.cancel()
        slot.incoming = null
        val ask = ++slot.ask
        val answer = CompletableDeferred<Outcome>()
        slot.answer = answer
        slot.state.value = slot.state.value.copy(loading = true)
        // What it needs: each parent's latest ask, this trigger's or an older one, still going or ended. Its answer, or
        // its failure; a parent never asked counts as failed.
        val needs: List<Pair<ShelfKey<*>, Deferred<Outcome>>> = slot.shelf.dependsOn.map { key ->
            key to (byKey.getValue(key).answer ?: CompletableDeferred(failedOutcome))
        }
        // And what it may need, read by the fetch when it must: the same latest asks, a failure given as null.
        val later: Map<ShelfKey<*>, suspend () -> Any?> = slot.shelf.waitsOn.associateWith { key ->
            waitFor(byKey.getValue(key).answer ?: CompletableDeferred(failedOutcome))
        }
        slot.job = scope.launch(asks) { answerOf(slot, ask, trigger, needs, later, answer) }
    }

    private fun waitFor(need: Deferred<Outcome>): suspend () -> Any? = {
        val got = try {
            need.await()
        } catch (e: CancellationException) {
            if (!currentCoroutineContext().isActive) throw e
            failedOutcome
        }
        if (got.ok) got.value else null
    }

    private suspend fun <T> answerOf(
        slot: Slot<T>,
        ask: Int,
        trigger: Trigger,
        needs: List<Pair<ShelfKey<*>, Deferred<Outcome>>>,
        later: Map<ShelfKey<*>, suspend () -> Any?>,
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
            slot.shelf.fetch(ShelfInput(trigger, parents, later))
        } catch (e: Throwable) {
            // This ask cancelled goes on being cancelled; a cancellation from inside the fetch (a timeout) is a failure.
            if (cancelled(e)) throw e
            answer.complete(failedOutcome)
            onFailure(slot.shelf.key, e)
            lock.withLock { if (slot.ask == ask) failed(slot) }
            return
        }
        answer.complete(Outcome(ok = true, value = value))
        arrived(slot, ask, trigger, value)
    }

    /** [value], the answer of ask [ask], laid with whatever else waits: at once, or once no finger is on Home. */
    private suspend fun <T> arrived(slot: Slot<T>, ask: Int, trigger: Trigger, value: T) = lock.withLock {
        if (slot.ask != ask) return@withLock
        slot.incoming = Incoming(value, ask, trigger.asked)
        sweep()
    }

    /**
     * Every shelf with something to lay, top to bottom, so each is tidied against the shelves above it as they now
     * stand: an answer in, a row whose shelves above changed, a row kept for the next start to tidy again. What must wait
     * for no finger on Home waits, and the sweep runs again once the finger lifts. Under [lock].
     */
    private suspend fun sweep() {
        var waits = false
        for (slot in slots) if (lay(slot)) waits = true
        if (waits) waitForFinger()
        refreshDone()
    }

    /** What [slot] has to lay, if anything: true when it waits for no finger on Home. Under [lock]. */
    private suspend fun <T> lay(slot: Slot<T>): Boolean {
        val incoming = slot.incoming
        if (incoming != null) {
            val tidied = tidied(slot, incoming.value).getOrElse { e ->
                slot.incoming = null
                slot.stale = false
                failedTidy(slot, e)
                return false
            }
            val now = slot.state.value
            when {
                // His pick of 4 Dec 2026: the kept copy stays for the visit, an answer that came by itself is kept for the
                // next start. Nothing on screen changes, so nothing below is tidied again.
                keptStaysForVisit && now.kept && !incoming.asked -> {
                    slot.incoming = null
                    slot.stale = false
                    slot.raw = Raw(incoming.value, incoming.ask)
                    slot.rawShown = false
                    slot.answered = true
                    slot.state.value = now.copy(loading = false, failed = false)
                    keep(slot, tidied.shown)
                }
                swapsNow(slot, now.shown, tidied.shown) -> {
                    slot.incoming = null
                    slot.stale = false
                    slot.raw = Raw(incoming.value, incoming.ask)
                    slot.rawShown = true
                    put(slot, tidied, settles = true)
                }
                else -> return true
            }
            return false
        }
        val raw = slot.raw
        if (raw == null || !slot.rawShown) {
            // A kept copy on screen is what was shown, tidied then; under his pick the row kept for the next start behind
            // it is tidied and kept again for a retidy.
            if (raw != null && slot.rekeep) tidied(slot, raw.value).onSuccess { keep(slot, it.shown) }.onFailure { onFailure(slot.shelf.key, it) }
            slot.stale = false
            slot.rekeep = false
            return false
        }
        if (!slot.stale) return false
        val tidied = tidied(slot, raw.value).getOrElse { e ->
            slot.stale = false
            onFailure(slot.shelf.key, e)
            return false
        }
        val now = slot.state.value
        return when {
            // The same row: nothing written, nothing drawn again. What it took may still have changed for the rows below.
            tidied.shown == now.shown -> {
                slot.stale = false
                if (tidied.taken != slot.taken) {
                    slot.taken = tidied.taken
                    below(slot)
                }
                false
            }
            swapsNow(slot, now.shown, tidied.shown) -> {
                slot.stale = false
                put(slot, tidied, settles = raw.ask == slot.ask)
                false
            }
            else -> true
        }
    }

    /** The finger's watch, one at a time: a sweep once no finger is on Home. */
    private var waiter: Job? = null

    /** Under [lock]. */
    private fun waitForFinger() {
        if (waiter != null) return
        waiter = scope.launch(asks) {
            held.first { !it }
            lock.withLock {
                waiter = null
                sweep()
            }
        }
    }

    /**
     * Today's rule (KeptQuickPicks.swapsNow): at once onto an empty place, for an answer of nothing, for the same cards,
     * for cards only added after the ones on screen, or with no finger on Home.
     */
    private fun <T> swapsNow(slot: Slot<T>, shown: T?, next: T): Boolean =
        shown == null || next == null || slot.shelf.same(shown, next) || slot.shelf.extends(shown, next) || !held.value

    /** Under [lock]. */
    private suspend fun <T> tidied(slot: Slot<T>, value: T): Result<Tidied<T>> = try {
        Result.success(tidy.tidyTaking(slot.shelf.key, value, above(slot)))
    } catch (e: Throwable) {
        if (cancelled(e)) throw e
        Result.failure(e)
    }

    /** What the shelves above [slot] show now, top to bottom, and what each took from the rows below it. */
    private fun above(slot: Slot<*>): Above {
        val shown = LinkedHashMap<ShelfKey<*>, Any?>()
        val taken = HashMap<ShelfKey<*>, Any?>()
        for (other in slots) {
            if (other.index >= slot.index) break
            shown[other.shelf.key] = other.state.value.shown
            taken[other.shelf.key] = other.taken
        }
        return Above(shown, taken)
    }

    /**
     * [tidied] on screen, and what it took kept for the tidy of the shelves below, which are tidied again when either
     * changed. [settles]: it is the latest ask's answer, so the shelf is no longer loading nor failed; an older answer
     * tidied again while a newer ask runs leaves both as they are. What goes on screen is what the shelf keeps. Under
     * [lock].
     */
    private fun <T> put(slot: Slot<T>, tidied: Tidied<T>, settles: Boolean) {
        slot.answered = true
        val now = slot.state.value
        val changed = now.shown != tidied.shown || slot.taken != tidied.taken
        slot.taken = tidied.taken
        slot.state.value = ShelfState(
            shown = tidied.shown,
            kept = false,
            loading = if (settles) false else now.loading,
            failed = if (settles) false else now.failed,
        )
        keep(slot, tidied.shown)
        if (changed) below(slot)
    }

    /** [value] for the shelf to keep, in the order things were shown. */
    private fun <T> keep(slot: Slot<T>, value: T) {
        val shelf = slot.shelf
        keeps.trySend {
            try {
                shelf.keep(value)
            } catch (e: Throwable) {
                if (cancelled(e)) throw e
                onFailure(shelf.key, e)
            }
        }
    }

    /** Every shelf below [slot] that shows an answer, to be tidied again, when [slot]'s row is one their tidy reads. Under [lock]. */
    private fun below(slot: Slot<*>) {
        val reads = try {
            tidy.tidiesBelow(slot.shelf.key)
        } catch (e: Exception) {
            onFailure(slot.shelf.key, e)
            true
        }
        if (!reads) return
        for (other in slots) if (other.index > slot.index && other.raw != null && other.rawShown) other.stale = true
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
            // A row below already in was tidied against nothing here.
            below(slot)
            sweep()
        }
    }

    /** Under [lock]. */
    private fun refreshDone() {
        doneNow.value = onScreen.none { byKey.getValue(it).state.value.loading }
        busyNow.value = slots.any { it.state.value.loading }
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
            for (parent in slot.shelf.dependsOn + slot.shelf.waitsOn) place(byKey.getValue(parent))
            placing -= key
            placed += key
            out += slot
        }
        slots.forEach { place(it) }
        return out
    }
}
