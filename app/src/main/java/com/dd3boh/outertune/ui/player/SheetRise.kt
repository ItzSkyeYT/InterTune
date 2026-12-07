/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

/**
 * Whether the player sheet is coming up, for the page under it: a text field there loses the focus as soon as it does,
 * or its cursor's round handle, a little window of its own, stays drawn over the player (Ti-Die, #167).
 *
 * The sheet's progress is measured from its collapsed height, and the state that holds both is made anew whenever the
 * sheet's bounds change (rememberBottomSheetState). A new state starts where the old one left the sheet, so for a moment
 * it can read above its own collapsed height with nobody moving it, until it has settled there. On Android 10 the
 * keyboard does that each time it comes or goes: the system bars' bottom inset (systemBarsIgnoringVisibility) reads 0
 * for a moment, the collapsed height drops by the navigation bar, 180 to 132 dp, and the sheet still at 180 reads 0.08
 * above it. Taking the focus then closed the search's keyboard a moment after it opened, whenever a song was in the
 * player (#351, measured on an Android 10 emulator).
 *
 * So the sheet counts as coming up only once this state has been seen at rest: at its collapsed height or below it.
 * One per state.
 */
internal class SheetRise {
    private var rested = false

    /** Each change of whether the sheet is above its collapsed height: true when the page's focus is to go now. */
    fun up(above: Boolean): Boolean {
        if (!above) {
            rested = true
            return false
        }
        return rested
    }
}
