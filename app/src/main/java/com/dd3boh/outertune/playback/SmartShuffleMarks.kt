/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

/**
 * What Smart Shuffle (Unreleased.SMART_SHUFFLE, SmartShuffle) keeps: the list each queue was started from ([lists]), the
 * run of each queue it is on in ([on]), the songs it put into each queue's run ([picks]), and each list's Not this one
 * ([notThis]). In the app's settings as "queue=value" strings, as Mix keeps its links (QueueLinks): the queues are in the
 * database, and a column there would need a migration. So a queue restored after a restart comes back with its marks.
 *
 * A queue's id is made from its title and comes back for another queue of the same name, and a run is one play of a
 * queue from the tap that started it (MultiQueueObject.runId): a mark is only ever read for the run it was made in, and
 * the marks of a queue gone from the board are dropped ([alive]). No Android, so a test holds it (SmartShuffleMarksTest).
 */
internal data class SmartShuffleMarks(
    val lists: Map<Long, String> = emptyMap(),
    val on: Map<Long, Long> = emptyMap(),
    val picks: Map<Long, Picks> = emptyMap(),
    /** Oldest first, the newest [NOT_THIS_KEPT] kept. */
    val notThis: List<NotThis> = emptyList(),
) {
    /** The songs Smart Shuffle put into a queue in its run [run], by id. */
    data class Picks(val run: Long, val ids: Set<String>)

    /** [id] was turned down with Not this one, at [at], for the list [list]: never suggested for that list again. */
    data class NotThis(val at: Long, val list: String, val id: String)

    /** Whether Smart Shuffle is on in [queue]'s run [run]. */
    fun isOn(queue: Long, run: Long): Boolean = on[queue] == run

    /** The songs Smart Shuffle put into [queue] in its run [run]. */
    fun picksOf(queue: Long, run: Long): Set<String> = picks[queue]?.takeIf { it.run == run }?.ids.orEmpty()

    /** The Not this one of [list]. */
    fun notThisFor(list: String): Set<String> = notThis.filter { it.list == list }.mapTo(HashSet()) { it.id }

    /**
     * [queue] started anew in the run [run], from [list] (null for a queue from no list): what its runs before had is
     * forgotten, and Smart Shuffle is on in this one only when [keepOn], a song picked from a list while it showed.
     * Only the queues [alive] keep their marks.
     */
    fun started(queue: Long, run: Long, list: String?, keepOn: Boolean, alive: Set<Long>): SmartShuffleMarks {
        // The function, not the parameter of the same name.
        val kept = this.alive(alive + queue)
        return kept.copy(
            lists = if (list == null) kept.lists - queue else kept.lists + (queue to list),
            on = if (keepOn && list != null) kept.on + (queue to run) else kept.on - queue,
            picks = kept.picks - queue,
        )
    }

    /** Smart Shuffle turned on in [queue]'s run [run]. */
    fun turnedOn(queue: Long, run: Long): SmartShuffleMarks {
        val picks = this.picks[queue]?.takeIf { it.run == run }?.let { this.picks } ?: (this.picks - queue)
        return copy(on = on + (queue to run), picks = picks)
    }

    /** Smart Shuffle turned off in [queue]; its songs stay marked until they leave ([unpicked]). */
    fun turnedOff(queue: Long): SmartShuffleMarks = copy(on = on - queue)

    /** [ids] put into [queue] in its run [run]. */
    fun picked(queue: Long, run: Long, ids: Collection<String>): SmartShuffleMarks {
        if (ids.isEmpty()) return this
        val before = picksOf(queue, run)
        return copy(picks = picks + (queue to Picks(run, before + ids)))
    }

    /** [ids] are Smart Shuffle's in [queue] no more: kept with the plus, turned down, or gone from the queue. */
    fun unpicked(queue: Long, ids: Collection<String>): SmartShuffleMarks {
        val now = picks[queue] ?: return this
        val left = now.ids - ids.toSet()
        return copy(picks = if (left.isEmpty()) picks - queue else picks + (queue to Picks(now.run, left)))
    }

    /** [id] turned down for [list] at [at], the newest [NOT_THIS_KEPT] kept. */
    fun dropped(list: String, id: String, at: Long): SmartShuffleMarks {
        val rest = notThis.filterNot { it.list == list && it.id == id }
        return copy(notThis = (rest + NotThis(at, list, id)).sortedBy { it.at }.takeLast(NOT_THIS_KEPT))
    }

    /** The Undo of [dropped]. */
    fun undropped(list: String, id: String): SmartShuffleMarks = copy(notThis = notThis.filterNot { it.list == list && it.id == id })

    /** Only the queues [queues] keep their marks; a list's Not this one is the list's, and stays. */
    fun alive(queues: Set<Long>): SmartShuffleMarks = copy(
        lists = lists.filterKeys { it in queues },
        on = on.filterKeys { it in queues },
        picks = picks.filterKeys { it in queues },
    )

    /** The four sets as the settings keep them. */
    class Encoded(val lists: Set<String>, val on: Set<String>, val picks: Set<String>, val notThis: Set<String>)

    fun encode() = Encoded(
        lists = lists.mapTo(HashSet()) { (queue, list) -> "$queue=$list" },
        on = on.mapTo(HashSet()) { (queue, run) -> "$queue=$run" },
        picks = picks.flatMapTo(HashSet()) { (queue, p) -> p.ids.map { "$queue=${p.run}=$it" } },
        notThis = notThis.mapTo(HashSet()) { "${it.at}=${it.list}=${it.id}" },
    )

    companion object {
        /** The Not this one kept, the newest: about a week of an evening's listening, a few dozen bytes each. */
        const val NOT_THIS_KEPT = 300

        /** The marks from the settings' four sets; anything unreadable is left out. */
        fun decode(lists: Set<String>?, on: Set<String>?, picks: Set<String>?, notThis: Set<String>?): SmartShuffleMarks {
            val l = lists.orEmpty().mapNotNull { s ->
                val queue = s.substringBefore('=', "").toLongOrNull() ?: return@mapNotNull null
                val list = s.substringAfter('=', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                queue to list
            }.toMap()
            val o = on.orEmpty().mapNotNull { s ->
                val queue = s.substringBefore('=', "").toLongOrNull() ?: return@mapNotNull null
                val run = s.substringAfter('=', "").toLongOrNull() ?: return@mapNotNull null
                queue to run
            }.toMap()
            val p = HashMap<Long, Picks>()
            for (s in picks.orEmpty()) {
                val parts = s.split('=', limit = 3)
                if (parts.size != 3 || parts[2].isEmpty()) continue
                val queue = parts[0].toLongOrNull() ?: continue
                val run = parts[1].toLongOrNull() ?: continue
                val had = p[queue]
                // One run a queue: a set written halfway between two runs keeps the newer.
                if (had == null || had.run < run) p[queue] = Picks(run, setOf(parts[2]))
                else if (had.run == run) p[queue] = Picks(run, had.ids + parts[2])
            }
            val n = notThis.orEmpty().mapNotNull { s ->
                val at = s.substringBefore('=', "").toLongOrNull() ?: return@mapNotNull null
                val rest = s.substringAfter('=', "")
                val list = rest.substringBeforeLast('=', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val id = rest.substringAfterLast('=', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                NotThis(at, list, id)
            }.sortedBy { it.at }.takeLast(NOT_THIS_KEPT)
            return SmartShuffleMarks(l, o, p, n)
        }
    }
}
