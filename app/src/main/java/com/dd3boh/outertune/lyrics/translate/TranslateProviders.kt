/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

/**
 * A provider with an OpenAI-compatible API, as the AI provider dialog offers it (Unreleased.LYRICS_TRANSLATE).
 *
 * @param address where its API is: chat/completions and models are under it.
 * @param keyPage its page to make a key on, which Get a key opens.
 * @param keyCheck where a key is checked, for a provider whose list of models answers without one (OpenRouter's).
 * @param badKeyIs400 it turns a key down with 400 where the others say 401 (Google's), when Connect checks it. A 400
 *   to a translation is the model's: Connect has taken the key by then.
 * @param flagsWith403 it turns one request down with 403 when its moderation flags the words (OpenRouter's errors
 *   page): those lyrics' alone, where a 403 from the others is the key's.
 * @param keyless it answers with no key, for its free models alone (Kilo's): the dialog asks for none, lists only those
 *   ([TranslateProviders.freeModel]) and says that they may keep what they are sent.
 * @param noThinking its models are asked not to think before they answer. Kilo's free ones took 40 to 85 s over 24 lines, nine
 *   tenths of it thinking, so a song was well under way before its words were there. The quick one takes 2 to 3 s without, a
 *   little rougher (14 Dec 2026, experiments/features/lyrics-translate/kilo_speed.py); the others are a tap away in the list.
 * @param suggested the model picked after Connect, the first of these the provider lists: quick, cheap ones that
 *   translate well. Any other is a tap away in the list.
 */
data class TranslateProvider(
    val id: String,
    val name: String,
    val address: String,
    val keyPage: String,
    val keyCheck: String? = null,
    val badKeyIs400: Boolean = false,
    val flagsWith403: Boolean = false,
    val keyless: Boolean = false,
    val noThinking: Boolean = false,
    val suggested: List<String> = emptyList(),
)

/**
 * The providers offered, and Other address for any other OpenAI-compatible one. The presets are the ones SimpMusic
 * and Metrolist offer and the big ones a listener is likely to have a key for already; OpenRouter first, as Metrolist
 * has it, since one key there reaches most models. Plain Kotlin, tested on the JVM.
 */
object TranslateProviders {
    const val OTHER = "other"

