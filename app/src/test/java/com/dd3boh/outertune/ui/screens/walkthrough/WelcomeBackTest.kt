/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.walkthrough

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.constants.hasChips
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The welcome back page: what somebody is told is new depends on where they came from, and every
 * "Show me" has to lead somewhere. A page that lists a thing this build does not have, or a button
 * that points at nothing, is worse than no page.
 */
class WelcomeBackTest {

    private val v0109 = 80          // somebody still on 0.10.9
    private val v011 = 91           // 0.11 as it shipped
    private val v0111 = 92          // 0.11.1, fixes only: it took the number 0.11.5 was to have
    private val v0115 = 93          // the first build of 0.11.5
    private val v0116 = 94          // 0.11.6, fixes only: it took the number 0.12 was to have
    private val v012 = 95           // the first build 0.12 can be
    private val v0121 = 96          // 0.12.1, fixes only: it took the number after 0.12's
    private val v0125 = 97          // the first build 0.12.5 can be
    private val v0129 = 101         // 0.12.9, fixes only
    private val v01210 = 102        // 0.12.10, fixes only: it took the number 0.13 was to have
    private val v01211 = 103        // 0.12.11, fixes only: it took the next one
    private val v013 = 104          // the build 0.13 ships as (its version commit, 27 Nov 2026)
    private val v0131 = 105         // 0.13.1, fixes only: it took the number after 0.13's
    private val v0135 = 106         // the build 0.13.5 ships as
    private val v0136 = 107         // the build 0.13.6 ships as (its version commit, 11 Dec 2026)

    private fun ids(things: List<NewThing>) = things.map { it.id }

    @After
    fun clearTargets() {
        listOf(Tour.QUICK_PICKS_CHIPS, Tour.HISTORY, Tour.SETTINGS_YOU).forEach(TourTargets::forget)
    }

    // What is listed

    @Test
    fun `a first install is not welcomed back`() {
        assertEquals(emptyList<String>(), ids(newThingsFor(0, buildVersionCode = v0115)))
        assertEquals(emptyList<String>(), ids(newThingsFor(-1, buildVersionCode = v0115)))
    }

    @Test
    fun `somebody coming from 0_10_9 to 0_11 is shown what 0_11 brought, and nothing of what is still to come`() {
        val things = newThingsFor(v0109, buildVersionCode = v011)
        assertEquals(listOf("quick_picks", "recognise", "widget", "history", "spatial_audio"), ids(things))
        assertTrue(things.all { it.release == "0.11" })
    }

    @Test
    fun `somebody already on 0_11 is shown only what 0_11_5 added`() {
        val things = newThingsFor(v011, buildVersionCode = v0115)
        assertEquals(listOf("library_import", "explain_pictures", "problem_report"), ids(things))
    }

    @Test
    fun `0_11_1 shows nobody anything of 0_11_5, and whoever had a tour on it is still shown 0_11_5`() {
        // A fix release has nothing to be shown round. It is build 92, the number 0.11.5 was
        // first given, so what 0.11.5 brings has to be counted from 93: left at 92, somebody on
        // 0.11.1 would be told of things that build does not have, and then nothing on 0.11.5.
        assertEquals(emptyList<String>(), ids(newThingsFor(v011, buildVersionCode = v0111)))
        assertTrue(newThingsFor(v0109, buildVersionCode = v0111).all { it.release == "0.11" })
        assertEquals(listOf("library_import", "explain_pictures", "problem_report"), ids(newThingsFor(v0111, buildVersionCode = v0115)))
    }

    @Test
    fun `0_11_6 shows what it brought and nothing of 0_12, and whoever had a tour on it is still shown 0_12`() {
        // Build 94, the number 0.12 was first given: what 0.12 brings is counted from 95. Left at
        // 94, somebody on 0.11.6 would be shown none of it once 0.12 came.
        assertEquals(listOf("resume_bluetooth", "recognition_tile"), ids(newThingsFor(v0115, buildVersionCode = v0116)))
        assertEquals(
            listOf("resume_bluetooth", "recognition_tile", "library_import", "explain_pictures", "problem_report"),
            ids(newThingsFor(v0111, buildVersionCode = v0116)),
        )
        assertTrue(newThingsFor(v0116, buildVersionCode = v012).isNotEmpty())
        assertTrue(newThingsFor(v0116, buildVersionCode = v012).all { it.release == "0.12" })
    }

