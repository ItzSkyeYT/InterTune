/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.toBitmap
import com.dd3boh.outertune.LocalBatteryMode
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.DEFAULT_PLAYER_BACKGROUND
import com.dd3boh.outertune.constants.DarkMode
import com.dd3boh.outertune.constants.DarkModeKey
import com.dd3boh.outertune.constants.LivingColours
import com.dd3boh.outertune.constants.LivingColoursKey
import com.dd3boh.outertune.constants.LivingSmoothingKey
import com.dd3boh.outertune.constants.LivingStrengthKey
import com.dd3boh.outertune.constants.PlayerBackgroundStyle
import com.dd3boh.outertune.constants.PlayerBackgroundStyleKey
import com.dd3boh.outertune.constants.PlayerGlassIntensityKey
import com.dd3boh.outertune.constants.PlayerHorizontalPadding
import com.dd3boh.outertune.constants.PlayerLiquidGlassKey
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.ui.player.LivingBackground
import com.dd3boh.outertune.ui.player.LivingField
import com.dd3boh.outertune.ui.screens.settings.MeaningLine
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.TourTargets
import com.dd3boh.outertune.ui.theme.extractGradientColors
import com.dd3boh.outertune.ui.utils.Animations
import com.dd3boh.outertune.ui.utils.CoverBlur
import com.dd3boh.outertune.ui.utils.GlassSpec
import com.dd3boh.outertune.ui.utils.LocalGlassPlain
import com.dd3boh.outertune.ui.utils.LocalGlassStill
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.SameTextSize
import com.dd3boh.outertune.ui.utils.shrinkToFit
import com.dd3boh.outertune.utils.coilCoroutine
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The player's background on one full-screen page, every style and its settings together (Unreleased.BACKGROUND_PAGE;
 * Ti-Die's idea, his pick of 21 Nov 2026). The whole-screen tuner (LivingBlurTune) grown to every style: the chosen style
 * behind the whole page, drawn as the player draws it; the cover and the song where the player has them; and one bar at
 * the bottom, glass with Liquid glass on and a plain panel without, which holds the chosen style's own settings, the
 * styles, each a round picture of itself from the song playing, and the play row. A tap on a style is the setting
 * itself, as the list of choices was, so the player has it at once.
 *
 * The style's own settings stand above the styles, and grow the bar upwards: the styles and the play row never move
 * under the finger, as a camera's modes stand over its shutter. The plan, with what was read and decided:
 * experiments/features/bg-page/DESIGN.md.
 *
 * Opened by Look and feel's Player background style row, by a search result or a link to one of its settings
 * (SettingJumpHost, Tour.ROUTE_BACKGROUND_PAGE), and kept open by the activity through a turn (LivingTuneDoor).
 */
