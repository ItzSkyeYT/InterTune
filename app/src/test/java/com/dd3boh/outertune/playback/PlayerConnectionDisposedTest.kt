/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import com.dd3boh.outertune.extensions.innerScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every unlock brings a new controller and with it a new PlayerConnection. The one before must stop
 * listening to the player, or each lock and unlock left one more listener rebuilding the queue on
 * every change (found 30 Oct 2026 while chasing the queue's flash on unlock).
 */
class PlayerConnectionDisposedTest {
    private val main = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()

    @Test
    fun `the connection before is disposed when a new controller comes`() {
        val callback = main.substringAfter("controllerViewModel.addControllerCallback(lifecycle) { controller, _ ->").substringBefore("\n        }")
        val dispose = callback.indexOf("playerConnection?.dispose()")
        val make = callback.indexOf("playerConnection = PlayerConnection(")
        assertTrue("no dispose before the new connection", dispose in 0 until make)
    }

    @Test
    fun `the connection is disposed when the activity goes`() {
        val destroy = main.substringAfter("override fun onDestroy()").substringBefore("super.onDestroy()")
        assertTrue(destroy.indexOf("playerConnection?.dispose()") in 0 until destroy.indexOf("playerConnection = null"))
    }

    private val connection = File("src/main/java/com/dd3boh/outertune/playback/PlayerConnection.kt").readText()

    @Test
    fun `dispose takes the listener off the player`() {
        assertTrue(connection.substringAfter("fun dispose()").substringBefore("}").contains("player.removeListener(this)"))
    }

    @Test
    fun `what the connection watches ends with it, so nothing keeps it nor the service it was made for`() {
        // 21 Dec 2026, #463 #493 #495 (out of memory on phones that give an app 128 MB): the room's watch never ends, and on
        // the view model's scope it kept the connection of every return to the app, and each one's service.
        assertTrue("private val watching = scope.innerScope()" in connection)
        assertTrue(connection.substringAfter("fun dispose()").substringBefore("}").contains("watching.cancel()"))
        assertTrue(Regex("""watching\.launch \{\s*service\.together\.flatMapLatest \{""").containsMatchIn(connection))
        assertEquals("a flow shared for as long as the screen", 0, Regex("""stateIn\(\s*scope\b""").findAll(connection).count())
        assertEquals(1, Regex("""stateIn\(\s*watching\b""").findAll(connection).count())
        // Of the two left on the screen's scope, both end by themselves: the saved queue read at the start, a room's play.
        assertEquals(2, Regex("""\bscope\.launch \{""").findAll(connection).count())
    }

    @Test
    fun `a scope inside another ends alone and leaves nothing in it`() {
        val screen = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val room = MutableStateFlow(0)
        repeat(3) {
            val watching = screen.innerScope()
            watching.launch { room.collect {} }
            assertEquals(1, room.subscriptionCount.value)
            watching.cancel()
            assertEquals(0, room.subscriptionCount.value)
        }
        assertEquals(0, screen.coroutineContext.job.children.count())
        assertTrue(screen.isActive)
        // And with the one around it.
        val last = screen.innerScope()
        screen.cancel()
        assertFalse(last.isActive)
    }
}