    @Test
    fun `song recognition wears the same sound bars wherever it is listed, and nothing else does`() {
        assertEquals(RECOGNITION_ICON, NEW_THINGS.single { it.id == "recognise" }.icon)
        assertEquals(RECOGNITION_ICON, NEW_THINGS.single { it.id == "recognition_tile" }.icon)
        assertEquals(RECOGNITION_ICON, NEW_THINGS.single { it.id == "recognise_offline" }.icon)
        assertEquals(setOf("recognise", "recognition_tile", "recognise_offline"), NEW_THINGS.filter { it.icon == RECOGNITION_ICON }.map { it.id }.toSet())
        // The tile and the home screen button draw the same bars (Material's graphic_eq).
        val bars = "M7,18h2V6H7v12zM11,22h2V2h-2v20zM3,14h2v-4H3v4zM15,18h2V6h-2v12zM19,10v4h2v-4h-2z"
        for (drawable in listOf("ic_recognise", "ic_recognise_widget")) {
            assertTrue("$drawable is not the sound bars", bars in File("src/main/res/drawable/$drawable.xml").readText())
        }
        // And the tile is asked for with that drawing.
        val main = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
        assertTrue("the tile is asked for with another picture", "Icon.createWithResource(this@MainActivity, R.drawable.ic_recognise)" in main)
    }

    @Test
    fun `a refused tile request offers the home screen button, an answer ticks the card`() {
        // Android's answers are 0 to 3 and its refusals 1000 and up; the first version took
        // refusals for answers below zero, so a refusal ticked the card and offered nothing.
        val main = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
        assertTrue(
            "the answer and the refusal are told apart by another rule",
            "if (result < StatusBarManager.TILE_ADD_REQUEST_ERROR_MISMATCHED_PACKAGE) welcomeShow.looked(thing.id)\n" in main.replace(Regex("""\n\s+"""), "\n"),
        )
        assertTrue("a refusal no longer offers the home screen button", "else pinWidget(RecognitionWidgetReceiver::class.java)" in main)
    }

