/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import kotlin.math.roundToInt

/**
 * The player's seek bar while the song plays on by itself: laid out once, and its line and thumb drawn from there on.
 *
 * Material's slider lays its thumb out at each value it is given, and Compose takes whatever is laid out in another place for
 * motion: it asked Android for the fastest rate the screen has at each tick, twice a second for a thumb that moves two pixels
 * (his S25U's log of 20 Oct 2026, 16:18: exactly two a second, the player open and nothing touched). So between two touches
 * the slider keeps the value it was laid out at ([laid]) and the thumb is moved on from there as a drawing ([shift]), to the
 * very pixel it would have been laid out at. While a finger or a key moves the bar it is laid out at each step, as before.
 */
internal class SeekTicks {
    private var laidAt = -1L

    /** Where the bar is to be laid out for a song at [live], in ms: there while it is being moved, else where it last was. */
    fun laid(live: Long, moved: Boolean): Long {
        if (moved || laidAt < 0L) laidAt = live
        return laidAt
    }

    companion object {
        /** How far, in px, a thumb laid out for [laid] is from its place for [live], on a track [track] px long for [length] ms. */
        fun shift(laid: Long, live: Long, length: Long, track: Int): Float {
            if (length <= 0L || track <= 0) return 0f
            fun place(at: Long) = (track * (at.toFloat() / length.toFloat()).coerceIn(0f, 1f)).roundToInt()
            return (place(live) - place(laid)).toFloat()
        }
    }
}
