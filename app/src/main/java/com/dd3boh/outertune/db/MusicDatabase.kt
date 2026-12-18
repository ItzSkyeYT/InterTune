package com.dd3boh.outertune.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.core.content.contentValuesOf
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteColumn
import androidx.room.DeleteTable
import androidx.room.InvalidationTracker
import androidx.room.RenameColumn
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.execSQL
import com.dd3boh.outertune.db.MusicDatabase.Companion.MUSIC_DATABASE_VERSION
import com.dd3boh.outertune.db.entities.AlbumArtistMap
import com.dd3boh.outertune.db.entities.AlbumEntity
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.db.entities.EpisodeEntity
import com.dd3boh.outertune.db.entities.Event
import com.dd3boh.outertune.db.entities.ListenSignal
import com.dd3boh.outertune.db.entities.LocalMatch
import com.dd3boh.outertune.db.entities.MyEngineWeight
import com.dd3boh.outertune.db.entities.MyEvent
import com.dd3boh.outertune.db.entities.MyImpression
import com.dd3boh.outertune.db.entities.MyLibrarySearchHistory
import com.dd3boh.outertune.db.entities.MyListen
import com.dd3boh.outertune.db.entities.MyListenSignal
import com.dd3boh.outertune.db.entities.MyPlayCount
import com.dd3boh.outertune.db.entities.MyRecentActivity
import com.dd3boh.outertune.db.entities.MyRecommendationExclusion
import com.dd3boh.outertune.db.entities.MyRowBuild
import com.dd3boh.outertune.db.entities.MySearchHistory
import com.dd3boh.outertune.db.entities.ProfileEntity
import com.dd3boh.outertune.db.entities.SongVersionMap
import com.dd3boh.outertune.db.entities.RecommendationExclusion
import com.dd3boh.outertune.db.entities.EngineWeight
import com.dd3boh.outertune.db.entities.Impression
import com.dd3boh.outertune.db.entities.RowBuild
import com.dd3boh.outertune.db.entities.Listen
import com.dd3boh.outertune.db.entities.FormatEntity
import com.dd3boh.outertune.db.entities.GenreEntity
import com.dd3boh.outertune.db.entities.LyricsEntity
import com.dd3boh.outertune.db.entities.PlayCountEntity
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.PlaylistEntity.Companion.generatePlaylistId
import com.dd3boh.outertune.db.entities.PlaylistSongMap
import com.dd3boh.outertune.db.entities.PlaylistSongMapPreview
import com.dd3boh.outertune.db.entities.PodcastEntity
import com.dd3boh.outertune.db.entities.QueueEntity
import com.dd3boh.outertune.db.entities.QueueSongMap
import com.dd3boh.outertune.db.entities.RecentActivityEntity
import com.dd3boh.outertune.db.entities.RelatedSongMap
import com.dd3boh.outertune.db.entities.SearchHistory
import com.dd3boh.outertune.db.entities.LibrarySearchHistory
import com.dd3boh.outertune.db.entities.SongAlbumMap
import com.dd3boh.outertune.db.entities.SongArtistMap
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.db.entities.SongGenreMap
import com.dd3boh.outertune.db.entities.SortedSongAlbumMap
import com.dd3boh.outertune.db.entities.SortedSongArtistMap
import com.dd3boh.outertune.extensions.toSQLiteQuery
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Date

class MusicDatabase(
    private val delegate: InternalDatabase,
) : DatabaseDao by delegate.dao {
    val openHelper: SupportSQLiteOpenHelper
        get() = delegate.openHelper

    /**
     * Discover's heard set (EngineLoader.known), kept between builds until a table it is read from
     * changes, as Room's own tracker reports it (EngineSql.KNOWN_SONGS_TABLES).
     */
    val heardKept = KeptUntilChanged<com.dd3boh.outertune.engine.HeardSet> { onChange ->
        delegate.invalidationTracker.addObserver(object : InvalidationTracker.Observer(com.dd3boh.outertune.engine.EngineSql.KNOWN_SONGS_TABLES) {
            override fun onInvalidated(tables: Set<String>) = onChange()
        })
    }

    /** Runs [block] inside one transaction on the calling thread, for a background job that must see its own writes before going on. */
    fun <T> transactionNow(block: MusicDatabase.() -> T): T = delegate.runInTransaction(java.util.concurrent.Callable { block() })

    /**
     * Queues [block] on Room's executor and returns at once. A block that throws there is logged
     * and dropped: an exception on Room's own threads has nowhere to go and ends the app, and a
     * phone with full storage fails every write (SQLiteFullException).
     */
    fun query(block: MusicDatabase.() -> Unit) = with(delegate) {
        queryExecutor.execute {
            try {
                block(this@MusicDatabase)
            } catch (e: Exception) {
                Log.e("MusicDatabase", "A database job failed and was dropped", e)
            }
        }
    }

    private val boundedRead = BoundedRead(onStall = { ms ->
        Log.w("MusicDatabase", "A read had not come back after $ms ms, so its caller went on without it")
    })

    /**
     * Runs a read for a caller that can go on without the answer, and waits for it for two
     * seconds at most: null when the row is not there, and null when the database did not answer.
     * [block] should be one of the queries that return a row, not a Flow's first value: starting a
     * Flow has Room bring its triggers up to date, under a lock and sometimes on the write
     * connection, and that is the wait this is here to avoid. See [BoundedRead].
     */
    fun <T : Any> readOrNull(block: MusicDatabase.() -> T?): T? = boundedRead.orNull { block(this) }

    /**
     * Queues [block] as one transaction on Room's executor and returns at once, before it has run.
     * A caller whose next step needs what it writes uses [transactionNow]: Add to playlist went on
     * to a write of its own while the insert of its song still waited in this queue (#62). A block
     * that throws is rolled back and logged, as in [query].
     */
    fun transaction(block: MusicDatabase.() -> Unit) = with(delegate) {
        transactionExecutor.execute {
            // Outside runInTransaction, so a block that throws still rolls the transaction back.
            try {
                runInTransaction {
                    block(this@MusicDatabase)
                }
            } catch (e: Exception) {
                Log.e("MusicDatabase", "A database transaction failed and was rolled back", e)
            }
        }
    }

    fun close() = delegate.close()

    companion object {
        const val MUSIC_DATABASE_VERSION = 31
    }
}