@Composable
fun BackgroundPage(onClose: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val song by playerConnection.mediaMetadata.collectAsState()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    val (style, onStyle) = rememberEnumPreference(PlayerBackgroundStyleKey, DEFAULT_PLAYER_BACKGROUND)
    val (strength, onStrength) = rememberPreference(LivingStrengthKey, LivingField.DEFAULT_STRENGTH)
    val (smoothing, onSmoothing) = rememberPreference(LivingSmoothingKey, LivingField.DEFAULT_SMOOTHING)
    val (colours, onColours) = rememberEnumPreference(LivingColoursKey, LivingColours.MAIN)
    val glassIntensity by rememberPreference(PlayerGlassIntensityKey, defaultValue = 1f)
    // The panes are glass only where the player's are, and not while Liquid glass is drawn without the glass, as in the
    // tuner. The picture behind still takes its colours from the switch itself, as the player's does (BackgroundLook).
    val liquidGlassOn by rememberPreference(PlayerLiquidGlassKey, defaultValue = false)
    val liquidGlass = liquidGlassOn && !LocalGlassPlain.current
    val still = LocalGlassStill.current
    var barShown by rememberSaveable { mutableStateOf(true) }
    val queueTitle = stringResource(R.string.player_background_style)
    // The styles the row's list offered: Blur from Android 12, Living blur where the build has it.
    val offered = remember { offeredBackgroundStyles() }
    // Only Living blur has settings of its own.
    val ownSettings = style == PlayerBackgroundStyle.LIVING
    val look = rememberBackgroundLook(song, strength, smoothing, colours)

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Edge to edge, the bars' icons are this screen's to set.
        val view = LocalView.current
        val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        DisposableEffect(view, dark) {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                // Nothing to type here: the keyboard the search of Settings had open never comes up over the page. It
                // did, for half a second, as a result opened it (the emulator, 20 Dec 2026).
                val adjust = window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
                window.setSoftInputMode(adjust or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                    hide(WindowInsetsCompat.Type.ime())
                }
            }
            onDispose { }
        }
        // Drawn as a screen is, for whoever asks whether its rows are there to be pointed at (TourTargets.drawn).
        DisposableEffect(Unit) {
            TourTargets.screenArrived(Tour.ROUTE_BACKGROUND_PAGE)
            onDispose { TourTargets.screenLeft(Tour.ROUTE_BACKGROUND_PAGE) }
        }
        val backdrop = rememberLayerBackdrop()
        val spec = GlassSpec(backdrop, glassIntensity.coerceIn(0f, 1f), still = still)
        val pane = if (liquidGlass) Pane(spec, if (still) spec.stillFill() else spec.tint())
        // Without glass a plain back panel, nothing blurred and no rim, so what is on it stays readable.
        else Pane(spec, MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f), glass = false)
        val reset = {
            onStrength(LivingField.DEFAULT_STRENGTH)
            onSmoothing(LivingField.DEFAULT_SMOOTHING)
            onColours(LivingColours.MAIN)
        }
        val smallest = LocalConfiguration.current.smallestScreenWidthDp

        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(if (still || !liquidGlass) Modifier else Modifier.layerBackdrop(backdrop))) {
                // From one style into the next, as the player's own pictures fade into each other.
                Crossfade(targetState = drawnOnPage(style, smallest), animationSpec = tween(STYLE_FADE_MS), label = "background style") { shown ->
                    BackgroundPicture(shown, look, moving = true, playing = isPlaying, modifier = Modifier.fillMaxSize())
                }
            }

            // Wider than tall, a phone on its side: the cover beside the bar, and Living blur's two sliders side by side.
            val sideBySide = with(LocalLandscape.current) { TunePlan.sideBySide(windowWidth, windowHeight) }
            TuneScreen(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), sideBySide) {
                // The buttons' outer edges on the bar's, 12 dp in from the sides.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    TuneRoundButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), pane, onClose)
                    Spacer(Modifier.weight(1f))
                    // Reset is the chosen style's own settings back as they come: there while it has some. Never the style.
                    androidx.compose.animation.AnimatedVisibility(visible = ownSettings, enter = fadeIn(), exit = fadeOut()) {
                        PageReset(pane, reset)
                    }
                    Spacer(Modifier.width(8.dp))
                    TuneRoundButton(
                        if (barShown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        stringResource(if (barShown) R.string.living_tune_hide else R.string.living_tune_show),
                        pane,
                    ) { barShown = !barShown }
                }

                // The cover and the song, where and as the player has them, as big as the room the top row and the bar
                // leave (CoverAndSong), with the sample's refresh button on its corner: another song to tune by.
                CoverAndSong(
                    modifier = Modifier.padding(start = PlayerHorizontalPadding, top = 8.dp, end = PlayerHorizontalPadding, bottom = 16.dp),
                    song = { SongLines(song, style) },
                ) {
                    val artPx = with(LocalDensity.current) { 480.dp.roundToPx() }
                    Box {
                        AsyncImage(
                            model = song?.getThumbnailModel(artPx, artPx),
                            contentDescription = null,
                            modifier = Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(ThumbnailCornerRadius * 2))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                        )
                        FilledIconButton(
                            onClick = { scope.launch { playSongToTuneBy(context, database, playerConnection, queueTitle) } },
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = BUTTON_ON_PICTURE, contentColor = Color.White),
                            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(36.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.player_living_sample_play), modifier = Modifier.size(20.dp))
                        }
                    }
                }

                // The bar keeps its room while it is hidden, so the cover never moves.
                var barHeight by remember { mutableIntStateOf(0) }
                Box(Modifier.fillMaxWidth().heightIn(min = with(LocalDensity.current) { barHeight.toDp() })) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = barShown,
                        enter = fadeIn() + slideInVertically { it / 4 },
                        exit = fadeOut() + slideOutVertically { it / 4 },
                    ) {
                        PageBar(
                            pane,
                            onHeight = { barHeight = it },
                            settings = {
                                // The chosen style's own: in from the styles' side, so they stay where they are.
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = ownSettings,
                                    enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                                    exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
                                ) {
                                    Column(Modifier.padding(top = 16.dp)) {
                                        LivingBlurOwn(sideBySide, colours, onColours, strength, onStrength, smoothing, onSmoothing)
                                    }
                                }
                            },
                            styles = { BackgroundStyles(style, offered, look, smallest, onStyle) },
                        ) {
                            if (song != null) {
                                // The player's own three, in its order.
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    IconButton(enabled = canSkipPrevious, onClick = { playerConnection.loadQueueIfEmpty().seekToPrevious() }) {
                                        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.widget_previous))
                                    }
                                    FilledIconButton(onClick = { playerConnection.togglePlayPause() }, modifier = Modifier.size(56.dp)) {
                                        Icon(
                                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            stringResource(if (isPlaying) R.string.widget_pause else R.string.widget_play),
                                        )
                                    }
                                    IconButton(enabled = canSkipNext, onClick = { playerConnection.loadQueueIfEmpty().seekToNext() }) {
                                        Icon(Icons.Rounded.SkipNext, stringResource(R.string.widget_next))
                                    }
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = { scope.launch { playSongToTuneBy(context, database, playerConnection, queueTitle) } },
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                ) { Text(stringResource(R.string.player_living_sample_play)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The page while [door] is open, over whatever is on screen (Unreleased.BACKGROUND_PAGE; LivingTuneHost without it). */
@Composable
fun BackgroundPageHost(door: LivingTuneDoor) {
    if (door.open) BackgroundPage(onClose = { door.open = false })
}

/** Whether [route] is the background page's, which a search result and a link open over the window (SettingLinks.open). */
internal fun isBackgroundPage(route: String): Boolean = Unreleased.BACKGROUND_PAGE && route == Tour.ROUTE_BACKGROUND_PAGE

/**
 * The page's part of a jump to [route] (SettingJumpHost): open for a setting of its own, closed for one anywhere else, so
 * that the screen the jump opens is seen. True when the page is where the jump goes. Without Unreleased.BACKGROUND_PAGE
 * nothing: the tuner this door holds then stays as it is.
 */
internal fun LivingTuneDoor.takeJump(route: String): Boolean {
    if (!Unreleased.BACKGROUND_PAGE) return false
    open = route == Tour.ROUTE_BACKGROUND_PAGE
    return open
}

/** The style the player draws for [style] on this screen: Blur is the Gradient on a tablet, as Player.kt has it. */
internal fun drawnOnPage(style: PlayerBackgroundStyle, smallestScreenWidthDp: Int): PlayerBackgroundStyle =
    if (style == PlayerBackgroundStyle.BLUR && smallestScreenWidthDp >= 600) PlayerBackgroundStyle.GRADIENT else style

/** How long one style takes to fade into the next behind the page. */
private const val STYLE_FADE_MS = 400

/** What every picture of a style on the page is drawn from: the song's cover, and the player's own numbers for it. */
private class BackgroundLook(
    val cover: Any?,
    val blurred: ImageRequest,
    val gradient: List<Color>,
    val base: Color,
    val overlay: Color,
    val artworkAlpha: Float,
    val gradientAlpha: Float,
    val strength: Float,
    val smoothing: Float,
    val colours: LivingColours,
)

/**
 * The player's numbers for its background, as Player.kt works them out (BackgroundPageTest holds them to it): the
 * wash, the cover's and the gradient's strength and the blur's radius, from Liquid glass and its intensity, dark or
 * light; the blurred cover and the gradient's two colours for [song].
 */
@Composable
private fun rememberBackgroundLook(song: MediaMetadata?, strength: Float, smoothing: Float, colours: LivingColours): BackgroundLook {
    val context = LocalContext.current
    val darkMode by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val system = isSystemInDarkTheme()
    // As the app's theme is: dark on Battery use's Saver whatever was picked (BatteryUse.darkTheme).
    val useDarkTheme = BatteryUse.darkTheme(if (darkMode == DarkMode.AUTO) system else darkMode == DarkMode.ON, LocalBatteryMode.current)
    val liquidGlass by rememberPreference(PlayerLiquidGlassKey, defaultValue = false)
    val glassIntensity by rememberPreference(PlayerGlassIntensityKey, defaultValue = 1f)
    val glassT = if (liquidGlass) glassIntensity.coerceIn(0f, 1f) else 0f

    val stockOverlayAlpha = if (useDarkTheme) 0.4f else 0.55f
    val overlayColor = (if (useDarkTheme) Color.Black else Color.White)
        .copy(alpha = lerp(stockOverlayAlpha, 0f, glassT))
    val artworkAlpha = lerp(1f, 0.5f, glassT)
    val gradientAlpha = lerp(0.8f, 0.4f, glassT)
    val blurRadius = lerp(if (useDarkTheme) 150f else 100f, 100f, glassT).dp

    val cover = song?.getThumbnailModel(100, 100)
    // Blurred once, on the thumbnail, as the player's own (CoverBlur), its spread a share of the window it is stretched
    // over: the round pictures take the same one, so each is the whole screen's, small.
    val window = LocalWindowInfo.current.containerSize
    val sigma = with(LocalDensity.current) { blurRadius.toPx() } * 0.57735f + 0.5f
    val blurred = remember(cover, sigma, window) {
        ImageRequest.Builder(context)
            .data(cover)
            .size(100, 100)
            .transformations(CoverBlur(sigma / window.width.coerceAtLeast(1), sigma / window.height.coerceAtLeast(1)))
            .build()
    }
    var gradient by remember(song?.id) { mutableStateOf<List<Color>>(emptyList()) }
    LaunchedEffect(song?.id) {
        gradient = withContext(coilCoroutine) {
            context.imageLoader.execute(ImageRequest.Builder(context).data(cover).allowHardware(false).build())
                .image?.toBitmap()?.extractGradientColors()
        } ?: emptyList()
    }
    return BackgroundLook(
        cover = cover,
        blurred = blurred,
        gradient = gradient,
        base = MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation),
        overlay = overlayColor,
        artworkAlpha = artworkAlpha,
        gradientAlpha = gradientAlpha,
        strength = strength,
        smoothing = smoothing,
        colours = colours,
    )
}

/**
 * [style] as the player draws it from [look]: its surface, the style's picture and the wash over it. [moving] for the one
 * behind the whole page, which Living blur's music moves while [playing]; the round ones stand still.
 */
@Composable
private fun BackgroundPicture(style: PlayerBackgroundStyle, look: BackgroundLook, moving: Boolean, playing: Boolean, modifier: Modifier = Modifier) {
    val playerConnection = LocalPlayerConnection.current
    // The player's own surface under every style, as its background starts from (Player.kt).
    Box(modifier.background(look.base)) {
        when (style) {
            PlayerBackgroundStyle.LIVING -> LivingBackground(
                cover = look.cover,
                tap = if (moving) playerConnection?.service?.levelTap else null,
                playing = moving && playing,
                onScreen = true,
                strength = look.strength,
                smoothing = look.smoothing,
                colours = look.colours,
                alpha = look.artworkAlpha,
                modifier = Modifier.fillMaxSize(),
            )

            PlayerBackgroundStyle.BLUR -> AsyncImage(
                model = look.blurred,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = look.artworkAlpha },
            )

            PlayerBackgroundStyle.GRADIENT -> if (look.gradient.size >= 2) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(look.gradient), alpha = look.gradientAlpha))
            }

            PlayerBackgroundStyle.FOLLOW_THEME -> {}
        }
        // The player washes every picture of the cover, and the theme's own colour not.
        if (style != PlayerBackgroundStyle.FOLLOW_THEME) Box(Modifier.fillMaxSize().background(look.overlay))
    }
}

