package com.zionhuang.innertube.pages

import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_ARTIST
import com.zionhuang.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_LIBRARY_ARTIST
import com.zionhuang.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_USER_CHANNEL
import com.zionhuang.innertube.models.MusicResponsiveListItemRenderer.FlexColumn
import com.zionhuang.innertube.models.Run
import com.zionhuang.innertube.models.oddElements
import com.zionhuang.innertube.models.splitBySeparator

object PageHelper {
    fun extractRuns(columns: List<FlexColumn>, typeLike: String): List<Run> {
        val filteredRuns = mutableListOf<Run>()
        for (column in columns) {
            val runs = column.musicResponsiveListItemFlexColumnRenderer.text?.runs
                ?: continue

            for (run in runs) {
                val typeStr = run.navigationEndpoint?.watchEndpoint?.watchEndpointMusicSupportedConfigs?.watchEndpointMusicConfig?.musicVideoType
                    ?: run.navigationEndpoint?.browseEndpoint?.browseEndpointContextSupportedConfigs?.browseEndpointContextMusicConfig?.pageType
                    ?: continue

                if (typeLike in typeStr) {
                    filteredRuns.add(run)
                }
            }
        }
        return filteredRuns
    }

    private val ARTIST_PAGE_TYPES = setOf(
        MUSIC_PAGE_TYPE_ARTIST,
        MUSIC_PAGE_TYPE_LIBRARY_ARTIST,
        MUSIC_PAGE_TYPE_USER_CHANNEL,
    )

    private val DURATION = Regex("""^\d{1,2}(:\d{2}){1,2}$""")
    private val YEAR = Regex("""^(19|20)\d{2}$""")
    private val CARRIES_A_YEAR = Regex("""(^|\D)(19|20)\d{2}(\D|$)""")

    private val Run.isArtistLink: Boolean
        get() {
            val pageType = navigationEndpoint?.browseEndpoint
                ?.browseEndpointContextSupportedConfigs?.browseEndpointContextMusicConfig?.pageType
                ?: return false
            return pageType in ARTIST_PAGE_TYPES
        }

    /**
     * Text that states a fact about the row rather than naming anybody.
     *
     * Structural on purpose. "431K plays" is "431 k lectures" in French and "431 Tsd.
     * Wiedergaben" in German, so a list of English words would go quietly wrong the moment the
     * phone is not set to English, whereas "starts with a digit" survives translation.
     */
    private fun statesAFact(run: Run): Boolean {
        val text = run.text.trim()
        if (text.isEmpty()) return true
        if (DURATION.matches(text) || YEAR.matches(text)) return true
        if (text.first().isDigit()) return true
        // "Aug 25, 2016". Upload dates turned out to be as common a wrong artist as play counts.
        return CARRIES_A_YEAR.containsMatchIn(text) && text.any { it.isLetter() }
    }

    private fun isFact(group: List<Run>): Boolean {
        if (group.isEmpty()) return true
        // A group that is entirely links to somewhere other than an artist is the album or the
        // playlist the row belongs to, never the credit.
        if (group.all { it.navigationEndpoint != null } && group.none { it.isArtistLink }) return true
        val lone = group.singleOrNull() ?: return false
        return lone.navigationEndpoint == null && statesAFact(lone)
    }

    /**
     * [oddElements] keeps every other run, the ones in between being the separators. A link that
     * does not land on an even index would be thrown away by that, so in that case keep the links
     * and nothing else.
     */
    private fun credited(group: List<Run>): List<Run> {
        val everyOther = group.oddElements()
        val links = group.filter { it.isArtistLink }
        return if (links.any { it !in everyOther }) links else everyOther
    }

    /**
     * The artists named in one byline, or none.
     *
     * Every parser in this module used to answer this question by index, taking whatever sat in
     * the artist's usual place. When YouTube put something else there, which it does for video
     * rows whose byline reads "Video • 16M views" and for rows carrying an upload date, that
     * something else was stored as the artist. A library ends up with artists called "431K plays"
     * and "Aug 25, 2016".
     *
     * Two things this deliberately does not do. It does not demand a link, because the tracks on
     * albums like "Forza Horizon 6 (Original Soundtrack)" are plain text everywhere YouTube serves
     * them, and a linked-only filter stores that whole album with no artist at all. And it does
     * not guess: a video row whose byline is only a type label and a view count genuinely has no
     * artist, and saying so is better than inventing one.
     */
    fun artistRuns(byline: List<Run>?): List<Run> {
        if (byline.isNullOrEmpty()) return emptyList()
        val groups = byline.splitBySeparator().filter { it.isNotEmpty() }
        if (groups.isEmpty()) return emptyList()

        // 1. YouTube told us who the artist is. Take the whole group, so an unlinked co-artist
        //    beside a linked one survives.
        groups.firstOrNull { group -> group.any { it.isArtistLink } }?.let { return credited(it) }

        // 2. It did not, so read the byline's shape. Facts run to the end once they start.
        val firstFact = groups.indexOfFirst { isFact(it) }
        val kept = if (firstFact == -1) groups else groups.subList(0, firstFact)
        val credit = kept.lastOrNull() ?: return emptyList()

        // 3. One group left, it was the first, and only facts followed it: that is the type label
        //    ("Song", "Video", "Artist"), not a name. This is the shape that wrote "431K plays".
        val trimmed = groups.drop(kept.size)
        if (kept.size == 1 &&
            trimmed.isNotEmpty() &&
            trimmed.all { group -> group.all { it.navigationEndpoint == null } } &&
            credit.size == 1 && credit[0].navigationEndpoint == null
        ) return emptyList()

        return credit.oddElements()
    }

