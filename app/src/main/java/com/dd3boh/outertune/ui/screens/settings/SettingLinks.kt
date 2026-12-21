/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import android.content.ClipData
import android.os.Build
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.ui.screens.settings.fragments.isBackgroundPage
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.utils.AddressBook
import com.dd3boh.outertune.utils.Toaster
import com.dd3boh.outertune.utils.YouTubeLink
import java.net.URI

/** Where a setting's link leads: the setting, or Settings' top page for an id this build doesn't have. */
sealed interface SettingLinkTarget {
    data class Setting(val entry: SettingEntry) : SettingLinkTarget
    data object TopPage : SettingLinkTarget
}

/**
 * A link to one setting (Unreleased.SETTING_LINKS, his ask of 9 Dec 2026). Pasted in an answer on Discord or GitHub in
 * place of "go to Settings > Look and feel > Arrange filters", it opens the app on that setting's screen, the row
 * brought into view and lit as a search result is.
 *
 * Two forms. The one to share is a web address on the share page's site, <share page>settings/<id>, today
 * intertune.app/s/settings/arrange-filters: chats and issue trackers make it tappable, the debug app's manifest takes it,
 * and a phone without the app opens the site. The app's own, intertune://settings/<id>, reaches MainActivity whatever
 * "Open links in InterTune" says, for the site's button; a chat shows it as plain text. Both are read where the address
 * book says the share page is and where it was (AddressBook.sharePages), so a move of the site keeps old links working.
 *
 * Each setting is known in links by an id of its own ([IDS]), so a link written today still opens it after its words
 * change. An id this build doesn't have, a setting of a later version, one this build hides or a typo, opens Settings'
 * top page. The plan, with the site's part, is experiments/features/setting-links/DESIGN.md.
 */
object SettingLinks {
    /** The folder of the links under the share page, and the host of the app's own form. */
    private const val FOLDER = "settings"

