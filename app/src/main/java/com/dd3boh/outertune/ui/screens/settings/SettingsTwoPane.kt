/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import com.dd3boh.outertune.ui.dialog.togetherAvailable
import com.dd3boh.outertune.ui.component.ScreenBackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Battery5Bar
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalUpdateChecker
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.testerlock.TesterLock
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.LocalTopBarBack
import com.dd3boh.outertune.ui.component.LocalTopBarGlassHost
import com.dd3boh.outertune.ui.component.LocalTopBarTitle
import com.dd3boh.outertune.ui.component.LocalTopBarUp
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.ui.utils.AskForMusicOnOpening
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.headerPaneInsets
import com.dd3boh.outertune.ui.utils.paneInsets
import com.dd3boh.outertune.ui.screens.recap.RecapBanner
import com.dd3boh.outertune.ui.screens.recap.rememberRecapInSettings

/** One screen of settings as the list names it: where it is, what it is called, its picture. */
internal data class SettingsCategory(val route: String, @StringRes val title: Int, val icon: ImageVector)

/**
 * The screens of settings in the list's four groups, the ones the cards of the upright list are:
 * your music, how the app presents it, what it keeps on the device, the app itself. A build for testers has a group
 * of its own before them, the Testers page alone ([testers], which every other build answers with none).
 */
internal fun settingsGroups(
    engine: Boolean = Unreleased.ENGINE,
    together: Boolean = togetherAvailable,
    battery: Boolean = Unreleased.BATTERY_MODES,
    widgets: Boolean = Unreleased.WIDGETS_PAGE,
    testers: SettingsCategory? = TesterLock.testers?.category,
): List<List<SettingsCategory>> = listOfNotNull(testers?.let { listOf(it) }) + listOf(
    listOf(
        SettingsCategory("settings/account_sync", R.string.grp_account_sync, Icons.Rounded.AccountCircle),
        SettingsCategory("settings/library", R.string.grp_library_and_content, Icons.AutoMirrored.Rounded.LibraryBooks),
        SettingsCategory("settings/local", R.string.local_player_settings_title, Icons.Rounded.SdCard),
    ),
    listOfNotNull(
        SettingsCategory(Tour.ROUTE_LOOK_AND_FEEL, R.string.look_and_feel, Icons.Rounded.Palette),
        SettingsCategory(Tour.ROUTE_WIDGETS, R.string.widgets, Icons.Rounded.Widgets).takeIf { widgets },
        SettingsCategory("settings/player", R.string.player_and_audio, Icons.Rounded.PlayArrow),
        SettingsCategory("settings/recognition", R.string.recognise_settings, Icons.Rounded.GraphicEq),
        SettingsCategory("settings/library/lyrics", R.string.lyrics_settings_title, Icons.Rounded.Lyrics),
        // Last of the group, so that no entry above it moves where rooms are offered.
        SettingsCategory("settings/together", R.string.together_title, Icons.Rounded.Group).takeIf { together },
    ),
    listOfNotNull(
        SettingsCategory("settings/storage", R.string.grp_storage_and_downloads, Icons.Rounded.Storage),
        SettingsCategory(Tour.ROUTE_BATTERY, R.string.battery_use, Icons.Rounded.Battery5Bar).takeIf { battery },
        SettingsCategory("settings/backup", R.string.backup_restore, Icons.Rounded.Backup),
        SettingsCategory("settings/privacy", R.string.grp_privacy_and_history, Icons.Rounded.Shield),
    ),
    listOfNotNull(
        SettingsCategory("settings/updates", R.string.grp_updates, Icons.Rounded.Update),
        SettingsCategory("settings/recommendations", R.string.recommendations, Icons.Rounded.AutoAwesome).takeIf { engine },
        SettingsCategory("settings/advanced", R.string.advanced, Icons.Rounded.Tune),
        SettingsCategory("settings/about", R.string.about, Icons.Rounded.Info),
    ),
)

/**
 * The screens that a screen of the list leads on to. In the two panes they open where the one
 * that led to them was, with a way back to it, and the list stays where it is.
 */
internal fun settingsFurtherIn(
    import: Boolean = Unreleased.LIBRARY_IMPORT,
    engine: Boolean = Unreleased.ENGINE,
    settingsCount: Boolean = Unreleased.SETTINGS_COUNT,
): List<String> = listOfNotNull(
    "settings/backup/import".takeIf { import },
    WHATS_SENT_ROUTE.takeIf { settingsCount },
    "settings/recommendations/doing".takeIf { engine },
    "settings/recommendations/data".takeIf { engine },
    "settings/recommendations/exclusions".takeIf { engine },
    "settings/recommendations/developer".takeIf { engine },
    "settings/about/attribution",
    "settings/about/oss_licenses",
)

