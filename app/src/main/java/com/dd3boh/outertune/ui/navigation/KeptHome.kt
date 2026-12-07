/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.navigation.NavHostController
import androidx.navigation.compose.LocalOwnersProvider
import androidx.navigation.compose.currentBackStackEntryAsState
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.component.LocalHiddenByPlayer
import com.dd3boh.outertune.ui.component.TopBarGlassDestination
import com.dd3boh.outertune.ui.screens.Screens

/*
 * Home kept built while another tab shows ([Unreleased.HOME_KEPT]).
 *
 * The nav host throws a screen's composition away when another takes its place, and builds it from nothing when it
 * comes back. For Home that was the slowest thing in the app's navigation: traced on the Pixel 5 on 4 Dec 2026, going
 * back to Home from another tab took one frame of 119 to 162 ms as installed and 42 to 51 compiled, almost all of it
 * Compose composing and measuring Home's 26 visible rows and cards again (speed-1203/BASELINE.md, "Back to Home,
 * traced 4 Dec"), while closing the player onto Home, which is still built under it, took 22 to 26 ms.
 *
 * So Home is composed here, beside the nav host, for as long as the app is: [KeptHomeLayer]. The nav host's Home
 * destination is still there, with every rule of the tabs, Back and the back stack as they were, but what it shows
 * is [KeptHomeSlot], which draws what Home last drew. Drawn through the slot, Home moves with every transition the
 * destination makes (the tabs' slide and fade, Back's reveal), in its place among the pages.
 *
 * Home is built here only while it is the tab the app opens on: the start destination, which nothing pops, so its
 * back stack entry, its view model and its saved state are there all along. The entry is also Home's lifecycle here,
 * as it is in the nav host: started while Home can be seen, created otherwise. What follows the lifecycle waits while
 * Home is out of sight: its Backs (BackHandler adds its callback only while started), its collectors
 * (collectWhileShown), what it records as seen (repeatOnLifecycle). Out of sight it is neither measured, placed, drawn
 * nor in the semantics TalkBack reads, and the playing bars hold still (LocalHiddenByPlayer).
 */

/** Whether Home is kept built: with the flag, and only while Home is the tab the app opens on. */
internal fun homeKeptFor(flag: Boolean, startRoute: String?): Boolean = flag && startRoute == Screens.Home.route

/** Whether Home can be seen: its destination is among those the nav host shows, at rest or in a transition. */
internal fun homeShown(visibleRoutes: List<String?>): Boolean = Screens.Home.route in visibleRoutes

/** Home's last drawing, shared by the layer that records it and the slot that draws it. */
@Stable
class KeptHome internal constructor() {
    internal var drawing: GraphicsLayer? by mutableStateOf(null)
}

/** A [KeptHome] when Home is kept built ([homeKeptFor]), else null: the nav host builds Home itself, as it always did. */
@Composable
fun rememberKeptHome(startRoute: String?): KeptHome? =
    remember(startRoute) { if (homeKeptFor(Unreleased.HOME_KEPT, startRoute)) KeptHome() else null }

/**
 * Home, composed for as long as the app is, beside the nav host and under it ([zIndex]): placed and drawn, into
 * [KeptHome.drawing] and not on screen, while the nav host shows Home's destination; neither measured, placed nor
 * drawn, and out of the semantics, while it does not. Composed after the nav host, which sets the graph that puts
 * Home's entry in the back stack.
 */
@Composable
fun KeptHomeLayer(kept: KeptHome, navController: NavHostController, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // Home's entry, looked up again whenever the nav host moves (public API: the back stack's own flow is the library's).
    // The start destination, never popped, so the same entry all along once the nav host has set its graph.
    val current by navController.currentBackStackEntryAsState()
    val entry = remember(current) { runCatching { navController.getBackStackEntry(Screens.Home.route) }.getOrNull() } ?: return
    val visible by navController.visibleEntries.collectAsState()
    val shown = homeShown(visible.map { it.destination.route })
    val shownNow by rememberUpdatedState(shown)
    val drawing = rememberGraphicsLayer()
    SideEffect { kept.drawing = drawing }
    val holder = rememberSaveableStateHolder()
    // One lambda for as long as the player's is the same: a new value for this static local would compose all of
    // Home again (smoothness lessons, the theme).
    val playerHides = LocalHiddenByPlayer.current
    val hidden = remember(playerHides) { { !shownNow || playerHides() } }
    // Focus left on Home as it goes out of sight is let go, as the nav host's disposing of Home let it go.
    var hasFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(shown) { if (!shown && hasFocus) focusManager.clearFocus(force = true) }
    Box(
        modifier
            .zIndex(-1f)
            .onFocusChanged { hasFocus = it.hasFocus }
            .then(if (shown) Modifier else Modifier.clearAndSetSemantics { })
            .layout { measurable, constraints ->
                if (!shownNow) {
                    // Out of sight: not measured, so nothing of Home is laid out or placed.
                    layout(constraints.minWidth, constraints.minHeight) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
            }
            // Recorded for the slot, never drawn here; while out of sight the last drawing is kept as it was.
            .drawWithContent { if (shownNow) drawing.record { this@drawWithContent.drawContent() } }
    ) {
        CompositionLocalProvider(LocalHiddenByPlayer provides hidden) {
            entry.LocalOwnersProvider(holder) {
                // As the nav host's destinations are wrapped (screen): Home's floating button has its glass from here.
                TopBarGlassDestination(floating = true) { content() }
            }
        }
    }
}

/** What the nav host's Home destination shows while Home is kept built: Home's last drawing. */
@Composable
fun KeptHomeSlot(kept: KeptHome) {
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { kept.drawing?.takeUnless { it.isReleased }?.let { drawLayer(it) } }
    )
}
