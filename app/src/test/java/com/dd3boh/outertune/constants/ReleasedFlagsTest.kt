/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What a release has of Unreleased.kt.
 *
 * A flag that is `true` is on in every build. One that is `BuildConfig.PREVIEW_FEATURES` is on in the debug app,
 * the Preview and the Tester app and off in a release. One for the debug app alone reads BuildConfig.DEV_BUILD with
 * its build type. None reads BuildConfig.DEBUG, which only says whether a build is debuggable, and neither the Tester
 * app nor the Preview is (DevBuildTest lists what still reads it). Which flags a release has on is a decision each time, and
 * the list here is those decisions: a flag turned on by mistake, or by a merge, fails here with
 * its name, and so does one of these turned off again. To ship a flag, set it to true in
 * Unreleased.kt and add its name here. A new flag that is held back needs nothing here.
 *
 * This reads the source, as ShortSetupHeldBackTest does, because a flag is a constant of the
 * build and a test cannot turn it.
 */
class ReleasedFlagsTest {

    /** On in every build, and so in a release. The second line went on for 0.11.5, the third on 14 Oct, the fourth for 0.12, the fifth for 0.12.1, the sixth for 0.12.5 (its last four picked on 26 Oct 2026), the eighth for 0.13 (picked on 8 Nov 2026), the three after it for 0.13 too (picked on 14 Nov 2026), Listen together and the Metrolist import for 0.13 (his word, 14 Nov 2026, late), the battery saver note for 0.13 (his yes, 18 Nov 2026), the line after it for 0.13 (his picks of 19 Nov 2026, each walked on the emulator that day), the one after it for 0.13 (his picks of 20 Nov 2026, the Living blur tuner his yes of that evening), the one after it for 0.13 too (handing a room on as its host leaves, his word of 23 Nov 2026, walked on the emulator on 24 Nov), the one after it for 0.13 (the Recap and its four more slides, his "Show it" of 27 Nov 2026), and the last for 0.13.5 (the weekly settings count, his "good" on its texts of 5 Dec 2026; still off on each phone until it is turned on). */
    private val inEveryBuild = setOf(
        "ENGINE", "SHORT_SETUP", "LOGIN_RETURNS",
        "STAND_INS", "VISIONOS_IDENTITIES", "WEB_FALLBACK", "LANDSCAPE", "EXPLAIN_PICTURES", "LIBRARY_IMPORT",
        "PROBLEM_REPORT", "WELCOME_BACK", "COVER_ACCENT", "GLASS_QUEUE",
        "LIVING_BACKGROUND", "CASTING", "ADAPTIVE_PASS", "EQUALIZER",
        "PREVIOUS_LOGS",
        "SABR_RUNG", "SHARE_PAGE", "SABR_AHEAD", "PLAY_NEXT_STAYS", "SETTINGS_SEARCH", "BATTERY_MODES",
        "REPORT_RELAY", "REPORT_FILE",
        "ARTIST_BLOCK", "SAVED_TWICE", "LIKED_SYNC", "ENDLESS_QUEUE", "RECOGNISE_OFFLINE", "ANIMATIONS_SWITCH",
        "PLAYLIST_ORDER", "PLAYLIST_COVER", "MENU_CHOICES", "WIDGETS_PAGE", "DOWNLOAD_QUALITY", "DOWNLOAD_FILES",
        "DOWNLOAD_FORMATS", "DOWNLOADS_SIMPLE", "LYRICS_SOURCES", "LYRICS_VIDEO_WORDS", "RADIO_FALLBACK", "CAST_AIRPLAY",
        "CAST_PCM", "REPORT_PLUS", "POLL_FOLLOW_UPS",
        "LISTEN_TOGETHER", "METROLIST_IMPORT", "SAVER_NOTE",
        "REPEAT_LIT_BOX", "CAST_AT_TOP", "LOCAL_REMOVE", "PLAYLIST_YT_SEARCH", "HAPTICS_MORE", "VARISPEED",
        "ROOM_AT_FREE_END", "LIVING_TUNE", "HAPTICS_FEEL", "LISTENBRAINZ",
        "ROOM_HAND_ON",
        "RECAP", "RECAP_MOMENTS",
        "SETTINGS_COUNT",
        "WEB_VIDEO_STREAM",
    )

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names a flag is not taken for a flag or a read of one. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun code(file: File) = code(file.readText())

    /** The debug app alone: DEV_BUILD (the debug app and the Preview) with its build type. */
    private val DEBUG_ONLY = "BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\""

    /** The debug app and his own Preview, never the Tester app (beta) or a release: setting links, his word of 10 Dec 2026. */
    private val HIS_PREVIEW = "BuildConfig.BUILD_TYPE == \"debug\" || BuildConfig.BUILD_TYPE == \"preview\""

