/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import com.dd3boh.outertune.ui.utils.dpadOverlay
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.TopBarInsets
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.button.backButtonSurface
import com.dd3boh.outertune.ui.utils.backToMain
import com.dd3boh.outertune.ui.utils.GlassSpec
import com.dd3boh.outertune.ui.utils.rememberGlassSpec
import com.dd3boh.outertune.ui.utils.LocalGlassStill
import com.dd3boh.outertune.ui.utils.STILL_ALPHA
import com.dd3boh.outertune.ui.utils.shrinkToFit
import com.dd3boh.outertune.ui.utils.hiddenWhileScrollCapture

/**
 * The top of a screen the way One UI 8 draws it: no bar at all, just a back circle and the title
 * in a pill beside it, floating over the content, which scrolls up underneath them. Measured from
 * Samsung's Settings and Weather on a Galaxy S25 Ultra: both are 48dp tall and centred on the same
 * line, the circle 12dp from the edge, the pill's text bold and about 18sp.
 *
 * It stays put rather than sliding away with the content, as Samsung's does. A bar that is only
 * two floating shapes has nothing to collapse, and letting them ride up under the status bar would
 * cut them in half. A fade behind the status bar keeps the clock readable over whatever passes
 * beneath it.
 *
 * [onBack] defaults to going up and [onLongBack], a long press on the circle, to the main screen.
 * [titleIsName] is for a title that is somebody's name (an artist, an account) or comes from
 * YouTube: see [TopBarTitle].
 */
@Composable
fun FloatingTopBar(
    title: String?,
    navController: NavController,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = { navController.navigateUp() },
    onLongBack: () -> Unit = { navController.backToMain() },
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopBarInsets,
    titleIsName: Boolean = false,
) = FloatingTopBar(
    titleContent = { if (!title.isNullOrEmpty()) TopBarTitle(title, shrinks = !titleIsName) },
    navController = navController,
    modifier = modifier,
    onBack = onBack,
    onLongBack = onLongBack,
    actions = actions,
    windowInsets = windowInsets,
)

/** The same bar with anything in the title's place: a search field in a [TopBarPill], say. */
@Composable
fun FloatingTopBar(
    titleContent: @Composable () -> Unit,
    navController: NavController,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = { navController.navigateUp() },
    onLongBack: () -> Unit = { navController.backToMain() },
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = TopBarInsets,
) {
    val back = LocalTopBarBack.current
    val titled = LocalTopBarTitle.current
    if (!back && !titled) {
        // No bar at all, beside the list that names this screen: only the fade that keeps the
        // clock readable over what passes under it.
        Box(modifier.fillMaxWidth().hiddenWhileScrollCapture().topBarFade().windowInsetsPadding(windowInsets.only(WindowInsetsSides.Top)))
        return
    }

    // Laid out by hand rather than with Material's TopAppBar, which puts a touch handler across
    // its whole width. On an opaque bar that did no harm; on this one the rows scrolled beneath it
    // could be seen between the shapes and not tapped or dragged. Here only the circle and the
    // pills take touches, and the slots keep TopAppBar's own 4dp paddings, which the 12dp edges
    // and the 8dp gaps are measured against.
    val host = LocalTopBarGlassHost.current
    val glass = if (host != null) rememberGlassSpec() else null
    // Only when the host draws this bar. A bar drawn in place is inside the screen's backdrop and
    // must never read it; see TopBarGlass.kt.
    val barGlass = if (host != null && glass != null) GlassSpec(host.backdrop, glass.intensity) else null
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Before the fade, so the fade goes with the bar into its layer and the glass sees the
            // content itself rather than the content already faded. The graphicsLayer keeps the
            // bar's own redraws in the bar: each pill's backdrop invalidates itself whenever it is
            // positioned, which is every frame of a screen transition, and without a layer here
            // that re-recorded both screens, twice each, for the length of the slide.
            .then(if (barGlass != null) Modifier.drawnBy(host!!).graphicsLayer() else Modifier)
            // Gone from a long screenshot, the fade too: the screenshot is of the list it floats over (LongScreenshots.kt).
            // After drawnBy, so that what the screen draws for the bar is what goes.
            .hiddenWhileScrollCapture()
            .topBarFade()
            .dpadOverlay()
            .semantics {
                isTraversalGroup = true
                // Composed after the content it floats over, so TalkBack would reach it last.
                traversalIndex = -1f
            },
    ) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onSurface,
            LocalTopBarGlass provides barGlass,
        ) {
            Row(
                modifier = Modifier
                    .windowInsetsPadding(windowInsets)
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (back) {
                    IconButton(
                        modifier = Modifier.backButtonSurface(),
                        onClick = LocalTopBarUp.current ?: onBack,
                        onLongClick = onLongBack,
                    ) {
                        Icon(BackChevron, contentDescription = stringResource(R.string.back))
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { if (titled) titleContent() }
                Row(verticalAlignment = Alignment.CenterVertically, content = actions)
            }
        }
    }
}

