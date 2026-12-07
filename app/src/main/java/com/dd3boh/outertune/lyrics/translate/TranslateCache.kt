/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File

/**
 * The translations kept on the phone (Unreleased.LYRICS_TRANSLATE), so that a song is translated once for each
 * language and shows its translation at once after, offline too. One small file for each lyrics and language, in
 * [dir], named by LyricsTranslation.cacheKey: the lines and the model that translated them. The app keeps it in its
 * no-backup folder, out of every backup and every move to another phone.
 */
class TranslateCache(private val dir: File) {

    /** A translation kept: each line's, by the line, and the model that wrote it. */
    data class Kept(val model: String, val lines: Map<String, String>)

    /** The translation kept under [key], or null for none, or one that cannot be read. */
    @Synchronized
    fun read(key: String): Kept? {
        val file = fileOf(key) ?: return null
        if (!file.isFile) return null
        return runCatching {
            val root = Json.parseToJsonElement(file.readText()) as JsonObject
            val model = (root["model"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val lines = (root["lines"] as JsonObject).mapValues { (it.value as JsonPrimitive).content }
            Kept(model, lines)
        }.getOrNull()
    }

    /** Keeps [kept] under [key], over whatever was there: written whole or not at all. */
    @Synchronized
    fun write(key: String, kept: Kept) {
        val file = fileOf(key) ?: return
        val text = buildJsonObject {
            put("model", kept.model)
            putJsonObject("lines") { for ((line, translation) in kept.lines) put(line, translation) }
        }.toString()
        runCatching {
            dir.mkdirs()
            val part = File(dir, file.name + ".part")
            part.writeText(text)
            if (!part.renameTo(file)) {
                part.delete()
            }
        }
    }

    @Synchronized
    fun forget(key: String) {
        fileOf(key)?.delete()
    }

    private fun fileOf(key: String): File? = if (KEY.matches(key)) File(dir, "$key.json") else null

    private companion object {
        // A cache key, and nothing that could name a file elsewhere.
        val KEY = Regex("[0-9a-f]{64}")
    }
}