    /** Every flag with what it is set to, as written. */
    private val flags: Map<String, String> =
        Regex("""^\s*val ([A-Z][A-Z0-9_]*) = (.+?)\s*$""", RegexOption.MULTILINE)
            .findAll(code(File(sources, "constants/Unreleased.kt")))
            .associate { it.groupValues[1] to it.groupValues[2] }

    /** A build type as BuildConfig has it: [debuggable] is BuildConfig.DEBUG, [devBuild] BuildConfig.DEV_BUILD. */
    private data class Build(val type: String, val debuggable: Boolean, val devBuild: Boolean, val previewFeatures: Boolean)

    /**
     * Each build type as app/build.gradle.kts makes it (`the build types are what the flag table takes them for`). The
     * Tester app (beta, on the testers' line) is made from the Preview: not debuggable, PREVIEW_FEATURES its own, and
     * DEV_BUILD false by its name.
     */
    private val builds = listOf(
        Build("debug", debuggable = true, devBuild = true, previewFeatures = true),
        Build("preview", debuggable = false, devBuild = true, previewFeatures = true),
        Build("release", debuggable = false, devBuild = false, previewFeatures = false),
        Build("userdebug", debuggable = false, devBuild = false, previewFeatures = false),
    )

    /** Whether a flag written [value] is on in [build]: each form, worked out. */
    private fun on(value: String, build: Build): Boolean = when (value) {
        "true" -> true
        "BuildConfig.PREVIEW_FEATURES" -> build.previewFeatures
        DEBUG_ONLY -> build.devBuild && build.type == "debug"
        HIS_PREVIEW -> build.type == "debug" || build.type == "preview"
        else -> throw AssertionError("not a form of flag this test knows: $value")
    }

    /** The files that read [flag], Unreleased.kt aside. */
    private fun readers(flag: String): Set<String> = sources.walkTopDown()
        .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
        .filter { Regex("""Unreleased\.$flag\b""").containsMatchIn(code(it)) }
        .map { it.relativeTo(sources).path }
        .toSet()

    /** Whether [path] has the check [written] exactly so, with no condition added to it. */
    private fun assertWritten(path: String, written: String) =
        assertTrue("$path no longer has `$written` as it was", written in code(File(sources, path)).lines().map { it.trim() })

    @Test
    fun `a release has these flags on and no other`() {
        assertTrue("the flags of Unreleased.kt could not be read", flags.keys.containsAll(inEveryBuild))
        assertEquals(inEveryBuild.sorted(), flags.filterValues { it == "true" }.keys.sorted())
    }

    @Test
    fun `every other flag is on in debug and preview builds only, in debug builds only, or in debug and his Preview`() {
        // Not false, which would take a feature from the debug build too, and nothing worked out.
        // Debug builds only keeps a feature from the previews testers get (AutoMix, 26 Oct 2026).
        val held = setOf("BuildConfig.PREVIEW_FEATURES", DEBUG_ONLY, HIS_PREVIEW)
        for ((flag, value) in flags - inEveryBuild) {
            assertTrue(
                "$flag is neither on in every build nor held back: $value" +
                    (if ("BuildConfig.DEBUG" in value) " (no flag reads BuildConfig.DEBUG, which is off in a build that is not debuggable, as the Tester app is: a held-back flag reads BuildConfig.PREVIEW_FEATURES, one for the debug app alone $DEBUG_ONLY)" else ""),
                value in held,
            )
        }
    }

    @Test
    fun `the Preview that is not debuggable has every flag the debuggable one had, and every other build keeps its own`() {
        val table = builds.associate { build -> build.type to flags.filterValues { on(it, build) }.keys }
        val lost = onInThePreviewOf12Dec.filter { it in flags } - table.getValue("preview")
        assertTrue("on in the Preview of 12 Dec 2026, off in this one: $lost", lost.isEmpty())
        assertTrue("the snapshot names flags that are gone: read it again", onInThePreviewOf12Dec.count { it in flags } > 80)
        assertEquals("the debug app has every flag", flags.keys, table.getValue("debug"))
        assertEquals(inEveryBuild, table.getValue("release"))
        assertEquals(inEveryBuild, table.getValue("userdebug"))
        // Only the flags for the debug app alone are off in the Preview.
        assertEquals(flags.filterValues { it == DEBUG_ONLY }.keys, flags.keys - table.getValue("preview"))
    }

