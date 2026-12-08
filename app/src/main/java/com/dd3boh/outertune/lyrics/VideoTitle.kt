/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

/**
 * The song's own title inside a music video's title on YouTube, for the lyrics lookup to search
 * with (LyricsQuery.searchTitle).
 *
 * Labels and channels put the credits in the title: "Ashke (Music Video) Karan Aujla | Mxrci |
 * Aujla Szn 1", "KATSEYE (캣츠아이) 'Hootie Frutti' Official MV", "Full Video: Yaalalo Yaalalo |
 * Irumudi | Ravi Teja". Searched for as they were, no source found them, though LRCLIB has Ashke,
 * Hootie Frutti, Animal, Mallepoola Pallaki and Ghostface Killah timed (the 23 Nov 2026 measurement,
 * experiments/features/lyrics-sources/match-1123). A title with none of these shapes comes back as
 * it was: of the 498 songs measured, only 16 video uploads changed, and no song with an album.
 */
object VideoTitle {
    private val PIPE = Regex("""\s*[|｜]\s*""")

    /** "Full Video: ", "Lyrical Video: " and the like in front of the song. */
    private val VIDEO_PREFIX = Regex(
        """^\s*(?:full\s+video(?:\s+song)?|video(?:\s+song)?|lyrical(?:\s+video)?|full\s+song|audio(?:\s+song)?|official\s+(?:music\s+)?video)\s*[:：]\s*""",
        RegexOption.IGNORE_CASE
    )

    /** Words a video's title ends its song with, before the credits: "8K VIDEO", "Full Video Song 4K", "Lyrical". */
    private val VIDEO_WORDS = Regex(
        """\s+(?:(?:full|official)\s+)?(?:(?:hd|hq|4k|8k)\s+)?(?:(?:music|lyrical|lyric)\s+)?(?:video|audio|lyrical)(?:\s+song)?(?:\s+(?:hd|hq|4k|8k))?$""",
        RegexOption.IGNORE_CASE
    )

    private val TAG_THEN_REST = Regex("""^(.+?)\s*[(\[]([^()\[\]]*)[)\]]\s*(.+)$""")
    private val BRACKET = Regex("""\s*[(\[{（【]([^()\[\]{}（）【】]*)[)\]}）】]""")
    private val QUOTES = listOf('\'' to '\'', '"' to '"', '‘' to '’', '“' to '”', '「' to '」', '『' to '』')

    /** The song in [title], or [title] itself when it has none of a video title's shapes. */
    fun song(title: String, artists: List<String>): String {
        val names = artists.filter { it.isNotBlank() }.map(LyricsMatch::normaliseArtist).filter { it.isNotEmpty() }.toSet()
        var t = title.trim()
        // "Song | credit | credit": the song comes first. A part that is only "Video", or the
        // artist's name, is passed over.
        var piped = false
        val parts = t.split(PIPE).map { it.trim() }
        if (parts.size > 1) {
            parts.firstOrNull { it.isNotEmpty() && !LyricsMatch.isVersionTag(it) && LyricsMatch.normaliseArtist(it) !in names }
                ?.let { t = it; piped = true }
        }
        VIDEO_PREFIX.find(t)?.let { m -> t.substring(m.range.last + 1).trim().takeIf { it.isNotEmpty() }?.let { t = it } }
        // "Artist (alias) 'Song' Official MV"
        quoted(t, names)?.let { t = it }
        // "Song (Music Video) Artist"
        TAG_THEN_REST.matchEntire(t)?.let { m ->
            if (LyricsMatch.isVersionTag(m.groupValues[2]) && LyricsMatch.normaliseArtist(m.groupValues[3]) in names) t = m.groupValues[1].trim()
        }
        if (piped) {
            VIDEO_WORDS.find(t)?.let { m -> t.substring(0, m.range.first).trim().takeIf { it.isNotEmpty() }?.let { t = it } }
        }
        return t.ifBlank { title.trim() }
    }

    /**
     * The quoted song after the artist's name, when nothing but version tags follows it: the way
     * K-pop labels name their videos. Null for any other title.
     */
    private fun quoted(t: String, names: Set<String>): String? {
        for ((open, close) in QUOTES) {
            val i = t.indexOf(open)
            val j = t.lastIndexOf(close)
            if (i <= 0 || j <= i + 1) continue
            val inner = t.substring(i + 1, j).trim()
            val rest = BRACKET.replace(t.substring(j + 1)) { if (LyricsMatch.isVersionTag(it.groupValues[1])) " " else it.value }.trim()
            if (inner.isNotEmpty() && LyricsMatch.normaliseArtist(t.substring(0, i)) in names && (rest.isEmpty() || LyricsMatch.isVersionTag(rest))) {
                return inner
            }
        }
        return null
    }
}