    /**
     * Each setting's id in links, by the title of its row as SETTINGS_INDEX writes it, in the index's order. Made on
     * 9 Dec 2026 from the English titles of the day, shortened where a title was long or said nothing outside its
     * screen ("Clear", "Folder", "Room"). An id is never changed after that: not when the words change, not when the
     * row moves to another screen or gets another string. A new setting gets a new id, and the id of one that goes is
     * not given to another. SettingLinksTest holds every entry of the index to one id of its own.
     */
    val IDS: Map<Int, String> = mapOf(
        R.string.login to "login",
        R.string.youtube_channel to "youtube-channel",
        R.string.action_logout to "log-out",
        R.string.token_hidden to "token",
        R.string.use_login_for_browse to "login-for-browsing",
        R.string.lastfm_connect to "lastfm",
        R.string.lastfm_scrobble to "lastfm-scrobble",
        R.string.lastfm_history_through_listenbrainz to "lastfm-history",
        R.string.listenbrainz_connect to "listenbrainz",
        R.string.listenbrainz_scrobble to "listenbrainz-scrobble",
        R.string.listenbrainz_bring_plays to "listenbrainz-history",
        R.string.discord_show to "discord-presence",
        R.string.discord_way_app to "discord-app",
        R.string.discord_way_account to "discord-account",
        R.string.discord_sign_in to "discord-sign-in",
        R.string.discord_hide_paused to "discord-hide-paused",
        R.string.discord_let_ask to "discord-requests",
        R.string.discord_let_ask_guests to "discord-guests",
        R.string.scanner_manual_btn to "sync-now",
        R.string.sync_mode to "sync-mode",
        R.string.sync_conflict_title to "sync-conflicts",
        R.string.quick_picks_source to "quick-picks-source",
        R.string.share_link_kind_title to "links-you-share",
        R.string.open_links_title to "open-links",
        R.string.hide_explicit to "hide-explicit",
        R.string.hide_video_songs to "hide-music-videos",
        R.string.ai_filter to "ai-music",
        R.string.ai_filter_see_list to "ai-music-list",
        R.string.blocked_artists to "blocked-artists",
        R.string.app_language to "app-language",
        R.string.youtube_language to "youtube-language",
        R.string.youtube_country to "youtube-country",
        R.string.show_liked_and_downloaded_playlist to "liked-and-downloaded-playlists",
        R.string.flat_subfolders_title to "flatten-subfolders",
        R.string.local_library_enable_title to "local-media",
        R.string.auto_scanner_title to "scan-automatically",
        R.string.scan_paths_title to "scan-locations",
        R.string.scanner_sensitivity_title to "scanner-sensitivity",
        R.string.scanner_strict_file_name_title to "strict-file-names",
        R.string.scanner_strict_file_paths_title to "match-file-paths",
        R.string.scanner_type_title to "metadata-extractor",
        R.string.tag_names_split to "split-artists-at",
        R.string.tag_names_keep to "never-split",
        R.string.animations_title to "animations",
        R.string.back_animations to "back-animations",
        R.string.enable_dynamic_theme to "dynamic-theme",
        R.string.high_contrast to "high-contrast",
        R.string.dark_theme to "dark-theme",
        R.string.pure_black to "pure-black",
        R.string.player_background_style to "player-background",
        R.string.player_background_default to "background-follow-theme",
        R.string.player_background_gradient to "background-gradient",
        R.string.player_background_blur to "background-blur",
        R.string.player_background_living to "living-blur",
        R.string.player_living_colours to "living-blur-colours",
        R.string.living_tune_strength to "living-blur-strength",
        R.string.living_tune_smoothing to "living-blur-smoothing",
        R.string.player_liquid_glass to "liquid-glass",
        R.string.glass_plain to "without-glass",
        R.string.player_glass_intensity to "glass-intensity",
        R.string.player_hide_status_bar to "hide-status-bar",
        R.string.player_buttons_style to "player-buttons",
        R.string.player_pins to "pinned-buttons",
        R.string.queue_button to "queue-button",
        R.string.queue_back_closes_player to "queue-back-closes-player",
        R.string.output_pill to "output-button",
        R.string.media_control_buttons to "media-control-buttons",
        R.string.android_auto to "android-auto",
        R.string.tab_arrangement to "arrange-tabs",
        R.string.filter_arrangement to "arrange-filters",
        R.string.default_open_tab to "default-tab",
        R.string.slim_navbar_title to "slim-navbar",
        R.string.tablet_ui_title to "tablet-ui",
        R.string.menu_choices_title to "three-dot-menus",
        R.string.swipe2Queue to "swipe-to-queue",
        R.string.swipe_to_skip_title to "swipe-to-skip",
        R.string.swipe_to_dismiss_player to "swipe-mini-player-away",
        R.string.vibration to "vibration",
        R.string.widget_label to "now-playing-widget",
        R.string.recognise to "whats-playing-widget",
        R.string.auto_load_more to "auto-load-more",
        R.string.seek_increment to "seek-increment",
        R.string.audio_quality to "audio-quality",
        R.string.battery_use to "battery-use",
        R.string.battery_follow_phone to "follow-battery-saver",
        R.string.adaptive_queue to "keep-radios-up-to-date",
        R.string.smart_shuffle to "smart-shuffle",
        R.string.transition_fade to "fade-between-tracks",
        R.string.transition_fade_length to "fade-length",
        R.string.crossfade to "crossfade",
        R.string.crossfade_length to "crossfade-length",
        R.string.spatial_audio to "spatial-audio",
        R.string.head_tracking to "head-tracking",
        R.string.head_tracking_response to "head-tracking-response",
        R.string.head_tracking_3d to "head-tracking-tilt",
        R.string.head_tracking_lead to "head-tracking-lead",
        R.string.head_tracking_calibrate to "head-tracking-calibrate",
        R.string.proximity_volume to "quieter-as-you-walk-away",
        R.string.audio_normalization to "audio-normalization",
        R.string.skip_silence to "skip-silence",
        R.string.varispeed to "varispeed",
        R.string.loudness_repair to "fix-song-volumes",
        R.string.equalizer to "equalizer",
        R.string.auto_skip_next_on_error to "skip-on-error",
        R.string.stop_music_on_task_clear to "stop-on-task-clear",
        R.string.share_audio_focus to "play-with-other-apps",
        R.string.resume_on_bluetooth to "bluetooth-resume",
        R.string.sleep_timer_fade to "sleep-timer-fade",
        R.string.sleep_schedule to "sleep-schedule",
        R.string.sleep_schedule_start to "sleep-schedule-start",
        R.string.sleep_schedule_length to "sleep-schedule-length",
        R.string.persistent_queue to "persistent-queue",
        R.string.resume_on_launch to "play-on-open",
        R.string.max_queues_title to "max-queues",
        R.string.playback_auth_mode to "use-account-to-play",
        R.string.stage_width to "stage-width",
        R.string.spatial_strength to "spatial-strength",
        R.string.spatial_room to "spatial-room",
        R.string.spatial_bass to "spatial-bass",
        R.string.spatial_ambience to "spatial-ambience",
        R.string.audio_decoder_preference to "audio-decoder",
        R.string.keep_alive_title to "keep-running",
        R.string.equalizer_headphones to "equalizer-headphones",
        R.string.recognise_keep_listening to "keep-listening",
        R.string.recognise_pause_title to "pause-while-listening",
        R.string.recognise_auto_add to "add-matches-to-playlist",
        R.string.recognise_keep_awake to "screen-on-while-listening",
        R.string.recognise_listen_seconds to "how-long-to-listen",
        R.string.recognise_clear_history to "clear-recognition-history",
        R.string.lyrics_sources to "lyrics-sources",
        R.string.enable_lrclib to "lrclib",
        R.string.enable_kugou to "kugou",
        R.string.lyrics_prefer_local to "prefer-local-lyrics",
        R.string.lyrics_multiline_title to "multiline-lyrics",
        R.string.lyrics_text_position to "lyrics-position",
        R.string.lyrics_font_Size to "lyrics-font-size",
        R.string.lyrics_latin_title to "lyrics-latin-letters",
        R.string.lyrics_translate to "lyrics-translation",
        R.string.lyrics_translate_provider to "lyrics-translation-provider",
        R.string.lyrics_translate_to to "lyrics-translation-language",
        R.string.lyrics_synced_clickable to "clickable-lyrics",
        R.string.lyrics_auto_scroll to "lyrics-follow-song",
        R.string.lyrics_karaoke_title to "word-by-word-lyrics",
        R.string.lyrics_karaoke_hz_title to "karaoke-update-speed",
        R.string.together_everyone_controls to "everyone-controls",
        R.string.together_name_setting to "name-in-rooms",
        R.string.together_profile_setting to "room-profile",
        R.string.together_keep_in_history to "rooms-in-history",
        R.string.together_tour_entry to "how-rooms-work",
        R.string.download_on_wifi_only_title to "download-on-wifi-only",
        R.string.download_quality to "download-quality",
        R.string.like_autodownload to "download-liked-songs",
        R.string.liked_autodownload_backfill_title to "download-all-liked-now",
        R.string.liked_download_sync to "remove-download-with-like",
        R.string.dl_simple_where_title to "where-downloads-go",
        R.string.dl_main_path_title to "download-folder",
        R.string.download_format to "download-format",
        R.string.download_bitrate to "download-bitrate",
        R.string.clear_all_downloads to "clear-all-downloads",
        R.string.dl_extra_path_title to "extra-import-locations",
        R.string.dl_rescan_title to "rescan-downloads",
        R.string.dl_migrate_title to "move-downloads",
        R.string.song_cache_max_size to "song-cache-size",
        R.string.clear_song_cache to "clear-song-cache",
        R.string.image_cache_max_size to "artwork-cache-size",
        R.string.clear_image_cache to "clear-image-cache",
        R.string.action_backup to "backup",
        R.string.action_restore to "restore",
        R.string.metrolist_import to "import-from-metrolist",
        R.string.auto_backup to "auto-backup",
        R.string.auto_backup_folder to "auto-backup-folder",
        R.string.auto_backup_interval to "auto-backup-interval",
        R.string.auto_backup_keep to "auto-backup-keep",
        R.string.auto_backup_now to "back-up-now",
        R.string.export_playlists_m3u to "export-m3u",
        R.string.import_library_title to "import-from-another-app",
        R.string.pause_listen_history to "pause-listen-history",
        R.string.pause_remote_listen_history to "pause-youtube-history",
        R.string.min_playback_duration to "min-playback-duration",
        R.string.clear_listen_history to "clear-listen-history",
        R.string.pause_search_history to "pause-search-history",
        R.string.clear_search_history to "clear-search-history",
        R.string.polls_enabled to "questions",
        R.string.news_enabled to "news",
        R.string.polls_forget to "ask-me-again",
        R.string.usage_count_enabled to "count-this-install",
        R.string.usage_count_forget to "new-count-name",
        R.string.settings_count_enabled to "weekly-settings-count",
        R.string.settings_count_see to "see-whats-sent",
        R.string.privacy_page_title to "what-leaves-your-phone",
        R.string.enable_proxy to "proxy",
        R.string.proxy_type to "proxy-type",
        R.string.proxy_url to "proxy-url",
        R.string.proxy_restart_title to "proxy-restart",
        R.string.update_check to "updates",
        R.string.update_auto to "auto-update",
        R.string.background_check_interval to "background-check",
        R.string.check_for_update to "check-for-updates",
        R.string.update_installed_version to "installed-version",
        R.string.tidy_home_rows to "tidy-home-rows",
        R.string.rank_with_listening to "rank-with-listening",
        R.string.discover_something_new to "discover-something-new",
        R.string.quick_picks_lean to "quick-picks-lean",
        R.string.show_reasons to "show-reasons",
        R.string.adventurousness to "adventurousness",
        R.string.familiarity to "familiarity",
        R.string.similar_source to "similar-songs-from",
        R.string.local_files_similar to "similar-for-your-files",
        R.string.learn_from_listening to "learn-from-listening",
        R.string.rest_songs_i_skip to "rest-skipped-songs",
        R.string.rests_everywhere to "rests-everywhere",
        R.string.exclusions to "exclusions",
        R.string.recommendations_doing_title to "how-its-doing",
        R.string.recommendations_data_title to "recommendations-data",
        R.string.shadow_comparison to "compare-in-background",
        R.string.engine_developer to "engine-developer",
        R.string.forget_last_session to "forget-last-session",
        R.string.forget_today to "forget-today",
        R.string.recommendations_reset_weights to "reset-learning",
        R.string.recommendations_rebuild_weights to "rebuild-learning",
        R.string.export_engine_data to "save-engine-copy",
        R.string.import_engine_data to "load-engine-copy",
        R.string.flush_image_cache_title to "clear-cached-artwork",
        R.string.dev_settings_title to "developer-settings",
        R.string.attribution_title to "attribution",
        R.string.oss_licenses_title to "licenses",
        R.string.privacy to "privacy",
        R.string.walkthrough_start to "show-me-around",
        R.string.welcome_back_entry to "whats-new",
        R.string.tour_closer_entry to "settings-tour",
        R.string.help_bug_report_action to "report-a-problem",
        R.string.help_support_forum to "help-and-support",
        R.string.help_discord to "discord",
        R.string.help_translate to "translate",
        R.string.support_title to "support-intertune",
        R.string.help_contact_email_inquiries to "other-questions",
    )

