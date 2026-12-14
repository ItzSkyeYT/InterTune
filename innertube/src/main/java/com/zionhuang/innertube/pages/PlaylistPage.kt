package com.zionhuang.innertube.pages

import com.zionhuang.innertube.models.Album
import com.zionhuang.innertube.models.MusicResponsiveHeaderRenderer
import com.zionhuang.innertube.models.MusicResponsiveListItemRenderer
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.utils.parseTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class PlaylistPage(
    val playlist: PlaylistItem,
    val songs: List<SongItem>,
    val songsContinuation: String?,
    val continuation: String?,
) {
    /** Play, Shuffle and Radio as a playlist page's header gives them: null where it gives none. */
    data class HeaderEndpoints(
        val play: WatchEndpoint?,
        val shuffle: WatchEndpoint?,
        val radio: WatchEndpoint?,
    )

    companion object {
        fun fromMusicResponsiveListItemRenderer(renderer: MusicResponsiveListItemRenderer): SongItem? {
            return SongItem(
                id = renderer.playlistItemData?.videoId ?: return null,
                title = renderer.flexColumns.firstOrNull()
                    ?.musicResponsiveListItemFlexColumnRenderer?.text
                    ?.runs?.firstOrNull()?.text ?: return null,
                artists = PageHelper.artistsIn(renderer.flexColumns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs).orEmpty(),
                album = renderer.flexColumns.getOrNull(2)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.let {
                    Album(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId ?: return@let null
                    )
                },
                duration = renderer.fixedColumns?.firstOrNull()?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.text?.parseTime(),
                thumbnail = renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl() ?: return null,
                explicit = renderer.badges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null,
                endpoint = renderer.overlay?.musicItemThumbnailOverlayRenderer?.content?.musicPlayButtonRenderer?.playNavigationEndpoint?.watchEndpoint,
                setVideoId = renderer.playlistItemData.playlistSetVideoId ?: return null
            )
        }

        /**
         * Play, Shuffle and Radio from a playlist page's header, wherever its buttons put them.
         *
         * They were read by place: Play from the second button, Shuffle and Radio from a menu as the third, as the
         * header's older form has them (Save, Play, the menu). YouTube now gives about half of its visitors a newer
         * one, on every kind of playlist page (9 Dec 2026, signed out: 11 of 20 new visitors, asking for a user's
         * playlist, one of YouTube Music's own and a chart): Play, Shuffle as a switch, Save, then a menu holding
         * Radio alone. Read by place that gives none of the three, and the page showed no Play and no Shuffle (that
         * user's playlist, on a phone signed in the same day). In that header Play and Shuffle do not hold their
         * endpoints either: Play names a command entity in the answer's [frameworkUpdates] by its key, and the
         * Shuffle switch names one that, switched on, gives Play its shuffled command. Both are followed here; the
         * older header reads as it always did.
         */
        fun headerEndpoints(
            buttons: List<MusicResponsiveHeaderRenderer.Button>?,
            frameworkUpdates: JsonElement?,
        ): HeaderEndpoints {
            val all = buttons.orEmpty()
            val menuItems = all.flatMap { it.menuRenderer?.items.orEmpty() }
            fun fromMenu(iconType: String): WatchEndpoint? = menuItems.firstNotNullOfOrNull { item ->
                item.menuNavigationItemRenderer?.takeIf { it.icon.iconType == iconType }
                    ?.navigationEndpoint?.let { it.watchPlaylistEndpoint ?: it.watchEndpoint }
            }
            val commands = commandsIn(frameworkUpdates)
            val playKey = all.firstNotNullOfOrNull { it.musicPlayButtonRenderer?.onTapCommandEntityKey }

            val play = all.firstNotNullOfOrNull { it.musicPlayButtonRenderer?.playNavigationEndpoint?.anyWatchEndpoint }
                ?: playKey?.let { endpointIn(commands[it]) }

            val shuffle = fromMenu("MUSIC_SHUFFLE") ?: all
                .mapNotNull { it.toggleButtonRenderer }
                .filter { it.defaultIcon?.iconType == "MUSIC_SHUFFLE" }
                .flatMap { it.defaultServiceEndpoint?.commandExecutorCommand?.commands.orEmpty() }
                .mapNotNull { it.executeEntityCommand?.commandEntityKey }
                .firstNotNullOfOrNull { key ->
                    // What switching it on does: give Play another command, the shuffled one.
                    val given = commandsIn(commands[key]?.get("entityUpdateCommand"))
                    endpointIn(playKey?.let { given[it] }) ?: given.values.firstNotNullOfOrNull { endpointIn(it) }
                }

            return HeaderEndpoints(play = play, shuffle = shuffle, radio = fromMenu("MIX"))
        }

        private val endpointJson = Json { ignoreUnknownKeys = true }

        /**
         * The command entities in [holder]'s entityBatchUpdate (the answer's frameworkUpdates, or an
         * entityUpdateCommand inside one of them), by their keys. Anything else there is passed over.
         */
        private fun commandsIn(holder: JsonElement?): Map<String, JsonObject> {
            val batch = (holder as? JsonObject)?.get("entityBatchUpdate") as? JsonObject
            val mutations = batch?.get("mutations") as? JsonArray ?: return emptyMap()
            return buildMap<String, JsonObject> {
                for (element in mutations) {
                    val mutation = element as? JsonObject ?: continue
                    val entity = (mutation["payload"] as? JsonObject)?.get("commandEntity") as? JsonObject ?: continue
                    val key = ((mutation["entityKey"] ?: entity["key"]) as? JsonPrimitive)?.contentOrNull ?: continue
                    val command = entity["command"] as? JsonObject ?: continue
                    if (key !in this) put(key, command)
                }
            }
        }

        /** The watch endpoint a command entity's command holds: what that button plays. */
        private fun endpointIn(command: JsonObject?): WatchEndpoint? {
            val endpoint = command?.get("watchEndpoint") ?: command?.get("watchPlaylistEndpoint") ?: return null
            return try {
                endpointJson.decodeFromJsonElement(WatchEndpoint.serializer(), endpoint)
            } catch (e: IllegalArgumentException) {
                // kotlinx.serialization's errors are IllegalArgumentExceptions: an endpoint of a shape the model
                // does not read is no endpoint, never a page that fails.
                null
            }
        }
    }
}
