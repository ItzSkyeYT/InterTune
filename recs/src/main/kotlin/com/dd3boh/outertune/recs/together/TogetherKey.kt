/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.together

/**
 * The key a song is found by in the "played together" lists (experiments/features/recs-model/DESIGN-APP.md): the same
 * rules on both sides, ListenBrainz's names when the lists are exported, YouTube's titles and first artists on the phone.
 * The twin of experiments/features/recs-model/together_key.py, rule for rule; TogetherKeyTest holds the two to the same
 * keys and hashes over golden-keys.tsv, which that script writes.
 *
 * A key is "<first artist> — <title>", both lower case, accents folded ([TogetherFold]), version notes taken off the title
 * ("(Official Video)", "- Remastered 2011", "(feat. X)", the artist's own name in front of it), every other run of
 * characters that are not letters or digits one space. Recording marks stay: "(Live)", "(Acoustic)", "(Sped Up)", "(X
 * Remix)", "(Taylor's Version)" are other recordings, and both sides keep them.
 *
 * Plain Kotlin on purpose (his rule of 2 Dec 2026): characters are read one by one, lowercased by the simple mapping and
 * kept by [Char.isLetterOrDigit]; the patterns hold no Unicode classes and no look-behind, so they read the same on every
 * platform. A change to a rule is a new [VERSION]: the lists file names the version its keys were made with, and the app
 * reads only a file of the version it knows.
 */
object TogetherKey {
    const val VERSION = 1

    private val FOLD: Map<Char, Char> = HashMap<Char, Char>().also { m ->
        val p = TogetherFold.PAIRS
        var i = 0
        while (i + 1 < p.length) {
            m[p[i]] = p[i + 1]
            i += 2
        }
    }

    private val SPACES = Regex(" +")

    /** A bracket holding no other bracket: what is in it is group 1. */
    private val BRACKET = Regex(""" ?[(\[{（【［]([^()\[\]{}（）【】［］]*)[)\]}）】］]""")

    /** " - something" at the end, with a hyphen, an en dash or an em dash between spaces. */
    private val DASH_SUFFIX = Regex(""" [-–—] ([^-–—]+)$""")

    /** "Artist - Title": the part before the first spaced dash, and the rest. */
    private val DASH_PREFIX = Regex("""^(.+?) [-–—] (.+)$""")

    /** "feat. X" up to a bracket, a spaced dash or the end. */
    private val FEAT_TAIL = Regex(""" (?:feat\.?|ft\.|featuring) [^(\[{（【［]*?(?= ?[(\[{（【［]| [-–—] |$)""")

    private const val PIPE = " | "

    /** Any bracket holding no other bracket, for [baseKey]. */
    private val ANY_BRACKET = Regex(""" ?[(\[{（【［][^()\[\]{}（）【】［］]*[)\]}）】］]""")

    /** 'Title' or "Title", straight or curly quotes, with what comes before and after it. */
    private val QUOTED = Regex("""^(.*?)['"‘“](.+?)['"’”](.*)$""")

    /** "Official MV" and its kind at the very end, outside any bracket. */
    private val BARE_TAIL = Regex(""" (?:official (?:music |lyric )?(?:video|audio|mv|m/v)|official|mv|m/v)$""")

    /**
     * What a bracket or a dash suffix says about the upload or the edit rather than the song, read whole, on lower case
     * text. LyricsMatch.VERSION_TAG's list (23 Nov 2026) less "edit" alone and the "version" words that name a recording,
     * plus "from \"Film\"", "prod. X", "bonus track", and any run of the upload's own words ("Official Video Remastered"):
     * never one that names a recording (live, acoustic, remix...).
     */
    private val VERSION_TAG = Regex(
        "^(?:" +
            """(?:official )?(?:(?:hd|hq|4k|8k) )?(?:(?:music|lyrics?|lyrical|full) )?""" +
            """(?:video|audio|visuali[sz]er|videoclip|clip|lyrical|mv|m/v)(?: song)?""" +
            """(?: (?:officiel(?:le)?|oficial|ufficiale))?(?: (?:hd|hq|4k|8k))?""" +
            """|(?:full |video |audio )?song""" +
            """|премьера(?: клипа)?|(?:официальн(?:ое|ый) )?(?:видео|клип|видеоклип)""" +
            """|official|lyrics?|with lyrics|letra|paroles|hd|hq|4k|mono|stereo|explicit|clean|bonus(?: track)?""" +
            """|(?:[0-9]{4} )?(?:digital(?:ly)? )?remaster(?:ed)?(?: (?:version|edition))?(?: [0-9]{4})?""" +
            """|(?:remasterizad[oa]|remasteris[ée]e?|rimasterizzat[oa])(?: [0-9]{4})?""" +
            """|(?:radio|video|single|album|clean|explicit|short|original|7 ?(?:"|'|in|inch)?) (?:edit|version|mix|cut)""" +
            """|(?:feat\.?|ft\.?|featuring|with) .+""" +
            """|from ["“].*|prod\.? .+|prod by .+""" +
            // Any run of the upload's own words: "Official Video Remastered", "HD Remaster", "Remastered Version", "2011".
            """|(?:(?:official|music|lyrics?|lyrical|video|audio|visuali[sz]er|videoclip|clip|mv|m/v|hd|hq|4k|8k|remaster(?:ed)?""" +
            """|digital(?:ly)?|version|[0-9]{4}) ?)+""" +
            ")$",
    )