/** The song's title and artist under the cover, as the tuner has them; with nothing playing, why Living blur stands still. */
@Composable
private fun SongLines(song: MediaMetadata?, style: PlayerBackgroundStyle) {
    Column {
        val title = song?.title ?: stringResource(R.string.player_living_sample_silent).takeIf { style == PlayerBackgroundStyle.LIVING }
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        song?.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }?.let { artists ->
            Text(
                text = artists,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The tuner's Reset, on glass or Material's own tonal one where the page has no glass. */
@Composable
private fun PageReset(pane: Pane, onClick: () -> Unit) {
    if (pane.glass) {
        TextButton(onClick = onClick, modifier = Modifier.height(48.dp).pane(pane, RoundedCornerShape(24.dp))) {
            Text(stringResource(R.string.reset), color = MaterialTheme.colorScheme.onSurface)
        }
    } else {
        FilledTonalButton(onClick = onClick, modifier = Modifier.height(48.dp)) { Text(stringResource(R.string.reset)) }
    }
}

/**
 * The bar: the chosen style's own [settings] over the [styles] over the [play] row, on one pane. Where the screen is too
 * short for all of it (a small window, large text, a phone on its side) the settings scroll, and the styles and the play
 * row stay whole under them, as the tuner's play row does (TuneBar).
 */
@Composable
private fun PageBar(
    pane: Pane,
    onHeight: (Int) -> Unit,
    settings: @Composable ColumnScope.() -> Unit,
    styles: @Composable () -> Unit,
    play: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .onSizeChanged { onHeight(it.height) }
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            .fillMaxWidth()
            .pane(pane, shape)
            .clip(shape),
    ) {
        Column(
            // What the styles and the play row leave, and no more than the settings need.
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp),
            content = settings,
        )
        Box(Modifier.fillMaxWidth().padding(start = 8.dp, top = 12.dp, end = 8.dp)) { styles() }
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 20.dp), content = play)
    }
}

