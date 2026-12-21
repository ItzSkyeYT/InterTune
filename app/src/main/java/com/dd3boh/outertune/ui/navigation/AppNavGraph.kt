/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 O​u​t​er​Tu​ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.navigation

import com.dd3boh.outertune.ui.screens.settings.BlockedArtistsSettings
import com.dd3boh.outertune.recognition.RecognitionShortcut
import android.provider.Settings
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.component.TopBarGlassDestination
import com.dd3boh.outertune.savedtwice.SavedTwicePlace
import com.dd3boh.outertune.ui.screens.AccountScreen
import com.dd3boh.outertune.ui.screens.SavedTwiceScreen
import com.dd3boh.outertune.ui.screens.AlbumScreen
import com.dd3boh.outertune.ui.screens.BrowseScreen
import com.dd3boh.outertune.ui.screens.DiscordLoginScreen
import com.dd3boh.outertune.ui.screens.HistoryScreen
import com.dd3boh.outertune.ui.screens.HomeScreen
import com.dd3boh.outertune.ui.screens.LastFmLoginScreen
import com.dd3boh.outertune.ui.screens.LoginScreen
import com.dd3boh.outertune.ui.screens.MoodAndGenresScreen
import com.dd3boh.outertune.ui.screens.RecognitionHistoryScreen
import com.dd3boh.outertune.ui.screens.RecognitionScreen
import com.dd3boh.outertune.ui.screens.Screens
import com.dd3boh.outertune.ui.screens.SetupWizard
import com.dd3boh.outertune.ui.screens.ShortSetup
import com.dd3boh.outertune.ui.utils.AskForMusicOnOpening
import com.dd3boh.outertune.ui.screens.StatsScreen
import com.dd3boh.outertune.ui.screens.YouTubeBrowseScreen
import com.dd3boh.outertune.ui.screens.artist.ARTIST_LINKS_ROUTE
import com.dd3boh.outertune.ui.screens.artist.ArtistAlbumsScreen
import com.dd3boh.outertune.ui.screens.artist.ArtistItemsScreen
import com.dd3boh.outertune.ui.screens.artist.ArtistLinksScreen
import com.dd3boh.outertune.ui.screens.artist.ArtistScreen
import com.dd3boh.outertune.ui.screens.podcast.PodcastScreen
import com.zionhuang.innertube.pages.PodcastPage
import com.dd3boh.outertune.ui.screens.artist.ArtistSongsScreen
import com.dd3boh.outertune.ui.screens.library.FolderScreen
import com.dd3boh.outertune.ui.screens.library.LibraryAlbumsScreen
import com.dd3boh.outertune.ui.screens.library.LibraryArtistsScreen
import com.dd3boh.outertune.ui.screens.library.LibraryFoldersScreen
import com.dd3boh.outertune.ui.screens.library.LibraryPlaylistsScreen
import com.dd3boh.outertune.ui.screens.library.LibraryScreen
import com.dd3boh.outertune.ui.screens.library.LibrarySongsScreen
import com.dd3boh.outertune.ui.screens.playlist.AutoPlaylistScreen
import com.dd3boh.outertune.ui.screens.playlist.LocalPlaylistScreen
import com.dd3boh.outertune.ui.screens.mix.MIX_EDITOR_ROUTE
import com.dd3boh.outertune.ui.screens.mix.MixEditorScreen
import com.dd3boh.outertune.ui.screens.playlist.OnlinePlaylistScreen
import com.dd3boh.outertune.ui.screens.playlist.SHARED_PLAYLIST_ROUTE
import com.dd3boh.outertune.ui.screens.playlist.SharedPlaylistScreen
import com.dd3boh.outertune.ui.screens.search.OnlineSearchResult
import com.dd3boh.outertune.ui.screens.search.SearchBarContainer
import com.dd3boh.outertune.ui.screens.search.SearchFilters
import com.dd3boh.outertune.ui.screens.settings.AboutScreen
import com.dd3boh.outertune.ui.screens.settings.AccountSyncSettings
import com.dd3boh.outertune.ui.screens.settings.AdvancedSettings
import com.dd3boh.outertune.ui.screens.settings.AttributionScreen
import com.dd3boh.outertune.ui.screens.settings.EngineDeveloperSettings
import com.dd3boh.outertune.ui.screens.settings.ExclusionsSettings
import com.dd3boh.outertune.ui.screens.settings.LibrariesScreen
import com.dd3boh.outertune.ui.screens.settings.LibraryImportScreen
import com.dd3boh.outertune.ui.screens.settings.LibrarySettings
import com.dd3boh.outertune.ui.screens.settings.LocalPlayerSettings
import com.dd3boh.outertune.ui.screens.settings.LookAndFeelSettings
import com.dd3boh.outertune.ui.screens.settings.LyricsSettings
import com.dd3boh.outertune.ui.screens.settings.EqualizerSettings
import com.dd3boh.outertune.ui.screens.settings.PlayerSettings
import com.dd3boh.outertune.ui.screens.settings.PrivacySettings
import com.dd3boh.outertune.ui.screens.settings.WHATS_SENT_ROUTE
import com.dd3boh.outertune.ui.screens.settings.WhatsSentScreen
import com.dd3boh.outertune.ui.screens.settings.ListenTogetherSettings
import com.dd3boh.outertune.ui.screens.settings.RecognitionSettings
import com.dd3boh.outertune.ui.screens.settings.RecommendationsDataSettings
import com.dd3boh.outertune.ui.screens.settings.RecommendationsDoingSettings
import com.dd3boh.outertune.ui.screens.settings.RecommendationsSettings
import com.dd3boh.outertune.ui.screens.settings.SettingsScreen
import com.dd3boh.outertune.ui.screens.settings.BackupSettings
import com.dd3boh.outertune.ui.screens.settings.BatterySettings
import com.dd3boh.outertune.ui.screens.settings.StorageSettings
import com.dd3boh.outertune.ui.screens.settings.UpdateSettings
import com.dd3boh.outertune.ui.screens.settings.WidgetsSettings
import com.dd3boh.outertune.ui.screens.walkthrough.SETTINGS_CLOSER_LOOK
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.TourState
import com.dd3boh.outertune.ui.screens.walkthrough.TourTargets
import com.dd3boh.outertune.ui.screens.mix.MixRoutes
import com.dd3boh.outertune.ui.screens.mix.MixingSettings
import com.dd3boh.outertune.ui.screens.walkthrough.WelcomeCard
import com.dd3boh.outertune.ui.screens.walkthrough.tourAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Every destination in the app's nav host. Moved out of MainActivity, which builds the NavHost
 * around it; [searchActive] is read through a function so the "search" destination sees the
 * current value rather than the one the graph was built with.
 */
