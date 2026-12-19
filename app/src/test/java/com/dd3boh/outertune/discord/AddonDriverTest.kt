/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.together.JoinOffer
import com.dd3boh.outertune.discord.AddonDriver.Input
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What InterTune for Discord is handed over a whole run, with the phone and the add-on played by the test (AddonDriver):
 * bound only while something shows, handed the song once it is there and again whenever it comes back, cleared and let go
 * as soon as nothing shows.
 */
class AddonDriverTest {

    /** The phone and the add-on: what the driver asks of them is written down, and its timers wait for the test to run them. */
    private class Phone : AddonDriver.Host {
        var following = false
        var playing = PlayerSnapshot(null, false, PlayState.IDLE, 0, 0, 1f, 0, null)

        /** What was asked of the add-on, in order: bind, unbind, the title of a song handed over, or clear. */
        val asked = mutableListOf<String>()
        val songs = mutableListOf<PresenceActivity>()

        /** Whether the add-on's service is there to take a song. */
        var there = false
        val wakes = HashMap<Any, Pair<Long, Input>>()

        override fun follow(on: Boolean) {
            following = on
        }

        override fun player() = playing

        override fun bind() {
            asked += "bind"
        }

        override fun unbind() {
            asked += "unbind"
            there = false
        }

        override fun send(activity: PresenceActivity?): Boolean {
            if (!there) return false
            asked += activity?.details ?: "clear"
            if (activity != null) songs += activity
            return true
        }

        override fun wake(key: Any, at: Long, input: Input) {
            wakes[key] = at to input
        }

        override fun cancelWakes() = wakes.clear()
    }

    private val phone = Phone()
    private val driver = AddonDriver(phone, PresenceLabels(listenTogether = "Listen together", listenTogetherWith = "Listen together · %d in the room", openInApp = "Open in InterTune"))
    private var now = 0L
    private val on = AddonDriver.Settings(on = true, ready = true, historyPaused = false)

    private fun playing(title: String = "Song", positionMs: Long = 0) = PlayerSnapshot(
        song = PresenceSong(
            id = "dQw4w9WgXcQ", title = title, artists = listOf("Artist"), album = "Album",
            cover = "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", page = "https://intertune.app/s/v/dQw4w9WgXcQ", local = false, knownLengthMs = 0,
        ),
        meansToPlay = true,
        state = PlayState.READY,
        positionMs = positionMs,
        durationMs = 200_000,
        speed = 1f,
        readAt = 1_700_000_000_000 + now,
        pausedAt = null,
    )

    private fun give(input: Input) = driver.handle(input, now)

    private fun play(title: String = "Song") {
        phone.playing = playing(title)
        give(Input.Played)
    }

    private fun pause() {
        phone.playing = phone.playing.copy(meansToPlay = false)
        give(Input.Played)
    }

    /** The queue ends: the player stops with nothing more to play. */
    private fun end() {
        phone.playing = phone.playing.copy(meansToPlay = false, state = PlayState.ENDED)
        give(Input.Played)
    }

    /** The add-on's service comes up. */
    private fun comes() {
        phone.there = true
        give(Input.Connected)
    }

    /** It goes: killed, stopped or updated. */
    private fun goes() {
        phone.there = false
        give(Input.Lost)
    }

    /** Time goes on to [until], each timer due on the way run in its turn. */
    private fun passTo(until: Long) {
        while (true) {
            val next = phone.wakes.entries.filter { it.value.first <= until }.minByOrNull { it.value.first } ?: break
            val (at, input) = next.value
            phone.wakes.remove(next.key)
            now = maxOf(now, at)
            give(input)
        }
        now = until
    }

    /** Music plays, the add-on comes up, and the song shows. */
    private fun startShowing() {
        give(Input.Changed(on))
        play()
        assertEquals(listOf("bind"), phone.asked)
        now += 300
        comes()
        assertEquals(listOf("bind", "Song"), phone.asked)
        phone.asked.clear()
    }

