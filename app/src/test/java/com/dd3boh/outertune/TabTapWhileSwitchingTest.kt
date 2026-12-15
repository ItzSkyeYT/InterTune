package com.dd3boh.outertune

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #425: five quick taps on the bar's three tabs crashed 0.13.5 inside navigation-compose's NavHost ("You cannot access
 * the NavBackStackEntry's ViewModels after the NavBackStackEntry is destroyed"): tabs were saved and restored while the
 * last change still animated. A tap now changes tab once the page shown has settled, or a second after the last change.
 */
class TabTapWhileSwitchingTest {
    private val main = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
    private val soon = 150L

    @Test
    fun `a tap changes tab once the page shown has caught up with the activity`() {
        assertTrue(tabTapGoes(Lifecycle.State.RESUMED, Lifecycle.State.RESUMED, soon))
    }

    @Test
    fun `a tap while the last change animates does nothing`() {
        // NavHost holds a page that is coming in at STARTED until its animation ends.
        assertFalse(tabTapGoes(Lifecycle.State.STARTED, Lifecycle.State.RESUMED, soon))
        assertFalse(tabTapGoes(Lifecycle.State.CREATED, Lifecycle.State.RESUMED, soon))
        assertFalse(tabTapGoes(Lifecycle.State.STARTED, Lifecycle.State.RESUMED, TAB_SWITCH_HOLD_MS - 1))
    }

    @Test
    fun `a page that never settles keeps the bar waiting a second at most`() {
        assertTrue(tabTapGoes(Lifecycle.State.STARTED, Lifecycle.State.RESUMED, TAB_SWITCH_HOLD_MS))
        assertTrue(tabTapGoes(Lifecycle.State.STARTED, Lifecycle.State.RESUMED, 30_000L))
        assertEquals(1_000L, TAB_SWITCH_HOLD_MS)
    }

    @Test
    fun `an app beside another in split screen still takes its first tap`() {
        // Android 7 to 9 resume only the app in focus: the other one and its page are both STARTED.
        assertTrue(tabTapGoes(Lifecycle.State.STARTED, Lifecycle.State.STARTED, soon))
    }

    @Test
    fun `no page yet, no change of tab`() {
        assertFalse(tabTapGoes(null, Lifecycle.State.RESUMED, 30_000L))
    }

    @Test
    fun `the bar and the rail both wait, before the tap touches the player or the search, and note the change`() {
        val guard = """val sameTab = navBackStackEntry?.destination?.hierarchy?.any { it.route == screen.route } == true
                                                if (!sameTab && !tabTapGoes(navController.currentBackStackEntry?.lifecycle?.currentState, this@MainActivity.lifecycle.currentState, SystemClock.uptimeMillis() - lastPageChangeAt)) return@tap"""
        val goes = """} else {
                                                    lastPageChangeAt = SystemClock.uptimeMillis()
                                                    searchGoesWithPage(searchWasOpen)
                                                    navigateToNavTab(navController, screen.route, navigationItems, navBackStackEntry)"""
        val bar = main.substringAfter("val navbar: @Composable").substringBefore("fun navRail(")
        val rail = main.substringAfter("fun navRail(").substringBefore("val bottomSheetMenu")
        for ((name, tabs) in listOf("the bottom bar" to bar, "the side rail" to rail)) {
            assertEquals(name, 1, tabs.split(guard).size - 1)
            assertEquals(name, 1, tabs.split(goes).size - 1)
            // A refused tap does nothing at all: the guard comes before the player is lowered and the search closed.
            assertTrue(name, tabs.indexOf(guard) < tabs.indexOf("playerBottomSheetState.collapseSoft()"))
            assertTrue(name, tabs.indexOf(guard) < tabs.indexOf("val searchWasOpen = searchActive"))
        }
        assertTrue("private var lastPageChangeAt = 0L" in main)
    }

    @Test
    fun `every change of page starts the clock, not only a tab's`() {
        // A tab tapped while an album, an artist or Settings still slides in (the 0.13.6 scan, 11 Dec 2026).
        assertTrue("NavController.OnDestinationChangedListener { _, _, _ -> lastPageChangeAt = SystemClock.uptimeMillis() }" in main)
        assertTrue("navController.removeOnDestinationChangedListener(changed)" in main)
    }

    @Test
    fun `only taps wait, never the shortcut at start or the tour's way home`() {
        // Its definition and the two taps: a launcher shortcut and the tour navigate before the page is resumed.
        assertEquals(3, Regex("""\btabTapGoes\(""").findAll(main).count())
        assertTrue("navigateToNavTab(navController, target.screen.route, navigationItems, navController.currentBackStackEntry)" in main)
        assertTrue("navigateToNavTab(navController, Tour.ROUTE_HOME, navigationItems, navController.currentBackStackEntry)" in main)
    }
}
