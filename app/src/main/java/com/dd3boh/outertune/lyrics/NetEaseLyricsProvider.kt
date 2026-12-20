/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import android.content.Context
import com.dd3boh.outertune.constants.EnableNetEaseKey
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * NetEase Cloud Music, for its lyrics timed word by word. Of 81 songs that the other sources only had timed by line
 * in the measurement of 23 Nov 2026 (experiments/features/lyrics-sources/measure-1123), NetEase timed 19 word by
 * word. Two requests of its web interface, with no account and no key: its search, then a song's lyrics by its id.
 * It is not a published API, so it can change or close at any time.
 *
 * The automatic lookup takes its words timed one by one at once, made into TTML like Better Lyrics' (see [NetEase.ttml]).
 * Its lyrics timed by line wait behind the sources after it ([linesHeldBack]), which had every one of those songs timed
 * already in the measurement, so that it never puts its lines in place of theirs; they are taken only when none of
 * them has timed lyrics, over plain words (19 Dec 2026: Better Lyrics' plain lines were shown for PATRÃO NO COMANDO by
 * SCHWVFTY while NetEase had it timed). The lyrics search gets whatever it has.
 */
object NetEaseLyricsProvider : LyricsProvider {
    override val name = "NetEase Cloud Music"

    override val linesHeldBack = true

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableNetEaseKey] ?: true

    /** NetEase's two requests, apart so that what is made of its answers can be tested on saved ones. */
    internal interface Requests {
        /** The search's answer for [keyword], as it comes. */
        suspend fun search(keyword: String): String

        /** The lyrics answer for the song with NetEase's [id], as it comes. */
        suspend fun lyrics(id: Long): String
    }

    private object Web : Requests {
        private val client by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .callTimeout(15, TimeUnit.SECONDS)
                .build()
        }

        override suspend fun search(keyword: String) = fetch(
            Request.Builder().url(NetEase.searchAddress()).post(NetEase.searchForm(keyword))
        )

        override suspend fun lyrics(id: Long) = fetch(Request.Builder().url(NetEase.lyricsAddress(id)).get())

        private suspend fun fetch(request: Request.Builder): String = withContext(Dispatchers.IO) {
            val call = request.header("User-Agent", NetEase.USER_AGENT).header("Accept", "*/*").build()
            client.newCall(call).execute().use { response ->
                // Anything but a 200 is the service not working, which says nothing about the song.
                if (response.code != 200) throw IOException("NetEase answered ${response.code}")
                response.body?.string().orEmpty()
            }
        }
    }

    /**
     * NetEase's search for the title and the first artist, its songs that are this one by [LyricsMatch.ranked] within
     * three seconds, those naming no one else first ([NetEase.closest]), and the first of the two closest that has
     * the words timed one by one, else the first one's lines (held back by the lookup). No second search by the title alone: on the 200 songs measured it found one more
     * song and one wrong one, BTS's "Dynamite" given Mai Kuraki's "DYNAMITE", which LyricsMatch lets through while a
     * name in Latin letters may meet one in Japanese.
     */
    override suspend fun getLyrics(query: LyricsQuery): Result<String> {
        // Checked before lookUp, as KuGou does, so the lookup can tell NetEase skipping itself from it answering.
        if (!query.knowsDuration) return Result.failure(LyricsLookup.NotAsked("No length to check NetEase's timings against"))
        return lookUp(query, Web)
    }

    internal suspend fun lookUp(query: LyricsQuery, requests: Requests): Result<String> = runCatching {
        check(query.knowsDuration) { "No length to check NetEase's timings against" }
        val songs = NetEase.songs(requests.search(NetEase.keyword(query.searchTitle, query.artists.firstOrNull())))
        var lines: String? = null
        for (song in NetEase.closest(songs, query).take(2)) {
            val found = NetEase.read(requests.lyrics(song.id), NetEase.Names(query, song)) ?: continue
            found.timedByWord?.let { return@runCatching it }
            if (lines == null) lines = found.timedByLine
        }
        lines ?: throw NoSuchElementException("NetEase has no timed lyrics for this song")
    }

    /**
     * The lyrics search: NetEase's search for the title with each spelling of the artists in turn
     * ([LyricsQuery.searchArtists]), then the title alone, until one finds something. The five songs closest in
     * length are offered, each in the best form it has: words timed one by one, or lines.
     */
    override suspend fun getAllLyrics(query: LyricsQuery, callback: (String) -> Unit) = offer(query, Web, callback)

    internal suspend fun offer(query: LyricsQuery, requests: Requests, callback: (String) -> Unit) {
        var failure: Exception? = null
        // A request that fails is the next one's turn, not the end of the search.
        suspend fun <T> tried(request: suspend () -> T): T? = try {
            request()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e
            null
        }
        for (artist in (query.searchArtists + "").distinct()) {
            var found = false
            val songs = tried { NetEase.songs(requests.search(NetEase.keyword(query.searchTitle, artist))) }.orEmpty()
            for (song in NetEase.nearest(songs, query.duration).take(5)) {
                tried { NetEase.read(requests.lyrics(song.id), NetEase.Names(query, song)) }?.best?.let {
                    found = true
                    callback(it)
                }
            }
            if (found) return
        }
        failure?.let { throw it }
    }
}

