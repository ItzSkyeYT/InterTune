/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.sample

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.skye.intertune.wear.ui.CoverShape
import dev.skye.intertune.wear.ui.DrawnCover
import dev.skye.intertune.wearlink.Home
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.ListPage
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.SearchResults
import dev.skye.intertune.wearlink.Section
import dev.skye.intertune.wearlink.SongColors

/**
 * The made-up songs the watch app shows until it is linked to the phone: the set the design's
 * pictures use, so the code and the pictures can be held side by side. Invented songs and artists,
 * never anyone's library.
 */
object SampleData {
    private fun song(id: String, title: String, artist: String, seconds: Int) =
        Item(Ref(Ref.Kind.SONG, id), title, artist, durationMs = seconds * 1000L, artId = id)

    val glassHarbour = song("glass-harbour", "Glass Harbour", "Lumen Coast", 238)
    val slowSatellites = song("slow-satellites", "Slow Satellites", "Halden Ivy", 252)
    val paperLanterns = song("paper-lanterns", "Paper Lanterns", "Tamsin Oru", 201)
    val northernStatic = song("northern-static", "Northern Static", "Corvo Lights", 227)
    val eightMinutes = song("eight-minutes", "Eight Minutes of Sun", "Sable & Finch", 245)
    val tidewater = song("tidewater", "Tidewater", "Halden Ivy", 213)
    val smallHours = song("small-hours", "Small Hours", "Tamsin Oru", 190)
    val velvetEngine = song("velvet-engine", "Velvet Engine", "Corvo Lights", 232)
    val glasswork = song("glasswork", "Glasswork", "Tamsin Oru", 204)
    val glassHours = song("glass-hours", "Glass Hours", "Corvo Lights", 219)

    val songs = listOf(glassHarbour, slowSatellites, paperLanterns, northernStatic, eightMinutes, tidewater, smallHours, velvetEngine, glasswork, glassHours)

    val likedSongs = Item(Ref(Ref.Kind.LIKED_SONGS), "Liked songs", songCount = 212)
    val morningRun = Item(Ref(Ref.Kind.PLAYLIST, "morning-run"), "Morning run", songCount = 34, artId = "morning-run")
    val focusNoWords = Item(Ref(Ref.Kind.PLAYLIST, "focus-no-words"), "Focus, no words", songCount = 58, artId = "focus-no-words")
    val lateTrainHome = Item(Ref(Ref.Kind.PLAYLIST, "late-train-home"), "Late train home", songCount = 21, artId = "late-train-home")
    val playlists = listOf(likedSongs, morningRun, focusNoWords, lateTrainHome)

    val harbourLights = Item(Ref(Ref.Kind.ALBUM, "harbour-lights"), "Harbour Lights", "Lumen Coast", songCount = 9, artId = "harbour-lights")
    val lumenCoast = Item(Ref(Ref.Kind.ARTIST, "lumen-coast"), "Lumen Coast", artId = "lumen-coast")
    val sableFinch = Item(Ref(Ref.Kind.ARTIST, "sable-finch"), "Sable & Finch", artId = "sable-finch")

    /** What the phone's Home holds: the 15 rows the watch asks for, headers included. */
    val home = Home(
        requestId = 0,
        sections = listOf(
            Section(Section.Kind.QUICK_PICKS, items = listOf(slowSatellites, paperLanterns, northernStatic)),
            Section(Section.Kind.PLAYLISTS, items = playlists),
            Section(Section.Kind.RADIOS, items = listOf(glassHarbour, lumenCoast, sableFinch)),
        ),
    )

