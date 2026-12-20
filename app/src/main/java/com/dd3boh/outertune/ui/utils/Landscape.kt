/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.min
import androidx.compose.ui.window.DialogWindowProvider
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.constants.MiniPlayerHeight
import com.dd3boh.outertune.constants.Unreleased

/**
 * What a phone on its side gets instead of the upright layout pulled to twice its width.
 *
 * One rule is behind every number here: nothing is drawn wider than it is upright. A song row,
 * the search pill and the mini player are all made for a width of about 400dp. At 900dp they are
 * the same things with a hole in the middle, the title at one edge of the screen and its menu at
 * the other, and the height they cost is the same, in a window that has less than half of it. So
 * a wide, short window is laid out as two upright widths side by side: lists run two rows
 * abreast, the floating panels keep the width they have upright, and a page under a header (an
 * album, a playlist) puts the header in one half and the songs in the other.
 *
 * A window is on its side when it is short, under 480dp, which is the compact height class the
 * slim navigation bar already goes by, and at least 600dp wide. A phone held upright is never
 * that wide. A pop up window is short without being wide. None of them sees any of this, and
 * neither does anyone while [Unreleased.LANDSCAPE] is off.
 *
 * A tablet on its side ([tablet]) is taller than that, and was the upright layout pulled to
 * three times its width: Play and Shuffle 700dp wide, the Home tiles 290dp apart, an artist's
 * picture the whole first screen (3 Dec 2026, a Galaxy Tab S9 FE). It is laid out as a phone on
 * its side is ([wide]), and keeps what only a short window needs (a slim handle, a dialog that
 * shrinks for the keyboard) as it was. A phone is never a tablet: its short side is under 600dp.
 *
 * MainActivity measures the window once and hands this down as [LocalLandscape]. Everything a
 * screen asks of it is arithmetic on the numbers below, so LandscapeTest can check it without a
 * screen.
 */
