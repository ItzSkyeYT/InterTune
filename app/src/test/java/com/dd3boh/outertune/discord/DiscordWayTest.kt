/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.constants.DiscordWayKey
import com.dd3boh.outertune.constants.OobeStatusKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The way to Discord as the setting keeps it (DiscordWay), and the switch there was before (DiscordWayFromSwitch): on, it
 * meant signed in to Discord, and whoever had it on keeps that way. Each launch is the settings file opened as the app
 * opens it and closed again, as NeverHeardToDiscoverTest does.
 */
class DiscordWayTest {

    @get:Rule
    val dir = TemporaryFolder()

    private val file: File by lazy { dir.root.resolve("settings.preferences_pb") }

    /** The old switch, by the name it was stored under. */
    private val switch = booleanPreferencesKey("discordPresence")

    private fun <T> open(newBuild: Boolean, block: suspend (DataStore<Preferences>) -> T): T {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        return try {
            val settings = PreferenceDataStoreFactory.create(migrations = if (newBuild) listOf(DiscordWayFromSwitch) else emptyList(), scope = scope) { file }
            runBlocking { block(settings) }
        } finally {
            runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
        }
    }

    private fun launch(then: (MutablePreferences) -> Unit = {}): Preferences =
        open(newBuild = true) { settings -> settings.data.first().also { settings.edit { then(it) } } }

    /** What an older build, or a backup of one, holds. */
    private fun olderBuildLeft(settings: (MutablePreferences) -> Unit) {
        open(newBuild = false) { older -> older.edit { settings(it) } }
    }

    private fun way(settings: Preferences) = DiscordWay.of(settings[DiscordWayKey])

    @Test
    fun `whoever had the switch on keeps their sign-in's way, and the switch is gone`() {
        olderBuildLeft { it[OobeStatusKey] = 4; it[switch] = true }
        val first = launch()
        assertEquals(DiscordWay.SIGNED_IN, way(first))
        assertNull(first[switch])
        assertEquals("another setting was touched", 4, first[OobeStatusKey])
        assertEquals("it stays at the next launch", DiscordWay.SIGNED_IN, way(launch()))
    }

    @Test
    fun `the switch off, or never touched, is off, and never the sign-in`() {
        olderBuildLeft { it[switch] = false }
        val off = launch()
        assertEquals(DiscordWay.OFF, way(off))
        assertNull(off[switch])
        assertNull("nothing is written for someone who never turned it on", off[DiscordWayKey])

        file.delete()
        olderBuildLeft { it[OobeStatusKey] = 4 }
        assertEquals(DiscordWay.OFF, way(launch()))
    }

    @Test
    fun `it is moved once, so a way picked afterwards stays`() {
        olderBuildLeft { it[switch] = true }
        assertEquals(DiscordWay.SIGNED_IN, way(launch { it[DiscordWayKey] = DiscordWay.APP.name }))
        assertEquals(DiscordWay.APP, way(launch { it[DiscordWayKey] = DiscordWay.OFF.name }))
        assertEquals(DiscordWay.OFF, way(launch()))
    }

    @Test
    fun `a way already picked is never written over by the old switch, and an old backup is moved as it is read`() {
        olderBuildLeft { it[DiscordWayKey] = DiscordWay.APP.name; it[switch] = true }
        val both = launch()
        assertEquals(DiscordWay.APP, way(both))
        assertNull(both[switch])
        // A backup of the older build restored over it: the settings file is that build's again.
        file.delete()
        olderBuildLeft { it[switch] = true }
        assertEquals(DiscordWay.SIGNED_IN, way(launch()))
    }

    @Test
    fun `the app's settings file runs it`() {
        val source = File("src/main/java/com/dd3boh/outertune/utils/DataStore.kt").readText()
        val migrations = Regex("produceMigrations = \\{ listOf\\(([^)]*)\\)").find(source)!!.groupValues[1].split(',').map { it.trim() }
        assertTrue(migrations.toString(), DiscordWayFromSwitch::class.simpleName in migrations)
    }

    @Test
    fun `a name this version doesn't know is off, never the sign-in`() {
        assertEquals(DiscordWay.OFF, DiscordWay.of(null))
        assertEquals(DiscordWay.OFF, DiscordWay.of(""))
        assertEquals(DiscordWay.OFF, DiscordWay.of("SOMETHING_NEWER"))
        for (way in DiscordWay.entries) assertEquals(way, DiscordWay.of(way.name))
    }

    @Test
    fun `signing out turns Discord off only where the sign-in was the way`() {
        assertEquals(DiscordWay.OFF, DiscordWay.afterSignOut(DiscordWay.SIGNED_IN))
        // A sign-in still kept beside the Discord app's way: ending it leaves that way on.
        assertEquals(DiscordWay.APP, DiscordWay.afterSignOut(DiscordWay.APP))
        assertEquals(DiscordWay.OFF, DiscordWay.afterSignOut(DiscordWay.OFF))
        val account = File("src/main/java/com/dd3boh/outertune/discord/DiscordAccount.kt").readText()
        assertTrue("context.dataStore.edit { it[DiscordWayKey] = DiscordWay.afterSignOut(DiscordWay.of(it[DiscordWayKey])).name }" in account.lines().map { it.trim() })
    }

    @Test
    fun `each line is on only for its own way, whatever else is there`() {
        for (way in DiscordWay.entries) {
            // A sign-in kept and the add-on installed, both: only the way chosen counts.
            val signIn = way.forSignIn(signedIn = true, historyPaused = false)
            val addon = way.forAddon(ready = true, historyPaused = false)
            assertEquals("$way", way == DiscordWay.SIGNED_IN, signIn.on)
            assertEquals("$way", way == DiscordWay.APP, addon.on)
            assertFalse("$way: both at once", signIn.on && addon.on)
        }
    }
}
