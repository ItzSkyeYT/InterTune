/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import sh.calvin.reorderable.DragGestureDetector

/**
 * The queue's row in the listener's hand, dragged by its handle: which one, by its key, and where the finger has its top,
 * in pixels down the list on screen, whatever the list scrolls by under it. The reorder library knows both and keeps
 * them to itself; the song held at an edge needs them (QueueHeld.holds, QueueHeld.beside). The last row taken stays the one
 * until the next: let go, it still glides to its place.
 */
@Stable
internal class QueueHand {
    var row by mutableStateOf<Int?>(null)
        private set
    var top by mutableFloatStateOf(0f)
        private set

    /** The finger takes the row [key], its top [at] down the list. */
    fun takes(key: Int, at: Int) {
        row = key
        top = at.toFloat()
    }

    /** The finger moves the row [by] pixels, down when positive. */
    fun moves(by: Float) {
        top += by
    }

    /** The library's own drag, each movement told to [moves] as well. One for every row, and always the same: a handle keeps the one it was first touched with. */
    val drag: DragGestureDetector = object : DragGestureDetector {
        override suspend fun PointerInputScope.detect(
            onDragStart: (Offset) -> Unit,
            onDragEnd: () -> Unit,
            onDragCancel: () -> Unit,
            onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
        ) {
            with(DragGestureDetector.Press) {
                this@detect.detect(onDragStart, onDragEnd, onDragCancel) { change, by ->
                    onDrag(change, by)
                    moves(by.y)
                }
            }
        }
    }
}
