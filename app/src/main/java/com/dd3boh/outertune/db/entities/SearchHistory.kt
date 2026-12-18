package com.dd3boh.outertune.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** YouTube Music's search history. Each profile has its own (Unreleased.PROFILES): the same words once per profile. */
@Entity(
    tableName = "search_history",
    indices = [Index(
        value = ["profileId", "query"],
        unique = true
    )]
)
data class SearchHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    /** Whose search this was (ProfileEntity). 1 on every row from before profiles (schema 31). */
    @ColumnInfo(defaultValue = "1") val profileId: Long = 1,
)
