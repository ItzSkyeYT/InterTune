package com.dd3boh.outertune.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "playlist_song_map",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE)
    ]
)
data class PlaylistSongMap(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    @ColumnInfo(index = true) val playlistId: String,
    @ColumnInfo(index = true) val songId: String,
    val position: Int = 0,
    val setVideoId: String? = null,
    /**
     * When the song went into the playlist on this phone, in milliseconds since 1970 (UTC): put in by the listener, or
     * brought by a later sync of a playlist this phone already held. Null where nobody can say: a playlist that came
     * in whole (its first sync, a YouTube playlist saved to the library, an import) and every row from before 0.13.5,
     * which started recording it for the 0.14 engine. Nothing reads it yet.
     */
    val addedAt: Long? = null,
)