@Immutable
data class Landscape(
    val windowWidth: Dp,
    val windowHeight: Dp,
    val enabled: Boolean = Unreleased.LANDSCAPE,
    /** A tablet's mini player docked as a bar along the foot of the page ([DOCKED_MINI_ON_TABLET]). */
    val dockedMiniOnTablet: Boolean = DOCKED_MINI_ON_TABLET,
) {
    /** Whether the window is on its side, and so whether anything below differs from upright. */
    val active: Boolean = enabled && windowHeight < ShortHeight && windowWidth >= MinWidth

    /** A tablet on its side: [TabletMinSide] tall at the least, and wider than tall. Upright it keeps its layout. */
    val tablet: Boolean = enabled && windowHeight >= TabletMinSide && windowWidth > windowHeight

    /** Laid out as two upright widths side by side: a phone on its side ([active]) or a tablet on its side ([tablet]). */
    val wide: Boolean = active || tablet

    /**
     * A tablet's mini player docked: a bar along the foot of the page, as wide as the page, the page ending above it, its
     * song and buttons at [PanelMaxWidth] in its middle. Otherwise, where the window is [wide], it is a panel of that width
     * ([panelSpan]), the page going on around it.
     */
    val dockedMini: Boolean = tablet && dockedMiniOnTablet

    /** The mini player is a floating panel of its upright width ([panelSpan]): on a phone's side, and a tablet's unless [dockedMini]. */
    val panelMini: Boolean = wide && !dockedMini

    /**
     * A tablet's mini player floating: a rounded panel of [PanelMaxWidth] in the middle of the page, under the search pill,
     * [FloatingMiniLift] above the gesture bar, the page going on around it and ending [FloatingMiniLift] above it
     * ([miniPlayerRoom]); the player opens out of it. His pick of 20 Dec 2026, B of three, after the docked bar on his Tab S4:
     * "i dont like the wide player bar... it looks badly optimised". A phone on its side keeps its panel under the second
     * half of the page.
     */
    val floatingMini: Boolean = tablet && !dockedMini

    /**
     * What the page leaves at its foot for the mini player, over the system's bars: its height, and where it floats on a
     * tablet ([floatingMini]) the gap under it and the same again above it, so a list's last row ends clear of it.
     */
    val miniPlayerRoom: Dp = if (floatingMini) MiniPlayerHeight + FloatingMiniLift * 2 else MiniPlayerHeight

    /**
     * How many rows of a list go side by side in [width]: two once each has [ListColumnMinWidth],
     * which is a narrow phone held upright, and never more, because a third column on the widest
     * phones would be the only place the app has three of anything.
     */
    fun listColumns(width: Dp): Int =
        if (wide && width >= ListColumnMinWidth * 2) 2 else 1

    /** The width a floating panel (the search pill, the mini player) takes of the [available] width. */
    fun panelWidth(available: Dp): Dp =
        if (wide) min(available, PanelMaxWidth) else available

    /**
     * Where the mini player sits in a window with the navigation rail and the cutout taking
     * [left] and [right] of it: its left edge and its width. Upright it is the whole width, as
     * it always was.
     *
     * Where the page has two halves (the test for two rows abreast) it sits under the second
     * one, the right unless [rtl], and is no wider than it. In the middle of the page it lay
     * across the join, and on any phone under about 430dp tall that put it over the buttons of
     * a header standing in the first half. Where the page is one column it is in the middle.
     * A tablet's floating panel ([floatingMini]) is in the middle of the page too, under the
     * search pill: there the header's half ends above it ([headerPaneInsets]).
     */
    fun panelSpan(left: Dp, right: Dp, rtl: Boolean = false): Pair<Dp, Dp> {
        val available = (windowWidth - left - right).coerceAtLeast(0.dp)
        val halves = listColumns(available) > 1 && !floatingMini
        val width = if (halves) min(PanelMaxWidth, available / 2) else panelWidth(available)
        val spare = available - width
        val start = when {
            !halves -> left + spare / 2
            rtl -> left
            else -> left + spare
        }
        return Pair(start, width)
    }

    /**
     * The widest a single column of text (a settings page) is drawn. Upright it is [upright], the
     * cap the page already had. On its side it is [ReadingMaxWidth]: a label and the switch that
     * belongs to it should not be a hand's width apart. A page that asks for no cap gets none.
     */
    fun readingWidth(upright: Dp): Dp =
        if (active && upright.isSpecified) min(upright, ReadingMaxWidth) else upright

    /**
     * The widest a card that has a line of the page to itself is drawn (the summary on Stats in
     * a week too thin for the card that stands beside it). On its side that is the width a page
     * of settings has: the card ran from the rail to the far edge with its three lines of text
     * in one corner. Upright it has no cap, as before.
     */
    fun cardWidth(): Dp = readingWidth(Dp.Infinity)

    /**
     * The side of the cover in a header that stands beside its list, with [room] left for it in
     * the header's half once the column next to it has what it needs (a playlist's row of five
     * buttons is 240dp). The cover gives way to the column: kept at its size it was the whole
     * first line of a half 360dp wide, the column went under it, and in a window 400dp tall that
     * put Play and Shuffle below the edge. Under [HeaderCoverMin] it would be a thumbnail, so
     * with less [room] than that it keeps its size and the column goes under it as before.
     * Upright, and with no [room] named, it is [upright].
     */
    fun headerCover(upright: Dp, room: Dp): Dp =
        if (wide && room.isSpecified && room >= min(HeaderCoverMin, upright)) min(room, upright) else upright

    companion object {
        /**
         * The mini player on a tablet on its side: false floats it, a rounded panel of a phone's width in the middle of the
         * page, the page going on around it ([floatingMini]: B, his pick of 20 Dec 2026 once the bar was on his Tab S4);
         * true docks it as a bar along the foot of the page, the page ending above it, its song and buttons at a phone's
         * width in its middle (his pick of 19 Dec 2026 from the 3 Dec sheet, "badly optimised" on his tablet a day later).
         */
        const val DOCKED_MINI_ON_TABLET = false

        /**
         * How far a tablet's floating mini player ([floatingMini]) stands above the system's bar at the foot of the window
         * (the gesture handle, the taskbar or the buttons), and the page's end above it: what a phone on its side lifts its
         * panel by where it has no gesture bar.
         */
        val FloatingMiniLift = 8.dp

        /** Under this the window is short: Material's compact height class. */
        val ShortHeight = 480.dp

        /** At least this wide, or it is a small window and not a phone on its side. */
        val MinWidth = 600.dp

        /** A tablet's short side at the least, Android's own line for one (sw600dp), and more than any phone's. */
        val TabletMinSide = 600.dp

        /** A floating panel upright on a large phone, less its gutters. */
        val PanelMaxWidth = 440.dp

        /** The narrowest a song row is drawn: a small phone held upright. */
        val ListColumnMinWidth = 320.dp

        /** A settings row upright on a large phone, with a little to spare. */
        val ReadingMaxWidth = 600.dp

        /** The smallest a header's cover is drawn: two thirds of what it is upright. */
        val HeaderCoverMin = 96.dp

        /**
         * The shape of a header's picture (an artist's) in its half of the window, where the 4:3
         * it has upright would be as tall as the window and push the buttons under the mini player.
         */
        const val HeaderPictureRatio = 16f / 9

        /**
         * The window's width in pixels for everything above: what is laid out, where that is
         * less than the [container] the system gives for the window.
         *
         * Before Android 15 a window stops short of a camera cutout on a short edge unless it
         * asks to go under it, and this one does not ask. A Pixel 5 on its side is laid out
         * 2204 px wide, clear of the camera, while the system's size for the window is the whole
         * 2340. Measured against that, the mini player's panel ended 49.5dp past the right edge,
         * and its Next button with it. [laidOut] is 0 until the first layout and may be a turn
         * old, so it is believed only when it is the narrower of the two.
         */
        fun laidOutWidth(container: Int, laidOut: Int): Int = if (laidOut in 1 until container) laidOut else container

        /** A window nothing is done for: what previews and tests get. */
        val Upright = Landscape(0.dp, 0.dp, enabled = false)
    }
}

