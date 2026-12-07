package com.zionhuang.innertube

import io.ktor.client.request.HttpRequest
import io.ktor.http.content.TextContent
import okhttp3.Call
import okhttp3.EventListener

/**
 * Where the app can watch YouTube's requests, to time how long content takes to load (the app's LoadTiming, which is
 * on only while a test phone asks for it). Nothing here does anything while both are null, which is always but then.
 *
 * [listener] sees every call of every client, made or still to be made, through OkHttp's events: the name lookup, the
 * connection and its TLS, the request, the first byte of the answer, the body and its size. [decoded] is told, after
 * each answer has been read and turned into the client's objects (JSON to Kotlin), how long that took from the moment
 * the answer started to be read, and on which thread.
 */
object NetHooks {
    @Volatile
    var listener: EventListener.Factory? = null

    @Volatile
    var decoded: ((path: String, key: String?, startNanos: Long, endNanos: Long, thread: String) -> Unit)? = null

    /** What every client gives OkHttp: the app's listener while there is one, else none at all. */
    internal val factory = EventListener.Factory { call: Call -> listener?.create(call) ?: EventListener.NONE }

    private val keyOf = Regex(""""(browseId|videoId|playlistId|query|input)"\s*:\s*"([^"]{1,40})""")

    /** What a request asked for, read from its JSON body: an id or the words searched for, for the timing's lines. */
    internal fun keyOf(request: HttpRequest): String? {
        val text = (request.content as? TextContent)?.text ?: return null
        val found = keyOf.find(text) ?: return if ("continuation" in request.url.encodedQuery) "continuation" else null
        return found.groupValues[1] + "=" + found.groupValues[2]
    }
}
