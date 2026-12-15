/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

/*
 * Home as a list of shelves, each with the copy it showed last and one source, and one run for every way in
 * (HomeRunner): step 1 of the rewrite of Home's loading for 0.14 (experiments/features/speed-1203/HOME-PATHS.md,
 * "Proposal: one pipeline"; Unreleased.HOME_PIPELINE). Plain Kotlin, so its rules are tested on the JVM; what each shelf
 * holds and where it asks is Home's own.
 */

/** A shelf's name, typed by what it holds, so a shelf that needs another's answer gets it as what it is. One key, one shelf. */
class ShelfKey<T>(val name: String) {
    override fun toString(): String = name
}

/**
 * Why Home loads: a start (a new view model), a return to Home, a pull, a mood chip, or a change the listener made (a
 * setting, the engine's chip or its lean, a song turned down). Each shelf says which ones ask it again ([Shelf.answers]).
 *
 * [fresh] asks the sources again rather than from what they keep, as a pull does: the engine builds anew, Discover and
 * Similar to ask again. [chip] is the params of the mood chip tapped, null for none or for the chip let go. [topic] is
 * what a start, a return or a change is about, where its kind alone does not say which shelves it asks.
 */
data class Trigger(val why: Why, val fresh: Boolean = false, val chip: String? = null, val topic: Topic? = null) {
    enum class Why { START, RETURN, PULL, CHIP, CHANGE }

    /** What a trigger is about, for each shelf to tell whether it is its own ([Shelf.answers]). Null: everything it asks. */
    enum class Topic {
        /** A start that comes back as it was left (the engine's row restored, as Battery use keeps it): nothing from YouTube. */
        AS_LEFT,

        /** Back to Home with Playing now due a new row (HomeViewModel.similarRebuildDue): the engine's row alone. */
        PLAYING_NOW,

        /** The engine's chip, its lean, or a seed turned down in Why these?: the engine's row. */
        ENGINE,

        /** A song or an artist turned down from a card's menu: Quick picks again, every row tidied at once. */
        EXCLUSION,

        /** Where similar songs come from, or Last.fm or ListenBrainz caught up: the engine's graph, Quick picks and Discover. */
        GRAPH,

        /** Discover's switch, or ListenBrainz's picks come in: Discover alone. */
        DISCOVER,
    }

    /**
     * The listener asked for something new. Only an answer to such a trigger takes a kept copy off the screen during a
     * visit, his pick of 4 Dec 2026 (HomeRunner's keptStaysForVisit); a start or a return comes by itself.
     */
    val asked: Boolean get() = why == Why.PULL || why == Why.CHIP || why == Why.CHANGE

    companion object {
        val START = Trigger(Why.START)
        val RETURN = Trigger(Why.RETURN)

        /** A pull is a start that asks again. */
        val PULL = Trigger(Why.PULL, fresh = true)

        fun chip(params: String?) = Trigger(Why.CHIP, chip = params)
        fun change(fresh: Boolean, topic: Topic? = null) = Trigger(Why.CHANGE, fresh = fresh, topic = topic)
    }
}

