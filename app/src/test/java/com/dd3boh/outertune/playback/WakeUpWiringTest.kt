/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Wake up to music (#435) where it meets Android: what a release leaves out, and the order things happen in. */
class WakeUpWiringTest {
    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()
    private fun strings(dir: String) = File("src/main/res/$dir/strings-ot.xml").readText()

    @Test
    fun `a release that holds it back asks for no alarms and hears none`() {
        val main = File("src/main/AndroidManifest.xml").readText()
        assertTrue("android.permission.SCHEDULE_EXACT_ALARM" in main)
        assertTrue("android:name=\".playback.WakeUpReceiver\"\n            android:exported=\"false\"" in main)
        // The kind for clock apps is granted unasked and can't be turned off: never that one.
        assertFalse(Regex("""uses-permission[^>]*USE_EXACT_ALARM""").containsMatchIn(main))
        val release = File("src/release/AndroidManifest.xml").readText()
        val shipped = "val WAKE_UP = true" in source("constants/Unreleased.kt")
        for (name in listOf("android.permission.SCHEDULE_EXACT_ALARM", "com.dd3boh.outertune.playback.WakeUpReceiver"))
            assertEquals(name, !shipped, Regex("""android:name="${Regex.escape(name)}"\s+tools:node="remove"""").containsMatchIn(release))
    }

    @Test
    fun `the alarm clears what is armed before it presses play`() {
        // Else the music it starts would be taken for music put on by hand, with the wake-up still armed.
        val play = source("playback/WakeUpAlarm.kt").substringAfter("WakeUp.Verdict.PLAY -> {")
        val cleared = play.indexOf("it[WakeUpArmedKey] = WakeUp.NONE")
        assertTrue(cleared in 0 until play.indexOf("WakeUpAlarm.play(context)"))
    }

    @Test
    fun `the alarm's start is in the foreground before it asks for the sound`() {
        // Android 17 refuses the sound to a background start whose service is not in the foreground yet.
        val service = source("playback/MusicService.kt")
        val start = service.substringAfter("override fun onStartCommand(").substringBefore("return super.onStartCommand")
        assertTrue("val wakesUp = Unreleased.WAKE_UP && WakeUpAlarm.isWakeUp(intent)" in start)
        assertTrue("atOnce = wakesUp" in start)
        assertTrue("(atOnce || MediaButtonStart.holdsAtOnce(Build.VERSION.SDK_INT, hasSong, sinceStart)) && holdForeground()" in service)
    }

    @Test
    fun `the notification comes only after the phone's own songs were tried`() {
        val wake = source("playback/MusicService.kt").substringAfter("private fun wakeUp() {").substringBefore("} finally {")
        val tries = Regex("""started = wakeFromThePhone\(\)""").findAll(wake).map { it.range.first }.toList()
        assertEquals(2, tries.size)
        assertTrue(tries.last() < wake.indexOf("                    tell()"))
        // And when the music breaks off in its first minute, but never after a pause by hand, which leaves no error.
        assertTrue("if (player.playerError != null && !musicWithin(WakeUp.OFFLINE_AFTER_MS) && wakeFromThePhone())" in wake)
        // The same question the Offline tab and the radio ask: a local file, a download, or a whole copy in a cache.
        assertTrue("playsOffline(it)" in source("playback/MusicService.kt").substringAfter("private suspend fun wakeFromThePhone()"))
    }

    @Test
    fun `the switch goes on only where Android allows the alarm`() {
        val row = source("ui/component/SleepTimer.kt").substringAfter("private fun WakeUpRow()").substringBefore("private fun SwitchRow(")
        assertEquals("two ways on: the tap with the alarm allowed, and the way back from Android's settings", 2, Regex("""onOn\(true\)""").findAll(row).count())
        assertTrue("if (WakeUpAlarm.allowed(context)) onOn(true)" in row)
        assertTrue(Regex("""WakeUpAlarm\.allowed\(context\) -> \{\s+onOn\(true\)""").containsMatchIn(row))
    }

    @Test
    fun `the row says it follows the sleep timer`() {
        // Two testers turned it on, set a time five minutes ahead and waited (18 Dec 2026): only the sleep timer's stop arms
        // it, and the row said nothing of the kind. The line under its words says so, in both languages.
        val row = source("ui/component/SleepTimer.kt").substringAfter("private fun WakeUpRow()").substringBefore("private fun SwitchRow(")
        assertTrue("R.string.wake_up_after_sleep_timer" in row)
        fun line(dir: String) = Regex("""<string name="wake_up_after_sleep_timer">([^<]+)</string>""").find(strings(dir))!!.groupValues[1]
        assertTrue("sleep timer" in line("values"))
        assertTrue("minuterie de sommeil" in line("values-fr"))
    }

    @Test
    fun `every text is there in English and in French`() {
        val names = Regex("""<string name="(wake_[a-z_]+)">""").findAll(strings("values")).map { it.groupValues[1] }.toList()
        assertEquals(12, names.size)
        assertEquals(names, Regex("""<string name="(wake_[a-z_]+)">""").findAll(strings("values-fr")).map { it.groupValues[1] }.toList())
    }

    @Test
    fun `the fade starts from silence, reaches the set volume, and a pause ends it`() = runBlocking {
        var now = 0L
        val fade = WakeFade(clock = { now }, wait = { now += it })
        assertEquals(1f, fade.factor.value, 0f)
        fade.hold()
        assertEquals(0f, fade.factor.value, 0f)
        assertTrue(fade.running)
        fade.rise { true }
        assertEquals(WakeUp.FADE_IN_MS, now)
        fade.end()
        assertEquals(1f, fade.factor.value, 0f)
        assertFalse(fade.running)

        // Paused ten seconds in: it stops there, and the next play is at the volume as it is set.
        val start = now
        fade.hold()
        fade.rise { now - start < 10_000L }
        assertEquals(10_000L, now - start)
        assertTrue(fade.factor.value in 0.1f..0.2f)
        fade.end()
        assertEquals(1f, fade.factor.value, 0f)
    }
}