@Database(
    entities = [
        SongEntity::class,
        ArtistEntity::class,
        AlbumEntity::class,
        PlaylistEntity::class,
        SongArtistMap::class,
        SongAlbumMap::class,
        AlbumArtistMap::class,
        PlaylistSongMap::class,
        GenreEntity::class,
        QueueEntity::class,
        QueueSongMap::class,
        SongGenreMap::class,
        SearchHistory::class,
        FormatEntity::class,
        LyricsEntity::class,
        PlayCountEntity::class,
        Event::class,
        RelatedSongMap::class,
        RecentActivityEntity::class,
        Listen::class,
        RowBuild::class,
        Impression::class,
        EngineWeight::class,
        RecommendationExclusion::class,
        SongVersionMap::class,
        ListenSignal::class,
        PodcastEntity::class,
        EpisodeEntity::class,
        LocalMatch::class,
        LibrarySearchHistory::class,
        ProfileEntity::class,
    ],
    views = [
        SortedSongArtistMap::class,
        SortedSongAlbumMap::class,
        PlaylistSongMapPreview::class,
        // The active profile's rows of each table that holds a person's own (ProfileSql.VIEWS).
        MyListen::class,
        MyEvent::class,
        MyPlayCount::class,
        MyListenSignal::class,
        MyRowBuild::class,
        MyImpression::class,
        MyEngineWeight::class,
        MyRecommendationExclusion::class,
        MySearchHistory::class,
        MyLibrarySearchHistory::class,
        MyRecentActivity::class,
    ],
    version = MUSIC_DATABASE_VERSION,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6, spec = Migration5To6::class),
        AutoMigration(from = 6, to = 7, spec = Migration6To7::class),
        AutoMigration(from = 7, to = 8, spec = Migration7To8::class),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10, spec = Migration9To10::class),
        AutoMigration(from = 10, to = 11, spec = Migration10To11::class),
        AutoMigration(from = 11, to = 12, spec = Migration11To12::class),
        AutoMigration(from = 12, to = 13, spec = Migration12To13::class), // Migration from InnerTune
        AutoMigration(from = 13, to = 14), // Initial queue as database
        AutoMigration(from = 17, to = 18, spec = Migration17To18::class), // Fix Room nonsense
        AutoMigration(from = 18, to = 19), // Recent activity
        AutoMigration(from = 19, to = 20, spec = Migration19To20::class), // Db optimization, remove totalplaytime, local media fields
        AutoMigration(from = 20, to = 21), // Listen log, impressions, queue origin; all additive with defaults
        AutoMigration(from = 21, to = 22), // row_build.shownIds, so every source can be scored; additive with a default
        // format.qualityTier, so a cached song can tell what setting fetched it. Additive with a
        // null default, which is also what says "cached before this existed, leave it alone".
        //
        // A new version rather than an edit to 22, even though 22 is in no release. Someone is
        // already running 22, and changing a schema under a database that exists fails the
        // identity check and takes the app down on launch with nothing to do about it but wipe
        // their library. Unreleased means nobody has it in a release, not that nobody has it.
        AutoMigration(from = 22, to = 23),
        // impression.sources and row_build.lastFmShare, so the similar-song mix can tell which
        // list proposed a card and what split a build aimed at. Additive, with a 0 and a null
        // default, which is also what a row written before them means: no provenance, no split.
        //
        // A new version rather than an edit to 23, for the same reason as 23 itself: 23 is on a
        // phone, and a schema changed under an existing database fails the identity check.
        AutoMigration(from = 23, to = 24),
        // No schema change: albums stored under a made-up id put back under their real ones, see
        // Migration24To25. A version of its own so it runs once on every library, the ones already
        // at 24 included. As a step of 23 to 24 it would never run there, and 24 is on a device too.
        AutoMigration(from = 24, to = 25, spec = Migration24To25::class),
        // row_build.lean, leanApplied and leadWeight: which Quick picks lean a build was made
        // under and how much its lead lane weighs in learning. Additive with defaults, and 0, 0
        // and 1.0 are also the truth for every row written before them: no lean.
        AutoMigration(from = 25, to = 26),
        // 0.13.5's recorder, for the 0.14 engine to learn from: listen.output (what each play came out of),
        // playlist_song_map.addedAt (when a song went into a playlist) and impression.signals (what the new engine
        // would have known of a card). Additive, and 0 and null are the truth for every row written before: not known.
        AutoMigration(from = 26, to = 27),
        // Podcasts (Unreleased.PODCASTS): the podcasts added on the phone and their episodes' places, two new tables
        // and nothing existing touched. In every build, empty and untouched without the flag.
        AutoMigration(from = 27, to = 28),
        // The 0.14 engine's local part (Unreleased.NEW_ENGINE): which YouTube Music song each file on the phone is
        // (LocalMatch), one new table and nothing existing touched. In every build, empty and untouched without the flag.
        AutoMigration(from = 28, to = 29),
        // The library search's own search history (LibrarySearchHistory), apart from YouTube Music's: one new table and
        // nothing existing touched.
        AutoMigration(from = 29, to = 30),
        // Listening profiles (Unreleased.PROFILES): the profile table, a profileId on each table that holds a person's own
        // rows (ProfileSql.TABLES), 1 on every row there is, and the views that keep reads to the active profile. Profile 1
        // is made and made active (Migration30To31), so everything recorded stays, as profile 1's. In every build, with
        // the one profile in it, whatever the flag: the step can't be taken back, like every step here.
        AutoMigration(from = 30, to = 31, spec = Migration30To31::class),
    ]
)
@TypeConverters(Converters::class)
abstract class InternalDatabase : RoomDatabase() {
    abstract val dao: DatabaseDao