    @Test
    fun `the build types are what the flag table takes them for`() {
        val gradle = File("build.gradle.kts").readText()
        fun block(head: String) = gradle.substringAfter("\n        $head {").substringBefore("\n        }")
        val on = "buildConfigField(\"boolean\", \"PREVIEW_FEATURES\", \"true\")"
        val off = "buildConfigField(\"boolean\", \"PREVIEW_FEATURES\", \"false\")"
        // debug: debuggable as the Android plugin makes it.
        assertTrue(on in block("debug") && "isDebuggable" !in block("debug"))
        // preview: the debug type's fields (initWith), not debuggable unless asked.
        val preview = block("create(\"preview\")")
        assertTrue(preview, "initWith(getByName(\"debug\"))" in preview && "PREVIEW_FEATURES" !in preview)
        assertTrue(preview, "isDebuggable = providers.gradleProperty(\"previewDebuggable\").orNull == \"true\"" in preview)
        assertTrue(off in block("release") && "isDebuggable" !in block("release"))
        val userdebug = block("create(\"userdebug\")")
        assertTrue(userdebug, "initWith(getByName(\"release\"))" in userdebug && off in userdebug)
        assertFalse(userdebug, Regex("""^\s*isDebuggable\s*=""", RegexOption.MULTILINE).containsMatchIn(userdebug))
        assertTrue("val devBuildTypes = setOf(\"debug\", \"preview\")" in gradle.lines())
        for (build in builds) assertEquals(build.type, build.type in setOf("debug", "preview"), build.devBuild)
    }

    @Test
    fun `no read of a flag asks for BuildConfig DEBUG beside it, nor a held-back one for DEV_BUILD, which the Tester app does not have`() {
        // The Tester app is not debuggable (it is shrunk and optimized like a release), so BuildConfig.DEBUG is off in it: a test switch
        // written `BuildConfig.DEBUG && Unreleased.X` would be gone for testers. It reads BuildConfig.PREVIEW_FEATURES. DEV_BUILD is the
        // debug app's and the Preview's alone: only a flag that is for those (the debug app's, his Preview's) may have it beside it.
        val ours = flags.filterValues { it == DEBUG_ONLY || it == HIS_PREVIEW }.keys
        fun beside(gate: String) = Regex(
            """BuildConfig\.$gate\s*&&\s*Unreleased\.([A-Z][A-Z0-9_]*)|Unreleased\.([A-Z][A-Z0-9_]*)\s*&&\s*BuildConfig\.$gate\b"""
        )
        val offenders = sources.walkTopDown().filter { it.extension == "kt" && it.name != "Unreleased.kt" }.flatMap { file ->
            val text = code(file)
            val debug = beside("DEBUG").findAll(text).map { "DEBUG beside " + it.groupValues[1] + it.groupValues[2] }
            val dev = beside("DEV_BUILD").findAll(text).map { it.groupValues[1] + it.groupValues[2] }.filter { it !in ours }
                .map { "DEV_BUILD beside $it" }
            (debug + dev).map { "${file.relativeTo(sources).path}: $it" }
        }.toList()
        assertTrue("read BuildConfig.PREVIEW_FEATURES (or DEV_BUILD for the debug app's own) instead: $offenders", offenders.isEmpty())
    }

    @Test
    fun `0_12_5's picks are in every build, read where they were written`() {
        assertEquals(setOf("playback/MusicService.kt", "playback/sabr/SabrOver.kt"), readers("SABR_AHEAD"))
        assertEquals(setOf("playback/MusicService.kt"), readers("PLAY_NEXT_STAYS"))
        assertEquals(setOf("ui/screens/settings/SettingsScreen.kt", "ui/screens/settings/SettingsTwoPane.kt", "ui/screens/walkthrough/Walkthrough.kt"), readers("SETTINGS_SEARCH"))
        assertEquals(
            setOf(
                "playback/BatteryUse.kt", "ui/navigation/AppNavGraph.kt", "ui/screens/settings/SettingsIndex.kt",
                "ui/screens/settings/SettingsScreen.kt", "ui/screens/settings/SettingsTwoPane.kt", "ui/screens/walkthrough/Walkthrough.kt",
                // Without Battery use, the phone's battery saver stills Living blur itself (#49).
                "ui/player/LivingBackground.kt",
            ),
            readers("BATTERY_MODES"),
        )
    }

    @Test
    fun `Quick picks kept from the last start is held back for him to see, and read where it was written`() {
        // His word of 4 Dec 2026 on a slow Home (KeptQuickPicks.kt), held back until he has seen it. Named here so that
        // shipping it takes more than adding a name to the list above.
        assertEquals("BuildConfig.PREVIEW_FEATURES", flags["KEPT_QUICK_PICKS"])
        assertFalse("KEPT_QUICK_PICKS" in inEveryBuild)
        assertEquals(setOf("ui/screens/HomeScreen.kt", "viewmodels/HomeViewModel.kt"), readers("KEPT_QUICK_PICKS"))
    }

