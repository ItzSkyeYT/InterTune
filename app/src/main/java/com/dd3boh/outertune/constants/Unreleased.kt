/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import com.dd3boh.outertune.BuildConfig

/**
 * Finished, on the branch, and not announced yet.
 *
 * 0.11 is the recommendations release. 0.10.8 is a small one that happens to be cut from the same
 * branch, because the small things were built on top of the large ones and unpicking them would
 * mean two branches and two sets of fixes. So the engine's own row, the widget and everything
 * that only makes sense beside them are held behind this one switch instead, and the branch stays
 * single.
 *
 * What still ships in 0.10.8 is the part that has to: the listening log. It starts recording now
 * so that the engine has something to learn from on the day it arrives, and Pause listening
 * history under Settings > Library and content turns it off. The ledger of what it recorded stays
 * visible for the same reason, because a log nobody can see is not one anybody should accept.
 *
 * Debug builds have it on, release builds do not. The debug build is the one used for daily
 * listening precisely because it has the engine, and a gate that took that away every time a test
 * build was installed was a gate that had outgrown its job. The release is what 0.10.8 is about,
 * and `assembleCoreRelease` is what proves the gate still holds.
 *
 * What is held back reads [BuildConfig.PREVIEW_FEATURES]: on in the debug app, the Preview and the
 * Tester app, off in a release. What is for the debug app alone reads [BuildConfig.DEV_BUILD] beside
 * its build type; developer rows and test switches read DEV_BUILD too (the debug app and the Preview,
 * never testers). None reads BuildConfig.DEBUG, which only says whether a build is debuggable: neither
 * the Tester app nor the Preview is (both are compiled ahead like a release, so that they run as smooth
 * as one).
 * DEBUG is for debugging aids alone (DevBuildTest lists them). ReleasedFlagsTest fails, with the
 * flag's name, for a flag that reads DEBUG.
 *
 * For 0.11: the widget is on already (both components enabled in AndroidManifest.xml), and [ENGINE]
 * is on in releases too, decided on 27 Sep 2026. The file stays for what is still held back.
 */
object Unreleased {
    /**
     * Listening rooms (together/): a room that follows its host, through Nostr relays, step 1 of
     * the three he said yes to for 0.13 (17 Oct 2026). On for everyone in 0.13, his word of 14 Nov
     * 2026 ("listen together goes to 0.13"); before that debug and Preview builds only.
     */
    val LISTEN_TOGETHER = true

    /**
     * The engine as a Quick picks source: Best recommendations, Try both, the context chips that
     * only appear above its row, and the settings that only steer it.
     *
     * It also gated Last.fm for similar songs. Decided for 0.11: it stays opt in. Nothing goes to
     * Last.fm until the listener says yes, and the question (LastFmSimilarOptInCard) is put to them
     * in setup and, after the update, in the catch-up screen; lastFmQuestionAskable reads this.
     */
    val ENGINE = true

    /**
     * Import from another app, under Settings > Backup and restore: an export file from
     * Exportify, TuneMyMusic, Soundiiz or Apple Music, matched against YouTube with TrackMatch,
     * with a review screen for what it is unsure of, made into local playlists. Setup's first
     * page leads to it too, beside "I have a backup", and so does the Library, beside making a
     * playlist: the Playlists menu, the plus's dialog and the page with no playlists (#340).
     *
     * On in every build from 0.11.5. Tried end to end on a Pixel 5 on 12 Oct 2026 with a file of 25
     * songs: looked up, checked by hand, the app killed twice in the middle, the playlists made.
     * And the same day on an emulator with files of 497 and of 493 songs, the second with no
     * lengths and sixteen playlists: about 0.9 s a song, a kill half way survived, and one search
     * that YouTube answered with an error for some seconds, which the matcher now waits out.
     * Not tried: a large import while signed in. Left to tidy: this flag and the five checks that
     * read it, in BackupSettings, the nav graph, SettingsTwoPane, ShortSetup and
     * LibraryPlaylistsScreen (libraryImport, which LibraryScreen's plus uses too).
     */
    val LIBRARY_IMPORT = true

    /**
     * "Links you share" under Library and content: a song or an album can go out as a link to the share
     * page (ShareLinks.PAGE), where whoever opens it picks their own music app.
     *
     * On in every build from 0.12.5 (decided on 23 Oct 2026, with the page live at
     * intertune.app/s/). Everybody starts with nothing chosen: the first share that has a
     * page asks which link to send, and the pick is the setting from then on (ShareLinks.START,
     * rememberShareLink). Its six new or redrafted texts (the What's new entry's four, the line
     * under the question and the row's value before a pick) are English only and not for
     * translators yet. Left to tidy: the flag and the three checks that read it, in
     * LibrarySettings, rememberShareLink and the What's new entry in Walkthrough,
     * and its row's entry in SETTINGS_INDEX.
     */
    val SHARE_PAGE = true

    /**
     * Keep radios up to date the whole way (AdaptivePass, QueuePlanner, QueueBoard.applyAdaptive):
     * a song further down a radio that stops fitting makes way, in its own place, for a fresh pick
     * like the songs the listener kept or liked, from their related lists stored on the phone, or
     * from the radio page of the newest of them when those give too few or explicit songs are
     * hidden; a like puts two picks like it after the next two songs; what the listener keeps
     * skipping across days counts against a song (SkipHabits); the queue sheet says what changed
     * and marks the new songs. The limits stay: the next four songs never change (two after a skip
     * or a like), nothing moves while the queue is on screen, and a pass changes at most two fifths
     * of what is ahead (three quarters after a skip or a like) and never all of it.
     *
     * Without it a release runs the pass that only takes songs out (AdaptiveQueue.plan), now with
     * what it learns from skips, likes and plain runs, which the branch had as ADAPTIVE_LEARNS. What
     * is not behind this flag: only radios and mixes change, the memory of what a radio played
     * across a force close, the fold that follows a switch of queue, and the note's place under the
     * songs on show.
     *
     * On in every build from 0.12 (19 Oct 2026), after a run on the Pixel 5: a like put two picks
     * right after the locked songs, a skip swapped a song by its artist close ahead, the sheet said
     * so and marked them, a force close brought it all back, and a playlist was left alone. To tidy
     * in 0.13: delete it with the one check that reads it, in MusicService.replanQueueTail, and
     * AdaptiveQueue.plan with the part of replanQueueTail that calls it.
     */
    val ADAPTIVE_PASS = true

    /**
     * Lyrics sources under Lyrics: the four sources in one list, each with a tick to switch it off
     * and a handle to set the order they are asked in (LyricsSources). Without it, the LRCLIB and
     * KuGou switches as before, and the order is the old fixed one; the order and the two YouTube
     * switches are read in every build, so nothing changes for anyone who never saw the list.
     *
     * Unit tests only (LyricsSourcesTest), not yet seen on a screen. For 0.12. Its nine texts are
     * English only and held back. To ship: set this to true, or delete it with the one check that
     * reads it, in LyricFrag, and the three entries of SETTINGS_INDEX that say which rows it shows.
     */
    val LYRICS_SOURCES = true

    /**
     * NetEase Cloud Music among the lyrics sources (NetEaseLyricsProvider), for its words timed one by one: of 81
     * songs that had only line timing in the measurement of 23 Nov 2026 (experiments/features/lyrics-sources/
     * measure-1123), NetEase timed 19 word by word. Asked right after Better Lyrics (LyricsSources.DEFAULT), and taken
     * by the automatic lookup only when it has the words timed one by one; Search lyrics gets whatever it has. Its
     * row in Lyrics sources has a tick and two texts held from translators, French beside them, and Report a problem
     * says whether it is on. Without the flag it is in no order and never asked, and a saved order naming it drops it.
     *
     * Testers first (his yes of 11 Dec 2026, after measure-1211: NetEase 15 and Unison 6 more songs of 200 timed word by
     * word, every one the same recording, none of them a song with no lyrics at all).
     */
    val LYRICS_NETEASE = BuildConfig.PREVIEW_FEATURES

    /**
     * The equalizer in the app (EqualizerAudioProcessor): ten bands from 31 Hz to 16 kHz, presets,
     * under Player and audio. The processor is in every build's chain and passes everything through
     * untouched unless this is on and the curve is not flat. Measured band by band in
     * EqualizerAudioProcessorTest. On in every build from 0.12 (19 Oct 2026). To tidy in 0.13:
     * delete it with the two checks that read it, in MusicService and PlayerSettings, the one that
     * registers its screen in AppNavGraph, and the tour stop's condition in Walkthrough.
     */
    val EQUALIZER = true

    /**
     * "Living blur" among the player background styles: the cover reduced to patches of colour
     * that breathe with the music (LivingBackground, LevelTap). On in every build from 0.12
     * (decided on 17 Oct 2026), with its words open to translators and in French. Left to tidy:
     * the flag and the checks that read it, in Player.kt, LyricsCard, ThemeFrag and Walkthrough.kt.
     */
    val LIVING_BACKGROUND = true

    /**
     * Living blur tuned on the whole screen (his ask of 20 Nov 2026, a mockup first): the player's picture over
     * the whole screen and the three settings in one glass bar (LivingBlurTune), opened from the sample in Look
     * and feel. In the debug app, the Preview and the Tester app since his pick of 20 Nov 2026 ("Into the Preview"),
     * and on for everyone in 0.13 on his yes of the same evening ("i like the fullscreen thing you made for today").
     * Without it there is no button under the sample to open it, and since Living blur's rows in Look and feel went
     * (27 Nov 2026) nothing would set the three: tidy the flag away, never turn it off.
     */
    val LIVING_TUNE = true

    /**
     * The welcome back page: after an update, what is new since the version somebody came from,
     * each thing with a "Show me" that leads to where it lives, and a walk round Settings
     * (WelcomeBack.kt, Walkthrough.kt). It does not open by itself: a card at the top of Home
     * says how many things are new and opens it (welcomeCardFor), and About has it as well.
     * Without the flag a returning user gets the tour's new stops, as before. With it the
     * tutorial's walk ends on a question, whether to look closer at the settings, and the tour
     * that follows a yes goes into each screen of Settings (SETTINGS_CLOSER_LOOK), also started
     * from About. On in every build from 0.11.5 (his yes of 14 Oct 2026), which brings three
     * things of its own to the page: the import, the pictures in the explanations and Report a
     * problem. Its strings and the closer look's are open to translators and in French. Left to
     * tidy: the flag and the checks that read it, in Walkthrough.kt, AboutScreen and AppNavGraph.
     */
    val WELCOME_BACK = true

    /**
     * The widget's settings with the home screen's wallpaper behind the preview instead of a patch
     * of colour, so a see-through widget can be judged against what it will sit on
     * (WidgetConfigActivity.showWallpaperBehind). Written without a phone to look at it on: how
     * One UI draws it, in light and dark, is not known yet. When it is agreed: set this to true,
     * or delete it with the check that reads it and move the three window settings into
     * Theme.InterTune.WidgetConfig.
     */
    val WIDGET_ON_WALLPAPER = BuildConfig.PREVIEW_FEATURES

    /**
     * Similar artists in the Favourite artists mix, and the "Favourites only" switch on that page
     * that keeps them out (FavouritesGuests, FavouritesSql.SIMILAR_TO_BOOKMARKED_ARTISTS). Built
     * for 0.11.5 and tested as logic, but never looked at on a phone, and whether the switch
     * starts on or off is not decided. Without it the mix is the bookmarked artists only, as
     * before. When it is agreed: set this to true or delete it with the two checks that read it,
     * in AutoPlaylistViewModel and AutoPlaylistScreen, and make its strings translatable.
     */
    val FAVOURITES_GUESTS = BuildConfig.PREVIEW_FEATURES

    /**
     * A layout for a phone on its side (Landscape.kt): the navigation rail whenever the window is
     * short, the search pill and the mini player at their upright width instead of the width of
     * the screen, lists two rows abreast, and an album with its cover beside its songs. A first
     * cut, and it does not reach every screen yet.
     *
     * On in every build from 0.11.5. It has no text of its own. In a release Settings on a phone
     * on its side is the four cards set two by two: the two panes are SETTINGS_TWO_PANE's, which
     * is held back. Left to tidy: the flag and the one check that reads it, the default of
     * Landscape.enabled.
     */
    val LANDSCAPE = true

    /**
     * A shorter first-run setup (ShortSetup.kt): three pages in place of six. What the app is,
     * with the way to restore a backup; signing in, or not; and the questions of the old exit
     * page, one at a time with a yes and a no, and one Done (SetupQuestions). Look and feel,
     * local media and the downloads folder are not asked about: they stay in Settings, at the
     * defaults the old pages left them on.
     *
     * With it, access to the music on the device is asked for where somebody has gone that needs
     * it, Folders or the local scanner, or as local media is turned on, and no longer by the
     * automatic scan at start, which put the system's prompt over whatever was on screen at the
     * first start after setup (MediaPermissionAsk).
     *
     * Agreed for 0.11.5 on 10 Oct 2026 ("ship the onboarding in 0.11.5"): on in every build, its
     * setup_ strings open to translators and in French. What is left is tidying: the flag with
     * the checks that read it, in AppNavGraph and MediaPermissionAsk, and SetupWizard.kt with the
     * strings only it uses, which nothing reaches any more. What "Hear about new versions?" is
     * taken as when nobody answers it (SetupChoices.UPDATES_DEFAULT) is as it was built: a no.
     */
    val SHORT_SETUP = true

    /**
     * A song whose own id YouTube calls gone, played from the id the same recording has now, and
     * kept out of the recommendation rows when no copy of it plays (StandIns, GoneSongs).
     *
     * Seen working on the emulator with made-up dead ids, and once on a real one: a liked song
     * taken off YouTube, on a phone signed in, played from the id it has now a second and a half
     * after the tap (9 Oct 2026). It sits on the path every song takes, and the hard part,
     * telling a copy from another take of the song, has met that one song of a real library and
     * no more. Without it a song that is gone fails as it always has, and nothing is searched
     * for, noted or left out.
     *
     * On in every build from 0.11.5, with its two texts, exclusion_reason_gone and
     * error_cached_part_stale, open to translators and in French. Left to tidy: the flag and the
     * one check that reads it, in StandIns.
     */
    val STAND_INS = true

    /**
     * The sign-in page says when the sign-in is made and goes back by itself to where it was
     * opened from, setup or the account's settings (LoginScreen, SignedIn). Without it the page
     * stays on YouTube Music's own site, signed in, and the way back is for the user to find.
     *
     * With it the page is also opened signed out each time, its cookies cleared first, so that a
     * sign-in made as the wrong account can be made again as another: without it the page comes
     * up at once as the account before. And a page that reaches YouTube Music signed out no
     * longer replaces the sign-in the app holds.
     *
     * Its decisions are tested as logic, and seen on a Pixel 5: with a made-up sign-in cookie put
     * into the page, going back to setup, going back to the settings, and the line with Done; and
     * with one real sign-in, from setup, on 9 Oct 2026.
     *
     * On in every build from 0.11.5, with the short setup, which cannot do without it: its
     * sign-in page says who is signed in when the page comes back, and offers "Use another
     * account", which only means something if the page then opens signed out. Its three strings
     * are open to translators and in French. Left to tidy: the flag and the checks that read it,
     * in LoginScreen.
     */
    val LOGIN_RETURNS = true

