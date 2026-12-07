/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import kotlinx.coroutines.delay

/*
 * Long screenshots: Android's "Capture more", and One UI's Scroll capture, which asks the app the same way (on a
 * Galaxy S25 Ultra with One UI 8.5 it calls the app's ScrollCaptureCallback, as another app's recordings showed).
 *
 * Android asks the window for its scrolling content one piece at a time, and Compose answers for the list on screen
 * (ScrollCapture, Compose UI 1.10.3): it scrolls the list by the list's own semantics action, waits a frame, then
 * paints the part of the window where the piece now is. On the emulator on 6 Dec 2026 (experiments/scroll-capture)
 * two things of ours spoiled the pieces:
 *
 * - What floats over a list was painted with it. The lists run on under the bars, the mini player and the floating
 *   buttons, so those came out halfway down the long picture, over the rows they hid, and the scrollbar left
 *   stripes down its edge.
 * - Compose scrolls through nested scrolling, as a finger does, and a pull to refresh at the top of a list took the
 *   scroll for a pull. Compose counted it as scrolled, and the same rows came out two and three times, the spinner
 *   with them.
 *
 * So while Android captures, what floats over the lists is not drawn and pull to refresh stands aside. Nothing changes
 * at any other time.
 */

/**
 * Whether a long screenshot of the app is being taken now. Compose's own flag (LocalScrollCaptureInProgress) as
 * [LongScreenshotWatch] follows it, but never past a touch on the app or [LONGEST_MS]: a capture Android gives up on
 * halfway can leave the flag on. On the emulator a piece failed in Android's own code (a NullPointerException in
 * ScrollCaptureConnection.requestImage), the tool never ended the session, and the flag stayed on with the bars gone.
 */
object LongScreenshots {
    /** The longest a long screenshot is taken to last. Android's own tool takes seconds; One UI's goes on per tap. */
    const val LONGEST_MS = 60_000L

    private val taking = mutableStateOf(false)

    /** Read in a composition or where something is drawn, and either follows it. */
    val active: Boolean get() = taking.value

    /**
     * Compose's flag, as it turns. Applied in a snapshot of its own, which tells whatever draws from it at once: the
     * piece Compose draws next is already without what floats, the first piece too.
     */
    fun follow(on: Boolean) {
        if (taking.value != on) Snapshot.withMutableSnapshot { taking.value = on }
    }

    /** A finger or a key on the app: whatever the flag says, no long screenshot is being taken (MainActivity). */
    fun touched() = follow(false)
}

/** Follows Compose's flag for the window it is composed in ([LongScreenshots]), once, at the top of the window. */
@Composable
fun LongScreenshotWatch() {
    val capturing = LocalScrollCaptureInProgress.current
    // Nothing seen yet in a new window: its first value is taken too, so a window made again starts clear.
    val seen = remember { arrayOfNulls<Boolean>(1) }
    // As the composition that saw the flag turn is applied: before the piece Compose draws after that frame.
    SideEffect {
        if (seen[0] != capturing) {
            seen[0] = capturing
            LongScreenshots.follow(capturing)
        }
    }
    LaunchedEffect(capturing) {
        if (capturing) {
            delay(LongScreenshots.LONGEST_MS)
            LongScreenshots.follow(false)
        }
    }
}

/** Whether a long screenshot is being taken now ([LongScreenshots]), for what has to be told in a composition. */
@Composable
@ReadOnlyComposable
fun scrollCaptureInProgress(): Boolean = LongScreenshots.active

/**
 * Not drawn while Android takes a long screenshot, for what floats over a list. Still laid out where it is, so the
 * list under it does not move, and nothing is composed again: it is read where it is drawn. [hides] false keeps it
 * drawn: the search bar while it is open over the whole screen, which is then what is captured.
 */
@Composable
fun Modifier.hiddenWhileScrollCapture(hides: Boolean = true): Modifier {
    val hidesNow = rememberUpdatedState(hides)
    return this then remember(hidesNow) {
        Modifier.drawWithContent { if (!(hidesNow.value && LongScreenshots.active)) drawContent() }
    }
}

/**
 * Material 3's PullToRefreshBox (1.4.0) as it is written there, a box with the pull and the indicator drawn after the
 * content, but with the pull standing aside while Android takes a long screenshot, which the box cannot be told. Every
 * pull of the app is one of these: as a capture starts only the box is composed again, never the screen in it (on the
 * emulator the whole Library composing again as a capture began held its first pieces back).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuietPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    contentAlignment: Alignment = Alignment.TopStart,
    indicator: @Composable BoxScope.() -> Unit = {
        PullToRefreshDefaults.Indicator(
            modifier = Modifier.align(Alignment.TopCenter),
            isRefreshing = isRefreshing,
            state = state,
        )
    },
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier.pullToRefresh(
            isRefreshing = isRefreshing,
            state = state,
            enabled = !scrollCaptureInProgress(),
            onRefresh = onRefresh,
        ),
        contentAlignment = contentAlignment,
    ) {
        content()
        indicator()
    }
}
