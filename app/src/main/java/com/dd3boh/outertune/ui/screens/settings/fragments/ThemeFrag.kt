/*
 * Copyright (C) 2025 OuterTune Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwipeLeft
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.DEFAULT_PLAYER_BACKGROUND
import com.dd3boh.outertune.constants.DarkMode
import com.dd3boh.outertune.constants.DarkModeKey
import com.dd3boh.outertune.constants.DynamicThemeKey
import com.dd3boh.outertune.constants.HighContrastKey
import com.dd3boh.outertune.constants.PlayerLiquidGlassKey
import com.dd3boh.outertune.constants.PlayerBackgroundStyle
import com.dd3boh.outertune.constants.PlayerBackgroundStyleKey
import com.dd3boh.outertune.constants.LivingColours
import com.dd3boh.outertune.constants.LivingColoursKey
import com.dd3boh.outertune.constants.LivingSmoothingKey
import com.dd3boh.outertune.constants.LivingStrengthKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.player.LivingField
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.constants.AnimationsKey
import com.dd3boh.outertune.constants.BackAnimationsKey
import com.dd3boh.outertune.constants.PureBlackKey
import com.dd3boh.outertune.constants.PlayerGlassIntensityKey
import com.dd3boh.outertune.constants.GlassLayoutPlainKey
import com.dd3boh.outertune.ui.component.EnumListPreference
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.component.floatingGlass
import com.dd3boh.outertune.ui.utils.LocalGlassStill
import com.dd3boh.outertune.ui.dialog.InfoLabel
import com.dd3boh.outertune.ui.component.topBarSurfaceColor
import com.dd3boh.outertune.ui.utils.GlassSpec
import com.dd3boh.outertune.ui.utils.LocalAppBackdrop
import com.dd3boh.outertune.ui.utils.LocalAppBackdropAvailable
import com.dd3boh.outertune.ui.utils.LocalGlassPlain
import com.dd3boh.outertune.ui.utils.plainPanel
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.ui.screens.settings.MeaningLine
import com.dd3boh.outertune.LocalBatteryMode
import com.dd3boh.outertune.ui.utils.Animations
import com.dd3boh.outertune.playback.BatteryUse
import kotlin.math.roundToInt

@Composable
fun ColumnScope.ThemeAppFrag() {
    val (darkMode, onDarkModeChange) = rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val (dynamicTheme, onDynamicThemeChange) = rememberPreference(DynamicThemeKey, defaultValue = true)
    val (highContrastCompat, onHccChange) = rememberPreference(HighContrastKey, defaultValue = false)

    val (pureBlack, onPureBlackChange) = rememberPreference(PureBlackKey, defaultValue = false)
    val (animations, onAnimationsChange) = rememberPreference(AnimationsKey, defaultValue = Animations.SWITCH_DEFAULT)
    val (backAnimations, onBackAnimationsChange) = rememberPreference(BackAnimationsKey, defaultValue = true)

    // Every animation of the app, one rule with Android's own Remove animations (Animations).
    // While that one is on it holds this off: greyed, shown off, and what was set is kept for
    // after, as Battery use on Saver holds the rows it sets.
    if (Unreleased.ANIMATIONS_SWITCH) {
        val heldOff = Animations.offInSystem
        SwitchPreference(
            modifier = Modifier.tourTarget(Tour.SETTING_ANIMATIONS).settingRow(R.string.animations_title),
            title = { Text(stringResource(R.string.animations_title)) },
            description = stringResource(R.string.animations_description),
            icon = { Icon(Icons.Rounded.Animation, null) },
            checked = animations && !heldOff,
            isEnabled = !heldOff,
            onCheckedChange = onAnimationsChange
        )
        if (heldOff) InfoLabel(stringResource(R.string.animations_held_note))
    }

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.back_animations),
        title = { Text(stringResource(R.string.back_animations)) },
        icon = { Icon(Icons.Rounded.SwipeLeft, null) },
        checked = backAnimations,
        onCheckedChange = onBackAnimationsChange
    )

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.enable_dynamic_theme),
        title = { Text(stringResource(R.string.enable_dynamic_theme)) },
        icon = { Icon(Icons.Rounded.Palette, null) },
        checked = dynamicTheme,
        onCheckedChange = onDynamicThemeChange
    )
    AnimatedVisibility(!dynamicTheme) {
        SwitchPreference(
            modifier = Modifier.settingRow(R.string.high_contrast),
            title = { Text(stringResource(R.string.high_contrast)) },
            description = stringResource(R.string.high_contrast_description),
            icon = { Icon(Icons.Rounded.Contrast, null) },
            checked = highContrastCompat,
            onCheckedChange = onHccChange
        )
    }
    // Battery use on Saver shows the dark theme in pure black, as Android's own battery saver does
    // (BatteryUse.darkTheme): both rows are greyed and show it, and keep what was set for after.
    val held = saverHolds()
    EnumListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_DARK_THEME).settingRow(R.string.dark_theme),
        title = { Text(stringResource(R.string.dark_theme)) },
        icon = { Icon(Icons.Rounded.DarkMode, null) },
        selectedValue = if (held) DarkMode.ON else darkMode,
        isEnabled = !held,
        onValueSelected = onDarkModeChange,
        valueText = {
            when (it) {
                DarkMode.ON -> stringResource(R.string.dark_theme_on)
                DarkMode.OFF -> stringResource(R.string.dark_theme_off)
                DarkMode.AUTO -> stringResource(R.string.dark_theme_follow_system)
            }
        }
    )
    if (held) SaverHoldsLabel()
    SwitchPreference(
        modifier = Modifier.settingRow(R.string.pure_black),
        title = { Text(stringResource(R.string.pure_black)) },
        icon = { Icon(Icons.Rounded.Contrast, null) },
        checked = BatteryUse.pureBlack(pureBlack, LocalBatteryMode.current),
        isEnabled = !held,
        onCheckedChange = onPureBlackChange
    )
    if (held) SaverHoldsLabel()
}


@Composable
fun ColumnScope.ThemePlayerFrag() {
    val (playerBackground, onPlayerBackgroundChange) = rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        defaultValue = DEFAULT_PLAYER_BACKGROUND
    )
    val availableBackgroundStyles = offeredBackgroundStyles()
    val (glassIntensity, onGlassIntensityChange) = rememberPreference(
        PlayerGlassIntensityKey,
        defaultValue = 1f
    )
    val (liquidGlass, onChromaticShockChange) = rememberPreference(
        PlayerLiquidGlassKey,
        defaultValue = false
    )

    // Battery use on Saver draws the default background in place of Living blur, and the choice
    // stays as it is: the line under the row says so.
    val drawn = BatteryUse.playerBackground(playerBackground, LocalBatteryMode.current, DEFAULT_PLAYER_BACKGROUND)
    val drawnName = when (drawn) {
        PlayerBackgroundStyle.GRADIENT -> stringResource(R.string.player_background_gradient)
        else -> stringResource(R.string.player_background_blur)
    }

    // The whole-screen tuner (Unreleased.LIVING_TUNE), opened from the pencil on the sample. The activity keeps it
    // open and draws it (LivingTuneHost): turning the phone moves this page into Settings' two panes and back. With
    // Unreleased.BACKGROUND_PAGE it is the page of every style (BackgroundPageHost), which the row itself opens.
    val tune = LocalLivingTune.current

    EnumListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_PLAYER_BACKGROUND).settingRow(R.string.player_background_style),
        title = { Text(stringResource(R.string.player_background_style)) },
        icon = { Icon(Icons.Rounded.BlurOn, null) },
        content = if (drawn != playerBackground) {
            @Composable { MeaningLine(stringResource(R.string.battery_saver_background_note, drawnName)) }
        } else null,
        selectedValue = playerBackground,
        onValueSelected = onPlayerBackgroundChange,
        valueText = {
            when (it) {
                PlayerBackgroundStyle.FOLLOW_THEME -> stringResource(R.string.player_background_default)
                PlayerBackgroundStyle.GRADIENT -> stringResource(R.string.player_background_gradient)
                PlayerBackgroundStyle.BLUR -> stringResource(R.string.player_background_blur)
                PlayerBackgroundStyle.LIVING -> stringResource(R.string.player_background_living)
            }
        },
        values = availableBackgroundStyles,
        // Every style and its settings on a page of their own, in place of the list (Ti-Die's idea, his pick of
        // 21 Nov 2026): no sample under the row then, the page shows each style whole.
        opensInstead = if (Unreleased.BACKGROUND_PAGE) ({ tune.open = true }) else null,
    )

    // Only there with the style it belongs to, and right under it. Shown through the same reveal
    // the glass slider further down uses. The sample draws what is set; the three are set in the
    // whole-screen tuner alone since its rows here went (his ask of 27 Nov 2026: "everything
    // happens in the fullscreen thing").
    val livingStrength by rememberPreference(LivingStrengthKey, defaultValue = LivingField.DEFAULT_STRENGTH)
    val livingSmoothing by rememberPreference(LivingSmoothingKey, defaultValue = LivingField.DEFAULT_SMOOTHING)
    val livingColours by rememberEnumPreference(LivingColoursKey, defaultValue = LivingColours.MAIN)
    AnimatedVisibility(playerBackground == PlayerBackgroundStyle.LIVING && Unreleased.LIVING_BACKGROUND && !Unreleased.BACKGROUND_PAGE) {
        Column {
            LivingBlurSample(
                strength = livingStrength,
                smoothing = livingSmoothing,
                colours = livingColours,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp),
                paused = tune.open,
                // The one way to the three: a pencil with "Edit" in the sample's top end corner, which keeps
                // its words clear of it (Ti-Die's layout of 28 Nov 2026, in place of a wide "Tune on the
                // whole screen" button under the sample; the search still finds the style by those words).
                onEdit = if (Unreleased.LIVING_TUNE) ({ tune.open = true }) else null,
            )
            // With animations off it stands still, here and in the player: said, with the switch
            // that does it, so that the sample and the tuner are not taken for broken (#49).
            // Android's own is named first, as the Animations switch at the top cannot undo it.
            val stillBecause = when {
                Animations.offInSystem -> R.string.living_blur_still_animations
                Animations.off -> R.string.living_blur_still_switch
                else -> null
            }
            if (stillBecause != null) {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                    MeaningLine(stringResource(stillBecause))
                }
            }
        }
    }

    // Glass has nothing to act on when the background follows the theme: there is no artwork blur
    // and no gradient to make translucent.
    val glassApplies = playerBackground != PlayerBackgroundStyle.FOLLOW_THEME

    // One switch, not two. There used to be a separate "glass player background" that only
    // recoloured the now playing screen, and having two settings both called glass sharing one
    // intensity slider is what made people turn the slider to 0 looking for more glass.
    //
    // The refraction half needs API 33 for RuntimeShader; the background half does not, so below
    // 33 this still does something and the description says which half you get.
    SwitchPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_LIQUID_GLASS).settingRow(R.string.player_liquid_glass),
        title = { Text(stringResource(R.string.player_liquid_glass)) },
        description = stringResource(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                R.string.player_liquid_glass_description
            else
                R.string.player_liquid_glass_description_legacy
        ),
        icon = { Icon(Icons.Rounded.AutoAwesome, null) },
        checked = liquidGlass,
        onCheckedChange = onChromaticShockChange
    )
    // Battery use on Saver keeps the glass where it is and draws it still (BatteryUse.glassStill).
    if (liquidGlass && BatteryUse.glassStill(LocalBatteryMode.current)) InfoLabel(stringResource(R.string.battery_saver_glass_note))

    // Liquid glass's layout drawn without the glass (Unreleased.GLASS_LAYOUT_PLAIN): every panel where the glass has it,
    // drawn plain on any Android (GlassPlaces). Only while Liquid glass is on, the switch it hangs from; what was set is
    // kept while it is hidden.
    if (Unreleased.GLASS_LAYOUT_PLAIN) {
        val (glassPlain, onGlassPlainChange) = rememberPreference(GlassLayoutPlainKey, defaultValue = false)
        AnimatedVisibility(liquidGlass) {
            SwitchPreference(
                modifier = Modifier.settingRow(R.string.glass_plain),
                title = { Text(stringResource(R.string.glass_plain)) },
                description = stringResource(R.string.glass_plain_description),
                icon = { Icon(Icons.Rounded.BlurOff, null) },
                checked = glassPlain,
                onCheckedChange = onGlassPlainChange
            )
        }
    }

    // No "Group the player buttons" switch since 0.13 (his ask of 21 and 27 Nov 2026): with Liquid
    // glass on, the player's buttons always share one glass bar, as they did by default.

    // Below Android 13 the app draws no floating glass at all, so a sample there would stay flat
    // whatever the switch and the slider said. There is none, and the slider, which still changes
    // the now playing screen, says why. Drawn without the glass, the look needs no glass, so the
    // sample is there on any Android (LocalGlassPlain).
    val noSampleBecause = when {
        LocalAppBackdropAvailable.current -> null
        LocalGlassPlain.current -> null
        else -> R.string.player_glass_preview_needs_13
    }

    // Shown rather than described, right above the slider that changes it. Always drawn where the
    // app can draw glass, so turning Liquid glass off shows the flat look that comes back.
    if (noSampleBecause == null) {
        GlassSample(
            intensity = glassIntensity,
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp)
        )
    }

    // The intensity slider stays hidden rather than dimmed: a greyed out slider still looks
    // draggable, and this one already has history of people misreading what it belongs to.
    // One reveal rather than two consecutive `if` blocks, which popped content into existence in a
    // single frame directly under the switch that was just tapped. ThemeAppFrag above already
    // animates its equivalent, so the file disagreed with itself. ColumnScope defaults, to match.
    AnimatedVisibility(liquidGlass) {
        // Required: AnimatedVisibility takes one child, and this holds two.
        Column {
            // Below BOTH toggles, not nested under the first. It drives both, and while it sat
            // under the vivid-background switch people read it as belonging to that alone and
            // turned it down looking for more glass, which does the opposite.
            PreferenceEntry(
                modifier = Modifier.settingRow(R.string.player_glass_intensity),
                title = { Text(stringResource(R.string.player_glass_intensity)) },
                content = noSampleBecause?.let { reason ->
                    @Composable {
                        Text(
                            text = stringResource(reason),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                },
                icon = { Icon(Icons.Rounded.Tune, null) },
                // A label for the slider underneath, not a button.
                onClick = null
            )
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                Text(
                    text = stringResource(
                        R.string.player_glass_intensity_value,
                        (glassIntensity * 100).roundToInt()
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Slider(
                    value = glassIntensity,
                    onValueChange = onGlassIntensityChange,
                    valueRange = 0f..1f
                )
            }
        }
    }
}

/**
 * The player background styles this phone and this build offer: Blur from Android 12, Living blur where the build has it.
 * The row's list of choices and the page of every style (BackgroundPage) offer the same.
 */