    /**
     * A setting named in an explanation is a link to it: a tap closes the explanation, opens the
     * screen the setting is on, scrolls to its row and flashes it (SettingJumps, SettingJumpHost).
     * The names an explanation writes in quotation marks are what can be links, and they are the
     * ones the list knows the place of: every setting the tour stops at, a few rows marked for
     * this alone, and the choices of three settings.
     *
     * A first cut to look at on a phone, not agreed for a release. Without it an explanation is
     * plain text, as before. When it is agreed: set this to true, or delete it with the one check
     * that reads it, in Explain.kt.
     */
    val EXPLANATION_LINKS = BuildConfig.PREVIEW_FEATURES

    /**
     * A small moving picture at the head of an explanation, in the manner of the ones Android's
     * own Settings shows: drawn in the app from the theme's colours (ExplainPictures.kt), still
     * on a phone with animations off, no words in it. Four so far: Fade between tracks, head
     * tracking and Quieter as you walk away, each in its explanation, and the sound stage, held
     * over the sliders that set it, which then have no (i) of their own. Without it an
     * explanation is its words, as before.
     *
     * On in every build from 0.11.5. It has no text of its own. In a release the stage picture
     * has one slider under it, Stage width: the others it can show are SPATIAL_TUNING's and
     * DIRECT_AMBIENT's, held back, and it draws them as they are without those. To drop it: this
     * flag, the file, the `picture` argument through Explain.kt and at the rows that give it,
     * and the picture over the stage sliders in PlayerFrag.
     */
    val EXPLAIN_PICTURES = true

    /**
     * "Ask YouTube Music's web client first" in the developer options: an experiment for the day
     * VISIONOS, the one client that serves whole songs, stops. With the switch on every song is
     * asked of WEB_REMIX before the chain as it is, with the signature timestamp and a po token
     * (YTPlayerUtils.TRIAL_CLIENT), and the chain is asked as ever when that gives no stream.
     *
     * Off unless somebody switches it on, and never in a release. It is not a feature to agree
     * on. On 9 Oct 2026 it showed where that road ends today: WEB_REMIX answers, and the address
     * it gives is in a cipher NewPipeExtractor can no longer undo. So with the switch on that
     * address goes to a solver instead (utils/cipher): yt-dlp's, run in a WebView. Everything
     * round the solver is built and tested with a stand-in for it. The solver's own two files
     * are in assets/solver since 10 Oct 2026, with their licence beside them, and with them the
     * address plays. Delete it with the three checks that read it, in MusicService, DeveloperFrag
     * and YTPlayerUtils, once it has served its purpose: the fallback below does not need it.
     * Nor does the fetching of a web client's address, which used to ask this switch whether to
     * send the page's headers and now reads that off the address alone (WebStreamHeaders).
     */
    val WEB_CLIENT_FIRST = BuildConfig.PREVIEW_FEATURES

    /**
     * SABR's two developer switches, test tools read in a debug or preview build only: "Stream
     * over SABR only", which plays each song over SABR from the VISIONOS answer the walk already
     * has (playback/sabr/SabrOver), and "Take every direct address for refused", which has the
     * walk end on SABR's rung ([SABR_RUNG]). SABR itself is the way YouTube's own apps stream,
     * built from InnerTubeX (the sabr module, see experiments/features/sabr/PLAN.md).
     *
     * Stays held back in 0.12.5: SABR itself reaches everyone through [SABR_RUNG] and [SABR_AHEAD],
     * and a switch of these restored from a debug build's backup would have no row in a release.
     */
    val SABR = BuildConfig.PREVIEW_FEATURES

    /**
     * SABR as the last rung of the walk: when YouTube turned every direct address down, the song
     * plays over SABR from a VISIONOS answer of that walk instead of failing
     * (YTPlayerUtils.sabrRung). Reached only where a song would otherwise fail, so an ordinary day
     * never touches it, and the maintainer can turn it off without an update (RemoteRoutes.sabr).
     * The clock that paces it runs whenever a SABR read is open, whatever this says (SabrClock).
     *
     * On in every build from 0.12.5.
     */
    val SABR_RUNG = true

    /**
     * A song played over SABR read ahead of the player (SabrFile.Ahead, SabrAhead): the rest of it
     * on a stream four times faster than it plays, held on the phone, and once it is held to its
     * end the next song in the queue as well. A connection lost mid-song or at the change of song
     * then stops nothing while what is held lasts. Without it SABR has about 15 s of music ahead,
     * YouTube's readahead, where a direct address has ExoPlayer's 50 s. Never for a download, which
     * has its own fast clock, nor while casting, and not with Data Saver on. Held in memory, at
     * most 16 MB a song, and at each change of the queue only the song playing and the next one
     * keep theirs, so the song cache and its size are left as they are: a song reaches the cache
     * as it plays, as before.
     *
     * JVM tests (SabrFileAheadTest, SabrAheadTest) and the read-only emulator only (23 Oct 2026,
     * experiments/features/sabr/prefetch). To ship: set this to true, or delete it with the checks
     * that read it, in SabrOver and MusicService.
     *
     * On in every build from 0.12.5, picked on 26 Oct 2026.
     */
    val SABR_AHEAD = true

    /**
     * YouTube Music's web client as one of the stream chain's own, written after VISIONOS
     * (YTPlayerUtils.WEB_FALLBACK_CLIENT): the day VISIONOS gives no stream it is asked by
     * itself, and it is first for the songs after that for as long as it serves.
     *
     * It played on a phone on 10 Oct 2026, three songs asked first by the switch above. In the
     * chain it is asked only once VISIONOS has been refused, also with a new visitorData, so
     * while VISIONOS serves nothing about a song changes: no player script is fetched, no po
     * token made, no WebView opened.
     *
     * Needs the solver's files in the build (assets/solver) and does nothing without them.
     * They are in the tree since 10 Oct 2026, so every build has them.
     *
     * On in every build from 0.11.5. It has no text of its own. The developer options' "Pretend
     * VISIONOS is blocked", by which it was heard taking over, stays a debug and preview build's
     * (VisionosTest.offered). Left to tidy: the flag and the checks that read it, in
     * YTPlayerUtils, and in MusicService and DeveloperFrag for that row.
     */
    val WEB_FALLBACK = true

    /**
     * When YouTube refuses the web client's audio, the song plays from its video stream instead
     * (YTPlayerUtils.VIDEO_STREAM_ITAG): itag 18, a 360p video and the song's AAC in one MP4, which
     * the same answer offers. On 8 Dec 2026 the Dell's emulator had every app client turn the
     * connection away and the web client's audio address refused with every token, while from the
     * PC, with no token, that answer's itag 18 played whole, an official video and an art track
     * alike (experiments/features/web-403-1208). Asked only for the chain's web client and the
     * account's, once their audio is refused, with its signature and n solved in the same round;
     * mid-song first when it is the stream the player has bytes of.
     *
     * Never for a download, a receiver or a cast's AAC, never an upload's, and never kept in the
     * song cache. The player and the Recap's are built with their video tracks off, so its video
     * is never decoded. Without the flag the walk, the players and the cache are what they were.
     *
     * On in every build since 20 Dec 2026, his pick for 0.14 ("wait what thats peak", then "Bring it to 0.14"): since
     * YouTube's change of 18 Dec the web client's audio is refused past 512 KB with every token (#484, #490), and this is
     * the last way a song still plays. The audio is no longer waited for 6 s first when it can follow (checkTrialAddress's
     * settle), and the stall guard takes it for about 400 kbps (StreamPace.VIDEO_STREAM_NEED).
     */
    val WEB_VIDEO_STREAM = true

    /**
     * VISIONOS under the two other versions and user agents other projects ask it with, written
     * in the stream chain right after VISIONOS itself (YTPlayerUtils.VISIONOS_IDENTITIES). Asked
     * only when VISIONOS gave no stream, a request each, and whichever serves is asked first from
     * then on. Both played whole songs on 9 and 10 Oct 2026 when the stream probe asked them.
     *
     * Needs nothing else in the build.
     *
     * On in every build from 0.11.5. It has no text of its own. Left to tidy: the flag and the
     * checks that read it, in YTPlayerUtils, and in MusicService and DeveloperFrag for the
     * developer options' "Pretend VISIONOS is blocked", which stays a debug and preview build's.
     */
    val VISIONOS_IDENTITIES = true

    /**
     * The theme takes as much colour from a cover as the cover has (CoverAccent). A black and
     * white cover with a tint in it gives controls that are nearly grey, where it gave them in
     * full colour, and a cover of greys gives grey ones, where it gave blue. A cover in colour
     * gives what it always did.
     *
     * Its numbers were set on fourteen covers and looked at on a Pixel 5. Without it the theme
     * is the cover's hue at full strength, as before. On in every build from 0.11.5 (his yes of
     * 14 Oct 2026). Left to tidy: the flag and the two checks that read it, both in Theme.kt.
     */
    val COVER_ACCENT = true

    /**
     * With Liquid glass on, the bar at the foot of the queue is one pane of glass standing clear
     * of the edges, as the dock is: the queue's name, its place and the five buttons on it, over
     * the cover the player draws out of focus (QueueSheet's backdrop). The queue itself stays
     * one flat colour.
     *
     * Seen on a Pixel 5 and not on One UI. Without it the bar is as it was. On in every build
     * from 0.11.5 (his yes of 14 Oct 2026). Left to tidy: the flag and the one check that reads
     * it, in Player.kt.
     */
    val GLASS_QUEUE = true

    /**
     * Settings in a wide window, a phone on its side or a tablet, as two panes: the list of
     * screens stays on the left and the one chosen is open on the right (SettingsTwoPane), where
     * the list was four cards set two by two that showed three rows. Needs LANDSCAPE, which is
     * what measures the window.
     *
     * A first cut, seen on an emulator. What a screen leads on to still opens over the whole
     * window. Without it the list is the cards. When it is agreed: set this to true, or delete it
     * with the one check that reads it, in SettingsScreen.
     */
    val SETTINGS_TWO_PANE = BuildConfig.PREVIEW_FEATURES

    /**
     * A recording in 5.1 or 7.1 goes through the spatial renderer as its own loudspeakers, each
     * channel where its speaker stands, when Spatial audio is on Headphones
     * (BinauralAudioProcessor, SurroundLayout). Without it the renderer takes two channels only,
     * as before, and the phone folds a surround recording down itself.
     *
     * Tested as arithmetic, heard as a tone going round, and seen taking a six and an eight
     * channel file in the app on an emulator. No music in surround has been listened to through
     * it, and YouTube Music has none: this is for local files. When it is agreed: set this to
     * true, or delete it with the one check that reads it, in BinauralAudioProcessor.onConfigure.
     */
    val SURROUND_IN = BuildConfig.PREVIEW_FEATURES

    /**
     * Three more controls under Spatial audio on Headphones, for a stereo recording: "Strength",
     * how much of the rendering is heard with the recording as it came mixed back in; "Room",
     * the first reflections of a small room round the two speakers; and "Leave the bass alone",
     * which sends the notes under 120 Hz round the rendering (BinauralAudioProcessor.strength,
     * room and bassDirect). All three start where nothing changes: all of it, no room, the bass
     * rendered.
     *
     * Tested as arithmetic and not yet judged by ear, which is the whole of what they are for.
     * Without it the three rows are not shown and the renderer is as it was. When it is agreed:
     * set this to true, or delete it with the checks that read it, in PlayerFrag, MusicService
     * and the entries of its rows in SETTINGS_INDEX, and make its six strings translatable.
     */
    val SPATIAL_TUNING = BuildConfig.PREVIEW_FEATURES

    /**
     * An experiment for a stereo recording under Spatial audio on Headphones: "Ambience". The
     * recording is taken apart into the sound itself, which stays with the two speakers, and
     * what its channels do not share, the hall and the reverb, which is moved out towards the
     * listener's sides and given back the tone the move takes from it
     * (DirectAmbientSplit, BinauralAudioProcessor.ambience). At 0, where it starts, nothing is
     * taken apart. Above 0 everything comes out 21 thousandths of a second later, and leaving
     * or reaching 0 while a song plays drops or repeats that much of it.
     *
     * Measured and not yet heard: the one controlled listening test there is found no gain from
     * this kind of thing, so it is here to be judged by ear and dropped if it does not convince.
     * Its row is the last under the three of SPATIAL_TUNING and is shown only with them. To
     * drop it: this flag, the row in PlayerFrag and its entry in SETTINGS_INDEX, the collector in
     * MusicService, the key, two strings, DirectAmbientSplit and everything named "air" in
     * BinauralAudioProcessor.
     */
    val DIRECT_AMBIENT = BuildConfig.PREVIEW_FEATURES

    /**
     * What Android Auto is shown, reworked for somebody who is driving (AutoBrowse): a first
     * tab, "For you", of covers that play at a tap (the liked songs and the downloads shuffled,
     * then Quick picks, Keep listening and Forgotten favourites), playlists as covers that open
     * on a Shuffle row, and a library that opens on what was played lately, with albums and
     * artists as covers and its songs newest first and capped. Across the top of every tab,
     * what is playing: a row to tap to get back to the player. And covers at all: the car loads a
     * picture from one of the app's own addresses and not from the web, so every cover was a
     * grey square; AutoArtProvider now serves them. Behind the cog the car puts over the tabs,
     * four of the phone's settings (AutoSettings), which is what the Car App Library is in the
     * build for: a car draws an app's own screens from that and nothing else.
     *
     * Without it the car gets the four lists it always had, Songs, Artists, Albums and
     * Playlists, no cog, and the provider is asked for nothing. Seen in the desktop head unit
     * against a Pixel 5; not in a car. To drop it: this flag, AutoBrowse, AutoSettings and
     * AutoArtProvider with their entries in the manifest, "template" in automotive_app_desc.xml
     * and the Car App Library in the build, the branches that read the flag in
     * MediaLibrarySessionCallback and MusicService, the four kinds of request it added to
     * PlayRequest, three drawables and nine strings.
     */
    val AUTO_REWORK = BuildConfig.PREVIEW_FEATURES

    /**
     * "Bluetooth signal log", the row under "Quieter as you walk away" (ProximityProbe): the
     * hundred second walk that answered whether signal strength can stand for distance. It
     * writes down every Bluetooth device the phone hears, with its address and its name, which
     * is right for a measurement and wrong for a release: 0.11 and 0.11.1 showed the row to
     * anyone with the setting on, and kept the files where Android backs them up.
     *
     * Never in a release. A debug build keeps it for the day the measurement is wanted again,
     * and writes to the cache. The app deletes the files those two releases left, at start
     * (ProximityProbe.forgetOldLogs). To drop it: this flag, the row in PlayerFrag,
     * ProximityProbe but for forgetOldLogs, and eleven strings.
     */
    val SIGNAL_LOG = BuildConfig.PREVIEW_FEATURES