    /** Set as a close is asked for, before Room starts on it. See [inTransaction]. */
    @Volatile
    private var closeAsked = false

    override fun close() {
        closeAsked = true
        super.close()
    }

    /**
     * Whether this thread is inside one of this database's transactions. Room asks it on the
     * thread that reads, before every Flow query and suspend read (DBUtil.performSuspending), and
     * answers "the database is open, and it says so". A restore's close on another thread came
     * between the two halves: the closed SQLiteDatabase then threw "attempt to re-open an
     * already-closed object" on the thread that asked, the main thread, and the app stopped
     * (#286). A closed database is in no transaction, the answer Room itself gives a moment later,
     * so once a close has been asked for that is the answer here too: the read goes on to Room's
     * scope, closed with the database, and ends there as a cancellation. Before a close was asked
     * for, a database found closed is thrown as it was. ReadDuringCloseTest runs this on Room.
     */
    override fun inTransaction(): Boolean = try {
        super.inTransaction()
    } catch (e: IllegalStateException) {
        if (closeAsked) false else throw e
    }

    companion object {
        const val DB_NAME = "song.db"
        const val TEST_DB_NAME = "probe_song.db"

        fun newInstance(context: Context): MusicDatabase =
            MusicDatabase(
                delegate = Room.databaseBuilder(context, InternalDatabase::class.java, DB_NAME)
                    .addMigrations(MIGRATION_1_2)
                    .addMigrations(MIGRATION_14_15)
                    .addMigrations(MIGRATION_15_16)
                    .addMigrations(MIGRATION_16_17)
                    .addCallback(OneProfileActive)
                    .build()
            )

        // keep this separate in the rare case we come across concepts of a plan to support migrations from other forks
        fun newTestInstance(context: Context, dbName: String): MusicDatabase =
            MusicDatabase(
                delegate = Room.databaseBuilder(context, InternalDatabase::class.java, dbName)
                    .addMigrations(MIGRATION_1_2)
                    .addMigrations(MIGRATION_14_15)
                    .addMigrations(MIGRATION_15_16)
                    .addMigrations(MIGRATION_16_17)
                    .addCallback(OneProfileActive)
                    .build()
            )
    }
}

/**
 * A profile there, and exactly one active (ProfileSql.ENSURE), from the moment a database is made and at every open after:
 * every read of a person's rows keeps to the active profile, and with none active they would all read as empty. The step
 * to 31 makes profile 1 itself (Migration30To31). The connection overloads, which Room calls in every mode.
 */
object OneProfileActive : RoomDatabase.Callback() {
    override fun onCreate(connection: SQLiteConnection) {
        ProfileSql.ENSURE.forEach { connection.execSQL(it) }
    }

