/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import kotlin.math.abs
import kotlin.random.Random

/**
 * How high the bars on the playing song stand, from one redraw to the next (PlayingIndicator draws them).
 *
 * They move by the clock and not by the screen's frames, so how often they are drawn changes nothing in how they move.
 * They were three springs drawn on every frame the screen has: 88 a second on a Pixel 5 (12 Oct 2026), and each of
 * them a frame of the whole window. Now they are on the same springs at the moments they are drawn, thirty times a
 * second at most (RedrawPace), and calmer, as Battery use's Balanced has had them since 0.12.5, a step at each redraw.
 *
 * @param next the height a bar goes to next, for a test to say
 */
internal class PlayingBars(count: Int, private val next: () -> Float = { Random.nextFloat() * 0.9f + 0.1f }) {

    private class Bar {
        var height = START

        // On a spring: where it goes, and when it set off, by [clock].
        var move: TargetBasedAnimation<Float, AnimationVector1D>? = null
        var setOff = 0L

        // In steps: the height it goes to, and the steps left before it is given another.
        var target = START
        var steps = 0
    }

    private val bars = List(count) { Bar() }

    /** Time as the bars know it: the frames', without the stretches in which nothing asked them to move. */
    private var clock = 0L
    private var at = 0L
    private var playing: Boolean? = null
    private var calm = false

    val count: Int get() = bars.size

    /** How high bar [i] stands, 0 to 1. */
    fun height(i: Int): Float = bars[i].height

    /** Whether the music is paused and every bar is down where it rests: nothing is left to draw. */
    val atRest: Boolean get() = playing == false && bars.all { abs(REST - it.height) <= ARRIVED }

    /**
     * On to the frame at [nanos], [calm] or on their springs. True when a bar moved, and there is something to draw.
     */
    fun moveTo(nanos: Long, playing: Boolean, calm: Boolean): Boolean {
        clock += if (at == 0L) 0L else (nanos - at).coerceIn(0L, MOST_GAP_NANOS)
        at = nanos
        val fresh = this.playing != playing || this.calm != calm
        this.playing = playing
        this.calm = calm
        var moved = false
        for (i in bars.indices) {
            val bar = bars[i]
            val before = bar.height
            if (calm) step(bar, i, fresh, playing) else spring(bar, fresh, playing)
            if (bar.height != before) moved = true
        }
        return moved
    }

    /** Where they stand on Saver: a still picture of them moving while music plays, down when it doesn't. */
    fun stand(playing: Boolean) {
        this.playing = null
        for (i in bars.indices) bars[i].height = if (playing) STILL_HEIGHTS[i % STILL_HEIGHTS.size] else REST
    }

    /** The spring of each bar: to a height, a pause, and on to the next one. */
    private fun spring(bar: Bar, fresh: Boolean, playing: Boolean) {
        var move = bar.move
        if (fresh || move == null) {
            // From where it stands and as fast as it is going, as a spring that is told of another height on its way.
            val into = clock - bar.setOff
            val going = move?.takeIf { into < it.durationNanos }
            move = springTo(if (playing) next() else REST, from = going?.getValueFromNanos(into) ?: bar.height, speed = going?.getVelocityVectorFromNanos(into))
            bar.move = move
            bar.setOff = clock
        }
        while (playing && clock - bar.setOff >= move!!.durationNanos + PAUSE_NANOS) {
            bar.setOff += move.durationNanos + PAUSE_NANOS
            move = springTo(next(), from = move.targetValue)
            bar.move = move
        }
        bar.height = move!!.getValueFromNanos(clock - bar.setOff)
    }

    private fun springTo(target: Float, from: Float, speed: AnimationVector1D? = null) =
        TargetBasedAnimation(SPRING, Float.VectorConverter, from, target, speed)

    /**
     * A step of the calmer bars. Each goes most of the way to a new height in about the time the spring takes, on a
     * beat of its own, and a bar that has arrived stays where it is until its next one.
     */
    private fun step(bar: Bar, i: Int, fresh: Boolean, playing: Boolean) {
        if (fresh) {
            bar.target = bar.height
            bar.steps = i * 2
            bar.move = null
        }
        if (bar.steps <= 0) {
            bar.target = if (playing) next() else REST
            bar.steps = STEPS_TO_TARGET
        }
        bar.steps--
        val gap = bar.target - bar.height
        if (abs(gap) > ARRIVED) bar.height += gap * STEP_SHARE
    }

    companion object {
        /** Where they start, before they ever moved. */
        const val START = 0.1f

        /** Where a paused song's bars rest. */
        const val REST = 0.15f

        /** Animatable's own spring for a number, which moved them while they were drawn on every frame. */
        private val SPRING = spring(visibilityThreshold = Spring.DefaultDisplacementThreshold)

        /**
         * How long a bar on its spring stands at a height: the 50 ms it always waited, and about the frame it then
         * waited for, half before and half after.
         */
        const val PAUSE_NANOS = 60_000_000L

        /** The most time one frame makes up for: under the player, or in another app, they do not run on. */
        const val MOST_GAP_NANOS = 100_000_000L

        /** Steps each height of the calmer bars is kept for, 233 ms: the 200 ms or so the spring takes to get there, and its pause. */
        private const val STEPS_TO_TARGET = 7

        /** How much of the way left each step goes: after six, all but a sixty-fourth of it. */
        private const val STEP_SHARE = 0.5f

        /** Close enough to its height that a bar stops moving, and draws nothing until its next one. */
        const val ARRIVED = 0.004f

        private val STILL_HEIGHTS = floatArrayOf(0.55f, 0.95f, 0.7f)
    }
}