    fun artists(byline: List<Run>?): List<Artist> = artistRuns(byline).map {
        Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
    }

    /** A number as YouTube writes one in a count: digits, with the marks and spaces that group them or set off decimals. */
    private const val NUMBER = """\p{Nd}(?:[\p{Nd}.,'’ ]*\p{Nd})?"""

    /**
     * A count that starts with its number: "6.5M plays", "2,345 plays", "1 view", "6,6 Mln riproduzioni",
     * "132 315 uppspelningar", "660万回視聴", "660만회 재생", "126টি ভিউ". The number, then a space and a word, or a
     * magnitude and then a space and a word, or at once a letter of a script written without spaces. Not "2Pac",
     * "6LACK", "4K", "1991" or "19:26".
     */
    private val NUMBER_FIRST = Regex("""^$NUMBER(?: \S|[\p{L}.]{1,6} \S|[\p{L}&&[^\p{sc=Latin}]])""")

    /**
     * A count that starts with a word: "再生回数 660万 回", "播放次数：660万", "เล่น 6.6 ล้าน ครั้ง", "Dimainkan 6.6J kali",
     * "Paleista 1,6 tūkst. kartų", "Umechezwa mara 3.6M", "වාදන මි3.6ක්". Its number comes after a colon, or after a
     * space with a magnitude or a word straight after it, or inside a word of a script other than Latin. Not
     * "Maroon 5", "Sum 41", "Blink-182" or "乃木坂46".
     */
    private val NUMBER_AFTER = Regex("""^[^\p{Nd}]*\p{L}[^\p{Nd}]*?(?:[:：] ?$NUMBER| $NUMBER ?\p{L}|[\p{L}\p{M}&&[^\p{sc=Latin}]]$NUMBER\p{L})""")

    /**
     * A count that ends with its number after a word in small letters: "Umechezwa mara 277", "Umechezwa mara elfu
     * 1.6". A band's name ending in a number has a capital there: "Galaxie 500", "S Club 7", "The 1975".
     */
    private val NUMBER_LAST = Regex("""(?:^| )\p{Ll}+ $NUMBER$""")

    /**
     * Whether [text] is a play, view or other count as YouTube writes one, in any of the languages it answers in:
     * "6.5M plays", "1.2K views", "2,345 plays", "6,6 M de lectures", "再生回数 660万 回". Read by its shape, as
     * [statesAFact] reads, since the words change with the language and a list of them would go quietly wrong. The
     * marks that set the direction of right-to-left text round the number (Hebrew wraps "6.6M" in them) are
     * left out first, and every kind of space is read as one.
     */
    fun readsAsCount(text: String): Boolean {
        val plain = buildString {
            for (c in text) {
                if (Character.getType(c) == Character.FORMAT.toInt()) continue
                append(if (c.isWhitespace()) ' ' else c)
            }
        }.trim()
        return NUMBER_FIRST.containsMatchIn(plain) || NUMBER_AFTER.containsMatchIn(plain) || NUMBER_LAST.containsMatchIn(plain)
    }

    /**
     * Whether [part], one part of a byline between its " • ", is a count and names nobody: one run, with no link,
     * that reads as a count. A name with a number in it stands among other names or has a link: "Eminem & 50
     * Cent" is no count, nor is a linked "21 Savage".
     */
    fun isCount(part: List<Run>): Boolean =
        part.singleOrNull()?.let { it.navigationEndpoint == null && readsAsCount(it.text) } == true

    /**
     * The song count in a playlist header's second line, the part before the length, which comes last: "20 songs •
     * 59 minutes", and for somebody's own playlist "286K views • 31 tracks • 2 hours, 13 minutes", whose first part
     * is its views (Dec 2026: the page said "286K views" where the count goes, and saving it stored 286 songs).
     */
    fun songCountIn(runs: List<Run>?): String? {
        val parts = runs?.splitBySeparator()?.filter { it.isNotEmpty() }.orEmpty()
        val part = parts.getOrNull(if (parts.size >= 2) parts.size - 2 else 0) ?: return null
        return part.joinToString("") { it.text }
    }

    private val BULLET = Run(" • ", null)

    /**
     * The runs that name somebody in [runs], read by place as this module's parsers read a credit: every other run,
     * the ones between being the separators, with every part between " • " that is a play or view count left out.
     * YouTube puts one where the artist goes ("6.5M plays" under a song, Dec 2026) or after it in the same column
     * ("Lagui • 2.8M views"), and read by place it was an artist. Null for null, so a parser that gives up on a row
     * with no byline still does.
     */
    fun credit(runs: List<Run>?): List<Run>? {
        if (runs == null) return null
        val parts = runs.splitBySeparator()
        if (parts.none { isCount(it) }) return runs.oddElements()
        return parts.filterNot { isCount(it) }
            .flatMapIndexed { i, part -> if (i == 0) part else listOf(BULLET) + part }
            .oddElements()
    }

    /** The artists [runs] credit: see [credit]. */
    fun artistsIn(runs: List<Run>?): List<Artist>? = credit(runs)?.map {
        Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
    }

    /**
     * The artists of a list row.
     *
     * Never reads past `flexColumns[1]`: the columns after it hold the album and the play count,
     * and reaching into them is how a count becomes an artist. The fallback is the old behaviour,
     * kept as a backstop for shelves that put the artist link in a later column.
     */
    fun songArtists(columns: List<FlexColumn>): List<Artist> {
        val fromByline = artists(
            columns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
        )
        if (fromByline.isNotEmpty()) return fromByline
        return extractRuns(columns, MUSIC_PAGE_TYPE_ARTIST).map {
            Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
        }
    }
}