    override fun onOpen(connection: SQLiteConnection) {
        ProfileSql.ENSURE.forEach { connection.execSQL(it) }
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        data class OldSongEntity(
            val id: String,
            val title: String,
            val duration: Int = -1, // in seconds
            val thumbnailUrl: String? = null,
            val albumId: String? = null,
            val albumName: String? = null,
            val liked: Boolean = false,
            val totalPlayTime: Long = 0, // in milliseconds
            val downloadState: Int = 0,
            val createDate: LocalDateTime = LocalDateTime.now(),
            val modifyDate: LocalDateTime = LocalDateTime.now(),
        )

        val converters = Converters()
        val artistMap = mutableMapOf<Int, String>()
        val artists = mutableListOf<ArtistEntity>()
        db.query("SELECT * FROM artist".toSQLiteQuery()).use { cursor ->
            while (cursor.moveToNext()) {
                val oldId = cursor.getInt(0)
                val newId = ArtistEntity.generateArtistId()
                artistMap[oldId] = newId
                artists.add(
                    ArtistEntity(
                        id = newId,
                        name = cursor.getString(1)
                    )
                )
            }
        }

        val playlistMap = mutableMapOf<Int, String>()
        val playlists = mutableListOf<PlaylistEntity>()
        db.query("SELECT * FROM playlist".toSQLiteQuery()).use { cursor ->
            while (cursor.moveToNext()) {
                val oldId = cursor.getInt(0)
                val newId = PlaylistEntity.generatePlaylistId()
                playlistMap[oldId] = newId
                playlists.add(
                    PlaylistEntity(
                        id = newId,
                        name = cursor.getString(1)
                    )
                )
            }
        }
        val playlistSongMaps = mutableListOf<PlaylistSongMap>()
        db.query("SELECT * FROM playlist_song".toSQLiteQuery()).use { cursor ->
            while (cursor.moveToNext()) {
                playlistSongMaps.add(
                    PlaylistSongMap(
                        playlistId = playlistMap[cursor.getInt(1)]!!,
                        songId = cursor.getString(2),
                        position = cursor.getInt(3)
                    )
                )
            }
        }
        // ensure we have continuous playlist song position
        playlistSongMaps.sortBy { it.position }
        val playlistSongCount = mutableMapOf<String, Int>()
        playlistSongMaps.map { map ->
            if (map.playlistId !in playlistSongCount) playlistSongCount[map.playlistId] = 0
            map.copy(position = playlistSongCount[map.playlistId]!!).also {
                playlistSongCount[map.playlistId] = playlistSongCount[map.playlistId]!! + 1
            }
        }
        val songs = mutableListOf<OldSongEntity>()
        val songArtistMaps = mutableListOf<SongArtistMap>()
        db.query("SELECT * FROM song".toSQLiteQuery()).use { cursor ->
            while (cursor.moveToNext()) {
                val songId = cursor.getString(0)
                songs.add(
                    OldSongEntity(
                        id = songId,
                        title = cursor.getString(1),
                        duration = cursor.getInt(3),
                        liked = cursor.getInt(4) == 1,
                        createDate = Instant.ofEpochMilli(Date(cursor.getLong(8)).time).atZone(ZoneOffset.UTC)
                            .toLocalDateTime(),
                        modifyDate = Instant.ofEpochMilli(Date(cursor.getLong(9)).time).atZone(ZoneOffset.UTC)
                            .toLocalDateTime()
                    )
                )
                songArtistMaps.add(
                    SongArtistMap(
                        songId = songId,
                        artistId = artistMap[cursor.getInt(2)]!!,
                        position = 0
                    )
                )
            }
        }
        db.execSQL("DROP TABLE IF EXISTS song")
        db.execSQL("DROP TABLE IF EXISTS artist")
        db.execSQL("DROP TABLE IF EXISTS playlist")
        db.execSQL("DROP TABLE IF EXISTS playlist_song")
        db.execSQL("CREATE TABLE IF NOT EXISTS `song` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `duration` INTEGER NOT NULL, `thumbnailUrl` TEXT, `albumId` TEXT, `albumName` TEXT, `liked` INTEGER NOT NULL, `totalPlayTime` INTEGER NOT NULL, `isTrash` INTEGER NOT NULL, `download_state` INTEGER NOT NULL, `create_date` INTEGER NOT NULL, `modify_date` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `artist` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `thumbnailUrl` TEXT, `bannerUrl` TEXT, `description` TEXT, `createDate` INTEGER NOT NULL, `lastUpdateTime` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `album` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `year` INTEGER, `thumbnailUrl` TEXT, `songCount` INTEGER NOT NULL, `duration` INTEGER NOT NULL, `createDate` INTEGER NOT NULL, `lastUpdateTime` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `playlist` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `author` TEXT, `authorId` TEXT, `year` INTEGER, `thumbnailUrl` TEXT, `createDate` INTEGER NOT NULL, `lastUpdateTime` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `song_artist_map` (`songId` TEXT NOT NULL, `artistId` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`songId`, `artistId`), FOREIGN KEY(`songId`) REFERENCES `song`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`artistId`) REFERENCES `artist`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_artist_map_songId` ON `song_artist_map` (`songId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_artist_map_artistId` ON `song_artist_map` (`artistId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `song_album_map` (`songId` TEXT NOT NULL, `albumId` TEXT NOT NULL, `index` INTEGER, PRIMARY KEY(`songId`, `albumId`), FOREIGN KEY(`songId`) REFERENCES `song`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`albumId`) REFERENCES `album`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_album_map_songId` ON `song_album_map` (`songId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_album_map_albumId` ON `song_album_map` (`albumId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `album_artist_map` (`albumId` TEXT NOT NULL, `artistId` TEXT NOT NULL, `order` INTEGER NOT NULL, PRIMARY KEY(`albumId`, `artistId`), FOREIGN KEY(`albumId`) REFERENCES `album`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`artistId`) REFERENCES `artist`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_album_artist_map_albumId` ON `album_artist_map` (`albumId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_album_artist_map_artistId` ON `album_artist_map` (`artistId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_song_map` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlistId` TEXT NOT NULL, `songId` TEXT NOT NULL, `position` INTEGER NOT NULL, FOREIGN KEY(`playlistId`) REFERENCES `playlist`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`songId`) REFERENCES `song`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_song_map_playlistId` ON `playlist_song_map` (`playlistId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_song_map_songId` ON `playlist_song_map` (`songId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `download` (`id` INTEGER NOT NULL, `songId` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `search_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `query` TEXT NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_search_history_query` ON `search_history` (`query`)")
        db.execSQL("CREATE VIEW `sorted_song_artist_map` AS SELECT * FROM song_artist_map ORDER BY position")
        db.execSQL("CREATE VIEW `playlist_song_map_preview` AS SELECT * FROM playlist_song_map WHERE position <= 3 ORDER BY position")
        artists.forEach { artist ->
            db.insert(
                "artist", SQLiteDatabase.CONFLICT_ABORT, contentValuesOf(
                    "id" to artist.id,
                    "name" to artist.name,
                    "createDate" to converters.dateToTimestamp(artist.lastUpdateTime),
                    "lastUpdateTime" to converters.dateToTimestamp(artist.lastUpdateTime)
                )
            )
        }
        songs.forEach { song ->
            db.insert(
                "song", SQLiteDatabase.CONFLICT_ABORT, contentValuesOf(
                    "id" to song.id,
                    "title" to song.title,
                    "duration" to song.duration,
                    "liked" to song.liked,
                    "totalPlayTime" to song.totalPlayTime,
                    "isTrash" to false,
                    "download_state" to song.downloadState,
                    "create_date" to converters.dateToTimestamp(song.createDate),
                    "modify_date" to converters.dateToTimestamp(song.modifyDate)
                )
            )
        }
        songArtistMaps.forEach { songArtistMap ->
            db.insert(
                "song_artist_map", SQLiteDatabase.CONFLICT_ABORT, contentValuesOf(
                    "songId" to songArtistMap.songId,
                    "artistId" to songArtistMap.artistId,
                    "position" to songArtistMap.position
                )
            )
        }
        playlists.forEach { playlist ->
            db.insert(
                "playlist", SQLiteDatabase.CONFLICT_ABORT, contentValuesOf(
                    "id" to playlist.id,
                    "name" to playlist.name,
                    "createDate" to converters.dateToTimestamp(LocalDateTime.now()),
                    "lastUpdateTime" to converters.dateToTimestamp(LocalDateTime.now())
                )
            )
        }
        playlistSongMaps.forEach { playlistSongMap ->
            db.insert(
                "playlist_song_map", SQLiteDatabase.CONFLICT_ABORT, contentValuesOf(
                    "playlistId" to playlistSongMap.playlistId,
                    "songId" to playlistSongMap.songId,
                    "position" to playlistSongMap.position
                )
            )
        }
    }
}

