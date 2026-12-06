/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.db.entities.AlbumEntity
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.db.entities.GenreEntity
import com.dd3boh.outertune.db.entities.LocalIds
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.QueueEntity
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.models.ArtistCredit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The ids InterTune makes up itself (LocalIds): their shape, which other code reads, that they don't repeat, and where
 * their numbers come from. What they came from before, ThreadLocalRandom, gives the same numbers in each start of an app
 * on Android 13 and older, and only a device shows that: here it's the source that's watched.
 */
class LocalIdsTest {
    @Test
    fun `each id keeps the letters before it and eight after them`() {
        val made = mapOf(
            "LS" to SongEntity.generateSongId(),
            "LA" to ArtistEntity.generateArtistId(),
            "LB" to AlbumEntity.generateAlbumId(),
            "LG" to GenreEntity.generateGenreId(),
            "LP" to PlaylistEntity.generatePlaylistId(),
        )
        made.forEach { (prefix, id) -> assertTrue("$prefix: $id", Regex("$prefix[A-Za-z]{8}").matches(id)) }
        assertTrue(ArtistCredit.isMadeUp(made["LA"]))
    }

    @Test
    fun `a queue's number has at most eight digits and is never zero`() {
        repeat(20_000) {
            val id = QueueEntity.generateQueueId()
            assertTrue("$id", id in 1..99_999_999L)
        }
        assertEquals(99_999_999, LocalIds.MAX_QUEUE)
    }

    @Test
    fun `no id repeats among twenty thousand, and every letter comes up`() {
        val ids = List(20_000) { LocalIds.letters() }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(('A'..'Z').toSet() + ('a'..'z'), ids.flatMapTo(HashSet()) { it.toSet() })
    }

    @Test
    fun `two threads that start together make different ids`() {
        val made = Array(2) { emptyList<String>() }
        val threads = List(2) { i -> Thread { made[i] = List(500) { LocalIds.letters() } } }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertEquals(1_000, (made[0] + made[1]).toSet().size)
    }

    @Test
    fun `nothing in the app draws an id or anything else from ThreadLocalRandom`() {
        val root = File("src/main/java")
        assertTrue(root.isDirectory)
        // In code, not in a comment: LocalIds says in words why it isn't used.
        val uses = Regex("""^\s*import .*(ThreadLocalRandom|RandomStringUtils|RandomUtils)\b|\b(ThreadLocalRandom\.current|RandomStringUtils\.|RandomUtils\.)""")
        val found = root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "java") }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                val code = line.trimStart()
                if (code.startsWith("*") || code.startsWith("//") || code.startsWith("/*")) null
                else if (uses.containsMatchIn(line)) "${file.name}:${i + 1}: ${line.trim()}" else null
            }
        }.toList()
        assertEquals("ThreadLocalRandom repeats itself from one start of the app to the next up to Android 13 (LocalIds)", emptyList<String>(), found)
    }
}