/** The window's shape, from MainActivity. [Landscape.Upright] where nothing provides one. */
val LocalLandscape = staticCompositionLocalOf { Landscape.Upright }

/**
 * How many rows abreast a list that fills the page gets: [Landscape.listColumns] of the window,
 * less what the rail and the cutout take of it.
 */
@Composable
fun rememberListColumns(): Int {
    val landscape = LocalLandscape.current
    if (!landscape.wide) return 1
    val insets = LocalPlayerAwareWindowInsets.current
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        landscape.listColumns(
            landscape.windowWidth - insets.getLeft(this, direction).toDp() - insets.getRight(this, direction).toDp()
        )
    }
}

/**
 * Whether a page's header stands beside its list ([HeaderBesideList]) and not above it: where
 * the window has two upright widths to give, which is the test for two rows abreast. A small
 * phone on its side has not, and keeps its header above its list.
 */
@Composable
fun rememberHeaderBeside(): Boolean = rememberListColumns() > 1

/**
 * The width of the header's half of [HeaderBesideList], for a header that fits itself to it
 * ([Landscape.headerCover]). Unspecified where the header is above its list, as it is upright.
 */
@Composable
fun rememberHeaderPaneWidth(): Dp {
    if (!rememberHeaderBeside()) return Dp.Unspecified
    val landscape = LocalLandscape.current
    val insets = LocalPlayerAwareWindowInsets.current
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        (landscape.windowWidth - insets.getLeft(this, direction).toDp() - insets.getRight(this, direction).toDp()) / 2
    }
}

/**
 * The rows of a list, [columns] abreast.
 *
 * With one column this is itemsIndexed and nothing else, so an upright list is the list it was.
 * With more, each lazy item is a line of [columns] rows sharing the width, each in a box of its
 * own, since a row (a song with its swipe) does not pass its modifier to its outermost layout.
 * The index is the row's place in [items] either way: that is what a tap plays from.
 */
inline fun <T> LazyListScope.itemsInColumns(
    items: List<T>,
    columns: Int,
    noinline key: (index: Int, item: T) -> Any,
    crossinline contentType: (index: Int, item: T) -> Any? = { _, _ -> null },
    crossinline itemContent: @Composable LazyItemScope.(index: Int, item: T) -> Unit,
) {
    if (columns <= 1) {
        itemsIndexed(items = items, key = key, contentType = contentType) { index, item ->
            itemContent(index, item)
        }
        return
    }
    val lines = (items.size + columns - 1) / columns
    items(
        count = lines,
        key = { line -> key(line * columns, items[line * columns]) },
        contentType = { line -> contentType(line * columns, items[line * columns]) },
    ) { line ->
        Row(Modifier.fillMaxWidth()) {
            for (column in 0 until columns) {
                val index = line * columns + column
                // The last line of an odd list keeps its half: the other is an empty box.
                Box(Modifier.weight(1f)) {
                    if (index < items.size) itemContent(index, items[index])
                }
            }
        }
    }
}

