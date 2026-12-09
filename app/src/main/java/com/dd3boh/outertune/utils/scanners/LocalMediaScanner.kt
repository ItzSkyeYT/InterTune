/*
 * Copyright (C) 2025 O‌ute‌rTu‌ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.utils.scanners

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ext.SdkExtensions
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.compose.ui.util.fastDistinctBy
import androidx.compose.ui.util.fastFilter
import androidx.compose.ui.util.fastMapNotNull
import androidx.datastore.preferences.core.edit
import androidx.documentfile.provider.DocumentFile
import androidx.documentfile.provider.TreeDocumentFileOt
import com.dd3boh.outertune.constants.AutomaticScannerKey
import com.dd3boh.outertune.constants.ENABLE_FFMETADATAEX
import com.dd3boh.outertune.constants.SCANNER_DEBUG
import com.dd3boh.outertune.constants.SYNC_SCANNER
import com.dd3boh.outertune.constants.ScannerImpl
import com.dd3boh.outertune.constants.ScannerImplKey
import com.dd3boh.outertune.constants.ScannerM3uMatchCriteria
import com.dd3boh.outertune.constants.ScannerMatchCriteria
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.scannerWhitelistExts
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.AlbumEntity
import com.dd3boh.outertune.db.entities.Artist
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.db.entities.FormatEntity
import com.dd3boh.outertune.db.entities.GenreEntity
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.db.entities.SongAlbumMap
import com.dd3boh.outertune.db.entities.SongArtistMap
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.db.entities.SongGenreMap
import com.dd3boh.outertune.models.ArtistCredit
import com.dd3boh.outertune.models.CulmSongs
import com.dd3boh.outertune.models.DirectoryTree
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.SongTempData
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.ui.utils.ARTIST_SEPARATORS
import com.dd3boh.outertune.utils.closestAlbumMatch
import com.dd3boh.outertune.utils.closestMatch
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.lmScannerCoroutine
import com.dd3boh.outertune.utils.reportException
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import com.dd3boh.outertune.utils.Toaster

class LocalMediaScanner(val context: Context, scannerImpl: ScannerImpl) {
    private val TAG = LocalMediaScanner::class.simpleName.toString()
    private var advancedScannerImpl: MetadataScanner = when (scannerImpl) {
        ScannerImpl.TAGLIB -> TagLibScanner()
        ScannerImpl.FFMPEG_EXT -> if (ENABLE_FFMETADATAEX) FFmpegScanner() else TagLibScanner()
        ScannerImpl.MEDIASTORE -> MediaStoreExtractor() // unused
    }

    init {
        Log.i(
            TAG,
            "Creating scanner instance with scannerImpl:  ${advancedScannerImpl.javaClass.name}, requested: $scannerImpl"
        )
    }

    /**
     * The scan folders the last scanLocal could not list, as absolute paths, null for one whose
     * path is not known. Songs under them are left alone by the disable passes. See
     * ScanMerge.coveredByUnlistedRoot. For the MediaStore sync, the folders MediaStore had no
     * answer for (MediaStoreAnswer).
     */
    private var unlistedRoots: List<String?> = emptyList()

    /**
     * What the last scan met in each scan folder, and how many songs it found and could not read.
     * The page that started the scan says something when it found nothing (ScanReport).
     */
    var lastFolders: List<ScanReport.Folder> = emptyList()
        private set
    private val unreadable = AtomicInteger(0)
    val unreadableFiles: Int get() = unreadable.get()

    /**
     * Songs found in a scan folder whose files have no path the scanner can open: a folder picked in a place of the
     * picker whose ids are not paths (#243: Downloads' numbered files on Android 9). They are left out of the
     * library and said apart from the unreadable ones, since the way out is to add the folder again.
     */
    private val elsewhere = AtomicInteger(0)
    val elsewhereFiles: Int get() = elsewhere.get()

    /**
     * For the numbers a scan ends with ([ScanCount], #413): the paths it could not read, and those it counted as the
     * same song as another file, each with that file's path. The scan's jobs write them side by side. Nothing reads them
     * to decide what the scan keeps.
     */
    private val unreadablePaths: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val merged = ConcurrentHashMap<String, String>()

    suspend fun advancedScan(
        uri: Uri,
        tagRules: TagNames.Rules? = null,
    ): SongTempData {
        // Not an IOException: in the full sync, one such song ended the whole scan ("Scanner failed: Could not access
        // file", #243). It is counted and left out instead, like a song that cannot be read.
        val file = fileFromUri(context, uri) ?: throw NoFilePathException("No file path for $uri")
        return advancedScan(file, tagRules)
    }

    /**
     * Compiles a song with all it's necessary metadata. Unlike MediaStore,
     * this also supports multiple artists, multiple genres (TBD), and a few extra details (TBD).
     *
     * @param tagRules how the artist and genre tags are read (TagNames), with Unreleased.TAGS_KEEP_AMPERSAND on;
     *   null reads them as before.
     */
    suspend fun advancedScan(
        file: File,
        tagRules: TagNames.Rules? = null,
    ): SongTempData {
        val path = file.absolutePath
        try {
            if (!file.exists()) throw IOException("File not found")

            // decide which scanner to use
            val ffmpegData =
                if (advancedScannerImpl is TagLibScanner || (ENABLE_FFMETADATAEX && advancedScannerImpl is FFmpegScanner)) {
                    advancedScannerImpl.getAllMetadataFromFile(file, tagRules)
                } else {
                    throw RuntimeException("Unsupported extractor")
                }

            return ffmpegData
        } catch (e: Exception) {
            when (e) {
                is IOException, is IllegalArgumentException, is IllegalStateException -> {
                    if (SCANNER_DEBUG) {
                        e.printStackTrace()
                    }
                    unreadablePaths.add(path)
                    throw InvalidAudioFileException("Failed to access file or not in a playable format: ${e.message} for: $path")
                }

                else -> {
                    if (SCANNER_DEBUG) {
                        Log.w(TAG, "ERROR READING METADATA: ${e.message} for: $path")
                        e.printStackTrace()
                    }

                    // we still want the song to be playable even if metadata extractor fails
                    return SongTempData(
                        Song(
                            SongEntity(
                                SongEntity.generateSongId(),
                                path.substringAfterLast('/'),
                                thumbnailUrl = null,
                                isLocal = true,
                                inLibrary = LocalDateTime.now(),
                                localPath = path
                            ),
                            artists = ArrayList()
                        ),
                        null
                    )
                }
            }
        }

    }


    /**
     * Scan the given scan paths for songs given a list of paths to scan for.
     * This will replace all data in the database for a given song.
     *
     * @param scanPaths List of whitelist paths to scan under. This assumes
     * the current directory is /storage/emulated/0/ a.k.a, /sdcard.
     * For example, to scan under Music and Documents/songs --> ("Music", Documents/songs)
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun scanLocal(
        scanPaths: String,
        excludedScanPaths: String,
    ): List<Uri> {
        val songs = ArrayList<Uri>()
        Log.i(TAG, "------------ SCAN: Starting Full Scanner ------------")
        scannerState.value = 1
        scannerProgressProbe.value = 0
        scannerProgressTotal.value = 0
        scannerProgressCurrent.value = -1

        val scanPaths = uriListFromString(scanPaths)
        val excludedScanPaths = uriListFromString(excludedScanPaths)

        val unlisted = ArrayList<Uri>()
        val report = ArrayList<ScanReport.Folder>()
        unreadable.set(0)
        elsewhere.set(0)
        startCount()
        val found = getScanFiles(scanPaths, excludedScanPaths, context, unlisted, report)
        lastFolders = report
        // absoluteFilePathFromUri, not fileFromUri: unlisted holds the scan paths as the picker
        // returned them, tree addresses with no document part, which fileFromUri throws on from
        // API 30 (and reads as an unknown root before it). getScanFiles already built each one's
        // document address, so this conversion cannot throw either.
        unlistedRoots = unlisted.map { absoluteFilePathFromUri(context, it) }
        if (unlisted.isNotEmpty()) {
            Log.w(TAG, "Could not list ${unlisted.size} scan folder(s), their songs are kept as they are: $unlisted")
        }
        found.forEach { uri ->
            if (SCANNER_DEBUG)
                Log.v(TAG, "PATH: $uri")

            songs.add(uri)
        }

        scannerState.value = 0
        Log.i(TAG, "------------ SCAN: Finished Full Scanner ------------")
        return songs.toList()
    }

    /**
     * Update the Database with local files
     *
     * @param database
     * @param newSongs
     * @param matchStrength How lax should the scanner be
     * @param strictFileNames Whether to consider file names
     * @param refreshExisting Setting this this to true will updated existing songs
     * with new information, else existing song's data will not be touched, regardless
     * whether it was actually changed on disk
     *
     * Inserts a song if not found
     * Updates a song information depending on if refreshExisting value
     *
     * @param tagRules set when the songs were read with TagNames (Unreleased.TAGS_KEEP_AMPERSAND): a known song's
     * artists and genres are then linked to the stored ones of the very same name only (TagNames.sameName).
     */
    suspend fun syncDB(
        database: MusicDatabase,
        newSongs: java.util.ArrayList<SongTempData>,
        matchStrength: ScannerMatchCriteria,
        strictFileNames: Boolean,
        strictFilePaths: Boolean,
        refreshExisting: Boolean = false,
        noDisable: Boolean = false,
        tagRules: TagNames.Rules? = null,
    ) {
        if (scannerState.value > 0) {
            Log.i(TAG, "------------ SYNC: Scanner in use. Aborting Local Library Sync ------------")
            return
        }
        Log.i(TAG, "------------ SYNC: Starting Local Library Sync ------------")
        scannerState.value = 3
        scannerProgressCurrent.value = 0
        scannerProgressProbe.value = 0
        // deduplicate
        val finalSongs = ArrayList<SongTempData>()
        if (strictFilePaths) {
            finalSongs.addAll(newSongs)
        } else {
            newSongs.forEach { song ->
                // The first file met of a song is kept and the others are left out. Which file each was counted as is
                // put down for the report (#413): nothing said that a file had been left out this way.
                val same = finalSongs.firstOrNull { s -> compareSong(song.song, s.song, matchStrength, strictFileNames) }
                if (same == null) {
                    finalSongs.add(song)
                } else {
                    countMerged(song.song.song.localPath, same.song.song.localPath)
                }
            }
        }
        Log.d(TAG, "Entries to process: ${newSongs.size}. After dedup: ${finalSongs.size}")
        scannerProgressTotal.value = finalSongs.size
        val mod = if (newSongs.size < 200) {
            30
        } else if (newSongs.size < 800) {
            70
        } else {
            140
        }

        val allLocalSongs = database.allLocalDbSongs()
        // sync
        var runs = 0
        finalSongs.forEach { song ->
            Log.v(TAG, "s --> ${song.song.song.title}, ${song.song.song.localPath}")
            runs++
            if (SCANNER_DEBUG && runs % mod == 0) {
                Log.d(TAG, "------------ SYNC: Local Library Sync: $runs/${finalSongs.size} processed ------------")
            }
            if (runs % mod == 0) {
                scannerProgressCurrent.value = runs
            }

            if (scannerRequestCancel) {
                if (SCANNER_DEBUG)
                    Log.i(TAG, "WARNING: Requested to cancel Local Library Sync. Aborting.")
                throw ScannerAbortException("Scanner canceled during Local Library Sync")
            }

            // check if this song is known to the library. The row for the same file comes first:
            // matching on the title alone missed it whenever the title tag had changed, a second
            // row was added for the same path, and finalize() then deleted one of the two, likes
            // and all.
            val songMatch = allLocalSongs.filter { it.song.localPath == song.song.song.localPath }
                .ifEmpty {
                    allLocalSongs.filter {
                        return@filter it.song.title.contains(song.song.title, true) &&
                                compareSong(it, song.song, matchStrength, strictFileNames, strictFilePaths)
                    }
                }

            if (SCANNER_DEBUG) {
                Log.v(TAG, "Found songs that match: ${songMatch.size}")
                if (songMatch.isNotEmpty()) {
                    Log.v(TAG, "FIRST Found songs ${songMatch.first().song.title}")
                }
            }


            if (songMatch.isNotEmpty()) { // known song, update the song info in the database
                if (SCANNER_DEBUG)
                    Log.v(TAG, "Found in database, updating song: ${song.song.title} rescan = $refreshExisting")

                val oldSong = songMatch.first().song
                // Matched by its tags to a song the library has with another file: the song takes this file below, and
                // the file it had is out of the library, unless it was only moved here. Put down for the report (#413).
                oldSong.localPath?.let { countMerged(it, song.song.song.localPath) }
                // Metadata from the file, likes and dates from the row. See ScanMerge.
                val songToUpdate = ScanMerge.intoExisting(song.song.song, oldSong)

                // don't run if we will update these values in rescan anyways
                // always ensure inLibrary and local path values are valid
                if (!refreshExisting && (oldSong.inLibrary == null || oldSong.localPath == null)) {
                    database.transaction {
                        update(songToUpdate)

                        // update format
                        if (song.format != null) {
                            upsertFormatKeepingLoudness(song.format.copy(id = songToUpdate.id))
                        }
                    }
                }


                if (!refreshExisting) {
                    if (oldSong.localPath != songToUpdate.localPath && oldSong.inLibrary != null) {
                        // always update the path and library path they change
                        database.updateLocalSongPath(songToUpdate.id, songToUpdate.inLibrary, songToUpdate.localPath)
                    }
                    return@forEach
                }
                // below is only for when rescan is enabled

                val artistsToDo = ArrayList<Pair<ArtistEntity?, ArtistEntity>>()
                val genreToDo = ArrayList<Pair<GenreEntity?, GenreEntity>>()
                var albumToDo: Pair<AlbumEntity?, AlbumEntity>? = null

                // update artists and genre
                database.transaction {
                    // get any existing matches
                    // With TagNames, the very same name only: by a name's part, Rock went under Hard Rock and
                    // Daryl Hall under Daryl Hall & John Oates. A YouTube artist of the same name still takes them.
                    song.song.artists.forEachIndexed { index, it ->
                        val dbQuery = this.artistsByNameFuzzy(it.name).sortedBy { item -> item.name.length }
                        val dbArtist = if (tagRules != null) TagNames.sameName(it.name, dbQuery) { row -> row.name }
                        else closestMatch(it.name, dbQuery)
                        artistsToDo.add(Pair(dbArtist, it))
                    }
                    song.song.genre?.forEachIndexed { index, it ->
                        val dbGenre = if (tagRules != null) TagNames.sameName(it.title, genreByNameFuzzy(it.title)) { row -> row.title }
                        else genreByNameFuzzy(it.title).firstOrNull()
                        genreToDo.add(Pair(dbGenre, it))
                    }

                    song.song.album?.let {
                        val dbQuery = localAlbumsByNameFuzzy(it.title).sortedBy { item -> item.title.length }
                        albumToDo = Pair(closestAlbumMatch(it.title, dbQuery), it)
                    }

                    // update song
                    update(
                        songToUpdate.copy(
                            albumId = albumToDo?.first?.id ?: albumToDo?.second?.id,
                            albumName = albumToDo?.first?.title ?: albumToDo?.second?.title
                        )
                    )
                    if (song.format != null) {
                        upsertFormatKeepingLoudness(song.format.copy(id = songToUpdate.id))
                    }

                    // destroy existing artist links
                    unlinkSongArtists(songToUpdate.id)
                    unlinkSongAlbums(songToUpdate.id)
                    unlinkSongGenres(songToUpdate.id)

                    artistsToDo.forEachIndexed { index, item ->
                        if (item.first == null) {
                            // artist does not exist in db, add it then link it
                            insert(item.second)
                            insert(SongArtistMap(songToUpdate.id, item.second.id, index))
                        } else {
                            // artist does  exist in db, link to it
                            insert(SongArtistMap(songToUpdate.id, item.first!!.id, index))
                        }
                    }

                    genreToDo.forEachIndexed { index, item ->
                        if (item.first == null) {
                            // genre does not exist in db, add it then link it
                            insert(item.second)
                            insert(SongGenreMap(songToUpdate.id, item.second.id, index))
                        } else {
                            // genre does exist in db, link to it
                            insert(SongGenreMap(songToUpdate.id, item.first!!.id, index))
                        }
                    }

                    albumToDo?.let { album ->
                        if (album.first == null) {
                            // album does not exist in db, add it then link it
                            insert(album.second)
                            insert(SongAlbumMap(songToUpdate.id, album.second.id, 0))
                        } else {
                            // album does  exist in db, link to it. A song that was already in it
                            // is not counted again, or every full rescan added one per song.
                            val alreadyInAlbum = oldSong.albumId == album.first!!.id
                            update(
                                album.first!!.copy(
                                    thumbnailUrl = album.second.thumbnailUrl,
                                    songCount = album.first!!.songCount + if (alreadyInAlbum) 0 else 1
                                )
                            )
                            insert(SongAlbumMap(songToUpdate.id, album.first!!.id, album.first!!.songCount))
                        }
                    }
                }
            } else { // new song
                if (SCANNER_DEBUG)
                    Log.v(TAG, "NOT found in database, adding song: ${song.song.title}")

                database.transaction {
                    insert(song.song.toMediaMetadata())
                    song.format?.let {
                        upsertFormatKeepingLoudness(it.copy(id = song.song.id))
                    }
                }
            }
        }

        scannerProgressCurrent.value = scannerProgressTotal.value
        // do not delete songs from database automatically, we just disable them
        if (!noDisable) {
            finalize(database)
            disableSongs(finalSongs.map { it.song }, database)
        }
        scannerState.value = 0
        Log.i(TAG, "------------ SYNC: Finished Local Library Sync ------------")
    }

    /**
     * A faster scanner implementation that adds new songs to the database,
     * and does not touch older songs entries (apart from removing
     * inacessable songs from libaray).
     *
     * No remote artist lookup is done
     *
     * WARNING: cachedDirectoryTree is not refreshed and may lead to inconsistencies.
     * It is highly recommend to rebuild the tree after scanner operation
     *
     * @param newSongs List of songs. This is expecting a barebones DirectoryTree
     * (only paths are necessary), thus you may use the output of refreshLocal().toList()
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun quickSync(
        database: MusicDatabase,
        newSongs: List<Uri>,
        matchCriteria: ScannerMatchCriteria,
        strictFileNames: Boolean,
        strictFilePaths: Boolean,
    ) {
        Log.i(TAG, "------------ SYNC: Starting Quick (additive delta) Library Sync ------------")
        Log.d(TAG, "Entries to process: ${newSongs.size}")
        val tagRules = if (Unreleased.TAGS_KEEP_AMPERSAND) TagNames.rules(context) else null
        scannerState.value = 2
        scannerProgressTotal.value = newSongs.size
        scannerProgressCurrent.value = 0
        scannerProgressProbe.value = 0

        Log.d(TAG, "Scanning for files...")
        // get list of all songs in db, then get songs unknown to the database
        // TODO: duplicate songs with different paths will cycle through paths, causing it to be synced instead of ignored...
        val allSongs = database.allLocalSongs().fastMapNotNull { it.song.localPath }.toSet()
        val converted = newSongs.fastMapNotNull { fileFromUri(context, it)?.absolutePath }
        // The songs with no path were dropped here without a word: a scan of such a folder found "no music" (#243).
        elsewhere.addAndGet(newSongs.size - converted.size)
        val delta = converted.minus(allSongs)
        Log.d(TAG, "Songs found: ${delta.size}")
        val mod = if (newSongs.size < 20) {
            2
        } else if (newSongs.size < 50) {
            8
        } else {
            20
        }

        val finalSongs = ArrayList<SongTempData>()
        val scannerJobs = ArrayList<Deferred<SongTempData?>>()

        // Get song basic metadata
        delta.forEach { s ->
            if (scannerRequestCancel) {
                Log.i(TAG, "WARNING: Requested to cancel. Aborting.")
                throw ScannerAbortException("Scanner canceled during Quick (additive delta) Library Sync")
            }

            if (SCANNER_DEBUG) {
                Log.v(TAG, "PATH: $s")
            }

            if (!SYNC_SCANNER) {
                // use async scanner
                runBlocking {
                    scannerJobs.add(
                        async(lmScannerCoroutine) {
                            var ret: SongTempData?
                            if (scannerRequestCancel) {
                                Log.i(TAG, "WARNING: Canceling advanced scanner job.")
                                throw ScannerAbortException("")
                            }
                            try {
                                ret = advancedScan(File(s), tagRules)
                                scannerProgressProbe.value++
                                if (SCANNER_DEBUG && scannerProgressProbe.value % mod == 0) {
                                    Log.d(
                                        TAG,
                                        "------------ SCAN: Full Scanner: ${scannerProgressProbe.value} discovered ------------"
                                    )
                                }
                                if (scannerProgressProbe.value % mod == 0) {
                                    scannerProgressCurrent.value = scannerProgressProbe.value
                                }
                            } catch (e: InvalidAudioFileException) {
                                unreadable.incrementAndGet()
                                ret = null
                            }
                            ret
                        }
                    )
                }
            } else {
                if (scannerRequestCancel) {
                    Log.i(TAG, "WARNING: Requested to cancel. Aborting.")
                    throw ScannerAbortException("Scanner canceled during Quick (additive delta) Library Sync")
                }
                // force synchronous scanning of songs. Do not catch errors
                finalSongs.add(advancedScan(File(s), tagRules))
                scannerProgressProbe.value++
                if (SCANNER_DEBUG && scannerProgressProbe.value % 5 == 0) {
                    Log.d(
                        TAG,
                        "------------ SCAN: Full Scanner: ${scannerProgressProbe.value} discovered ------------"
                    )
                }
                if (scannerProgressProbe.value % 5 == 0) {
                    scannerProgressCurrent.value = scannerProgressProbe.value
                }
            }
        }

        if (!SYNC_SCANNER) {
            // use async scanner
            scannerJobs.awaitAll()
        }

        // add to finished list
        scannerJobs.forEach {
            val song = it.getCompleted()
            song?.song?.let { finalSongs.add(song) }
        }

        if (finalSongs.isNotEmpty()) {
            scannerState.value = 0
            syncDB(database, finalSongs, matchCriteria, strictFileNames, strictFilePaths, noDisable = true, tagRules = tagRules)
            scannerState.value = 2
        } else {
            Log.i(TAG, "Not syncing, no valid songs found!")
        }

        scannerProgressCurrent.value = scannerProgressProbe.value
        // we handle disabling songs here instead
        scannerState.value = 3
        disableSongsByPath(converted, database)
        finalize(database)
        countScan(database, converted, matchCriteria, strictFileNames, strictFilePaths)

        scannerState.value = 0
        Log.i(TAG, "------------ SYNC: Finished Quick (additive delta) Library Sync ------------")
    }


    /**
     * Run a full scan and ful database update. This will update all song data in the
     * database of all songs, and also disable inacessable songs
     *
     * No remote artist lookup is done
     *
     * WARNING: cachedDirectoryTree is not refreshed and may lead to inconsistencies.
     * It is highly recommend to rebuild the tree after scanner operation
     *
     * @param newSongs List of songs. This is expecting a barebones DirectoryTree
     * (only paths are necessary), thus you may use the output of refreshLocal().toList()
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun fullSync(
        database: MusicDatabase,
        newSongs: List<Uri>,
        matchCriteria: ScannerMatchCriteria,
        strictFileNames: Boolean,
        strictFilePaths: Boolean,
    ) {
        Log.i(TAG, "------------ SYNC: Starting FULL Library Sync ------------")
        Log.d(TAG, "Entries to process: ${newSongs.size}")
        // The full rescan a save of the rules owes (TagNames.rescanDone), read before them: a save while this runs
        // owes another one.
        val owedAt = if (Unreleased.TAGS_KEEP_AMPERSAND) TagNames.rescanOwed(context) else null
        val tagRules = if (Unreleased.TAGS_KEEP_AMPERSAND) TagNames.rules(context) else null
        scannerState.value = 2
        scannerProgressTotal.value = newSongs.size
        scannerProgressCurrent.value = 0
        scannerProgressProbe.value = 0
        val mod = if (newSongs.size < 20) {
            2
        } else if (newSongs.size < 50) {
            8
        } else {
            20
        }

        val finalSongs = ArrayList<SongTempData>()
        val scannerJobs = ArrayList<Deferred<SongTempData?>>()

        // Get song basic metadata
        newSongs.forEach { uri ->
            if (scannerRequestCancel) {
                Log.i(TAG, "WARNING: Requested to cancel. Aborting.")
                throw ScannerAbortException("Scanner canceled during FULL Library Sync")
            }

            if (SCANNER_DEBUG)
                Log.d(TAG, "PATH: $uri")

            if (!SYNC_SCANNER) {
                // use async scanner
                runBlocking {
                    scannerJobs.add(
                        async(lmScannerCoroutine) {
                            if (scannerRequestCancel) {
                                Log.i(TAG, "WARNING: Canceling advanced scanner job.")
                                throw ScannerAbortException("")
                            }
                            try {
                                val ret = advancedScan(uri, tagRules)
                                scannerProgressProbe.value++
                                if (SCANNER_DEBUG && scannerProgressProbe.value % mod == 0) {
                                    Log.d(
                                        TAG,
                                        "------------ SCAN: Full Scanner: ${scannerProgressProbe.value} discovered ------------"
                                    )
                                }
                                if (scannerProgressProbe.value % mod == 0) {
                                    scannerProgressCurrent.value = scannerProgressProbe.value
                                }
                                ret
                            } catch (e: InvalidAudioFileException) {
                                unreadable.incrementAndGet()
                                null
                            } catch (e: NoFilePathException) {
                                elsewhere.incrementAndGet()
                                null
                            }
                        }
                    )
                }
            } else {
                // force synchronous scanning of songs. Do not catch errors
                finalSongs.add(advancedScan(uri, tagRules))
            }
        }

        if (!SYNC_SCANNER) {
            // use async scanner
            scannerJobs.awaitAll()
        }

        // add to finished list
        scannerJobs.forEach {
            val song = it.getCompleted()
            song?.song?.let { finalSongs.add(song) }
        }

        scannerProgressCurrent.value = scannerProgressProbe.value
        if (finalSongs.isNotEmpty()) {
            /**
             * TODO: Delete all local format entity before scan
             */
            scannerState.value = 0
            syncDB(database, finalSongs, matchCriteria, strictFileNames, strictFilePaths, refreshExisting = true, tagRules = tagRules)
            scannerState.value = 2
        } else {
            Log.i(TAG, "Not syncing, no valid songs found!")
        }
        // Every file read again with the rules read above.
        if (owedAt != null) TagNames.rescanDone(context, owedAt)
        // Every file found with a path, read or not. Those with none are counted apart (elsewhere).
        countScan(database, finalSongs.mapNotNull { it.song.song.localPath } + unreadablePaths, matchCriteria, strictFileNames, strictFilePaths)

        scannerState.value = 0
        Log.i(TAG, "------------ SYNC: Finished Quick (additive delta) Library Sync ------------")
    }


    /**
     * Run a full scan and ful database update. This will update all song data in the
     * database of all songs, and also disable inacessable songs
     *
     * No remote artist lookup is done
     *
     * WARNING: cachedDirectoryTree is not refreshed and may lead to inconsistencies.
     * It is highly recommend to rebuild the tree after scanner operation
     *
     * @param newSongs List of songs. This is expecting a barebones DirectoryTree
     * (only paths are necessary), thus you may use the output of refreshLocal().toList()
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun fullMediaStoreSync(
        database: MusicDatabase,
        scanPaths: List<Uri>,
        excludedScanPaths: List<Uri>,
        matchCriteria: ScannerMatchCriteria,
        strictFileNames: Boolean,
        strictFilePaths: Boolean,
        refreshExisting: Boolean,
    ) {
        Log.i(
            TAG,
            "------------ SYNC: Starting MediaStore FULL Library Sync, refreshExisting = $refreshExisting ------------"
        )
        // As in fullSync: the full rescan a save of the rules owes, read before them. A quick sync pays none.
        val owedAt = if (Unreleased.TAGS_KEEP_AMPERSAND && refreshExisting) TagNames.rescanOwed(context) else null
        val tagRules = if (Unreleased.TAGS_KEEP_AMPERSAND) TagNames.rules(context) else null
        scannerState.value = 2
        scannerProgressCurrent.value = 0
        scannerProgressProbe.value = 0

        val projection = arrayListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.TRACK,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.BITRATE)
                if (SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 15) {
                    add(MediaStore.Audio.Media.BITS_PER_SAMPLE)
                }
                add(MediaStore.Audio.Media.GENRE)
                add(MediaStore.Audio.Media.CD_TRACK_NUMBER)
//                add(MediaStore.Audio.Media.WRITER)
                add(MediaStore.Audio.Media.DISC_NUMBER)
            }
        }

        val mediaStoreSongs = ArrayList<SongTempData>()
        // Left out as on Excluded scan paths: counted for the report (ScanCount).
        val excludedPaths = ArrayList<String>()


        val contentResolver: ContentResolver = context.contentResolver
        // No folder to look in: nothing to scan, and nothing in the library changes. Going on would
        // also have disabled every local song below, since none of them would have been found.
        unreadable.set(0)
        elsewhere.set(0)
        startCount()
        val (selection, selectionArgs) = mediaStoreSelection(scanPaths.map { absoluteFilePathFromUri(context, it) })
            ?: run {
                Log.w(TAG, "------------ SYNC: No scan folder to look in, MediaStore sync skipped ------------")
                // Every folder's path was unknown: none of them could be looked in.
                lastFolders = scanPaths.map { ScanReport.Folder(folderName(context, it), listed = false, found = 0) }
                scannerState.value = 0
                return
            }
        // Converted to absolute paths, as scanPaths is above. MediaStore hands back absolute
        // paths, and compared with a tree address's own path ("/tree/...") they never matched, so
        // this scanner left nothing out.
        val excludedAbsolutePaths = excludedScanPaths.mapNotNull { absoluteFilePathFromUri(context, it) }

        // Query for audio files
        val cursor = contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection.toTypedArray(),
            selection,
            selectionArgs,
            null
        )
        cursor?.use { cursor ->
            // Columns indices
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val yearColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val dateModifiedColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val pathColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val packedTrackColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)

            var bitrateColumn: Int? = null
            var bitsPerSampleColumn: Int? = null
            var genreColumn: Int? = null
            var trackNumberColumn: Int? = null
            var discNumberColumn: Int? = null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bitrateColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.BITRATE)
                if (SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 15) {
                    bitsPerSampleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.BITS_PER_SAMPLE)
                }
                genreColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.GENRE)
                trackNumberColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.CD_TRACK_NUMBER)
                discNumberColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISC_NUMBER)
            }

            while (cursor.moveToNext()) {
                val id = SongEntity.generateSongId()
                val name = cursor.getString(nameColumn) // file name
                var title = cursor.getString(titleColumn) // song title
                val duration = cursor.getInt(durationColumn) / 1000
                val artist = cursor.getString(artistColumn)
                val album = cursor.getString(albumColumn)
                val rawYear = cursor.getString(yearColumn)
                val rawDateModified = cursor.getString(dateModifiedColumn)
                val path = cursor.getString(pathColumn)
                val mime = cursor.getString(mimeColumn)
                if (isPathExcluded(path, excludedAbsolutePaths)) {
                    excludedPaths.add(path)
                    continue
                }

                // extra stream info
                var bitrate: Int? = null
                var bitsPerSample: Int? = null
                var genre: String? = null
                var trackText: String? = null
                var discText: String? = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    bitrate = cursor.getInt(bitrateColumn!!)
                    if (SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 15) {
                        bitsPerSample = cursor.getInt(bitsPerSampleColumn!!)
                    }
                    genre = cursor.getString(genreColumn!!)
                    // As text, never getInt: see TrackTags.fromMediaStore.
                    trackText = cursor.getString(trackNumberColumn!!)
                    discText = cursor.getString(discNumberColumn!!)
                }
                val (trackNumber, discNumber) = TrackTags.fromMediaStore(
                    trackText,
                    discText,
                    if (cursor.isNull(packedTrackColumn)) null else cursor.getInt(packedTrackColumn),
                )

                if (SCANNER_DEBUG)
                    Log.d(TAG, "ID: $id, Name: $name, ARTIST: $artist, PATH: $path")

                if (title.isBlank()) { // songs with no title tag
                    title = name.substringBeforeLast('.')
                }

                val year = rawYear?.toIntOrNull()
                var dateModified: LocalDateTime? = null

                try {
                    rawDateModified?.toLongOrNull()?.let {
                        dateModified = LocalDateTime.ofInstant(Instant.ofEpochSecond(it), ZoneOffset.UTC)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                val artistList = ArrayList<ArtistEntity>()
                val genresList = ArrayList<GenreEntity>()


                if (tagRules != null) {
                    // One text each, as MediaStore keeps them: the artist cut at the marks ticked, the genre at ";".
                    TagNames.artists(listOfNotNull(artist), emptyList(), tagRules).forEach { artistVal ->
                        artistList.add(ArtistEntity(ArtistEntity.generateArtistId(), artistVal, isLocal = true))
                    }
                    TagNames.genres(listOfNotNull(genre)).forEach { genreVal ->
                        genresList.add(GenreEntity(GenreEntity.generateGenreId(), genreVal, isLocal = true))
                    }
                } else {
                    // Never a name left empty, as "A, B, & C" leaves one between its comma and its "&" (ArtistCredit.fromTag).
                    ArtistCredit.fromTag(artist).forEach { artistVal ->
                        artistList.add(ArtistEntity(ArtistEntity.generateArtistId(), artistVal, isLocal = true))
                    }

                    genre?.split(ARTIST_SEPARATORS)?.forEach { genreVal ->
                        genresList.add(GenreEntity(GenreEntity.generateGenreId(), genreVal, isLocal = true))
                    }
                }
                val albumID = AlbumEntity.generateAlbumId()
                val albumEntity = if (album != null) AlbumEntity(
                    id = albumID,
                    title = album,
                    thumbnailUrl = path,
                    songCount = 1,
                    duration = duration,
                    isLocal = true
                ) else null

                mediaStoreSongs.add(
                    SongTempData(
                        Song(
                            song = SongEntity(
                                id = id,
                                title = title,
                                duration = duration,
                                thumbnailUrl = path,
                                inLibrary = LocalDateTime.now(),
                                isLocal = true,
                                localPath = path,
                                trackNumber = trackNumber,
                                discNumber = discNumber,
                                albumId = albumID, // this is replaced later anwyays
                                albumName = album,
                                year = year,
                                dateModified = dateModified,
                            ),
                            artists = artistList,
                            // album not working
                            album = albumEntity,
                            genre = genresList
                        ),
                        FormatEntity(
                            id = id,
                            itag = -1,
                            mimeType = mime,
                            codecs = mime.substringAfter('/'),
                            bitrate = bitrate ?: -1,
                            sampleRate = bitsPerSample,
                            contentLength = duration.toLong(),
                            loudnessDb = null,
                        )
                    )
                )
            }
        }

        // A folder MediaStore gave nothing for, where the library has songs, is one it cannot speak for: it
        // answers nothing for a folder with a .nomedia file in it, or one Android has not indexed yet. Its
        // songs are kept below, not disabled with every song that is missing from the answer. This took
        // every local song out of the library at once. See MediaStoreAnswer.
        val folderPaths = scanPaths.map { absoluteFilePathFromUri(context, it) }
        val answered = mediaStoreSongs.mapNotNull { it.song.song.localPath }
        val kept = MediaStoreAnswer.foldersToKeep(
            folderPaths, answered, database.allLocalSongs().fastMapNotNull { it.song.localPath }, excludedAbsolutePaths
        )
        unlistedRoots = kept
        if (kept.isNotEmpty()) {
            Log.w(TAG, "MediaStore gave nothing for ${kept.size} scan folder(s), their songs are kept as they are: $kept")
        }

        // What each folder gave, for the note a scan ends with. A folder whose path is not known was
        // left out of the query above.
        lastFolders = scanPaths.mapIndexed { i, uri ->
            val path = folderPaths[i]
            ScanReport.Folder(
                folderName(context, uri),
                listed = path != null,
                found = if (path == null) 0 else answered.count { it.startsWith(path.trimEnd('/') + "/") },
                kept = path != null && path in kept,
                excluded = if (path == null) 0 else excludedPaths.count { it.startsWith(path.trimEnd('/') + "/") },
            )
        }

        // TODO: duplicate songs with different paths will cycle through paths, causing it to be synced instead of ignored...
        val finalSongs = if (!refreshExisting) {
            val allSongs = database.allLocalSongs().fastMapNotNull { it.song.localPath }.toSet()
            ArrayList(mediaStoreSongs.filterNot { it.song.song.localPath in allSongs })
        } else {
            mediaStoreSongs
        }

        scannerProgressCurrent.value = finalSongs.size
        if (finalSongs.isNotEmpty()) {
            /**
             * TODO: Delete all local format entity before scan
             */
            scannerState.value = 0
            syncDB(
                database, finalSongs, matchCriteria, strictFileNames, strictFilePaths,
                refreshExisting = refreshExisting, noDisable = true, tagRules = tagRules
            )

        } else {
            Log.i(TAG, "Not syncing, no valid songs found!")
        }
        // we handle disabling songs here instead
        scannerState.value = 3
        disableSongsByPath(answered, database)
        finalize(database)
        // Every song read again with the rules read above.
        if (owedAt != null) TagNames.rescanDone(context, owedAt)
        countScan(database, answered, matchCriteria, strictFileNames, strictFilePaths)
        scannerState.value = 0


        scannerState.value = 0
        Log.i(TAG, "------------ SYNC: Finished MediaStore FULL Library Sync ------------")
    }


    /**
     * Converts all local artists to remote artists if possible
     */
    suspend fun localToRemoteArtist(database: MusicDatabase) {
        if (scannerState.value > 0) {
            Log.i(TAG, "------------ SYNC: Scanner in use. Aborting youtubeArtistLookup job ------------")
            return
        }

        Log.i(TAG, "------------ SYNC: Starting youtubeArtistLookup job ------------")
        val prevScannerState = scannerState.value
        scannerState.value = 5

        val allLocal = database.allLocalArtists()
        scannerProgressTotal.value = allLocal.size
        scannerProgressCurrent.value = 0
        scannerProgressProbe.value = 0
        val mod = if (allLocal.size < 20) {
            2
        } else {
            8
        }

        allLocal.forEach { element ->
            val artistVal = element.name.trim()

            // check if this artist exists in DB already
            val databaseArtistMatch = database.artistsByNameFuzzy(artistVal).filter { artist ->
                // only look for remote artists here
                return@filter artist.name == artistVal && !artist.isLocal
            }

            if (SCANNER_DEBUG)
                Log.v(TAG, "ARTIST FOUND IN DB??? Results size: ${databaseArtistMatch.size}")

            // cancel here since this is where the real heavy action is
            if (scannerRequestCancel) {
                Log.i(TAG, "WARNING: Requested to cancel youtubeArtistLookup job. Aborting.")
                throw ScannerAbortException("Scanner canceled during youtubeArtistLookup job")
            }

            // resolve artist from YTM if not found in DB
            if (databaseArtistMatch.isEmpty()) {
                try {
                    youtubeArtistLookup(artistVal)?.let {
                        // add new artist, switch all old references, then delete old one
                        database.insert(it)
                        try {
                            swapArtists(element, it, database)
                        } catch (e: Exception) {
                            reportException(e)
                        }
                    }
                } catch (e: Exception) {
                    // don't touch anything if ytm fails --> keep old artist
                }
            } else {
                // swap with database artist
                try {
                    swapArtists(element, databaseArtistMatch.first(), database)
                } catch (e: Exception) {
                    reportException(e)
                }
            }

            scannerProgressProbe.value++
            if (scannerProgressProbe.value % mod == 0) {
                scannerProgressCurrent.value = scannerProgressProbe.value
            }
            if (SCANNER_DEBUG && scannerProgressProbe.value % mod == 0) {
                Log.v(
                    TAG,
                    "------------ SYNC: youtubeArtistLookup job: $ scannerProgressCurrent.value/${scannerProgressTotal.value} artists processed ------------"
                )
            }
        }

        if (scannerRequestCancel) {
            Log.i(TAG, "WARNING: Requested to cancel during localToRemoteArtist. Aborting.")
            throw ScannerAbortException("Scanner canceled during localToRemoteArtist")
        }

        scannerState.value = prevScannerState
        Log.i(TAG, "------------ SYNC: youtubeArtistLookup job ended------------")
    }

    private suspend fun disableSongsByPath(newSongs: List<String>, database: MusicDatabase) {
        Log.i(TAG, "Start finalize (disableSongsByPath) job. Number of valid songs: ${newSongs.size}")
        // get list of all local songs in db
        database.disableInvalidLocalSongs() // make sure path is existing
        val allSongs = database.allLocalSongs()

        // disable if not in directory anymore
        for (song in allSongs) {
            if (song.song.localPath == null) {
                continue
            }
            // Not missing, just not looked at: its folder could not be listed.
            if (ScanMerge.coveredByUnlistedRoot(song.song.localPath, unlistedRoots)) {
                continue
            }

            // new songs is all songs that are known to be valid
            // delete all songs in the DB that do not match a path
            if (newSongs.none { it == song.song.localPath }) {
                if (SCANNER_DEBUG)
                    Log.v(TAG, "Disabling song ${song.song.localPath}")
                database.transaction {
                    disableLocalSong(song.song.id)
                }
            }
        }
        Log.i(TAG, "Finished (disableSongsByPath) job")
    }

    private suspend fun disableSongs(newSongs: List<Song>, database: MusicDatabase) {
        Log.i(TAG, "Start finalize (disableSongs) job. Number of valid songs: ${newSongs.size}")

        // get list of all local songs in db
        database.disableInvalidLocalSongs() // make sure path is existing
        val allSongs = database.allLocalSongs()

        // disable if not in directory anymore
        for (song in allSongs) {
            if (song.song.localPath == null) {
                continue
            }
            // Not missing, just not looked at: its folder could not be listed.
            if (ScanMerge.coveredByUnlistedRoot(song.song.localPath, unlistedRoots)) {
                continue
            }

            // new songs is all songs that are known to be valid
            // delete all songs in the DB that do not match a path
            if (newSongs.none { it.song.localPath == song.song.localPath }) {
                if (SCANNER_DEBUG)
                    Log.v(TAG, "Disabling song ${song.song.localPath}")
                database.disableLocalSong(song.song.id)
            }
        }
        Log.i(TAG, "Finished (disableSongs) job")
    }

    /** A scan starts its numbers from nothing, and until it ends the report has none ([ScanCount.last]). */
    private fun startCount() {
        unreadablePaths.clear()
        merged.clear()
        ScanCount.last = null
    }

    /** The file at [path] was counted as the same song as the one at [sameAs], and left out for it. */
    private fun countMerged(path: String?, sameAs: String?) {
        // The same file found through two scan folders is no other file.
        if (path != null && sameAs != null && path != sameAs) merged[path] = sameAs
    }

    /**
     * Puts down what this scan did with the files it [found] (their paths; those with none are [elsewhere]) once the
     * library is written: in memory for Report a problem ([ScanCount.last]), as numbers in the log, and file by file in
     * the debug log, the only place a path goes, since a release build has no debug lines. It reads the library and
     * changes nothing: what the scan keeps is decided before this. A failure here is logged, and that is all.
     */
    private fun countScan(
        database: MusicDatabase,
        found: Collection<String>,
        matchCriteria: ScannerMatchCriteria,
        strictFileNames: Boolean,
        strictFilePaths: Boolean,
    ) {
        // No folder to look in: nothing was scanned, and there is nothing to say.
        if (lastFolders.isEmpty()) return
        // What this scan put down, taken now, since the count itself comes a little later.
        val files = found.toList()
        val unread = unreadablePaths.toSet()
        val sameAs = HashMap(merged)
        val matching = ScanCount.matching(matchCriteria, strictFileNames, strictFilePaths)
        // The scan writes its new songs through MusicDatabase.transaction, which queues them on Room's transaction
        // executor and returns at once. Read straight away, the library did not have them yet and they showed as left
        // out (the walk of 9 Dec 2026: "6 files, 3 kept", the other two in the library). That executor runs one block
        // at a time, in order: queued the same way, the count reads the library after every write of this scan.
        database.transaction {
            try {
                val library = allLocalSongs().mapNotNullTo(HashSet()) { it.song.localPath }
                val count = ScanCount.of(
                    files, unread, sameAs.keys, library, matching,
                    noPath = elsewhere.get(), excluded = lastFolders.sumOf { it.excluded },
                )
                ScanCount.last = count
                Log.i(TAG, "Last scan: ${count.describe()}")
                for ((path, why) in ScanCount.leftOut(files, unread, sameAs.keys, library)) {
                    val said = when (why) {
                        ScanCount.Why.SAME_SONG -> "the same song as ${sameAs[path]}"
                        ScanCount.Why.UNREADABLE -> "could not be read"
                        ScanCount.Why.OTHER -> "no reason put down"
                    }
                    Log.d(TAG, "Left out ($said): $path")
                }
            } catch (e: Exception) {
                Log.w(TAG, "The scan could not be counted: ${e.message}")
            }
        }
    }

    /**
     * Remove inaccessible, and duplicate songs from the library
     */
    private suspend fun finalize(database: MusicDatabase) {
        Log.i(TAG, "Start finalize (database cleanup job)")

        // remove duplicates
        val dupes = database.duplicatedLocalSongs().toMutableList()
        var index = 0

        Log.d(TAG, "Start finalize (duplicate removal) job. Number of candidates: ${dupes.size}")
        while (index < dupes.size) {
            // collect all the duplicates
            val contenders = ArrayList<Pair<SongEntity, Int>>()
            val localPath = dupes[index].localPath
            while (index < dupes.size && dupes[index].localPath == localPath) {
                contenders.add(Pair(dupes[index], database.getLifetimePlayCount(dupes[index].id)))
                index++
            }
            // yeet the lower play count songs
            contenders.remove(contenders.maxByOrNull { it.second })
            contenders.forEach {
                if (SCANNER_DEBUG)
                    Log.v(TAG, "Deleting song ${it.first.id} (${it.first.title})")
                database.delete(it.first)
            }
        }

        // remove duplicated local artists
        val dbArtists: MutableList<Artist> = database.localArtistsByName().toMutableList()
        while (dbArtists.isNotEmpty()) {
            // gather same artists (precondition: artists are ordered by name
            val tmp = ArrayList<Artist>()
            val oldestArtist: Artist = dbArtists.removeAt(0)
            tmp.add(oldestArtist)
            while (dbArtists.isNotEmpty() && dbArtists.first().title == tmp.first().title) {
                tmp.add(dbArtists.removeAt(0))
            }

            if (tmp.size > 1) {
                try {
                    // merge all duplicate artists into the oldest one
                    tmp.removeAt(0)
                    tmp.sortBy { it.artist.bookmarkedAt }
                    tmp.forEach { swapArtists(it.artist, oldestArtist.artist, database) }
                } catch (e: Exception) {
                    reportException(e)
                }
            }
        }

        // remove duplicated local albums
        val dbAlbums: MutableList<AlbumEntity> = database.allLocalAlbumsByName().toMutableList()
        while (dbAlbums.isNotEmpty()) {
            // gather same artists (precondition: artists are ordered by name
            val tmp = ArrayList<AlbumEntity>()
            val oldestAlbum: AlbumEntity = dbAlbums.removeAt(0)
            tmp.add(oldestAlbum)
            while (dbAlbums.isNotEmpty() && dbAlbums.first().title == tmp.first().title) {
                tmp.add(dbAlbums.removeAt(0))
            }

            if (tmp.size > 1) {
                try {
                    // merge all duplicate artists into the oldest one
                    tmp.removeAt(0)
                    tmp.sortBy { it.bookmarkedAt }
                    tmp.forEach { swapAlbums(it, oldestAlbum, database) }
                } catch (e: Exception) {
                    reportException(e)
                }
            }
        }

        // remove duplicated genres
        val dbGenres: MutableList<GenreEntity> = database.allLocalGenresByName().toMutableList()
        while (dbGenres.isNotEmpty()) {
            // gather same artists (precondition: artists are ordered by name
            val tmp = ArrayList<GenreEntity>()
            val oldestGenre: GenreEntity = dbGenres.removeAt(0)
            tmp.add(oldestGenre)
            while (dbGenres.isNotEmpty() && dbGenres.first().title == tmp.first().title) {
                tmp.add(dbGenres.removeAt(0))
            }

            if (tmp.size > 1) {
                try {
                    // merge all duplicate artists into the oldest one
                    tmp.removeAt(0)
                    tmp.sortBy { it.bookmarkedAt }
                    tmp.forEach { swapGenres(it, oldestGenre, database) }
                } catch (e: Exception) {
                    reportException(e)
                }
            }
        }

        Log.i(TAG, "Finished finalize (duplicate removal) job")
    }


    companion object {
        // do not put any thing that should adhere to the scanner lock in here
        const val TAG = "LocalMediaScanner"

        private var ownerId = -1
        private var localScanner: LocalMediaScanner? = null


        var scannerRequestCancel = false

        /**
         * -1: Inactive
         * 0: Idle
         * 1: Discovering (Crawling files)
         * 2: Scanning (Extract metadata and checking playability
         * 3: Syncing (Update database)
         * 4: Scan finished
         * 5: Ytm artist linking
         */
        var scannerState = MutableStateFlow(-1)
        var scannerProgressTotal = MutableStateFlow(-1)
        var scannerProgressCurrent = MutableStateFlow(-1)
        var scannerProgressProbe = MutableStateFlow(-1)


        /**
         * ==========================
         * Scanner management
         * ==========================
         */

        /**
         * Trust me bro, it should never be null
         */
        fun getScanner(context: Context, scannerImpl: ScannerImpl, owner: Int): LocalMediaScanner {

            if (localScanner == null) {
                // reset to taglib if ffMetadataEx disappears
                if (scannerImpl == ScannerImpl.FFMPEG_EXT && !ENABLE_FFMETADATAEX) {
                    CoroutineScope(lmScannerCoroutine).launch {
                        context.dataStore.edit { settings ->
                            settings[ScannerImplKey] = ScannerImpl.TAGLIB.toString()
                            settings[AutomaticScannerKey] = false
                            runBlocking(Dispatchers.Main) {
                                // TODO: string resource (but will anyone even notice this...)
                                Toaster.show(context, "FFmpeg extractors are missing", Toast.LENGTH_SHORT)
                                Toaster.show(
                                    context,
                                    "Auto scanner has been disabled to prevent data conflicts. You will need to enable this in local media settings again if you want automatic scanning.",
                                    Toast.LENGTH_LONG
                                )
                            }
                        }
                    }
                }
                // The application context, not the caller's. Callers hand over
                // LocalContext.current from a composable, which is the Activity, and this holds it
                // in a static until destroyScanner runs: a rotation in between leaks the whole
                // Activity. The scanner only ever wants contentResolver and dataStore.
                localScanner = LocalMediaScanner(context.applicationContext, scannerImpl)
                scannerProgressTotal.value = 0
                scannerProgressCurrent.value = -1
                scannerProgressProbe.value = 0
            }

            ownerId = owner
            return localScanner!!
        }

        suspend fun destroyScanner(owner: Int) {
            if (owner != ownerId && ownerId != -1) {
                Log.w(TAG, "Scanner instance can only be destroyed by the owner. Aborting. Check your ownerId.")
                return
            }
            ownerId = -1
            localScanner = null
            scannerState.value = -1
            scannerRequestCancel = false
            scannerProgressTotal.value = -1
            scannerProgressCurrent.value = -1
            scannerProgressProbe.value = -1

            Log.i(TAG, "Scanner instance destroyed")
        }


        /**
         * ==========================
         * Scanner extra scan utils
         * ==========================
         */


        /**
         * Build a list of files to scan, taking in exclusions into account. Exclusions
         * will override inclusions. All subdirectories will also be affected.
         *
         * Uri.path can be assumed to be non-null
         *
         * @param unlisted collects the scan folders that could not be listed at all, which would
         * otherwise read as empty.
         * @param report collects, for each scan folder, whether it could be listed and how many
         * songs were found in it (ScanReport).
         */
        fun getScanFiles(
            scanPaths: List<Uri>,
            excludedScanPaths: List<Uri>,
            context: Context,
            unlisted: MutableList<Uri>? = null,
            report: MutableList<ScanReport.Folder>? = null,
        ): List<Uri> {
            val allSongs = ArrayList<Uri>()
            val excludedIds = excludedScanPaths.mapNotNull {
                runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull()
            }
            val resultingPaths =
                scanPaths.filterNot { incl ->
                    // Compared as tree addresses, not raw text: a plain prefix would also take a
                    // sibling root such as Music2 for being inside Music.
                    excludedScanPaths.any { excl -> FolderNesting.isSameOrInside(incl.toString(), excl.toString()) }
                }

            resultingPaths.forEach { path ->
                try {
                    val file = documentFileFromUri(context, path)
                    val listed = file != null && (file as? TreeDocumentFileOt)?.listFilesOrNull() != null
                    if (!listed) {
                        unlisted?.add(path)
                    }
                    var foundHere = 0
                    var excludedHere = 0
                    if (file != null) {
                        val songsHere = ArrayList<DocumentFile>()
                        scanDfRecursive(file, songsHere) {
                            // Allow: audio mime, or certain audio exts
                            // Disallow: x-mpegurl (m3u)
                            val mime = it.type ?: return@scanDfRecursive false
                            if (!mime.startsWith("audio")) {
                                if (it.name?.substringAfterLast('.') !in scannerWhitelistExts) {
                                    return@scanDfRecursive false
                                }
                            }
                            if (mime == "audio/x-mpegurl") {
                                return@scanDfRecursive false
                            }

                            return@scanDfRecursive true
                        }

                        val keptHere = songsHere.fastFilter { incl ->
                            // A found file's own address keeps the tree it was found under, so its
                            // path never starts with an excluded folder's own tree address, and
                            // the text comparison never matched a real file. Compared by document
                            // id instead, with the rule FolderNesting uses for two tree addresses.
                            // A file whose id cannot be read is kept.
                            val fileDocId = runCatching { DocumentsContract.getDocumentId(incl.uri) }.getOrNull()
                            fileDocId == null || excludedIds.none { FolderNesting.isSameOrInsideId(fileDocId, it) }
                        }.map { it.uri }
                        foundHere = keptHere.size
                        // Left out as on Excluded scan paths, a file's own line included: counted for the report (ScanCount).
                        excludedHere = songsHere.size - keptHere.size
                        allSongs.addAll(keptHere)
                    }
                    report?.add(ScanReport.Folder(folderName(context, path), listed, foundHere, excluded = excludedHere))
                } catch (e: FileNotFoundException) {
                    e.printStackTrace()
                    throw Exception("oh well idk man this should never happen")
                }
            }

            return allSongs.fastDistinctBy { it.toString() }
        }

        fun scanDfRecursive(
            dir: DocumentFile,
            result: ArrayList<DocumentFile>,
            scanHidden: Boolean = false,
            validator: ((DocumentFile) -> Boolean)? = null
        ): DocumentFile? {
            val files = dir.listFiles()
            for (file in files) {
                if (!scanHidden && file.name?.startsWith(".") == true) continue
                if (file.isDirectory && (scanHidden || !file.listFiles().any { it.name == ".nomedia" })) {
                    // look into subdirs
                    scanDfRecursive(file, result, scanHidden, validator)
                } else {
                    // add if file matches
                    if (validator == null || validator(file)) {
                        result.add(file)
                        scannerProgressProbe.value++
                        if (scannerProgressProbe.value % 20 == 0) {
                            scannerProgressTotal.value = scannerProgressProbe.value
                        }
                    }
                }
            }
            return null
        }

        /**
         * Quickly rebuild a skeleton directory tree of local files based on the database
         *
         * Notes:
         * If files move around, that's on you to re run the scanner.
         * If the metadata changes, that's also on you to re run the scanner.
         *
         * @param scanPaths List of whitelist paths to scan under. This assumes
         * the current directory is /storage/emulated/0/ a.k.a, /sdcard.
         * For example, to scan under Music and Documents/songs --> ("Music", Documents/songs)
         * @param filter Raw file path
         */
        suspend fun refreshLocal(
            database: MusicDatabase,
            filter: String
        ): DirectoryTree {
            val newDirectoryStructure = DirectoryTree(filter.trimEnd { it == '/' }, CulmSongs(0))

            // get songs from db
            val existingSongs: List<Song> = database.localSongsInDirShallow(filter)

            Log.i(TAG, "------------ SCAN: Starting Quick Directory Rebuild ------------")

            // Build directory tree with existing files
            existingSongs.forEach { s ->
                val path = s.song.localPath ?: return@forEach
                val filterPath =
                    (if (path.startsWith(filter)) path.substringAfter(filter) else path).trimStart { it == '/' }
                newDirectoryStructure.insert(filterPath, s)
            }

            Log.i(TAG, "------------ SCAN: Finished Quick Directory Rebuild ------------")
            return newDirectoryStructure.androidStorageWorkaround()
        }


        /**
         * ==========================
         * Scanner helpers
         * ==========================
         */


        /**
         * Check if artists are the same
         *
         *  Both null == same artists
         *  Either null == different artists
         */
        fun compareArtist(a: List<ArtistEntity>, b: List<ArtistEntity>): Boolean {
            if (a.isEmpty() && b.isEmpty()) {
                return true
            } else if (a.isEmpty() || b.isEmpty()) {
                return false
            }

            // compare entries
            if (a.size != b.size) {
                return false
            }
            val matchingArtists = a.filter { artist ->
                b.any { it.name.equals(artist.name, false) }
            }

            return matchingArtists.size == a.size
        }

        /**
         * Check if albums are the same
         *
         *  Both null == same albums
         *  Either null == different albums
         */
        fun compareAlbum(a: AlbumEntity?, b: AlbumEntity?): Boolean {
            if (a == null && b == null) return true
            if (a == null || b == null) return false

            return a.title.equals(b.title, false)
        }

        /**
         * Check the similarity of a song
         *
         * @param a
         * @param b
         * @param matchStrength How lax should the scanner be
         */
        fun compareM3uSong(
            a: Song,
            b: Song,
            matchStrength: ScannerM3uMatchCriteria = ScannerM3uMatchCriteria.LEVEL_1,
        ): Boolean {
            val matchStrength = when (matchStrength) {
                ScannerM3uMatchCriteria.LEVEL_1 -> ScannerMatchCriteria.LEVEL_1
                ScannerM3uMatchCriteria.LEVEL_2 -> ScannerMatchCriteria.LEVEL_2
                else -> ScannerMatchCriteria.LEVEL_1
            }
            return compareSong(a, b, matchStrength)
        }

        /**
         * Check the similarity of a song
         *
         * @param a
         * @param b
         * @param matchStrength How lax should the scanner be
         * @param strictFileNames Whether to consider file names
         */
        fun compareSong(
            a: Song,
            b: Song,
            matchStrength: ScannerMatchCriteria = ScannerMatchCriteria.LEVEL_2,
            strictFileNames: Boolean = false,
            strictFilePaths: Boolean = false,
        ): Boolean {
            /**
             * Compare file paths
             *
             * I draw the "user error" line here
             */
            fun closeEnough(): Boolean {
                return a.song.localPath == b.song.localPath
            }
            if (strictFilePaths) {
                return closeEnough()
            }
            // if match file names
            if (strictFileNames &&
                (a.song.localPath?.substringAfterLast('/') !=
                        b.song.localPath?.substringAfterLast('/'))
            ) {
                return false
            }

            // compare songs based on scanner strength
            return when (matchStrength) {
                ScannerMatchCriteria.LEVEL_1 -> a.song.title == b.song.title
                ScannerMatchCriteria.LEVEL_2 -> closeEnough() || (a.song.title == b.song.title &&
                        compareArtist(a.artists, b.artists))

                ScannerMatchCriteria.LEVEL_3 -> closeEnough() || (a.song.title == b.song.title &&
                        compareArtist(a.artists, b.artists) && compareAlbum(a.album, b.album))
            }
        }

        /**
         * Search for an artist on YouTube Music.
         */
        suspend fun youtubeSongLookup(query: String, songUrl: String?): List<MediaMetadata> {
            val ytmResult = ArrayList<MediaMetadata>()

            var exactSong: SongItem? = null
            if (songUrl != null) {
                runCatching {
                    YouTube.queue(listOf(songUrl.substringAfter("/watch?v=").substringBefore("&")))
                }.onSuccess {
                    exactSong = it.getOrNull()?.firstOrNull()
                }.onFailure {
                    reportException(it)
                }
            }

            // prefer song from url
            if (exactSong != null) {
                ytmResult.add(exactSong.toMediaMetadata())
                if (SCANNER_DEBUG)
                    Log.v(TAG, "Found exact song: ${exactSong.title} [${exactSong.id}]")
                return ytmResult
            }
            YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).onSuccess { result ->

                val foundSong = result.items.filter {
                    // TODO: might want to implement proper matching to remove outlandish results
                    it is SongItem
                }
                ytmResult.addAll(foundSong.map { (it as SongItem).toMediaMetadata() })

                if (SCANNER_DEBUG)
                    Log.v(TAG, "Remote song: ${foundSong.firstOrNull()?.title} [${foundSong.firstOrNull()?.id}]")
            }.onFailure {
                throw Exception("Failed to search on YouTube Music: ${it.message}")
            }

            return ytmResult
        }

        /**
         * Search for an artist on YouTube Music.
         *
         * If no artist is found, create one locally
         */
        suspend fun youtubeArtistLookup(query: String): ArtistEntity? {
            var ytmResult: ArtistEntity? = null

            // hit up YouTube for artist
            YouTube.search(query, YouTube.SearchFilter.FILTER_ARTIST).onSuccess { result ->

                val foundArtist = result.items.filter { it is ArtistItem }.firstOrNull {
                    // TODO: might want to implement smarter matching
                    it.title.equals(query, true)
                } as ArtistItem? ?: throw Exception("Failed to search: Artist not found on YouTube Music")
                ytmResult = ArtistEntity(
                    foundArtist.id,
                    foundArtist.title,
                    foundArtist.thumbnail,
                    foundArtist.channelId
                )

                if (SCANNER_DEBUG)
                    Log.v(TAG, "Found remote artist:  ${foundArtist.title} [${foundArtist.id}]")
            }.onFailure {
                throw Exception("Failed to search on YouTube Music")
            }

            return ytmResult
        }

        /**
         * Swap all participation(s) with old artist to use new artist
         *
         * p.s. This is here instead of DatabaseDao because it won't compile there because
         * "oooga boooga error in generated code"
         */
        fun swapArtists(old: ArtistEntity, new: ArtistEntity, database: MusicDatabase) {
            database.transaction {
                if (artistById(old.id) == null) {
                    reportException(Exception("Attempting to swap with non-existent old artist in database with id: ${old.id}"))
                    return@transaction
                }
                if (artistById(new.id) == null) {
                    reportException(Exception("Attempting to swap with non-existent new artist in database with id: ${new.id}"))
                    return@transaction
                }

                // update participation(s)
                updateSongArtistMap(old.id, new.id)
                updateAlbumArtistMap(old.id, new.id)

                // nuke old artist
                safeDeleteArtist(old.id)
            }
        }

        fun swapAlbums(old: AlbumEntity, new: AlbumEntity, database: MusicDatabase) {
            database.transaction {
                if (albumById(old.id) == null) {
                    reportException(Exception("Attempting to swap with non-existent old album in database with id: ${old.id}"))
                    return@transaction
                }
                if (albumById(new.id) == null) {
                    reportException(Exception("Attempting to swap with non-existent new album in database with id: ${new.id}"))
                    return@transaction
                }

                // update participation(s)
                updateSongAlbumMap(old.id, new.id)

                // nuke old artist
                safeDeleteAlbum(old.id)
            }
        }

        fun swapGenres(old: GenreEntity, new: GenreEntity, database: MusicDatabase) {
            database.transaction {
                if (genreById(old.id) == null) {
                    reportException(Exception("Attempting to swap with non-existent old album in database with id: ${old.id}"))
                    return@transaction
                }
                if (genreById(new.id) == null) {
                    reportException(Exception("Attempting to swap with non-existent new album in database with id: ${new.id}"))
                    return@transaction
                }

                // update participation(s)
                updateSongGenreMap(old.id, new.id)

                // nuke old genre
                safeDeleteGenre(old.id)
            }
        }
    }
}