    @Test
    fun `Home kept built is held back for him to see, and read where it was written`() {
        // His priority of 2 Dec 2026 (a faster app), held back until he has seen it (KeptHome.kt). Named here so that
        // shipping it takes more than adding a name to the list above. The tabs' rules, Back and the back stack do not
        // read it: KeptHomeTest.
        assertEquals("BuildConfig.PREVIEW_FEATURES", flags["HOME_KEPT"])
        assertFalse("HOME_KEPT" in inEveryBuild)
        assertEquals(
            setOf("ui/navigation/KeptHome.kt", "ui/utils/CollectWhileShown.kt", "ui/component/ScrollToTopManager.kt"),
            readers("HOME_KEPT"),
        )
    }

    @Test
    fun `a pull's row before its related songs, and pages kept for a revisit, are held back for him to see`() {
        // His priority of 2 Dec 2026 (a faster app), measured 4 Dec (LOADING.md), held back until he has seen them.
        assertEquals("BuildConfig.PREVIEW_FEATURES", flags["PULL_ROW_FIRST"])
        assertEquals("BuildConfig.PREVIEW_FEATURES", flags["PAGES_KEPT"])
        assertFalse("PULL_ROW_FIRST" in inEveryBuild || "PAGES_KEPT" in inEveryBuild)
        assertEquals(setOf("viewmodels/HomeViewModel.kt"), readers("PULL_ROW_FIRST"))
        assertEquals(setOf("viewmodels/ArtistViewModel.kt", "viewmodels/OnlineSearchViewModel.kt", "viewmodels/OnlinePlaylistViewModel.kt"), readers("PAGES_KEPT"))
    }

    @Test
    fun `Home's one run stays in the debug app, read by Home's view model and screen alone`() {
        // The rewrite of Home's loading for 0.14 (home/HomeRunner.kt, home/HomeShelves.kt): step 1 the runner, step 2 every
        // shelf on it. Debug builds only, out of the previews testers get, until it is measured on a phone. Named here so
        // that shipping it takes more than adding a name to the list above.
        assertEquals(DEBUG_ONLY, flags["HOME_PIPELINE"])
        assertFalse("HOME_PIPELINE" in inEveryBuild)
        assertEquals(setOf("ui/screens/HomeScreen.kt", "viewmodels/HomeViewModel.kt"), readers("HOME_PIPELINE"))
        // Without it Home loads as it did: the start through refresh(localOnly = opensAsLeft()), a change through refresh(force),
        // and Quick picks drawn from the view model's own flows.
        assertWritten("viewmodels/HomeViewModel.kt", "if (Unreleased.HOME_PIPELINE) startHome() else viewModelScope.launch(syncCoroutine) {")
        assertWritten("viewmodels/HomeViewModel.kt", "if (Unreleased.HOME_PIPELINE) homeAsk(Trigger.change(fresh = true, topic = topic)) else refresh(force = true)")
        assertWritten("ui/screens/HomeScreen.kt", "Unreleased.HOME_PIPELINE -> pipelineFill")
    }

    @Test
    fun `the developer's switch for the web client is not a flag to ship`() {
        // Its doc comment says never in a release. Named here so that shipping it takes more
        // than adding a name to the list above.
        assertEquals("BuildConfig.PREVIEW_FEATURES", flags["WEB_CLIENT_FIRST"])
        assertFalse("WEB_CLIENT_FIRST" in inEveryBuild)
    }

    @Test
    fun `Mix stays in debug builds, the mixer, its editor and Crossfade`() {
        // Held back until it has been heard on a phone and the words have a yes. Named here so
        // that shipping any of them takes more than adding a name to the list above. Debug builds
        // only, out of the previews testers get, as AutoMix has been since 26 Oct 2026.
        for (flag in listOf("AUTOMIX", "AUTOMIX_EDITOR", "CROSSFADE")) {
            assertEquals(flag, DEBUG_ONLY, flags[flag])
            assertFalse(flag, flag in inEveryBuild)
        }
        // Crossfade plays on the mixer's stage: a build with its row and without the stage would
        // offer a switch that does nothing.
        assertTrue("CROSSFADE" !in inEveryBuild || "AUTOMIX" in inEveryBuild)
    }

