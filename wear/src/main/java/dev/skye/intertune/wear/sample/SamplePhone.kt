/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.sample

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.Phone
import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.Home
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.ListPage
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Origin
import dev.skye.intertune.wearlink.PAGE_SIZE
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.Repeat
import dev.skye.intertune.wearlink.SearchResults
import kotlin.random.Random

/**
 * A phone made of [SampleData], standing in until the link exists. It does in a few lines what the
 * phone will do (a playlist starts at the row tapped, a song starts its radio, a skip moves along
 * the queue), so the screens can be tried for real: no network, no sound, nothing sent anywhere.
 */
class SamplePhone(
    status: LinkStatus = LinkStatus.OnPhone,
    nowPlaying: NowPlaying? = SampleData.nowPlaying,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : Phone {
    override var status by mutableStateOf(status)
        private set
    override var nowPlaying by mutableStateOf(nowPlaying)
        private set
    override var nowPlayingAt by mutableLongStateOf(clock())
        private set
    override val home: Home = SampleData.home

    private var queue: List<Item> = nowPlaying?.let { SampleData.songsOf(SampleData.morningRun.ref) } ?: emptyList()
    private val lists = mutableStateMapOf<Ref, ListPage>()

    // The made-up phone has Home, every list and the search at hand, so asking for them changes
    // nothing: the reads below make them up on the spot.
    override fun requestHome() = Unit

    override fun requestList(ref: Ref) = Unit

    override fun requestSearch(text: String) = Unit

    // Only read here, never written: the screens call this while they draw, and a write then
    // would make them draw again.
    override fun list(ref: Ref): ListPage? {
        if (ref.kind == Ref.Kind.QUEUE) return queuePage()
        return lists[ref] ?: page(ref, 0)
    }

    override fun loadMore(ref: Ref) {
        val loaded = lists[ref] ?: page(ref, 0)
        if (loaded.items.size >= loaded.total) return
        val next = page(ref, loaded.items.size)
        lists[ref] = loaded.copy(items = loaded.items + next.items)
    }

    /** Rows [from] onwards of [ref], at most a page, as the phone would answer GetList. */
    private fun page(ref: Ref, from: Int): ListPage {
        val heading = SampleData.heading(ref)
        if (ref.kind == Ref.Kind.ALL_PLAYLISTS) return heading
        val rows = SampleData.songsOf(ref)
        return heading.copy(from = from, total = maxOf(heading.total, rows.size), items = rows.drop(from).take(PAGE_SIZE))
    }

    /** The song playing and the next 20, as the phone sends the queue. */
    private fun queuePage(): ListPage? {
        val playing = nowPlaying ?: return null
        val from = playing.queueIndex
        return ListPage(0, Ref(Ref.Kind.QUEUE), playing.queueTitle, total = queue.size, from = from, items = queue.drop(from).take(21))
    }

    override fun search(text: String): SearchResults = SampleData.searchGlass.copy(query = text)

    override fun control(action: ControlAction) {
        val now = nowPlaying ?: return
        when (action) {
            ControlAction.PLAY -> update(now.copy(playing = true, positionMs = positionOf(now)))
            ControlAction.PAUSE -> update(now.copy(playing = false, positionMs = positionOf(now)))
            ControlAction.NEXT -> moveTo(now.queueIndex + 1)
            // As the phone's own button: back to the start of the song first, unless it has only just begun.
            ControlAction.PREVIOUS -> if (positionOf(now) > 3_000) update(now.copy(positionMs = 0)) else moveTo(now.queueIndex - 1)
            ControlAction.LIKE -> update(now.copy(liked = true))
            ControlAction.UNLIKE -> update(now.copy(liked = false))
            ControlAction.SHUFFLE_ON -> update(now.copy(shuffle = true))
            ControlAction.SHUFFLE_OFF -> update(now.copy(shuffle = false))
            ControlAction.REPEAT_OFF -> update(now.copy(repeat = Repeat.OFF))
            ControlAction.REPEAT_ALL -> update(now.copy(repeat = Repeat.ALL))
            ControlAction.REPEAT_ONE -> update(now.copy(repeat = Repeat.ONE))
            ControlAction.START_RADIO -> now.song?.let { start(radioFrom(it), 0, it.title) }
            ControlAction.ADD_TO_LIBRARY -> update(now.copy(inLibrary = true))
            ControlAction.REMOVE_FROM_LIBRARY -> update(now.copy(inLibrary = false))
            ControlAction.UNKNOWN -> Unit
        }
    }

    override fun volume(steps: Int) {
        val now = nowPlaying ?: return
        update(now.copy(volume = (now.volume + steps).coerceIn(0, now.volumeMax)), keepClock = true)
    }

    override fun play(ref: Ref, startIndex: Int, startSongId: String, shuffle: Boolean, origin: Origin, slot: Int) {
        when (ref.kind) {
            // A song plays as its radio, an artist as theirs, as on the phone.
            Ref.Kind.SONG -> SampleData.songs.firstOrNull { it.ref == ref }?.let { start(radioFrom(it), 0, it.title) }
            Ref.Kind.ARTIST -> {
                val name = SampleData.home.sections.flatMap { it.items }.plus(SampleData.searchGlass.items).firstOrNull { it.ref == ref }?.title ?: return
                start(SampleData.songs.sortedByDescending { it.artist == name }, 0, name)
            }
            else -> {
                val rows = SampleData.songsOf(ref)
                val title = SampleData.heading(ref).title
                if (shuffle) start(rows.shuffled(Random(rows.size)), 0, title, shuffle = true) else start(rows, startIndex, title)
            }
        }
    }

    override fun playQueueItem(index: Int) = moveTo(index)

    override fun retry() {
        status = LinkStatus.OnPhone
    }

    private fun radioFrom(song: Item): List<Item> = listOf(song) + SampleData.songs.filter { it != song }

    private fun start(rows: List<Item>, index: Int, title: String, shuffle: Boolean = false) {
        if (rows.isEmpty()) return
        queue = rows
        val song = rows[index.coerceIn(rows.indices)]
        val volume = nowPlaying ?: SampleData.nowPlaying
        update(
            NowPlaying(
                song = song,
                playing = true,
                durationMs = song.durationMs,
                shuffle = shuffle,
                queueTitle = title,
                queueVersion = (nowPlaying?.queueVersion ?: 0) + 1,
                queueIndex = index.coerceIn(rows.indices),
                queueSize = rows.size,
                volume = volume.volume,
                volumeMax = volume.volumeMax,
                colors = SampleData.colorsOf(song),
            ),
        )
    }

    private fun moveTo(index: Int) {
        val now = nowPlaying ?: return
        val target = when {
            index in queue.indices -> index
            now.repeat == Repeat.ALL && queue.isNotEmpty() -> Math.floorMod(index, queue.size)
            else -> return
        }
        val song = queue[target]
        update(
            now.copy(
                song = song,
                positionMs = 0,
                durationMs = song.durationMs,
                liked = false,
                inLibrary = false,
                queueIndex = target,
                colors = SampleData.colorsOf(song),
            ),
        )
    }

    private fun positionOf(now: NowPlaying) = now.positionAt(clock() - nowPlayingAt)

    /** Takes a new state as the phone would send it: read now, so it arrives with its clock at zero. */
    private fun update(next: NowPlaying, keepClock: Boolean = false) {
        if (keepClock) {
            nowPlaying = next
            return
        }
        nowPlaying = next.copy(positionAgeMs = 0)
        nowPlayingAt = clock()
    }
}