/**
 * Whether a bar has its way back. False for a screen drawn beside the list it was chosen from
 * (SettingsTwoPane): the list's own bar has the one way back there.
 */
val LocalTopBarBack = staticCompositionLocalOf { true }

/**
 * Whether a bar names its screen. False for a screen that is an entry of the list beside it
 * (SettingsTwoPane): the entry lit in the list already says which screen this is, and saying it
 * again over the screen takes a line from a window that has few. A bar with neither a title nor
 * a way back is no bar: the screen then starts under the status bar, and whoever shows it gives
 * it no room for one.
 */
val LocalTopBarTitle = staticCompositionLocalOf { true }

/**
 * Where a bar's way back leads when that is not up the navigation: a screen that a screen of
 * the two panes led on to goes back to that one, in the pane (SettingsTwoPane). Null everywhere else.
 */
val LocalTopBarUp = staticCompositionLocalOf<(() -> Unit)?> { null }

/** The title pill's text: bold, about 18sp, which is what Samsung's measured. */
val TopBarTitleStyle: TextStyle
    @Composable get() = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)

/**
 * The title, bold, in a pill the height of the back circle. Nothing at all while it is empty.
 *
 * [shrinks] is for a page's own title, which gets smaller before it is cut, down to three quarters
 * of its size: in French at a large font size "Compte et Synchronisation" ended at "Synchronisa…".
 * A name (a playlist's, an artist's) is cut at its full size, as names are everywhere else.
 */
@Composable
fun TopBarTitle(text: String, modifier: Modifier = Modifier, shrinks: Boolean = false) {
    if (text.isEmpty()) return
    TopBarPill(modifier) {
        val style = TopBarTitleStyle
        Text(
            text = text,
            style = style,
            autoSize = if (shrinks) style.shrinkToFit(smallest = 13.5.sp) else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
    }
}

/**
 * Whether a list page's name goes in the top bar: once its header, the first item of [state] (the cover and the name with
 * Play and Shuffle under it), has left the screen. Not as soon as it passes under the bar: the bar floats over the list,
 * Play and Shuffle were still there to be seen under it, and the name landed on them at once (his recording of a
 * playlist, 24 Nov 2026). The list's padding under the bar counts as on the screen (LazyListLayoutInfo.viewportStartOffset).
 */
@Composable
fun rememberHeaderGone(state: LazyListState): State<Boolean> = remember(state) {
    derivedStateOf { (state.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0) > 0 }
}

/**
 * A list page's name in the top bar while [shown] ([rememberHeaderGone]): it fades in and out, never pops in. With
 * animations off (Animations, or Android's own setting) it comes and goes at once, as every animation does.
 */
@Composable
fun TopBarTitleOnScroll(text: String, shown: Boolean) {
    AnimatedVisibility(visible = shown && text.isNotEmpty(), enter = fadeIn(tween(TITLE_FADE_MS)), exit = fadeOut(tween(TITLE_FADE_MS))) {
        TopBarTitle(text)
    }
}

/** How long the name takes to fade in or out of the bar. */
private const val TITLE_FADE_MS = 220

/**
 * A search box in the title's place: the same pill, full width, with the title's 18sp text.
 *
 * Not Material's TextField in a pill. That one is at least 56dp tall with 16dp above and below the
 * text, so inside the 48dp pill the placeholder came out cut in half along its bottom edge.
 */
@Composable
fun TopBarSearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.search),
    /**
     * Inside the pill, at its end, after the words: where the search looks, as the library search has its switch
     * (a playlist's, Unreleased.PLAYLIST_YT_SEARCH). Null: the pill is the field alone, as everywhere else.
     */
    trailing: (@Composable () -> Unit)? = null,
) {
    val style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurface)
    @Composable
    fun field(fieldModifier: Modifier) = BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = style,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = fieldModifier,
        decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) Text(placeholder, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
        },
    )
    // 4dp short of the slot's end, so the pill stops 12dp from the edge like the circles do.
    TopBarPill(Modifier.fillMaxWidth().padding(end = 4.dp)) {
        if (trailing == null) {
            field(modifier.fillMaxWidth().padding(horizontal = 18.dp))
        } else {
            // The words give way to the switch, never the other way round; its 48dp touch reaches the pill's end.
            Row(verticalAlignment = Alignment.CenterVertically) {
                field(modifier.weight(1f).padding(start = 18.dp, end = 4.dp))
                trailing()
            }
        }
    }
}