    @Test
    fun `the pages under a big cover stay in the debug app, read where they are drawn`() {
        // #289, to be judged from pictures (27 Nov 2026): out of the previews testers get, and never in 0.13. Liked songs,
        // Downloaded and the favourite artists' list joined them on 7 Dec 2026 (AutoPlaylistScreen).
        assertEquals(DEBUG_ONLY, flags["COVER_PAGES"])
        assertFalse("COVER_PAGES" in inEveryBuild)
        assertEquals(
            setOf(
                "ui/screens/AlbumScreen.kt", "viewmodels/AlbumViewModel.kt",
                "ui/screens/playlist/LocalPlaylistScreen.kt", "ui/screens/playlist/OnlinePlaylistScreen.kt",
                // A podcast's page has the playlist page's head, under its big cover with it (Unreleased.PODCASTS).
                "ui/screens/podcast/PodcastScreen.kt",
                // A playlist shared with its songs in the link opens as a playlist's page (Unreleased.SHARE_PLAYLIST).
                "ui/screens/playlist/SharedPlaylistScreen.kt",
                "ui/screens/playlist/AutoPlaylistScreen.kt",
            ),
            readers("COVER_PAGES"),
        )
    }

    @Test
    fun `YouTube links stay in the debug app, read where links open and in the search`() {
        // His word of 15 Nov 2026, built for 0.14 on his go of 7 Dec 2026: out of the previews testers get until he has
        // seen it. Named here so that shipping it takes more than adding a name to the list above.
        assertEquals(DEBUG_ONLY, flags["YOUTUBE_LINKS"])
        assertFalse("YOUTUBE_LINKS" in inEveryBuild)
        assertEquals(setOf("MainActivityUtils.kt", "ui/screens/search/SearchScreen.kt"), readers("YOUTUBE_LINKS"))
        // Without it a link opens what it did (a web address that opens nothing or a room's invite in the search, nothing
        // new; no time; a video YouTube Music doesn't carry, its line), the library's search keeps its rule, and the
        // clipboard is never looked at.
        assertWritten("MainActivityUtils.kt", "if (!Unreleased.YOUTUBE_LINKS) return false")
        assertWritten("MainActivityUtils.kt", "val start = if (Unreleased.YOUTUBE_LINKS) YouTubeLink.startIn(uri.toString()) else null")
        assertWritten("MainActivityUtils.kt", "if (Unreleased.YOUTUBE_LINKS) {")
        assertWritten(
            "ui/screens/search/SearchScreen.kt",
            "if (Unreleased.YOUTUBE_LINKS && (YouTubeLink.notOpenedIn(it) != null || (togetherAvailable && RoomCode.inviteIn(it) != null))) {",
        )
        // The clipboard's row, its look included, only inside this check (CopiedLinkTest).
        assertWritten("ui/screens/search/SearchScreen.kt", "if (Unreleased.YOUTUBE_LINKS) {")
    }

    @Test
    fun `the player's background page is in the debug app and his Preview, read where it is opened, drawn and found`() {
        // Ti-Die's idea, his pick of 21 Nov 2026, for 0.14: out of the previews testers get until he has seen it in pictures
        // (experiments/features/bg-page); in his Preview too since his word of 20 Dec 2026. Named here so that shipping it
        // takes more than adding a name to the list above.
        assertEquals(HIS_PREVIEW, flags["BACKGROUND_PAGE"])
        assertFalse("BACKGROUND_PAGE" in inEveryBuild)
        assertEquals(
            setOf(
                "MainActivity.kt", "ui/screens/settings/SettingsIndex.kt", "ui/screens/settings/fragments/ThemeFrag.kt",
                "ui/screens/settings/fragments/BackgroundPage.kt",
            ),
            readers("BACKGROUND_PAGE"),
        )
        // Without it Look and feel is as it was: the row's list of choices, the sample under it and the tuner its pencil opens.
        assertWritten("ui/screens/settings/fragments/ThemeFrag.kt", "opensInstead = if (Unreleased.BACKGROUND_PAGE) ({ tune.open = true }) else null,")
        assertWritten("MainActivity.kt", "if (Unreleased.BACKGROUND_PAGE) BackgroundPageHost(livingTune) else LivingTuneHost(livingTune)")
        assertWritten("ui/screens/settings/fragments/BackgroundPage.kt", "if (!Unreleased.BACKGROUND_PAGE) return false")
    }

    @Test
    fun `Socials and support is in the debug app and his Preview, read by the artist's page and the navigation`() {
        // His "Build it like that" of 21 Dec 2026, for 0.14. Named here so that shipping it takes more than adding a name to
        // the list above: MusicBrainz, a service the app asked nothing of before, has to be on the privacy page by then.
        assertEquals(HIS_PREVIEW, flags["ARTIST_LINKS"])
        assertFalse("ARTIST_LINKS" in inEveryBuild)
        assertEquals(setOf("ui/screens/artist/ArtistScreen.kt", "ui/navigation/AppNavGraph.kt"), readers("ARTIST_LINKS"))
        // Without it the artist's page has no row and the route is not there, so nothing asks MusicBrainz.
        assertWritten("ui/screens/artist/ArtistScreen.kt", "val linksRow: (@Composable () -> Unit)? = if (Unreleased.ARTIST_LINKS && shownName != null) ({")
        assertWritten("ui/navigation/AppNavGraph.kt", "if (Unreleased.ARTIST_LINKS) {")
    }

