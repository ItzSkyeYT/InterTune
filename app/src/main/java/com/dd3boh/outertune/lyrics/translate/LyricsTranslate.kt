/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import android.content.Context
import java.io.File

/**
 * Translate lyrics' parts on the phone (Unreleased.LYRICS_TRANSLATE), made once for the app: the key, the kept
 * translations and the client. Both files are in the app's no-backup folder, which Android leaves out of the cloud
 * backup and of a move to a new phone, and which the app's own backup never reads.
 */
object LyricsTranslate {
    /** The sealed key's file, in noBackupFilesDir. */
    const val KEY_FILE = "lyrics-translate.key"

    /** The kept translations' folder, in noBackupFilesDir. */
    const val CACHE_FOLDER = "lyrics-translations"

    @Volatile
    private var keyMade: TranslateKey? = null

    @Volatile
    private var cacheMade: TranslateCache? = null

    fun key(context: Context): TranslateKey = keyMade ?: synchronized(this) {
        keyMade ?: TranslateKey(File(context.applicationContext.noBackupFilesDir, KEY_FILE), KeystoreSeal).also { keyMade = it }
    }

    fun cache(context: Context): TranslateCache = cacheMade ?: synchronized(this) {
        cacheMade ?: TranslateCache(File(context.applicationContext.noBackupFilesDir, CACHE_FOLDER)).also { cacheMade = it }
    }

    val client: TranslateClient by lazy { TranslateClient(TranslateClient.http()) }
}

/**
 * What a translation is asked with, from the settings: the provider (a preset's id or Other), the [address] its
 * requests go to, the [model], the [language] (a tag) and the key's version. A refused key or model stops the asking
 * until one of these changes.
 */
data class TranslateSetup(
    val provider: String,
    val address: String,
    val model: String,
    val language: String,
    val keyVersion: Int,
) {
    /** Whether there is something to ask: an address and a model. */
    val usable: Boolean get() = address.isNotBlank() && model.isNotBlank()

    /** The preset it is, or null for an address of the listener's. */
    val preset: TranslateProvider? get() = TranslateProviders.byId(provider)
}