@OptIn(ExperimentalMaterial3Api::class)
fun NavGraphBuilder.appDestinations(
    navController: NavHostController,
    scrollBehavior: TopAppBarScrollBehavior,
    searchActive: () -> Boolean,
    onSearchActiveChange: (Boolean) -> Unit,
    tourState: TourState,
    /**
     * The card at the top of Home for somebody back after an update, or null, and its two
     * buttons. Read through a function for the reason [searchActive] is.
     */
    welcomeCard: () -> WelcomeCard?,
    onWelcomeSee: () -> Unit,
    onWelcomeDismiss: () -> Unit,
    /** Whether Home shows the word about Auto Blocker (HomeScreen), and what its buttons do. */
    autoBlockerNote: () -> Boolean,
    onAutoBlockerNoteShown: () -> Unit,
    onAutoBlockerNoteOpen: () -> Unit,
    onAutoBlockerNoteDone: () -> Unit,
    /** Outlives every destination, for work a destination starts and then pops itself before. */
    appScope: CoroutineScope,
    /**
     * Home kept built beside the nav host (KeptHome, Unreleased.HOME_KEPT): the destination then shows Home's last
     * drawing, and has nothing floating of its own, Home's own glass being in the kept layer. Null: Home built here.
     */
    keptHome: KeptHome? = null,
) {
        screen(Screens.Home.route, floating = keptHome == null) {
            if (keptHome != null) {
                KeptHomeSlot(keptHome)
            } else {
                HomeScreen(
                    navController,
                    welcomeCard = welcomeCard(),
                    onWelcomeSee = onWelcomeSee,
                    onWelcomeDismiss = onWelcomeDismiss,
                    autoBlockerNote = autoBlockerNote(),
                    onAutoBlockerNoteShown = onAutoBlockerNoteShown,
                    onAutoBlockerNoteOpen = onAutoBlockerNoteOpen,
                    onAutoBlockerNoteDone = onAutoBlockerNoteDone,
                )
            }
        }
        screen(Screens.Songs.route, floating = false) {
            LibrarySongsScreen(navController)
        }
        screen(Screens.Folders.route, floating = false) {
            AskForMusicOnOpening(tourState.running) { LibraryFoldersScreen(navController, scrollBehavior) }
        }
        screen(
            route = "${Screens.Folders.route}/{path}",
            arguments = listOf(
                navArgument("path") {
                    type = NavType.StringType
                }
            )
        ) {
            FolderScreen(navController, scrollBehavior)
        }
        screen(Screens.Artists.route, floating = false) {
            LibraryArtistsScreen(navController)
        }
        screen(Screens.Albums.route, floating = false) {
            LibraryAlbumsScreen(navController)
        }
        screen(Screens.Playlists.route) {
            LibraryPlaylistsScreen(navController)
        }
        screen(Screens.Library.route) {
            LibraryScreen(navController, scrollBehavior)
        }
        screen("history") {
            HistoryScreen(navController)
        }
        screen("stats") {
            StatsScreen(navController)
        }
        screen("mood_and_genres") {
            MoodAndGenresScreen(navController, scrollBehavior)
        }
        screen("account") {
            AccountScreen(navController, scrollBehavior)
        }

        screen(
            route = "browse/{browseId}",
            arguments = listOf(
                navArgument("browseId") {
                    type = NavType.StringType
                }
            )
        ) {
            BrowseScreen(
                navController,
                scrollBehavior,
                it.arguments?.getString("browseId")
            )
        }
        screen(
            route = "search",
            floating = false,
        ) {
            SearchBarContainer(navController, scrollBehavior, searchActive()) { onSearchActiveChange(it) }
        }
        screen(
            // filter: the chip the page starts on, by name (SearchFilters), for a search edited on
            // a page of results; none for All.
            route = SearchFilters.ROUTE,
            floating = false,
            arguments = listOf(
                // nullable because androidx.navigation reserves the
                // literal string "null" as its null marker: StringType
                // parses the path segment "null" into an actual null,
                // and a non-nullable arg then fails verification and
                // throws. Searching the word "null" crashed the app,
                // upstream #1190. No amount of encoding avoids it, the
                // segment is decoded before parsing.
                navArgument("query") {
                    type = NavType.StringType
                    nullable = true
                },
                navArgument("filter") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            )
        ) {
            OnlineSearchResult(navController)
        }
        screen(
            // song: the one a link opened the album on, brought into view and lit (youtubeNavigator).
            route = "album/{albumId}?song={song}",
            arguments = listOf(
                navArgument("albumId") {
                    type = NavType.StringType
                },
                navArgument("song") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            )
        ) {
            AlbumScreen(navController, scrollBehavior)
        }
        screen(
            route = "artist/{artistId}",
            arguments = listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                }
            )
        ) { entry ->
            // An episode's show stands as its artist, under its page's id (MPSP...): every link to that artist, the
            // player's, the menus', a row's, opens the podcast's page (Unreleased.PODCASTS).
            if (Unreleased.PODCASTS && PodcastPage.isPodcastId(entry.arguments?.getString("artistId"))) PodcastScreen(navController, scrollBehavior)
            else ArtistScreen(navController, scrollBehavior)
        }
        if (Unreleased.PODCASTS) {
            screen(
                route = "podcast/{showId}",
                arguments = listOf(
                    navArgument("showId") {
                        type = NavType.StringType
                    }
                )
            ) {
                PodcastScreen(navController, scrollBehavior)
            }
        }
        screen(
            route = "artist/{artistId}/songs",
            arguments = listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                }
            )
        ) {
            ArtistSongsScreen(navController, scrollBehavior)
        }
        screen(
            route = "artist/{artistId}/albums",
            arguments = listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                }
            )
        ) {
            ArtistAlbumsScreen(navController, scrollBehavior)
        }
        screen(
            route = "artist/{artistId}/items?browseId={browseId}?params={params}",
            arguments = listOf(
                navArgument("artistId") {
                    type = NavType.StringType
                },
                navArgument("browseId") {
                    type = NavType.StringType
                    nullable = true
                },
                navArgument("params") {
                    type = NavType.StringType
                    nullable = true
                }
            )
        ) {
            ArtistItemsScreen(navController, scrollBehavior)
        }
        if (Unreleased.ARTIST_LINKS) {
            // name, picture: the artist's, as their page had them. channel: its Subscribe button's (ArtistChannels).
            screen(
                route = ARTIST_LINKS_ROUTE,
                arguments = listOf(
                    navArgument("artistId") {
                        type = NavType.StringType
                    },
                    navArgument("name") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("picture") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("channel") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                )
            ) {
                ArtistLinksScreen(navController)
            }
        }
        screen(
            route = "online_playlist/{playlistId}",
            arguments = listOf(
                navArgument("playlistId") {
                    type = NavType.StringType
                }
            )
        ) {
            OnlinePlaylistScreen(navController, scrollBehavior)
        }
        screen(
            route = "local_playlist/{playlistId}",
            arguments = listOf(
                navArgument("playlistId") {
                    type = NavType.StringType
                }
            )
        ) {
            LocalPlaylistScreen(navController, scrollBehavior)
        }
        if (Unreleased.SHARE_PLAYLIST) {
            // A playlist shared with its songs in the link (SharedPlaylistLink): its keys, written again from what was read.
            screen(
                route = SHARED_PLAYLIST_ROUTE,
                arguments = listOf(
                    navArgument("keys") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) {
                SharedPlaylistScreen(navController)
            }
        }
        screen(
            route = "auto_playlist/{playlistId}",
            arguments = listOf(
                navArgument("playlistId") {
                    type = NavType.StringType
                }
            )
        ) {
            AutoPlaylistScreen(navController, scrollBehavior)
        }
        if (Unreleased.SAVED_TWICE) {
            screen(
                route = "${SavedTwicePlace.ROUTE}/{place}?playlist={playlist}",
                arguments = listOf(
                    navArgument("place") {
                        type = NavType.StringType
                    },
                    navArgument("playlist") {
                        type = NavType.StringType
                        nullable = true
                    },
                )
            ) {
                SavedTwiceScreen(navController, appScope)
            }
        }
        screen(
            route = "youtube_browse/{browseId}?params={params}",
            arguments = listOf(
                navArgument("browseId") {
                    type = NavType.StringType
                    nullable = true
                },
                navArgument("params") {
                    type = NavType.StringType
                    nullable = true
                }
            )
        ) {
            YouTubeBrowseScreen(navController, scrollBehavior)
        }
        screen("settings/recognition") {
            RecognitionSettings(navController, scrollBehavior)
        }
        screen("walkthrough", floating = false) {
            // Starts the tour and gets out of the way. The tour points
            // at controls that live on Home and in the bars around it,
            // none of which exist while Settings is on screen, so it
            // has to send the user back there before it can point at
            // anything.
            LaunchedEffect(Unit) {
                navController.popBackStack(
                    navController.graph.startDestinationId,
                    inclusive = false,
                )
                // Wait for the destination to report where its
                // controls are, rather than betting on a delay. The
                // tour drops stops whose target has not been measured,
                // so a slow frame after popping back used to drop all
                // of them, and the menu entry then did nothing at all
                // with nothing on screen to say why.
                //
                // In the app's scope, not this effect's: this
                // destination has just popped itself, and its effect
                // is cancelled when its exit animation ends, a third
                // of a second later, which a slow first frame on Home
                // outlasts.
                appScope.launch {
                    withTimeoutOrNull(4000) {
                        while (TourTargets[Tour.SEARCH_BAR] == null) delay(50)
                    }
                    delay(150)
                    tourState.start(tourAll())
                }
            }
        }
        screen("whatsnew", floating = false) {
            // The welcome back page is drawn over the app by the activity, and the tours it
            // starts want Home underneath. So this goes back there and asks for the page.
            LaunchedEffect(Unit) {
                navController.popBackStack(
                    navController.graph.startDestinationId,
                    inclusive = false,
                )
                tourState.welcomeAsked = true
            }
        }
        if (Unreleased.WELCOME_BACK) {
            screen("settings_tour", floating = false) {
                // The closer look at the settings, asked for again from About. It goes through
                // the screens the list of settings leads to, so it starts from that list, which
                // is underneath: About is reached through it. Nothing is waited for here, and
                // so nothing outlives this destination: the first stop's screen is gone to at
                // once, and the tour waits for what it points at by itself.
                LaunchedEffect(Unit) {
                    if (!navController.popBackStack(Tour.ROUTE_SETTINGS, inclusive = false)) {
                        navController.popBackStack()
                        navController.navigate(Tour.ROUTE_SETTINGS)
                    }
                    SETTINGS_CLOSER_LOOK.firstOrNull()?.route?.let { navController.navigate(it) }
                    tourState.start(SETTINGS_CLOSER_LOOK)
                }
            }
        }
        screen("recognition") {
            RecognitionScreen(navController, scrollBehavior)
        }
        // From the home screen widget (the Quick Settings tiles listen over the app in front: RoomListenActivity).
        screen(RecognitionShortcut.ROUTE) {
            RecognitionScreen(navController, scrollBehavior, startListening = true)
        }
        screen("recognition/history") {
            RecognitionHistoryScreen(navController, scrollBehavior)
        }
        screen("settings") {
            SettingsScreen(navController, scrollBehavior, tourState.running)
        }
        screen("settings/appearance") {
            LookAndFeelSettings(navController, scrollBehavior)
        }
        if (Unreleased.WIDGETS_PAGE) {
            screen("settings/widgets") {
                WidgetsSettings(navController, scrollBehavior)
            }
        }
        screen("settings/library") {
            LibrarySettings(navController, scrollBehavior)
        }
        screen("settings/library/lyrics") {
            LyricsSettings(navController, scrollBehavior)
        }
        if (Unreleased.ARTIST_BLOCK) {
            screen("settings/library/blocked_artists") {
                BlockedArtistsSettings(navController, scrollBehavior)
            }
        }
        screen("settings/account_sync") {
            AccountSyncSettings(navController, scrollBehavior)
        }
        screen("settings/player") {
            PlayerSettings(navController, scrollBehavior)
        }
        if (Unreleased.EQUALIZER) {
            screen("settings/player/equalizer") {
                EqualizerSettings(navController, scrollBehavior)
            }
        }
        // Mix: Settings > Mixing, and the editor of the change from one song into the next.
        if (Unreleased.AUTOMIX_EDITOR) {
            screen(MixRoutes.SETTINGS) {
                MixingSettings(navController, scrollBehavior)
            }
            screen(
                route = MIX_EDITOR_ROUTE,
                arguments = listOf(
                    navArgument("from") { type = NavType.StringType },
                    navArgument("to") { type = NavType.StringType },
                ),
            ) {
                MixEditorScreen(navController)
            }
        }
        screen("settings/storage") {
            StorageSettings(navController, scrollBehavior)
        }
        if (Unreleased.BATTERY_MODES) {
            screen("settings/battery") {
                BatterySettings(navController, scrollBehavior)
            }
        }
        screen("settings/backup") {
            BackupSettings(navController, scrollBehavior)
        }
        if (Unreleased.LIBRARY_IMPORT) {
            screen("settings/backup/import") {
                LibraryImportScreen(navController)
            }
        }
        screen("settings/local") {
            LocalPlayerSettings(navController, scrollBehavior)
            AskForMusicOnOpening(tourState.running)
        }
        screen("settings/advanced") {
            AdvancedSettings(navController, scrollBehavior)
        }
        screen("settings/privacy") {
            PrivacySettings(navController, scrollBehavior)
        }
        if (Unreleased.SETTINGS_COUNT) {
            screen(WHATS_SENT_ROUTE) {
                WhatsSentScreen(navController, scrollBehavior)
            }
        }
        screen("settings/together") {
            ListenTogetherSettings(navController, scrollBehavior)
        }
        screen("settings/recommendations") {
            RecommendationsSettings(navController, scrollBehavior)
        }
        screen("settings/recommendations/doing") {
            RecommendationsDoingSettings(navController, scrollBehavior)
        }
        screen("settings/recommendations/data") {
            RecommendationsDataSettings(navController, scrollBehavior)
        }
        screen("settings/recommendations/exclusions") {
            ExclusionsSettings(navController, scrollBehavior)
        }
        screen("settings/recommendations/developer") {
            EngineDeveloperSettings(navController, scrollBehavior)
        }
        screen("settings/updates") {
            UpdateSettings(navController, scrollBehavior)
        }
        screen("settings/about") {
            AboutScreen(navController, scrollBehavior)
        }
        screen("settings/about/attribution") {
            AttributionScreen(navController, scrollBehavior)
        }
        screen("settings/about/oss_licenses") {
            LibrariesScreen(navController, scrollBehavior)
        }
        screen("lastfm_login") {
            LastFmLoginScreen(navController)
        }
        screen("login") {
            LoginScreen(navController)
        }
        // Discord's own sign-in page, for Discord presence.
        if (Unreleased.DISCORD_PRESENCE) {
            screen("discord_login") {
                DiscordLoginScreen(navController)
            }
        }

        screen("setup_wizard", floating = false) {
            if (Unreleased.SHORT_SETUP) ShortSetup(navController, appScope) else SetupWizard(navController)
        }
}