    @Test
    fun `the web client's video stream is on in every build, read where it was written`() {
        // His pick of 20 Dec 2026 for 0.14: the last way a song plays since YouTube's change of 18 Dec (#484, #490).
        assertTrue("WEB_VIDEO_STREAM" in inEveryBuild)
        assertEquals(setOf("utils/YTPlayerUtils.kt", "playback/MusicService.kt", "recap/RecapPlayer.kt"), readers("WEB_VIDEO_STREAM"))
        assertWritten("utils/YTPlayerUtils.kt", "internal var videoStreamInChain: Boolean = Unreleased.WEB_VIDEO_STREAM")
    }

    // ---- what went on for 0.11.5 ----
    //
    // For each: where it is read, and the check as it is written. A condition added to one of
    // those checks, another flag or the kind of build, takes the feature from a release again
    // with no flag here saying so. That is how the headers of the web client's address came to
    // hang on a developer's switch that no release has.

    @Test
    fun `a song that is gone is played from its other id in every build, and its two texts are in French`() {
        assertEquals(setOf("playback/StandIns.kt"), readers("STAND_INS"))
        assertWritten("playback/StandIns.kt", "private val enabled: () -> Boolean = { Unreleased.STAND_INS },")
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        for (name in listOf("exclusion_reason_gone", "error_cached_part_stale")) {
            assertTrue("$name is not open to translators", "<string name=\"$name\">" in english)
            assertTrue("$name has no French", "<string name=\"$name\">" in french)
        }
    }

    @Test
    fun `VISIONOS's other identities are in the chain of every build`() {
        // Read by the chain, and for the developer options' test row and the switch it stores.
        assertEquals(setOf("utils/YTPlayerUtils.kt", "playback/MusicService.kt", "ui/screens/settings/fragments/DeveloperFrag.kt"), readers("VISIONOS_IDENTITIES"))
        assertWritten("utils/YTPlayerUtils.kt", "internal var identitiesInChain: Boolean = Unreleased.VISIONOS_IDENTITIES")
    }

    @Test
    fun `the web client is in the chain of every build`() {
        assertEquals(setOf("utils/YTPlayerUtils.kt", "playback/MusicService.kt", "ui/screens/settings/fragments/DeveloperFrag.kt"), readers("WEB_FALLBACK"))
        // Not while the developer's switch asks the same client first, which is in no release,
        // and only in a build with the solver's two files, which are in every build.
        assertWritten("utils/YTPlayerUtils.kt", "val webInChain = Unreleased.WEB_FALLBACK && !trialOn && wire.canSolve()")
        assertWritten("utils/YTPlayerUtils.kt", "val trialOn = Unreleased.WEB_CLIENT_FIRST && askWebClientFirst")
        assertWritten("utils/YTPlayerUtils.kt", "if (!Unreleased.WEB_FALLBACK || !solverIsInThisBuild) return")
        for (asset in listOf("yt.solver.lib.js", "yt.solver.core.js")) {
            assertTrue("$asset is not in the build", File("src/main/assets/solver/$asset").isFile)
        }
    }

    @Test
    fun `a phone on its side gets its layout in every build`() {
        assertEquals(setOf("ui/utils/Landscape.kt"), readers("LANDSCAPE"))
        assertWritten("ui/utils/Landscape.kt", "val enabled: Boolean = Unreleased.LANDSCAPE,")
    }

    @Test
    fun `the import is in every build, in Settings, on setup's first page and in the Library`() {
        assertEquals(
            setOf(
                "ui/screens/settings/BackupSettings.kt",
                "ui/navigation/AppNavGraph.kt",
                "ui/screens/settings/SettingsTwoPane.kt",
                "ui/screens/ShortSetup.kt",
                "ui/screens/library/LibraryPlaylistsScreen.kt",
            ),
            readers("LIBRARY_IMPORT"),
        )
        assertWritten("ui/screens/ShortSetup.kt", "if (Unreleased.LIBRARY_IMPORT) {")
        assertWritten("ui/navigation/AppNavGraph.kt", "if (Unreleased.LIBRARY_IMPORT) {")
    }

