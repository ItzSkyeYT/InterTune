/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Ref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What plays goes to the watch on each change, at most four times a second, and never for the clock alone. */
class PushGateTest {

    private var now = 10_000L
    private val gate = PushGate(minGapMs = 250) { now }
    private val song = Item(Ref(Ref.Kind.SONG, "s"), "Glass Harbour", "Lumen Coast")
    private val playing = NowPlaying(song, playing = true, positionMs = 1_000, durationMs = 238_000, volume = 7, volumeMax = 15)

    private fun sent(decision: PushGate.Decision): NowPlaying? = (decision as? PushGate.Decision.Now)?.nowPlaying

    @Test
    fun `the first state goes at once, and the same state again does not`() {
        assertEquals(playing, sent(gate.offer(playing)))
        now += 1_000
        assertEquals(PushGate.Decision.Nothing, gate.offer(playing.copy(positionMs = 2_000)))
    }

    @Test
    fun `buffering moves nothing but the position, so it sends nothing`() {
        gate.offer(playing)
        // The player stalls and goes on: playing all along, as the phone's button shows it.
        for (step in 1..20) {
            now += 100
            assertEquals(PushGate.Decision.Nothing, gate.offer(playing.copy(positionMs = 1_000L + step * 50)))
        }
    }

    @Test
    fun `changes come at most four a second, the last one sent when the gap is over`() {
        gate.offer(playing)
        now += 50
        val later = gate.offer(playing.copy(volume = 8))
        assertTrue(later is PushGate.Decision.Later)
        assertEquals(200L, (later as PushGate.Decision.Later).delayMs)
        now += 50
        // More changes while it waits are taken by the one send owed.
        assertEquals(PushGate.Decision.Nothing, gate.offer(playing.copy(volume = 9)))
        now += 150
        val newest = playing.copy(volume = 10)
        assertEquals(newest, sent(gate.due(newest)))
    }

    @Test
    fun `a change every tenth of a second for three seconds makes four sends a second, not thirty`() {
        gate.offer(playing)
        var sends = 1
        var volume = 0
        var dueAt: Long? = null
        var nextChange = now + 100
        val end = now + 3_000
        // The phone's main thread, as WatchNowPlaying drives the gate: changes, and the sends owed when due.
        while (true) {
            now = listOfNotNull(nextChange, dueAt).min()
            if (now > end) break
            if (dueAt == now) {
                dueAt = null
                when (val d = gate.due(playing.copy(volume = volume))) {
                    is PushGate.Decision.Now -> sends++
                    is PushGate.Decision.Later -> dueAt = now + d.delayMs
                    PushGate.Decision.Nothing -> Unit
                }
            }
            if (nextChange == now) {
                volume++
                nextChange += 100
                when (val d = gate.offer(playing.copy(volume = volume))) {
                    is PushGate.Decision.Now -> sends++
                    is PushGate.Decision.Later -> if (dueAt == null) dueAt = now + d.delayMs
                    PushGate.Decision.Nothing -> Unit
                }
            }
        }
        assertTrue("$sends sends in three seconds", sends in 11..13)
    }

    @Test
    fun `a change undone before its send is owed no send`() {
        gate.offer(playing)
        now += 10
        assertTrue(gate.offer(playing.copy(liked = true)) is PushGate.Decision.Later)
        now += 10
        gate.offer(playing)
        now += 300
        assertEquals(PushGate.Decision.Nothing, gate.due(playing))
    }

    @Test
    fun `a seek is told even though only the position changed`() {
        gate.offer(playing)
        now += 1_000
        val jumped = playing.copy(positionMs = 120_000)
        assertEquals(jumped, sent(gate.offer(jumped, seek = true)))
        // A seek inside the gap is owed, and not forgotten when nothing else changes after it.
        now += 20
        assertTrue(gate.offer(playing.copy(positionMs = 30_000), seek = true) is PushGate.Decision.Later)
        now += 20
        assertEquals(PushGate.Decision.Nothing, gate.offer(playing.copy(positionMs = 30_040)))
        now += 300
        assertEquals(30_400L, sent(gate.due(playing.copy(positionMs = 30_400)))?.positionMs)
    }

    @Test
    fun `the drift of the watch's clock from the phone's is measured from the last state sent`() {
        gate.offer(playing)
        now += 2_000
        // The watch has the song at 3 s; the phone buffered for one and a half and is at 1.5 s.
        assertEquals(1_500L, gate.drift(playing.copy(positionMs = 1_500)))
        assertEquals(0L, gate.drift(playing.copy(positionMs = 3_000)))
        // Another song has no drift: it is told as a change anyway.
        assertEquals(0L, gate.drift(playing.copy(song = Item(Ref(Ref.Kind.SONG, "t"), "Tidewater"), positionMs = 0)))
    }

    @Test
    fun `a watch that has just opened is told whatever there is`() {
        gate.offer(playing)
        gate.reset()
        assertEquals(playing, sent(gate.offer(playing)))
    }
}
