/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.PlayerBackgroundStyle
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.screens.settings.fragments.LivingTuneDoor
import com.dd3boh.outertune.ui.screens.settings.fragments.drawnOnPage
import com.dd3boh.outertune.ui.screens.settings.fragments.isBackgroundPage
import com.dd3boh.outertune.ui.screens.settings.fragments.takeJump
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The player's background on one full-screen page, every style and its settings together (Unreleased.BACKGROUND_PAGE,
 * Ti-Die's idea, his pick of 21 Nov 2026): the Player background style row opens it in place of its list, every style
 * the list offered is on it, a tap is the setting itself, Living blur's own three are there while it is chosen, each
 * style is drawn with the player's own numbers, and the search and the links open it at the setting. Read from the
 * sources, as the other settings tests read them; what it looks like is in experiments/features/bg-page.
 */
class BackgroundPageTest {

    private fun read(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    private val page = read("ui/screens/settings/fragments/BackgroundPage.kt")
    private val theme = read("ui/screens/settings/fragments/ThemeFrag.kt")

    private fun bodyOf(source: String, header: String) = source.substringAfter(header).substringBefore("\n}\n")

    /** Where the share page is today, as the address book has it with no book in force. */
    private val today = listOf("https://intertune.app/s/")

    @Test
    fun `the row opens the page in place of its list, and the sample under it goes with the page`() {
        assertTrue(theme.contains("opensInstead = if (Unreleased.BACKGROUND_PAGE) ({ tune.open = true }) else null,"))
        // One row in both builds, the same title, mark and tour stop: the search and the links to it are as they were.
        assertEquals(1, Regex("""settingRow\(R\.string\.player_background_style\)""").findAll(theme).count())
        assertTrue(theme.contains("modifier = Modifier.tourTarget(Tour.SETTING_PLAYER_BACKGROUND).settingRow(R.string.player_background_style),"))
        assertTrue(theme.contains("AnimatedVisibility(playerBackground == PlayerBackgroundStyle.LIVING && Unreleased.LIVING_BACKGROUND && !Unreleased.BACKGROUND_PAGE) {"))
        // The row's tap opens what it is given in place of the list, and the list without.
        val preference = File("src/main/java/com/dd3boh/outertune/ui/component/Preference.kt").readText()
        assertTrue(preference.contains("onClick = opensInstead ?: { showDialog = true },"))
        assertTrue(preference.contains("opensInstead = opensInstead,"))
        // The Saver line stays the row's own, in both builds.
        assertTrue(theme.contains("MeaningLine(stringResource(R.string.battery_saver_background_note, drawnName))"))
    }

    @Test
    fun `the activity draws the page from the tuner's door, kept through a turn, and the tuner without the flag`() {
        val main = read("MainActivity.kt")
        assertTrue(main.contains("if (Unreleased.BACKGROUND_PAGE) BackgroundPageHost(livingTune) else LivingTuneHost(livingTune)"))
        assertTrue(main.contains("val livingTune = rememberSaveable(saver = LivingTuneDoor.Saver) { LivingTuneDoor() }"))
        assertEquals("if (door.open) BackgroundPage(onClose = { door.open = false })", bodyOf(page, "fun BackgroundPageHost(door: LivingTuneDoor) {").trim())
        // Full screen over everything, as the tuner, and Back closes it.
        assertTrue(page.contains("onDismissRequest = onClose,"))
        assertTrue(page.contains("properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),"))
        assertTrue(page.contains("TuneRoundButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), pane, onClose)"))
        // Nothing to type on it: never the keyboard's window, and above it, so the keyboard the search of Settings had open
        // never comes up over it (seen on the emulator, 20 Dec 2026, for a second as a result opened it). Not the soft
        // input mode, which Compose's Dialog sets again at each update of its parameters (DialogWrapper.updateParameters).
        assertTrue(page.contains("window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)"))
        assertFalse(page.contains("setSoftInputMode("))
    }

    @Test
    fun `every style the row offers is on the page, one call each, and a tap is the setting itself`() {
        // The same list as the row's: Blur from Android 12, Living blur where the build has it.
        assertTrue(theme.contains("val availableBackgroundStyles = offeredBackgroundStyles()"))
        assertTrue(page.contains("val offered = remember { offeredBackgroundStyles() }"))
        assertTrue(page.contains("val (style, onStyle) = rememberEnumPreference(PlayerBackgroundStyleKey, DEFAULT_PLAYER_BACKGROUND)"))
        assertTrue(page.contains("styles = { BackgroundStyles(style, offered, look, smallest, onStyle) },"))
        val choices = bodyOf(page, "private fun BackgroundStyles(")
        val names = mapOf(
            PlayerBackgroundStyle.FOLLOW_THEME to "player_background_default",
            PlayerBackgroundStyle.GRADIENT to "player_background_gradient",
            PlayerBackgroundStyle.BLUR to "player_background_blur",
            PlayerBackgroundStyle.LIVING to "player_background_living",
        )
        assertEquals(PlayerBackgroundStyle.entries.toSet(), names.keys)
        for ((style, name) in names) {
            val call = choices.substringAfter("title = R.string.$name,").substringBefore(") { picture(")
            assertTrue("$style: ${choices.length}", choices.contains("title = R.string.$name,"))
            assertTrue(call, call.contains("selected = chosen == PlayerBackgroundStyle.$style,"))
            assertTrue(call, call.contains("onClick = { onChoose(PlayerBackgroundStyle.$style) },"))
            assertTrue(call, call.contains("modifier = Modifier.weight(1f).settingRow(R.string.$name),"))
            assertTrue(choices.contains(") { picture(PlayerBackgroundStyle.$style) }"))
        }
        assertTrue(choices.contains("if (PlayerBackgroundStyle.BLUR in offered) BackgroundStyleChoice("))
        assertTrue(choices.contains("if (PlayerBackgroundStyle.LIVING in offered) BackgroundStyleChoice("))
        // A radio button each, in one group, for TalkBack.
        assertTrue(choices.contains(".selectableGroup()"))
        assertTrue(bodyOf(page, "private fun BackgroundStyleChoice(").contains(".selectable(selected = selected, role = Role.RadioButton, onClick = onClick)"))
    }

    @Test
    fun `Living blur's own three are on the page while it is chosen, above the styles, and Reset is theirs`() {
        for (key in listOf("LivingStrengthKey", "LivingSmoothingKey", "LivingColoursKey")) {
            assertTrue(key, page.contains("rememberPreference($key") || page.contains("rememberEnumPreference($key"))
        }
        assertTrue(page.contains("val ownSettings = style == PlayerBackgroundStyle.LIVING"))
        assertTrue(page.contains("LivingBlurOwn(sideBySide, colours, onColours, strength, onStrength, smoothing, onSmoothing)"))
        val own = bodyOf(page, "private fun LivingBlurOwn(")
        assertTrue(own.contains("title = R.string.player_living_colours,"))
        assertTrue(own.contains("modifier = Modifier.settingRow(R.string.player_living_colours),"))
        for (name in listOf("living_tune_strength", "living_tune_smoothing")) {
            assertTrue(name, own.contains("PageSlider(title = R.string.$name,"))
            assertTrue(name, own.contains("settingRow(R.string.$name))"))
        }
        // A slider's mark, which a long press copies the link from, is on its name and value, never on the slider: a finger
        // held still on it before a drag would have copied the link and lost the drag.
        val slider = bodyOf(page, "private fun PageSlider(")
        assertTrue(slider, slider.contains("Column(place) {"))
        assertTrue(slider, slider.contains("Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(top = 4.dp)) {"))
        assertTrue(slider, slider.contains("Slider(value = value, onValueChange = onChange, valueRange = 0f..1f, modifier = Modifier.semantics { contentDescription = name })"))
        // Reset puts back the three alone, never the style, and is there while they are.
        assertTrue(page.contains("onStrength(LivingField.DEFAULT_STRENGTH)") && page.contains("onSmoothing(LivingField.DEFAULT_SMOOTHING)") && page.contains("onColours(LivingColours.MAIN)"))
        assertTrue(page.contains("androidx.compose.animation.AnimatedVisibility(visible = ownSettings, enter = fadeIn(), exit = fadeOut()) {\n                        PageReset(pane, reset)"))
        val reset = page.substringAfter("val reset = {").substringBefore("\n        }")
        assertFalse(reset, reset.contains("onStyle"))
        // In the bar: the style's own settings, scrolled where it is too short, over the styles, over the play row, so the
        // styles and the play row never move as a style's settings come and go.
        val bar = bodyOf(page, "private fun PageBar(")
        val scroll = bar.indexOf(".weight(1f, fill = false)\n                .verticalScroll(rememberScrollState())")
        val styles = bar.indexOf("{ styles() }")
        val play = bar.indexOf("content = play)")
        assertTrue(bar, scroll in 0 until styles && styles < play)
        assertEquals("one scroll in the bar, the settings'", 1, Regex("verticalScroll").findAll(bar).count())
        assertTrue(page.contains("enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),"))
        assertTrue(page.contains("exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),"))
    }

    @Test
    fun `it says why Living blur is not drawn or stands still, as Look and feel did`() {
        val own = bodyOf(page, "private fun LivingBlurOwn(")
        assertTrue(own.contains("BatteryUse.playerBackground(PlayerBackgroundStyle.LIVING, LocalBatteryMode.current, DEFAULT_PLAYER_BACKGROUND)"))
        assertTrue(own.contains("MeaningLine(stringResource(R.string.battery_saver_background_note, drawnName))"))
        assertTrue(Regex("""Animations\.offInSystem -> R\.string\.living_blur_still_animations\s*Animations\.off -> R\.string\.living_blur_still_in_look_and_feel""").containsMatchIn(own))
        // The one new line: Look and feel's says "at the top of this page", which the page is not. Held from translators
        // with the flag, its French beside it.
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        for (text in listOf(english, french)) {
            assertTrue(text.contains("<string name=\"living_blur_still_in_look_and_feel\" translatable=\"false\">"))
        }
        assertTrue(english.contains(">Stands still while \\\"Animations\\\" is off in Look and feel.</string>"))
        assertTrue(french.contains(">Reste immobile tant que le réglage « Animations » est désactivé dans Apparence.</string>"))
    }

    @Test
    fun `every style is drawn with the player's own numbers, and Blur as the Gradient on a tablet as the player has it`() {
        val player = read("ui/player/Player.kt")
        for (line in listOf(
            "val glassT = if (liquidGlass) glassIntensity.coerceIn(0f, 1f) else 0f",
            "val stockOverlayAlpha = if (useDarkTheme) 0.4f else 0.55f",
            "lerp(stockOverlayAlpha, 0f, glassT)",
            "val artworkAlpha = lerp(1f, 0.5f, glassT)",
            "val gradientAlpha = lerp(0.8f, 0.4f, glassT)",
            "val blurRadius = lerp(if (useDarkTheme) 150f else 100f, 100f, glassT).dp",
            "val sigma = with(LocalDensity.current) { blurRadius.toPx() } * 0.57735f + 0.5f",
            "rememberPreference(PlayerGlassIntensityKey, defaultValue = 1f)",
            "rememberPreference(PlayerLiquidGlassKey, defaultValue = false)",
            "MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation)",
            "Brush.verticalGradient(",
            "contentScale = ContentScale.FillBounds,",
        )) {
            assertTrue("Player.kt no longer has: $line", player.contains(line))
            assertTrue("BackgroundPage.kt no longer draws as the player does: $line", page.contains(line))
        }
        assertTrue(player.contains("val effectivePlayerBackground = if (chosenPlayerBackground == PlayerBackgroundStyle.BLUR && LocalConfiguration.current.smallestScreenWidthDp >= 600) {"))
        assertEquals(PlayerBackgroundStyle.GRADIENT, drawnOnPage(PlayerBackgroundStyle.BLUR, 600))
        assertEquals(PlayerBackgroundStyle.BLUR, drawnOnPage(PlayerBackgroundStyle.BLUR, 411))
        for (style in PlayerBackgroundStyle.entries - PlayerBackgroundStyle.BLUR) assertEquals(style, drawnOnPage(style, 800))
        // Behind the page the chosen one, Living blur moving with the music; the round ones from the same look, still.
        assertTrue(page.contains("Crossfade(targetState = drawnOnPage(style, smallest), animationSpec = tween(STYLE_FADE_MS), label = \"background style\") { shown ->"))
        assertTrue(page.contains("BackgroundPicture(shown, look, moving = true, playing = isPlaying, modifier = Modifier.fillMaxSize())"))
        assertTrue(page.contains("BackgroundPicture(drawnOnPage(style, smallestScreenWidthDp), look, moving = false, playing = false, modifier = Modifier.fillMaxSize())"))
        val picture = bodyOf(page, "private fun BackgroundPicture(")
        assertTrue(picture, picture.contains("tap = if (moving) playerConnection?.service?.levelTap else null,"))
        assertTrue(picture, picture.contains("playing = moving && playing,"))
        assertTrue(picture, picture.contains("if (style != PlayerBackgroundStyle.FOLLOW_THEME) Box(Modifier.fillMaxSize().background(look.overlay))"))
    }

    @Test
    fun `the panes are the tuner's, glass only where the player has it and nothing recorded for glass not drawn`() {
        assertTrue(page.contains("val liquidGlassOn by rememberPreference(PlayerLiquidGlassKey, defaultValue = false)"))
        assertTrue(page.contains("val liquidGlass = liquidGlassOn && !LocalGlassPlain.current"))
        assertTrue(page.contains("if (still || !liquidGlass) Modifier else Modifier.layerBackdrop(backdrop)"))
        assertTrue(page.contains("else Pane(spec, MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f), glass = false)"))
        // On its side, the cover beside the bar and Living blur's sliders side by side, by one decision.
        assertTrue(page.contains("val sideBySide = with(LocalLandscape.current) { TunePlan.sideBySide(windowWidth, windowHeight) }"))
        assertTrue(page.contains("TuneScreen(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), sideBySide) {"))
        // The sample's refresh button lives on, on the cover: another song to tune by.
        assertTrue(page.contains("Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.player_living_sample_play)"))
        assertTrue(Regex("""playSongToTuneBy\(context, database, playerConnection, queueTitle\)""").findAll(page).count() == 2)
    }

    @Test
    fun `a search result or a link to a setting of the page opens the page, and one anywhere else closes it`() {
        assertEquals("settings/appearance/background", Tour.ROUTE_BACKGROUND_PAGE)
        val door = LivingTuneDoor()
        assertEquals(Unreleased.BACKGROUND_PAGE, door.takeJump(Tour.ROUTE_BACKGROUND_PAGE))
        assertEquals(Unreleased.BACKGROUND_PAGE, door.open)
        assertFalse(door.takeJump(Tour.ROUTE_LOOK_AND_FEEL))
        assertFalse(door.open)
        // Without the flag the door is the tuner's alone, and a jump leaves it as it is.
        if (!Unreleased.BACKGROUND_PAGE) {
            door.open = true
            door.takeJump(Tour.ROUTE_LOOK_AND_FEEL)
            assertTrue(door.open)
        }
        assertEquals(Unreleased.BACKGROUND_PAGE, isBackgroundPage(Tour.ROUTE_BACKGROUND_PAGE))
        assertFalse(isBackgroundPage(Tour.ROUTE_LOOK_AND_FEEL))
        val jump = read("ui/screens/settings/SettingJump.kt")
        assertTrue(jump.contains("if (!backgroundPage.takeJump(jump.route) && navController.currentDestination?.route != jump.route) {"))
        assertTrue(jump.contains("val backgroundPage = LocalLivingTune.current"))
        val open = read("ui/screens/settings/SettingLinks.kt").substringAfter("fun open(").substringBefore("\n    }")
        assertTrue(open, open.contains("if (entry != null && (isBackgroundPage(entry.route) || navController.graph.findNode(entry.route) != null)) {"))
        if (!Unreleased.BACKGROUND_PAGE) return
        // A link to one of its settings: the page's route, the setting's mark, and Living blur's while another style is chosen.
        val smoothing = (SettingLinks.target("https://intertune.app/s/settings/living-blur-smoothing", today) as SettingLinkTarget.Setting).entry
        assertEquals(Tour.ROUTE_BACKGROUND_PAGE, smoothing.route)
        assertEquals(Jump(settingMark(R.string.living_tune_smoothing), Tour.ROUTE_BACKGROUND_PAGE, instead = settingMark(R.string.player_background_living)), smoothing.jump())
        val gradient = (SettingLinks.target("intertune://settings/background-gradient", today) as SettingLinkTarget.Setting).entry
        assertEquals(Jump(settingMark(R.string.player_background_gradient), Tour.ROUTE_BACKGROUND_PAGE), gradient.jump())
        // The old links still lead where they led: the style's row in Look and feel, the glass's rows.
        for ((id, title) in listOf("player-background" to R.string.player_background_style, "liquid-glass" to R.string.player_liquid_glass, "glass-intensity" to R.string.player_glass_intensity)) {
            val entry = (SettingLinks.target("intertune://settings/$id", today) as SettingLinkTarget.Setting).entry
            assertEquals(id, Tour.ROUTE_LOOK_AND_FEEL, entry.route)
            assertEquals(id, title, entry.title)
        }
    }

    @Test
    fun `the search finds the page's settings under Look and feel, the style's row by its old words`() {
        val (home, further) = settingsPlace(Tour.ROUTE_BACKGROUND_PAGE)
        assertEquals(Tour.ROUTE_LOOK_AND_FEEL, home?.route)
        assertEquals(R.string.player_background_style, further)
        val onPage = SETTINGS_INDEX.filter { it.route == Tour.ROUTE_BACKGROUND_PAGE }
        assertEquals(
            listOf(
                R.string.player_background_default, R.string.player_background_gradient, R.string.player_background_blur,
                R.string.player_background_living, R.string.player_living_colours, R.string.living_tune_strength,
                R.string.living_tune_smoothing,
            ),
            onPage.map { it.title },
        )
        assertTrue(onPage.all { it.there == Unreleased.BACKGROUND_PAGE })
        // Living blur's own hang from it, and are found by the names their rows had in Look and feel.
        for ((title, old) in listOf(
            R.string.player_living_colours to null,
            R.string.living_tune_strength to R.string.player_living_strength,
            R.string.living_tune_smoothing to R.string.player_living_smoothing,
        )) {
            val entry = onPage.single { it.title == title }
            assertEquals(R.string.player_background_living, entry.under)
            if (old != null) assertTrue(entry.words.contains(old))
        }
        val style = SETTINGS_INDEX.single { it.title == R.string.player_background_style }
        assertEquals(Tour.ROUTE_LOOK_AND_FEEL, style.route)
        assertTrue(style.words.contains(R.string.living_tune_open))
        // With the page the old rows' names find the page's three, without it the style's row.
        for (old in listOf(R.string.player_living_colours, R.string.player_living_strength, R.string.player_living_smoothing)) {
            assertEquals(!Unreleased.BACKGROUND_PAGE, style.words.contains(old))
        }
    }
}