/**
 * Queue schema update
 */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS queue_song_map")
        db.execSQL("DROP TABLE IF EXISTS queue")

        db.execSQL("CREATE TABLE IF NOT EXISTS `queue` (`id` INTEGER NOT NULL, `title` TEXT NOT NULL DEFAULT '', `shuffled` INTEGER NOT NULL, `queuePos` INTEGER NOT NULL, `index` INTEGER NOT NULL DEFAULT 0, `playlistId` TEXT, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `queue_song_map` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `queueId` INTEGER NOT NULL, `songId` TEXT NOT NULL, `shuffled` INTEGER NOT NULL, FOREIGN KEY(`queueId`) REFERENCES `queue`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`songId`) REFERENCES `song`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_queue_song_map_queueId` ON `queue_song_map` (`queueId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_queue_song_map_songId` ON `queue_song_map` (`songId`)")
    }
}

/**
 * Add dateDownload to songs
 */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE song ADD COLUMN dateDownload Integer NULL DEFAULT NULL")
    }
}

/**
 * Merge shuffled and un-shuffled queue
 */
val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `format_new` (
                `id` TEXT NOT NULL,
                `itag` INTEGER NOT NULL,
                `mimeType` TEXT NOT NULL,
                `codecs` TEXT NOT NULL,
                `bitrate` INTEGER NOT NULL,
                `sampleRate` INTEGER,
                `contentLength` INTEGER NOT NULL,
                `loudnessDb` REAL,
                `playbackTrackingUrl` TEXT,
                PRIMARY KEY(`id`)
            )
        """)

        db.execSQL("""
            INSERT INTO `format_new` (`id`, `itag`, `mimeType`, `codecs`, `bitrate`, `sampleRate`, `contentLength`, `loudnessDb`, `playbackTrackingUrl`)
            SELECT `id`, `itag`, `mimeType`, `codecs`, `bitrate`, `sampleRate`, `contentLength`, `loudnessDb`, `playbackUrl`
            FROM `format`
        """)

        db.execSQL("DROP TABLE `format`")

        db.execSQL("ALTER TABLE `format_new` RENAME TO `format`")

        data class TempQueueSong(val queue: String, val song: String, val index: Long, var shuffleIndex: Long)

        val shuffled = ArrayList<TempQueueSong>()
        val unShuffled = ArrayList<TempQueueSong>()
        val result = ArrayList<TempQueueSong>()

        // get shuffled songs
        db.query("SELECT * FROM queue_song_map WHERE shuffled = 1").use { cursor ->
            val songIdColIndex = cursor.getColumnIndex("songId")
            val queueIdColIndex = cursor.getColumnIndex("queueId")

            var i = 0L
            while (cursor.moveToNext()) {
                shuffled.add(
                    TempQueueSong(cursor.getString(queueIdColIndex), cursor.getString(songIdColIndex), i, -1)
                )
                i++
            }

            cursor.close()
        }

        // get unshuffled songs
        db.query("SELECT * FROM queue_song_map WHERE shuffled = 0").use { cursor ->
            val songIdColIndex = cursor.getColumnIndex("songId")
            val queueIdColIndex = cursor.getColumnIndex("queueId")

            var i = 0L
            while (cursor.moveToNext()) {
                unShuffled.add(
                    TempQueueSong(cursor.getString(queueIdColIndex), cursor.getString(songIdColIndex), i, -1)
                )
                i++
            }

            cursor.close()
        }


        /**
         * Assign the un-shuffled song the shuffled counterpart's index
         */
        while (unShuffled.isNotEmpty()) {
            // get all songs in the same queue
            val queue = unShuffled.first().queue
            val songs = unShuffled.filter { it.queue == queue }.toMutableList()
            val shuffled = shuffled.filter { it.queue == queue }.toMutableList()

            var tempResult = ArrayList<TempQueueSong>()
            // assign indexes
            for (s in songs) {
                // A song kept unshuffled with no shuffled twin is left out, as below. OuterTune 0.7.0
                // to 0.7.4 saved one for a song removed while the queue was shuffled, and this threw:
                // the whole backup was refused.
                val match = shuffled.find { it.song == s.song } ?: continue
                s.shuffleIndex = match.index
                tempResult.add(s)
                shuffled.remove(match) // remove from shuffled, so duplicates are handled
            }
            // queues could be malformed, so only take pairs of songs
            tempResult.removeAll { it.shuffleIndex <= -1L }

            // regenerate shuffle indexes
            val reIndexShuffle = ArrayList<TempQueueSong>()
            reIndexShuffle.addAll(tempResult)
            reIndexShuffle.sortBy { it.shuffleIndex }
            reIndexShuffle.forEachIndexed { index, s -> s.shuffleIndex = index.toLong() }

            unShuffled.removeAll(songs)
            result.addAll(tempResult)
        }

        // rewrite db
        db.execSQL("DROP TABLE queue_song_map")
        db.execSQL("""
            CREATE TABLE `queue_song_map` (
                `queueId` INTEGER NOT NULL,
                `index` INTEGER NOT NULL,
                `shuffledIndex` INTEGER NOT NULL,
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `songId` TEXT NOT NULL,
                FOREIGN KEY(`queueId`) REFERENCES `queue`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`songId`) REFERENCES `song`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """)
        db.execSQL("CREATE INDEX `index_queue_song_map_queueId` ON `queue_song_map` (`queueId` ASC)")
        db.execSQL("CREATE INDEX `index_queue_song_map_songId` ON `queue_song_map` (`songId` ASC)")
        var i = 0L
        result.forEach {
            db.insert(
                "queue_song_map", SQLiteDatabase.CONFLICT_IGNORE, contentValuesOf(
                    "id" to i++,
                    "queueId" to it.queue,
                    "songId" to it.song,
                    "`index`" to it.index,
                    "shuffledIndex" to it.shuffleIndex
                )
            )
        }
    }
}

@DeleteColumn.Entries(
    DeleteColumn(tableName = "song", columnName = "isTrash"),
    DeleteColumn(tableName = "playlist", columnName = "author"),
    DeleteColumn(tableName = "playlist", columnName = "authorId"),
    DeleteColumn(tableName = "playlist", columnName = "year"),
    DeleteColumn(tableName = "playlist", columnName = "thumbnailUrl"),
    DeleteColumn(tableName = "playlist", columnName = "createDate"),
    DeleteColumn(tableName = "playlist", columnName = "lastUpdateTime")
)
@RenameColumn.Entries(
    RenameColumn(tableName = "song", fromColumnName = "download_state", toColumnName = "downloadState"),
    RenameColumn(tableName = "song", fromColumnName = "create_date", toColumnName = "createDate"),
    RenameColumn(tableName = "song", fromColumnName = "modify_date", toColumnName = "modifyDate")
)
class Migration5To6 : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.query("SELECT id FROM playlist WHERE id NOT LIKE 'LP%'").use { cursor ->
            while (cursor.moveToNext()) {
                db.execSQL("UPDATE playlist SET browseID = '${cursor.getString(0)}' WHERE id = '${cursor.getString(0)}'")
            }
        }
    }
}

class Migration6To7 : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.query("SELECT id, createDate FROM song").use { cursor ->
            while (cursor.moveToNext()) {
                db.execSQL("UPDATE song SET inLibrary = ${cursor.getLong(1)} WHERE id = '${cursor.getString(0)}'")
            }
        }
    }
}

@DeleteColumn.Entries(
    DeleteColumn(tableName = "song", columnName = "createDate"),
    DeleteColumn(tableName = "song", columnName = "modifyDate")
)
class Migration7To8 : AutoMigrationSpec

@DeleteTable.Entries(
    DeleteTable(tableName = "download")
)
class Migration9To10 : AutoMigrationSpec

@DeleteColumn.Entries(
    DeleteColumn(tableName = "song", columnName = "downloadState"),
    DeleteColumn(tableName = "artist", columnName = "bannerUrl"),
    DeleteColumn(tableName = "artist", columnName = "description"),
    DeleteColumn(tableName = "artist", columnName = "createDate")
)
class Migration10To11 : AutoMigrationSpec

@DeleteColumn.Entries(
    DeleteColumn(tableName = "album", columnName = "createDate")
)
class Migration11To12 : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE album SET bookmarkedAt = lastUpdateTime")
        db.query("SELECT DISTINCT albumId, albumName FROM song").use { cursor ->
            while (cursor.moveToNext()) {
                val albumId = cursor.getString(0)
                val albumName = cursor.getString(1)
                db.insert(
                    table = "album",
                    conflictAlgorithm = SQLiteDatabase.CONFLICT_IGNORE,
                    values = contentValuesOf(
                        "id" to albumId,
                        "title" to albumName,
                        "songCount" to 0,
                        "duration" to 0,
                        "lastUpdateTime" to 0
                    )
                )
            }
        }
        db.query("CREATE INDEX IF NOT EXISTS `index_song_albumId` ON `song` (`albumId`)")
    }
}

/**
 * Migration from InnerTune
 */
@DeleteColumn.Entries(
    // these fields were removed back in migration 5_6, but never deleted
    // https://github.com/z-huang/InnerTune/commit/a7116ac7e510667b06d51c7c4ff61b8b2ecec02b
    DeleteColumn(tableName = "playlist", columnName = "lastUpdateTime"),
    DeleteColumn(tableName = "playlist", columnName = "createdAt")
)
class Migration12To13 : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        // playlists
        db.execSQL("UPDATE playlist SET isLocal = 1 WHERE browseId IS NULL")
        db.execSQL("UPDATE playlist SET isEditable = 1 WHERE browseId IS NOT NULL")

        // play counts
        db.query("SELECT * FROM event").use { cursor ->
            val songIdColIndex = cursor.getColumnIndex("songId")
            val timestampColIndex = cursor.getColumnIndex("timestamp")

            while (cursor.moveToNext()) {
                val song = cursor.getString(songIdColIndex)
                val timestamp =
                    Instant.ofEpochMilli(cursor.getLong(timestampColIndex)).atZone(ZoneOffset.UTC).toLocalDateTime()
                val year = timestamp.year
                val month = timestamp.monthValue

                // Check if the entry exists in playCounts
                val checkCursor = db.query(
                    "SELECT * FROM playCount WHERE song = ? AND year = ? AND month = ?",
                    arrayOf(song, year, month)
                )
                if (checkCursor.moveToFirst()) { // If it exists, update the count
                    db.execSQL(
                        "UPDATE playCount SET count = count + 1 WHERE song = ? AND year = ? AND month = ?",
                        arrayOf(song, year, month)
                    )
                } else { // If it doesn't exist, insert a new row
                    db.execSQL(
                        "INSERT INTO playCount (song, year, month, count) VALUES (?, ?, ?, ?)",
                        arrayOf(song, year, month, 1)
                    )
                }
                checkCursor.close()
            }
        }

        // move liked songs to playlist
        val playlistIdLiked = generatePlaylistId()
        var position = 0
        // 1, not true: Android 7 to 10 have SQLite 3.9 to 3.22, which read true as a column's name,
        // so the whole InnerTune backup was refused there.
        db.query("SELECT * from song WHERE liked = 1").use { cursor ->
            db.insert(
                table = "playlist",
                conflictAlgorithm = SQLiteDatabase.CONFLICT_ABORT,
                values = contentValuesOf(
                    "id" to playlistIdLiked,
                    "name" to "Liked songs (InnerTune migration)",
                    "isLocal" to true
                )
            )

            while (cursor.moveToNext()) {
                val songIdColIndex = cursor.getColumnIndex("id")
                db.insert(
                    "playlist_song_map", SQLiteDatabase.CONFLICT_IGNORE, contentValuesOf(
                        "playlistId" to playlistIdLiked,
                        "songId" to cursor.getString(songIdColIndex),
                        "position" to position
                    )
                )
                position++
            }
        }

        // move inLibrary songs to playlist
        val playlistIdLibrary = generatePlaylistId()
        position = 0
        db.query("SELECT * from song WHERE inLibrary IS NOT NULL").use { cursor ->
            db.insert(
                table = "playlist",
                conflictAlgorithm = SQLiteDatabase.CONFLICT_ABORT,
                values = contentValuesOf(
                    "id" to playlistIdLibrary,
                    "name" to "Library songs (InnerTune migration)",
                    "isLocal" to true
                )
            )

            while (cursor.moveToNext()) {
                val songIdColIndex = cursor.getColumnIndex("id")
                db.insert(
                    "playlist_song_map", SQLiteDatabase.CONFLICT_IGNORE, contentValuesOf(
                        "playlistId" to playlistIdLibrary,
                        "songId" to cursor.getString(songIdColIndex),
                        "position" to position
                    )
                )
                position++
            }
        }

        // The new columns' words made numbers. SQLite before 3.23 (Android 7 to 10) reads DEFAULT false and
        // DEFAULT true as the text 'false' and 'true' and gives every row there was that text, the two playlists
        // made above included. Room reads both as 0, so every `isLocal = 0` in the app missed those songs (a
        // download of one never showed under Downloaded) and a playlist of the phone's own could not be edited.
        // A newer SQLite stores 0 and 1, and nothing here changes then.
        for (table in listOf("song", "artist", "album", "playlist")) {
            db.execSQL("UPDATE $table SET isLocal = 0 WHERE isLocal = 'false'")
            db.execSQL("UPDATE $table SET isLocal = 1 WHERE isLocal = 'true'")
        }
        db.execSQL("UPDATE playlist SET isEditable = 1 WHERE isEditable = 'true'")
        db.execSQL("UPDATE playlist SET isEditable = 0 WHERE isEditable = 'false'")
    }
}

/**
 * Nonsense migration failure
 *
 * Q: What? Why? playCount was never changed since it's creation
 * A: It wasn't. But that didn't stop Room from randomly adding an id column for *some* users only...
 *
 * Q: That sounds like complete nonsense.
 * A: Yep. https://github.com/OuterTune/OuterTune/discussions/359#discussioncomment-12366232
 */
@DeleteColumn.Entries(
    DeleteColumn(tableName = "playCount", columnName = "id"),
)
class Migration17To18 : AutoMigrationSpec

@DeleteColumn.Entries(
    DeleteColumn(tableName = "song", columnName = "totalPlayTime"),
)
class Migration19To20 : AutoMigrationSpec

/**
 * Runs LgAlbumRepair, inside the one transaction the whole upgrade runs in, every step from the
 * version the library was at: a failure rolls all of them back and leaves it at that version, 21
 * for anyone coming from 0.10.9.x, not at 24. It runs where the database is first opened, which at
 * start is off the main thread, as Room refuses queries there. A restore opens the backup to test
 * it on the thread it was called on, and runs this and every other step there.
 *
 * The connection overload rather than the SupportSQLiteDatabase one the older specs use: Room calls
 * this one on the phone, and MigrationFromReleasedTest calls it over JDBC, where the other is never
 * reached.
 */
class Migration24To25 : AutoMigrationSpec {
    override fun onPostMigrate(connection: SQLiteConnection) {
        LgAlbumRepair.STEPS.forEach { connection.execSQL(it) }
    }
}

/**
 * Profile 1, made active, inside the upgrade's one transaction: every row the step to 31 kept took profileId 1, its
 * column's default, so it is all profile 1's, as it was all the one listener's before. The connection overload, as in
 * Migration24To25, and statements alone, which is all MigrationFromReleasedTest's connection runs.
 */
class Migration30To31 : AutoMigrationSpec {
    override fun onPostMigrate(connection: SQLiteConnection) {
        ProfileSql.ENSURE.forEach { connection.execSQL(it) }
    }
}
