package com.dd3boh.outertune.db.daos

import android.util.Log
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.dd3boh.outertune.db.entities.QueueEntity
import com.dd3boh.outertune.db.entities.QueueSong
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.db.entities.QueueSongMap
import com.dd3boh.outertune.models.MultiQueueObject
import com.dd3boh.outertune.models.SavedSongs
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.models.MediaMetadata
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * A queue's shuffle numbers made 0 to n-1 again, keeping their order. A song deleted from the
 * library takes its queue row with it (ON DELETE CASCADE, and the read joins the song table), so
 * the numbers read back can have a gap, and a shuffled queue's place read through them then named
 * another song or a place past the end of the list: the queue came back on the wrong song, or
 * every load of it threw IllegalSeekPositionException. The same list, renumbered in place.
 */
internal fun closeShuffleGaps(songs: MutableList<MediaMetadata>): MutableList<MediaMetadata> {
    songs.sortedBy { it.shuffleIndex }.forEachIndexed { i, song -> song.shuffleIndex = i }
    return songs
}

/**
 * A saved queue's rows as the board holds its songs: in their stored order, each with its shuffle
 * number, the numbers closed up (closeShuffleGaps). Every read of a queue's songs comes through here.
 */
internal fun queueSongs(rows: List<QueueSong>): MutableList<MediaMetadata> =
    closeShuffleGaps(rows.mapTo(ArrayList(rows.size)) { row -> row.song.toMediaMetadata().also { it.shuffleIndex = row.shuffledIndex } })

/** [songs] under [row], the queue as it was saved. */
internal fun savedQueue(row: QueueEntity, songs: MutableList<MediaMetadata>) = MultiQueueObject(
    id = row.id,
    title = row.title,
    queue = songs,
    shuffled = row.shuffled,
    queuePos = row.queuePos,
    origin = row.origin,
    originSlot = row.originSlot,
    learn = row.learn,
    runId = row.runId,
    lastSongPos = row.lastSongPos,
    index = row.index,
    playlistId = row.playlistId
)

/** How many songs a saved queue holds and how long they last, counted in the database (QueueDao.queueCounts). */
data class QueueCount(val queueId: Long, val songs: Int, val seconds: Long)

/** QueueDao.queueCounts: the songs of each saved queue counted through the join its read makes (QueueCountSqlTest). */
const val QUEUE_COUNTS_SQL = "SELECT queue_song_map.queueId AS queueId, COUNT(*) AS songs, COALESCE(SUM(song.duration), 0) AS seconds " +
    "FROM queue_song_map JOIN song ON queue_song_map.songId = song.id GROUP BY queue_song_map.queueId"

/**
 * Up to how many songs a saved queue is read whole as the app starts, as the queue playing always is
 * (QueueDao.readQueue): 19 queues of 100 are 0.6 MB at most. The queue of one ("Radio⁠temp") among
 * them, whose song the list of queues names it by.
 */
internal const val READ_WHOLE_UP_TO = 100

/**
 * Which of the saved queues [rows], in the list's order, are read whole as the app starts: the queue
 * playing ([playingId], found as the board finds it, playingQueueAt) and every queue of up to
 * [READ_WHOLE_UP_TO] songs. The rest have their songs read when they are first needed (SavedSongs).
 */
internal fun readWhole(rows: List<QueueEntity>, counts: Map<Long, Int>, playingId: Long?): Set<Long> {
    val playing = rows.getOrNull(playingQueueAt(rows.map { it.id }, playingId))?.id
    return rows.filter { it.id == playing || (counts[it.id] ?: 0) <= READ_WHOLE_UP_TO }.mapTo(HashSet()) { it.id }
}

/**
 * The saved queue a resume plays and the row of the song it is on, read together (QueueDao.getResumption).
 * [current] is null when the place names no row of the list.
 */
class Resumption(val queue: MultiQueueObject, val current: Song?)

/**
 * Where the queue playing stands among [ids], the queues in the order the list of queues shows
 * them: at the queue whose id is [playingId] (PlayingQueueKey). The last one when no queue has that
 * id, as before any was noted, and -1 when there is no queue.
 *
 * The list keeps the order it is dragged into (QueueBoard.move), so the queue playing need not be
 * the last one. Taking the last one for it brought another queue back after a restart, in the
 * board, the mini player, a headset's play and the car, and wrote where the music stopped into it.
 */
internal fun playingQueueAt(ids: List<Long>, playingId: Long?): Int {
    val at = if (playingId == null) -1 else ids.indexOf(playingId)
    return if (at >= 0) at else ids.lastIndex
}

@Dao
interface QueueDao {

    // region Gets
    @Query("SELECT * from queue ORDER BY `index`")
    fun getAllQueues(): Flow<List<QueueEntity>>

    @Transaction
    @Query("SELECT song.*, queue_song_map.shuffledIndex from queue_song_map JOIN song ON queue_song_map.songId = song.id WHERE queueId = :queueId ORDER BY `index`")
    fun getQueueSongs(queueId: Long): Flow<List<QueueSong>>

    /**
     * How many songs each saved queue holds and how long they last, as the read of its songs finds
     * them (getQueueSongs joins the song table, so a row whose song is gone counts for nothing). A
     * queue with no song is not listed.
     */
    @Query(QUEUE_COUNTS_SQL)
    suspend fun queueCounts(): List<QueueCount>