/**
 * Living blur's own three, as the tuner has them: what it is coloured from, then Strength and Smoothing, side by side on
 * a phone on its side ([sideBySide]); and, under them, why it is not drawn or stands still, where it is not or does.
 */
@Composable
private fun LivingBlurOwn(
    sideBySide: Boolean,
    colours: LivingColours,
    onColours: (LivingColours) -> Unit,
    strength: Float,
    onStrength: (Float) -> Unit,
    smoothing: Float,
    onSmoothing: (Float) -> Unit,
) {
    LivingColoursChoice(
        title = R.string.player_living_colours,
        colours = colours,
        onColours = onColours,
        modifier = Modifier.settingRow(R.string.player_living_colours),
    )
    Spacer(Modifier.height(12.dp))
    // Their names one size.
    val names = remember { SameTextSize() }
    if (sideBySide) {
        Row(horizontalArrangement = Arrangement.spacedBy(SLIDERS_GAP)) {
            PageSlider(title = R.string.living_tune_strength, value = strength, onChange = onStrength, names = names, modifier = Modifier.settingRow(R.string.living_tune_strength), place = Modifier.weight(1f))
            PageSlider(title = R.string.living_tune_smoothing, value = smoothing, onChange = onSmoothing, names = names, modifier = Modifier.settingRow(R.string.living_tune_smoothing), place = Modifier.weight(1f))
        }
    } else {
        PageSlider(title = R.string.living_tune_strength, value = strength, onChange = onStrength, names = names, modifier = Modifier.settingRow(R.string.living_tune_strength))
        // A slider's name nearer its own slider than the one above.
        Spacer(Modifier.height(8.dp))
        PageSlider(title = R.string.living_tune_smoothing, value = smoothing, onChange = onSmoothing, names = names, modifier = Modifier.settingRow(R.string.living_tune_smoothing))
    }
    // Battery use on Saver draws Blur in its place and keeps the choice (BatteryUse.playerBackground), as the row in
    // Look and feel says too. The page still draws Living blur, standing still, so that it can be tuned.
    val drawn = BatteryUse.playerBackground(PlayerBackgroundStyle.LIVING, LocalBatteryMode.current, DEFAULT_PLAYER_BACKGROUND)
    if (drawn != PlayerBackgroundStyle.LIVING) {
        val drawnName = stringResource(if (drawn == PlayerBackgroundStyle.GRADIENT) R.string.player_background_gradient else R.string.player_background_blur)
        MeaningLine(stringResource(R.string.battery_saver_background_note, drawnName))
    }
    // With animations off it stands still, here and in the player: said, with the switch that does it, so that the page
    // is not taken for broken (#49). Android's own is named first, as the app's Animations switch cannot undo it.
    val stillBecause = when {
        Animations.offInSystem -> R.string.living_blur_still_animations
        Animations.off -> R.string.living_blur_still_in_look_and_feel
        else -> null
    }
    if (stillBecause != null) MeaningLine(stringResource(stillBecause))
}

