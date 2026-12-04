/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.engine.CardSignals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.Connection

/**
 * What 0.13.5's recorder adds to the database, measured on real SQLite files made from the exported schema (the plan's
 * promise: "the newest 90 days, a few megabytes at most"). Ten thousand plays with what goes with them, in the kind of
 * use the notes counted on one phone (about one card seen for two plays: some 7,000 cards for 15,000 plays from September
 * to November), once with the recorder's fields as an older version leaves them and once filled; each file vacuumed, and
 * the difference per thousand plays. What the recorder writes besides a card's signals is a guess, written below: no
 * phone has recorded it yet. Prints its numbers (RECORDER.md has them).
 */
class RecorderSizeTest {
    private val plays = 10_000
    private val cards = plays / 2
    /** Guesses, per thousand plays: Play next and Add to queue rows (a song or a few at a time), unlikes, dismissals, playlist adds. */
    private val queueRows = 60
    private val unlikes = 3
    private val dismissals = 5
    private val playlistAdds = 20
    private val t0 = 1_800_000_000_000L

    private fun Connection.exec(sql: String) = createStatement().use { it.execute(sql) }

    private fun library(db: Connection) {
        db.prepareStatement("INSERT INTO song(id, title, duration, liked) VALUES (?, ?, 200, 0)").use { st ->
            for (i in 0 until 2_000) { st.setString(1, song(i)); st.setString(2, "A song title of a usual length $i"); st.addBatch() }
            st.executeBatch()
        }
        db.exec("INSERT INTO playlist(id, name, isEditable, isLocal) VALUES ('LPmine', 'Mine', 1, 1)")
        db.prepareStatement("INSERT INTO row_build(id, builtAt, rowKey, sessionId, bucket, contextChip, dial, engineVersion, seeds, weights) VALUES (?, ?, 1, 0, 0, 0, 50, 0, '[]', '{}')").use { st ->
            for (b in 0 until cards / 20 + 1) { st.setInt(1, b + 1); st.setLong(2, t0 + b * 3_600_000L); st.addBatch() }
            st.executeBatch()
        }
    }

    private fun song(i: Int) = "song%07d".format(i % 2_000)

    private fun listens(db: Connection, recorder: Boolean) =
        db.prepareStatement("""INSERT INTO listen(songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin,
            originSlot, queueId, autoplayDepth, sessionId, counted, output) VALUES (?, ?, ?, 60, 150000, 200000, 0.75, 1, 2, -1, 123456, 1, ?, 1, ?)""").use { st ->
            for (i in 0 until plays) {
                val at = t0 + i * 240_000L
                st.setString(1, song(i)); st.setLong(2, at); st.setLong(3, at + 150_000); st.setLong(4, at - at % 3_600_000)
                // What the sound came out of: headphones, Bluetooth, the speaker, a car.
                st.setInt(5, if (recorder) listOf(3, 4, 1, 11)[i % 4] else 0)
                st.addBatch()
            }
            st.executeBatch()
        }

    private fun cards(db: Connection, recorder: Boolean) {
        val ranker = DoubleArray(18) { -2.0 + it * 0.37 + 0.00123 }
        db.prepareStatement("""INSERT INTO impression(buildId, songId, slot, lane, team, p, features, reasons, visibleAt, visibleMs, outcome, sources, signals)
            VALUES (?, ?, ?, 2, 1, 0.123, '0.6931,0.0000,0.1234,0.0000,1.0000,0.4100,0.5523,0.0000,0.2835,0.0000,0.0000,0.0000,-0.1250', 'x_act,x_art', ?, ?, 3, 1, ?)""").use { st ->
            for (c in 0 until cards) {
                st.setInt(1, c / 20 + 1); st.setString(2, song(c)); st.setInt(3, c % 20); st.setLong(4, t0 + c * 480_000L)
                st.setLong(5, if (recorder) 1_500L + c % 9_000 else 0L)
                // Two cards in three are familiar songs, with the ranker's signals; every one has a vote.
                st.setString(6, if (recorder) CardSignals.encode(ranker.takeIf { c % 3 != 0 }, (c % 97) / 97.0) else null)
                st.addBatch()
            }
            st.executeBatch()
        }
    }

    private fun signals(db: Connection) =
        db.prepareStatement("INSERT INTO listen_signal(listenId, songId, kind, positionMs, value, at) VALUES (NULL, ?, ?, -1, ?, ?)").use { st ->
            val per = plays / 1_000
            fun rows(n: Int, kind: Int, value: Float) = repeat(n * per) { i ->
                st.setString(1, song(i)); st.setInt(2, kind); st.setFloat(3, value); st.setLong(4, t0 + i * 60_000L); st.addBatch()
            }
            rows(queueRows, 15, 3f); rows(unlikes, 17, 42.5f); rows(dismissals, 13, 11f)
            st.executeBatch()
        }

    private fun playlistRows(db: Connection, recorder: Boolean) =
        db.prepareStatement("INSERT INTO playlist_song_map(playlistId, songId, position, addedAt) VALUES ('LPmine', ?, ?, ?)").use { st ->
            repeat(playlistAdds * plays / 1_000) { i ->
                st.setString(1, song(i)); st.setInt(2, i)
                if (recorder) st.setLong(3, t0 + i * 3_600_000L) else st.setNull(3, java.sql.Types.INTEGER)
                st.addBatch()
            }
            st.executeBatch()
        }

    /** A database file made by [fill] on the library, vacuumed: its size. */
    private fun bytes(name: String, fill: (Connection) -> Unit): Long {
        val f = File("build/tmp/recorder-size").apply { mkdirs() }.resolve("$name.db").apply { delete() }
        SchemaDb.open("jdbc:sqlite:${f.path}").use { db ->
            db.autoCommit = false
            library(db); fill(db)
            db.commit()
            db.autoCommit = true
            db.exec("VACUUM")
        }
        return f.length()
    }

    @Test
    fun `the recorder adds about a hundred kilobytes a thousand plays, and the cards' log stays at a few megabytes`() {
        val without = bytes("without") { db -> listens(db, false); cards(db, false); playlistRows(db, false) }
        val with = bytes("with") { db -> listens(db, true); cards(db, true); signals(db); playlistRows(db, true) }
        val perThousand = (with - without) * 1_000 / plays
        println("RECORDER SIZE: $plays plays, $cards cards: $without bytes as an older version leaves them, $with with the recorder's; " +
            "$perThousand bytes a thousand plays")
        // A card as 0.13 keeps it, and what the recorder adds to it (its signals and its time on screen): the part the
        // upkeep holds to 90 days and the cap (ListenDao.trimCardSignals).
        val noCards = bytes("no-cards") { }
        val plainCards = bytes("cards-before") { db -> cards(db, false) }
        val withCards = bytes("cards") { db -> cards(db, true) }
        val perCard = (plainCards - noCards) / cards
        val added = (withCards - plainCards) / cards
        println("RECORDER SIZE: a card as 0.13 keeps it, with its indices: $perCard bytes; what the recorder adds to it: $added bytes; " +
            "at the cap of ${ListenSql.IMPRESSION_CAP} cards with signals, %.1f MB".format(added * ListenSql.IMPRESSION_CAP / 1e6))
        assertTrue("a card takes $perCard bytes", perCard in 50..600)
        assertTrue("the recorder adds $added bytes a card", added in 20..300)
        assertTrue("the recorder takes $perThousand bytes a thousand plays", perThousand in 10_000..400_000)
    }
}
