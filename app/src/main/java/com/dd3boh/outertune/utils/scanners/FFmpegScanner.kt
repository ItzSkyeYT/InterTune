/*
 * Copyright (C) 2025 O​u​t​er​Tu​ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.utils.scanners

import android.os.ParcelFileDescriptor
import android.util.Log
import com.dd3boh.outertune.constants.DEBUG_SAVE_OUTPUT
import com.dd3boh.outertune.constants.EXTRACTOR_DEBUG
import com.dd3boh.outertune.db.entities.AlbumEntity
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.db.entities.FormatEntity
import com.dd3boh.outertune.db.entities.GenreEntity
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.models.ArtistCredit
import com.dd3boh.outertune.models.SongTempData
import com.dd3boh.outertune.ui.utils.ARTIST_SEPARATORS
import com.dd3boh.outertune.ui.utils.EXTRACTOR_TAG
import wah.mikooomich.ffMetadataEx.AudioMetadata
import wah.mikooomich.ffMetadataEx.FFMetadataEx
import wah.mikooomich.ffMetadataEx.FFmpegWrapper
import java.io.File
import java.lang.Integer.parseInt
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.roundToLong

const val toSeconds = 1000 * 60 * 16.7 // convert FFmpeg duration to seconds

class FFmpegScanner() : MetadataScanner {
    // load advanced scanner libs
    init {
//        System.loadLibrary("avcodec")
//        System.loadLibrary("avdevice")
//        System.loadLibrary("avfilter")
//        System.loadLibrary("avformat")
//        System.loadLibrary("avutil")
//        System.loadLibrary("swresample")
//        System.loadLibrary("swscale")
        System.loadLibrary("ffMetadataEx")
    }

    /**
     * Given a path to a file, extract necessary metadata.
     *
     * @param file Full file path
     * @param rules with Unreleased.TAGS_KEEP_AMPERSAND on, how the artist and genre tags are read (TagNames). FFmpeg
     *   gives a tag's values in one text ("A;B"), so each text is cut. Null cuts them as before.
     */
    override suspend fun getAllMetadataFromFile(file: File, rules: TagNames.Rules?): SongTempData {
        if (EXTRACTOR_DEBUG)
            Log.v(EXTRACTOR_TAG, "Starting Full Extractor session on: ${file.absolutePath}")

        val ffmpeg = FFmpegWrapper()

        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            val data: AudioMetadata? = ffmpeg.getFullAudioMetadata(fd.dup().detachFd())

            if (data == null) {
                Log.e(EXTRACTOR_TAG, "Fatal extraction error")
                throw RuntimeException("Fatal FFmpeg scanner extraction error")
            }
            if (data.status != 0) {
                throw RuntimeException("Fatal FFmpeg scanner extraction error. Status: ${data.status}")
            }
            if (EXTRACTOR_DEBUG && DEBUG_SAVE_OUTPUT) {
                Log.v(EXTRACTOR_TAG, "Full output for: ${file.absolutePath} \n $data")
            }

            val songId = SongEntity.generateSongId()
            var rawTitle: String? = data.title
            val rawArtists: String? = data.artist
            var albumName: String? = data.album
            val genres: String? = data.genre
            // "track: 4/12" in MP3 and M4A files, "TRACKNUMBER: 4" in Vorbis comments (TrackTags).
            val (trackNumber, discNumber) = TrackTags.fromFfmpegTags(data.extrasRaw.toList())
            var rawDate: String? = null
            val codec: String? = data.codec
            val type: String? = data.codecType?.lowercase()
            val bitrate: Long = data.bitrate
            val sampleRate: Int = data.sampleRate
            val channels: Int = data.channels
            val duration: Long = (data.duration / toSeconds).roundToLong()

            var artistList: MutableList<ArtistEntity> = ArrayList<ArtistEntity>()
            var genresList: MutableList<GenreEntity> = ArrayList<GenreEntity>()
            // With rules: the texts of the artist and genre tags found among the extra values, read below.
            val artistTexts = ArrayList<String>()
            val artistsTexts = ArrayList<String>()
            val genreTexts = ArrayList<String>()

            var extraData: String = "" // extra data field

            // read extra data from FFmpeg
            // album, artist, genre, title all have their own fields, but it is not detected for all songs. We use the
            // extra values to supplement those.
            data.extrasRaw.forEach {
                val tag = it.substringBefore(':').trim()
                when (tag) {
                    // why the fsck does an error here get swallowed silently????
                    "ALBUM", "album" -> {
                        if (albumName == null) {
                            albumName = it.substringAfter(':').trim()
                        }
                    }

                    "ARTISTS", "ARTIST", "artist" -> {
                        if (rules != null) {
                            if (tag == "ARTISTS") artistsTexts.add(it.substringAfter(':')) else artistTexts.add(it.substringAfter(':'))
                        } else {
                            ArtistCredit.fromTag(it.substringAfter(':')).forEach { artistVal ->
                                artistList.add(ArtistEntity(ArtistEntity.generateArtistId(), artistVal, isLocal = true))
                            }
                        }
                    }

                    "DATE", "date" -> rawDate = it.substringAfter(':').trim()
                    "GENRE", "genre" -> {
                        if (rules != null) {
                            // After its colon: the line was cut first, and "GENRE: R&B" read as "R" and "B".
                            genreTexts.add(it.substringAfter(':'))
                        } else {
                            val splitGenres = it.split(ARTIST_SEPARATORS)
                            splitGenres.forEach { genreVal ->
                                genresList.add(
                                    GenreEntity(
                                        GenreEntity.generateGenreId(),
                                        genreVal.substringAfter(':').trim(),
                                        isLocal = true
                                    )
                                )
                            }
                        }
                    }

                    "TITLE", "title" -> {
                        if (rawTitle == null) {
                            rawTitle = it.substringAfter(':').trim()
                        }
                    }

                    // Read above.
                    "TRACKNUMBER", "DISCNUMBER", "track", "disc" -> Unit

                    else -> {
                        extraData += "$tag: $it\n"
                    }
                }
            }


            /**
             * These vars need a bit more parsing
             */

            val title: String =
                if (rawTitle != null && !rawTitle.isBlank()) { // songs with no title tag
                    rawTitle.trim()
                } else {
                    file.absolutePath.substringAfterLast('/').substringBeforeLast('.')
                }

            // should never be invalid if scanner even gets here fine...
            val dateModified =
                LocalDateTime.ofInstant(Instant.ofEpochMilli(file.lastModified()), ZoneOffset.UTC)
            val albumId = if (albumName != null) AlbumEntity.generateAlbumId() else null
            val mime = if (type != null) {
                "${type.trim()}/${file.extension}"
            } else {
                "—"
            }

            /**
             * Parse the more complicated structures
             */

            val timeNow = LocalDateTime.now()

            var year: Int? = null
            var date: LocalDateTime? = null

            // parse album
            val albumEntity = if (albumName != null && albumId != null) AlbumEntity(
                id = albumId,
                title = albumName,
                thumbnailUrl = file.absolutePath,
                songCount = 1,
                duration = duration.toInt(),
                isLocal = true
            ) else null

            if (rules != null) {
                // Every text cut on its own (listed = false), an ARTISTS list before ARTIST: FFmpeg's own artist
                // field is whichever of the two the file had last.
                TagNames.artists(listOfNotNull(rawArtists) + artistTexts, artistsTexts, rules, listed = false).forEach { artistVal ->
                    artistList.add(ArtistEntity(ArtistEntity.generateArtistId(), artistVal, isLocal = true))
                }
                TagNames.genres(listOfNotNull(genres) + genreTexts, listed = false).forEach { genreVal ->
                    genresList.add(GenreEntity(GenreEntity.generateGenreId(), genreVal, isLocal = true))
                }
            } else {
                // parse artist
                ArtistCredit.fromTag(rawArtists).forEach { artistVal ->
                    artistList.add(ArtistEntity(ArtistEntity.generateArtistId(), artistVal, isLocal = true))
                }

                // parse genre
                genres?.split(";")?.forEach { element ->
                    val genreVal = element.trim()
                    genresList.add(GenreEntity(GenreEntity.generateGenreId(), genreVal, isLocal = true))
                }
            }

            // parse date and year
            try {
                if (rawDate != null) {
                    try {
                        date = LocalDate.parse(rawDate.substringAfter(';').trim()).atStartOfDay()
                    } catch (e: Exception) {
                    }

                    year = date?.year ?: parseInt(rawDate.trim())
                }
            } catch (e: Exception) {
                // user error at this point. I am not parsing all the weird ways the string can come in
            }

            artistList = artistList.filterNot { it.name.isBlank() }.distinctBy { it.name }.toMutableList()
            genresList = genresList.filterNot { it.title.isBlank() }.distinctBy { it.title }.toMutableList()

            return SongTempData(
                Song(
                    song = SongEntity(
                        id = songId,
                        title = title,
                        duration = duration.toInt(), // we use seconds for duration
                        thumbnailUrl = file.absolutePath,
                        trackNumber = trackNumber,
                        discNumber = discNumber,
                        albumId = albumId,
                        albumName = albumName,
                        year = year,
                        date = date,
                        dateModified = dateModified,
                        isLocal = true,
                        inLibrary = timeNow,
                        localPath = file.absolutePath
                    ),
                    artists = artistList,
                    // album not working
                    album = albumEntity,
                    genre = genresList
                ),
                FormatEntity(
                    id = songId,
                    itag = -1,
                    mimeType = mime,
                    codecs = codec?.trim() ?: "—",
                    bitrate = bitrate.toInt(),
                    sampleRate = sampleRate,
                    contentLength = duration,
                    extraComment = if (!extraData.isBlank()) extraData else null
                )
            )
        }
    }

    companion object {
        const val VERSION_STRING = "${FFMetadataEx.VERSION_NAME} (${FFMetadataEx.VERSION_CODE})"
    }
}