/**
 * What the pane holds once [route] has been asked for, the screen in sight last and the one from
 * the list first; or null when [route] is not the pane's to show and goes to the navigation.
 *
 * A screen of the list ([listed]) replaces everything. One [further] in goes on top of what is
 * open when that belongs to the same entry of the list, and otherwise starts again from the
 * entry it belongs to, so that back from it leads somewhere that makes sense. With [over], which
 * is how a link in an explanation opens a screen, it goes on top of whatever is open, a screen of
 * the list too, because back from a link returns to where the link was. Asking for what is
 * already open, in sight or underneath, goes back to it and opens nothing twice.
 */
internal fun settingsOpened(open: List<String>, route: String, listed: List<String>, further: List<String>, over: Boolean = false): List<String>? {
    if (route !in listed && route !in further) return null
    val at = open.indexOf(route)
    // take, not subList: what comes out of here is kept across a rotation, and a view onto
    // another list cannot be put away, which ends the app at the moment it is saved.
    if (over) return if (at >= 0) open.take(at + 1) else open + route
    if (route in listed) return listOf(route)
    if (at >= 0) return open.take(at + 1)
    val home = listed.filter { route.startsWith("$it/") }.maxByOrNull { it.length } ?: return null
    return if (open.firstOrNull() == home) open + route else listOf(home, route)
}

/** The entry of the list that is the one open: the screen in sight if it is in the list, or the last one under it that is. */
internal fun settingsChosen(open: List<String>, listed: List<String>): String? = open.lastOrNull { it in listed } ?: open.firstOrNull()

/**
 * The two panes, for whatever opens a screen of settings while they are on screen: a row that
 * leads further in, a link in an explanation. Whoever asks does not have to know whether the
 * window is wide; [toSettings] asks here first and goes by the navigation when nobody answers.
 */
object SettingsPanes {
    private var opener: ((String, Boolean) -> Boolean)? = null

    /** True when the panes are on screen and have opened [route]; [over] as in [settingsOpened]. */
    fun open(route: String, over: Boolean = false): Boolean = opener?.invoke(route, over) == true

    internal fun attach(open: (String, Boolean) -> Boolean) {
        opener = open
    }

    internal fun detach(open: (String, Boolean) -> Boolean) {
        if (opener === open) opener = null
    }
}

/**
 * Opens a screen of settings: in the two panes when they are on screen, over the window otherwise.
 * With [over] it is opened over what is there, to come back to, as a link opens one.
 */
fun NavController.toSettings(route: String, over: Boolean = false) {
    if (!SettingsPanes.open(route, over)) navigate(route)
}

/** The window width from which the list of settings and one of its screens stand side by side. */
internal val SettingsTwoPaneMinWidth = 700.dp

/** The list's share of a window [windowWidth] wide: a good third, never so narrow that a name is cut. */
internal fun settingsListWidth(windowWidth: Dp): Dp = (windowWidth * 0.34f).coerceIn(264.dp, 340.dp)