/**
 * Two things that each ask for the whole width, on one line with a half each: the filter chips
 * and the sort row of a library screen, which upright are two lines one above the other.
 *
 * On a tablet the red banner that asks for the storage permission, which a library screen draws
 * above its chips, is not drawn in the first half ([LocalBannerInPlace]): it ran half the page
 * there, with the sort row standing in the middle of its height beside it (3 Dec 2026). [banner],
 * where a screen gives one, stands across the whole width above the line instead. A phone on its
 * side keeps it in its half, as it was.
 */
@Composable
fun SideBySide(first: @Composable () -> Unit, second: @Composable () -> Unit, banner: (@Composable () -> Unit)? = null) {
    val tablet = LocalLandscape.current.tablet
    val line = @Composable {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.weight(1f)) {
                if (tablet) CompositionLocalProvider(LocalBannerInPlace provides false) { first() } else first()
            }
            Box(Modifier.weight(1f)) { second() }
        }
    }
    if (tablet && banner != null) {
        Column(Modifier.fillMaxWidth()) {
            banner()
            line()
        }
    } else line()
}

/** Whether a library screen's storage banner is drawn where it stands: not in the first half of a tablet's [SideBySide]. */
val LocalBannerInPlace = staticCompositionLocalOf { true }

/**
 * A page under a header (an album, a playlist, an artist) on a phone on its side. Upright the
 * header is the first row of the list. In a short window that row is all the window shows, and
 * the songs start below its edge, so here it stands in the left half, scrolling by itself where it
 * is taller than the window, and the list has the right half to itself.
 *
 * With no [header] the list has the whole width: a playlist being searched, whose header is gone
 * from above it upright too. [list] is handed the modifier that makes it its half, and pads its
 * own content with [paneInsets]. [headerInsets] is what the header keeps clear of.
 */
@Composable
fun HeaderBesideList(
    header: (@Composable () -> Unit)?,
    headerInsets: WindowInsets = headerPaneInsets(),
    /**
     * A header that stacks on a tablet (HeaderTop: an album's, a playlist's): there its half has a column of its own, no
     * wider than [HeaderMaxWidth] and its padding, in the middle of the half both ways, with the height it may fill
     * ([LocalHeaderRoom]). An artist's picture, which fills its half, does not ask for it.
     */
    stacked: Boolean = false,
    list: @Composable (Modifier) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
    ) {
        if (header != null) {
            if (stacked && LocalLandscape.current.tablet) {
                StackedHeaderPane(headerInsets, header)
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .windowInsetsPadding(headerInsets)
                ) { header() }
            }
        }
        list(Modifier.weight(1f))
    }
}

/**
 * A tablet's half for a stacked header ([HeaderBesideList]): the header in a column at most [HeaderMaxWidth] wide, less
 * its 12dp padding either side, in the middle of the half both ways once it fits, scrolling where it does not; where the
 * half is barely wider than the column, it starts where the back button does ([stackedColumnStart]). The half held a
 * phone's header in its top corner, a 144dp cover with the title beside it, and then nothing down to the foot of the
 * screen (3 Dec 2026).
 */
@Composable
private fun RowScope.StackedHeaderPane(headerInsets: WindowInsets, header: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
        val density = LocalDensity.current
        val room = with(density) { maxHeight - headerInsets.getTop(this).toDp() - headerInsets.getBottom(this).toDp() }
        val column = min(maxWidth, HeaderMaxWidth + HeaderPadding * 2)
        val start = stackedColumnStart(half = maxWidth, column = column)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(headerInsets)
        ) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = room)
            ) {
                Box(Modifier.padding(start = start).width(column)) {
                    CompositionLocalProvider(LocalHeaderRoom provides HeaderRoom(height = room - HeaderPadding * 2)) { header() }
                }
            }
        }
    }
}

/**
 * How far into its [half] a stacked header's [column] starts: in the middle, or at the half's edge where the middle would
 * leave its edge less than [BackButtonSnap] from the back button's. The button's circle stands 12dp in from the page's
 * edge (BackButtonSurface), as the column's content does from the column's ([HeaderPadding]), so at the half's edge the
 * two line up. At 960x600 the middle missed the button by 8dp, which reads as a slip (3 Dec 2026); at 1536x960 the
 * column is 152dp in, plainly the middle.
 */
internal fun stackedColumnStart(half: Dp, column: Dp): Dp {
    val middle = (half - column) / 2
    return if (middle < BackButtonSnap) 0.dp else middle
}

/** Under this a stacked header's column, centred, would just miss the back button's edge: it lines up with it instead. */
private val BackButtonSnap = 24.dp