    private val titleOf: Map<String, Int> by lazy { IDS.entries.associate { (title, id) -> id to title } }

    /** The link to share for the row titled [title], on [sharePage]; null for a row with no id. */
    fun link(@StringRes title: Int, sharePage: String = AddressBook.current.share): String? =
        IDS[title]?.let { "$sharePage$FOLDER/$it" }

    /**
     * The id in [text] when it is a setting's link, or when the first such link in it is (one shared with words before
     * it); empty for the folder with no id after it; null when it is no setting's link. The id is read in lower case.
     */
    fun idIn(text: String, sharePages: List<String> = AddressBook.sharePages): String? =
        (sequenceOf(text.trim()) + YouTubeLink.addressesIn(text)).firstNotNullOfOrNull { idOf(it, sharePages) }

    private fun idOf(address: String, sharePages: List<String>): String? {
        val uri = runCatching { URI(address) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val path = segments(uri)
        val after = when (uri.scheme?.lowercase()) {
            YouTubeLink.OWN_SCHEME -> path.takeIf { host == FOLDER }
            "https", "http" -> sharePages.firstNotNullOfOrNull { page -> underFolder(page, host, path) }
            else -> null
        } ?: return null
        return after.firstOrNull()?.lowercase().orEmpty()
    }

    /** What follows the links' folder of [page] in [path], on [host] with or without www.; null when it isn't under it. */
    private fun underFolder(page: String, host: String, path: List<String>): List<String>? {
        val uri = runCatching { URI(page) }.getOrNull() ?: return null
        val site = uri.host?.lowercase() ?: return null
        if (host != site && host != "www.$site") return null
        val folder = segments(uri) + FOLDER
        return if (path.size >= folder.size && path.subList(0, folder.size) == folder) path.drop(folder.size) else null
    }

    private fun segments(uri: URI) = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }

