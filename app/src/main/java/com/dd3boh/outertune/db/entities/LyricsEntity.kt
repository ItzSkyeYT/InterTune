package com.dd3boh.outertune.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.akanework.gramophone.logic.utils.SemanticLyrics

@Entity(tableName = "lyrics")
data class LyricsEntity(
    @PrimaryKey val id: String,
    val lyrics: String,
) {
    companion object {
        const val LYRICS_NOT_FOUND = "LYRICS_NOT_FOUND"
        val uninitializedLyric = SemanticLyrics.UnsyncedLyrics(listOf(Pair(LYRICS_NOT_FOUND, null)))

        /**
         * Kept for a song a source says has no words (LyricsLookup.Instrumental), with
         * Unreleased.INSTRUMENTAL_LINE on: the lyrics view says it is instrumental where it says
         * "Lyrics not found" for the rest. Never shown as a line of lyrics: see [isNoLyrics].
         */
        const val LYRICS_INSTRUMENTAL = "LYRICS_INSTRUMENTAL"
        val instrumentalLyric = SemanticLyrics.UnsyncedLyrics(listOf(Pair(LYRICS_INSTRUMENTAL, null)))

        /** Whether [lyrics] are none at all: none found, or none to find for an instrumental. */
        fun isNoLyrics(lyrics: SemanticLyrics?): Boolean = lyrics == uninitializedLyric || lyrics == instrumentalLyric

        /** Whether what is stored for a song holds no lyrics: nothing, or one of the two marks above. */
        fun holdsNoLyrics(stored: String?): Boolean = stored == null || stored == LYRICS_NOT_FOUND || stored == LYRICS_INSTRUMENTAL
    }
}