/**
 * Whether Back animations (Look and feel) are on. The owner of the nav host tells the destinations,
 * having read the preference once for all of them: each reading it for itself was a blocking read
 * on every visit (the reason TopBarGlassDestination does not ask for the glass intensity).
 */
val LocalBackAnimations = compositionLocalOf { true }

/**
 * Whether a screen carries the page colour with it: while it is the one going away, and Back
 * animations are on (GitHub #134).
 *
 * A screen has no fill of its own, only the page colour behind the whole nav host. The back
 * transitions slide the screen being left off in one piece, over the one under it, so wherever it
 * had no row or text the screen under showed through it, rows between rows.
 *
 * Only the screen going away has the fill. One coming in fades in whole and keeps the look it has,
 * and with Back animations off the move is a cross fade of two screens, which this must not turn
 * into a different one. A screen pushed under another is going away too, but it is under the one
 * coming in and fades over the same page colour, so the fill changes nothing seen there.
 */
internal fun fillsWhileLeaving(backAnimations: Boolean, state: EnterExitState): Boolean =
    backAnimations && state == EnterExitState.PostExit

/**
 * The page colour behind a screen going away ([fillsWhileLeaving]), drawn under the screen itself
 * and so under its glass top bar too, which draws over the screen as ever. The state is read where
 * it is drawn, so that going away makes a screen draw again and not compose again. The colour is
 * the one the app's own background is made of (MainActivity), so it is black on the black theme.
 */