    /** The rows of each list. Morning run opens with the six the design names, then the set again, to its 34. */
    fun songsOf(ref: Ref): List<Item> = when (ref) {
        morningRun.ref -> listOf(eightMinutes, tidewater, glassHarbour, smallHours, velvetEngine, paperLanterns).let { first ->
            first + List(morningRun.songCount - first.size) { songs[(it + 3) % songs.size] }
        }
        likedSongs.ref -> List(30) { songs[(it * 7) % songs.size] }
        harbourLights.ref -> listOf(glassHarbour, tidewater, glasswork, smallHours, slowSatellites, glassHours, paperLanterns, northernStatic, velvetEngine)
        focusNoWords.ref, lateTrainHome.ref -> List(30) { songs[(it * 3 + ref.id.length) % songs.size] }
        else -> songs
    }

    /** A list as the phone would describe it, before its rows. */
    fun heading(ref: Ref): ListPage {
        val item = (playlists + harbourLights).firstOrNull { it.ref == ref }
        return when {
            ref.kind == Ref.Kind.ALL_PLAYLISTS -> ListPage(0, ref, "Playlists", total = playlists.size, items = playlists)
            item == null -> ListPage(0, ref, ref.id)
            // Morning run's length is the design's: 2 h 6 min.
            ref == morningRun.ref -> ListPage(0, ref, item.title, artId = item.artId, total = item.songCount, totalDurationMs = 7_560_000)
            else -> ListPage(0, ref, item.title, item.artist, item.artId, total = item.songCount, totalDurationMs = item.songCount * 214_000L)
        }
    }

    /** What the phone finds for "glass": songs first, then the album, then the artist. */
    val searchGlass = SearchResults(0, "glass", listOf(glassHarbour, glasswork, glassHours, harbourLights, lumenCoast))

    /** The four colours the phone sends for "Glass Harbour": tones 80, 20, 30 and 90 of its teal. */
    val teal = SongColors(0xFF78D6CF.toInt(), 0xFF003734.toInt(), 0xFF03504C.toInt(), 0xFFADEFE9.toInt())

    /** Song 3 of Morning run, 1:42 in, as the design's pictures show it. */
    val nowPlaying = NowPlaying(
        song = glassHarbour,
        playing = true,
        positionMs = 102_000,
        durationMs = glassHarbour.durationMs,
        queueTitle = morningRun.title,
        queueVersion = 1,
        queueIndex = 2,
        queueSize = morningRun.songCount,
        volume = 9,
        volumeMax = 15,
        colors = teal,
    )

    /**
     * The colours the phone would send for [song]: the teal of the pictures for Glass Harbour, and
     * for the others a scheme made in a few lines from the hue of the cover's first colour. On the
     * phone they come from CoverAccent; these only need to look like them.
     */
    fun colorsOf(song: Item): SongColors {
        if (song.ref == glassHarbour.ref) return teal
        val hue = hueOf(SampleCovers.forArt(song.artId).from)
        fun tone(saturation: Float, value: Float) = Color.hsv(hue, saturation, value).toArgb()
        return SongColors(tone(0.38f, 0.92f), tone(0.9f, 0.22f), tone(0.85f, 0.34f), tone(0.16f, 0.96f))
    }

    /** A colour's hue in degrees, worked out here so the made-up phone needs nothing of Android's. */
    private fun hueOf(color: Color): Float {
        val max = maxOf(color.red, color.green, color.blue)
        val range = max - minOf(color.red, color.green, color.blue)
        if (range == 0f) return 0f
        val sixth = when (max) {
            color.red -> ((color.green - color.blue) / range).mod(6f)
            color.green -> (color.blue - color.red) / range + 2f
            else -> (color.red - color.green) / range + 4f
        }
        return sixth * 60f
    }
}