    /** The setting [id] names when this build has it on a screen ([SettingEntry.there]); null otherwise. */
    fun entryFor(id: String, entries: List<SettingEntry> = SETTINGS_INDEX): SettingEntry? {
        val title = titleOf[id] ?: return null
        return entries.firstOrNull { it.title == title && it.there }
    }

    /** Where [link] leads when it is a setting's link ([idIn], [entryFor]); null when it is none. */
    fun target(
        link: String,
        sharePages: List<String> = AddressBook.sharePages,
        entries: List<SettingEntry> = SETTINGS_INDEX,
    ): SettingLinkTarget? {
        val id = idIn(link, sharePages) ?: return null
        return entryFor(id, entries)?.let { SettingLinkTarget.Setting(it) } ?: SettingLinkTarget.TopPage
    }

    /**
     * Opens [target] over whatever is open, so that Back returns there as from any link: the setting's screen, its row
     * brought into view and lit as a search result is (SettingJump.show), the fold it is in opened on the way; or
     * Settings' top page. A screen this build's navigation doesn't have is never asked for: the link comes from outside,
     * and the app closes on a route it doesn't know.
     */
    fun open(target: SettingLinkTarget, navController: NavController) {
        val entry = (target as? SettingLinkTarget.Setting)?.entry
        // The background page's settings are no screen of the navigation: the jump opens the page (SettingJumpHost).
        if (entry != null && (isBackgroundPage(entry.route) || navController.graph.findNode(entry.route) != null)) {
            SettingJump.show(entry.jump())
        } else if (navController.currentDestination?.route != Tour.ROUTE_SETTINGS) {
            navController.navigate(Tour.ROUTE_SETTINGS)
        }
    }
}

/**
 * A long press on the row titled [title] copies its link (SettingLinks.link), for an answer on Discord or GitHub. The
 * press is watched before the row's own handling (Initial), and only once it has lasted a long press does it take the
 * rest of the touch, so that the row's tap does not also switch or open it on the way up. A tap, a scroll and a drag
 * of what is inside the row are theirs as before. Rows with no id are left alone.
 */
@Composable
internal fun Modifier.copiesSettingLink(@StringRes title: Int): Modifier {
    if (SettingLinks.IDS[title] == null) return this
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val haptics = LocalHapticFeedback.current
    return pointerInput(title, context, clipboard, haptics) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Lifted, scrolled or taken by what is inside the row before the long press: not ours.
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation(PointerEventPass.Initial)
                true
            }
            if (ended != null) return@awaitEachGesture
            val link = SettingLinks.link(title) ?: return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            clipboard.nativeClipboard.setPrimaryClip(ClipData.newPlainText(context.getString(title), link))
            // From Android 13 the system shows what was copied by itself.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toaster.show(context, R.string.copied, Toast.LENGTH_SHORT)
            // The rest of the touch is the long press's: the row's own tap is cancelled.
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