@Composable
private fun Modifier.pageFillWhileLeaving(transition: Transition<EnterExitState>): Modifier {
    val backAnimations = LocalBackAnimations.current
    val page = rememberUpdatedState(MaterialTheme.colorScheme.surface)
    return drawBehind {
        if (fillsWhileLeaving(backAnimations, transition.targetState)) drawRect(page.value)
    }
}

/**
 * A destination, wrapped so its floating top bar can be glass: the screen gets a backdrop of its
 * own and the bar is drawn outside it. See TopBarGlassDestination. [floating] is false for the
 * destinations with nothing floating over them (no top bar, no floating button), which skip the
 * glass layer.
 */
private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    floating: Boolean = true,
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable(route = route, arguments = arguments) { entry ->
    // The page's own Backs, a selection's, a search's, a dialog's, go where they always went, not
    // behind the nav host's (PagesBack).
    PageBackOwner {
        Box(Modifier.fillMaxSize().pageFillWhileLeaving(transition)) {
            TopBarGlassDestination(floating) { content(entry) }
        }
    }
    // For the tour, which asks whether a screen is drawn before it decides that a setting it
    // meant to point at there is not on this install. After the content, so that every row that
    // marks itself has done so by the time the screen says it is up.
    DisposableEffect(route) {
        TourTargets.screenArrived(route)
        onDispose { TourTargets.screenLeft(route) }
    }
}