    /**
     * The first artist of a credit: cut at a comma, an ampersand, "feat.", "with"..., then at " x " ("Daft Punk x
     * Pharrell"), in that order, so "Lil Nas X & Jack Harlow" is Lil Nas X and not "lil nas".
     */
    private val ARTIST_CUT = Regex(""" ?(?:,|&|、|;| / | feat\.? | ft\.? | featuring | with )""")
    private val ARTIST_X = Regex(" x ")

    /** Lower case, every kind of space one plain space, runs of them one, trimmed: what the patterns read. */
    private fun spaced(s: String): String {
        val b = StringBuilder(s.length)
        for (c in s) {
            if (c.isWhitespace()) {
                if (b.isNotEmpty() && b[b.length - 1] != ' ') b.append(' ')
            } else b.append(c.lowercaseChar())
        }
        if (b.isNotEmpty() && b[b.length - 1] == ' ') b.setLength(b.length - 1)
        return b.toString()
    }

    /** Accents folded, letters and digits kept, everything else one space. */
    private fun plain(s: String): String {
        val b = StringBuilder(s.length)
        for (ch in s) {
            val c = FOLD[ch] ?: ch
            if (c.isLetterOrDigit()) b.append(c)
            else if (b.isNotEmpty() && b[b.length - 1] != ' ') b.append(' ')
        }
        if (b.isNotEmpty() && b[b.length - 1] == ' ') b.setLength(b.length - 1)
        return b.toString()
    }

    /** Runs of spaces as one, trimmed: for text that may have lost a part in its middle. */
    private fun tidy(s: String): String = SPACES.replace(s, " ").trim(' ')

    private fun isTag(text: String): Boolean = VERSION_TAG.matches(text.trim(' '))

    /**
     * Whether no rule below can change [t] (a spaced title): no bracket, dash, pipe or quote, no "feat"/"ft.", no
     * "Official MV" kind of end. Most titles are like that ("Hey Jude"), and a phone keys tens of thousands of them, so
     * they skip the patterns. Only speed: TogetherKeyTest holds it to the full rules.
     */
    private fun plainTitle(t: String): Boolean {
        for (c in t) if (c in TITLE_MARKS) return false
        if ("feat" in t || " ft." in t) return false
        return BARE_ENDS.none { t.endsWith(it) }
    }

    private const val TITLE_MARKS = "([{（【［-–—|'\"‘“"
    private val BARE_ENDS = listOf("video", "audio", "mv", "m/v", "official")

    /** The first artist of a spaced credit, plain; with none of the cuts in it, the credit itself, plain. */
    private fun firstOf(credit: String, fast: Boolean): String {
        var a = credit
        val cut = !fast || a.any { it in ",&、;/" } || " feat" in a || " ft" in a || " with " in a || " x " in a
        if (cut) {
            a = a.split(ARTIST_CUT, limit = 2)[0]
            a = a.split(ARTIST_X, limit = 2)[0]
        }
        return plain(a)
    }

    /** The credit's first artist, plain, or "" when it has none. */
    fun firstArtist(credit: String?): String = firstOf(spaced(credit.orEmpty()), fast = true)

    /** [text] (spaced) without its version notes: brackets, a dash suffix, a feat. tail, until nothing changes. */
    private fun untagged(text: String): String {
        var t = text
        while (true) {
            val before = t
            t = BRACKET.replace(t) { m -> if (isTag(m.groupValues[1])) "" else m.value }
            DASH_SUFFIX.find(t)?.let { m -> if (isTag(m.groupValues[1])) t = t.substring(0, m.range.first) }
            t = tidy(FEAT_TAIL.replace(t, ""))
            if (t == before) return t
        }
    }

    /**
     * One song's name, worked out once: its spaced title and credit, first artist, cleaned title text and key. [fast]
     * lets a title no rule can change skip the patterns ([plainTitle]).
     */
    private class Name(title: String, credit: String?, fast: Boolean) {
        val spacedTitle = spaced(title)
        val spacedCredit = spaced(credit.orEmpty())
        val artist = firstOf(spacedCredit, fast)
        val simple = fast && plainTitle(spacedTitle)
        val text: String = if (simple) spacedTitle else titleText(spacedTitle, artist, spacedCredit)
        val titleKey: String = plain(text).ifEmpty { plain(spacedTitle) }
        val key: String? = if (artist.isEmpty() || titleKey.isEmpty()) null else "$artist — $titleKey"

