/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import com.dd3boh.outertune.utils.AddressBook

/**
 * The wiki's pages, on intertune.app, where the wiki is read now (the GitHub wiki is its source,
 * not where people are sent). Each page's name is its file in the wiki's sources, lower case. The
 * wiki is where the signed address book says (AddressBook).
 */
object WikiLinks {
    val HOME: String get() = AddressBook.current.wiki
    val AUDIO_OFFLOAD: String get() = HOME + "audio-offload/"
    val HEAD_TRACKING: String get() = HOME + "head-tracking/"
}