internal fun offeredBackgroundStyles(): List<PlayerBackgroundStyle> = PlayerBackgroundStyle.entries.filter {
    when (it) {
        PlayerBackgroundStyle.BLUR -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        PlayerBackgroundStyle.LIVING -> Unreleased.LIVING_BACKGROUND
        else -> true
    }
}

/**
 * A strip of made-up artwork with controls floating on it, drawn as the app draws its floating
 * controls right now: glass at the current intensity when glass is on, the flat surfaces when it
 * is off, and those with the player's buttons' bar as a plain panel when it is drawn without the
 * glass. The slider means "how much glass", and people have read it backwards before, so it is
 * worth letting them see which way it goes.
 *
 * Two rows. The player's five buttons, inside one glass bar as the player has them with glass, each
 * on its own flat circle without. And under them a button, an icon button and a seek bar, which are
 * the other shapes glass comes in: a tinted pill, a plain circle, a long thin track.
 *
 * For looking at only. Nothing in it takes a touch, so a drag that starts on it still scrolls the
 * page, and accessibility services skip it rather than announce a Play button that does nothing.
 *
 * It cannot use the app's or the screen's backdrop, since it sits inside both (see TopBarGlass.kt),
 * so it records one of its own from just this strip. The controls are beside that recording, not
 * in it, so nothing reads a layer it is part of. Kept small because blur costs by area: one short
 * strip recorded once, and a handful of small shapes blurring only what is under them.
 */
