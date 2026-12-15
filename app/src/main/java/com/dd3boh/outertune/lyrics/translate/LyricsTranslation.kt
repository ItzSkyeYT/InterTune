/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.buildJsonObject
import com.dd3boh.outertune.db.entities.LyricsEntity.Companion.isNoLyrics
import org.akanework.gramophone.logic.utils.SemanticLyrics
import java.security.MessageDigest
import java.util.Locale

/**
 * Translate lyrics (Unreleased.LYRICS_TRANSLATE): what is asked of the listener's AI provider, and how its answer is
 * read back. Plain Kotlin, so every rule here runs in a unit test.
 *
 * The ask is the lyrics' sung lines, each once and numbered, with the song's title and artist and the language to
 * translate to. The answer is read back by those numbers, so a model that adds a sentence before its answer, puts it
 * in a code block or numbers it "1." instead of "1:" is still understood. The body is the model and the messages and
 * nothing else: some models turn a request down for a temperature or a max_tokens they do not take.
 */
object LyricsTranslation {
    /** Lines in one request at most: a long song goes in a few, so no answer runs past what a model writes at once. */
    const val PER_ASK = 100

    /**
     * The lines of [lyrics] that are sung, for [linesToAsk]: a translation that came in the file is left out, as Show
     * in Latin letters leaves it, and "Lyrics not found" has none.
     */
    fun sung(lyrics: SemanticLyrics?): List<String> = when {
        lyrics == null || isNoLyrics(lyrics) -> emptyList()
        lyrics is SemanticLyrics.SyncedLyrics -> lyrics.text.filterNot { it.isTranslated }.map { it.text }
        else -> lyrics.unsyncedText.map { it.first }
    }

    /**
     * The lines to ask for, from the sung lines of the lyrics on screen ([sung]; a translation that came in the file is
     * left out by the caller, as it is not sung): each line once, trimmed, in the order they come, a text over two
     * lines a line each. A line with no letters (a note sign, "...") is not asked.
     */
    fun linesToAsk(sung: List<String>): List<String> = sung.asSequence()
        .flatMap { it.split('\n') }
        .map { it.trim() }
        .filter { line -> line.any { it.isLetter() } }
        .distinct()
        .toList()

    /** [lines] in requests of [PER_ASK] at most. */
    fun asks(lines: List<String>): List<List<String>> = lines.chunked(PER_ASK)

    /**
     * The language of [tag] (one of App language's) named in English for the model: plain names, and the ones whose
     * tag alone would leave the model guessing spelled out.
     */
    fun languageName(tag: String): String = NAMES[tag]
        ?: Locale.forLanguageTag(tag).getDisplayLanguage(Locale.ENGLISH).takeIf { it.isNotBlank() && it != tag }
        ?: tag

    private val NAMES = mapOf(
        "zh-CN" to "Simplified Chinese",
        "zh-TW" to "Traditional Chinese",
        "pt-BR" to "Brazilian Portuguese",
        "pt" to "European Portuguese",
        "sr" to "Serbian in Cyrillic letters",
        "sr-Latn" to "Serbian in Latin letters",
        "es-US" to "Latin American Spanish",
        "en-CA" to "English",
        "bn-IN" to "Bengali",
        // The values folders' old codes, which Java may not name.
        "in" to "Indonesian",
        "iw" to "Hebrew",
        "nb-NO" to "Norwegian Bokmål",
        "fil" to "Filipino",
    )

    /** A region of a language that reads the same for a translation: offered once, under the language. */
    private val SAME_AS = mapOf("en-CA" to "en", "es-US" to "es", "bn-IN" to "bn")

    /** The languages Translate to offers: App language's list ([appTags]), each once. */
    fun choices(appTags: List<String>): List<String> = appTags.filter { it !in SAME_AS }

    /** The language to translate to for the app's own, [appChoice] (a tag of App language's list, or null for none). */
    fun forApp(appChoice: String?): String = appChoice?.let { SAME_AS[it] ?: it } ?: "en"

