/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.graphics.Paint
import java.util.concurrent.ConcurrentHashMap

private val known = ConcurrentHashMap<String, Boolean>()

/**
 * Whether this phone has the picture for [emoji]: an Android older than the emoji shows an empty box, or its parts side by
 * side. Asked once for each.
 */
fun canDraw(emoji: String): Boolean {
    // Whatever other phones send comes through here too.
    if (known.size > 500) known.clear()
    return known.getOrPut(emoji) { Paint().hasGlyph(emoji) }
}
