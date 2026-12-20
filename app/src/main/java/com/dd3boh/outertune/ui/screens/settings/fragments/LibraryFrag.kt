package com.dd3boh.outertune.ui.screens.settings.fragments

import com.dd3boh.outertune.constants.HideVideoSongsKey
import com.dd3boh.outertune.constants.HideExplicitKey
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Explicit
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.EngineCopyLoadedKey
import com.dd3boh.outertune.engine.VisitLog
import androidx.compose.ui.platform.LocalContext
import java.io.File
import com.dd3boh.outertune.constants.InnerTubeCookieKey
import com.dd3boh.outertune.constants.PauseListenHistoryKey
import com.dd3boh.outertune.constants.PauseRemoteListenHistoryKey
import com.dd3boh.outertune.constants.PauseSearchHistoryKey
import com.dd3boh.outertune.constants.minPlaybackDurKey
import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.constants.QuickPicksSourceKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.orOffered
import com.dd3boh.outertune.playback.MusicService
import com.dd3boh.outertune.ui.component.EnumListPreference
import com.dd3boh.outertune.ui.component.ExplainButton
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.dialog.CounterDialog
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.zionhuang.innertube.utils.parseCookieString
import com.dd3boh.outertune.ui.screens.settings.SettingJumps
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget

@Composable
fun ColumnScope.ListenHistoryFrag() {
    val database = LocalDatabase.current
    val context = LocalContext.current

    val (pauseListenHistory, onPauseListenHistoryChange) = rememberPreference(
        key = PauseListenHistoryKey,
        defaultValue = false
    )
    val (pauseRemoteListenHistory, onPauseRemoteListenHistoryChange) = rememberPreference(
        key = PauseRemoteListenHistoryKey,
        defaultValue = false
    )

    val innerTubeCookie by rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) {
        "SAPISID" in parseCookieString(innerTubeCookie)
    }

    val (minPlaybackDur, onMinPlaybackDurChange) = rememberPreference(minPlaybackDurKey, defaultValue = 30)
    // Clearing the history clears what the engine learned, a loaded copy included.
    val (_, onCopyLoadedChange) = rememberPreference(EngineCopyLoadedKey, defaultValue = false)

    var showClearListenHistoryDialog by remember {
        mutableStateOf(false)
    }
    var showMinPlaybackDur by remember {
        mutableStateOf(false)
    }

    SwitchPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_PAUSE_HISTORY).settingRow(R.string.pause_listen_history),
        title = { Text(stringResource(R.string.pause_listen_history)) },
        icon = { Icon(Icons.Rounded.History, null) },
        checked = pauseListenHistory,
        onCheckedChange = onPauseListenHistoryChange
    )
    SwitchPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_PAUSE_REMOTE_HISTORY).settingRow(R.string.pause_remote_listen_history),
        title = { Text(stringResource(R.string.pause_remote_listen_history)) },
        icon = { Icon(Icons.Rounded.History, null) },
        checked = pauseRemoteListenHistory,
        onCheckedChange = onPauseRemoteListenHistoryChange,
        isEnabled = !pauseListenHistory && isLoggedIn
    )
    // Moved off Player and audio. Its own description says it decides how much of a song has to
    // play before the song counts, which is a rule about what goes into your history, not about
    // how the player behaves.
    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.min_playback_duration),
        title = { Text(stringResource(R.string.min_playback_duration)) },
        description = stringResource(R.string.min_playback_duration_short),
        icon = { Icon(Icons.Rounded.Sync, null) },
        onClick = { showMinPlaybackDur = true }
    )
    PreferenceEntry(
        modifier = Modifier.tourTarget(SettingJumps.CLEAR_LISTEN_HISTORY).settingRow(R.string.clear_listen_history),
        title = { Text(stringResource(R.string.clear_listen_history)) },
        icon = { Icon(Icons.Rounded.ClearAll, null) },
        onClick = { showClearListenHistoryDialog = true }
    )

    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */
    if (showMinPlaybackDur) {
        CounterDialog(
            title = stringResource(R.string.min_playback_duration),
            description = stringResource(R.string.min_playback_duration_description),
            initialValue = minPlaybackDur,
            upperBound = 100,
            lowerBound = 0,
            unitDisplay = "%",
            onDismiss = { showMinPlaybackDur = false },
            onConfirm = {
                showMinPlaybackDur = false
                onMinPlaybackDurChange(it)
            },
            onCancel = {
                showMinPlaybackDur = false
            }
        )
    }

    if (showClearListenHistoryDialog) {
        DefaultDialog(
            onDismiss = { showClearListenHistoryDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.clear_listen_history_confirm),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            },
            buttons = {
                TextButton(
                    onClick = { showClearListenHistoryDialog = false }
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showClearListenHistoryDialog = false
                        val visitDir = File(context.noBackupFilesDir, VisitLog.DIR)
                        database.query {
                            clearListenHistory()
                            // The visits to Home go with what Quick picks showed (engine/Visits.kt).
                            VisitLog.clear(visitDir)
                            // The episodes' places went with it (Unreleased.PODCASTS): the player's copy goes too, so
                            // none is written back or resumed from.
                            if (Unreleased.PODCASTS) MusicService.alive()?.episodes?.forget()
                        }
                        onCopyLoadedChange(false)
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }
}

@Composable
fun ColumnScope.SearchHistoryFrag() {
    val database = LocalDatabase.current

    val (pauseSearchHistory, onPauseSearchHistoryChange) = rememberPreference(
        key = PauseSearchHistoryKey,
        defaultValue = false
    )

    var showClearSearchHistoryDialog by remember {
        mutableStateOf(false)
    }

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.pause_search_history),
        title = { Text(stringResource(R.string.pause_search_history)) },
        icon = { Icon(Icons.AutoMirrored.Rounded.ManageSearch, null) },
        checked = pauseSearchHistory,
        onCheckedChange = onPauseSearchHistoryChange
    )
    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.clear_search_history),
        title = { Text(stringResource(R.string.clear_search_history)) },
        icon = { Icon(Icons.Rounded.ClearAll, null) },
        onClick = { showClearSearchHistoryDialog = true }
    )

    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */


    if (showClearSearchHistoryDialog) {
        DefaultDialog(
            onDismiss = { showClearSearchHistoryDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.clear_search_history_confirm),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            },
            buttons = {
                TextButton(
                    onClick = { showClearSearchHistoryDialog = false }
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showClearSearchHistoryDialog = false
                        database.query {
                            clearSearchHistory()
                        }
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }
}

/**
 * Who picks what the home screen suggests.
 *
 * This used to sit on the Interface screen next to the default-open-tab picker, which put a
 * decision about content in among decisions about layout. It is about where songs come from, so
 * it belongs with the rest of the content settings.
 */
@Composable
fun ColumnScope.QuickPicksSourceFrag() {
    val (quickPicksSource, onQuickPicksSourceChange) =
        rememberEnumPreference(QuickPicksSourceKey, defaultValue = QuickPicksSource.YOUTUBE)

    val quickPicksTitle = stringResource(R.string.quick_picks_source)
    EnumListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_QUICK_PICKS_SOURCE).settingRow(R.string.quick_picks_source),
        title = { Text(quickPicksTitle) },
        icon = { Icon(Icons.Rounded.AutoAwesome, null) },
        trailingContent = {
            // What the row is for and what each choice means, in three sentences. It used to be
            // two paragraphs, one of them standing under the row down to the card's edge.
            ExplainButton(
                title = quickPicksTitle,
                body = stringResource(if (Unreleased.ENGINE) R.string.quick_picks_source_description else R.string.quick_picks_source_description_basic),
            )
        },
        selectedValue = quickPicksSource.orOffered(),
        values = QuickPicksSource.offered(),
        onValueSelected = onQuickPicksSourceChange,
        valueText = {
            when (it) {
                QuickPicksSource.YOUTUBE -> stringResource(R.string.quick_picks_source_youtube)
                QuickPicksSource.LIBRARY -> stringResource(R.string.quick_picks_source_library)
                QuickPicksSource.ENGINE -> stringResource(R.string.quick_picks_source_engine)
                QuickPicksSource.COMPARE -> stringResource(R.string.quick_picks_source_compare)
                QuickPicksSource.OFF -> stringResource(R.string.quick_picks_source_off)
            }
        }
    )
}