    val PRESETS = listOf(
        TranslateProvider(
            id = "openrouter",
            name = "OpenRouter",
            address = "https://openrouter.ai/api/v1",
            keyPage = "https://openrouter.ai/settings/keys",
            // Its models answer without a key: the key is checked here (openrouter.ai/docs, "Limits").
            keyCheck = "https://openrouter.ai/api/v1/key",
            flagsWith403 = true,
            suggested = listOf("google/gemini-2.5-flash-lite", "google/gemini-2.5-flash", "openai/gpt-4.1-mini", "openai/gpt-4o-mini"),
        ),
        TranslateProvider(
            id = "openai",
            name = "OpenAI",
            address = "https://api.openai.com/v1",
            keyPage = "https://platform.openai.com/api-keys",
            suggested = listOf("gpt-4.1-mini", "gpt-4o-mini"),
        ),
        TranslateProvider(
            id = "gemini",
            name = "Google Gemini",
            address = "https://generativelanguage.googleapis.com/v1beta/openai",
            keyPage = "https://aistudio.google.com/apikey",
            badKeyIs400 = true,
            suggested = listOf("gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-2.0-flash"),
        ),
        TranslateProvider(
            id = "groq",
            name = "Groq",
            address = "https://api.groq.com/openai/v1",
            keyPage = "https://console.groq.com/keys",
            suggested = listOf("llama-3.3-70b-versatile", "openai/gpt-oss-120b"),
        ),
        TranslateProvider(
            id = "mistral",
            name = "Mistral",
            address = "https://api.mistral.ai/v1",
            keyPage = "https://console.mistral.ai/api-keys",
            suggested = listOf("mistral-small-latest", "mistral-medium-latest"),
        ),
        TranslateProvider(
            id = "deepseek",
            name = "DeepSeek",
            address = "https://api.deepseek.com",
            keyPage = "https://platform.deepseek.com/api_keys",
            suggested = listOf("deepseek-chat"),
        ),
        // Last, and never picked for anybody (his yes of 14 Dec 2026): its free models need no key, 200 requests an hour
        // for each address (kilo.ai/docs/gateway/authentication), but some keep what they are sent and use it
        // (its models-and-providers page), which the dialog says. The router among them first: the list changes.
        TranslateProvider(
            id = "kilo",
            name = "Kilo (free, no key)",
            address = "https://ai-gateway.kilo.ai/api/v1",
            keyPage = "https://kilo.ai/gateway",
            keyless = true,
            noThinking = true,
            // The router last: it thinks whatever it is asked, 75 s for 24 lines.
            suggested = listOf("nvidia/nemotron-3.5-lightning:free", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free", "kilo-auto/free"),
        ),
    )

    /** Kept in a key's place for a provider that needs none ([TranslateProvider.keyless]), and never sent (TranslateClient). */
    const val NO_KEY = "no key"

    /** Whether [model] answers with no key: the ones a keyless provider marks free, and its router over them. */
    fun freeModel(model: String): Boolean = model.endsWith(":free") || model == "kilo-auto/free"

    fun byId(id: String): TranslateProvider? = PRESETS.firstOrNull { it.id == id }

    /**
     * The model picked for the listener after Connect, from [listed], the models [provider] gave: the first it lists of
     * its suggested ones, or null to leave the pick to them (an address of their own, or none listed).
     */
    fun suggestedModel(provider: TranslateProvider?, listed: List<String>): String? =
        provider?.suggested?.firstOrNull { it in listed }

    /** Where the requests of the provider [id] go: a preset's address, or [other] for Other address; null for none. */
    fun addressOf(id: String, other: String): String? =
        if (id == OTHER) (tidy(other) as? Address.Ok)?.url else byId(id)?.address

    /** What [tidy] made of an address typed for Other address. */
    sealed interface Address {
        data class Ok(val url: String) : Address

        /** Not https: plain http is off in the whole app (network_security_config). */
        data object NotHttps : Address

        data object Invalid : Address
    }

    /**
     * An address typed or pasted for Other address, made the one requests go under: spaces and the last slash taken
     * off, and a pasted chat/completions or models too, which providers' own pages often show whole.
     */
    fun tidy(typed: String): Address {
        val trimmed = typed.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return Address.NotHttps
        var url = trimmed.trimEnd('/')
        for (end in listOf("/chat/completions", "/completions", "/models")) {
            if (url.endsWith(end, ignoreCase = true)) url = url.dropLast(end.length).trimEnd('/')
        }
        val parsed = url.toHttpUrlOrNull() ?: return Address.Invalid
        if (parsed.host.isBlank() || ' ' in url) return Address.Invalid
        return Address.Ok("https://" + url.substring("https://".length))
    }

    // Models that cannot answer a chat: embeddings, speech, pictures, moderation. Each starts a word of the model's
    // name: text-embedding-3-small, tts-1, gpt-image-1, imagen-4.0, omni-moderation-latest.
    private val NOT_CHAT = listOf(
        "embed", "tts", "whisper", "transcribe", "dall", "image", "veo", "moderation", "realtime",
        "audio", "speech", "rerank", "guard", "ocr",
    )

    private val WORDS = Regex("[^a-z0-9]+")

    /** Whether the model [id] can answer a chat, as far as its name says. */
    fun forChat(id: String): Boolean =
        id.lowercase(Locale.ROOT).split(WORDS).none { word -> NOT_CHAT.any { word.startsWith(it) } }

    /**
     * The models in a provider's answer [json] to GET models, those that can answer a chat, sorted; null when the
     * answer is no list. Google writes its ids "models/gemini-...", and its chat takes them without that.
     */
    fun modelsOf(json: String): List<String>? = runCatching {
        val list = when (val root: JsonElement = Json.parseToJsonElement(json)) {
            is JsonObject -> root["data"] as JsonArray
            // Some OpenAI-compatible servers answer with the bare list.
            is JsonArray -> root
            else -> return null
        }
        list.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull?.trim()?.removePrefix("models/") }
            .filter { it.isNotEmpty() && forChat(it) }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }.getOrNull()

    /** The row's line under AI provider: the provider and the model, "OpenRouter · model". */
    fun line(id: String, otherAddress: String, model: String): String {
        val name = byId(id)?.name ?: otherAddress.substringAfter("://").substringBefore('/').ifBlank { id }
        return "$name · $model"
    }
}
