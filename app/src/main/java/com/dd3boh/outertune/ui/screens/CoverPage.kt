/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.util.lerp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.toBitmap
import com.dd3boh.outertune.LocalBatteryMode
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.DEFAULT_PLAYER_BACKGROUND
import com.dd3boh.outertune.constants.DarkMode
import com.dd3boh.outertune.constants.DarkModeKey
import com.dd3boh.outertune.constants.DynamicThemeKey
import com.dd3boh.outertune.constants.HighContrastKey
import com.dd3boh.outertune.constants.ThinListItemHeight
import com.dd3boh.outertune.constants.LivingColours
import com.dd3boh.outertune.constants.LivingColoursKey
import com.dd3boh.outertune.constants.LivingSmoothingKey
import com.dd3boh.outertune.constants.LivingStrengthKey
import com.dd3boh.outertune.constants.PlayerBackgroundStyle
import com.dd3boh.outertune.constants.PlayerBackgroundStyleKey
import com.dd3boh.outertune.constants.PlayerGlassIntensityKey
import com.dd3boh.outertune.constants.PlayerLiquidGlassKey
import com.dd3boh.outertune.constants.PureBlackKey
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.constants.BatteryMode
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.ui.component.LocalHiddenByPlayer
import com.dd3boh.outertune.ui.component.PlayingIndicator
import com.dd3boh.outertune.ui.component.shimmer.ButtonPlaceholder
import com.dd3boh.outertune.ui.component.shimmer.TextPlaceholder
import com.dd3boh.outertune.ui.player.LivingBackground
import com.dd3boh.outertune.ui.player.LivingField
import com.dd3boh.outertune.ui.theme.themeColorScheme
import com.dd3boh.outertune.ui.theme.extractGradientColors
import com.dd3boh.outertune.ui.theme.extractThemeSource
import com.dd3boh.outertune.ui.utils.CoverBlur
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.rememberHeaderBeside
import com.dd3boh.outertune.utils.AlbumPopular
import com.dd3boh.outertune.utils.coilCoroutine
import com.dd3boh.outertune.utils.joinFacts
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import kotlinx.coroutines.withContext

/*
 * The album and playlist pages under a big cover (Unreleased.COVER_PAGES, #289): the pieces they share. The cover's
 * colours are read as the app reads the playing song's (MainActivity's theme, Player.kt's Gradient), the theme made
 * from them as the app makes its own (themeColorScheme), and the background drawn with the player's own Gradient, Blur
 * (CoverBlur) and Living blur (LivingBackground), with the player's own numbers.
 */

/** How long the player's background takes to fade in under a page whose song starts, as the player fades from song to song. */
private const val PLAYING_FADE_MS = 1000

/** How much of the cover's two colours the soft gradient mixes into the page's colour, at its top and half way down. */
private const val SOFT_TOP = 0.34f
private const val SOFT_MIDDLE = 0.16f

/** The soft gradient's length, in heights of the window, and how far it slides up once the header has scrolled away. */
private const val SOFT_LENGTH = 1.5f
private const val SOFT_SLIDE = 0.6f

/**
 * A cover's colours for its page: the colour its theme is made from, and its gradient's two (lightest first).
 * [readNow]: read from its picture while the page was open with none to show, so they come a moment after it and the
 * soft gradient fades them in; false when they were remembered from an earlier visit (CoverColoursMemory) and there with
 * the cover.
 */
@Immutable
data class CoverColours(val seed: Color?, val gradient: List<Color>, val readNow: Boolean = false) {
    companion object {
        val NONE = CoverColours(null, emptyList())
    }
}

/**
 * The colours of the last [kept] covers whose pages were opened, for the app's run (nothing on disk), so that a page you
 * go back to or open again has its colours from its first frame. Read before the picture is, they spare it the theme
 * change that came a moment later, which rebuilds the whole page and showed the app's own colours first.
 */
