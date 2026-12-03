/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.baselineprofile

import android.os.SystemClock
import android.util.Log
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/**
 * Writes the app's baseline profile: what the app runs on its main paths, recorded on a device, which Android then
 * compiles ahead of time on every phone it is installed on. Signed out, as a new listener starts:
 *
 * - [appJourneys]: the start to Home, each tab of the bottom bar and back to Home, search with words typed and a song
 *   played from the results, the player opened from the mini player and the queue from the player, a long playlist
 *   opened and flung down and up, and Home flung.
 * - [startup]: the start to Home alone, which also goes into the startup profile (R8 puts what it names first in the
 *   app's first dex file).
 *
 * The walk only ever taps what it names here. It answers setup's questions "No thanks", puts the tour off with
 * "Not now" and never taps a button of a report or a crash screen (those send to GitHub). Every step is logged under
 * [TAG], and the first walk leaves a screenshot of each step in the test's output folder.
 *
 * Needs the network (Home, search and the playlist come from YouTube Music) and Android 13 or later, or root.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING) // the journeys first: their first walk goes through setup
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    private var walk = 0

    @Test
    fun appJourneys() = rule.collect(packageName = TARGET, maxIterations = 3, stableIterations = 2) {
        walk++
        startToHome()
        shot("1-home")
        tabsAndBack()
        searchAndPlay()
        playerAndQueue()
        playlistFlung()
        homeFlung()
    }

    @Test
    fun startup() = rule.collect(
        packageName = TARGET,
        maxIterations = 6,
        stableIterations = 3,
        includeInStartupProfile = true,
    ) {
        walk = 0
        startToHome()
    }

    // ------------------------------------------------------------------------------------------ the paths

    /** A cold start, as from the launcher, to Home with nothing over it. */
    private fun MacrobenchmarkScope.startToHome() {
        // Asked for by the Folders tab and by the first start: a system dialog would take the walk's taps.
        for (permission in listOf("POST_NOTIFICATIONS", "READ_MEDIA_AUDIO")) {
            device.executeShellCommand("pm grant $packageName android.permission.$permission")
        }
        pressHome()
        startActivityAndWait()
        toHome(device)
        // Home's shelves come from the network after the first frame.
        device.wait(Until.hasObject(By.textContains("Quick picks")), 10_000)
        settle(1_500)
    }

    /** Songs, Folders and Library from the bottom bar, each followed by Home, twice over. */
    private fun MacrobenchmarkScope.tabsAndBack() {
        repeat(2) { round ->
            for (tab in listOf("Songs", "Folders", "Library")) {
                val button = navTab(device, tab) ?: run { log("no $tab tab"); return@repeat }
                button.click()
                settle(2_500)
                if (round == 0) shot("2-tab-${tab.lowercase()}")
                navTab(device, "Home")?.click() ?: toHome(device)
                settle(2_000)
            }
        }
        toHome(device)
    }

    /** Search from Home's bar, words typed (the suggestions come), the search sent, and a song of the results played. */
    private fun MacrobenchmarkScope.searchAndPlay() {
        val bar = device.findObject(By.text("Search")) ?: run { log("no search bar on Home"); return }
        bar.click()
        if (!device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 5_000)) log("no search field")
        settle(1_000)
        // Typed the way a keyboard types, word by word, so the suggestions follow each change.
        device.executeShellCommand("input text get%slucky")
        settle(2_500)
        shot("3-suggestions")
        device.executeShellCommand("input text %sdaft%spunk")
        settle(2_000)
        device.pressEnter()
        val result = device.wait(Until.findObject(By.textStartsWith("Get Lucky")), 15_000)
        settle(2_000)
        shot("4-results")
        // Scrolled through the results and back, as a person looks for the one they want.
        flings(device, times = 2)
        val song = device.findObject(By.textStartsWith("Get Lucky")) ?: result
        if (song != null) {
            log("a result: ${song.text}")
            song.click()
        }
        // The mini player's or the open player's Next: something plays.
        if (song == null || !device.wait(Until.hasObject(By.desc("Next song")), 20_000)) {
            log("nothing plays from the results: the play link")
            device.executeShellCommand("am start -W -a android.intent.action.VIEW -d intertune://play?v=$SONG $packageName")
            if (!device.wait(Until.hasObject(By.desc("Next song")), 20_000)) log("nothing plays")
        }
        settle(3_000)
        toHome(device)
        shot("5-home-playing")
    }

    /** The player opened from the mini player, the queue from the player, and both closed with Back. */
    private fun MacrobenchmarkScope.playerAndQueue() {
        repeat(2) { round ->
            val next = device.findObject(By.desc("Next song")) ?: run { log("no mini player"); return }
            // The mini player's title, left of its buttons.
            device.click(device.displayWidth * 2 / 5, next.visibleCenter.y)
            if (!device.wait(Until.hasObject(By.desc("Queue")), 5_000)) log("no Queue button in the player")
            settle(2_500)
            if (round == 0) shot("6-player")
            device.findObject(By.desc("Queue"))?.click()
            settle(2_500)
            if (round == 0) shot("7-queue")
            // Down the queue only: a fling back up past its top pulls the sheet down.
            flings(device, times = 2, back = false)
            device.pressBack() // the queue
            settle(1_500)
            toHome(device) // the player, closed with Back
            settle(1_500)
        }
    }

    /** A playlist of a hundred songs, by the app's own link, flung down and up. */
    private fun MacrobenchmarkScope.playlistFlung() {
        device.executeShellCommand("am start -W -a android.intent.action.VIEW -d intertune://playlist?list=$PLAYLIST $packageName")
        settle(6_000)
        shot("8-playlist")
        flings(device, times = 6)
        shot("9-playlist-flung")
        toHome(device)
    }

    /** Home's shelves flung down and up. */
    private fun MacrobenchmarkScope.homeFlung() {
        flings(device, times = 4)
        shot("10-home-flung")
        toHome(device)
    }

    // ------------------------------------------------------------------------------------------ getting about

    private fun log(message: String) = Log.i(TAG, "walk $walk: $message")

    private fun settle(ms: Long) = SystemClock.sleep(ms)

    /** A screenshot of the first walk's step, in the test's output folder. */
    private fun MacrobenchmarkScope.shot(name: String) {
        if (walk != 1) return
        val dir = File(OUTPUT_DIR, "walk").apply { mkdirs() }
        device.takeScreenshot(File(dir, "$name.png"))
        log("step $name")
    }

    /**
     * Home at its top with nothing over it: the bottom bar and Home's own row of buttons (History, Stats), no player or
     * queue open, no tour. Search and other pages have the bottom bar and the settings button as well, Home's row only
     * Home.
     */
    private fun onHome(device: UiDevice): Boolean =
        device.currentPackageName == TARGET &&
            navTab(device, "Home") != null &&
            device.hasObject(By.text("History")) &&
            device.hasObject(By.text("Stats")) &&
            !device.hasObject(By.text("Not now")) &&
            !device.hasObject(By.desc("Queue"))

    /**
     * To Home through whatever stands before it: setup's pages (on), its questions (No thanks), the tour's offer and
     * stops (Not now, Skip), the player (Back), any other page (the Home tab). Only these are ever tapped.
     */
    private fun toHome(device: UiDevice) {
        val end = SystemClock.uptimeMillis() + 120_000
        var unknown = 0
        while (SystemClock.uptimeMillis() < end) {
            if (onHome(device)) return
            if (device.currentPackageName != TARGET) {
                log("${device.currentPackageName} in front: the app again")
                device.executeShellCommand("monkey -p $TARGET -c android.intent.category.LAUNCHER 1")
                settle(3_000)
                continue
            }
            val tap = device.findObject(By.descStartsWith("No thanks, "))
                ?: device.findObject(By.text("Not now"))
                ?: device.findObject(By.text("Skip"))
                ?: setupButton(device)
            if (tap != null) {
                log("in the way: ${tap.text ?: tap.contentDescription}")
                tap.click()
                // A setup page takes no tap for its first moment.
                settle(1_200)
                unknown = 0
                continue
            }
            // The player or its queue is open: Back closes it.
            if (device.hasObject(By.desc("Queue"))) {
                device.pressBack()
                settle(1_500)
                continue
            }
            // Any page with the bottom bar: its Home tab, which also brings Home back to its top.
            val home = navTab(device, "Home")
            if (home != null) {
                home.click()
                settle(1_500)
                if (onHome(device)) return
                flings(device, times = 0, back = true, up = 3)
                continue
            }
            // A page on its way in looks like nothing known: Back only once it has stayed so.
            if (++unknown % 3 == 0) device.pressBack()
            settle(1_000)
        }
        error("Home never came (${device.currentPackageName} in front)")
    }

    /** Setup's own buttons: on (Next) or, on its last page, the tick (Done). Only on setup, which has no bottom bar. */
    private fun setupButton(device: UiDevice): UiObject2? {
        if (navTab(device, "Home") != null) return null
        if (!device.hasObject(By.desc("Back"))) return null
        return device.findObject(By.desc("Next")) ?: device.findObject(By.desc("Done"))
    }

    /** The bottom bar's tab [label]: the lowest node with that text, the bar being under everything. */
    private fun navTab(device: UiDevice, label: String): UiObject2? =
        device.findObjects(By.text(label)).maxByOrNull { it.visibleBounds.bottom }
            ?.takeIf { it.visibleBounds.bottom > device.displayHeight * 3 / 4 }

    /**
     * Hard flings down the page [times] times, then as many back up when [back] (or [up] times), in the middle of the
     * screen, as a thumb does. Swipes of 25 ms: UiObject2.fling waits 5 s after each for a scroll event Compose never
     * sends.
     */
    private fun flings(device: UiDevice, times: Int, back: Boolean = true, up: Int = times) {
        val x = device.displayWidth / 2
        val top = device.displayHeight * 3 / 10
        val bottom = device.displayHeight * 7 / 10
        repeat(times) {
            device.swipe(x, bottom, x, top, 5)
            settle(700)
        }
        if (back) repeat(up) {
            device.swipe(x, top, x, bottom, 5)
            settle(700)
        }
    }

    private companion object {
        const val TAG = "BaselineProfileGen"

        /** The app's package, from the instrumentation's arguments (the Gradle plugin passes it). */
        val TARGET: String
            get() = InstrumentationRegistry.getArguments().getString("targetAppId")?.takeIf { it.isNotEmpty() }
                ?: "dev.skye.intertune"

        /** Where the walk's screenshots go: the test's own output folder, which Gradle collects. */
        val OUTPUT_DIR: File
            get() = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
                ?: InstrumentationRegistry.getInstrumentation().context.externalMediaDirs.first()

        /** A public playlist of a hundred songs (YouTube Music's chart), as the speed baseline opens it. */
        const val PLAYLIST = "PL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i"

        /** "Get Lucky" by Daft Punk, played by the app's own link when the search gives nothing to tap. */
        const val SONG = "5NV6Rdv1a3I"
    }
}