    @Test
    fun `nothing is bound until a song plays`() {
        give(Input.Changed(on))
        assertTrue(phone.following)
        assertEquals(emptyList<String>(), phone.asked)
        play()
        assertEquals(listOf("bind"), phone.asked)
        // Not said to it before it is there.
        assertTrue(phone.songs.isEmpty())
        comes()
        val song = phone.songs.single()
        assertEquals("Song", song.details)
        assertEquals("Artist", song.state)
        assertEquals("the cover's own address", "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj", song.largeImage)
        assertEquals(listOf("Open in InterTune"), song.buttons.map { it.label })
    }

    @Test
    fun `with Discord off, another way chosen, the add-on missing or history paused, the player isn't even followed`() {
        for (settings in listOf(on.copy(on = false), on.copy(ready = false), on.copy(historyPaused = true))) {
            give(Input.Changed(settings))
            assertFalse("$settings", phone.following)
            play()
            passTo(now + 10 * 60_000)
            assertEquals("$settings", emptyList<String>(), phone.asked)
        }
    }

    @Test
    fun `a pause shows the song as paused after its grace for as long as it lasts`() {
        startShowing()
        now = 30_000
        pause()
        passTo(now + PresencePlan.PAUSE_GRACE_MS - 1)
        assertEquals("a passing pause does not flicker", emptyList<String>(), phone.asked)
        passTo(now + 1)
        assertEquals(listOf("Song"), phone.asked)
        val paused = phone.songs.last()
        assertEquals(DiscordApp.PAUSED_ASSET, paused.smallImage)
        assertNull("no time bar while paused", paused.start)
        passTo(now + 60 * 60_000)
        assertEquals("nothing more, and the add-on is kept", listOf("Song"), phone.asked)

        // Playing again: the time bar again.
        phone.asked.clear()
        play()
        passTo(now + 60_000)
        assertEquals(listOf("Song"), phone.asked)
        assertTrue(phone.songs.last().start != null)
    }

    @Test
    fun `with Hide it while paused, the song goes once the pause's grace is over and the add-on is let go, and comes back as the music goes on`() {
        startShowing()
        give(Input.Changed(on.copy(hidePaused = true)))
        assertEquals("nothing changes while it plays", emptyList<String>(), phone.asked)

        now = 30_000
        pause()
        passTo(now + PresencePlan.PAUSE_GRACE_MS - 1)
        assertEquals("a passing pause does not flicker", emptyList<String>(), phone.asked)
        passTo(now + 1)
        assertEquals(listOf("clear", "unbind"), phone.asked)
        passTo(now + 60 * 60_000)
        assertEquals("nothing more for as long as the pause lasts", listOf("clear", "unbind"), phone.asked)

        // The music goes on: bound again, and handed the song with its time bar.
        phone.asked.clear()
        play()
        comes()
        assertEquals(listOf("bind", "Song"), phone.asked)
        assertTrue(phone.songs.last().start != null)

        // Turned off during a pause, the song shows as paused, at the pace's next turn; turned on again, it goes.
        phone.asked.clear()
        now += 30_000
        pause()
        passTo(now + PresencePlan.PAUSE_GRACE_MS)
        give(Input.Changed(on))
        comes()
        passTo(now + PresencePacer.GAP_MS)
        assertEquals(listOf("clear", "unbind", "bind", "Song"), phone.asked)
        assertEquals(DiscordApp.PAUSED_ASSET, phone.songs.last().smallImage)
        give(Input.Changed(on.copy(hidePaused = true)))
        assertEquals(listOf("clear", "unbind", "bind", "Song", "clear", "unbind"), phone.asked)
    }

    @Test
    fun `the end of the queue takes the song down and lets the add-on go, and nothing is left waiting`() {
        startShowing()
        now = 30_000
        end()
        assertEquals(listOf("clear", "unbind"), phone.asked)
        assertTrue("a timer is left", phone.wakes.isEmpty())
        passTo(now + 60 * 60_000)
        assertEquals(listOf("clear", "unbind"), phone.asked)

        // Music again: bound again, and handed the song again.
        phone.asked.clear()
        play()
        comes()
        assertEquals(listOf("bind", "Song"), phone.asked)
    }