/** The made-up covers, by art id: the pictures' own, so code and pictures match. */
object SampleCovers {
    private val covers = mapOf(
        "glass-harbour" to DrawnCover(Color(0xFF1B8A87), Color(0xFF0C4249), 160f, CoverShape.Circle(62f, 38f, 24f, Color(0xFFD3EFE9))),
        "slow-satellites" to DrawnCover(Color(0xFF3A4A96), Color(0xFF151C48), 200f, CoverShape.Circle(70f, 30f, 10f, Color(0xFFF2A541))),
        "paper-lanterns" to DrawnCover(Color(0xFFD0553A), Color(0xFF7C1F22), 170f, CoverShape.Box(34f, 26f, 32f, 48f, 14f, Color(0xFFFFE6C2))),
        "northern-static" to DrawnCover(Color(0xFF46307A), Color(0xFF123A4A), 135f, CoverShape.Band(58f, 16f, -24f, Color(0xD977E3B4))),
        "morning-run" to DrawnCover(Color(0xFFF08A4B), Color(0xFFF6C75E), 180f, CoverShape.Circle(50f, 92f, 34f, Color(0xFFFFF3D6))),
        "focus-no-words" to DrawnCover(Color(0xFF52687F), Color(0xFF26333F), 160f, CoverShape.Diamond(50f, 50f, 16f, Color(0xFFA9BFD3))),
        "late-train-home" to DrawnCover(Color(0xFF2A3A62), Color(0xFF111830), 180f, CoverShape.Box(18f, 54f, 64f, 12f, 6f, Color(0xFFF2C14E))),
        "eight-minutes" to DrawnCover(Color(0xFFF7B23C), Color(0xFFDE6A2B), 160f, CoverShape.Circle(38f, 40f, 18f, Color(0xFFFFF8E8))),
        "tidewater" to DrawnCover(Color(0xFF227795), Color(0xFF0D3B4F), 180f, CoverShape.Band(54f, 18f, -10f, Color(0xE69FDCEC))),
        "small-hours" to DrawnCover(Color(0xFF5A3470), Color(0xFF241433), 160f, CoverShape.Circle(66f, 34f, 12f, Color(0xFFEAD8F6))),
        "velvet-engine" to DrawnCover(Color(0xFF9A2340), Color(0xFF4A0F22), 150f, CoverShape.Triangle(50f, 52f, 24f, Color(0xFFF17E8F))),
        "glasswork" to DrawnCover(Color(0xFF9FD3E6), Color(0xFF4F8EB3), 160f, CoverShape.Diamond(50f, 50f, 20f, Color(0xE6FFFFFF))),
        "glass-hours" to DrawnCover(Color(0xFF6F6AA8), Color(0xFF2C2A4A), 160f, CoverShape.Ring(50f, 50f, 20f, 7f, Color(0xFFD9D4FF))),
        "harbour-lights" to DrawnCover(Color(0xFF1D4B78), Color(0xFF0C2240), 180f, CoverShape.Circle(50f, 70f, 14f, Color(0xFFFFD166))),
        "lumen-coast" to DrawnCover(Color(0xFF2F8F83), Color(0xFF0E3E3A), 150f, CoverShape.Circle(50f, 62f, 22f, Color(0xFFE9F7D9))),
        "sable-finch" to DrawnCover(Color(0xFFA4774F), Color(0xFF4A3020), 150f, CoverShape.Triangle(50f, 56f, 22f, Color(0xFF2A1A12))),
    )

    /** The cover for [artId]: the pictures' own, or one made from the id, the same every time. */
    fun forArt(artId: String): DrawnCover = covers[artId] ?: seeded(artId)

    private fun seeded(seed: String): DrawnCover {
        val hash = seed.hashCode()
        val hue = ((hash ushr 4) % 360).toFloat()
        val from = Color.hsl(hue, 0.5f, 0.45f)
        val to = Color.hsl((hue + 30f) % 360f, 0.55f, 0.18f)
        val mark = Color.hsl((hue + 180f) % 360f, 0.6f, 0.85f)
        val shape = when ((hash ushr 16) and 3) {
            0 -> CoverShape.Circle(50f, 50f, 20f, mark)
            1 -> CoverShape.Band(50f, 16f, -20f, mark)
            2 -> CoverShape.Diamond(50f, 50f, 18f, mark)
            else -> CoverShape.Ring(50f, 50f, 20f, 7f, mark)
        }
        return DrawnCover(from, to, 160f, shape)
    }
}