/**
 * The pill itself, for a title that is more than text.
 *
 * The surface is a sibling behind the content rather than a modifier on it. The glass clips to its
 * shape, and a clip also clips touches: with the content inside it, a tap in a corner of the pill's
 * rectangle went straight through to the row scrolled underneath.
 */
@Composable
fun TopBarPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            // At least the circle's 48dp, taller only when the content needs it: the folder
            // screen's two lines at a large font size.
            .heightIn(min = 48.dp)
            // Opaque, so a tap on it must not reach a row hidden behind it.
            .pointerInput(Unit) {},
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.matchParentSize().topBarSurface())
        content()
    }
}

/**
 * A screen's trailing buttons, grouped on one pill: a single button becomes a circle mirroring the
 * back button, 12dp from the other edge, and two share one longer pill, as One UI groups them.
 * The surface sits behind the buttons for the reason given on [TopBarPill], which here also keeps
 * each button's 48dp touch target whole in the corners.
 */
@Composable
fun TopBarActions(content: @Composable RowScope.() -> Unit) {
    Box(
        modifier = Modifier
            .padding(end = 8.dp)
            .height(48.dp)
            .pointerInput(Unit) {},
    ) {
        Box(Modifier.matchParentSize().topBarSurface())
        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * What the circle and the pills are filled with when there is no glass: a near-neutral grey a
 * couple of tones off the page, the way Samsung's #262626 sits on its black one. With glass they
 * are glass (topBarSurface), and this is only for a bar with no destination to draw it.
 *
 * Not the glass tint any more. That is surfaceColorAtElevation, which carries the album colour at
 * 70% alpha, and on the bar it came out at 1.06 to 1.14 to 1 against its surroundings: there, but
 * only just. surfaceContainerHigh in the dark is tone 17 against Samsung's 15; in the light the
 * page is tone 98, so a white disc would vanish, and the highest container (tone 90) is the
 * lightest that still reads. A bar not drawn by its destination is nearly opaque on glass,
 * never a backdrop read: see TopBarGlass.kt for why that would kill the app.
 */
@Composable
fun topBarSurfaceColor(): Color {
    val scheme = MaterialTheme.colorScheme
    val base = if (scheme.surface.luminance() < 0.5f) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest
    // Saver's still glass draws every bar in place, as opaque as its other still panes (STILL_ALPHA).
    return if (rememberGlassSpec() != null) base.copy(alpha = if (LocalGlassStill.current) STILL_ALPHA else 0.94f) else base
}

/** A fade from the page colour behind the status bar to nothing at the bar's bottom edge. */
@Composable
private fun Modifier.topBarFade(): Modifier {
    val surface = MaterialTheme.colorScheme.surface
    return background(Brush.verticalGradient(0f to surface.copy(alpha = 0.97f), 0.4f to surface.copy(alpha = 0.8f), 1f to Color.Transparent))
}

/**
 * Samsung's back chevron: 9.6 by 18dp, a 1.5dp stroke with round ends, where every Material chevron
 * is a 2.5dp stroke, a good half heavier. Drawn 1.3dp left of centre, as Samsung's is, since that
 * is where the eye puts a chevron's middle; mirroring right to left moves that the right way too.
 */
val BackChevron: ImageVector by lazy {
    ImageVector.Builder(
        name = "BackChevron",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = true,
    ).path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.5f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ) {
        moveTo(14.75f, 3.75f)
        lineTo(6.65f, 12f)
        lineTo(14.75f, 20.25f)
    }.build()
}