/**
 * Whether an absolute media path from MediaStore falls under one of the excluded absolute folder
 * paths. A plain string comparison with a '/' boundary, so excluding Music does not also catch
 * Music2. No Android in here, so it is tested without a cursor or a content resolver.
 */
fun isPathExcluded(path: String, excludedAbsolutePaths: List<String>): Boolean =
    excludedAbsolutePaths.any { path == it || path.startsWith("$it/") }

/**
 * The MediaStore selection for music under the given absolute folder paths, with one argument per
 * folder, or null when no folder is left to look in. Folders whose path could not be worked out
 * are left out. The builder this replaces closed a bracket it had only opened for a first folder,
 * so with none MediaStore refused the query as a syntax error and the app closed (issue #24).
 */
fun mediaStoreSelection(folders: List<String?>): Pair<String, Array<String>>? {
    val paths = folders.filterNotNull()
    if (paths.isEmpty()) return null
    val selection = paths.joinToString(
        separator = " OR ",
        prefix = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND (",
        postfix = ")",
    ) { "${MediaStore.Audio.Media.DATA} LIKE ?" }
    return selection to paths.map { "$it%" }.toTypedArray()
}

class InvalidAudioFileException(message: String) : Throwable(message)

/** A song found in a scan folder with no file path the scanner can open (#243). */
class NoFilePathException(message: String) : Throwable(message)
class ScannerAbortException(message: String) : Throwable(message)
class ScannerCriticalFailureException(message: String) : Throwable(message)
