/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui

import com.dd3boh.outertune.ui.utils.GlassPlaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Liquid glass's layout drawn without the glass (Unreleased.GLASS_LAYOUT_PLAIN), his ask of 21 Nov 2026: a switch under
 * Liquid glass keeps every floating panel where Liquid glass puts it, at its size, and draws it plain, the glass only a
 * skin; Liquid glass itself unchanged. Where the panels stand is worked out in plain Kotlin (GlassPlaces) and checked
 * here window by window; how each is drawn is read from the sources, as PlainDockTest reads the plain dock.
 */
class GlassPlainTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    private fun src(path: String) = File(sources, path).readText()

    /** [text] with its comments blanked out, every other character where it was, so a comment that names something is not taken for code. */
    private fun code(text: String): String {
        val out = StringBuilder(text)
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("\"\"\"", i) -> i = text.indexOf("\"\"\"", i + 3).let { if (it < 0) text.length else it + 3 }
                text[i] == '"' -> {
                    i++
                    while (i < text.length && text[i] != '"' && text[i] != '\n') i += if (text[i] == '\\') 2 else 1
                    i++
                }
                text.startsWith("//", i) -> {
                    val end = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    for (j in i until end) out.setCharAt(j, ' ')
                    i = end
                }
                text.startsWith("/*", i) -> {
                    val end = text.indexOf("*/", i + 2).let { if (it < 0) text.length else it + 2 }
                    for (j in i until end) if (text[j] != '\n') out.setCharAt(j, ' ')
                    i = end
                }
                else -> i++
            }
        }
        return out.toString()
    }

    /** Where the block opened at [open] (a `{`) closes, counting braces in [code], which has no comments left. */
    private fun close(code: String, open: Int): Int {
        var depth = 0
        var i = open
        while (i < code.length) {
            when (code[i]) {
                '"' -> {
                    i++
                    while (i < code.length && code[i] != '"' && code[i] != '\n') i += if (code[i] == '\\') 2 else 1
                }
                '{' -> depth++
                '}' -> if (--depth == 0) return i
            }
            i++
        }
        error("a block never closes")
    }

    /** The files that read the flag [flag], Unreleased.kt aside, as ReleasedFlagsTest finds them. */
    private fun readers(flag: String): Set<String> = sources.walkTopDown()
        .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
        .filter { Regex("""Unreleased\.$flag\b""").containsMatchIn(code(it.readText())) }
        .map { it.relativeTo(sources).path }
        .toSet()

    // ---- where the panels stand ----

    private val booleans = listOf(false, true)

    /** Android 11, 12L, 13 and 17. */
    private val sdks = listOf(30, 32, 33, 37)

    private data class Places(val backdropAvailable: Boolean, val navGlass: Boolean, val plainDock: Boolean)

    /** MainActivity's three lines as they were before the switch, written out again: Liquid glass as it has always been placed. */
    private fun before(liquidGlass: Boolean, sdk: Int, useNavRail: Boolean, landscape: Boolean): Places {
        val backdropAvailable = sdk >= 33 && (!useNavRail || landscape)
        val navGlass = liquidGlass && backdropAvailable
        val plainDock = liquidGlass && !navGlass && sdk < 33 && !useNavRail
        return Places(backdropAvailable, navGlass, plainDock)
    }

    /** Every window: Liquid glass on or off, each Android, the rail or not, a phone on its side or not. */
    private fun everyWindow(check: (liquidGlass: Boolean, sdk: Int, rail: Boolean, side: Boolean) -> Unit) {
        for (liquidGlass in booleans) for (sdk in sdks) for (rail in booleans) for (side in booleans) check(liquidGlass, sdk, rail, side)
    }

    @Test
    fun `with the switch off Liquid glass is placed and drawn as it always was, in every window`() {
        everyWindow { liquidGlass, sdk, rail, side ->
            val case = "Liquid glass $liquidGlass, Android $sdk, rail $rail, on its side $side"
            val places = GlassPlaces.of(liquidGlass, plainSwitch = false, sdk = sdk, useNavRail = rail, landscape = side)
            assertEquals(case, before(liquidGlass, sdk, rail, side), Places(places.backdropAvailable, places.navGlass, places.plainDock))
            assertFalse(case, places.plain)
        }
    }

    @Test
    fun `with the switch on nothing is glass, and the dock and the mini player float where the glass floats them on Android 13`() {
        everyWindow { liquidGlass, sdk, rail, side ->
            val case = "Liquid glass $liquidGlass, Android $sdk, rail $rail, on its side $side"
            val on = GlassPlaces.of(liquidGlass, plainSwitch = true, sdk = sdk, useNavRail = rail, landscape = side)
            if (!liquidGlass) {
                // Liquid glass off: the switch, kept for next time, changes nothing at all.
                assertEquals(case, GlassPlaces.of(liquidGlass = false, plainSwitch = false, sdk = sdk, useNavRail = rail, landscape = side), on)
                return@everyWindow
            }
            assertTrue(case, on.plain)
            assertFalse(case, on.navGlass)
            // Whether the window could hold glass is the window's: the sample's line still reads it.
            assertEquals(case, before(true, sdk, rail, side).backdropAvailable, on.backdropAvailable)
            // On any Android, exactly where Liquid glass floats them on Android 13 and up.
            assertEquals(case, before(true, 33, rail, side).navGlass, on.plainDock)
            // And never beside a tablet's rail, which stays the rail.
            if (rail && !side) assertFalse(case, on.plainDock)
        }
    }

    // ---- the switch and its flag ----

    @Test
    fun `the flag is the debug app's only, and the switch is read only where the flag is on`() {
        assertTrue("val GLASS_LAYOUT_PLAIN = BuildConfig.DEBUG && BuildConfig.BUILD_TYPE == \"debug\"" in src("constants/Unreleased.kt"))
        assertEquals(
            setOf("MainActivity.kt", "ui/screens/settings/fragments/ThemeFrag.kt", "ui/screens/settings/SettingsIndex.kt"),
            readers("GLASS_LAYOUT_PLAIN"),
        )
        // Every read of the stored switch is inside a block that the flag opens: without it, nothing new is read or drawn.
        val opener = "if (Unreleased.GLASS_LAYOUT_PLAIN) {"
        var reads = 0
        for (file in sources.walkTopDown().filter { it.extension == "kt" && it.name != "PreferenceKeys.kt" }) {
            val text = code(file.readText())
            val blocks = Regex(Regex.escape(opener)).findAll(text).map { val open = it.range.last; open..close(text, open) }.toList()
            for (read in Regex("""\bGlassLayoutPlainKey\b""").findAll(text)) {
                val line = text.substring(text.lastIndexOf('\n', read.range.first) + 1, read.range.first)
                if (line.trimStart().startsWith("import ")) continue
                reads++
                assertTrue("${file.name} reads the switch outside the flag", blocks.any { read.range.first in it })
            }
        }
        assertEquals("the activity and Look and feel read it", 2, reads)
        // His Preview's own stored name, so the choice made there is kept when the two lines meet.
        assertTrue("val GlassLayoutPlainKey = booleanPreferencesKey(\"glassLayoutSolid\")" in src("constants/PreferenceKeys.kt"))
    }

    @Test
    fun `the row hangs under Liquid glass, there only while it is on, and the search finds it there`() {
        val theme = src("ui/screens/settings/fragments/ThemeFrag.kt")
        val block = theme.substringAfter("if (Unreleased.GLASS_LAYOUT_PLAIN) {", "").substringBefore("\n    }\n")
        assertTrue(block, block.trimStart().startsWith("val (glassPlain, onGlassPlainChange) = rememberPreference(GlassLayoutPlainKey, defaultValue = false)"))
        assertTrue(block, "AnimatedVisibility(liquidGlass) {" in block)
        assertTrue(block, "modifier = Modifier.settingRow(R.string.glass_plain)," in block)
        assertTrue(block, "description = stringResource(R.string.glass_plain_description)," in block)
        assertTrue(block, "icon = { Icon(Icons.Rounded.BlurOff, null) }," in block)
        assertTrue(block, "checked = glassPlain," in block)
        // Right under Liquid glass and Saver's line, above the sample and the slider.
        val row = theme.indexOf("R.string.glass_plain)")
        assertTrue(theme.indexOf("R.string.battery_saver_glass_note") in 0 until row)
        assertTrue(row < theme.indexOf("        GlassSample("))
        assertTrue(row < theme.indexOf("R.string.player_glass_intensity"))
        val entry = src("ui/screens/settings/SettingsIndex.kt").lines().single { "R.string.glass_plain," in it }
        assertTrue(entry, "under = R.string.player_liquid_glass" in entry)
        assertTrue(entry, "there = Unreleased.GLASS_LAYOUT_PLAIN" in entry)
    }

    // ---- how each panel is drawn ----

    @Test
    fun `on, the app records nothing for glass, and the dock and the mini player float as plain panes`() {
        val main = src("MainActivity.kt")
        assertTrue("val glassPlaces = GlassPlaces.of(liquidGlass, glassPlainSwitch, Build.VERSION.SDK_INT, useNavRail, landscape.active)" in main)
        for (line in listOf("val backdropAvailable = glassPlaces.backdropAvailable", "val navGlass = glassPlaces.navGlass", "val plainDock = glassPlaces.plainDock")) {
            assertTrue(line, line in main)
        }
        // No layer of the app without navGlass, which plain never has: the top bars, the search pill, the floating button
        // and setup's buttons then take their look with Liquid glass off, by themselves.
        assertTrue("LocalAppBackdrop provides (if (navGlass) appBackdrop else null)," in main)
        assertTrue("if (navGlass && !glassStill) {" in main)
        assertTrue("LocalGlassPlain provides glassPlaces.plain," in main)
        assertTrue("LocalPlainDock provides plainDock," in main)
        assertTrue("val plain = !glassOn && LocalPlainDock.current" in src("ui/player/MiniPlayer.kt"))
    }

    @Test
    fun `the player's bar keeps its place and size as a plain panel, and its other buttons are not frosted`() {
        val player = src("ui/player/Player.kt")
        val start = "// The bar's glass is a layer of its own behind the buttons"
        assertTrue(start in player)
        val bar = player.substringAfter(start).substringBefore("Row(")
        // There whenever Liquid glass is on, the switch alone deciding: the same bar in the same place, whatever its skin.
        assertEquals(bar, "liquidGlass", Regex("""\bif \(([^)]*)\)""").find(bar)?.groupValues?.get(1))
        val plain = bar.indexOf("if (glassPlain) {")
        val still = bar.indexOf("} else if (glassStill) {")
        val glass = bar.indexOf("Modifier.drawBackdrop(")
        // Plain before Saver's still glass, and before the glass itself.
        assertTrue(bar, plain > bar.indexOf("if (liquidGlass) {") && still > plain && glass > still)
        assertTrue(bar, "Modifier.plainPanel(RoundedCornerShape(32.dp))" in bar)
        // Connected's buttons and both places of the Output pill: their look with Liquid glass off.
        assertEquals(3, Regex("""liquidGlass && !glassPlain""").findAll(code(player)).count())
        assertTrue("val buttonBackdrop = if (liquidGlass && !glassPlain) playerBackdrop else null" in player)
        assertEquals(2, Regex("""backdrop = if \(liquidGlass && !glassPlain\) playerBackdrop else null""").findAll(player).count())
        assertFalse("if (liquidGlass) playerBackdrop else null" in player)
        // The queue is handed what places its bar, as with the glass: its own skin is its own (below).
        assertTrue("backdrop = if (liquidGlass && Unreleased.GLASS_QUEUE) playerBackdrop else null," in player)
    }

    @Test
    fun `the queue's bar floats over the songs with Liquid glass on, whatever its skin, and is a plain panel without the glass`() {
        val queue = src("ui/player/Queue.kt")
        assertTrue("val listUnderBar = backdrop != null" in queue)
        assertTrue("val listBackdrop = if (listUnderBar) rememberLayerBackdrop() else null" in queue)
        assertTrue("val glassPlain = LocalGlassPlain.current" in queue)
        val pane = queue.indexOf("if (glassPlain) Modifier.plainPanel(barShape)")
        // Plain before the glass's pane, which draws the still frost on Saver too.
        assertTrue(pane in 0 until queue.indexOf("else Modifier.glassPane(paneBackdrop, "))
    }

    @Test
    fun `nothing is recorded for glass that is drawn plain`() {
        val player = code(src("ui/player/Player.kt"))
        assertEquals(1, Regex("""\.layerBackdrop\(""").findAll(player).count())
        assertTrue(".then(if (glassStill || glassPlain) Modifier else Modifier.layerBackdrop(playerBackdrop))" in player)
        val queue = code(src("ui/player/Queue.kt"))
        assertEquals(2, Regex("""\.layerBackdrop\(""").findAll(queue).count())
        assertEquals(2, Regex("""\.then\(if \(glassStill \|\| glassPlain\) Modifier else Modifier\.layerBackdrop\(listBackdrop\)\)""").findAll(queue).count())
        // Welcome back's page and the Living blur tuner record a picture of their own, for glass they no longer draw.
        for (path in listOf("ui/screens/walkthrough/WelcomeBack.kt", "ui/screens/settings/fragments/LivingBlurTune.kt")) {
            val text = src(path)
            assertTrue(path, "val liquidGlassOn by rememberPreference(PlayerLiquidGlassKey, defaultValue = false)" in text)
            assertTrue(path, "val liquidGlass = liquidGlassOn && !LocalGlassPlain.current" in text)
        }
        assertTrue(".then(if (liquidGlass && !LocalGlassStill.current) Modifier.layerBackdrop(pageBackdrop) else Modifier)" in src("ui/screens/walkthrough/WelcomeBack.kt"))
        assertTrue("if (still || !liquidGlass) Modifier else Modifier.layerBackdrop(backdrop)" in src("ui/screens/settings/fragments/LivingBlurTune.kt"))
    }

    @Test
    fun `every plain panel is drawn by one recipe, on round and rounded shapes only`() {
        assertTrue(
            "this.shadow(shadow, shape).background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp), shape)" in src("ui/utils/GlassPlain.kt")
        )
        val uses = mapOf(
            "MainActivity.kt" to ".plainPanel(dockShape)",
            "ui/player/MiniPlayer.kt" to ".plainPanel(glassShape, shadow = 4.dp)",
            "ui/player/Player.kt" to "Modifier.plainPanel(RoundedCornerShape(32.dp))",
            "ui/player/Queue.kt" to "Modifier.plainPanel(barShape)",
            "ui/screens/settings/fragments/ThemeFrag.kt" to "Modifier.plainPanel(CircleShape)",
        )
        // The plain dock's shadow and fill written out by hand, as the dock and the mini player had them.
        val byHand = Regex("""\.shadow\([^()]*\)\s*\.background\(MaterialTheme\.colorScheme\.surfaceColorAtElevation""")
        for ((path, use) in uses) {
            val text = code(src(path))
            assertTrue("$path: $use", use in text)
            assertFalse("$path draws a plain panel by hand", byHand.containsMatchIn(text))
        }
        // These five and no other: an elevation shadow on a hand-drawn shape can freeze Android (#319), so a new one is
        // added here with its shape looked at. dockShape, glassShape and barShape are rounded rectangles.
        val calls = sources.walkTopDown().filter { it.extension == "kt" && it.name != "GlassPlain.kt" }.flatMap { file ->
            Regex("""\.plainPanel\(([A-Za-z]+(?:\([^()]*\))?)""").findAll(code(file.readText())).map { it.groupValues[1] }
        }.toList()
        assertEquals(listOf("CircleShape", "RoundedCornerShape(32.dp)", "barShape", "dockShape", "glassShape"), calls.sorted())
        val main = src("MainActivity.kt")
        assertTrue("val dockShape = RoundedCornerShape(if (slimNav) 26.dp else 28.dp)" in main)
        assertTrue("val glassShape = RoundedCornerShape(24.dp)" in src("ui/player/MiniPlayer.kt"))
        assertTrue("val barShape = RoundedCornerShape(28.dp)" in src("ui/player/Queue.kt"))
    }

    @Test
    fun `the sample above the slider shows the plain bar, below Android 13 and beside the rail too`() {
        val theme = src("ui/screens/settings/fragments/ThemeFrag.kt")
        val sample = theme.substringAfter("private fun GlassSample(", "")
        assertTrue(sample.startsWith("intensity: Float, modifier: Modifier = Modifier)"))
        assertTrue("val plain = LocalGlassPlain.current" in sample)
        assertTrue("else if (plain) Modifier.plainPanel(CircleShape)" in sample)
        assertTrue("glass != null || plain -> Modifier" in sample)
        // A plain look needs no glass, so no reason to leave the sample out.
        val because = theme.substringAfter("val noSampleBecause = when {").substringBefore("\n    }")
        assertTrue(because, because.indexOf("LocalGlassPlain.current -> null") in 0 until because.indexOf("R.string.player_glass_preview_needs_13"))
    }

    // ---- one switch, two texts ----

    @Test
    fun `one switch, his Preview's first copy of it named nowhere`() {
        // His Preview has had this switch since 23 Nov 2026, built on 0.13 as GLASS_LAYOUT_SOLID (glass-solid-1123). When
        // that line and this one meet, that copy goes and this one stays, with the same stored key: a merge that kept
        // both fails here.
        val names = listOf("GLASS_LAYOUT_SOLID", "GlassLayoutSolidKey", "LocalGlassSolid", "solidPanel", "glassSolid", "glass_solid")
        val main = File("src/main")
        val found = main.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.flatMap { file ->
            val text = if (file.extension == "kt") code(file.readText()) else file.readText().replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
            names.filter { it in text }.map { "${file.relativeTo(main).path}: $it" }
        }.toList()
        assertTrue(found.joinToString("\n"), found.isEmpty())
        assertFalse(File(sources, "ui/utils/GlassSolid.kt").exists())
        assertFalse(File("src/test/java/com/dd3boh/outertune/ui/GlassSolidTest.kt").exists())
    }

    @Test
    fun `its two texts are short, plain, held from translators in both languages, and right after Liquid glass's`() {
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        for ((language, file) in listOf("English" to english, "French" to french)) {
            assertEquals(language, 2, Regex("<string name=\"glass_plain[a-z_]*\"").findAll(file).count())
            for (name in listOf("glass_plain", "glass_plain_description")) {
                val text = file.substringAfter("<string name=\"$name\" translatable=\"false\">", "").substringBefore("</string>")
                assertTrue("$name is not held from translators in $language", text.isNotEmpty())
                assertFalse(text, '—' in text || '–' in text)
                assertTrue(text, text.length <= 60)
            }
            val legacy = file.indexOf("name=\"player_liquid_glass_description_legacy\"")
            val title = file.indexOf("name=\"glass_plain\"")
            assertTrue(language, legacy in 0 until title)
            assertTrue(language, title < file.indexOf("name=\"glass_plain_description\""))
        }
    }
}
