/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import android.content.Context
import android.media.AudioManager
import android.util.Log
import androidx.core.content.getSystemService
import androidx.media3.common.Player
import com.dd3boh.outertune.R
import com.dd3boh.outertune.WidgetPlaybackKind
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.extensions.currentMetadata
import com.dd3boh.outertune.extensions.metadata
import com.dd3boh.outertune.extensions.playSafe
import com.dd3boh.outertune.models.ContentFilter
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.AutoBrowse
import com.dd3boh.outertune.playback.MusicService
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.utils.albumWithOrderedSongs
import com.dd3boh.outertune.widgetPlaybackKind
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import dev.skye.intertune.wearlink.Art
import dev.skye.intertune.wearlink.Control
import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.Done
import dev.skye.intertune.wearlink.FailReason
import dev.skye.intertune.wearlink.Failed
import dev.skye.intertune.wearlink.GetArt
import dev.skye.intertune.wearlink.GetHome
import dev.skye.intertune.wearlink.GetList
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.ListPage
import dev.skye.intertune.wearlink.Message
import dev.skye.intertune.wearlink.Play
import dev.skye.intertune.wearlink.PlayQueueItem
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.Search
import dev.skye.intertune.wearlink.SearchResults
import dev.skye.intertune.wearlink.Unsupported
import dev.skye.intertune.wearlink.Volume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * The phone's answers to one watch, from the phone's own code: what Home, the playlists, the
 * album screens, the search box, the queue sheet and the player's buttons call, so a start from
 * the watch is the same kind of start as one on the phone, and the recommendations learn from it
 * alike. Every start goes through MusicService.playQueue with the queue replaced, as every start
 * in the phone's screens does.
 *
 * Runs on the main thread, where the player is, and goes to IO for the database and YouTube.
 * What the watch was shown that the library may not hold (search results, YouTube's lists) is
 * kept for this connection, so a tap on one of them plays it and its cover can be found.
 */
internal class WatchBridge(
    private val context: Context,
    private val service: MusicService,
    private val covers: WatchCovers,
) {
    private val database get() = service.database
    private val callback get() = service.mediaLibrarySessionCallback

    /**
     * Songs, pictures, artists' radios and YouTube playlists the watch was shown, by id. Filled from
     * the main thread and from IO, so each is a concurrent map.
     */
    private val seenSongs = ConcurrentHashMap<String, MediaMetadata>()
    private val seenPictures = ConcurrentHashMap<String, String>()
    private val seenRadios = ConcurrentHashMap<String, WatchEndpoint>()
    private val seenPlaylists = ConcurrentHashMap<String, PlaylistItem>()

    /** A list's songs as far as they have loaded, with what fetches the next page of a YouTube one. */
    private class Loaded(val title: String, val subtitle: String, val artId: String, val songs: MutableList<MediaMetadata>, var continuation: String?, val total: Int)

    private val loaded = ConcurrentHashMap<Ref, Loaded>()

    /** One YouTube list loads at a time, so two pages asked at once are never fetched twice. */
    private val loading = Mutex()

    /** Likes and the library are read and then toggled, one at a time, so two quick taps never undo each other. */
    private val toggles = Mutex()

    suspend fun answer(request: Message): Message = try {
        when (request) {
            is Control -> control(request)
            is Volume -> volume(request)
            is GetHome -> home(request.requestId)
            is GetList -> list(request.requestId, request.ref, request.from) ?: Failed(request.requestId, FailReason.NOT_FOUND)
            is Search -> search(request)
            is Play -> play(request)
            is PlayQueueItem -> jump(request)
            is GetArt -> art(request)
            else -> Unsupported(request.requestId, dev.skye.intertune.wearlink.Codec.typeOf(request))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: java.io.IOException) {
        Log.w(TAG, "A watch's request found no network: ${e.message}")
        Failed(request.requestId, FailReason.NO_NETWORK)
    } catch (e: Exception) {
        Log.w(TAG, "A watch's request failed", e)
        Failed(request.requestId, FailReason.UNKNOWN)
    }

    // The player's buttons.

    private suspend fun control(request: Control): Message {
        val player = service.player
        when (request.action) {
            ControlAction.PLAY -> loadIfEmpty().playSafe()
            ControlAction.PAUSE -> player.pause()
            ControlAction.NEXT -> loadIfEmpty().seekToNext()
            ControlAction.PREVIOUS -> loadIfEmpty().seekToPrevious()
            ControlAction.LIKE, ControlAction.UNLIKE -> {
                val id = request.songId.ifEmpty { player.currentMetadata?.id } ?: return Failed(request.requestId, FailReason.NOT_FOUND)
                val wanted = request.action == ControlAction.LIKE
                toggles.withLock {
                    val liked = withContext(Dispatchers.IO) { database.songRow(id)?.liked } ?: return Failed(request.requestId, FailReason.NOT_FOUND)
                    if (WatchRules.likeChanges(liked, request.action)) {
                        // The song the watch showed, never whatever plays by the time this lands.
                        service.toggleLike(id)
                        withTimeoutOrNull(TOGGLE_MS) { database.song(id).first { it?.song?.liked == wanted } }
                    }
                }
            }
            ControlAction.SHUFFLE_ON, ControlAction.SHUFFLE_OFF -> player.shuffleModeEnabled = request.action == ControlAction.SHUFFLE_ON
            ControlAction.REPEAT_OFF -> player.repeatMode = Player.REPEAT_MODE_OFF
            ControlAction.REPEAT_ALL -> player.repeatMode = Player.REPEAT_MODE_ALL
            ControlAction.REPEAT_ONE -> player.repeatMode = Player.REPEAT_MODE_ONE
            ControlAction.START_RADIO -> service.toggleStartRadio()
            ControlAction.ADD_TO_LIBRARY, ControlAction.REMOVE_FROM_LIBRARY -> {
                val id = request.songId.ifEmpty { player.currentMetadata?.id } ?: return Failed(request.requestId, FailReason.NOT_FOUND)
                val wanted = request.action == ControlAction.ADD_TO_LIBRARY
                toggles.withLock {
                    val row = withContext(Dispatchers.IO) { database.songRow(id) } ?: return Failed(request.requestId, FailReason.NOT_FOUND)
                    if (WatchRules.libraryChanges(row.inLibrary != null, request.action)) {
                        service.toggleLibrary(id)
                        withTimeoutOrNull(TOGGLE_MS) { database.song(id).first { (it?.song?.inLibrary != null) == wanted } }
                    }
                }
            }
            ControlAction.UNKNOWN -> return Failed(request.requestId, FailReason.UNKNOWN)
        }
        return Done(request.requestId)
    }

    /**
     * The player to act on, with the saved queue loaded into it when it holds nothing, as after a
     * cold start: what the phone's own play, next and previous buttons do (PlayerConnection).
     */
    private suspend fun loadIfEmpty(): Player {
        if (service.player.currentMediaItem == null) {
            // A service the watch has just woken may still be reading its saved queues.
            withTimeoutOrNull(QUEUES_MS) { service.queuesLoadedOnce.await() }
            if (service.player.currentMediaItem == null) service.queueBoard.setCurrQueue()
        }
        return service.activePlayer
    }

    private fun volume(request: Volume): Message {
        val steps = WatchVolume.streamSteps(request.steps)
        if (steps == 0) return Done(request.requestId)
        val player = service.player
        if (service.isCasting) {
            if (player.isCommandAvailable(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS)) {
                player.setDeviceVolume(WatchVolume.remoteLevel(player.deviceVolume, steps), 0)
            }
        } else {
            val audio = context.getSystemService<AudioManager>() ?: return Failed(request.requestId, FailReason.UNKNOWN)
            // With no flags, so the phone shows no volume panel for a turn of the watch's crown.
            repeat(abs(steps)) {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (steps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            }
        }
        return Done(request.requestId)
    }

    // Home: the car's Quick picks, Liked songs and the newest playlists, and radios.

    private suspend fun home(requestId: Int): Message {
        val playing = service.player.currentMetadata
        return withContext(Dispatchers.IO) {
            val quickPicks = callback.homeSongs(AutoBrowse.QUICK).take(WatchRules.QUICK_PICKS).map { it.toItem() }
            val liked = Item(
                Ref(Ref.Kind.LIKED_SONGS),
                context.getString(R.string.liked_songs),
                songCount = database.likedSongsCount().first(),
                artId = WatchArt.id(WatchArt.PLAYLIST, PlaylistEntity.LIKED_PLAYLIST_ID),
            )
            // Newest first, and only those with songs in them: an empty one plays nothing.
            val playlists = database.playlistInLibraryAsc().first().filter { it.songCount > 0 }.asReversed().take(WatchRules.PLAYLISTS).map {
                Item(Ref(Ref.Kind.PLAYLIST, it.playlist.id), it.playlist.name, songCount = it.songCount, artId = WatchArt.id(WatchArt.PLAYLIST, it.playlist.id))
            }
            // Only artists YouTube knows by a channel id have a radio to start.
            // The Stats page's read since 12 Nov 2026 (its plays and time beside each artist, not needed here).
            val artists = database.statsMostPlayedArtists(System.currentTimeMillis() - 30L * 86_400_000L, limit = 8).first()
                .map { it.artist }
                .filter { it.artist.id.startsWith("UC") && !it.artist.isLocal }
                .take(2)
                .map { Item(Ref(Ref.Kind.ARTIST, it.artist.id), it.artist.name, artId = WatchArt.id(WatchArt.ARTIST, it.artist.id)) }
            WatchRules.home(requestId, quickPicks, liked, playlists, listOfNotNull(playing?.takeIf { !it.isLocal }?.toItem()) + artists)
        }
    }

    // Lists: a page of 25 rows from where the watch asks.

    private suspend fun list(requestId: Int, ref: Ref, from: Int): ListPage? {
        if (ref.kind == Ref.Kind.QUEUE) return queuePage(requestId, from)
        if (ref.kind == Ref.Kind.ALL_PLAYLISTS) return allPlaylists(requestId, from)
        val rows = rows(ref, upTo = from + dev.skye.intertune.wearlink.PAGE_SIZE) ?: return null
        val page = WatchRules.page(rows.total, from)
        val items = page.mapNotNull { rows.songs.getOrNull(it)?.toItem() }
        return ListPage(
            requestId = requestId,
            ref = ref,
            title = rows.title,
            subtitle = rows.subtitle,
            artId = rows.artId,
            total = rows.total,
            totalDurationMs = if (rows.continuation == null) rows.songs.sumOf { it.duration.coerceAtLeast(0) } * 1000L else 0L,
            from = from,
            items = items,
        )
    }

    /** The songs of a playlist, an album or Liked songs, at least [upTo] of them where they come in pages. */
    private suspend fun rows(ref: Ref, upTo: Int): Loaded? = withContext(Dispatchers.IO) {
        when (ref.kind) {
            Ref.Kind.LIKED_SONGS -> librarySongs(context.getString(R.string.liked_songs), PlaylistEntity.LIKED_PLAYLIST_ID)
            Ref.Kind.PLAYLIST -> {
                if (ref.id == PlaylistEntity.LIKED_PLAYLIST_ID) return@withContext librarySongs(context.getString(R.string.liked_songs), ref.id)
                if (ref.id == PlaylistEntity.DOWNLOADED_PLAYLIST_ID) return@withContext librarySongs(context.getString(R.string.downloaded_songs), ref.id)
                val stored = database.playlist(ref.id).first()
                val p = stored?.playlist
                when {
                    // What the phone's own playlist screen opens: the songs it holds, unless it is a
                    // followed playlist with none stored yet, which is read from YouTube.
                    p != null && (p.isEditable || p.isLocal || p.browseId == null || stored.songCount != 0) -> {
                        val songs = callback.playlistSongs(p.id).map { it.toMediaMetadata() }
                        Loaded(p.name, "", WatchArt.id(WatchArt.PLAYLIST, p.id), songs.toMutableList(), null, songs.size)
                    }
                    else -> youTubePlaylist(ref, p?.browseId ?: ref.id, upTo)
                }
            }
            Ref.Kind.ALBUM -> {
                val stored = database.albumWithOrderedSongs(ref.id).first()
                if (stored != null && stored.songs.isNotEmpty()) {
                    Loaded(stored.album.title, stored.artists.joinToString { it.name }, WatchArt.id(WatchArt.ALBUM, ref.id), stored.songs.map { it.toMediaMetadata() }.toMutableList(), null, stored.songs.size)
                } else {
                    loading.withLock {
                        loaded[ref] ?: YouTube.album(ref.id).getOrThrow().let { page ->
                            page.songs.forEach { seen(it) }
                            seenPictures[WatchArt.id(WatchArt.ALBUM, ref.id)] = page.album.thumbnail
                            val songs = page.songs.map { it.toMediaMetadata() }
                            Loaded(page.album.title, page.album.artists.orEmpty().joinToString { it.name }, WatchArt.id(WatchArt.ALBUM, ref.id), songs.toMutableList(), null, songs.size)
                                .also { loaded[ref] = it }
                        }
                    }
                }
            }
            else -> null
        }
    }

    private suspend fun librarySongs(title: String, playlistId: String): Loaded {
        val songs = callback.playlistSongs(playlistId).map { it.toMediaMetadata() }
        return Loaded(title, "", WatchArt.id(WatchArt.PLAYLIST, playlistId), songs.toMutableList(), null, songs.size)
    }

    /** A playlist on YouTube, its pages fetched as the watch scrolls and kept for this connection. */
    private suspend fun youTubePlaylist(ref: Ref, playlistId: String, upTo: Int): Loaded = loading.withLock {
        val list = loaded[ref] ?: YouTube.playlist(playlistId).getOrThrow().let { page ->
            page.songs.forEach { seen(it) }
            seenPlaylists[ref.id] = page.playlist
            page.playlist.thumbnail?.let { seenPictures[WatchArt.id(WatchArt.PLAYLIST, ref.id)] = it }
            val songs = page.songs.map { it.toMediaMetadata() }.toMutableList()
            val total = countIn(page.playlist.songCountText)?.coerceAtLeast(songs.size) ?: songs.size
            Loaded(page.playlist.title, page.playlist.author?.name.orEmpty(), WatchArt.id(WatchArt.PLAYLIST, ref.id), songs, page.songsContinuation, total)
                .also { loaded[ref] = it }
        }
        while (list.songs.size < upTo && list.continuation != null) {
            val next = YouTube.playlistContinuation(list.continuation!!).getOrThrow()
            next.songs.forEach { seen(it) }
            list.songs += next.songs.map { it.toMediaMetadata() }
            list.continuation = next.continuation
        }
        // A copy, since the list goes on growing. While more is to come the count says so, so
        // the watch keeps asking as it scrolls.
        val songs = list.songs.toMutableList()
        if (list.continuation == null) Loaded(list.title, list.subtitle, list.artId, songs, null, songs.size)
        else Loaded(list.title, list.subtitle, list.artId, songs, list.continuation, maxOf(list.total, songs.size + 1))
    }

    /** The number at the start of YouTube's "1,234 songs", in whatever language it came. */
    private fun countIn(text: String?): Int? =
        text?.let { Regex("""\d[\d\s.,  ]*""").find(it)?.value?.filter(Char::isDigit)?.toIntOrNull() }

    private suspend fun allPlaylists(requestId: Int, from: Int): ListPage = withContext(Dispatchers.IO) {
        val liked = Item(
            Ref(Ref.Kind.LIKED_SONGS),
            context.getString(R.string.liked_songs),
            songCount = database.likedSongsCount().first(),
            artId = WatchArt.id(WatchArt.PLAYLIST, PlaylistEntity.LIKED_PLAYLIST_ID),
        )
        val all = listOf(liked) + database.playlistInLibraryAsc().first().map {
            Item(Ref(Ref.Kind.PLAYLIST, it.playlist.id), it.playlist.name, songCount = it.songCount, artId = WatchArt.id(WatchArt.PLAYLIST, it.playlist.id))
        }
        val page = WatchRules.page(all.size, from)
        ListPage(requestId, Ref(Ref.Kind.ALL_PLAYLISTS), "", total = all.size, from = from, items = page.map { all[it] })
    }

    /**
     * The player's own list, in the order it plays: the queue board hands the player the list
     * already shuffled, so its order is the queue's. Rows from where the watch asks, which is
     * the song playing.
     */
    private fun queuePage(requestId: Int, from: Int): ListPage {
        val player = service.player
        val count = player.mediaItemCount
        val page = WatchRules.page(count, from)
        val items = page.mapNotNull { player.getMediaItemAt(it).metadata?.toItem() }
        val title = service.queueBoard.getCurrentQueue()?.title ?: context.getString(R.string.queue)
        return ListPage(requestId, Ref(Ref.Kind.QUEUE), title, total = count, from = from, items = items)
    }

    // Search, as the phone's search box asks it, and the library's when YouTube cannot be reached.

    private suspend fun search(request: Search): Message {
        val text = request.text.trim()
        if (text.isEmpty()) return SearchResults(request.requestId, request.text, emptyList())
        val online = withContext(Dispatchers.IO) { YouTube.searchSummary(text) }
            .onFailure { Log.w(TAG, "YouTube Music gave the watch's search nothing: ${it.message}") }
            .getOrNull()?.let { ContentFilter.current.search(it) }
        if (online != null) {
            val found = online.summaries.flatMap { it.items }
            val songs = found.filterIsInstance<SongItem>().onEach { seen(it) }.map { it.toItem() }
            val lists = found.mapNotNull { item ->
                when (item) {
                    is AlbumItem -> {
                        seenPictures[WatchArt.id(WatchArt.ALBUM, item.browseId)] = item.thumbnail
                        Item(Ref(Ref.Kind.ALBUM, item.browseId), item.title, item.artists.orEmpty().joinToString { it.name }, artId = WatchArt.id(WatchArt.ALBUM, item.browseId))
                    }
                    is PlaylistItem -> {
                        seenPlaylists[item.id] = item
                        item.thumbnail?.let { seenPictures[WatchArt.id(WatchArt.PLAYLIST, item.id)] = it }
                        Item(Ref(Ref.Kind.PLAYLIST, item.id), item.title, item.author?.name.orEmpty(), artId = WatchArt.id(WatchArt.PLAYLIST, item.id))
                    }
                    else -> null
                }
            }
            val artists = found.filterIsInstance<ArtistItem>().map { artist ->
                artist.radioEndpoint?.let { seenRadios[artist.id] = it }
                artist.thumbnail?.let { seenPictures[WatchArt.id(WatchArt.ARTIST, artist.id)] = it }
                Item(Ref(Ref.Kind.ARTIST, artist.id), artist.title, artId = WatchArt.id(WatchArt.ARTIST, artist.id))
            }
            return SearchResults(request.requestId, request.text, WatchRules.searchResults(songs, lists, artists))
        }
        val library = withContext(Dispatchers.IO) { callback.searchLibrary(text) }.map { it.toItem() }
        if (library.isEmpty()) return Failed(request.requestId, FailReason.NO_NETWORK)
        return SearchResults(request.requestId, request.text, WatchRules.searchResults(library, emptyList(), emptyList()))
    }

    // Starts.

    private suspend fun play(request: Play): Message {
        val start = WatchRules.start(request, System.currentTimeMillis())
        val id = request.ref.id
        when (request.ref.kind) {
            Ref.Kind.SONG -> {
                val song = seenSongs[id] ?: withContext(Dispatchers.IO) { database.song(id).first()?.toMediaMetadata() }
                when {
                    // A song only known by its id still starts its radio, from YouTube's answer.
                    song == null -> service.playQueue(YouTubeQueue(WatchEndpoint(videoId = id)), replace = true, isRadio = true,
                        origin = start.origin, originSlot = start.originSlot, tappedAt = start.tappedAt)
                    // A local file has no radio: it plays on its own, as the widget's do.
                    widgetPlaybackKind(song) == WidgetPlaybackKind.LOCAL -> service.playQueue(ListQueue(title = song.title, items = listOf(song)),
                        replace = true, origin = start.origin, originSlot = start.originSlot, tappedAt = start.tappedAt)
                    else -> service.playQueue(YouTubeQueue.radio(song), replace = true, isRadio = true,
                        origin = start.origin, originSlot = start.originSlot, tappedAt = start.tappedAt)
                }
            }
            Ref.Kind.ARTIST -> {
                val radio = seenRadios[id] ?: withContext(Dispatchers.IO) { YouTube.artist(id).getOrThrow().artist.radioEndpoint }
                    ?: return Failed(request.requestId, FailReason.NOT_FOUND)
                service.playQueue(YouTubeQueue(radio), replace = true, isRadio = true, origin = start.origin)
            }
            Ref.Kind.PLAYLIST, Ref.Kind.ALBUM, Ref.Kind.LIKED_SONGS -> {
                // A YouTube playlist only seen in a search plays from its own endpoint, as the
                // phone's menu plays it from Home or search, fetching the rest as it goes.
                val seen = seenPlaylists[id]
                if (request.ref.kind == Ref.Kind.PLAYLIST && seen != null && loaded[request.ref] == null && !isInLibrary(id)) {
                    val endpoint = (if (request.shuffle) seen.shuffleEndpoint else seen.playEndpoint) ?: seen.playEndpoint
                    if (endpoint != null) {
                        service.playQueue(YouTubeQueue(endpoint), replace = true, origin = start.origin)
                        return Done(request.requestId)
                    }
                }
                // A YouTube list plays the songs loaded as far as the row tapped, as the phone's own
                // playlist screen plays the songs it has; the library's are whole anyway.
                val rows = rows(request.ref, upTo = maxOf(request.startIndex + 1, dev.skye.intertune.wearlink.PAGE_SIZE))
                    ?: return Failed(request.requestId, FailReason.NOT_FOUND)
                if (rows.songs.isEmpty()) return Failed(request.requestId, FailReason.NOT_FOUND)
                val startIndex = WatchRules.startIndex(rows.songs.map { it.id }, request.startSongId, request.startIndex)
                val playlistId = when (request.ref.kind) {
                    Ref.Kind.PLAYLIST -> withContext(Dispatchers.IO) { database.playlist(id).first()?.playlist?.browseId } ?: seen?.id
                    Ref.Kind.ALBUM -> withContext(Dispatchers.IO) { database.albumWithOrderedSongs(id).first()?.album?.playlistId }
                    else -> null
                }
                if (request.shuffle) {
                    // The watch's Shuffle is the phone's Shuffle button: the whole list, starting
                    // wherever the shuffle puts it, and no pick.
                    service.playQueue(
                        ListQueue(
                            playlistId = playlistId,
                            title = rows.title,
                            items = rows.songs,
                            startShuffled = true,
                        ),
                        replace = true,
                        origin = start.origin,
                    )
                } else {
                    // A row tapped on the watch is a pick, as a row tapped on the phone is.
                    service.playQueue(
                        ListQueue(
                            playlistId = playlistId,
                            title = rows.title,
                            items = rows.songs,
                            startIndex = startIndex,
                            songPicked = true,
                        ),
                        replace = true,
                        origin = start.origin,
                    )
                }
            }
            else -> return Failed(request.requestId, FailReason.NOT_FOUND)
        }
        return Done(request.requestId)
    }

    private suspend fun isInLibrary(playlistId: String): Boolean = withContext(Dispatchers.IO) { database.playlist(playlistId).first() != null }

    /** A row of the queue, as the queue sheet's tap: checked against the song the watch showed there. */
    private fun jump(request: PlayQueueItem): Message {
        val player = service.player
        val count = player.mediaItemCount
        fun holds(index: Int) = request.songId.isEmpty() || player.getMediaItemAt(index).mediaId == request.songId
        val index = when {
            request.index in 0 until count && holds(request.index) -> request.index
            request.songId.isEmpty() -> return Failed(request.requestId, FailReason.NOT_FOUND)
            // The queue moved under the watch: the nearest row that holds the song.
            else -> (0 until count).filter { holds(it) }.minByOrNull { abs(it - request.index) }
                ?: return Failed(request.requestId, FailReason.NOT_FOUND)
        }
        service.userChoicePending = true
        player.seekToDefaultPosition(index)
        // As the queue sheet does: a player stopped by an error plays again from a tap.
        player.prepare()
        player.playWhenReady = true
        return Done(request.requestId)
    }

    private suspend fun art(request: GetArt): Message {
        val bytes = covers.cover(request.artId, request.sizePx, seenPictures[request.artId]) ?: return Failed(request.requestId, FailReason.NOT_FOUND)
        return Art(request.requestId, request.artId, WatchArt.limits(request.sizePx).first, bytes)
    }

    /** A song the watch was shown that the library may not hold, kept to play it and find its cover. */
    private fun seen(song: SongItem) {
        seenSongs[song.id] = song.toMediaMetadata()
        seenPictures[WatchArt.id(WatchArt.SONG, song.id)] = song.thumbnail
    }

    private fun Song.toItem() = Item(
        ref = Ref(Ref.Kind.SONG, song.id),
        title = song.title,
        artist = artists.joinToString { it.name },
        durationMs = song.duration.coerceAtLeast(0) * 1000L,
        artId = WatchArt.id(WatchArt.SONG, song.id),
    )

    private fun SongItem.toItem() = Item(
        ref = Ref(Ref.Kind.SONG, id),
        title = title,
        artist = artists.joinToString { it.name },
        durationMs = (duration ?: 0).coerceAtLeast(0) * 1000L,
        artId = WatchArt.id(WatchArt.SONG, id),
    )

    private companion object {
        const val TAG = "WatchLink"

        /** How long a like or a library change is waited for in the database before the answer goes. */
        const val TOGGLE_MS = 2_000L

        /** How long a service the watch woke is given to read its saved queues before a play. */
        const val QUEUES_MS = 5_000L
    }
}

/** A song as a row on the watch. */
internal fun MediaMetadata.toItem() = Item(
    ref = Ref(Ref.Kind.SONG, id),
    title = title,
    artist = artists.joinToString { it.name },
    durationMs = duration.coerceAtLeast(0) * 1000L,
    artId = WatchArt.id(WatchArt.SONG, id),
)
