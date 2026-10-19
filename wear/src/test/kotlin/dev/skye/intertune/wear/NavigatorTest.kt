/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import dev.skye.intertune.wearlink.Ref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavigatorTest {

    private fun Navigator.screens() = stack.map { it.screen }

    private val morningRun = Screen.Browse(Ref(Ref.Kind.PLAYLIST, "morning-run"))

    @Test
    fun `swiping back never takes the last screen away`() {
        val nav = Navigator(listOf(Screen.Start))
        assertNull(nav.pop())
        assertEquals(listOf(Screen.Start), nav.screens())
    }

    @Test
    fun `starting something from deeper in goes back down to Now playing`() {
        val nav = Navigator(listOf(Screen.Start, Screen.NowPlaying))
        nav.push(Screen.More)
        nav.push(Screen.Volume)
        val dropped = nav.showNowPlaying()
        assertEquals(listOf(Screen.Start, Screen.NowPlaying), nav.screens())
        assertEquals(listOf(Screen.More, Screen.Volume), dropped.map { it.screen })
    }

    @Test
    fun `starting a playlist opens Now playing over it, so back returns to the playlist`() {
        val nav = Navigator(listOf(Screen.Start))
        nav.push(morningRun)
        nav.showNowPlaying()
        assertEquals(listOf(Screen.Start, morningRun, Screen.NowPlaying), nav.screens())
        nav.pop()
        assertEquals(listOf(Screen.Start, morningRun), nav.screens())
    }

    @Test
    fun `the same screen twice keeps two states`() {
        val nav = Navigator(listOf(Screen.Start))
        nav.push(morningRun)
        nav.push(morningRun)
        assertEquals(3, nav.stack.map { it.key }.toSet().size)
    }
}