    @Test
    fun `the pictures in the explanations are in every build`() {
        assertEquals(
            setOf("ui/component/Explain.kt", "ui/screens/settings/RecommendationsSettings.kt", "ui/screens/settings/fragments/PlayerFrag.kt"),
            readers("EXPLAIN_PICTURES"),
        )
        assertWritten("ui/component/Explain.kt", "val pictured = picture != null && Unreleased.EXPLAIN_PICTURES")
        assertWritten("ui/screens/settings/fragments/PlayerFrag.kt", "val pictured = Unreleased.EXPLAIN_PICTURES")
        // The picture of the row over the Best recommendations controls.
        assertWritten("ui/screens/settings/RecommendationsSettings.kt", "if (Unreleased.EXPLAIN_PICTURES) {")
    }

    @Test
    fun `Report a problem is in every build, from About`() {
        assertEquals(setOf("ui/screens/settings/AboutScreen.kt"), readers("PROBLEM_REPORT"))
        assertWritten("ui/screens/settings/AboutScreen.kt", "if (Unreleased.PROBLEM_REPORT) reportingProblem = true else uriHandler.openUri(Links.ISSUES)")
    }

    @Test
    fun `the welcome back page and the closer look at Settings are in every build`() {
        assertEquals(
            setOf("MainActivity.kt", "ui/navigation/AppNavGraph.kt", "ui/screens/settings/AboutScreen.kt", "ui/screens/walkthrough/Walkthrough.kt"),
            readers("WELCOME_BACK"),
        )
        assertWritten("ui/navigation/AppNavGraph.kt", "if (Unreleased.WELCOME_BACK) {")
        assertWritten("ui/screens/settings/AboutScreen.kt", "if (Unreleased.WELCOME_BACK) {")
    }

    // ---- what went on for 0.12 ----