class CoverColoursMemory(private val kept: Int = 32) {
    private val colours = object : LinkedHashMap<Any, CoverColours>(kept, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, CoverColours>?): Boolean = size > kept
    }

    @Synchronized
    operator fun get(cover: Any): CoverColours? = colours[cover]

    @Synchronized
    operator fun set(cover: Any, value: CoverColours) {
        colours[cover] = value
    }

    companion object {
        /** The app's, kept for its run. */
        val app = CoverColoursMemory()

        /**
         * The Gradient of the player's background behind a page, for the playing song's cover (PlayingBackground), kept
         * apart from the pages' own: a page opened again on one of its songs playing has it from its first frame.
         */
        val playing = CoverColoursMemory()
    }
}

/** The dark theme as the app has it: the setting, or the phone's, and always on Battery use's Saver (BatteryUse.darkTheme). */
@Composable
private fun rememberAppDark(): Boolean {
    val darkMode by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val system = isSystemInDarkTheme()
    return BatteryUse.darkTheme(if (darkMode == DarkMode.AUTO) system else darkMode == DarkMode.ON, LocalBatteryMode.current)
}

/**
 * [cover]'s colours, from its 100 px picture as the app takes the playing song's: the theme's colour as MainActivity
 * reads it and the gradient's as the player does. None with Dynamic theme off. A cover seen before in this run has
 * them from the first frame (CoverColoursMemory); another, once its picture is there. They are read again each time,
 * so a cover whose picture changed takes its new ones.
 */
@Composable
fun rememberCoverColours(cover: Any?): CoverColours {
    val context = LocalContext.current
    val dynamic by rememberPreference(DynamicThemeKey, defaultValue = true)
    var colours by remember(cover, dynamic) {
        mutableStateOf(cover?.takeIf { dynamic }?.let { CoverColoursMemory.app[it] } ?: CoverColours.NONE)
    }
    LaunchedEffect(cover, dynamic) {
        if (!dynamic || cover == null) {
            colours = CoverColours.NONE
            return@LaunchedEffect
        }
        val read = withContext(coilCoroutine) {
            val bitmap = context.imageLoader.execute(
                ImageRequest.Builder(context).data(cover).allowHardware(false).build()
            ).image?.toBitmap()
            bitmap?.let { CoverColours(it.extractThemeSource(), it.extractGradientColors()) }
        }
        // A picture that can't be read now (offline, say) keeps the colours remembered for it, if it has any. Faded in
        // only where the page had none to show (a first visit): remembered ones are already there.
        if (read != null) {
            colours = read.copy(readNow = colours.gradient.isEmpty())
            CoverColoursMemory.app[cover] = read
        }
    }
    return colours
}

/**
 * [content] in the theme the app makes from [seed], a cover's colour (as the pages and the player take the playing
 * song's), dark and pure black as the app has them; in the page's own theme with no seed (Dynamic theme off, or the
 * cover not there yet). Always through the same two calls, so the page is drawn again in its new colours when the
 * seed comes, not made again from nothing.
 */
@Composable
fun CoverPageTheme(seed: Color?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val pureBlackChosen by rememberPreference(PureBlackKey, defaultValue = false)
    val highContrast by rememberPreference(HighContrastKey, defaultValue = false)
    val dark = rememberAppDark()
    val pureBlack = BatteryUse.pureBlack(pureBlackChosen, LocalBatteryMode.current)
    val made = remember(seed, dark, pureBlack, highContrast) {
        seed?.let { themeColorScheme(context, dark, pureBlack, highContrast, it) }
    }
    val scheme = made ?: MaterialTheme.colorScheme
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography) {
        // Text with no colour of its own takes this one, which the app's root set from the theme it had.
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
    }
}

/**
 * The background the player draws for [stored]: Living blur only where the build has it, Blur in its place on Battery
 * use's Saver, and the Gradient instead of Blur on a tablet. As Player.kt decides it for itself.
 */