    @Test
    fun `a pause shorter than its grace changes nothing`() {
        startShowing()
        now = 30_000
        pause()
        now += 2_000
        phone.playing = playing(positionMs = 30_000)
        give(Input.Played)
        passTo(now + 60_000)
        assertFalse("unbind" in phone.asked)
        assertFalse("clear" in phone.asked)
    }

    @Test
    fun `the end of the queue, and a podcast episode, take the song down at once`() {
        startShowing()
        now = 10_000
        phone.playing = playing().copy(state = PlayState.ENDED)
        give(Input.Played)
        assertEquals(listOf("clear", "unbind"), phone.asked)

        phone.asked.clear()
        now = 20_000
        play()
        comes()
        phone.playing = playing("Episode 3").let { it.copy(song = it.song!!.copy(episode = true)) }
        give(Input.Played)
        assertEquals(listOf("bind", "Song", "clear", "unbind"), phone.asked)
        assertTrue(phone.songs.none { it.details == "Episode 3" })
    }

    @Test
    fun `the next song goes over the same binding, and ten quick skips land on the last one`() {
        startShowing()
        for (i in 1..10) {
            now += 300
            play("Song $i")
        }
        assertEquals("sent before the pace allows", emptyList<String>(), phone.asked)
        passTo(now + 5_000)
        assertEquals(listOf("Song 10"), phone.asked)
    }

    @Test
    fun `killed and brought back by Android, it is handed the song again without being bound again`() {
        startShowing()
        now = 60_000
        goes()
        now += 1_000
        comes()
        assertEquals(listOf("Song"), phone.asked)
        // The wait it had for coming back does nothing more.
        passTo(now + 5 * 60_000)
        assertEquals(listOf("Song"), phone.asked)
    }

    @Test
    fun `gone for good, as after an update, it is bound afresh, each try waiting longer, a minute at most`() {
        startShowing()
        now = 60_000
        val lostAt = now
        goes()
        // Android says some losses twice: disconnected, then the binding dead. It counts once.
        goes()
        val tries = mutableListOf<Long>()
        while (tries.size < 8) {
            val before = phone.asked.count { it == "bind" }
            passTo(phone.wakes.values.minOf { it.first })
            if (phone.asked.count { it == "bind" } > before) tries += now - lostAt
        }
        assertEquals(listOf(2_000L, 6_000L, 14_000L, 30_000L, 62_000L, 122_000L, 182_000L, 242_000L), tries)
        assertEquals("each one let go first", List(8) { listOf("unbind", "bind") }.flatten(), phone.asked)

        // Back at last: the song at once, and after a good while there the next loss waits the least again.
        phone.asked.clear()
        comes()
        assertEquals(listOf("Song"), phone.asked)
        now += AddonDriver.STEADY_MS
        goes()
        assertEquals(now + AddonDriver.FIRST_WAIT_MS, phone.wakes.values.minOf { it.first })
    }

    @Test
    fun `one that stops again each time it comes back is left longer and longer, a minute at most`() {
        startShowing()
        now = 60_000
        val waits = (1..6).map {
            goes()
            val wait = phone.wakes.values.minOf { it.first } - now
            passTo(now + wait)
            comes()
            now += 100
            wait
        }
        // Binding it afresh and losing it again both count.
        assertEquals(listOf(2_000L, 8_000L, 32_000L, 60_000L, 60_000L, 60_000L), waits)
    }

    @Test
    fun `put to sleep by the phone, it is tried a minute apart at most, and bound at once when the phone says it woke`() {
        startShowing()
        now = 60_000
        give(Input.Changed(on.copy(awake = false)))
        goes()
        passTo(now + 10 * 60_000)
        // The player is followed and the song kept: a phone that never says it woke has it back within the minute.
        assertTrue(phone.following)
        val tries = phone.asked.count { it == "bind" }
        assertTrue("tried $tries times in ten minutes", tries in 10..15)
        assertTrue(phone.wakes.values.minOf { it.first } - now <= AddonDriver.MAX_WAIT_MS)

        phone.asked.clear()
        now += 1_000
        give(Input.Changed(on))
        assertEquals("not at the end of the wait it had", listOf("unbind", "bind"), phone.asked)
        assertEquals(now + AddonDriver.FIRST_WAIT_MS, phone.wakes.values.minOf { it.first })
        comes()
        assertEquals(listOf("unbind", "bind", "Song"), phone.asked)
    }