/**
 * Settings in a wide window, a phone on its side or a tablet: the list of screens stays in view
 * on the left and the one chosen is open on the right, as Samsung's settings are on a tablet.
 * Upright the list is the whole screen and each entry leads to a screen of its own.
 *
 * The screen on the right is the very one the entry leads to upright, drawn here with the mini
 * player's room under it and none of its own at the sides, and with no bar of its own: the entry
 * lit in the list is its title, and back leaves the settings, as it does from the list. What
 * such a screen leads on to (the pages of Recommendations, About's licences) opens in its place,
 * on the right, with its name, which the list does not have, and a way back: [settingsOpened].
 * Only what is not a screen of settings (signing in, the tour) takes the window.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTwoPane(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    tourRunning: Boolean = false,
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    /** What to open on the right as the panes come on screen: the screen a page upright showed (SettingsFollowTheTurn). */
    initialOpen: List<String>? = null,
    /** What the panes hold each time it changes, for the list to open on its own once the window is upright again. */
    onOpen: (List<String>) -> Unit = {},
) {
    val groups = settingsGroups()
    val listed = remember(groups) { groups.flatten().map { it.route } }
    val further = remember { settingsFurtherIn() }
    // What is open on the right: the screen from the list first, the one in sight last.
    var open by rememberSaveable { mutableStateOf(listOf(listed.first())) }
    val chosen = settingsChosen(open, listed)
    // Each screen that is open keeps what it remembers (how far it was scrolled) until it is
    // closed, as a screen under another does in the navigation.
    val kept = rememberSaveableStateHolder()
    fun show(next: List<String>) {
        for (route in open) if (route !in next) kept.removeState(route)
        open = next
        onOpen(next)
    }
    // A screen that was a page of its own upright opens here as the window turns wide.
    LaunchedEffect(initialOpen) { initialOpen?.takeIf { it.isNotEmpty() }?.let { show(it) } }
    val ask = remember {
        { route: String, over: Boolean -> settingsOpened(open, route, listed, further, over)?.also { show(it) } != null }
    }
    DisposableEffect(Unit) {
        SettingsPanes.attach(ask)
        onDispose { SettingsPanes.detach(ask) }
    }
    // Never down to nothing: a second back can arrive before the first has been drawn, while
    // this still looks like a screen with another under it.
    val up = { if (open.size > 1) show(open.dropLast(1)) }
    // Not while the player is open over the settings: back is then the player's (ScreenBackHandler).
    ScreenBackHandler(enabled = open.size > 1, onBack = up)
    val pendingUpdate by LocalUpdateChecker.current.available.collectAsState()
    val updateBadgeLabel = stringResource(R.string.update_available_title)
    val recapYear = rememberRecapInSettings()
    // The tour points at the four groups of every build; the Testers page's group, first where there is one, is not the tour's.
    val groupTargets = List(groups.size - 4) { null } + listOf(Tour.SETTINGS_YOU, Tour.SETTINGS_LOOK_AND_SOUND, Tour.SETTINGS_KEPT, Tour.SETTINGS_REST)
    // While something is typed in the search, its results are the list, and the one opened on the
    // right is filled as the entry of the list it stands for would be.
    val searching = Unreleased.SETTINGS_SEARCH && query.isNotBlank()
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current

    Row(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
    ) {
        // The list, with the bar that has the way back over it and no wider than it: a bar the
        // width of the window fades what is under it, and would dim the other pane's title.
        Box(
            modifier = Modifier
                .width(settingsListWidth(LocalLandscape.current.windowWidth))
                .fillMaxHeight()
        ) {
        // Under the top bar. On a phone on its side the mini player stands under the other half
        // and the list runs down to the gesture bar; in a tall window, a tablet's, the mini player
        // is the width of the window and the list keeps clear of it too. Search results keep
        // clear of the keyboard, so that the last of them can be scrolled above it.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding((if (LocalLandscape.current.active) headerPaneInsets() else paneInsets()).union(WindowInsets.ime))
                .padding(start = 12.dp, end = 4.dp, bottom = 12.dp),
        ) {
            if (Unreleased.SETTINGS_SEARCH) {
                SettingsSearchField(query, onQueryChange, Modifier.padding(bottom = 12.dp).tourTarget(Tour.SETTINGS_SEARCH_FIELD))
            }
            // The year's InterTune Recap, from its reveal day, just under the search field: it opens
            // full screen, over both panes. While something is typed the results take its place.
            if (Unreleased.RECAP && recapYear != null && !searching) {
                RecapBanner(recapYear)
                Spacer(Modifier.height(10.dp))
            }
            if (searching) {
                val search = rememberSettingsSearch()
                val hits = remember(search, query) { search.search(query) }
                SettingsSearchPaneResults(hits, query, picked, onPick = { hit ->
                    picked = hit.key
                    focus.clearFocus()
                    openHit(hit) { route -> settingsOpened(open, route, listed, further)?.let { show(it) } }
                })
            } else groups.forEachIndexed { at, group ->
                if (at > 0) Spacer(Modifier.height(10.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = groupTargets[at]?.let { Modifier.tourTarget(it) } ?: Modifier,
                ) {
                    for (category in group) {
                        SettingsCategoryRow(
                            category = category,
                            chosen = category.route == chosen,
                            badge = updateBadgeLabel.takeIf { category.route == "settings/updates" && pendingUpdate != null },
                            modifier = when (category.route) {
                                Tour.ROUTE_LOOK_AND_FEEL -> Modifier.tourTarget(Tour.ROW_LOOK_AND_FEEL)
                                Tour.ROUTE_ACCOUNT -> Modifier.tourTarget(Tour.ROW_ACCOUNT)
                                "settings/player" -> Modifier.tourTarget(Tour.ROW_PLAYER)
                                Tour.ROUTE_LIBRARY -> Modifier.tourTarget(Tour.ROW_LIBRARY)
                                Tour.ROUTE_BATTERY -> Modifier.tourTarget(Tour.ROW_BATTERY)
                                Tour.ROUTE_BACKUP -> Modifier.tourTarget(Tour.ROW_BACKUP)
                                Tour.ROUTE_STORAGE -> Modifier.tourTarget(Tour.ROW_STORAGE)
                                Tour.ROUTE_PRIVACY -> Modifier.tourTarget(Tour.ROW_PRIVACY)
                                Tour.ROUTE_ABOUT -> Modifier.tourTarget(Tour.ROW_ABOUT)
                                else -> Modifier
                            },
                            onClick = { if (open != listOf(category.route)) show(listOf(category.route)) },
                        )
                    }
                }
            }
        }
        FloatingTopBar(title = stringResource(R.string.settings), navController = navController)
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            val showing = open.last()
            // A screen with another under it goes back to that one. The one from the list has
            // no way back of its own: the list's bar has that.
            val over = open.size > 1
            CompositionLocalProvider(
                // Its sides are this pane's, which the row above has already kept clear. Above,
                // room for a bar only where there is one.
                LocalPlayerAwareWindowInsets provides paneInsets(underTopBar = over),
                LocalTopBarBack provides over,
                LocalTopBarUp provides (if (over) up else null),
                // Named only when the list does not name it: a screen further in.
                LocalTopBarTitle provides (showing !in listed),
                // Drawn in place: the screen's one glass bar is the list's, with the way back.
                LocalTopBarGlassHost provides null,
            ) {
                kept.SaveableStateProvider(showing) { SettingsPane(showing, navController, scrollBehavior, tourRunning) }
            }
        }
    }
}

