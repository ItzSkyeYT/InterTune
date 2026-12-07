/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

    private val savesMade = MutableStateFlow(0)

    /**
     * Counted up at each Save in AI provider, a key typed or the one kept: a Save lifts the stop of a key or a model
     * turned down (TranslateAsking), the same key and model saved again too. In memory, as the stop is.
     */
    val saves: StateFlow<Int> = savesMade.asStateFlow()

    /** AI provider was saved. */
    fun saved() {
        savesMade.update { it + 1 }
    }
}

/**
 * What a translation is asked with, from the settings: the provider (a preset's id or Other), the [address] its
 * requests go to, the [model], the [language] (a tag), the key's version and the count of Saves in AI provider. A
 * refused key or model stops the asking until one of these changes (TranslateAsking).
 */
data class TranslateSetup(
    val provider: String,
    val address: String,
    val model: String,
    val language: String,
    val keyVersion: Int,
    val saves: Int = 0,
) {
    /** Whether there is something to ask: an address and a model. */
    val usable: Boolean get() = address.isNotBlank() && model.isNotBlank()

    /** The preset it is, or null for an address of the listener's. */
    val preset: TranslateProvider? get() = TranslateProviders.byId(provider)
}