internal fun drawnPlayerBackground(stored: PlayerBackgroundStyle, mode: BatteryMode, smallestScreenWidthDp: Int): PlayerBackgroundStyle {
    val chosen = if (stored == PlayerBackgroundStyle.LIVING && !Unreleased.LIVING_BACKGROUND) DEFAULT_PLAYER_BACKGROUND
    else BatteryUse.playerBackground(stored, mode, DEFAULT_PLAYER_BACKGROUND)
    return if (chosen == PlayerBackgroundStyle.BLUR && smallestScreenWidthDp >= 600) PlayerBackgroundStyle.GRADIENT else chosen
}

/**
 * Whether a page under its big cover has a picture behind it (#289 as Ti-Die put it, 27 Nov 2026): only with Dynamic
 * theme on and a player background other than the theme's own. Its rows are then drawn on nothing, so it shows.
 */
@Composable
fun rememberCoverPageBackdrop(): PlayerBackgroundStyle? {
    val dynamic by rememberPreference(DynamicThemeKey, defaultValue = true)
    val stored by rememberEnumPreference(PlayerBackgroundStyleKey, defaultValue = DEFAULT_PLAYER_BACKGROUND)
    val style = drawnPlayerBackground(stored, LocalBatteryMode.current, LocalConfiguration.current.smallestScreenWidthDp)
    return style.takeIf { dynamic && it != PlayerBackgroundStyle.FOLLOW_THEME }
}

/**
 * How far a page has scrolled from its header, for its background: 0 at the top, 1 once the header (the list's first
 * row) is gone. Read where it is drawn, so that scrolling draws the background again and composes nothing.
 */
fun LazyListState.headerScrolled(): Float {
    if (firstVisibleItemIndex > 0) return 1f
    val header = layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: return 0f
    return (firstVisibleItemScrollOffset / header.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
}

/**
 * Behind a page under its big cover, when it has one ([style], rememberCoverPageBackdrop): a soft gradient of the
 * cover's two colours ([colours]), longer than the window, that the list scrolls on to its darker end ([scrolled]); and
 * while one of the page's songs is the one playing ([playing]), the player's own background over it, drawn as the player
 * draws it, so the player opens over the same picture. [known]: whether the page has its songs yet, so that the
 * background is there at once on a page opened while one of them plays (PlayingBackground).
 */
@Composable
fun CoverPageBackground(
    style: PlayerBackgroundStyle?,
    colours: CoverColours,
    scrolled: () -> Float,
    playing: MediaMetadata?,
    known: Boolean,
    modifier: Modifier = Modifier,
) {
    if (style == null) return
    Box(modifier.fillMaxSize()) {
        SoftGradient(colours.gradient, colours.readNow, scrolled)
        PlayingBackground(style, playing, known)
    }
}

@Composable
private fun SoftGradient(gradient: List<Color>, fadeIn: Boolean, scrolled: () -> Float) {
    if (gradient.size < 2) return
    val surface = MaterialTheme.colorScheme.surface
    val top = lerp(surface, gradient[0], SOFT_TOP)
    val middle = lerp(surface, gradient[1], SOFT_MIDDLE)
    // Faded in when its colours were read as the page opened, as a picture that arrives a moment after the page should;
    // there at once when they were remembered from an earlier visit (his yes of 20 Dec 2026: no fade on every open).
    val shown = remember { Animatable(if (fadeIn) 0f else 1f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(600)) }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val slide = scrolled() * SOFT_SLIDE * size.height
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to top, 0.45f to middle, 1f to Color.Transparent,
                        startY = -slide, endY = size.height * SOFT_LENGTH - slide,
                    ),
                    alpha = shown.value,
                )
            }
    )
}

/**
 * The player's background for [playing]'s cover in the chosen [style], with the player's numbers (Player.kt, and
 * CoverPageTest checks they are still its own), faded in when a song of the page starts and out when none plays, as the
 * player fades from song to song. There at once on a page opened while one of its songs plays (Ti-Die, 16 Dec 2026):
 * until the page knows its songs ([known]), and on its first answer then, it is drawn as it is. The songs come a moment
 * after the page's first frame, and it used to fade in for a second after the page opened.
 */