// The floating bar and the status bar over the top of the list, and an entry's own height with a little under it.
private val CategoryRoomAbove = 116.dp
private val CategoryRoomBelow = 64.dp

/** One entry of the list: its picture and its name on one line, filled when it is the one open. */
@Composable
private fun SettingsCategoryRow(
    category: SettingsCategory,
    chosen: Boolean,
    badge: String?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    // The entry that is open is kept in sight: a link in an explanation can open one that the
    // list has been scrolled away from, and then nothing on the left would say where one is.
    // In sight means clear of the bar that floats over the top of the list, which the list
    // itself counts as its own room: so it is asked for with that much room above it.
    val inSight = remember { BringIntoViewRequester() }
    val room = with(LocalDensity.current) { Rect(0f, -CategoryRoomAbove.toPx(), 1f, CategoryRoomBelow.toPx()) }
    if (chosen) LaunchedEffect(Unit) { inSight.bringIntoView(room) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(inSight)
            .clip(shape)
            .background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .selectable(selected = chosen, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        BadgedBox(
            badge = { if (badge != null) Badge(modifier = Modifier.semantics { contentDescription = badge }) }
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = if (chosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(category.title),
            style = MaterialTheme.typography.titleSmall,
            color = if (chosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The screen a route of the settings leads to, from the list or further in, as AppNavGraph has them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsPane(route: String, navController: NavController, scrollBehavior: TopAppBarScrollBehavior, tourRunning: Boolean) {
    when (route) {
        "settings/account_sync" -> AccountSyncSettings(navController, scrollBehavior)
        "settings/library" -> LibrarySettings(navController, scrollBehavior)
        "settings/local" -> {
            LocalPlayerSettings(navController, scrollBehavior)
            AskForMusicOnOpening(tourRunning)
        }
        Tour.ROUTE_LOOK_AND_FEEL -> LookAndFeelSettings(navController, scrollBehavior)
        Tour.ROUTE_WIDGETS -> WidgetsSettings(navController, scrollBehavior)
        "settings/player" -> PlayerSettings(navController, scrollBehavior)
        "settings/recognition" -> RecognitionSettings(navController, scrollBehavior)
        "settings/library/lyrics" -> LyricsSettings(navController, scrollBehavior)
        "settings/together" -> ListenTogetherSettings(navController, scrollBehavior)
        "settings/storage" -> StorageSettings(navController, scrollBehavior)
        Tour.ROUTE_BATTERY -> BatterySettings(navController, scrollBehavior)
        "settings/backup" -> BackupSettings(navController, scrollBehavior)
        "settings/privacy" -> PrivacySettings(navController, scrollBehavior)
        WHATS_SENT_ROUTE -> WhatsSentScreen(navController, scrollBehavior)
        "settings/updates" -> UpdateSettings(navController, scrollBehavior)
        "settings/recommendations" -> RecommendationsSettings(navController, scrollBehavior)
        "settings/advanced" -> AdvancedSettings(navController, scrollBehavior)
        "settings/about" -> AboutScreen(navController, scrollBehavior)
        "settings/backup/import" -> LibraryImportScreen(navController)
        "settings/recommendations/doing" -> RecommendationsDoingSettings(navController, scrollBehavior)
        "settings/recommendations/data" -> RecommendationsDataSettings(navController, scrollBehavior)
        "settings/recommendations/exclusions" -> ExclusionsSettings(navController, scrollBehavior)
        "settings/recommendations/developer" -> EngineDeveloperSettings(navController, scrollBehavior)
        "settings/about/attribution" -> AttributionScreen(navController, scrollBehavior)
        "settings/about/oss_licenses" -> LibrariesScreen(navController, scrollBehavior)
        // The Testers page, where the build has one: asked of the build, as the list is.
        else -> TesterLock.testers?.takeIf { it.category.route == route }?.Screen(navController, scrollBehavior)
    }
}