/** What is made of NetEase's answers, apart from the network so it can be tested on saved ones. */
internal object NetEase {
    private const val HOST = "music.163.com"

    /** A desktop browser's, the one the measurement's requests carried: NetEase's web interface answers it. */
    const val USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64; rv:130.0) Gecko/20100101 Firefox/130.0"

    /**
     * The fewest lines with words that count as lyrics. Fewer is a note in place of lyrics, such as "纯音乐，请欣赏"
     * ("instrumental, enjoy"), or the credits and nothing else. The shortest real lyrics measured had six lines.
     */
    const val MIN_LINES = 4

    fun searchAddress(): HttpUrl =
        HttpUrl.Builder().scheme("https").host(HOST).addPathSegments("api/search/get").build()

    /** Songs only (type 1), the first eight. */
    fun searchForm(keyword: String): FormBody =
        FormBody.Builder().add("s", keyword).add("type", "1").add("limit", "8").add("offset", "0").build()

    /** The lyrics by line (lv), their translation (tv) and the words timed one by one (yv), each in its latest version. */
    fun lyricsAddress(id: Long): HttpUrl =
        HttpUrl.Builder().scheme("https").host(HOST).addPathSegments("api/song/lyric/v1")
            .addQueryParameter("id", id.toString())
            .addQueryParameter("lv", "-1")
            .addQueryParameter("tv", "-1")
            .addQueryParameter("yv", "-1")
            .build()

    fun keyword(title: String, artist: String?): String = listOfNotNull(title, artist).joinToString(" ").trim()

    /** A song NetEase's search lists: its id, its name, each artist, and its length in seconds. */
    data class Song(val id: Long, val name: String, val artists: List<String>, val seconds: Double)

    /** The songs a search answer lists, none when it lists none. */
    fun songs(json: String): List<Song> {
        val answer = answer(json)
        val songs = (answer["result"] as? JsonObject)?.get("songs") as? JsonArray ?: return emptyList()
        return songs.mapNotNull { item ->
            val song = item as? JsonObject ?: return@mapNotNull null
            val id = song.number("id")?.longOrNull ?: return@mapNotNull null
            val name = song.text("name") ?: return@mapNotNull null
            val artists = ((song["artists"] ?: song["ar"]) as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.text("name") }
            val ms = (song.number("duration") ?: song.number("dt"))?.doubleOrNull ?: return@mapNotNull null
            Song(id, name, artists, ms / 1000.0)
        }
    }

    /**
     * The songs that are this one, by [LyricsMatch.ranked] within [LyricsMatch.SYNCED_TOLERANCE_SEC], closest in length
     * first, except that one naming an artist the song names nowhere comes after those that do not. NetEase lists
     * duets and remixes under the same title: "Home" by Michael Bublé was a second closer to his Christmas duet with
     * Blake Shelton, whose words are not the same, and ARTBAT's "Horizon" and Hans Zimmer's "Time" to remixes.
     */
    fun closest(songs: List<Song>, query: LyricsQuery): List<Song> =
        LyricsMatch.ranked(
            songs, query, LyricsMatch.SYNCED_TOLERANCE_SEC,
            title = { it.name }, artist = { it.artists.joinToString(", ") }, duration = { it.seconds },
        ).sortedBy { namesOthers(it, query) }

    /** Whether [song] names an artist that [query] names nowhere, neither among its artists nor in its title. */
    fun namesOthers(song: Song, query: LyricsQuery): Boolean {
        val title = " ${normalise(query.title)} "
        return song.artists.any { artist ->
            val name = normalise(artist)
            name.isNotEmpty() && !LyricsMatch.artistMatches(query.artists, artist) && " $name " !in title
        }
    }

    /** For the lyrics search: the songs closest to [durationSec] first, or as listed when the length is not known. */
    fun nearest(songs: List<Song>, durationSec: Int): List<Song> =
        if (durationSec > 0) songs.sortedBy { abs(it.seconds - durationSec) } else songs

    /** What a lyrics answer has, made fit to show: its words timed one by one as TTML, its lines as LRC. */
    class Found(val timedByWord: String?, val timedByLine: String?) {
        val best: String? get() = timedByWord ?: timedByLine
    }

    /**
     * What a lyrics answer has, or null when it has nothing to show: an instrumental, which NetEase marks
     * (pureMusic) and notes in place of lyrics, a song it has no lyrics for, or one with too few lines once the
     * credits and the "Title - Artist" lines NetEase puts first are taken off ([Names]).
     */
    fun read(json: String, names: Names): Found? {
        val answer = answer(json)
        if (answer.flag("pureMusic") || answer.flag("nolyric") || answer.flag("uncollected")) return null
        val words = (answer["yrc"] as? JsonObject)?.text("lyric")?.let { clean(yrcLines(it), names) }?.let { ttml(it) }
        val lines = (answer["lrc"] as? JsonObject)?.text("lyric")?.let { clean(lrcLines(it), names) }
            ?.joinToString("\n") { it.raw }
        if (words == null && lines == null) return null
        return Found(words, lines)
    }

    /** The answer as JSON, or the service not working: a page that is not JSON, or NetEase's own code for a refusal. */
    private fun answer(json: String): JsonObject {
        val answer = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull()
            ?: throw IOException("NetEase's answer could not be read")
        val code = answer.number("code")?.intOrNull
        if (code != null && code != 200) throw IOException("NetEase answered code $code")
        return answer
    }

    /** A line of lyrics as NetEase writes it: its time, its words, and for YRC each piece of it with its own time. */
    class Line(val start: Long, val end: Long, val text: String, val pieces: List<Piece>, val raw: String)

    /** A word, a syllable or a mark of punctuation in a YRC line, with the time it is sung. */
    class Piece(val start: Long, val end: Long, val text: String)

    // YRC: "[start,duration](start,duration,0)word (start,duration,0)word", in milliseconds.
    private val YRC_LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val YRC_PIECE = Regex("""\((\d+),(\d+),(-?\d+)\)""")
    private val LRC_LINE = Regex("""^((?:\[\d+:\d+(?:[.:]\d+)?])+)(.*)$""")

    /** The timed lines of a YRC text. NetEase's credits, a line of JSON each, are left out. */
    fun yrcLines(text: String): List<Line> = text.lineSequence().mapNotNull { raw ->
        val line = raw.trim()
        if (line.startsWith("{")) return@mapNotNull null
        val m = YRC_LINE.matchEntire(line) ?: return@mapNotNull null
        val start = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
        val end = start + (m.groupValues[2].toLongOrNull() ?: return@mapNotNull null)
        val rest = m.groupValues[3]
        val marks = YRC_PIECE.findAll(rest).toList()
        val pieces = marks.mapIndexedNotNull { i, mark ->
            val from = mark.groupValues[1].toLongOrNull() ?: return@mapIndexedNotNull null
            val length = mark.groupValues[2].toLongOrNull() ?: return@mapIndexedNotNull null
            val until = if (i + 1 < marks.size) marks[i + 1].range.first else rest.length
            Piece(from, from + length, rest.substring(mark.range.last + 1, until))
        }
        Line(start, end, if (marks.isEmpty()) rest else pieces.joinToString("") { it.text }, pieces, line)
    }.toList()

    /** The timed lines of an LRC text. The credits in JSON and the tags such as [by:] are left out. */
    fun lrcLines(text: String): List<Line> = text.lineSequence().mapNotNull { raw ->
        val line = raw.trim()
        if (line.startsWith("{")) return@mapNotNull null
        val m = LRC_LINE.matchEntire(line) ?: return@mapNotNull null
        Line(0, 0, m.groupValues[2], emptyList(), line)
    }.toList()

    /** Notes NetEase writes in place of lyrics: an instrumental, or no lyrics yet. */
    private val NOTES = listOf("纯音乐，请欣赏", "纯音乐,请欣赏", "此歌曲为没有填词的纯音乐", "纯音乐，无歌词", "暂无歌词")

    private val WORD_CHAR = Regex("""[\p{L}\p{N}]""")

    private fun hasWords(text: String) = WORD_CHAR.containsMatchIn(text)

    /**
     * The lyrics without what NetEase puts around them: from the first line that is neither a credit nor a
     * "Title - Artist" line ([Names.isHeader]), and without the credits after the last line of words. Null for a
     * note in place of lyrics, or for fewer than [MIN_LINES] lines with words.
     */
    fun clean(lines: List<Line>, names: Names): List<Line>? {
        if (lines.any { line -> NOTES.any { it in line.text } }) return null
        val first = lines.indexOfFirst { hasWords(it.text) && !names.isHeader(it.text) }
        if (first < 0) return null
        val last = lines.indexOfLast { hasWords(it.text) && !isCredit(it.text) }
        val kept = lines.filterIndexed { i, line -> i >= first && (i <= last || !isCredit(line.text)) }
        return kept.takeIf { it.count { line -> hasWords(line.text) } >= MIN_LINES }
    }

    // "作词 : Someone", "Lyrics by：Someone", "Album:Something": a short label and a colon, wide or narrow, then a value.
    private val CREDIT = Regex("""^\s*([^:：]{1,24}?)\s*[:：]\s*\S.*$""")
    private val LABEL_PARTS = Regex("""\s*(?:&|/|,|\band\b)\s*""")
    private val SPACES = Regex("""\s+""")

    /** The words that make a credit's label in English, with or without "by" after them. */
    private val CREDIT_WORDS = setOf(
        "lyrics", "lyric", "lyricist", "lyricists", "words", "music", "composer", "composers", "composed", "composition",
        "written", "writer", "writers", "songwriter", "songwriters", "producer", "producers", "produced", "production",
        "executive producer", "co-producer", "arranger", "arranged", "arrangement", "mixed", "mixing", "mix", "mixer",
        "mastered", "mastering", "recorded", "recording", "engineer", "engineered", "vocals", "vocal", "backing vocals",
        "guitar", "guitars", "bass", "drums", "keyboards", "keys", "piano", "strings", "programming", "programmed",
        "artist", "artists", "singer", "singers", "album", "title", "song", "track", "label", "publisher", "op", "sp",
    )

    /** Whether a line is a credit: a label of a few characters in Chinese, Japanese or Korean, or a known one in English. */
    fun isCredit(text: String): Boolean {
        val label = CREDIT.matchEntire(text)?.groupValues?.get(1)?.trim() ?: return false
        if (label.all { it.isWhitespace() || isEastAsian(it) }) return label.count { !it.isWhitespace() } in 1..6
        val parts = label.lowercase(Locale.ROOT).replace(SPACES, " ").removeSuffix(" by")
            .split(LABEL_PARTS).map { it.trim() }.filter { it.isNotEmpty() }
        return parts.isNotEmpty() && parts.all { it in CREDIT_WORDS }
    }

    private fun isEastAsian(c: Char): Boolean = when (Character.UnicodeScript.of(c.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL -> true
        else -> false
    }

    /**
     * The song's names, the player's and NetEase's, to know the lines NetEase puts before the lyrics: "Home
     * （Michael Bublé）-Blake Shelton /Michael Bublé（可·布雷）", "Du Hast （Single Version） - Rammstein", or the
     * artist's name alone.
     */
    class Names(titles: List<String>, artists: List<String>) {
        constructor(query: LyricsQuery, song: Song) :
            this(listOf(query.title, query.searchTitle, song.name), query.artists + song.artists)

        private val titles = forms(titles)
        private val artists = forms(artists)

        /** Each name whole and up to its first bracket or dash, normalised, as a line would hold it. */
        private fun forms(names: List<String>) = names
            .flatMap { listOf(it, it.split('(', '（', '[', '【').first().substringBefore(" - ")) }
            .map { normalise(it) }.filter { it.isNotEmpty() }.distinct()

        /** Whether a line before the lyrics is not part of them: no words, a credit, the title with an artist, or an artist alone. */
        fun isHeader(text: String): Boolean {
            if (!hasWords(text) || isCredit(text)) return true
            val line = normalise(text)
            if (line in artists) return true
            return holds(line, titles) && holds(line, artists)
        }

        private fun holds(line: String, names: List<String>) = names.any { name ->
            // Between words in letters; anywhere in Chinese, Japanese or Korean, which have no spaces between words.
            " $line ".contains(" $name ") || (name.any { isEastAsian(it) } && name in line)
        }
    }

    private val COMBINING = Regex("""\p{M}+""")
    private val APOSTROPHES = Regex("""['’‘`´＇]""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    /** Lower case, accents and wide forms folded, everything but letters and digits one space. */
    fun normalise(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKD).replace(COMBINING, "").lowercase(Locale.ROOT)
            .replace("&", " and ").replace(APOSTROPHES, "").replace(NON_WORD, " ").trim().replace(SPACES, " ")

    /**
     * YRC lines as TTML in the form Better Lyrics answers (Apple's lyrics TTML, times in seconds), which the app
     * already reads with its words timed (SemanticLyrics' parseTtml): a <p> per line and a <span> per word. NetEase
     * times punctuation as pieces of its own, often of no length: each mark joins the word it touches, the way
     * Better Lyrics writes "people,", so a comma is never lit as a word.
     */
    fun ttml(lines: List<Line>): String = buildString {
        append("""<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Word">""")
        append("<head><metadata/></head><body><div>")
        for (line in lines.filter { hasWords(it.text) }.sortedBy { it.start }) {
            val parts = parts(line)
            val timed = parts.filter { it.start != null }
            val begin = minOf(line.start, timed.minOfOrNull { it.start!! } ?: line.start)
            val end = maxOf(line.end, timed.maxOfOrNull { it.end!! } ?: line.end, begin + 1)
            append("<p begin=\"").append(time(begin)).append("\" end=\"").append(time(end)).append("\">")
            if (timed.isEmpty()) {
                append(escape(line.text.trim()))
            } else {
                for (part in parts) {
                    if (part.start == null) {
                        append(escape(part.text))
                    } else {
                        append("<span begin=\"").append(time(part.start)).append("\" end=\"").append(time(part.end!!))
                            .append("\">").append(escape(part.text)).append("</span>")
                    }
                }
            }
            append("</p>")
        }
        append("</div></body></tt>")
    }

    /** A word with its time, or text between words with none (a space, a dash on its own). */
    private class Part(var text: String, val start: Long?, val end: Long?)

    /** A YRC line's pieces as words and what is between them, each mark of punctuation joined to the word it touches. */
    private fun parts(line: Line): List<Part> {
        val out = mutableListOf<Part>()
        val waiting = StringBuilder() // marks before a word, such as "（" or "...", given to the word that follows
        fun space() {
            if (waiting.isNotEmpty()) out += Part(waiting.toString(), null, null).also { waiting.clear() }
            if (out.isNotEmpty() && out.last().text != " ") out += Part(" ", null, null)
        }
        for (piece in line.pieces) {
            val core = piece.text.trim()
            if (piece.text.firstOrNull()?.isWhitespace() == true) space()
            if (core.isNotEmpty()) {
                val last = out.lastOrNull()
                when {
                    hasWords(core) -> {
                        out += Part(waiting.toString() + core, piece.start, piece.end)
                        waiting.clear()
                    }
                    waiting.isEmpty() && last != null && last.start != null -> last.text += core
                    else -> waiting.append(core)
                }
            }
            if (piece.text.lastOrNull()?.isWhitespace() == true) space()
        }
        if (waiting.isNotEmpty()) out += Part(waiting.toString(), null, null)
        while (out.lastOrNull()?.text == " ") out.removeAt(out.lastIndex)
        return out
    }

    /** Milliseconds as seconds with three decimals, the form Better Lyrics' TTML has. */
    private fun time(ms: Long): String = String.format(Locale.ROOT, "%d.%03d", ms / 1000, ms % 1000)

    private val NOT_XML = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F]""")

    private fun escape(text: String) =
        text.replace(NOT_XML, "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.number(key: String): JsonPrimitive? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }

    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
}