@Composable
private fun PlayingBackground(style: PlayerBackgroundStyle, playing: MediaMetadata?, known: Boolean) {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current ?: return
    // The song stays drawn while its picture fades out.
    var lastSong by remember { mutableStateOf<MediaMetadata?>(null) }
    SideEffect { if (playing != null) lastSong = playing }
    val shown = if (playing != null) 1f else 0f
    val fade = remember { Animatable(shown) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(shown, known) {
        if (settled) {
            fade.animateTo(shown, tween(PLAYING_FADE_MS))
        } else {
            fade.snapTo(shown)
            settled = known
        }
    }
    val song = playing ?: lastSong ?: return
    if (fade.value == 0f && playing == null) return

    val useDarkTheme = rememberAppDark()
    val liquidGlass by rememberPreference(PlayerLiquidGlassKey, defaultValue = false)
    val glassIntensity by rememberPreference(PlayerGlassIntensityKey, defaultValue = 1f)
    val livingStrength by rememberPreference(LivingStrengthKey, defaultValue = LivingField.DEFAULT_STRENGTH)
    val livingSmoothing by rememberPreference(LivingSmoothingKey, defaultValue = LivingField.DEFAULT_SMOOTHING)
    val livingColours by rememberEnumPreference(LivingColoursKey, defaultValue = LivingColours.MAIN)
    val glassT = if (liquidGlass) glassIntensity.coerceIn(0f, 1f) else 0f
    val stockOverlayAlpha = if (useDarkTheme) 0.4f else 0.55f
    val overlayColor = (if (useDarkTheme) Color.Black else Color.White)
        .copy(alpha = lerp(stockOverlayAlpha, 0f, glassT))
    val artworkAlpha = lerp(1f, 0.5f, glassT)
    val gradientAlpha = lerp(0.8f, 0.4f, glassT)
    val blurRadius = lerp(if (useDarkTheme) 150f else 100f, 100f, glassT).dp
    val cover = song.getThumbnailModel(100, 100)

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation))
    ) {
        when (style) {
            PlayerBackgroundStyle.LIVING -> {
                val isPlaying by playerConnection.isPlaying.collectAsState()
                val hidden = LocalHiddenByPlayer.current
                LivingBackground(
                    cover = cover,
                    tap = playerConnection.service.levelTap,
                    playing = isPlaying,
                    // Not under the open player, which draws its own.
                    onScreen = !hidden(),
                    strength = livingStrength,
                    smoothing = livingSmoothing,
                    colours = livingColours,
                    alpha = artworkAlpha,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            PlayerBackgroundStyle.BLUR -> {
                // Blurred once, on the thumbnail, as the player's own (CoverBlur).
                val window = LocalWindowInfo.current.containerSize
                val sigma = with(LocalDensity.current) { blurRadius.toPx() } * 0.57735f + 0.5f
                val blurred = remember(cover, sigma, window) {
                    ImageRequest.Builder(context)
                        .data(cover)
                        .size(100, 100)
                        .transformations(CoverBlur(sigma / window.width.coerceAtLeast(1), sigma / window.height.coerceAtLeast(1)))
                        .build()
                }
                AsyncImage(
                    model = blurred,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = artworkAlpha },
                )
            }

            PlayerBackgroundStyle.GRADIENT -> {
                // From its first frame when this cover's were read before in the app's run (CoverColoursMemory.playing).
                var colors by remember(song.id) { mutableStateOf(cover?.let { CoverColoursMemory.playing[it] }?.gradient.orEmpty()) }
                LaunchedEffect(song.id) {
                    val read = withContext(coilCoroutine) {
                        context.imageLoader.execute(ImageRequest.Builder(context).data(cover).allowHardware(false).build())
                            .image?.toBitmap()?.extractGradientColors()
                    }
                    if (read != null && cover != null) CoverColoursMemory.playing[cover] = CoverColours(null, read)
                    colors = read ?: colors
                }
                if (colors.size >= 2) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colors), alpha = gradientAlpha))
                }
            }

            PlayerBackgroundStyle.FOLLOW_THEME -> {}
        }
        Box(Modifier.fillMaxSize().background(overlayColor))
    }
}