/** What a shelf's [Shelf.fetch] is given: why it runs, and the answers of the shelves it depends on or waits on. */
class ShelfInput internal constructor(
    val trigger: Trigger,
    private val parents: Map<ShelfKey<*>, Any?>,
    private val later: Map<ShelfKey<*>, suspend () -> Any?> = emptyMap(),
) {
    /**
     * The answer of [key], one of [Shelf.dependsOn], as fetched: that of its latest ask, this trigger's, or an older
     * trigger's when this one did not ask that shelf again.
     */
    @Suppress("UNCHECKED_CAST")
    operator fun <P> get(key: ShelfKey<P>): P {
        require(parents.containsKey(key)) { "$key is not a shelf this one depends on" }
        return parents[key] as P
    }

    /**
     * The answer of [key], one of [Shelf.waitsOn], once it is in: that of its latest ask, as for [get]. Null when that
     * ask failed or the shelf was never asked, so a shelf that can do without it goes on.
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun <P> await(key: ShelfKey<P>): P? {
        val wait = requireNotNull(later[key]) { "$key is not a shelf this one waits on" }
        return wait() as P?
    }
}

/**
 * One shelf of Home: a row, or a source rows are made from that Home does not draw (the feed's first answer). [T] is
 * what it shows; a nullable [T] lets an answer be nothing (YouTube sent no shelf), which is shown as nothing.
 */
interface Shelf<T> {
    val key: ShelfKey<T>

    /**
     * The shelves whose answers this one needs, as YouTube's Quick picks needs the feed's first continuation and Try
     * both the engine's row and YouTube's shelf. It is asked once they have answered, and not at all when one of them
     * failed: it then keeps what it shows. A trigger that asks a shelf again asks again every shelf depending on it.
     */
    val dependsOn: Set<ShelfKey<*>> get() = emptySet()

    /**
     * The shelves whose answers this one may need, as the engine's Quick picks needs YouTube's shelf only when the engine
     * has nothing: it starts without waiting for them and reads one with [ShelfInput.await] when it must, given null when
     * that one failed. A trigger that asks one of them again asks this one again too, as for [dependsOn].
     */
    val waitsOn: Set<ShelfKey<*>> get() = emptySet()

    /** The copy it showed last, read from disk (KeptQuickPicks generalised), or null: on screen from the first frame. */
    suspend fun kept(): T?

    /**
     * Its answer: the feed's first answer, the engine's build, a database query, a page of YouTube. A throw is a
     * failure, and the shelf keeps what it shows while the others go on. Cancelled when a newer trigger asks this shelf
     * again, or when Home's scope ends.
     */
    suspend fun fetch(input: ShelfInput): T

    /** Whether [trigger] asks this shelf again. Every trigger by default; a mood chip, only the feed's rows. */
    fun answers(trigger: Trigger): Boolean = true

    /** Whether two answers show the same cards: the same goes on screen at once, under a finger too. */
    fun same(a: T, b: T): Boolean = a == b

    /**
     * Whether [next] keeps everything [shown] shows where it is and only adds after it, as a page of the feed scrolled in
     * does: it goes on screen at once, under a finger too, as nothing moves under it.
     */
    fun extends(shown: T, next: T): Boolean = false

    /** Keeps [shown], an answer as it went on screen or was kept for the next start, for [kept] to read back. */
    suspend fun keep(shown: T) {}
}

/**
 * What the screen draws of a shelf. [shown] is its answer, its kept copy until then ([kept] true), or null: the skeleton
 * while [loading], nothing after. [loading] is true from a trigger that asks the shelf until its answer is on screen, is
 * kept for the next start, or fails. [failed]: its last ask failed, and it shows what it showed before.
 */
data class ShelfState<T>(val shown: T?, val kept: Boolean, val loading: Boolean, val failed: Boolean)

/** What the shelves above one show, top to bottom: what its answer is tidied against. */
class Above internal constructor(
    private val shown: Map<ShelfKey<*>, Any?>,
    private val takenBy: Map<ShelfKey<*>, Any?> = emptyMap(),
) {
    /** The shelves above, top to bottom. */
    val keys: List<ShelfKey<*>> get() = shown.keys.toList()

    /** What [key]'s shelf shows, null for nothing. */
    @Suppress("UNCHECKED_CAST")
    operator fun <P> get(key: ShelfKey<P>): P? = shown[key] as P?

    /**
     * What [key]'s row took from the rows below it when what it shows was tidied ([Tidied.taken]); null for a copy kept
     * from before this start, or a shelf whose tidy takes nothing.
     */
    fun taken(key: ShelfKey<*>): Any? = takenBy[key]
}

/**
 * An answer as tidied: [shown], what goes on screen, and [taken], what it takes from the rows below it, handed to their
 * tidy in [Above.taken]. Today's pass takes more than a row shows: every song a row kept, its pool's past the twenty on
 * screen too, leaves the rows below.
 */
class Tidied<T>(val shown: T, val taken: Any? = null)

/**
 * What every answer goes through before it is shown: today's tidy pass (HomeViewModel.tidyRowsNow with engine/Tidy.kt:
 * nothing just played, no song twice, no version beside its original, the bans and the AI filter), which checks a row
 * against the rows above it. The runner hands it one shelf at a time: an answer as it comes, and the shelves below an
 * answer tidied again from their own answers when what it shows or took changes ([tidiesBelow]).
 */
interface ShelfTidy {
    suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T

    /** [tidy], with what the row takes from the rows below it. By default [tidy]'s answer, taking nothing. */
    suspend fun <T> tidyTaking(key: ShelfKey<T>, answer: T, above: Above): Tidied<T> = Tidied(tidy(key, answer, above))

    /**
     * Whether what [key]'s shelf shows is read by the tidy of the shelves below it, as a row's songs are by every row
     * under it: only then is a new answer of it a reason to tidy them again. A source Home does not draw, and a row no
     * tidy reads, change no row below. Every shelf by default.
     */
    fun tidiesBelow(key: ShelfKey<*>): Boolean = true

    companion object {
        /** Every answer as it comes. */
        val NONE: ShelfTidy = object : ShelfTidy {
            override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T = answer
        }
    }
}