    /**
     * "Submit a bug report" in About opens a page of the app's own instead of the browser: the
     * last thing that went wrong as the phone's log has it, with what led up to it, to copy or to
     * take to the bug form with the version and the phone already filled in (ProblemReportDialog,
     * ProblemLog). Asked for on 13 Oct 2026, after a report of a fault that showed no message.
     *
     * On in every build from 0.11.5 (his yes of 14 Oct 2026), its nine strings open to
     * translators and in French. Known limit: it shows only what the phone's log still holds,
     * which a busy phone turns over within the hour. Left to tidy: the flag and the check that
     * reads it in AboutScreen.
     */
    val PROBLEM_REPORT = true

    /**
     * Report a problem keeps a log of each time the app runs and lists them, the newest first and
     * picked, so a fault from before an update can still be sent (RunLogs, and the list in
     * ProblemReportDialog). Asked for on 13 Oct 2026 and again on 20 Oct, after 0.12.
     *
     * On in every build from 0.12.1, his word of 20 Oct 2026 ("include it 0.12.1"). It writes up
     * to [com.dd3boh.outertune.utils.RunLogs.KEEP] files of about a megabyte at most, kept out of
     * backups. Its seven strings wait for his yes before translators.
     */
    val PREVIOUS_LOGS = true

    /**
     * Casting to Chromecasts, FCast receivers and DLNA renderers, with the phone serving the audio
     * over a local HTTP server (the cast package, and CastSession, RemotePlayer and RoutedPlayer in
     * playback), reached from the output button under the player's controls.
     *
     * On in every build from 0.12 (decided on 18 Oct 2026), its 23 texts open to translators and
     * in French. With it on every song plays through RoutedPlayer, which hands playback to a
     * receiver and back; with it off nothing about casting existed at runtime. Played on a
     * Chromecast Ultra since 13 Oct 2026 and on FCast Receiver 2.1.5 on a Pixel 5 since 18 Oct;
     * DLNA so far against the mock receiver only.
     * Left to tidy: the flag and the checks that read it, in MusicService, CastProbe, CastSession,
     * Player.kt, CastPicker, CastDiscovery and CastLinks.
     */
    val CASTING = true