/**
 * What Living blur is coloured from, the tuner's two segments. No name over them, as in the tuner: the two say what they
 * are. [title] is what the search finds them by and TalkBack reads with them.
 */
@Composable
private fun LivingColoursChoice(@StringRes title: Int, colours: LivingColours, onColours: (LivingColours) -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(title)
    // The two names one size, kept beside the tick (SegmentLabel).
    val segments = remember { SameTextSize() }
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().semantics { contentDescription = name }) {
        SegmentedButton(
            selected = colours == LivingColours.MAIN,
            onClick = { onColours(LivingColours.MAIN) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        ) { SegmentLabel(stringResource(R.string.living_tune_three_colours), segments) }
        SegmentedButton(
            selected = colours == LivingColours.COVER,
            onClick = { onColours(LivingColours.COVER) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        ) { SegmentLabel(stringResource(R.string.living_tune_cover), segments) }
    }
}

/**
 * A slider with its name and value over it, as the tuner's. The name smaller where half a narrow bar cannot hold it ([names]).
 * [modifier] is for the setting's row, its name and value: what the search lights, and where a long press copies its link
 * (settingRow), never on the slider, where a finger held still before a drag would have copied it. [place] is the whole's.
 */
@Composable
private fun PageSlider(@StringRes title: Int, value: Float, onChange: (Float) -> Unit, names: SameTextSize, modifier: Modifier = Modifier, place: Modifier = Modifier) {
    val name = stringResource(title)
    Column(place) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().padding(top = 4.dp)) {
            val style = MaterialTheme.typography.titleSmall
            val autoSize = style.shrinkToFit(smallest = 11.sp, text = name, row = names)
            // Made again for each new autoSize: a Text does not see that one changed (see shrinkToFit).
            key(autoSize) {
                Text(
                    name,
                    style = style,
                    color = MaterialTheme.colorScheme.onSurface,
                    autoSize = autoSize,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                stringResource(R.string.player_glass_intensity_value, (value * 100).roundToInt()),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        // Named for TalkBack, which read the tuner's as a bare number.
        Slider(value = value, onValueChange = onChange, valueRange = 0f..1f, modifier = Modifier.semantics { contentDescription = name })
    }
}

/**
 * The styles, each a round picture of itself from the song playing, with its name under it; the chosen one ringed. One
 * call each, with its name and the mark the search lights (settingRow), as a screen's rows have them. Blur is there from
 * Android 12 and Living blur where the build has it ([offered]), as in the row's list.
 */
@Composable
private fun BackgroundStyles(
    chosen: PlayerBackgroundStyle,
    offered: List<PlayerBackgroundStyle>,
    look: BackgroundLook,
    smallestScreenWidthDp: Int,
    onChoose: (PlayerBackgroundStyle) -> Unit,
) {
    // The names one size, the smallest any of them needs to be whole.
    val names = remember { SameTextSize() }
    @Composable
    fun picture(style: PlayerBackgroundStyle) = BackgroundPicture(drawnOnPage(style, smallestScreenWidthDp), look, moving = false, playing = false, modifier = Modifier.fillMaxSize())
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().selectableGroup()) {
        BackgroundStyleChoice(
            title = R.string.player_background_default,
            selected = chosen == PlayerBackgroundStyle.FOLLOW_THEME,
            onClick = { onChoose(PlayerBackgroundStyle.FOLLOW_THEME) },
            names = names,
            modifier = Modifier.weight(1f).settingRow(R.string.player_background_default),
        ) { picture(PlayerBackgroundStyle.FOLLOW_THEME) }
        BackgroundStyleChoice(
            title = R.string.player_background_gradient,
            selected = chosen == PlayerBackgroundStyle.GRADIENT,
            onClick = { onChoose(PlayerBackgroundStyle.GRADIENT) },
            names = names,
            modifier = Modifier.weight(1f).settingRow(R.string.player_background_gradient),
        ) { picture(PlayerBackgroundStyle.GRADIENT) }
        if (PlayerBackgroundStyle.BLUR in offered) BackgroundStyleChoice(
            title = R.string.player_background_blur,
            selected = chosen == PlayerBackgroundStyle.BLUR,
            onClick = { onChoose(PlayerBackgroundStyle.BLUR) },
            names = names,
            modifier = Modifier.weight(1f).settingRow(R.string.player_background_blur),
        ) { picture(PlayerBackgroundStyle.BLUR) }
        if (PlayerBackgroundStyle.LIVING in offered) BackgroundStyleChoice(
            title = R.string.player_background_living,
            selected = chosen == PlayerBackgroundStyle.LIVING,
            onClick = { onChoose(PlayerBackgroundStyle.LIVING) },
            names = names,
            modifier = Modifier.weight(1f).settingRow(R.string.player_background_living),
        ) { picture(PlayerBackgroundStyle.LIVING) }
    }
}

/** One style to pick: its round [picture], ringed while it is the one [selected], and its name under it, all one radio button. */
@Composable
private fun BackgroundStyleChoice(
    @StringRes title: Int,
    selected: Boolean,
    onClick: () -> Unit,
    names: SameTextSize,
    modifier: Modifier = Modifier,
    picture: @Composable () -> Unit,
) {
    val name = stringResource(title)
    val colors = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 6.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(STYLE_PICTURE + STYLE_RING_GAP * 2)
                .border(STYLE_RING, if (selected) colors.primary else Color.Transparent, CircleShape),
        ) {
            Box(
                Modifier
                    .size(STYLE_PICTURE)
                    .clip(CircleShape)
                    .border(1.dp, colors.outlineVariant, CircleShape),
            ) { picture() }
        }
        Spacer(Modifier.height(6.dp))
        val style = MaterialTheme.typography.labelMedium
        val autoSize = style.shrinkToFit(smallest = 10.sp, text = name, row = names)
        // Made again for each new autoSize: a Text does not see that one changed (see shrinkToFit).
        key(autoSize) {
            Text(
                name,
                style = style,
                autoSize = autoSize,
                color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

/** A style's round picture, and the ring round the chosen one with the gap inside it. */
private val STYLE_PICTURE = 52.dp
private val STYLE_RING = 2.dp
private val STYLE_RING_GAP = 4.dp