/**
 * The side of a page's big cover: a little smaller than the player's (which is the window less 32 dp each side), held
 * to 360 dp, and beside the list on a phone on its side to under half the window's height, so Play stays in sight.
 *
 * Beside the list on a tablet it is the height left once what stands around it has its own: the top bar, the title
 * and its lines, the buttons, Play and Shuffle, the mini player and the gesture bar, about the same on any window.
 * A share of the height put Play under the mini player on a Tab S4 (19 Dec 2026).
 */
@Composable
private fun bigCoverSide(width: Dp): Dp {
    val side = min(width - 112.dp, 360.dp).coerceAtLeast(120.dp)
    if (!rememberHeaderBeside()) return side
    val height = LocalConfiguration.current.screenHeightDp.dp
    return if (LocalLandscape.current.active) min(side, height * 0.42f)
    else min(side, (height - TallHeaderAround).coerceAtLeast(120.dp))
}

/** What a big cover's header beside its list has around the cover on a tablet: see [bigCoverSide]. */
private val TallHeaderAround = 490.dp

/**
 * The head of an album's or a playlist's page under its big cover (#289): the cover big and centred ([cover], told its
 * side), then the [title], the [byline] (the artists, the author), the [facts] line, the page's own buttons in a row
 * ([actions]: like, download, its menu), what the page keeps above Play ([aboveButtons]: the favourite artists' list's
 * switch), and Play and Shuffle ([buttons]) as the page draws them.
 */
@Composable
fun BigCoverHeader(
    cover: @Composable (side: Dp) -> Unit,
    title: String,
    byline: (@Composable () -> Unit)?,
    facts: String?,
    actions: @Composable RowScope.() -> Unit,
    buttons: @Composable RowScope.() -> Unit,
    modifier: Modifier = Modifier,
    aboveButtons: @Composable ColumnScope.() -> Unit = {},
    below: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 12.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            cover(bigCoverSide(maxWidth + 24.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (byline != null) {
            Spacer(Modifier.height(4.dp))
            byline()
        }
        if (!facts.isNullOrEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = facts,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
        Spacer(Modifier.height(8.dp))
        aboveButtons()
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
            content = buttons,
        )
        below()
    }
}

/** The head of a page under its big cover while it loads, in the shimmer's shapes (inside a ShimmerHost). */
@Composable
fun BigCoverPlaceholder() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 12.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Spacer(
                Modifier
                    .size(bigCoverSide(maxWidth + 24.dp))
                    .clip(RoundedCornerShape(ThumbnailCornerRadius * 2))
                    .background(MaterialTheme.colorScheme.onSurface)
            )
        }
        Spacer(Modifier.height(20.dp))
        TextPlaceholder(Modifier.width(200.dp), height = 24.dp)
        TextPlaceholder(Modifier.width(120.dp))
        // Where the row of buttons will be.
        Spacer(Modifier.height(56.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ButtonPlaceholder(Modifier.weight(1f))
            ButtonPlaceholder(Modifier.weight(1f))
        }
    }
}

/**
 * A page's big cover, [side] square, as the player draws its own: rounded as it is, and the small picture first, which is
 * there at once (the theme's colours come from it), under the sharp one. [placeholder] where there is no picture.
 */
@Composable
fun BigCover(small: Any?, sharp: Any?, side: Dp, placeholder: (@Composable () -> Unit)? = null) {
    Box(
        modifier = Modifier
            .size(side)
            .clip(RoundedCornerShape(ThumbnailCornerRadius * 2))
    ) {
        if (small == null && sharp == null) {
            placeholder?.invoke()
            return@Box
        }
        AsyncImage(model = small, contentDescription = null, modifier = Modifier.fillMaxSize())
        AsyncImage(model = sharp, contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}

/**
 * The picture of a list the app makes itself (Liked songs, Downloaded, the favourite artists' list), which has no cover:
 * its [icon] drawn big on its tile, [side] square, as the Library draws it small. For BigCover's placeholder.
 */
@Composable
fun ListPictureTile(icon: ImageVector, side: Dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(side)
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp))
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = LocalContentColor.current.copy(alpha = 0.8f),
            modifier = Modifier.size(side / 2),
        )
    }
}