    /**
     * AutoMix, under Player and audio: a song that ends by itself blends into the next one, as a DJ
     * set runs. The next song's opening is read and analysed ahead of time, the last stage of the
     * audio chain holds the end of the song going out, and the two are played into each other: on
     * the beat when both have a steady one, as a plain blend when less is known, and as the change
     * of today whenever anything is unsure or not ready in time (the playback/automix package and
     * the :mix module). Never for a song chosen by hand, a seek, repeat one or casting.
     *
     * For 0.13. Its analysis and its mixes were checked on the PC (AutomixTrial, 38 songs, through
     * a model of media3's audio sink), not yet heard on a phone. The setting starts off, and with
     * it off, or this off, playback is what it was. To ship: set this to true, or delete it with
     * the checks that read it, in MusicService, PlayerSettings, PlayerFrag and DeveloperFrag.
     *
     * Debug builds only since 26 Oct 2026: kept out of the previews that testers get.
     */
    val AUTOMIX = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Mix, the next step of AutoMix: a Mix switch on each playlist, a line between two songs that
     * says how one goes into the next, and a page to shape that change by hand and hear it as it
     * will play, on lows, mids and highs (experiments/features/automix/DESIGN.md, 21 Oct 2026).
     * A change saved by hand belongs to its two songs, wherever they meet, and is kept in a file of
     * its own under the app's files (TransitionStore in :mix), not in the database.
     *
     * Not in any release. With this off, playlists, the queue and the player are what they were,
     * and nothing reads or writes those files. It plays only with AUTOMIX on. To ship: set this to
     * true, or delete it with the checks that read it.
     *
     * Debug builds only, as AutoMix is: kept out of the previews that testers get.
     */
    val AUTOMIX_EDITOR = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Crossfade, under Player and audio beside Fade between tracks and AutoMix: a song that ends by
     * itself fades out while the next one fades in, an equal-power blend of the length chosen (2 to
     * 12 s) that ends where the outgoing song's music does (Planner.crossfade). Asked for on 5 Nov
     * 2026: "make a plain crossfade and name it crossfade".
     *
     * It plays on AutoMix's stage, under the same guards (never for a song chosen by hand, nor
     * between two songs of one album), and side by side with it: with both on, Auto plans first and
     * a change it would leave gapless is crossfaded. A queue that plays as a mix gets no crossfade
     * at all: one from a playlist whose Mix switch is on, one where two songs side by side have a
     * change saved for them, and one where Auto has already mixed two songs (Crossfade.whyOff).
     * While it is on, Fade between tracks is not used.
     *
     * Not heard on a phone yet. Its texts are held from translators, their French beside them. It
     * plays only with AUTOMIX on, whose stage it uses, so it ships with AUTOMIX or after it. With it
     * off the setting is never read, and playback is what it was. To ship: set this to true, or
     * delete it with the checks that read it, in MusicService, PlayerSettings, PlayerFrag and
     * SettingsIndex, and make its texts translatable.
     *
     * Debug builds only, as AutoMix is, whose stage it plays on (his word of 5 Nov 2026: into 0.13
     * behind its debug switch).
     */
    val CROSSFADE = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Casting to a Chromecast opens InterTune's own receiver first (Chromecast.INTERTUNE_RECEIVER:
     * our screen on the TV, and Google Home's buttons passed back to the phone), and Google's
     * Default Media Receiver when the device refuses it or leaves it unopened. Ours is unpublished
     * while it is tried, so only the devices registered in the Cast console can open it, and a
     * release that asked every device first would wait for a refusal at each cast. App ID
     * 0EF3B3F0 since 3 Nov 2026, the day it first played on a Chromecast Ultra (with Google
     * Home's Next passed on to the phone). To ship: publish the receiver in the Cast console,
     * with its page on intertune.app, then set this to true.
     */
    val OWN_CAST_RECEIVER = BuildConfig.PREVIEW_FEATURES

    /**
     * Casting to AirPlay speakers the classic way (AirPlay 1, RAOP), his ask of 5 Nov 2026 after a
     * Zeppelin Wireless refused every DLNA form: the picker lists what answers `_raop._tcp` on the
     * Wi-Fi (AirPlayDevices), and AirPlayLink plays there. Unlike DLNA and Chromecast, AirPlay is
     * pushed: the phone decodes each song (the cast server's raw audio, so it needs [CAST_PCM]) and
     * sends it in real time over RTP, two seconds ahead of the speaker, as uncompressed Apple
     * Lossless or L16. Unencrypted only, the way most AirPlay 2 speakers still take it, with the
     * auth-setup step for those that ask it; speakers that need a password or a pairing code are
     * refused with the picker's words for a receiver it cannot cast to.
     *
     * Without it nothing looks for AirPlay speakers, and nothing else changes. No new texts. When
     * it is agreed: set this to true and add its name to ReleasedFlagsTest.
     */
    val CAST_AIRPLAY = true

    /**
     * InterTune Recap, the year told as a story (recap/Recaps.kt, ui/screens/recap): worked out on
     * the phone from the listen log, which is not uploaded. From the reveal day (RecapCalendar) it opens
     * once by itself, full screen and easy to close, and after that a banner at the top of Settings
     * opens it whenever wanted. Its first opening each year is counted as a banner's is, only with
     * Count this install on (PollChecker.recapOpened). The builds that have it (the debug app, the Preview,
     * the Tester app) have two rows in the developer options, one that opens it at once and one that
     * makes today the reveal day; the debug app alone has a made-up year to write from adb
     * (RecapSample).
     *
     * For the December release: the numbers, the slides, the share cards and the way in, and the
     * sound under the slides (RecapSound): each slide's song from its Most replayed peak, the
     * listener's music paused while it plays, the last song slid into their queue at the end. Its
     * texts are held back from translators for now. When it ships: set this to true and add its
     * name to ReleasedFlagsTest, or delete it with the checks that read it, in RecapEntry (twice),
     * SettingsScreen, SettingsTwoPane, DeveloperFrag and RecapSample.
     *
     * On for everyone from 0.13 (his "Show it" of 27 Nov 2026: the Recap leads 0.13's cover and
     * notes); RecapCalendar keeps it shut until 2 December.
     */
    val RECAP = true

    /**
     * Four more of the Recap's slides, each from the phone's own play history (his "Yeah can we do all
     * the recap things", 24 Nov 2026; recap/RecapMoments.kt, ui/screens/recap/RecapMomentSlides.kt):
     * your seasons, a song each, after the minutes; your 2 AM songs and the morning's, after the hour;
     * the week you couldn't stop, after the streak; the one you came back to, just before the countdown.
     * Each is left out where the year has too little for it. Without it the story is the one it was. Its
     * texts are held from translators with the Recap's. Seen on the emulator only, with the made-up year
     * (RecapSample). His yes of 24 Nov 2026 for 0.13, for everyone: on wherever the Recap is (RECAP), and
     * turned on for the release together with it.
     */
    val RECAP_MOMENTS = true

    /**
     * Songs put in with Play next stay next when a song is picked out of a list: they play right
     * after the picked song, in the order they stood, then the list (PlayNextWaiting), as Spotify's
     * "Next in queue" does. Asked for in issue #42 (23 Oct 2026). Without it a pick leaves them in
     * the queue it replaces, or wipes them with it when the list is that queue's own.
     *
     * Only a pick takes them, not a list's Play or Shuffle button, nor a radio. Kept in memory, so
     * a restart forgets which songs they were (they stay in the saved queue). Seen on the emulator
     * only. To drop it: this flag, PlayNextWaiting, its two reads in MusicService (enqueueNext and
     * the queue start's Target) and QueueBoard.putInAfterStart and takeOut.
     *
     * On in every build from 0.12.5, picked on 26 Oct 2026.
     */
    val PLAY_NEXT_STAYS = true

    /**
     * A search field at the top of Settings (SettingsSearch.kt): what is typed finds settings on
     * every screen by their names, the lines under them and a few other words, in the app's
     * language, and a result opens the screen it is on, scrolled to its row and lit for a moment.
     * Asked for in issue #36. What it searches is SETTINGS_INDEX, which SettingsIndexTest holds
     * to the screens.
     *
     * A first cut, seen on an emulator only. Its texts (search_settings*, search_words_*) are
     * held from translators, their French already beside them in values-fr. Without it Settings
     * is the list it was. When it is agreed: set this to true, or delete it with the checks that
     * read it, in SettingsScreen and SettingsTwoPane, and make its texts translatable.
     *
     * On in every build from 0.12.5, picked on 26 Oct 2026.
     */
    val SETTINGS_SEARCH = true

    /**
     * Battery use (BatteryUse), one row under Audio quality with three choices: Full, Balanced and
     * Saver. Asked for on 23 Oct 2026 ("Different battery usage preferences"), his answers on 24
     * Oct: Balanced is everyone's default, Saver turns the sound effects off and streams at Low
     * quality on mobile data. Balanced syncs the library every two hours instead of every half
     * hour, reads the radios' taste every half hour instead of every five minutes and calms the
     * playing bars; Saver goes further and plays through the phone's low-power audio path.
     *
     * Without it the row is not there and every build runs as Full, the app as it was. Its texts
     * (battery_use*, battery_saver_*) are held from translators, their French beside them in
     * values-fr. When it is agreed: set this to true, make its texts translatable, and give it a
     * card among the new things of the release it ships in.
     *
     * On in every build from 0.12.5, picked on 26 Oct 2026.
     */
    val BATTERY_MODES = true

    /**
     * A small dialog, twice at most, when the phone's battery saver puts the app on Saver: what
     * pauses and the way to Battery use (SaverNote). His ask of 18 Nov 2026, on for everyone in 0.13
     * (his yes the same evening, after 9 of 9 on the emulator).
     */
    val SAVER_NOTE = true

    /**
     * Saved twice (issue #47, for 0.13): a round button with a count beside Play and Shuffle in
     * Liked songs, in the library's songs list and in a playlist the app lets you change, shown
     * only when a song is in there more than once; it opens a screen that lists each song's copies
     * with one picked to keep, and takes the others out the way the heart, Remove from library and
     * Remove from playlist do, with Undo after (SavedTwice, SavedTwiceShelf, SavedTwiceScreen).
     * The look is the mockup he approved on 29 Oct 2026.
     *
     * Without it there is no button and nothing is counted. Its texts (saved_twice*) are held from
     * translators, their French beside them in values-fr. When it is agreed: set this to true and
     * make its texts translatable.
     */
    val SAVED_TWICE = true

    /**
     * An album carries on after its last song when Auto load more songs is on, as YouTube Music
     * does: five songs from the end the radio of the last song that has a YouTube id is asked for
     * and joins the queue (EndlessQueue, MusicService.onMediaItemTransition). The queue is a radio
     * from then on, so the radio's own top-up keeps it going, and the album's songs stay as they
     * were chosen. Until now only a radio or a mix went on, and an album stopped at its end. A
     * listener asked on 2 Nov 2026 how to turn that on.
     *
     * Albums and radios only, by his word of 2 Nov 2026: a playlist, the liked songs, a search, the
     * history, files on the phone and a queue made by hand end where they end. Not with repeat on,
     * offline, or for an album of files on the phone, which have no radio. Without it an album
     * stops at its end, as before. When it is agreed: set this to true, or delete it with the one
     * check that reads it, in MusicService.onMediaItemTransition.
     */
    val ENDLESS_QUEUE = true

    /**
     * Report a problem and the crash page say more (ReportSettings, ReportTrail, ReportExtras): the settings
     * that bear on what went wrong, mostly those changed from their default, and a short trail of what was
     * done in the last few minutes (screens opened, settings changed, songs started, skipped or sought,
     * playback errors, the network lost and back, the app sent to the background). His idea of 2 Nov 2026,
     * "to make logs better, shouldn't it show the concerned settings active, as well as the actions leading
     * up to it?", with his guards: only the settings of the problem's area; no song title or id, search words,
     * account name or email in the trail; and everything shown before it is sent.
     *
     * Without it the report is as it was, nothing is kept in memory, and the crash file is the same. Its text
     * (the line under the report's first paragraph) is held from translators, its French beside it in
     * values-fr. When it is agreed: set this to true, add its name to ReleasedFlagsTest, and make its text
     * translatable.
     */
    val REPORT_PLUS = true

    /**
     * Send to InterTune in Report a problem (his idea, mock and plan of 27 Oct 2026,
     * experiments/features/report-relay/PLAN.md): the report goes to intertune.app, which files it
     * as an issue on InterTune's GitHub and gives back its link, so nobody needs an account. A way to
     * reach the sender is optional and stays on the site. Only InterTune's own builds send (ReportRelay).
     *
     * Without it Report a problem is as it was: Open the form, Copy and Close. Its texts
     * (problem_report_send and the rest) are held from translators, their French beside them in
     * values-fr. When it is agreed and the site files for real: set this to true and make its texts
     * translatable.
     */
    // On in every build from 0.12.8, picked on 4 Nov 2026.
    val REPORT_RELAY = true

    /**
     * What's playing with no connection (issue #48, planned for 0.13 on 26 Oct 2026): a listen
     * whose request finds no connection keeps the fingerprint the phone made of it, never the
     * sound, and the song is named once the phone is back online (RecogniseLater,
     * RecogniseLaterWorker), into What you have heard at the time it was heard, with one quiet
     * notification. Listen once stops there and says so; Keep listening keeps one about every two
     * minutes and goes on. What waits shows in What you have heard.
     *
     * A first cut, debug and preview builds only. Its texts (recognise_later_*) are held from
     * translators until their words are agreed, the French beside them in values-fr. Without it a
     * listen with no connection fails as before. To ship: set this to true, or delete it with the
     * checks that read it, in RecognitionEngine.keepForLater, RecogniseLaterWorker and
     * RecognitionHistoryScreen.
     */
    val RECOGNISE_OFFLINE = true

    /**
     * Liked songs kept in sync with their downloads (issue #64, on the 0.13 roadmap): under "Liked
     * songs can download themselves", a switch that makes taking back a like remove the download the
     * setting made for that song, and never one downloaded by hand (LikedDownloads). Its words are held
     * from translators until he says.
     */
    val LIKED_SYNC = true

    /**
     * Change a playlist's cover (PlaylistCovers, PlaylistCoverSheet), asked for in #general on 31 Oct
     * 2026: a playlist of one's own wears its first song's picture, often a frame from a music video,
     * and now the listener picks it. Edit playlist shows the cover with "Change cover" under it, a
     * tap on the cover in the playlist's header opens the same sheet, and the sheet offers Automatic
     * (the first song's cover, as it was), a photo from the phone (Android's photo picker, which asks
     * for no permission) or the cover of one of the playlist's songs. A pick applies at once.
     *
     * The choice is kept in the playlist's own picture field, so it shows wherever a playlist is
     * drawn, and a photo is copied into the app's own storage at 1024 px at most, so it stays when
     * the photo is deleted from the phone. Local playlists only: a playlist from YouTube keeps
     * YouTube's picture, which its sync writes into the same field.
     *
     * Its texts (playlist_cover_*) are held from translators, their French beside them in
     * values-fr. Seen on an emulator only. Without it Edit playlist keeps its pencil and the
     * header's cover is a picture and nothing more. When it is agreed: set this to true, make its
     * texts translatable.
     */
    val PLAYLIST_COVER = true

    /**
     * Block artist (ArtistBlock), asked for by Dennis on Discord on 1 Nov 2026: an artist blocked
     * is gone from InterTune, from what YouTube offers (Home, search, artist pages, radios) and
     * from what the listener has (the library, playlists, downloads, local files), and a song of
     * theirs that still comes up is skipped. "Block artist" is the last item of the song menus,
     * an artist's page has it at the start of the pill of its heart and share, and Settings >
     * Library and content > Blocked artists lists them, with Unblock and a field to add one by
     * name. A search for a blocked artist's name shows one quiet line and Unblock. "Never this
     * artist" stays as it was, for the recommendation rows only.
     *
     * Its song half, Don't play this song (DontPlay, #78), stands beside Block artist in the song
     * menus and after the player menu's items that are always there: radios and autoplay never
     * bring the song nor another upload of it, the player passes over it where it comes to it by
     * itself (DontPlaySkip), and it still plays when the listener picks it. Kept as a row of
     * Exclusions of its own reason, where Lift takes it back, as does the same menu item; "Not this
     * song" stays as it was, for the recommendation rows only.
     *
     * Kept in one setting (BlockedArtistsKey), read only with this on, so a release that restores
     * a backup from a debug build hides nothing. Its texts, Don't play this song's with them, are
     * open to translators, their French beside them in values-fr. Seen on an emulator only.
     * Without it no menu or page has any of it.
     *
     * On in every build from 0.13, Don't play this song with it, picked on 8 Nov 2026.
     */
    val ARTIST_BLOCK = true

    /**
     * The Animations switch in Look and feel (Animations, ThemeFrag): off, screens and controls
     * change at once and Living blur and the glass stand still, as with Android's own Remove
     * animations. A tester's wish in the 0.13 poll, for older and smaller phones; his yes of 4 Nov
     * 2026. Without it there is no row and the switch counts as on, so only Android's setting
     * decides, as before. Its texts (animations_*, living_blur_still_switch) are held from
     * translators, their French beside them in values-fr. When it is agreed: set this to true and
     * make its texts translatable.
     */
    val ANIMATIONS_SWITCH = true

    /**
     * Share as a file under a report's text, in Report a problem and the crash page (ReportFile,
     * ShareReportFile): the report as InterTune-report-<day>-<time>.txt to any app. Discord takes a
     * file from anyone, where a message past 2,000 characters wants Nitro and a log pasted in pieces
     * came out garbled; his yes of 2 Nov 2026, with the day and time in the name.
     *
     * Without it the report has Copy and its way to send, as before. Its text is held from
     * translators, its French beside it in values-fr. When it is agreed: set this to true, add its
     * name to ReleasedFlagsTest, and make its text translatable.
     */
    // On in every build from 0.12.8, picked on 4 Nov 2026.
    val REPORT_FILE = true

    /**
     * A song YouTube itself refuses says why in the player, with its way out and no Report button: his decision
     * of 7 Dec 2026 for 0.14, the first part of the smarter reporter built
     * (experiments/features/smarter-reporter/DESIGN.md). The refusals are the ones the app tells apart already
     * (YouTubeRefusal): a sign-in wanted and the age gate, in their words of today; a connection turned away,
     * in its toast's words with the proxy setting; and a song every client called gone, as YouTube said it:
     * not in this country, with the proxy setting, taken off YouTube, for paying members, with Log in when
     * signed out, or no more than gone. A failure on our side (a decoder, a refused stream, a server that does
     * not answer, a parse error) keeps Report exactly as it is: such reports found #332/#347, #353, #381 and
     * #392 in one week. So does a song private to an account, which InterTune can't play yet (#400). Its three
     * new texts are held from translators until the next push of texts, their French beside them (his yes, 21 Dec).
     */
    // On in every build from 0.14: his pick of 21 Dec 2026, after an age-restricted song seen on a screen (#500).
    val REFUSALS_SAY_WHY = true

    /**
     * Update first, the smarter reporter's part (a) (experiments/night-1212/DESIGN.md), for 0.14: with a newer version
     * out, Report a problem and the crash page put a card on top, "0.14 is out and may fix this", with Update and,
     * one tap away under it, Send anyway, which marks the report as not updated. Report a problem asks intertune.app
     * for the newest version as it opens, from that page only. F-Droid's copy opens its F-Droid page and may send at
     * once, marked so. On Update the report is kept on the phone (WaitingReports), and the first open after the update
     * asks on Home whether it still happens: Yes files it with the old one under it, No deletes it. Mel's answers of
     * 11 Dec 2026 (UpdateFirst).
     *
     * Debug builds only, until Mel has seen it on a screen. Without the flag the pages are what they were.
     */
    val UPDATE_FIRST = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Native crashes reportable (his pick of 20 Dec 2026, his idea of 14 Dec: "the sign-in crash was there since 0.11 and
     * nobody could report it"): a crash in native code ends the app before CrashLog can keep anything, so at the next start
     * Android's own record of how the last runs ended is read (ApplicationExitInfo, Android 11 and up), and a native crash
     * is offered on the crash page as a Java crash is: once, by its time, its tombstone trimmed to the signal, the abort
     * message and the crashing thread's frames (NativeCrash, Tombstone; experiments/features/native-crash/DESIGN.md).
     * Nothing leaves the phone without a tap, and Android 10 and earlier have nothing new.
     *
     * The debug app and his Preview (his yes of 20 Dec 2026, after the pictures: so that his S25U's native crashes come up
     * too), testers later. Its one text (native_crash_text, his OK of 20 Dec in both languages) waits for the next push of
     * texts to translators. Without the flag nothing is read or set, and the crash page is what it was.
     */
    val NATIVE_CRASHES = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * Downloads other apps can use (third in the 0.13 poll, the loudest topic on Discord): a song
     * downloaded into a folder set under Storage and downloads is saved as a file every player and
     * car opens, "Artist - Title.opus" for YouTube's Opus and "Artist - Title.m4a" for its AAC, the
     * same audio rewrapped and never encoded again (SongFiles, OggOpusWriter, M4aWriter), with the
     * title, artists, album, year, track number when known and the cover inside (SongTags). The
     * song's link is in the file's comment, which is how the app knows the file again (SongFileIds),
     * along with the path the database keeps. A stream that cannot be rewrapped is saved as before.
     * Seen on an emulator only: Opus and AAC from YouTube, packet for packet the cached stream.
     *
     * Without it a download is saved as the raw stream, "Title [id].mka", as before. In every build,
     * so files saved with it on keep working after an update without it: a song file is known by
     * its path in the database, and played past the song cache (downloadedKey). Reading a file's
     * tags to know it is with this on only. Old .mka downloads stay as they are and still play. Its
     * text (dl_song_files_note, under the folder's warning) is held from translators, its French
     * beside it in values-fr. When it is agreed: set this to true, add its name to
     * ReleasedFlagsTest, make its texts translatable.
     */
    val DOWNLOAD_FILES = true

    /**
     * Settings > Widgets, under Look and feel (WidgetsSettings), his ask of 3 Nov 2026 for "a easy
     * settings menu for widgets", built as the mockup he approved
     * (experiments/features/widget-settings-mock): a card for each widget on the home screen with
     * its live preview, its style, the two choices most changed and All options, which opens that
     * widget's own setup sheet; and at the foot the two widgets, each with Add, which asks the
     * launcher for its own box. A change on a card is the sheet's own write
     * (WidgetStore.saveSettings) and redraws that widget at once.
     *
     * Without it Settings has no such row, and a widget is set up from the home screen only, as
     * before. Its texts (widgets_*) are held from translators, their French beside them in
     * values-fr. When it is agreed: set this to true, add its name to ReleasedFlagsTest, make its
     * texts translatable.
     */
    val WIDGETS_PAGE = true

    /**
     * Follow-up questions in polls (PollFollowUps, PollDialog), his ask of 4 Nov 2026: an option of a
     * poll may carry "then", a question of its own that comes right after the first one in the same
     * card, for whoever picked that option ("Keep it, but polish the details", then "Which details?").
     * Its picks go in the same single answer as "<optionId>/<followUpOptionId>" (docs/announcements.md).
     *
     * Without it the app ignores "then", as every older build does, and sends the first answer alone,
     * so one poll works for every version. No new texts: Next and Back are the app's own. When it is
     * agreed: set this to true and add its name to ReleasedFlagsTest.
     */
    val POLL_FOLLOW_UPS = true

    /**
     * Casting to a DLNA speaker that takes only raw audio (Geogos's Zeppelin Wireless, 4 Nov 2026:
     * "does not play audio/webm (it lists audio/l16, audio/l8)"): when the speaker takes neither
     * the song as it is nor AAC, the phone decodes the song itself (MediaCodecPcmDecoder) and the
     * cast server sends it as audio/L16, big-endian 16-bit at a rate the speaker lists, or as WAV
     * to one that lists WAV and not L16 (CastFormats.choose, PcmFormats, PcmCastSong). Never L8.
     * About 1.5 Mbit/s on the Wi-Fi, no loss beyond the decode the phone does anyway, and a
     * windowed-sinc resampler only when the speaker lists no rate the song decodes at. His "we do
     * that" of 4 Nov 2026, for 0.13.
     *
     * Without it such a speaker is refused every song with the message naming what it lists, as
     * before. No new texts. When it is agreed: set this to true and add its name to
     * ReleasedFlagsTest.
     */
    val CAST_PCM = true

    /**
     * A radio YouTube Music refuses still plays (his word of 4 Nov 2026, after Val's radio of one
     * song and his own try through Orbot: "we need to find a good method to let the users be able to
     * listen to music"). When YouTube Music's own answer is refused or holds nothing but the song,
     * the radio asks again as a visitor with a visitorData issued now, then for YouTube's own mix of
     * the song through its web client and its VR client (RadioLadder, RadioAnswers); and when none
     * of them gives anything, it is made from what the phone knows: Last.fm's and YouTube's lists
     * of similar songs, the listener's own history and the song's artists (LocalRadio), with a line
     * in the queue that says so. For a radio's start, its top-ups and the adaptive queue's pages.
     *
     * Without it a refused radio is the song alone, as before. Its texts (radio_from_intertune_*)
     * are held from translators, their French beside them in values-fr. When it is agreed: set this
     * to true, add its name to ReleasedFlagsTest, make its texts translatable.
     */
    val RADIO_FALLBACK = true

    /**
     * Lyrics videos lit word by word (his idea, 4 Nov 2026), as the lyrics view lights them, where
     * the lyrics have word times and word by word is on in the lyrics settings: the line being sung
     * at LyricsVideoPlan.UNSUNG, and each word lit across as it is sung. Without it, or without word
     * times, a video lights whole lines as before. No new texts. When it is agreed: set this to true
     * and add its name to ReleasedFlagsTest.
     */
    val LYRICS_VIDEO_WORDS = true

    /**
     * The AI filter (AiFilter, TODO section 17, upstream #1173): a row under Settings > Library and
     * content with three states, Off, Hide from recommendations and Block everywhere, going by a
     * hand-made list of AI artists bundled as assets/ai_artists.txt (tools/ai-filter/build_list.py:
     * CevvalKoala's blocklist and a few known AI acts). Mark as AI and Not AI in an artist's
     * long-press menu, and a line over search results saying how many were hidden, with a tap to
     * show them.
     *
     * A first cut, seen on an emulator only, its texts held from translators (ai_filter_*), their
     * French beside them. Without the flag the setting reads as Off whatever is stored (a restored
     * backup can bring it), the menus have no row, and the list is never read. Built for 0.12.5 if
     * it is solid in time (his word, 25 Oct 2026), Off by default: every path is a release's, with
     * the bundled list and no fetch, so shipping it is this flag set to true and its name added to
     * ReleasedFlagsTest. AiFilterFlagTest holds its reads: App, AiFilter.modeOf, LibrarySettings,
     * SettingsIndex, AiArtistMark (the artist menus' row), OnlineSearchResult and MusicService (the
     * queue's skip). To drop it instead: this flag and those reads, then AiFilter and its calls.
     */
    val AI_FILTER = BuildConfig.PREVIEW_FEATURES

    /**
     * Choosing the YouTube channel (Brand Account) the app uses: a row in Account settings and a question at sign-in, for
     * an account with several channels (18 Dec 2026, a user's mail: three channels, and the app took the empty first).
     * In debug and tester builds until someone with several channels has seen it work: YouTube's accounts_list answer
     * was modelled, not captured. Off, nothing is asked of YouTube and nothing shows.
     */
    val CHANNEL_SWITCHER = BuildConfig.PREVIEW_FEATURES

    /**
     * Playlists in an order of your own (a listener's ask, relayed 8 Nov 2026: to reorganise the
     * playlists in the library exactly like songs in a playlist). Custom order in Library >
     * Playlists' sort, then each playlist is dragged by its handle as a playlist's songs are, with
     * the same lock. The order is one preference of ids (PlaylistOrder); playlists made or saved
     * since come first, newest first. Add to playlist lists them in the same order. Its words are
     * the playlist's own, already translated. Without the flag Custom order is not offered and a
     * stored one reads as Date added. To ship: set this to true and add it to ReleasedFlagsTest.
     */
    val PLAYLIST_ORDER = true

    /**
     * Downloads in their own quality (third in the 0.13 poll, "Downloads in their own quality"):
     * Download quality under Settings > Storage and downloads, with Same as playback, Highest, High
     * and Low (DownloadQuality). A download is fetched at the choice, or at Audio quality for Same as
     * playback, which is what every download was fetched at before. Auto is not among the choices:
     * it follows the connection, and a download may run on Wi-Fi hours after it was asked for.
     *
     * The download resolver (DownloadUtil, qualityForDownload) reads it once for each song and judges
     * the song cache's copy by it, picks the stream by it and records the copy at it: a copy fetched
     * below it is fetched again, one above it is taken as it is, since fetching to make a download
     * worse would spend data and lose quality. Songs already downloaded are never fetched again.
     *
     * Without the flag the setting reads as Same as playback whatever is stored (a restored backup
     * can bring it), and the row has no place in Settings or its search. Its three texts
     * (download_quality*) are held from translators, their French beside them in values-fr. When it is
     * agreed: set this to true, add its name to ReleasedFlagsTest, make its texts translatable, give
     * Download quality a place in ReportSettings' downloads and an entry among what is new.
     */
    val DOWNLOAD_QUALITY = true

    /**
     * Downloads in the file format of your choice, and Export to folder (9 Nov 2026, the MP3 that
     * DOWNLOAD_FILES left out): File format under the download folder in Settings > Storage
     * and downloads, with Original (the Opus or M4A YouTube sent, rewrapped and never encoded again, as
     * DOWNLOAD_FILES makes them), MP3, M4A (AAC), FLAC and WAV (DownloadFormat), and, for MP3 and M4A
     * only, a Bitrate row of Auto, 128, 192, 256 and 320 kbps (DownloadBitrate). Auto follows the
     * stream the song was downloaded as (AudioBitrate.auto), since a file cannot be better than what
     * YouTube sent, and a fixed rate above it is honoured with a plain note that it only makes the
     * file bigger.
     *
     * The phone converts after the bytes have landed, in the download's own work (SongConverter, from
     * DownloadUtil.saveSongFile): it decodes with MediaExtractor and MediaCodec (MediaCodecPcmDecoder,
     * the cast server's decoder) and encodes with LAME's Java port jump3r (MP3), MediaCodec's AAC
     * encoder (M4A), and writers of its own (FLAC, WAV). A song YouTube sent as AAC is never encoded to
     * AAC again: its .m4a is Original's. The title, artists, album, year, track, cover and the song's
     * link are written by the writers themselves, as DOWNLOAD_FILES does (ID3v2.3 in an MP3 and in a
     * WAV, Vorbis comments and a picture block in a FLAC, iTunes atoms in an M4A), and read back from
     * the file's first bytes (SongFileIds). Everything is written to a temporary file in the app's
     * own work folder (files/convert, not the cache, which Android empties when storage runs low)
     * first and put in the folder only when whole; a conversion that fails or is cancelled leaves
     * nothing in the folder and the song is saved as Original instead, with the reason in the log.
     * It builds on DOWNLOAD_FILES: nothing is converted without it.
     *
     * Export to folder, in the songs' selection menu and a song's own menu, converts songs that are
     * downloaded or cached whole to a format and a folder picked in a sheet, and says how many were
     * exported and why some were not; songs not on the phone are named, never fetched.
     *
     * Without the flag the setting reads as Original whatever is stored (a restored backup can bring
     * it), the rows and the menu entry are not there, and the files are made as they were. Its texts
     * (download_format*, download_bitrate*, export_*) are held from translators, their French beside
     * them in values-fr. When it is agreed: set this to true, add its name to ReleasedFlagsTest, make
     * its texts translatable.
     */
    val DOWNLOAD_FORMATS = true

    /**
     * The extra copies of downloads a bug left in the download folder, found and removed on the
     * person's tap (DownloadCopies, DownloadCopiesCleanup, DownloadCopiesNote). 0.12.11 wrote
     * "<title> [<id>].mka (1)" beside a song's file whenever its scan had lost track of it, and a phone
     * whose folder lists as empty got one more copy of every liked song at each liked catch up (dvd,
     * 23 Nov 2026: five of each of his 397 songs). A card at the top of Library > Downloaded songs says
     * how many there are and the room they take, with Remove and Not now; nothing is deleted before
     * Remove, and each song keeps one file. Without the flag nothing is looked for and the card never
     * shows. It was to be on for everyone in 0.13 (his word of 27 Nov 2026: "only if it works well and is
     * robust enough"). It isn't: on 30 Nov 2026 a tester's Remove kept a copy cut short, which the scan had
     * recorded as the song's file, and deleted the two whole ones. The largest isn't always the whole one
     * either (a copy from Wi-Fi is about twice a whole download from mobile data, cut or not), so it needs
     * to know which files are whole before it removes one. Debug builds only until then, so not for
     * testers; its texts stay open to translators.
     */
    val DOWNLOAD_COPIES_CLEANUP = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * The adaptive queue reads a skip by what the skipped song is like (an idea of 9 Nov 2026). A song
     * skipped early and not gone back to has its related list asked for when the phone has none (one radio
     * page of it, online only, never while YouTube refuses us, once a song in a run and one every
     * SKIP_PAGE_EVERY_MS at most), and the songs ahead that stand closer to it than to any song kept or
     * liked in the run make way (SkipSimilar), where before every song on a stored list did and a song with
     * no stored list changed nothing. A song like two of the run's skipped songs goes wherever it is in the
     * tail. Without the flag the pass reads the stored list of the song just skipped, as before. To ship:
     * set this to true and add it to ReleasedFlagsTest.
     */
    val ADAPTIVE_SIMILAR = BuildConfig.PREVIEW_FEATURES

    /**
     * Choose what's in the three-dot menus (0.13 roadmap): hold any entry of a menu and the menu is
     * edited the way Android's Quick Settings are, a minus on each entry, the hidden ones under Hidden
     * with a plus, Done. Kept per kind of menu (MenuKind: a song's menus share one, the player's is
     * its own) in MenuHiddenEntriesKey, by each entry's text resource name, so a version or a language
     * changes nothing. A trimmed menu says under it how many it hides, with Edit. Its texts are held
     * from translators (menu_hidden, menu_hidden_hint, menu_hidden_count, menu_edit_*), French beside
     * them. Without the flag GridMenu draws every entry whatever is stored, and holding does nothing.
     * To ship: set this to true and add it to ReleasedFlagsTest.
     */
    val MENU_CHOICES = true

    /**
     * Progressive blur on the lyrics (his wish of 11 Nov 2026, seen in another player, as Apple
     * Music has it): the line being sung is sharp and each line further from it is a little more
     * out of focus, dimmed as before; scrolled by hand every line is sharp, and the blur comes back
     * when the view follows the song again (LyricsBlur). Never for lyrics with no times, nor with
     * "Follow the song" off.
     *
     * A trial to look at, in pictures first: off until it is turned on in the developer options
     * ("DEBUG: Lyrics blur", which starts on Medium, the strength he chose from the first pictures;
     * Soft and Strong are in the row under it), and it has no text of its own. Without the flag the choice
     * is never read and the lines are drawn as they were.
     *
     * Debug builds only, kept out of the previews that testers get.
     */
    val LYRICS_BLUR = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Downloading songs, simpler (12 Nov 2026, his words after 360 downloads never reached the
     * folder he chose: "make the songs downloading more accessible and simple"). Three ways the
     * Downloaded songs card of Settings > Storage and the Download action could be were drawn
     * beside today's (experiments/features/downloads-simple/), and he chose C the same evening:
     * one row says where downloads go and how many, choosing is two plain choices with the
     * phone's folder picker at once and the move asked right after, and Download says where the
     * songs went (DownloadsSimpleLook.C). Its texts (dl_simple_*) are held from translators,
     * French beside them. With this off the page and the action are what they were. Still to do:
     * take out A and B with what only they draw.
     *
     * Held back as the line's held features are: the debug app, the Preview and the Tester app
     * have it; a release only on his word.
     */
    val DOWNLOADS_SIMPLE = true

    /**
     * Import from Metrolist, under Restore in Backup and restore (migration/MetrolistImport): a Metrolist backup,
     * from its Android app or its new one, brings its songs, likes, library, playlists, plays and lyrics in, merged
     * into ours, nothing replaced. His word of 14 Nov 2026: "in 0.13, and also support KMP?". Seen bringing a real
     * Metrolist 14.0 backup over on the emulator (15 Nov 2026), so on for everyone in 0.13 (his yes of 14 Nov 2026).
     */
    val METROLIST_IMPORT = true

    /**
     * Better word by word lyrics (his line on the Roadmap for 0.13; #94, #145), as looks of the
     * line being sung to choose from (LyricsWordsLook): A lights each word where it stands, with a
     * soft edge; B lifts each word as it is sung and lets a held one swell and glow; C carries the
     * lines along one after the other, the sung one at full size, each word nodding by as much as
     * the music is strong. Only with word by word on in the lyrics settings, and only for lyrics
     * that have word times.
     *
     * Looks to judge on a screen, none of them chosen: the app's own way stays until one is picked
     * in the developer options ("DEBUG: Word by word look"), and they have no text of their own.
     * Without the flag the choice is never read and the line is lit the app's own way: each word
     * where it stands, with a hard edge (#165). To be removed, with the looks not kept, once he has
     * chosen.
     *
     * Debug builds only, kept out of the previews that testers get.
     */
    val LYRICS_WORDS_LOOKS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * "No lyrics, this one's instrumental" in the lyrics view, where "Lyrics not found" is, for a
     * song a source says has no words: LRCLIB's entry for it marked instrumental, or KuGou's note
     * 纯音乐，请欣赏 (LyricsLookup.Instrumental). Of the 200 songs of the 23 Nov 2026 measurement, 26
     * that found nothing are (Strobe, Cornfield Chase, Gymnopédie No. 1...), and words from any
     * source still win. The song is kept as LyricsEntity.LYRICS_INSTRUMENTAL, which Refetch writes
     * only where nothing or "not found" is kept. Its text (lyrics_instrumental) is held from
     * translators, French beside it. Without the flag such a song is kept and shown as "Lyrics not
     * found", as before; KuGou's note is no longer taken for lyrics either way.
     *
     * Debug builds only, kept out of the previews that testers get.
     */
    val INSTRUMENTAL_LINE = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Unison among the lyrics sources (UnisonLyricsProvider; Ti-Die's #145, his yes of 23 Nov 2026): lyrics people
     * sync by hand for Better Lyrics, often word by word, asked by the song's YouTube id first, then by title, artist
     * and length, and taken only when the app's own title, artist and length checks agree. Asked right after Better
     * Lyrics (LyricsSources.DEFAULT), with its own tick under Lyrics sources. Its licence wants a credit wherever its
     * lyrics show: one quiet line under their last line, "Lyrics from Unison · submitted by" its submitter, both linked
     * (UnisonCredit, LyricsCreditLine). Its texts are held from translators, French beside them.
     *
     * Without the flag Unison is in no order and never asked, and a saved order naming it drops it. Lyrics kept from
     * it before (a backup from a debug build) still show their credit, which the licence asks for in every build.
     *
     * Testers first (his yes of 11 Dec 2026, with LYRICS_NETEASE: see there).
     */
    val LYRICS_UNISON = BuildConfig.PREVIEW_FEATURES

    /**
     * Lyrics translated by an AI with the listener's own key (Ti-Die's #177, his yes of 14 Nov 2026; Zahir's request of
     * 7 Dec 2026 on Discord). Translate lyrics in Settings > Lyrics, off by default, takes an OpenAI-compatible provider
     * (a preset or an address), a key and a model, and a language, the app's by default (LyricsTranslateRows). The
     * lyrics' three-dot menu then has Translate button, off by default, over the same Translate to and AI provider
     * rows (his ask of 17 Dec 2026). Switched on there, a Translate button left of the lyrics' close and menu buttons
     * shows each line's translation under it, asked once per lyrics and language and kept on the phone
     * (lyrics/translate, LyricsTranslateView). The key is sealed by the phone's keystore in a file of its own, out of
     * the settings, backups and transfers, never logged or shown. Nothing is sent without the switch, the Translate
     * button lit, a key, a connection and the lyrics on screen for a moment, one request at a time (TranslateAsking);
     * a failure is said over the lyrics with Retry.
     *
     * Without the flag: no row, no button, no menu entry, no request, no file. To drop it: delete lyrics/translate,
     * LyricsTranslateRows.kt and LyricsTranslateView.kt, its lines in Lyrics.kt, LyricsMenu.kt (Translate again, and
     * the rows under the entries), LyricFrag.kt (the rows, and Show in Latin letters' icon) and SettingsIndex.kt, its
     * keys in PreferenceKeys.kt, its texts and this flag.
     *
     * Debug builds only, kept out of the previews that testers get.
     */
    val LYRICS_TRANSLATE = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Show in Latin letters writes Japanese and Korean closer to how they are sung (Zahir's request of 7 Dec 2026 on
     * Discord; built with LYRICS_TRANSLATE and held apart from it on 7 Dec 2026, so it can go out first, on his yes):
     * づ and ぢ as zu and ji, the long vowel mark as a doubled vowel (koohii), ジャ as ja, and 밟 as bap (LyricsLatin,
     * HangulLatin: asSaid). Kanji are still left as they are.
     *
     * Without the flag, Latin letters as before. To drop it: its asSaid in Lyrics.kt, and this flag.
     *
     * Debug builds only, kept out of the previews that testers get.
     */
    val LYRICS_LATIN_AS_SAID = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * A swipe on a picked song in the queue takes every picked song out of it (#141, Ti-Die's extra of 11 Nov 2026:
     * "allow swiping away an entire selection, the same way you'd do with one song"). The picked rows on screen move
     * under the finger as one, each with the bin behind it, and go only when the finger lets go past the line, as one
     * song does; the bar after it offers Undo for all of them, as the selection menu's Remove from queue does. While
     * songs are picked, a row not picked does not swipe. Without the flag no row swipes while songs are picked, as
     * before. Held back as the line's held features are; to ship: set this to true and add it to ReleasedFlagsTest.
     */
    val QUEUE_SWIPE_PICKED = BuildConfig.PREVIEW_FEATURES

    /**
     * More haptics (Ti-Die's #176; his pick of 14 Nov 2026: "buttons and a light seek bar rumble, not the
     * snapping queue"). A tap's tick where the player had none (MoreHaptics.tapTick): the song's title and its
     * artists, the buttons beside the title and in the row under it, the lyrics' buttons (and the bar that
     * shares picked lines), every entry of a three-dot menu and the buttons in them (the heart in a menu's
     * header, the Advanced dialog's tempo and pitch steps, the lyrics search's expand). And a faint rumble on
     * the seek bar while it is dragged, one light tick each fortieth of the bar the finger travels (SeekRumble),
     * the way the Pixel's own volume slider ticks. And the volume bar in the player's menu rests on the line where
     * boost begins when a drag comes within 3% of the bar above it, with one tick as it lands, and follows the
     * finger below it (VolumeSnap; asked in #general, 18 Nov 2026, coming back down from boost). The player
     * sheet's drag and the snapping queue are not part of it. Android's Touch feedback setting turns the ticks
     * off, as it does for every app. It has no text.
     *
     * On for everyone in 0.13, his pick of 19 Nov 2026, after its walk on the emulator that day. Without it the app gives the haptics it always gave,
     * the queue's button its own, and the volume bar goes where the finger puts it.
     */
    val HAPTICS_MORE = true

    /**
     * Dislike (#171, the half #78 left; his pick of 14 Nov 2026: "Dislike in the menu blocks here and tells
     * YouTube, then a notification button"). In a song's menus, a song from YouTube Music has Dislike where Don't
     * play this song was, the same entry for the menu's choices: it keeps the song from playing as Don't play
     * this song does, and, signed in with sync on read and write, gives it YouTube Music's own thumbs down,
     * which takes the place of a like there as the button does; a like here goes once YouTube Music has taken
     * it (signed out at once, never with sync on read only, whose next sync would bring it back), and the toast
     * says whether YouTube Music got it. Remove dislike lifts both, and never takes away a like YouTube Music
     * holds for a song still liked here. A local file keeps Don't play this song, which YouTube cannot hear.
     * The phone's media controls can have Dislike as one of their two buttons (MediaControlButton.DISLIKE),
     * doing the same to the song playing, which is then passed over (DislikePlan, toggleDontPlay).
     *
     * Held back as the line's held features are: the debug app, the Preview and the Tester app have it; a
     * release only on his word. Its texts are held from translators, French beside them. Without it the menus
     * have Don't play this song as before, and the media controls never offer Dislike, a saved choice of it
     * read as a gap and filled from the default.
     */
    val DISLIKE = BuildConfig.PREVIEW_FEATURES

    /**
     * Varispeed (#225, asked on Discord as Metrolist has it): the pitch follows the speed, as on a record player.
     * Named and placed as Metrolist does it, the app the ask copies: a switch in the player's settings (here in
     * Settings > Player and audio, beside Skip silence), and with it on, Tempo and Pitch shows the speed alone
     * and every speed it sets carries the same pitch (playback/Varispeed). Turned on, the song playing is linked
     * at once; turned off, a pitch that followed the speed goes back to the song's own key, as a DJ app's key lock
     * does. Its texts (varispeed, varispeed_description, search_words_varispeed) are held from translators, French
     * beside them. Without the flag the switch is not drawn, nothing reads it, and the dialog is as it was.
     *
     * On for everyone in 0.13, his pick of 19 Nov 2026, after its walk on the emulator that day.
     */
    val VARISPEED = true

    /**
     * Remove a file of the phone's from the library, or a whole folder (his pick of 15 Nov 2026 for 0.13,
     * experiments/mocks-1115/1-local-songs, A): Remove from library in a local song's menu, where a YouTube song has
     * it and with its words, and Exclude folder last in the menu of a folder's row on the Folders tab. Both put the
     * path on Excluded scan paths, so no scan brings it back, and take the songs out of the library at once; the
     * files stay. A snackbar says so, with Undo. One comes back by taking its line off that list, under Settings >
     * Local media > Configure scan locations, and scanning (LocalRemoval).
     *
     * Its three texts (local_exclude_folder, local_removed, local_folder_excluded) are held from translators, French
     * beside them. Without the flag the menus are as they were. On for everyone in 0.13, his pick of 19 Nov 2026, after its walk on the emulator that day.
     */
    val LOCAL_REMOVE = true

    /**
     * A playlist's search looks on YouTube Music too (his pick of 15 Nov 2026 for 0.13,
     * experiments/mocks-1115/2-playlist-search, A: "same as the library search, you can toggle between the playlist
     * search and ytm search"): a switch at the end of the search pill, the playlist's own icon or YouTube Music's
     * globe, as the library search has it, and remembered as it is (PlaylistSearchSourceKey). On YouTube Music each
     * song found has the add button the search of an empty playlist has, a tick once the song is in the playlist,
     * beside its three dots (PlaylistYouTubeSearch). Only on a playlist that can be changed, never while it is the
     * search of an empty playlist, which looks on YouTube Music already.
     *
     * No new texts: the pill says "Search YouTube Music…" there, as the library search does. Without the flag the
     * search is the playlist's alone, as it was. On for everyone in 0.13, his pick of 19 Nov 2026, after its walk on the emulator that day.
     */
    val PLAYLIST_YT_SEARCH = true

    /**
     * The repeat button's look of his pick 3B, 15 Nov 2026 (#182: the grey of off read as a button that does not
     * work): off is the plain repeat icon at full strength, all is that icon on a lit box in the play button's
     * colours, one is the repeat-one icon on the same box, in the player in every mode and in the queue's own
     * buttons (RepeatButton). Same place and size as before. With this off, off is the greyed icon of 5 Nov.
     *
     * On for everyone in 0.13, his pick of 19 Nov 2026, after its walk on the emulator that day.
     */
    val REPEAT_LIT_BOX = true

    /**
     * Where the player says it plays, his pick of 15 Nov 2026 ("C with B's badges", "yes thats it"): the cast
     * button at the player's top right and nothing under the controls; the pill that names where music plays
     * (this phone, the headphones, a TV) a switch in Look and feel, off by default ("the pill should be
     * toggleable", OutputPillKey); and elsewhere in the app a small badge on the mini player's cover while a room
     * or a cast is on (MiniPlayerBadge). With this off the player is as it was: the pill under the controls, or in
     * a corner on its side, and no badge.
     *
     * On for everyone in 0.13, his pick of 19 Nov 2026, after its walk on the emulator that day. Its two texts (output_pill, output_pill_description) stay held from
     * translators until 0.13's texts go to them, French beside them.
     */
    val CAST_AT_TOP = true

    /**
     * In a listening room, the room's button at the free end of the player's row, so that starting or leaving a
     * room moves no other button (his rule of 15 Nov 2026): first in Classic's circles, on top of a side column
     * beside a small player's cover, and first in a small player's Connected row. With this off the room's button is
     * where next-013 has it: right before the menu (his places of 17 Oct 2026), the row centred with it in. Connected's
     * normal player has it by the title in every build since 19 Nov 2026 (his pick: the row under the controls never
     * takes it), so its row no longer hangs it off centre, the look he turned down for the queue button on 11 Nov.
     *
     * On for everyone in 0.13, his pick of 20 Nov 2026 (the calls page: "the Preview's way for everyone in 0.13").
     */
    val ROOM_AT_FREE_END = true

    /**
     * A host can leave its listening room without closing it (his find of 23 Nov 2026, hosting three testers: "there's
     * no way to leave the room without closing it"): its Leave offers handing the room on, to whoever is in control or
     * else whoever has been there longest, who hosts it from then on, or closing it for everyone as before
     * (RoomLeaveDialog, together/RoomHandOn). This switch is the offer: the host's button and the walk's line on it.
     * Every build understands a room handed to it and says so, so that a phone on any build can be handed one. Its
     * texts go to translators with 0.13's, French beside them. Without the flag the host's button closes the room,
     * asked first, as it did.
     *
     * On for everyone in 0.13, his word of 23 Nov 2026 ("0.13"), after the emulator walk of 24 Nov; before that debug
     * builds only.
     */
    val ROOM_HAND_ON = true

    /**
     * Locked rooms (his ask of 22 Nov 2026, after the tester build's rooms: "locked down too so no one can join even if
     * they have the code"). The host locks the room under way from its Room settings, the last switch there, and unlocks
     * it there or from the row that takes the code's place. The people in it stay, moved to a new code that each is told
     * alone, and nobody's sheet shows a code. Someone new, with an invite from before or the code from someone in the room,
     * is told plainly that the room is locked, and the host is told who tried. Unlocked, the code is shown again and the
     * old invites lead in. How it holds, and what it cannot stop: together/RoomLock.kt.
     *
     * For 0.14. Debug builds only, kept out of the previews that testers get. Its texts are held from translators, French
     * beside them. Without the flag there is no switch and no row, the room's words and moves are as they were, and a word
     * of the lock from another phone changes nothing.
     */
    val ROOM_LOCK = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Emojis in a listening room (Ti-Die's idea in #testers, 22 Nov 2026; his "Yes, for 0.14", dvd against, so: light, easy
     * to ignore, never in the way). Anyone in a room with others taps them, as fast as they like, on the room's sheet under its
     * song, and they fly up the sheet of everyone who has it open (his word of 14 Dec 2026, RisingReactions): the six everyone
     * has, and one's own, added from the phone's keyboard (RoomEmojis). On the player's cover a small button opens them too, and
     * whoever taps has a small pill there for a moment; nothing of the player moves or changes size. The taps go out one word a
     * second at most, and no phone can flood another's screen (RoomReactions). The word is new (TogetherMessage.React): a build
     * before it drops it unread, as a word it does not know, so nothing changes for anyone on an older build.
     *
     * Debug builds only, kept out of the previews that testers get. Its texts are held from translators, French beside
     * them. Without the flag nothing is sent or shown, and what another phone sends is dropped. To ship: set this to true, or
     * delete it with the checks that read it, in TogetherSession, TogetherDialog, RoomReactionRow, RisingReactions and
     * RoomReactionsOnCover, and make its texts translatable.
     */
    val ROOM_REACTIONS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * A room profile of one's own (his word of 18 Dec 2026, "a rooms specific account thing"; his pick of 20 Dec, option C in
     * two steps, "but sanitise the pictures sent and received to prevent any possible security risks"): the name the others
     * see, one of eight colours for one's circle and the pill under one's emojis (RoomColours), and a photo one chose
     * (RoomPhoto). Set in one box, "Your room profile": at the first room, from one's own circle in a room, and in Settings >
     * Listen together. The colour and the photo's mark go in the Here, the photo in a word of its own, once as one joins and
     * once for each newcomer: a build before profiles ignores the one and drops the other unread, and the others see a colour
     * from its name. How the photos are checked both ways: together/RoomPhoto.kt.
     *
     * Debug builds only, kept out of the previews that testers get, until he has seen it. Its texts are held from translators,
     * French beside them. Without the flag the box is the name alone, as before, nothing more is said or sent, and what another
     * phone says of its colour or photo is not read. Names are cleaned both ways with or without it (RoomName).
     */
    val ROOM_PROFILE = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * ListenBrainz scrobbling (#159), in place of Last.fm, whose API wants a paid plan from 1 Dec
     * 2026 (his decision of 18 Nov 2026: no Pro, ListenBrainz). A card under Last.fm's in Account
     * and sync takes the user token pasted from listenbrainz.org/settings (ListenBrainzFrag); the
     * songs that count for Last.fm count here too (ListenRules), each kept in an outbox before it
     * is sent (ListenOutbox), what could not go sent later in batches (ListenBrainzWorker); playing
     * now goes at a song's first sound. The plan: experiments/features/listenbrainz/PLAN.md. Its
     * texts are held from translators, French beside them. Without the flag nothing is sent and
     * nothing is kept. To ship: set this to true and add it to ReleasedFlagsTest, after a run on
     * a phone with a real token.
     */
    // On for everyone in 0.13, his yes of 20 Nov 2026: Last.fm stops scrobbling on 1 December.
    val LISTENBRAINZ = true

    /**
     * ListenBrainz's similar songs in the place Last.fm's had (his question of 23 Nov 2026: barely a week left to
     * test them before Last.fm's key stops on 1 December). Where the app asked Last.fm for a played song's similar
     * songs it asks ListenBrainz's open labs API (ListenBrainzSimilar, through ListenBrainzLabs): the song named by
     * its title and artist, then the recordings people play near it, matched to songs on the phone (SimilarMatch)
     * and kept as a source of their own (RelatedSongMap.SOURCE_LISTENBRAINZ). A song it has nothing for keeps
     * YouTube's list, as a song Last.fm did not know did. No account, no token. The same choice as Last.fm's
     * (Similar songs from, the setup question, the card), its words saying ListenBrainz; those texts are held from
     * translators, French beside them. Measured on 18 Nov 2026 (experiments/recs-trial-1118/REPORT.md): far ahead
     * of YouTube's list where it answers, which is about a third of today's songs. Without the flag everything is
     * as before: Last.fm in that place until 1 December, YouTube alone after. To ship: set this to true and add it
     * to ReleasedFlagsTest.
     */
    val LB_SIMILAR = BuildConfig.PREVIEW_FEATURES

    /**
     * ListenBrainz's own picks for someone who connected ListenBrainz (his ask of 23 Nov 2026: "Can we get started on
     * the listenbrainz recommendations"), for 0.14. Two things, both read from the connected account's public pages on
     * ListenBrainz with its name alone, no token (ListenBrainzRecommendations), and kept on the phone
     * (ListenBrainzRecs): the playlists it makes for them (Daily Jams, Weekly Exploration, Weekly Jams, the newest
     * year's Top Missed Recordings and Top Discoveries) as a shelf on Home, From ListenBrainz, each playable, its songs
     * found on YouTube Music the import's way (ImportMatcher: a confident match only), the others left out and counted
     * on the card; and the recordings its recommender picked that they never listened to, as a few cards at the end of
     * Discover something new, after the engine's own (LbRecs.intoDiscover), with "Picked for you by ListenBrainz" as
     * their caption. Without an account nothing is asked and nothing is kept; disconnecting forgets it all. Its texts
     * are held from translators, French beside them. Without the flag nothing is asked, kept or drawn.
     *
     * Debug builds only, until he has seen it on a phone with a real account.
     */
    val LB_RECS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Vibration, one row under Look and feel > Behavior (his ask of 20 Nov 2026, the more haptics of 0.13 played on his
     * S25U: "the haptics aren't really noticeable... how custom can we make them?"): Off, Light or Strong, with one buzz
     * of the pick as it is made. Light is today's haptics, exactly: the view's own feedback, which Android's Touch
     * feedback setting turns off. Strong is the app's own, played through the vibrator as touch feedback, so the phone's
     * vibration switches and its touch strength still apply: a firm click for play and pause, two clicks for a like, a
     * tick for skip and every tap, low ticks along the seek bar, a click as the volume lands on 100% (Vibration.kt,
     * Haptics). Each with the best the phone's vibrator has: its primitives, else its own effects, else plain pulses;
     * below Android 11 Light's way. Off is none at all. Strong by default for the trial. The shape is Essentials', his
     * design reference: one setting, and Compose's own haptics through it (FeltHaptics, the main window's).
     *
     * Held back as the line's held features are, for him to feel on his Preview and pick. Its texts are held from
     * translators, French beside them. It needs android.permission.VIBRATE, which the main manifest asks for and
     * src/release's takes out again while this is held back, so a release asks for nothing new. Without the flag there is
     * no row, the setting is never read, and every haptic is today's.
     */
    // On for everyone in 0.13, Strong by default: his pick of 20 Nov 2026 after feeling it ("vibration is fine").
    val HAPTICS_FEEL = true

    /**
     * The 0.14 engine, step 2 of his yes of 20 Nov 2026 ("it should be the key new feature for 0.14"; testers first,
     * everyone once it wins the three judges): Auto in Quick picks is the row designed on 21 Oct (engine/NewAuto),
     * Familiar first with the mix learned, and on Settings > Recommendations the slider counts its new songs while
     * Familiarity, which has nothing left to set under it, is not shown. A lean the listener picks, Discover and every
     * other row are as they were. Off, Auto is today's blend.
     *
     * Held back as the line's held features are: the debug app, the Preview and the Tester app have it; a release only
     * once it wins and on his word. To drop it: this flag, NewAuto and its two reads in HomeViewModel, the newAuto
     * branches of RecommendationsSettings and the two new_auto_new_songs texts.
     *
     * Its local part since 10 Dec 2026 (experiments/features/local-recs/DESIGN.md): Similar songs for your files, on
     * Settings > Recommendations while local media is on. Each file on the phone is looked up on YouTube Music once, as a
     * visitor and on Wi-Fi, by its title and artist (LocalMatcher, LocalMatchWork, the local_match table); a file played or
     * liked gets its match's similar songs as a streamed song does, written against the file's own id; and the engine's
     * lists name the listener's files in place of their YouTube songs (LocalTwins). Without the flag nothing is looked up
     * and the table stays empty.
     */
    val NEW_ENGINE = BuildConfig.PREVIEW_FEATURES

    /**
     * Album and playlist pages under a big cover, the way #289 asks (Ti-Die and Niko in #testers, 27 Nov 2026; his "yep",
     * for 0.14 or earlier, never 0.13). An album, from YouTube Music or from files: its cover big and centred, a little
     * smaller than the player's, the title, the artist, then one line with the year, the genre when the files say it, its
     * songs (with how many are downloaded) and its length, which breaks only between two of them, then Play and Shuffle as
     * before. Its songs without a cover each, one thin line a song with its length at the end, Apple Music's way, their
     * number kept: the place on the album for YouTube Music, the file's own track number for files, under "Disc 1",
     * "Disc 2" when its files say so (AlbumNumbers). The artist only when it is not the album's (a feat.), on a line of its
     * own, the length and the download mark kept. Beside the number one mark: the heart on a liked song, else the library
     * mark on a YouTube song in the library, else a dot on the album's two most played songs (one when the second has
     * under half the first's plays): YouTube Music's own counts on its album page, your own plays for files
     * (AlbumPopular). A heart on these pages has the colour of the icons beside it, not red. With Dynamic theme on the page
     * takes the cover's colours, remembered for the app's run so a page opened again has them at once, and with a player
     * background other than the theme's a soft gradient of them lies behind it, darker as it scrolls, faded in only when
     * its colours are read as the page opens; while one of its songs plays, the player's own background is there, at once
     * on a page opened then and faded in when one starts, so the player opens over the same picture (CoverPage).
     * Playlists match: yours and YouTube Music's under their cover; Liked songs, Downloaded and the favourite artists'
     * list under their own picture, drawn big; the same theme and background, their songs as they are. Everything else
     * the pages do stays: menus, selection, downloads, likes, Shuffle, Smart Shuffle, Start radio, local files.
     * His yes of 20 Dec 2026 to the pictures' picks (experiments/features/album-pages/NOTES.md): the dot, one line a song,
     * the soft wash, the heart, download and menu under the year.
     *
     * Debug builds only, kept out of the previews that testers get, to be judged from pictures first; its two texts are
     * held from translators, French beside them. Without the flag the pages are what they were. To drop it: this flag and
     * its reads in AlbumScreen, AlbumViewModel, LocalPlaylistScreen, OnlinePlaylistScreen, AutoPlaylistScreen and
     * PodcastScreen, then CoverPage.kt, AlbumPopular.kt, AlbumNumbers.kt, joinFacts in StringUtils.kt, LocalPlainHearts
     * in Items.kt, SongListItem's lengthAtEnd with ListItem's minHeight and ThinListItemHeight, AlbumPage's plays and
     * trackPlays in innertube, and the cover_page texts.
     */
    val COVER_PAGES = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * YouTube links play and download like songs (his word of 15 Nov 2026, from Ti-Die's idea: "keep it youtube only"; built
     * for 0.14 on his go of 7 Dec 2026). A link pasted in either search, offered as "Link you copied" at the top of an empty
     * search for 3 minutes after the copy (CopiedLink, Chrome's rule), or shared to the app opens as before, and a video
     * YouTube Music doesn't carry opens the song menu made from YouTube's player answer (LinkVideo): Play, Download and the
     * rest, no Start radio, Share sending the youtube.com link. A time in the link (t=, start=) puts "Play from 1:30" in
     * Play's place. A live, a video not started yet and a link that opens nothing each say so in one line, with Log in or
     * Retry where one gets past it. A room's invite pasted in the search, or copied, joins its room.
     *
     * Debug builds only, kept out of the previews that testers get. Its texts are held from translators, French beside them.
     * Without the flag links do what they did, the clipboard is never looked at and no request is added. To ship: set this to
     * true, or delete it with its checks in MainActivityUtils.youtubeNavigator and SearchScreen, and make its texts translatable.
     */
    val YOUTUBE_LINKS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * A song shared to InterTune from another music app, or its link pasted in the search (his idea of 13 Dec 2026, his yes
     * of 14 Dec: "Songs from any music app"): Spotify, Apple Music, Deezer, SoundCloud and Tidal, their short links too.
     * What the song is comes from that service's own public pages, and nowhere else (OtherLink); YouTube Music is searched
     * for it as the library import does, and the song's menu opens: Play, Share with its intertune.app link, the rest.
     * Unsure which recording, the nearest three to pick from. Nothing plays by itself (openOtherSong).
     *
     * Debug builds only, as YOUTUBE_LINKS is, whose share target and pasted links it goes through. Its four texts are held
     * from translators, French beside them. Without the flag such a link is searched as words, as before.
     */
    val SHARE_ANY_LINK = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Smart Shuffle (#379, Nitmareas): a third step of the shuffle button while a playlist or an album plays, which mixes
     * songs that fit into the queue, one after every three of the listener's, each marked in the queue with a plus to keep
     * it in the playlist and a minus for Not this one (playback/SmartShuffle.kt). Turned down on 5 Dec 2026 ("a playlist
     * is supposed to be exactly what you added"), reopened on 6 Dec 2026 ("ughhh okay fine i'll do it") for 0.14:
     * optional, in the queue only, a playlist written only by a tap on the plus. Shuffle turned off takes the added songs
     * out of the queue. Its switch, under Player and audio, starts off.
     *
     * Debug builds only, kept out of the previews that testers get, to be judged from pictures first. Without the flag no
     * queue is linked to its list, the switch is not shown, the button has its two steps, and nothing is read, asked for
     * or kept. To ship: set this to true. To drop it: delete it with SmartShuffle.kt, SmartShuffleMarks.kt and the checks
     * that read it (SmartShuffleRulesTest names them); its settings keys can stay unread.
     */
    val SMART_SHUFFLE = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Quick picks shown at once from the row it showed last (viewmodels/KeptQuickPicks.kt), his word of 4 Dec 2026:
     * "the quick picks loading is painfully slow and just shows the shadow layout". On YouTube's source the row waited
     * for YouTube's home feed and its continuations, the shelf being in the second answer, and every start showed the
     * skeleton meanwhile, the feed living only in memory (experiments/features/speed-1203/LOADING.md). The row on screen
     * is kept in a small file, under its source and its account; the next start shows it at once, the same cards in the
     * same order, while the new one is built underneath as before, and takes its place only if its cards differ, with
     * no finger on Home and nothing scrolling. The skeleton is left for a phone that has never shown a row.
     *
     * A kept row is recorded as shown like any other, except the engine's and Try both's, whose cards' lanes and scores
     * are their build's. Held back for him to see; without the flag nothing is kept or read and the row is today's.
     */
    val KEPT_QUICK_PICKS = BuildConfig.PREVIEW_FEATURES

    /**
     * Home kept built while another tab shows (ui/navigation/KeptHome.kt), his priority of 2 Dec 2026, a faster app.
     * Going back to Home from another tab built Home again from nothing: traced on the Pixel 5 on 4 Dec 2026, one frame
     * of 119 to 162 ms as installed and 42 to 51 compiled, nearly all of it Compose composing and measuring Home's
     * visible rows again (experiments/features/speed-1203/BASELINE.md, "Back to Home, traced 4 Dec"). Kept, Home only
     * shows again, as it does when the player closes over it. Only while Home is the tab the app opens on.
     *
     * Out of sight, Home is neither measured, placed, drawn nor read by TalkBack; its Backs, what it records as seen
     * and what it collects, its own rows and its cards' (collectWhileShown), wait for it to show again; the playing
     * bars hold still. The tabs' rules, Back and the back stack are the nav host's, untouched. With the flag the
     * screens' collectors also wait while the app is in the background, and a screen tapped again scrolls itself by
     * its own entry (ScrollToTopManager). Held back for him to see; without it Home is built in the nav host as ever.
     */
    val HOME_KEPT = BuildConfig.PREVIEW_FEATURES

    /**
     * A pull to refresh shows its new Quick picks from the feed, without waiting for the songs related to the shelf
     * (HomeViewModel.fetchRelatedToShelf), which are asked for once the row is on screen and join the pool the next pull
     * draws from. Measured 4 Dec 2026 (experiments/features/speed-1203/LOADING.md): a pull's row came 5.0 s after the
     * pull, the feed in at 1.7 to 1.9 s and the other 2.5 to 4.4 s six related lookups one after another. The same
     * requests, none in front of the row. Held back for him to see.
     */
    val PULL_ROW_FIRST = BuildConfig.PREVIEW_FEATURES

    /**
     * An artist's page and a search, opened again while the app runs, show YouTube's last answer at once and are
     * brought up to date by the request that follows, as an album in the database already is (utils/PageMemory.kt).
     * Measured 4 Dec 2026: 0.9 to 1.1 s from the link to the content on every visit, nearly all of it YouTube's one
     * answer. In memory only, under the language, country and account asked in; a failed update leaves the kept answer
     * up. Held back for him to see.
     */
    val PAGES_KEPT = BuildConfig.PREVIEW_FEATURES

    /**
     * Home loaded in one run (home/HomeRunner.kt), the rewrite of Home's loading he asked for on 4 Dec 2026, when a pull
     * on his phone still took 5 s or more, for 0.14, its "fast" part. Home is a list of shelves: every shelf shows the
     * copy it showed last at once, every source is asked at once, each shelf takes its own answer when it comes, and
     * every way in (a start, a return to Home, a pull, a mood chip) runs the same, a pull being a start that asks again
     * (experiments/features/speed-1203/HOME-PATHS.md, "Proposal: one pipeline"; what is built so far: STEP1.md there).
     *
     * Step 1: the shelves' contract and the runner, with their tests. Step 2 (STEP2.md): every shelf on it
     * (home/HomeShelves.kt), every way into Home through it (HomeViewModel), and Quick picks drawn from its shelf
     * (HomeScreen); what each shelf shows, the tidy pass, the impressions, the widget's lists and the kept files are
     * today's. Without the flag Home loads through load() and refresh() as before. Debug builds only, kept out of the
     * previews testers get, until it is measured on the Pixel against today's numbers and on his kind of setup (signed in,
     * the engine's row, a large library).
     */
    val HOME_PIPELINE = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * The weekly settings count (his idea of 19 Nov 2026, talked through with Ti-Die; his poll of 21 Nov: yes 53%, "only
     * if I can see exactly what's sent" 34%, no 13%). Off until it is turned on: asked in setup right after "Count this
     * install?" (SetupQuestion.SETTINGS), and a switch under Settings > Privacy and history > Anonymous count, with See
     * what's sent beside it, the last report word for word or the next one before any has gone (WhatsSentScreen). A
     * report is the settings of a short list that are not at their default, and the app version (SettingsCount); no id
     * of any kind, at a random moment of the week and never near the daily count (SettingsCountTiming), to the counter's
     * own table (POST /api/settings), which adds the week and the country.
     *
     * On for everyone from 0.13.5 (his "good" on its texts, 5 Dec 2026), its texts open to translators, with a card on the
     * welcome back page that leads an update to the switch (Walkthrough.kt, "settings_count"). The counter's
     * side is deployed at the release's steps; until then a report is turned away (404) and the app tries again the next
     * week, nothing kept. Without the flag there is no question, no switch, no page, and no look is ever planned.
     */
    val SETTINGS_COUNT = true

    /**
     * Podcasts from YouTube Music, lean first (his "Sure" of 4 Dec 2026 on #354, Ti-Die's #177; after 0.14 on the
     * roadmap). Search gets Podcasts and Episodes chips; a podcast's page lists its episodes with how far you got; an
     * episode plays from where it stopped and counts as played with 30 s or less left (EpisodeProgress); Library gets a
     * Podcasts chip with the podcasts added on the phone. An episode writes no listen, event, play count or signal, is
     * sent to nobody (Last.fm, ListenBrainz, YouTube's history, the lyrics sites), looks up no related songs and can't be
     * liked, so Stats, History, the Recap and every recommendation never see one (PodcastsKeptOutTest). It can still be
     * downloaded and put in a playlist by hand, as today, and a like or a library place it had before can always be
     * taken back. No RSS, no auto-downloads. Its two tables (podcast, episode, schema 28) exist in every build and stay
     * empty without it.
     *
     * Debug builds only, to be judged from pictures first. Its texts are held from translators, French beside them.
     * Without the flag no chip, page, menu entry or row appears, an episode in All starts a radio as before, and the
     * service never asks whether a song is an episode. To drop it: this flag and its reads (PodcastsKeptOutTest lists the
     * files), the podcast screens and menu, the strings; the tables stay, since a schema step is never taken back.
     */
    val PODCASTS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Local files' artist and genre tags kept whole at "&" and "," (his plan of 14 Nov 2026, after PhatDawg's duplicates:
     * R&B was two genres, Simon & Garfunkel two artists). An artist tag is cut at ";" and feat. or ft. by default, at the
     * marks ticked under Settings > Local media > Split artists at, names under Never split kept whole; a genre at ";" only;
     * a file that lists its artists one by one is read as it is (TagNames, Navidrome's and Auxio's way). Saving either
     * owes a full rescan of the files (TagRescanOwedKey), which the Local media page runs at once, and the next visit or the
     * scan at launch when it is cut short; a rescan links a song to an artist or genre of the very same name only. Its
     * texts are held from translators, French beside them.
     *
     * Debug builds only, kept out of the previews that testers get. Without the flag the scanners cut as before
     * (ArtistCredit.fromTag), the two rows are not there, the three settings are never read and no rescan is owed. To drop
     * it: this flag, TagNames, TagNamesFrag, its reads in LocalMediaScanner, MainActivityUtils, LocalPlayerSettings and
     * SettingsIndex, LocalScannerFrag's rescanOwed, the three keys and the tag_names_ texts.
     */
    val TAGS_KEEP_AMPERSAND = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * Liquid glass's layout drawn without the glass, his ask of 21 Nov 2026 (README, After 0.13, his yes that evening). A
     * switch under Liquid glass in Look and feel, there while Liquid glass is on. On, every panel keeps the place and size
     * Liquid glass gives it (the floating dock and mini player, the player's bar of five buttons, the queue's bar with the
     * songs under it) and is drawn as a plain panel in the theme's colours, the song's in the player (plainPanel), the way
     * Android 11 and 12 draw the dock, on every Android; nothing is recorded for glass (GlassPlaces). Every other glass
     * piece takes its look with Liquid glass off. The colours behind the player stay, and the intensity still sets them.
     * Stored under his lane's key (glassLayoutSolid, GLASS_LAYOUT_SOLID of 23 Nov 2026), so his Preview keeps his choice.
     *
     * Debug builds only, to be seen and judged from pictures first. Without the flag the switch is never read and Liquid
     * glass is drawn as today. To drop it: this flag, the row in ThemeFrag and its SETTINGS_INDEX entry, GlassLayoutPlainKey,
     * LocalGlassPlain and its reads, GlassPlaces' plainSwitch, two strings. plainPanel stays: the plain dock draws with it.
     */
    val GLASS_LAYOUT_PLAIN = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"

    /**
     * A switch in Look and feel that hides Android's status bar (the clock, the battery) while the player is open
     * (dvd in #testers; his "Sure" of 10 Dec 2026, for 0.14, as a switch, in the full-screen player only). Off by
     * default; a swipe from the top brings the bar back for a moment. On its side the player already hides both bars.
     * To drop it: this flag, PlayerStatusBarFrag and its row in LookAndFeelSettings, its SETTINGS_INDEX entry and setting
     * link, PlayerHideStatusBarKey, the statusBarHidden lines in Player.kt, two strings.
     */
    val PLAYER_HIDE_STATUS_BAR = BuildConfig.PREVIEW_FEATURES

    /**
     * A link to each setting, his ask of 9 Dec 2026 ("so that setting can get opened just by clicking the link"): an
     * answer on Discord or GitHub carries intertune.app/s/settings/arrange-filters in place of "go to Settings > Look and
     * feel > Arrange filters", and a tap opens the app on that screen, the setting brought into view and lit as a search
     * result is (SettingLinks). Each setting has an id of its own that never changes with its words; an id this build
     * doesn't know opens Settings' top page. A long press on a setting copies its link. The plan, with the site's page
     * for a phone without the app, is experiments/features/setting-links/DESIGN.md.
     *
     * The debug app and his Preview only (his word, 10 Dec 2026: "Only on my preview. Never on any other public
     * builds."), never the Tester app or a release. The web links are taken by the debug app's manifest alone
     * (src/debug/AndroidManifest.xml), so the Preview copies a setting's link and leaves opening one to the browser. Without the flag no link is read, a long press does nothing, and
     * intertune://settings/ opens the app and nothing more, as any link of its own scheme it doesn't know. To ship: set
     * this to true and move the debug manifest's filter into the main one. To drop it: this flag, SettingLinks.kt, its
     * reads in MainActivity and SettingsIndex, the debug manifest's filter.
     */
    val SETTING_LINKS = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * Local files in the search, Chauuyyy's ask (his yes of 10 Dec 2026, for 0.14; experiments/features/local-search-1211).
     * The library's search gets On this phone at the end of its chips, lit beside the kind: only the music files on the
     * phone, and the albums, artists and playlists that hold one (LibrarySql's SEARCH_PHONE_ queries), offered once the
     * library has a file. And a search on YouTube Music that failed for want of a connection (no network, or no answer from
     * YouTube) offers Search library beside Retry: the bar turns to the library, kept so as its own switch keeps it, and
     * opens with the same words (FailedNote, SearchBarContainer).
     *
     * Testers first. Without the flag there is no chip and no button, the library's search asks what it always asked, and
     * nothing is looked up for the chip. To drop it: this flag and its reads (LocalFilesSearchTest names them), the
     * SEARCH_PHONE_ queries and their DAO calls, LocalFilesSearch, ChipsRow's trailing slot, the onSearchLibrary of
     * FailedNote, WhyStoppedNote and LoadFailed, OnlineSearchViewModel's libraryAsked, the on_this_phone text.
     */
    val LOCAL_FILES_SEARCH = BuildConfig.PREVIEW_FEATURES

    /**
     * Wake up to music (#435, khanasparuh's idea; his "Get started on #435" of 13 Dec 2026, for 0.14): a row in the sleep
     * timer's sheet with a time. The sleep timer stops the music, and at that time the queue starts again where it
     * stopped, fading in (playback/WakeUp, WakeUpAlarm, WakeFade, WakeUpNotice).
     *
     * The debug app and his Preview for now. A release says nothing of it: its manifest takes out the alarm permission and
     * the receiver (src/release/AndroidManifest.xml), which go back in when this is true. To drop it: this flag, those
     * four files, the three wakeUpToMusic keys, its lines in MusicService and the sheet, the wake_ texts, the manifests'.
     */
    val WAKE_UP = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * Discord Rich Presence. Under Account and sync, a Discord card: Show what I play on Discord, off until turned on. While
     * music plays the profile shows Listening to InterTune with the song, its artists, album, cover and time bar; it goes 5 s
     * after a pause and at once when the music stops, and never while Pause listen history is on (discord/PresencePlan).
     *
     * Two ways there, the person's choice (discord/DiscordWay), his words of 13 Dec 2026: "Discord way = official way", then
     * "ppl can do the way they want", then "Yes do both":
     * - With the Discord app, the one recommended and the one the switch turns on: the song is handed to InterTune for
     *   Discord, an add-on app of its own on GitHub alone, which gives it to the Discord app on the phone with Discord's
     *   closed library. No sign-in. InterTune sends it nothing before checking whose it is (discord/DiscordAddon).
     * - With your Discord account (his yes of 21 Nov 2026, README 407376473): signed in to Discord in the app, as Kizzy does,
     *   on Discord's own page in a web view (DiscordLoginScreen), beside one line on what that risks. The sign-in is sealed
     *   with a Keystore key, kept out of the settings, backups and logs, and goes to Discord alone; Sign out ends it at
     *   Discord and forgets it (discord/DiscordVault, DiscordAccount).
     *
     * The debug app and his Preview (from 14 Dec 2026, to try it on his phone), kept out of what testers get. Its texts are
     * held from translators, French beside them. Without the flag there is no card, no page, no search entry, and the service
     * never makes the presence: no connection, no Keystore, no web view, nothing bound. The manifest names the add-on's
     * package in every build (its queries), which asks for nothing and does nothing by itself. To ship: set this to true, or
     * delete it with the checks that read it, in AccountSyncSettings, AppNavGraph, SettingsIndex, MusicService and
     * DiscordPresence, make its texts translatable, and put the published add-on's certificate and address in
     * (DiscordAddon.CERTIFICATES, AddressBook.DISCORD_ADDON). To drop the feature: delete those checks with what they guard,
     * the discord folder, DiscordFrag, DiscordLoginScreen, the key, the texts and the manifest's query.
     */
    val DISCORD_PRESENCE = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * Asking to listen together (his idea of 13 Dec 2026, built on the 14th): Listen together on somebody's Discord profile
     * asks them, whether they host a room or not, and Let in opens one or brings the friend into theirs. Nobody joins from a
     * profile unasked: the room's own link, which lets in whoever has it, is only ever what its host shares (together/Door,
     * DoorPlan). The button needs DISCORD_PRESENCE; asking, by its link, needs this alone.
     *
     * The debug app and his Preview, as the presence is. Its texts are held from translators, French beside them. To ship:
     * set this to true, or delete it with the checks that read it, in MusicService, MainActivity, DiscordFrag, SettingsIndex
     * and TogetherDialog, make its texts translatable, and put its link's path in the main manifest (the debug app's and the
     * Preview's have it, so that a release leaves intertune.app/listen/ to the browser, which asks too). To drop it: delete
     * those checks with what they guard, Door, DoorLine, ListenRequests, RequestNotice, ui/dialog/ListenRequest, the keys
     * and the texts.
     */
    val LISTEN_REQUESTS = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * One UI's Scroll capture of a page where something moves by itself (his S25U, 16 Dec 2026: a playlist one of whose
     * songs played, Living blur behind it). Samsung joins its long screenshots from shots of the screen, and from a
     * screenshot of the app on a Samsung phone Living blur, the playing bars and the mini player's line now hold still,
     * for 30 s and while the screenshot's toolbar stays up (ui/utils/ScreenshotHold).
     *
     * The debug app and his Preview, to be tried on his S25U first: the app hears of a screenshot through Android 14's
     * screenshot callback alone, and whether One UI calls it is not known. A release does not ask for its permission
     * (DETECT_SCREEN_CAPTURE: src/release/AndroidManifest.xml takes it out). To ship: set this to true and take that line
     * out. To drop it: this flag, ScreenshotHold, its reads (ScreenshotHoldTest names them) and the manifests' lines.
     */
    val SCREENSHOT_HOLD = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * The player's background on one full-screen page, every style and its settings together (Ti-Die's idea, his pick of
     * 21 Nov 2026, for 0.14). The Player background style row in Look and feel opens it in place of its list of choices,
     * and the Living blur sample under the row goes: the page is the whole-screen tuner grown to every style, each style a
     * round picture of itself from the song playing, the chosen one drawn behind the whole page, its own settings right
     * above the styles (Living blur's three), the play row under them (BackgroundPage). The activity keeps it open
     * through a turn, as it kept the tuner (LivingTuneDoor). Settings' search and a setting's link open it at the setting,
     * by its route (Tour.ROUTE_BACKGROUND_PAGE), which no screen of the navigation has.
     *
     * The debug app and his Preview (his yes of 20 Dec 2026 to the pictures, experiments/features/bg-page/sheet-page.jpg;
     * Glass intensity stays in Look and feel, his pick), testers later. Its words are the app's own but one line,
     * living_blur_still_in_look_and_feel (his OK of 20 Dec), held from translators until the next push, French beside it.
     * Without the flag the row opens its list of choices, the sample and its Edit pencil open the Living blur
     * tuner, and the search and links know no page. To ship: set this to true, then drop LivingBlurTune and
     * LivingBlurSample with the checks that read it, in ThemeFrag, MainActivity, SettingsIndex and BackgroundPage.
     */
    val BACKGROUND_PAGE = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * Share a playlist (his idea of 16 Dec 2026, his pick of 20 Dec: option A of experiments/features/share-playlist/
     * NOTES.md). Share beside Search on a playlist's page and in its menu, for every playlist: the link carries the
     * name and each song's YouTube id after the #, a song from a file its name (SharedPlaylistLink), so it needs no
     * account and nothing is kept anywhere. Opened in the app, it is a page like someone else's playlist (Play,
     * Shuffle, the heart, the menu) and the heart keeps a copy as their own (SharedPlaylistScreen). Without the app,
     * the share page lists the songs (site/s/index.html). A playlist on YouTube Music still shares its own link when
     * "Links you share" says YouTube Music.
     *
     * The debug app and his Preview. Without the flag the menu shares what it always did, a playlist's page has no
     * Share and a shared playlist's link opens nothing, as before. To ship: set this to true and deploy the share page
     * with its playlist view. To drop it: this flag and its reads (SharedPlaylistTest names them), SharedPlaylistLink,
     * SharedPlaylistScreen and its view model, the route and the share_playlist texts.
     */
    val SHARE_PLAYLIST = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * The screen slows down while only Living blur or the playing bars move (his "yes do all 4" of 21 Dec 2026, for 0.14;
     * experiments/features/battery-draw). Both are drawn thirty times a second, and a 120 Hz screen went on at 120 under
     * them. From Android 15 each says, as it is drawn, that thirty is enough for it (ScreenRate.drawnSlowly), and only
     * while nothing else in the window waits for a frame (ScreenRate.look). It is never asked for the window: a touch, a
     * scroll or a sheet asks for the fastest there is by itself. The seek bar and the mini player's line, which tick twice
     * a second for as long as music plays, say the same (ScreenRate.ticksSlowly), and the seek bar ticks as a drawing: laid
     * out anew at each tick, its thumb asked for the fastest rate there is, over a still background too (SeekTicks). Android
     * 14 and older hear nothing of it, and Battery use's Saver has its own way (ScreenRate.apply).
     *
     * The debug app and his Preview, to be seen on his S25U first, with Android's "Show refresh rate" on: an emulator has
     * one rate, and only says what the window asked for. Without the flag nothing is asked and the thumb is laid out as
     * before. To ship: set this to true. To drop it: this flag, SeekTicks and the second half of ScreenRate with their
     * reads (SlowScreenTest names them).
     */
    val SLOW_SCREEN = BuildConfig.BUILD_TYPE == "debug" || BuildConfig.BUILD_TYPE == "preview"

    /**
     * Liquid glass over Living blur drawn anew less often than Living blur (his "yes do all 4" of 21 Dec 2026, for 0.14). Each
     * of its thirty redraws a second had every pane of the player blur and bend its picture of the background again, near a
     * third of what the open player gives the graphics chip to do. With this the glass has a Living blur of its own, drawn
     * fifteen times a second and on a beat at once (LivingGlass), and rests in between; whatever else is behind it, and a
     * sheet on its way, it sees on every frame as before.
     *
     * It may show, so it is his pick from a video (experiments/features/battery-draw), fifteen a second or ten, or not at all:
     * the debug app only, which can be started with another rate (`--es glassrate 10`). To ship: LivingGlass.A_SECOND as he
     * picked, set this to true and take the start extra out. To drop it: this flag, LivingGlass and its reads
     * (LivingGlassTest names them).
     */
    val GLASS_RESTS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == "debug"
}