    /**
     * [getQueueSongs] as a plain read, for a saved queue's songs read when they are first needed
     * (SavedSongs): on the queue saves' lane, off the main thread, where a Flow's first value would
     * first bring Room's triggers up to date under its lock.
     */
    @Transaction
    @Query("SELECT song.*, queue_song_map.shuffledIndex from queue_song_map JOIN song ON queue_song_map.songId = song.id WHERE queueId = :queueId ORDER BY `index`")
    fun queueSongsNow(queueId: Long): List<QueueSong>

    /**
     * The saved queues for the board (MusicService.initQueue), in the list's order. Only the queue
     * playing ([playingId], the queue the board starts on) and the small ones come with their songs
     * (readWhole); every other one comes with its count and length, and its songs are read the first
     * time something asks for them (SavedSongs), inside [lane]: where and when that read runs. This
     * read every queue whole, 19 of them by default, and 19 of 2,000 songs were 12.4 MB at every start
     * (#493). A queue with no song is left out, as it always was.
     */
    suspend fun readQueue(playingId: Long? = null, lane: ((() -> Unit) -> Unit)? = null): List<MultiQueueObject> {
        val counts = queueCounts().associate { it.queueId to it }
        val rows = getAllQueues().first().filter { (counts[it.id]?.songs ?: 0) > 0 }
        val whole = readWhole(rows, counts.mapValues { it.value.songs }, playingId)
        return rows.mapNotNull { row ->
            val count = counts.getValue(row.id)
            val songs = if (row.id in whole) {
                queueSongs(getQueueSongs(row.id).first()).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            } else {
                SavedSongs(count.songs, count.seconds.toInt(), lane) {
                    queueSongs(queueSongsNow(row.id)).also { Log.d("QueueDao", "Saved queue \"${row.title}\": its ${it.size} songs read") }
                }
            }
            savedQueue(row, songs)
        }
    }

    /**
     * The saved queue a resume plays: the queue playing, [playingId] (PlayingQueueKey), or the last
     * one when none has that id (playingQueueAt). Null when there is no queue, or it has no songs.
     */
    suspend fun getResumptionQueue(playingId: Long?): MultiQueueObject? = getResumption(playingId)?.queue

    /**
     * [getResumptionQueue], with the row of the song the queue is on as it was read with it: the
     * screens show that song until play (PlayerConnection), and its row says at once whether it is
     * liked and downloaded.
     */
    suspend fun getResumption(playingId: Long?): Resumption? {
        val queues = getAllQueues().first()
        if (queues.isEmpty()) return null
        val q = queues[playingQueueAt(queues.map { it.id }, playingId)]
        val shuffledSongs = getQueueSongs(q.id).first()
        if (shuffledSongs.isEmpty()) return null

        val queue = savedQueue(q, queueSongs(shuffledSongs))
        // The list is the rows in their order, so the song at the queue's place is that row. Asked
        // after getCurrentSong, which first puts a place that names no song back on the first one.
        val current = queue.getCurrentSong()
        return Resumption(queue, shuffledSongs.getOrNull(queue.queuePos)?.song?.takeIf { it.id == current?.id })
    }
    // endregion

    // region Inserts
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(queue: QueueEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(queueSong: QueueSongMap)
    // endregion

    // region Updates
    @Update
    fun update(queue: QueueEntity)

    @Transaction
    fun updateQueue(mq: MultiQueueObject) {
        update(
            QueueEntity(
                id = mq.id,
                title = mq.title,
                shuffled = mq.shuffled,
                queuePos = mq.queuePos,
                origin = mq.origin,
                originSlot = mq.originSlot,
                learn = mq.learn,
                runId = mq.runId,
                lastSongPos = mq.lastSongPos,
                index = mq.index,
                playlistId = mq.playlistId
            )
        )
    }

    // Synchronous on purpose: saveQueueToDisk runs this at teardown and must not return before
    // every row has landed, and @Transaction only covers work done in this body. Both callers are
    // off the main thread (saveQueueToDisk on IO, QueueBoard's saves on its IO scope).
    //
    // mqs has to be a list that nothing changes while this runs, such as the copy QueueBoard takes
    // on the player's thread (queuesToSave). Copying it here instead, on IO, is itself a walk over
    // the list, and that walk is where the ConcurrentModificationException came from.
    @Transaction
    fun updateAllQueues(mqs: List<MultiQueueObject>) {
        mqs.forEachIndexed { index, q -> q.index = index }
        nukeAliens(mqs.map { it.id })
        mqs.forEach { updateQueue(it) }
    }

    // endregion

    // region Deletes
    @Delete
    fun delete(mq: QueueEntity)

    @Query("DELETE FROM queue")
    fun deleteAllQueues()

    @Query("DELETE FROM queue_song_map WHERE queueId = :id")
    fun deleteAllQueueSongs(id: Long)

    @Query("DELETE FROM queue WHERE id = :id")
    fun deleteQueue(id: Long)

    @Query("DELETE FROM queue WHERE id NOT IN (:ids)")
    fun nukeAliens(ids: List<Long>)
    // endregion
}