    @Test
    fun `said to sleep or to be awake while it shows a song, or with nothing to show, nothing is bound for it`() {
        startShowing()
        give(Input.Changed(on.copy(awake = false)))
        give(Input.Changed(on))
        assertEquals(emptyList<String>(), phone.asked)
        end()
        passTo(now + 10 * 60_000)
        phone.asked.clear()
        give(Input.Changed(on.copy(awake = false)))
        give(Input.Changed(on))
        assertEquals(emptyList<String>(), phone.asked)
        assertTrue(phone.wakes.isEmpty())
    }

    @Test
    fun `the queue ended while it is gone, it is let go and never bound for a clear`() {
        startShowing()
        now = 60_000
        goes()
        end()
        passTo(now + 10 * 60_000)
        assertFalse("bind" in phone.asked)
        assertEquals("unbind", phone.asked.last())
        assertFalse("clear" in phone.asked)
        assertTrue(phone.wakes.isEmpty())
    }

    @Test
    fun `turned off, or the other way picked, the song goes at once and the player is no longer followed`() {
        startShowing()
        give(Input.Changed(on.copy(on = false)))
        assertEquals(listOf("clear", "unbind"), phone.asked)
        assertFalse(phone.following)
        assertTrue(phone.wakes.isEmpty())
    }

    @Test
    fun `the add-on removed, it is let go, and installed again, it is handed what plays`() {
        startShowing()
        now = 60_000
        goes()
        give(Input.Changed(on.copy(ready = false)))
        assertEquals(listOf("unbind"), phone.asked)
        passTo(now + 10 * 60_000)
        assertEquals(listOf("unbind"), phone.asked)
        give(Input.Changed(on))
        comes()
        assertEquals(listOf("unbind", "bind", "Song"), phone.asked)
    }

    @Test
    fun `Listen together comes with a door to ask at, counts who is in the room, and goes with it`() {
        startShowing()
        now = 10_000
        val link = "https://intertune.app/listen/#${"ab12".repeat(16)}"
        give(Input.Join(JoinOffer(link, people = 0)))
        assertEquals(listOf("Listen together", "Open in InterTune"), phone.songs.last().buttons.map { it.label })
        now = 11_000
        give(Input.Join(JoinOffer(link, people = 2)))
        passTo(now + PresencePacer.GAP_MS)
        assertEquals(listOf("Listen together · 2 in the room", "Open in InterTune"), phone.songs.last().buttons.map { it.label })
        give(Input.Join(null))
        passTo(now + PresencePacer.GAP_MS)
        assertEquals(listOf("Open in InterTune"), phone.songs.last().buttons.map { it.label })
        assertEquals(4, phone.songs.size)
    }

    @Test
    fun `the music service ending takes the song down, and nothing is heard after`() {
        startShowing()
        driver.end(now)
        assertEquals(listOf("clear", "unbind"), phone.asked)
        assertFalse(phone.following)
        phone.asked.clear()
        play("Another")
        comes()
        passTo(now + 10 * 60_000)
        assertEquals(emptyList<String>(), phone.asked)
    }

    @Test
    fun `never more than 5 updates in 20 seconds, clears counted`() {
        give(Input.Changed(on))
        val at = mutableListOf<Long>()
        var seen = 0
        // Two minutes of a new song every second, stopped for good and started again now and then.
        for (second in 1..120) {
            now = maxOf(now, second * 1_000L)
            if (second % 17 == 0) {
                phone.playing = playing().copy(state = PlayState.ENDED)
                give(Input.Played)
            } else {
                play("Song $second")
                if (!phone.there) comes()
            }
            passTo(second * 1_000L + 999)
            val updates = phone.asked.count { it != "bind" && it != "unbind" }
            repeat(updates - seen) { at += now }
            seen = updates
        }
        assertTrue(at.size > 15)
        // A clear is never held back, so one may come on top of five; the songs after it wait for it.
        for (start in at) assertTrue("${at.count { it >= start && it < start + 20_000 }} from $start", at.count { it >= start && it < start + 20_000 } <= 6)
    }
}