@Composable
private fun GlassSample(intensity: Float, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // The app's own test for glass, so the sample is flat wherever the floating controls are.
    val glassOn = LocalAppBackdrop.current != null
    // Drawn without the glass (LocalGlassPlain): flat too, but the player's buttons keep their bar, a plain panel.
    val plain = LocalGlassPlain.current
    val backdrop = rememberLayerBackdrop()
    // Still while Battery use is on Saver, as the app draws it then (LocalGlassStill).
    val glass = if (glassOn) GlassSpec(backdrop, intensity.coerceIn(0f, 1f), still = LocalGlassStill.current) else null
    val flat = topBarSurfaceColor()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(124.dp)
            .clip(RoundedCornerShape(16.dp))
            .clearAndSetSemantics { }
    ) {
        Canvas(
            Modifier
                .matchParentSize()
                .then(if (glass != null && !glass.still) Modifier.layerBackdrop(backdrop) else Modifier)
        ) {
            // The theme's own colours, so it matches whatever the app is wearing.
            drawRect(
                Brush.linearGradient(
                    listOf(colors.primary, colors.tertiary, colors.secondary),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
            )
            // Hard edges and stripes, because that is where glass shows: a smooth gradient looks
            // the same through any amount of blur or bend. The stripes are just wide enough to
            // survive the lightest blur, so they show through at high intensity and melt away at
            // low, which is the difference the slider makes.
            val h = size.height
            drawCircle(colors.tertiaryContainer, radius = h * 0.5f, center = Offset(size.width * 0.12f, h * 0.1f))
            drawCircle(colors.primaryContainer, radius = h * 0.42f, center = Offset(size.width * 0.52f, h * 1.02f))
            drawCircle(colors.secondaryContainer, radius = h * 0.34f, center = Offset(size.width * 0.84f, h * 0.2f))
            val stripe = colors.onPrimary.copy(alpha = 0.3f)
            val gap = 18.dp.toPx()
            var x = -h
            while (x < size.width) {
                drawLine(stripe, Offset(x, h), Offset(x + h, 0f), strokeWidth = 3.dp.toPx())
                x += gap
            }
        }

        Column(
            verticalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            // The player's own five buttons, in one glass bar where there is glass, each on its own without.
            val buttons = listOf(Icons.Rounded.Shuffle, Icons.Rounded.SkipPrevious, Icons.Rounded.PlayArrow, Icons.Rounded.SkipNext, Icons.Rounded.Repeat)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .then(
                        if (glass != null) Modifier.floatingGlass(glass, CircleShape)
                        else if (plain) Modifier.plainPanel(CircleShape)
                        else Modifier
                    )
                    .padding(horizontal = 6.dp)
            ) {
                buttons.forEach { icon ->
                    val play = icon == Icons.Rounded.PlayArrow
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(if (play) 38.dp else 36.dp)
                            .then(
                                when {
                                    // Play is the filled one in the player too, glass or not.
                                    play -> Modifier.background(colors.primaryContainer, CircleShape)
                                    glass != null || plain -> Modifier
                                    else -> Modifier.background(flat, CircleShape)
                                }
                            )
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (play) colors.onPrimaryContainer else colors.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // A button, made as the floating buttons are: their own colour over the glass.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(40.dp)
                        .then(
                            if (glass != null) Modifier.floatingGlass(glass, CircleShape, glass.buttonTint())
                            else Modifier.background(colors.primaryContainer, CircleShape)
                        )
                        .padding(start = 12.dp, end = 16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.play),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onPrimaryContainer,
                        maxLines = 1
                    )
                }

                // An icon button, made as the top bar's back circle is.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .then(
                            if (glass != null) Modifier.floatingGlass(glass, CircleShape)
                            else Modifier.background(flat, CircleShape)
                        )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // A seek bar: the track made as the top bar's pills are, the played part filled in.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(20.dp)
                        .then(
                            if (glass != null) Modifier.floatingGlass(glass, CircleShape)
                            else Modifier.background(flat, CircleShape)
                        )
                        .padding(6.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.45f)
                            .background(colors.primary, CircleShape)
                    )
                }
            }
        }
    }
}