    /**
     * The request's body: [model], and the messages that ask for [lines] in [language] (its English name), with the
     * song's [title] and [artist] when they are known, which tell the model what the words are about. [noThinking] for a
     * provider whose models are asked to answer straight away (TranslateProvider.noThinking).
     */
    fun body(model: String, lines: List<String>, language: String, title: String?, artist: String?, noThinking: Boolean = false): String {
        val song = when {
            !title.isNullOrBlank() && !artist.isNullOrBlank() -> "Song: \"${title.trim()}\" by ${artist.trim()}\n\n"
            !title.isNullOrBlank() -> "Song: \"${title.trim()}\"\n\n"
            else -> ""
        }
        val numbered = lines.mapIndexed { i, line -> "${i + 1}: $line" }.joinToString("\n")
        return buildJsonObject {
            put("model", model)
            // OpenRouter's way to say it, which Kilo's gateway takes and hands to the model.
            if (noThinking) putJsonObject("reasoning") { put("enabled", false) }
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", instructions(language, noThinking))
                }
                addJsonObject {
                    put("role", "user")
                    put("content", song + numbered)
                }
            }
        }.toString()
    }

    /**
     * A model that thinks would put a line already in [language] in other words, and is told not to. One that doesn't ([quick])
     * takes that for leave to hand the first lines back as they are: 12 of 262 lines of old songs, and none of 54 without the
     * sentence (14 Dec 2026, kilo_wording2.py). It gives a line already in the language back by itself.
     */
    private fun instructions(language: String, quick: Boolean) =
        "You translate song lyrics into $language. Each line you are given starts with its number. Answer with one " +
            "line for each, in the same order: its number, a colon, then its translation. Write nothing else. Keep " +
            "each line's meaning and feeling, in the words a person would sing or say in $language." +
            if (quick) "" else " A line that is already in $language comes back as it is."

    /**
     * What the model wrote, from a chat completion's answer [json]; null when the answer has none. A model that turns
     * the words down answers with no content and a refusal, or a filter's empty content: null too.
     */
    fun contentOf(json: String): String? = runCatching {
        val root = Json.parseToJsonElement(json) as JsonObject
        val choice = (root["choices"] as JsonArray).first() as JsonObject
        val message = choice["message"] as JsonObject
        when (val content = message["content"]) {
            is JsonPrimitive -> content.contentOrNull
            // A list of parts, as some providers send it: their text, in order.
            is JsonArray -> content.mapNotNull { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull }
                .joinToString("")
            else -> null
        }?.takeIf { it.isNotBlank() }
    }.getOrNull()

    // "12: words", "12. words", "12) words", "**12:** words", "- 12: words", and a full width colon.
    private val NUMBERED = Regex("""^\s*(?:[-*•]\s+)?(?:\*\*)?(\d{1,4})(?:\*\*)?\s*[:：.)\]、-]\s*(?:\*\*)?\s*(.*?)\s*$""")

    // What a model that thinks out loud writes before its answer.
    private val THINKING = Regex("""<think>.*?</think>""", RegexOption.DOT_MATCHES_ALL)

    /**
     * Each of [asked]'s translations in [content], the model's answer, by the line it translates; a line given back
     * as it was gets none, nor one left out. Null when under half of the lines were answered at all: the model did
     * not do what it was asked, and its answer is not used.
     */
    fun read(content: String, asked: List<String>): Map<String, String>? {
        val answered = HashMap<Int, String>()
        for (line in THINKING.replace(content, "").lines()) {
            val match = NUMBERED.find(line) ?: continue
            val number = match.groupValues[1].toInt()
            if (number !in 1..asked.size || number in answered) continue
            answered[number] = match.groupValues[2]
        }
        if (answered.size * 2 < asked.size) return null
        val out = LinkedHashMap<String, String>()
        for ((number, said) in answered) {
            val line = asked[number - 1]
            val translation = unquoted(afterArrow(said, line), line).trim()
            if (translation.isNotEmpty() && !same(line, translation)) out[line] = translation
        }
        return out
    }

    /** [said] without the line itself before it, as a quick model writes one now and then: "the line → its translation". */
    private fun afterArrow(said: String, line: String): String {
        for (arrow in listOf("→", "->", "=>")) {
            val at = said.indexOf(arrow)
            if (at > 0 && arrow !in line && same(said.substring(0, at), line)) return said.substring(at + arrow.length).trim()
        }
        return said
    }

    /** [said] without the quotation marks a model put round it, when the line it translates had none. */
    private fun unquoted(said: String, line: String): String {
        val quotes = listOf("\"" to "\"", "“" to "”", "«" to "»", "「" to "」")
        for ((open, close) in quotes) {
            if (said.length > 1 && said.startsWith(open) && said.endsWith(close) && !line.startsWith(open)) {
                return said.substring(open.length, said.length - close.length)
            }
        }
        return said
    }

    /** Whether two lines say the same, whatever their case, spaces and punctuation. */
    internal fun same(a: String, b: String): Boolean = letters(a) == letters(b)

    private fun letters(s: String) = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    /**
     * The translations of [text]'s lines in [translated], a line each as the text has them, or null when none of
     * them has one, so that a line with nothing to add is shown as it always was.
     */
    fun under(text: String, translated: Map<String, String>): List<String>? {
        if (translated.isEmpty()) return null
        return text.split('\n').mapNotNull { translated[it.trim()] }.takeIf { it.isNotEmpty() }
    }

    /**
     * Where the translation of [lines] into [language] is kept on the phone: by the lines themselves and not the
     * song, so a song from the phone's files is kept the same way and lyrics edited are asked again.
     */
    fun cacheKey(lines: List<String>, language: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(language.toByteArray(Charsets.UTF_8))
        for (line in lines) {
            // A byte between the lines, so that two lines are never read as one.
            digest.update(0.toByte())
            digest.update(line.toByteArray(Charsets.UTF_8))
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/**
 * Why a translation did not come, told by the answer's status alone: the provider's own words are never read out,
 * shown or logged (an OpenAI 401 repeats part of the key).
 */
enum class TranslateFailure {
    /** The key was turned down. */
    KEY,

    /** The model or the address is wrong. */
    SETUP,

    /** Out of credit, or too many requests. */
    LIMIT,

    /** No answer at all: no connection, or the provider out of reach. */
    OFFLINE,

    /** The provider's own trouble. */
    PROVIDER,

    /**
     * These lyrics alone: the model or the provider's filter turned them down, or the answer could not be read. Lyrics
     * a model will not translate say nothing about the next song's, which is asked as usual.
     */
    SONG;

    companion object {
        /**
         * The kind for an answer with [status] to Connect's calls, the key check and the models, from [provider] (null
         * for an address of the listener's).
         */
        fun ofConnect(status: Int, provider: TranslateProvider? = null): TranslateFailure = when (status) {
            // No key to turn down where none is asked for.
            401, 403 -> if (provider?.keyless == true) PROVIDER else KEY
            // Google turns a key down with 400.
            400 -> if (provider?.badKeyIs400 == true) KEY else SETUP
            402, 429 -> LIMIT
            408 -> OFFLINE
            in 400..499 -> SETUP
            else -> PROVIDER
        }

        /**
         * The kind for an answer with [status] to a translation, from [provider]. Connect has taken the key by then, so
         * only 401 says the key is wrong, and 403 from any provider but OpenRouter, whose 403 is its moderation flagging
         * these words. 400, 404 and 422 say the model or the address is wrong, and so does a 401 from a provider that needs
         * no key: the model is free no more (Kilo: "You need to sign in to use this model"). Any other refusal is these
         * lyrics' alone.
         */
        fun ofTranslation(status: Int, provider: TranslateProvider? = null): TranslateFailure = when (status) {
            401 -> if (provider?.keyless == true) SETUP else KEY
            403 -> if (provider?.flagsWith403 == true) SONG else if (provider?.keyless == true) SETUP else KEY
            400, 404, 422 -> SETUP
            402, 429 -> LIMIT
            408 -> OFFLINE
            in 400..499 -> SONG
            else -> PROVIDER
        }
    }
}