/**
 * Two switches that keep explicit songs and music videos out of what YouTube offers: Home,
 * search, artist pages and what a radio adds (ContentFilter). Both off by default.
 */
@Composable
fun ColumnScope.ContentFiltersFrag() {
    val (hideExplicit, onHideExplicitChange) = rememberPreference(HideExplicitKey, defaultValue = false)
    val (hideVideoSongs, onHideVideoSongsChange) = rememberPreference(HideVideoSongsKey, defaultValue = false)

    // The two are one stop of the tour from What is new, whose bubble says to turn on the ones
    // you want: pointed at the first alone, the bubble sat over the other.
    Column(Modifier.fillMaxWidth().tourTarget(Tour.SETTING_CONTENT_FILTERS)) {
        SwitchPreference(
            modifier = Modifier.settingRow(R.string.hide_explicit),
            title = { Text(stringResource(R.string.hide_explicit)) },
            icon = { Icon(Icons.Rounded.Explicit, null) },
            checked = hideExplicit,
            onCheckedChange = onHideExplicitChange,
        )
        SwitchPreference(
            modifier = Modifier.settingRow(R.string.hide_video_songs),
            title = { Text(stringResource(R.string.hide_video_songs)) },
            description = stringResource(R.string.hide_video_songs_description),
            icon = { Icon(Icons.Rounded.OndemandVideo, null) },
            checked = hideVideoSongs,
            onCheckedChange = onHideVideoSongsChange
        )
    }
}