/** The widest a stacked header's column is on a tablet ([HeaderTop]): its cover's side at the most. */
val HeaderMaxWidth = 400.dp

/** The padding round a page's header, the 12dp every header here has. */
private val HeaderPadding = 12.dp

/** What a header stacked on a tablet ([StackedHeaderPane]) may fill: the height its half has inside its padding. */
@Immutable
data class HeaderRoom(val height: Dp)

/** Given to a header in a tablet's half (HeaderBesideList with stacked); null upright and on a phone on its side. */
val LocalHeaderRoom = staticCompositionLocalOf<HeaderRoom?> { null }

/**
 * A page's cover with its title and its buttons ([info]), and what the page puts under them ([below]: Play and Shuffle,
 * a switch, Mix), 12dp apart. Upright and on a phone on its side it is what it always was: the cover at [upright], [info]
 * beside it [gap] away, [below] under the two. In a tablet's half beside the list ([LocalHeaderRoom]) the cover is large
 * and above them, as the music apps lay out a tablet: as wide as the header's column ([HeaderMaxWidth] at the most), and
 * smaller where the height would leave anything under it out of sight. [below] counts as it is laid out, whatever it
 * holds: a guess of Play's row alone left a local playlist's Mix row under the gesture bar at 960x600 (3 Dec 2026).
 * Smaller, the cover keeps to the column's edge, where the title starts. Where that would make it smaller than beside the
 * title, it stands beside the title again, at [upright]. [cover] is handed its side.
 */
@Composable
fun HeaderTop(
    upright: Dp,
    gap: Dp,
    cover: @Composable (side: Dp) -> Unit,
    info: @Composable ColumnScope.() -> Unit,
    below: @Composable ColumnScope.() -> Unit = {},
) {
    val room = LocalHeaderRoom.current
    if (room == null) {
        Column(verticalArrangement = Arrangement.spacedBy(BelowGap)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                cover(upright)
                Column(verticalArrangement = Arrangement.Center) { info() }
            }
            below()
        }
        return
    }
    SubcomposeLayout { constraints ->
        val width = constraints.maxWidth
        val loose = Constraints(maxWidth = width)
        val belowPlaced = subcompose("below") { Column(verticalArrangement = Arrangement.spacedBy(BelowGap)) { below() } }
            .map { it.measure(loose) }
        val belowHeight = belowPlaced.maxOfOrNull { it.height } ?: 0
        // Its gap only where it holds something: a playlist with no songs has no Play.
        val belowGap = if (belowHeight > 0) BelowGap.roundToPx() else 0
        val infoPlaced = subcompose("info") { Column(verticalArrangement = Arrangement.Center) { info() } }.map { it.measure(loose) }
        val infoHeight = infoPlaced.maxOfOrNull { it.height } ?: 0
        val gapPx = StackedGap.roundToPx()
        val side = stackedCoverSide(width, room.height.roundToPx() - belowGap - belowHeight, infoHeight, gapPx, upright.roundToPx())
        if (side != null) {
            val coverPlaced = subcompose("cover") { cover(side.toDp()) }.map { it.measure(loose) }
            val coverHeight = coverPlaced.maxOfOrNull { it.height } ?: 0
            val infoTop = coverHeight + gapPx
            val belowTop = infoTop + infoHeight + belowGap
            layout(width, belowTop + belowHeight) {
                coverPlaced.forEach { it.placeRelative(0, 0) }
                infoPlaced.forEach { it.placeRelative(0, infoTop) }
                belowPlaced.forEach { it.placeRelative(0, belowTop) }
            }
        } else {
            // Beside the title, as upright: the title measured again at the width the cover leaves it. The one measured
            // across the column above is not placed.
            val besideSide = minOf(upright.roundToPx(), width)
            val coverPlaced = subcompose("cover") { cover(besideSide.toDp()) }.map { it.measure(loose) }
            val coverWidth = coverPlaced.maxOfOrNull { it.width } ?: 0
            val coverHeight = coverPlaced.maxOfOrNull { it.height } ?: 0
            val gapBeside = gap.roundToPx()
            val besideConstraints = Constraints(maxWidth = (width - coverWidth - gapBeside).coerceAtLeast(0))
            val besidePlaced = subcompose("info beside") { Column(verticalArrangement = Arrangement.Center) { info() } }
                .map { it.measure(besideConstraints) }
            val besideHeight = besidePlaced.maxOfOrNull { it.height } ?: 0
            val rowHeight = maxOf(coverHeight, besideHeight)
            val belowTop = rowHeight + belowGap
            layout(width, belowTop + belowHeight) {
                coverPlaced.forEach { it.placeRelative(0, (rowHeight - it.height) / 2) }
                besidePlaced.forEach { it.placeRelative(coverWidth + gapBeside, (rowHeight - it.height) / 2) }
                belowPlaced.forEach { it.placeRelative(0, belowTop) }
            }
        }
    }
}