    @Test
    fun `0_12_5's widget is added from its card, and dropped it asks which style`() {
        assertEquals(NewThingAction.ADD_WIDGET, NEW_THINGS.single { it.id == "widget_styles" }.action)
        // The player's widget, as 0.11's card adds it, and its question when it is dropped is
        // where the styles are picked. A launcher may skip a question that is optional.
        val main = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
        assertTrue("NewThingAction.ADD_WIDGET -> pinWidget(MusicWidgetReceiver::class.java)" in main)
        val info = File("src/main/res/xml/music_widget_info.xml").readText()
        assertTrue("android:configure=\"com.dd3boh.outertune.widget.WidgetConfigActivity\"" in info)
        val features = Regex("""android:widgetFeatures="([^"]*)"""").find(info)?.groupValues?.get(1).orEmpty()
        assertFalse(features, "configuration_optional" in features)
    }

    @Test
    fun `0_12_5's pinned buttons, search and Battery use are shown where they are`() {
        val pins = NEW_THINGS.single { it.id == "player_pins" }
        assertEquals(NewThingAction.SHOW, pins.action)
        assertEquals(listOf(Tour.ROW_LOOK_AND_FEEL, Tour.SETTING_PLAYER_PINS), pins.stops.map { it.targetId })
        assertEquals(listOf(Tour.ROUTE_SETTINGS, Tour.ROUTE_LOOK_AND_FEEL), pins.stops.map { it.route })

        val search = NEW_THINGS.single { it.id == "settings_search" }
        assertEquals(NewThingAction.SHOW, search.action)
        assertEquals(listOf(Tour.SETTINGS_SEARCH_FIELD), search.stops.map { it.targetId })
        assertEquals(listOf(Tour.ROUTE_SETTINGS), search.stops.map { it.route })

        // Its own row on the list, not under Player and audio.
        val battery = NEW_THINGS.single { it.id == "battery_use" }
        assertEquals(NewThingAction.SHOW, battery.action)
        assertEquals(listOf(Tour.ROW_BATTERY), battery.stops.map { it.targetId })
        assertEquals(listOf(Tour.ROUTE_SETTINGS), battery.stops.map { it.route })

        for (stop in pins.stops + search.stops + battery.stops) assertEquals(stop.id, v0125, stop.sinceVersionCode)
    }

    @Test
    fun `somebody on 0_12_1 who opens 0_12_5 has all five of its cards counted, and looked at they send the card away`() {
        val things = newThingsFor(v0121, buildVersionCode = v0125)
        assertEquals(listOf("widget_styles", "player_pins", "settings_search", "battery_use", "share_links"), ids(things))
        assertTrue("a card with no button is never ticked", things.none { it.action == NewThingAction.NONE })
        assertEquals(WelcomeCard(count = 5, since = "0.12"), welcomeCardFor(seenVersionCode = v0121, buildVersionCode = v0125, enabled = true))
        assertNull(welcomeCardFor(seenVersionCode = v0121, buildVersionCode = v0125, enabled = true, lookedAt = ids(things).toSet()))
    }

    @Test
    fun `the tile is asked for, and the Bluetooth switch is shown where it is`() {
        val tile = NEW_THINGS.single { it.id == "recognition_tile" }
        assertEquals(NewThingAction.ADD_TILE, tile.action)
        val bluetooth = NEW_THINGS.single { it.id == "resume_bluetooth" }
        assertEquals(listOf(Tour.ROW_PLAYER, Tour.SETTING_RESUME_BLUETOOTH), bluetooth.stops.map { it.targetId })
        assertEquals(listOf(Tour.ROUTE_SETTINGS, Tour.ROUTE_PLAYER), bluetooth.stops.map { it.route })
    }

    @Test
    fun `somebody who skipped a release is shown both, the newest first`() {
        val things = newThingsFor(v0109, buildVersionCode = v0115)
        assertEquals(NEW_THINGS.count { it.sinceVersionCode <= v0115 }, things.size)
        assertEquals(listOf("0.11.5", "0.11"), things.map { it.release }.distinct())
        // each release in one block: the page puts one heading over it
        val releases = things.map { it.release }
        assertEquals(releases, releases.sortedByDescending { it.split('.').map(String::toInt).let { v -> v[0] * 10000 + v[1] * 100 + v.getOrElse(2) { 0 } } })
    }

    @Test
    fun `somebody up to date is shown nothing`() {
        assertEquals(emptyList<String>(), ids(newThingsFor(v0115, buildVersionCode = v0115)))
        assertEquals(emptyList<String>(), ids(newThingsFor(v011, buildVersionCode = v011)))
    }

    @Test
    fun `asked for from Settings, it lists everything whoever asks`() {
        // Everything listed: a release's smaller things kept off its page (listed = false) are off this one too.
        val listed = NEW_THINGS.filter { it.listed }
        assertEquals(ids(listed), ids(newThingsFor(0, buildVersionCode = v011, everything = true)))
        assertEquals(ids(listed), ids(newThingsFor(v0115, buildVersionCode = v0115, everything = true)))
    }

    // What is not there on this install

    @Test
    fun `Quick picks is not listed where it has no chips to be shown`() {
        val noChips = Install(quickPicksChips = false)

        val things = newThingsFor(v0109, buildVersionCode = v011, install = noChips)
        assertEquals(listOf("recognise", "widget", "history", "spatial_audio"), ids(things))

        // Nor in the list asked for from Settings, where "Show me" would lead nowhere just the
        // same, and it is the only thing that goes.
        val everything = newThingsFor(0, buildVersionCode = v0115, everything = true, install = noChips)
        assertEquals(ids(NEW_THINGS.filter { it.listed }) - "quick_picks", ids(everything))
    }

    @Test
    fun `where Quick picks has its chips it is listed as before`() {
        val things = newThingsFor(v0109, buildVersionCode = v011, install = Install(quickPicksChips = true))
        assertEquals("quick_picks", ids(things).first())
    }

    @Test
    fun `only the engine's two sources have chips`() {
        assertEquals(
            setOf(QuickPicksSource.ENGINE, QuickPicksSource.COMPARE),
            QuickPicksSource.entries.filter { it.hasChips }.toSet()
        )
    }

    @Test
    fun `Home draws the chips by the rule the page lists Quick picks by`() {
        // The page asks hasChips whether there is anything to point at, so Home must not decide
        // by a rule of its own: every place that marks the chips for the tour sits under it.
        val home = File("src/main/java/com/dd3boh/outertune/ui/screens/HomeScreen.kt").readLines()
        val marked = home.indices.filter { "tourTarget(Tour.QUICK_PICKS_CHIPS)" in home[it] }
        assertTrue("Home no longer marks the chips for the tour", marked.isNotEmpty())
        for (line in marked) {
            val guard = (line downTo maxOf(0, line - 8)).map { home[it] }.firstOrNull { it.trimStart().startsWith("if (") }
            assertTrue("line ${line + 1}: the chips are drawn under ${guard?.trim()}", guard != null && "quickPicksSource.hasChips" in guard)
        }
    }

    // Where "Show me" leads

    @Test
    fun `every thing leads somewhere`() {
        for (thing in NEW_THINGS) {
            when (thing.action) {
                NewThingAction.SHOW -> assertTrue("${thing.id} has nowhere to go", thing.stops.isNotEmpty())
                NewThingAction.ADD_WIDGET -> assertTrue("${thing.id} is added, not shown", thing.stops.isEmpty())
                NewThingAction.ADD_TILE -> assertTrue("${thing.id} is added, not shown", thing.stops.isEmpty())
                NewThingAction.NONE -> assertTrue("${thing.id} has no button, so nowhere to go", thing.stops.isEmpty())
            }
            assertTrue("${thing.id}: every stop points at something", thing.stops.all { it.targetId != null })
        }
    }

    @Test
    fun `a setting is reached the way somebody would go there, through the row it is under`() {
        val insideSettings = NEW_THINGS.filter { thing -> thing.stops.isNotEmpty() && thing.stops.all { it.route?.startsWith(Tour.ROUTE_SETTINGS) == true } }
        assertEquals(listOf("notification_buttons", "settings_count", "listenbrainz", "file_format", "block_artist", "varispeed", "vibration", "metrolist_import", "liked_sync", "album_goes_on", "animations", "downloads_move", "report_send", "backup_parts", "player_pins", "settings_search", "battery_use", "share_links", "radios", "living_blur", "sleep_schedule", "content_filters", "equalizer", "resume_bluetooth", "library_import", "explain_pictures", "problem_report", "spatial_audio"), ids(insideSettings))
        // What is on the list of settings itself is pointed at there, and there is nothing to go
        // into: the search over the list, and Battery use, a row of its own on it.
        val onTheList = listOf("settings_search", "battery_use")
        for (thing in insideSettings) {
            if (thing.id in onTheList) {
                assertEquals("${thing.id} is one stop, on the list of settings", listOf(Tour.ROUTE_SETTINGS), thing.stops.map { it.route })
                continue
            }
            assertEquals("${thing.id}: the row, then the setting", 2, thing.stops.size)
            assertEquals("${thing.id} starts on the list of settings", Tour.ROUTE_SETTINGS, thing.stops[0].route)
            assertTrue("${thing.id} then goes one screen in", thing.stops[1].route!!.startsWith(Tour.ROUTE_SETTINGS + "/"))
        }
        assertEquals(Tour.ROW_LOOK_AND_FEEL, NEW_THINGS.first { it.id == "living_blur" }.stops[0].targetId)
        assertEquals(Tour.ROUTE_LOOK_AND_FEEL, NEW_THINGS.first { it.id == "living_blur" }.stops[1].route)
        assertEquals(Tour.ROW_PLAYER, NEW_THINGS.first { it.id == "spatial_audio" }.stops[0].targetId)
        assertEquals(Tour.ROUTE_PLAYER, NEW_THINGS.first { it.id == "spatial_audio" }.stops[1].route)
    }

    @Test
    fun `the walk round Settings is its four groups, in the order they are on screen`() {
        assertEquals(
            listOf(Tour.SETTINGS_YOU, Tour.SETTINGS_LOOK_AND_SOUND, Tour.SETTINGS_KEPT, Tour.SETTINGS_REST),
            SETTINGS_TOUR.map { it.targetId }
        )
        assertTrue(SETTINGS_TOUR.all { it.route == Tour.ROUTE_SETTINGS })
    }

    @Test
    fun `a first install is walked round the app and then round Settings`() {
        val tour = tourFor(seenVersionCode = 0, buildVersionCode = v011, settingsWalk = true)
        // And then asked whether to go on into them, which SettingsCloserLookTest holds.
        assertEquals(TOUR_STOPS.map { it.id } + SETTINGS_TOUR.map { it.id } + CLOSER_LOOK_QUESTION.id, tour.map { it.id })
        // The walk follows the stop that points at the way into Settings.
        assertEquals(Tour.SETTINGS, tour[TOUR_STOPS.size - 1].targetId)
        assertEquals(SETTINGS_TOUR.first(), tour[TOUR_STOPS.size])
    }

    @Test
    fun `somebody who has had the tour is not walked round Settings uninvited`() {
        assertTrue(tourFor(seenVersionCode = v0109, buildVersionCode = v011, settingsWalk = true).none { it in SETTINGS_TOUR })
        assertEquals(emptyList<TourStop>(), tourFor(seenVersionCode = v011, buildVersionCode = v011, settingsWalk = true))
    }

    @Test
    fun `without the walk a first install gets the tour of the app alone`() {
        assertEquals(TOUR_STOPS.map { it.id }, tourFor(seenVersionCode = 0, buildVersionCode = v011, settingsWalk = false).map { it.id })
    }

    @Test
    fun `no two stops share an id, or a rotation would bring back the wrong one`() {
        val every = TOUR_STOPS + SETTINGS_TOUR + CLOSER_LOOK_QUESTION + SETTINGS_CLOSER_LOOK + NEW_THINGS.flatMap { it.stops }
        val twice = every.groupBy { it.id }.filter { (_, same) -> same.distinct().size > 1 }.keys
        assertEquals(emptySet<String>(), twice)
        assertEquals(every.map { it.id }.distinct().size, ALL_TOUR_STOPS.size)
        assertEquals(NEW_THINGS.size, NEW_THINGS.map { it.id }.distinct().size)
        assertFalse("the walk is ticked off under an id of its own", SETTINGS_WALK in NEW_THINGS.map { it.id })
    }

    // Starting a tour that leaves Home

    private fun onScreen(id: String) {
        TourTargets.arrive(id, BringIntoViewRequester())
        TourTargets.put(id, Rect(0f, 0f, 10f, 10f), IntSize(10, 10))
    }

    @Test
    fun `a stop on another screen is kept, though what it points at is not there yet`() {
        val state = TourState()
        state.start(NEW_THINGS.first { it.id == "living_blur" }.stops)
        assertTrue(state.running)
        assertEquals(2, state.stops.size)
    }

    @Test
    fun `a tour of one stop on the list of settings starts, and its one bubble is the last step`() {
        for (id in listOf("settings_search", "battery_use")) {
            val state = TourState()
            state.start(NEW_THINGS.single { it.id == id }.stops)
            assertTrue(id, state.running)
            assertTrue("$id: its bubble reads Done", state.onLastStep)
            assertNull("$id: the list is no category to go on from", state.nextScreen)
            state.next()
            assertFalse("$id: Done ends it", state.running)
        }
    }

    @Test
    fun `a stop on Home with nothing to point at is dropped, and a tour of nothing does not start`() {
        val chips = NEW_THINGS.first { it.id == "quick_picks" }.stops
        val state = TourState()
        state.start(chips)
        assertFalse("Quick picks has no chips on this install", state.running)
        onScreen(Tour.QUICK_PICKS_CHIPS)
        state.start(chips)
        assertTrue(state.running)
    }

    // Back, in a tour that has left the screen it started on

    @Test
    fun `Back from a setting to the row it is under says which screen to go back to`() {
        val state = TourState()
        state.start(NEW_THINGS.first { it.id == "living_blur" }.stops)
        state.next()
        assertEquals(Tour.ROUTE_LOOK_AND_FEEL, state.current!!.route)

        val backTo = state.back()

        assertEquals("the tour is on the row again", "living_blur_row", state.current!!.id)
        assertEquals("and the screen has to follow it", Tour.ROUTE_SETTINGS, backTo?.route)
    }

    @Test
    fun `Back between two stops on one screen leaves the screen alone`() {
        val state = TourState()
        state.start(SETTINGS_TOUR)
        state.next()
        state.next()

        assertNull(state.back())
        assertEquals("settings_look_and_sound", state.current!!.id)
    }

    @Test
    fun `Back from another screen to a stop on Home goes Home`() {
        // No tour does this today, but a stop with no route means Home, and going back to one
        // must say so and not read as nothing to do.
        onScreen(Tour.HISTORY)
        val home = NEW_THINGS.first { it.id == "history" }.stops.single()
        val inSettings = SETTINGS_TOUR.first()
        val state = TourState()
        state.start(listOf(home, inSettings))
        state.next()

        val backTo = state.back()

        assertEquals(home, backTo)
        assertNull("Home is the stop with no route", backTo!!.route)
    }

    @Test
    fun `Back on the first stop is no step and no move`() {
        val state = TourState()
        state.start(SETTINGS_TOUR)

        assertNull(state.back())
        assertEquals(0, state.index)
        assertTrue(state.running)
    }

    @Test
    fun `scrolled out of view it is still there to be scrolled to, and has no place to cut a hole at`() {
        TourTargets.arrive(Tour.SETTINGS_YOU, BringIntoViewRequester())
        TourTargets.put(Tour.SETTINGS_YOU, Rect.Zero, IntSize(900, 400))
        assertTrue(TourTargets.known(Tour.SETTINGS_YOU))
        assertNull(TourTargets[Tour.SETTINGS_YOU])
        TourTargets.put(Tour.SETTINGS_YOU, Rect(0f, 300f, 900f, 700f), IntSize(900, 400))
        assertEquals(Rect(0f, 300f, 900f, 700f), TourTargets[Tour.SETTINGS_YOU])
        TourTargets.forget(Tour.SETTINGS_YOU)
        assertFalse(TourTargets.known(Tour.SETTINGS_YOU))
    }

    @Test
    fun `what is held back for 0_12 waits for it, and is shown to somebody on 0_11_5 when it comes`() {
        // Living blur: on in previews only before 0.12, so 0.11.5 must not claim it.
        assertTrue(newThingsFor(v011, buildVersionCode = v0115).none { it.release == "0.12" })
        assertTrue(newThingsFor(v011, buildVersionCode = v0116).none { it.release == "0.12" })
        // Somebody who skips 0.11.6 is shown what it brought as well, under its own heading.
        assertEquals(listOf("cast", "radios", "living_blur", "sleep_schedule", "content_filters", "equalizer", "resume_bluetooth", "recognition_tile"), ids(newThingsFor(v0115, buildVersionCode = v012)))
        assertEquals(listOf("cast", "radios", "living_blur", "sleep_schedule", "content_filters", "equalizer"), ids(newThingsFor(v0116, buildVersionCode = v012)))
    }

    @Test
    fun `Links for any music app comes with 0_12_5, and whoever had a tour on 0_12_1 is shown it`() {
        // In debug and preview builds of 0.12 it was there already; 0.12 and 0.12.1 never had it.
        assertTrue(newThingsFor(v0116, buildVersionCode = v0121).none { it.id == "share_links" })
        assertTrue("0.12.1 claims something of 0.12.5", newThingsFor(v012, buildVersionCode = v0121).isEmpty())
        val things = newThingsFor(v0121, buildVersionCode = v0125)
        assertTrue(ids(things).toString(), "share_links" in ids(things))
        assertTrue(things.all { it.release == "0.12.5" })
        // Somebody who skips 0.12 is shown both, the newest first.
        assertEquals(listOf("0.12.5", "0.12"), newThingsFor(v0116, buildVersionCode = v0125).map { it.release }.distinct())
        assertEquals("0.12.5", releaseAt(v0125))
    }

    @Test
    fun `0_13's things wait for 0_13, and somebody on 0_12_9, 0_12_10 or 0_12_11 is shown them all`() {
        // The fix releases built before 0.13's version commit must not claim them.
        assertTrue(newThingsFor(v0125, buildVersionCode = v0129).none { it.release == "0.13" })
        assertTrue(newThingsFor(v0125, buildVersionCode = v01210).none { it.release == "0.13" })
        assertTrue(newThingsFor(v0125, buildVersionCode = v01211).none { it.release == "0.13" })
        val things = newThingsFor(v0129, buildVersionCode = v013)
        // The headline features alone, in his order of 26 Nov 2026, each with a Show me (WhatsNew013Test holds the rest).
        assertEquals(
            listOf("together", "airplay", "listenbrainz", "file_format", "block_artist", "custom_order", "varispeed",
                "vibration", "metrolist_import"),
            ids(things),
        )
        // A phone without rooms (before Android 8) is not told about them.
        assertTrue(newThingsFor(v0129, buildVersionCode = v013, install = Install(rooms = false)).none { it.id == "together" })
        // 0.12.10 and 0.12.11, fixes only, took 102 and 103: whoever had a tour on either is owed the same nine.
        assertEquals(ids(things), ids(newThingsFor(v01210, buildVersionCode = v013)))
        assertEquals(ids(things), ids(newThingsFor(v01211, buildVersionCode = v013)))
        assertEquals("0.13", releaseAt(v013))
        assertEquals("0.12.8", releaseAt(v01210))
        assertEquals("0.12.8", releaseAt(v01211))
        // The card on Home counts all nine: each has somewhere to show, in Settings or out of it.
        assertEquals(WelcomeCard(count = 9, since = "0.12.8"), welcomeCardFor(seenVersionCode = v0129, buildVersionCode = v013, enabled = true))
        assertEquals(WelcomeCard(count = 9, since = "0.12.8"), welcomeCardFor(seenVersionCode = v01210, buildVersionCode = v013, enabled = true))
        assertEquals(WelcomeCard(count = 9, since = "0.12.8"), welcomeCardFor(seenVersionCode = v01211, buildVersionCode = v013, enabled = true))
    }

    @Test
    fun `a card with no button never keeps the card on Home waiting`() {
        // Cast has nowhere in Settings to be shown, so nothing can tick it: left in the count, the
        // card on Home would stay until dismissed.
        val cast = NEW_THINGS.first { it.id == "cast" }
        assertEquals(NewThingAction.NONE, cast.action)
        val everythingElse = NEW_THINGS.filter { it.action != NewThingAction.NONE }.map { it.id }.toSet()
        assertNull(welcomeCardFor(seenVersionCode = 94, buildVersionCode = 95, enabled = true, lookedAt = everythingElse))
    }

    @Test
    fun `0_13_5's settings count waits for 0_13_5, and whoever is on 0_13 or 0_13_1 is shown it, the way to its switch`() {
        // 0.13.1, fixes only, took 105: built before 0.13.5's version commit, it claims nothing of it.
        assertTrue(newThingsFor(v013, buildVersionCode = v0131).none { it.release == "0.13.5" })
        assertEquals(listOf("settings_count"), ids(newThingsFor(v013, buildVersionCode = v0135)))
        assertEquals(listOf("settings_count"), ids(newThingsFor(v0131, buildVersionCode = v0135)))
        assertEquals("0.13.5", releaseAt(v0135))
        assertEquals("0.13", releaseAt(v0131))
        // Somebody coming from before 0.13 is shown it first, above 0.13's nine.
        val fromOlder = newThingsFor(v01211, buildVersionCode = v0135)
        assertEquals("settings_count", fromOlder.first().id)
        assertEquals(listOf("0.13.5", "0.13"), fromOlder.map { it.release }.distinct())
        assertEquals(WelcomeCard(count = 1, since = "0.13"), welcomeCardFor(seenVersionCode = v0131, buildVersionCode = v0135, enabled = true))
        // On an update nobody sees setup's question: the card is how somebody finds it, and its Show me goes the
        // way they would, through Privacy and history's row on the list of settings to the switch itself.
        val count = NEW_THINGS.first { it.id == "settings_count" }
        assertEquals(NewThingAction.SHOW, count.action)
        assertEquals(listOf(Tour.ROW_PRIVACY, Tour.SETTING_SETTINGS_COUNT), count.stops.map { it.targetId })
        assertEquals(listOf(Tour.ROUTE_SETTINGS, Tour.ROUTE_PRIVACY), count.stops.map { it.route })
        assertEquals(v0135, count.sinceVersionCode)
        assertTrue(count.stops.all { it.sinceVersionCode == v0135 })
    }

    @Test
    fun `0_13_6's notification buttons wait for 0_13_6, and whoever is on 0_13_5 is shown them, the way to the setting`() {
        // 0.13.5, built before 0.13.6's version commit, claims nothing of it.
        assertTrue(newThingsFor(v013, buildVersionCode = v0135).none { it.release == "0.13.6" })
        assertEquals(listOf("notification_buttons"), ids(newThingsFor(v0135, buildVersionCode = v0136)))
        assertEquals("0.13.6", releaseAt(v0136))
        assertEquals("0.13.5", releaseAt(v0135))
        // Somebody coming from 0.13 or 0.13.1 is shown it first, above 0.13.5's settings count.
        val fromOlder = newThingsFor(v0131, buildVersionCode = v0136)
        assertEquals(listOf("notification_buttons", "settings_count"), ids(fromOlder))
        assertEquals(listOf("0.13.6", "0.13.5"), fromOlder.map { it.release }.distinct())
        assertEquals(WelcomeCard(count = 1, since = "0.13.5"), welcomeCardFor(seenVersionCode = v0135, buildVersionCode = v0136, enabled = true))
        // Its Show me goes the way somebody would: Look and feel's row on the list of settings, then Media control
        // buttons, where a tap or a drag puts a button in place of previous or next, or at the end (#366).
        val buttons = NEW_THINGS.first { it.id == "notification_buttons" }
        assertEquals(NewThingAction.SHOW, buttons.action)
        assertEquals(listOf(Tour.ROW_LOOK_AND_FEEL, Tour.SETTING_MEDIA_BUTTONS), buttons.stops.map { it.targetId })
        assertEquals(listOf(Tour.ROUTE_SETTINGS, Tour.ROUTE_LOOK_AND_FEEL), buttons.stops.map { it.route })
        assertEquals(v0136, buttons.sinceVersionCode)
        assertTrue(buttons.stops.all { it.sinceVersionCode == v0136 })
        // On every install: the row is drawn for everyone, behind no flag.
        assertTrue(buttons.there(Install(quickPicksChips = false, rooms = false)))
    }
}