        /** "Someone - Song" as Someone's Song (a label's upload): null when the title has no dash. */
        fun labelKey(fast: Boolean): String? {
            if (simple) return null
            val m = DASH_PREFIX.find(untagged(spacedTitle)) ?: return null
            return Name(m.groupValues[2], m.groupValues[1], fast).key
        }

        fun baseKey(): String? {
            if (simple) return null
            var t = text
            while (true) {
                val before = t
                t = tidy(ANY_BRACKET.replace(t, ""))
                DASH_SUFFIX.find(t)?.let { m -> if (plain(t.substring(0, m.range.first)).isNotEmpty()) t = t.substring(0, m.range.first).trim(' ') }
                if (t == before) break
            }
            val b = plain(t)
            if (artist.isEmpty() || b.isEmpty() || b == titleKey) return null
            return "$artist — $b"
        }
    }

    /**
     * The title cleaned for the key, before it is made plain: version notes off, the artist's own name off its front or
     * its end, a K-pop video's quoted title. [t] and [credit] spaced, [artist] the credit's first artist.
     */
    private fun titleText(spacedTitle: String, artist: String, credit: String): String {
        var t = spacedTitle
        if (PIPE in t) {
            val head = t.substringBefore(PIPE).trim(' ')
            if (plain(head).isNotEmpty()) t = head
        }
        t = untagged(t)
        val names = setOf(artist, plain(credit)).filter { it.isNotEmpty() }
        DASH_PREFIX.find(t)?.let { m ->
            if (plain(m.groupValues[1]) in names && plain(m.groupValues[2]).isNotEmpty()) t = untagged(m.groupValues[2])
        }
        DASH_SUFFIX.find(t)?.let { m ->
            val head = t.substring(0, m.range.first)
            if (plain(m.groupValues[1]) in names && plain(head).isNotEmpty()) t = untagged(head)
        }
        // A K-pop video: "ARTIST (아티스트) 'Title' Official MV". The quoted part is the title when the artist comes first.
        QUOTED.find(t)?.let { m ->
            if (artist.isNotEmpty() && plain(m.groupValues[1]).startsWith(artist) && plain(m.groupValues[2]).isNotEmpty()) {
                t = untagged(m.groupValues[2])
            }
        }
        return BARE_TAIL.replace(t, "").trim(' ')
    }

    /** The title as the key holds it, plain; the whole title, plain, when nothing would be left. */
    fun titleKey(title: String, credit: String?): String = Name(title, credit, fast = true).titleKey

    /**
     * The song's key with every bracket and any dash suffix taken off as well ("The Sound of Silence (Electric Version)"
     * is found as "The Sound of Silence", "うっせぇわ - Usseewa" as "うっせぇわ"): only for finding a song the file holds
     * under no key of its own, after [keys]. Null when it is no different, or nothing would be left.
     */
    fun baseKey(title: String, credit: String?): String? = baseKey(title, credit, fast = true)

    internal fun baseKey(title: String, credit: String?, fast: Boolean): String? = Name(title, credit, fast).baseKey()

    /** "<first artist> — <title>", or null when either half comes out empty. */
    fun key(title: String, credit: String?): String? = Name(title, credit, fast = true).key

    /**
     * Every key a song may be found by, best first: its own; then, for "Someone - Song" uploaded by somebody else (a
     * label's channel), Someone as the artist and Song as the title.
     */
    fun keys(title: String, credit: String?): List<String> = keys(title, credit, fast = true)

    /** [keys], with [fast] false for the full rules on every title (TogetherKeyTest). */
    internal fun keys(title: String, credit: String?, fast: Boolean): List<String> {
        val n = Name(title, credit, fast)
        val out = ArrayList<String>(2)
        n.key?.let { out += it }
        n.labelKey(fast)?.let { if (it !in out) out += it }
        return out
    }

    /** [keys] and [baseKey] of one song, worked out once: what PhoneIndex keys a song table by. */
    fun keysAndBase(title: String, credit: String?): Pair<List<String>, String?> {
        val n = Name(title, credit, fast = true)
        val out = ArrayList<String>(2)
        n.key?.let { out += it }
        n.labelKey(fast = true)?.let { if (it !in out) out += it }
        return out to n.baseKey()
    }

    /** FNV-1a 64 over the key's UTF-8 bytes: what the lists file holds for a key. */
    fun hash(key: String): Long {
        var h = FNV_OFFSET
        for (b in key.encodeToByteArray()) {
            h = h xor (b.toLong() and 0xFF)
            h *= FNV_PRIME
        }
        return h
    }

    private const val FNV_OFFSET = -3750763034362895579L // 0xcbf29ce484222325
    private const val FNV_PRIME = 1099511628211L // 0x100000001b3
}