/** Between a stacked header's cover and its title. */
private val StackedGap = 16.dp

/** Between a header's title and what it puts under it ([HeaderTop]'s below), and between those: the pages' own 12dp. */
private val BelowGap = 12.dp

/**
 * A stacked header's cover side in px: the column's [width], or what the [room] leaves once the title and the rest
 * ([infoHeight]) and the [gap] have theirs, the smaller. Null where that is less than the cover has beside the title
 * ([upright], or the column's width if narrower): it stands beside the title then, at that size, and the half scrolls
 * where even that is too tall.
 */
internal fun stackedCoverSide(width: Int, room: Int, infoHeight: Int, gap: Int, upright: Int): Int? {
    val side = minOf(width, room - infoHeight - gap)
    return if (side >= minOf(upright, width)) side else null
}

/**
 * What the list's half of [HeaderBesideList] keeps clear of above and below: the mini player,
 * and the top bar. With [underTopBar] false it is the status bar alone above, for a half the bar
 * has nothing floating over: an album's songs, whose bar is the back button and stands over the
 * other half. Such a list starts with [paneTop].
 */
@Composable
fun paneInsets(underTopBar: Boolean = true): WindowInsets {
    val insets = LocalPlayerAwareWindowInsets.current
    return if (underTopBar) {
        insets.only(WindowInsetsSides.Vertical)
    } else {
        WindowInsets.systemBars.only(WindowInsetsSides.Top).add(insets.only(WindowInsetsSides.Bottom))
    }
}

/**
 * What the header's half of [HeaderBesideList] keeps clear of. Below it is the gesture bar and
 * no more on a phone: the mini player sits under the other half ([Landscape.panelSpan]) and is
 * never over this one, and a header that left room for it all the same lost 64dp of a window
 * that has 400, which on most phones is the difference between its Play button being in sight
 * and not. On a tablet it is the mini player as well, which stands over both halves. Above it
 * is the top bar, or nothing with [underTopBar] false, for a picture that runs up under the
 * status bar as it does upright.
 */
@Composable
fun headerPaneInsets(underTopBar: Boolean = true): WindowInsets {
    // On a tablet the mini player stands over this half too, docked under both halves (Landscape.dockedMini) or floating in
    // the middle of the page across the join (Landscape.floatingMini), and this one ends above it.
    val bottom = if (LocalLandscape.current.tablet) LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)
    else WindowInsets.systemBars.only(WindowInsetsSides.Bottom)
    return if (underTopBar) {
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top).add(bottom)
    } else {
        bottom
    }
}

/**
 * The first row of a list whose first row would otherwise be a song: a small gap under the
 * status bar, and the row the list holds on to. A lazy list keeps its first visible row where it
 * is when rows arrive above it. Upright that row is the header. With a song there instead, an
 * album whose first songs were the last to load opened scrolled down to the one that came first.
 */
fun LazyListScope.paneTop() {
    item(key = "pane top", contentType = "pane top") {
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Called inside a dialog: on a phone on its side its window shrinks to what the keyboard leaves.
 *
 * Left alone, a dialog's window keeps its height and is moved up just far enough for the field
 * being typed in to clear the keyboard, so whatever is under the field (Cancel and OK) stays
 * behind it. Upright that is a dialog with room to spare. In a window with 130dp between the
 * status bar and the keyboard it is every dialog with a field. Shrunk, the dialog is laid out in
 * the height that is left, and can scroll in it. Upright the window is not touched, unless
 * [always] says so.
 */
@Composable
fun DialogAboveKeyboard(always: Boolean = false) {
    // A dialog that fills the screen, like a poll, needs it upright too: moved up, its top went
    // under the status bar and its Send button stayed behind the keyboard.
    if (!always && !LocalLandscape.current.active) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    DisposableEffect(window) {
        val before = window.attributes.softInputMode
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { window.setSoftInputMode(before) }
    }
}