    @Test
    fun `Living blur is among the player backgrounds of every build, and its words are in French`() {
        assertEquals(
            setOf(
                "ui/player/Player.kt",
                "ui/component/LyricsCard.kt",
                "ui/screens/settings/fragments/ThemeFrag.kt",
                "ui/screens/walkthrough/Walkthrough.kt",
                // The player's background behind a page under its big cover while one of its songs plays (COVER_PAGES).
                "ui/screens/CoverPage.kt",
            ),
            readers("LIVING_BACKGROUND"),
        )
        assertWritten("ui/screens/settings/fragments/ThemeFrag.kt", "PlayerBackgroundStyle.LIVING -> Unreleased.LIVING_BACKGROUND")
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        val names = Regex("""<string name="(player_background_living|player_living_[a-z_]+|new_living_blur_[a-z_]+)"""")
            .findAll(english).map { it.groupValues[1] }.toList()
        // 15 since 20 Nov 2026: the strength and smoothing sliders lost their descriptions (his answer to Ti-Die's review).
        assertEquals("Living blur's words could not all be found", 15, names.size)
        for (name in names) {
            assertTrue("$name is not open to translators", "<string name=\"$name\">" in english)
            assertTrue("$name has no French", "<string name=\"$name\">" in french)
        }
    }

    @Test
    fun `casting is in every build, and its words are in French`() {
        assertEquals(
            setOf(
                "playback/MusicService.kt",
                "playback/CastProbe.kt",
                "playback/CastSession.kt",
                "ui/player/Player.kt",
                "ui/player/CastPicker.kt",
                "cast/CastDiscovery.kt",
                "cast/CastLinks.kt",
                // Its card on the page of what is new.
                "ui/screens/walkthrough/Walkthrough.kt",
                // The Output button's switch in Look and feel, there with CAST_AT_TOP as well (on in 0.13).
                "ui/screens/settings/fragments/PlayerButtonsFrag.kt",
                // The cast button among the pins (PlayerPin.CAST), offered only where casting is.
                "ui/player/PinActions.kt",
                // The style pictures above it draw the cast button only where the app casts.
                "ui/screens/settings/fragments/PlayerStyleSample.kt",
            ),
            readers("CASTING"),
        )
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        // The Output button's words are CAST_AT_TOP's, and the public Wi-Fi line under the cast list his pick of 20 Nov 2026:
        // open to translators since 0.13's push of that evening, French beside them.
        val heldWithCastAtTop = setOf("output_pill", "output_pill_description", "cast_public_wifi")
        for (name in heldWithCastAtTop) {
            assertTrue("$name is not open in English", "<string name=\"$name\">" in english)
            assertTrue("$name has no French", "<string name=\"$name\">" in french)
        }
        val names = Regex("""<string name="(cast|cast_[a-z_]+|output_[a-z_]+)"""")
            .findAll(english).map { it.groupValues[1] }.filter { it !in heldWithCastAtTop }.toList()
        assertEquals("Casting's words could not all be found", 23, names.size)
        for (name in names) {
            assertTrue("$name is not open to translators", "<string name=\"$name\">" in english)
            assertTrue("$name has no French", "<string name=\"$name\">" in french)
        }
    }

    // ---- what goes on for 0.13 ----

    @Test
    fun `the clean-up of the extra download copies is in debug builds only, read where it was written, its texts open`() {
        // It could keep a file cut short and delete the whole ones (30 Nov 2026): not for testers either, until it can tell.
        assertEquals(DEBUG_ONLY, flags["DOWNLOAD_COPIES_CLEANUP"])
        assertEquals(
            setOf(
                "playback/DownloadUtil.kt", "playback/DownloadCopiesCleanup.kt", "ui/component/DownloadCopiesNote.kt",
                "ui/screens/playlist/AutoPlaylistScreen.kt",
            ),
            readers("DOWNLOAD_COPIES_CLEANUP"),
        )
        assertWritten("playback/DownloadUtil.kt", "if (Unreleased.DOWNLOAD_COPIES_CLEANUP) {")
        assertWritten("playback/DownloadCopiesCleanup.kt", "if (!Unreleased.DOWNLOAD_COPIES_CLEANUP || _state.value is State.Removing) return")
        assertWritten("ui/component/DownloadCopiesNote.kt", "if (!Unreleased.DOWNLOAD_COPIES_CLEANUP) return")
        assertWritten("ui/screens/playlist/AutoPlaylistScreen.kt", "if (playlistType == PlaylistType.DOWNLOAD && Unreleased.DOWNLOAD_COPIES_CLEANUP) {")
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        for (name in listOf("dl_copies_title", "dl_copies_body", "dl_copies_remove", "dl_copies_not_now", "dl_copies_removing", "dl_copies_removed")) {
            assertTrue("$name is not open to translators", Regex("""<(string|plurals) name="$name">""").containsMatchIn(english))
            assertTrue("$name has no French", Regex("""<(string|plurals) name="$name">""").containsMatchIn(french))
        }
    }

    // ---- what goes on for 0.12.5 ----

    @Test
    fun `SABR is the last rung of every build, under the maintainer's switch, and its two developer switches stay out of a release`() {
        assertEquals(setOf("utils/YTPlayerUtils.kt"), readers("SABR_RUNG"))
        assertWritten("utils/YTPlayerUtils.kt", "if (result.isFailure && Unreleased.SABR_RUNG && RemoteRoutes.sabr && sabrMayTakeOver(failure)) {")
        // "Stream over SABR only" and "Take every direct address for refused": rows of the
        // developer options, read in a debug or preview build only. A restored backup can bring a
        // switch that is on into a release, which has no row to turn it off with.
        assertEquals("BuildConfig.PREVIEW_FEATURES", flags["SABR"])
        assertEquals(
            setOf("utils/YTPlayerUtils.kt", "playback/MusicService.kt", "playback/DownloadUtil.kt", "ui/screens/settings/fragments/DeveloperFrag.kt"),
            readers("SABR"),
        )
        assertWritten("playback/MusicService.kt", "if (BuildConfig.PREVIEW_FEATURES && Unreleased.SABR) {")
        assertWritten("ui/screens/settings/fragments/DeveloperFrag.kt", "if (BuildConfig.PREVIEW_FEATURES && Unreleased.SABR) {")
        for (path in listOf("playback/MusicService.kt", "playback/DownloadUtil.kt")) {
            assertWritten(path, "val streamed = if (BuildConfig.PREVIEW_FEATURES && Unreleased.SABR && YTPlayerUtils.sabrOnly) {")
        }
    }

    @Test
    fun `the share page is in every build, with its row in Settings, what Share sends and its card among what is new`() {
        assertEquals(
            setOf("ui/screens/settings/LibrarySettings.kt", "ui/menu/ShareLinkMenu.kt", "ui/screens/walkthrough/Walkthrough.kt"),
            readers("SHARE_PAGE"),
        )
        assertWritten("ui/screens/settings/LibrarySettings.kt", "if (Unreleased.SHARE_PAGE) ShareLinksFrag()")
        // What Share sends is what the setting says, in a release as well.
        assertWritten("ui/menu/ShareLinkMenu.kt", "when (val action = ShareLinks.decide(link, if (Unreleased.SHARE_PAGE && BuiltInKeys.official) chosen else ShareLinkKind.YOUTUBE_MUSIC)) {")
        assertWritten("ui/screens/walkthrough/Walkthrough.kt", "there = { Unreleased.SHARE_PAGE },")
    }
}
