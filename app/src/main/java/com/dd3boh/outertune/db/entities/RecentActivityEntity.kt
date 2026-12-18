package com.dd3boh.outertune.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import java.time.LocalDateTime

@Immutable
enum class RecentActivityType {
    PLAYLIST, ALBUM, ARTIST
}

/** An album, playlist or artist opened lately. Each profile has its own (Unreleased.PROFILES): the profile is part of the key. */
@Entity(tableName = "recent_activity", primaryKeys = ["profileId", "id"])
@Immutable
data class RecentActivityEntity(
    val id: String,
    val title: String,
    val thumbnail: String?,
    val explicit: Boolean,
    val shareLink: String,
    val type: RecentActivityType,
    val playlistId: String?,
    val radioPlaylistId: String?,
    val shufflePlaylistId: String?,
    val date: LocalDateTime = LocalDateTime.now(),
    /** Whose this is (ProfileEntity). 1 on every row from before profiles (schema 31). */
    @ColumnInfo(defaultValue = "1") val profileId: Long = 1,
)