/**
 * The facts under a page's title, in #289's order: the year, the genre when known, then as on a playlist's line its
 * [songs] (with how many are downloaded) and its length (StatsFormat's words for it). The line breaks only between two
 * facts (joinFacts).
 */
fun coverFacts(year: Int?, genre: String?, songs: String?, seconds: Long, format: StatsFormat?): String =
    joinFacts(year?.toString(), genre, songs, if (seconds > 0 && format != null) format.duration(seconds * 1000L) else null)

/** What stands in a song's row in place of its cover on an album's page: the mark beside its number (TrackNumber). */
private val MarkWidth = 14.dp
private val NumberWidth = 30.dp

/** Their height: a thin row's (ThinListItemHeight), less the 6 dp round a row's picture (ListItem). */
private val TrackNumberHeight = ThinListItemHeight - 12.dp

/** Where a row's content starts: the list item's own padding (8 dp) and its picture's (6 dp). */
private val RowContentStart = 14.dp

/**
 * The width of the numbers beside an album's songs: [NumberWidth], or more where the album's [widest] number needs it
 * at a large text size, so that no number is cut and every title still starts on the same line.
 */
@Composable
fun rememberNumberWidth(widest: Int): Dp {
    val style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(widest, style, density) {
        // Each digit is as wide as any other in "tnum", so a row of zeros is as wide as any number of that length.
        val zeros = "0".repeat(widest.coerceAtLeast(1).toString().length)
        val measured = with(density) { measurer.measure(zeros, style).size.width.toDp() }
        maxOf(NumberWidth, measured + 8.dp)
    }
}

/**
 * In place of a song's cover on an album's page under its big cover: its [mark] (AlbumPopular.Mark: the heart, the
 * library mark or the dot, all in one colour, as #289 asks for the heart), then its [number] (none for a file with no
 * number of its own: AlbumNumbers), or the playing bars while it is the song playing. [numberWidth]: the album's, from
 * rememberNumberWidth.
 */
@Composable
fun TrackNumber(number: Int?, mark: AlbumPopular.Mark, isActive: Boolean, isPlaying: Boolean, numberWidth: Dp = NumberWidth) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .width(MarkWidth + numberWidth)
            .height(TrackNumberHeight)
    ) {
        Box(Modifier.width(MarkWidth), contentAlignment = Alignment.Center) {
            when (mark) {
                AlbumPopular.Mark.HEART -> Icon(Icons.Rounded.Favorite, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                AlbumPopular.Mark.LIBRARY -> Icon(Icons.Rounded.LibraryAddCheck, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
                AlbumPopular.Mark.DOT -> {
                    // Heard with the row by TalkBack, which has no dot to see.
                    val said = stringResource(R.string.cover_page_most_played)
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(tint, CircleShape)
                            .semantics { contentDescription = said }
                    )
                }
                AlbumPopular.Mark.NONE -> {}
            }
        }
        Box(Modifier.width(numberWidth), contentAlignment = Alignment.Center) {
            if (isActive) {
                PlayingIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.height(16.dp),
                    barWidth = 3.dp,
                    isPlaying = isPlaying,
                )
            } else if (number != null) {
                Text(
                    text = number.toString(),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = tint,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Over the songs of one disc of an album of files on more than one ("Disc 2"), as Apple Music heads them: a quiet label
 * in the numbers' colour, starting where the rows' marks and numbers start. A heading for TalkBack too.
 */
@Composable
fun DiscHeading(disc: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.cover_page_disc, disc),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = RowContentStart, end = RowContentStart, top = 12.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}
