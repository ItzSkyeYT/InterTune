/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.dd3boh.outertune.ui.component.RowPicturePanel
import com.dd3boh.outertune.ui.screens.settings.fragments.PinnedPicture
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.ManageHistory
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AdventurousnessKey
import com.dd3boh.outertune.constants.ContextChipKey
import com.dd3boh.outertune.constants.DefaultAdventurousness
import com.dd3boh.outertune.constants.DiscoverRowKey
import com.dd3boh.outertune.constants.FamiliarityKey
import com.dd3boh.outertune.constants.MixShareKey
import com.dd3boh.outertune.constants.LearnFromListeningKey
import com.dd3boh.outertune.constants.LocalFilesSimilarKey
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.constants.QuickPicksLeanKey
import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.constants.QuickPicksSourceKey
import com.dd3boh.outertune.constants.RankWithListeningKey
import com.dd3boh.outertune.constants.RestSongsISkipKey
import com.dd3boh.outertune.constants.RestsEverywhereKey
import com.dd3boh.outertune.constants.ShowReasonsKey
import com.dd3boh.outertune.constants.SimilarFromLastFmKey
import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.constants.SimilarSourceKey
import com.dd3boh.outertune.constants.TidyHomeRowsKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.screens.PlayedTogetherEnd
import com.dd3boh.outertune.ui.screens.playedTogetherLine
import com.dd3boh.outertune.ui.screens.playedTogetherTap
import com.dd3boh.outertune.ui.screens.rememberPlayedTogetherState
import androidx.compose.runtime.rememberCoroutineScope
import com.dd3boh.outertune.engine.ContextChip
import com.dd3boh.outertune.engine.LeanChoice
import com.dd3boh.outertune.engine.NewAuto
import com.dd3boh.outertune.engine.LeanLine
import com.dd3boh.outertune.engine.percentText
import com.dd3boh.outertune.engine.SimilarSources
import com.dd3boh.outertune.ui.component.ColumnWithContentPadding
import com.dd3boh.outertune.ui.component.EnumListPreference
import com.dd3boh.outertune.ui.component.ExplainButton
import com.dd3boh.outertune.ui.component.ExplainedGroupTitle
import com.dd3boh.outertune.ui.component.ExplainedPreference
import com.dd3boh.outertune.ui.component.ExplainedSwitchPreference
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.PreferenceGroupTitle
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.screens.leanOptionName
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import com.dd3boh.outertune.utils.lastFmSimilarReachable
import com.dd3boh.outertune.utils.LocalMatchWork
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.RecommendationsViewModel
import java.util.Locale
import kotlin.math.roundToInt
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget

/**
 * The recommendation settings people change: Home's rows, the engine's own controls, and what it
 * learns from. The numbers and the data buttons are one step further in, under How it's doing
 * and Your data, so the switches are not buried among statistics.
 *
 * Shown in the open rather than hidden behind a developer flag, because a recommendation that
 * cannot explain itself is not one anybody should be asked to trust.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecommendationsSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: RecommendationsViewModel = hiltViewModel(),
) {
    val (tidyHomeRows, onTidyHomeRowsChange) = rememberPreference(TidyHomeRowsKey, defaultValue = true)
    val (rankWithListening, onRankWithListeningChange) = rememberPreference(RankWithListeningKey, defaultValue = true)
    val (showReasons, onShowReasonsChange) = rememberPreference(ShowReasonsKey, defaultValue = true)
    val (adventurousness, onAdventurousnessChange) = rememberPreference(AdventurousnessKey, defaultValue = DefaultAdventurousness)
    val (discoverRow, onDiscoverRowChange) = rememberPreference(DiscoverRowKey, defaultValue = true)
    val (familiarity, onFamiliarityChange) = rememberPreference(FamiliarityKey, defaultValue = 25)
    // Kept by name and read as Home reads it; unset, or a name this version does not know, is Auto.
    val (leanName, onLeanNameChange) = rememberPreference(QuickPicksLeanKey, defaultValue = "")
    val lean = LeanChoice.selected(leanName)
    // Auto under the 0.14 engine (Unreleased.NEW_ENGINE, NewAuto): the mix is learned, so the slider
    // nudges it, Familiarity has nothing left to set, and the picture shows the learned split.
    val (learnedShare, _) = rememberPreference(MixShareKey, defaultValue = -1f)
    val newAuto = NewAuto.applies(lean, Unreleased.NEW_ENGINE)
    val share = learnedShare.takeIf { it >= 0f }?.toDouble()
    val (quickPicksSource, _) = rememberEnumPreference(QuickPicksSourceKey, defaultValue = QuickPicksSource.YOUTUBE)
    val (chip, _) = rememberPreference(ContextChipKey, defaultValue = ContextChip.AUTO)
    val activeExclusions by viewModel.activeExclusions.collectAsState(initial = 0)
    val (learnFromListening, onLearnFromListeningChange) = rememberPreference(LearnFromListeningKey, defaultValue = true)
    val (restSongsISkip, onRestSongsISkipChange) = rememberPreference(RestSongsISkipKey, defaultValue = false)
    val (restsEverywhere, onRestsEverywhereChange) = rememberPreference(RestsEverywhereKey, defaultValue = false)
    val context = LocalContext.current
    // Unset, the old Last.fm switch decides, as it does everywhere else; see SimilarSources.stored.
    val similarDefault = remember { SimilarSources.stored(null, context.dataStore[SimilarFromLastFmKey]) }
    val (similarSource, onSimilarSourceChange) = rememberEnumPreference(SimilarSourceKey, similarDefault)
    // Similar songs for your files (Unreleased.NEW_ENGINE, LocalMatchWork), shown while local media is on.
    val (localFilesSimilar, _) = rememberPreference(LocalFilesSimilarKey, defaultValue = LocalMatchWork.DEFAULT_ON)
    val (localMedia, _) = rememberPreference(LocalLibraryEnableKey, defaultValue = true)
    val sourceMix by viewModel.sourceMix.collectAsState(initial = null)

    ColumnWithContentPadding(
        modifier = Modifier.fillMaxHeight(),
        columnModifier = Modifier.padding(horizontal = 16.dp)
    ) {
        PreferenceGroupTitle(title = stringResource(R.string.recommendations_home_title))
        ExplainedSwitchPreference(
            modifier = Modifier.tourTarget(SettingJumps.TIDY_HOME_ROWS).settingRow(R.string.tidy_home_rows),
            title = stringResource(R.string.tidy_home_rows),
            explanation = stringResource(R.string.tidy_home_rows_info),
            description = stringResource(R.string.tidy_home_rows_description),
            checked = tidyHomeRows,
            onCheckedChange = onTidyHomeRowsChange,
        )
        ExplainedSwitchPreference(
            modifier = Modifier.tourTarget(SettingJumps.RANK_WITH_LISTENING).settingRow(R.string.rank_with_listening),
            title = stringResource(R.string.rank_with_listening),
            explanation = stringResource(R.string.rank_with_listening_info),
            description = stringResource(R.string.rank_with_listening_description),
            checked = rankWithListening,
            onCheckedChange = onRankWithListeningChange,
        )
        // Built by the engine, so held back with it.
        if (Unreleased.ENGINE) {
            ExplainedSwitchPreference(
                modifier = Modifier.settingRow(R.string.discover_something_new),
                title = stringResource(R.string.discover_something_new),
                explanation = stringResource(R.string.discover_row_info),
                checked = discoverRow,
                onCheckedChange = onDiscoverRowChange,
            )
        }
        Spacer(Modifier.height(16.dp))

        // Held back for 0.11 with the row they steer: see Unreleased. What stays visible without
        // them is the log and its ledger, under How it's doing, which is the part a listener is
        // owed either way.
        if (Unreleased.ENGINE) {
            // The engine's own controls. Choosing it is done where the source is chosen, under Content.
            ExplainedGroupTitle(
                title = stringResource(R.string.recommendations_engine_title),
                explanation = stringResource(R.string.recommendations_engine_title_info),
            )
            // The row as these settings leave it, twenty tiles in the colours of its five kinds of
            // card, at the head of the controls that share it out and held in view while any of
            // them is on screen: a tile turns as a slider is dragged, which is what the slider does.
            val rowFoot = remember { mutableFloatStateOf(Float.MAX_VALUE) }
            if (Unreleased.EXPLAIN_PICTURES) {
                PinnedPicture(foot = { rowFoot.floatValue }, held = true, ground = MaterialTheme.colorScheme.surface) {
                    RowPicturePanel(
                        if (newAuto) LeanChoice.learnedMix(share, adventurousness, chip)
                        else LeanChoice.mix(lean, adventurousness / 100.0, familiarity / 100.0, chip)
                    )
                }
            }
            // First in the group: it decides what most of the row is, and the sliders below
            // share out what it leaves. The line under the choice says what it does as things
            // stand, since another source or a chip can each leave it waiting.
            val leanTitle = stringResource(R.string.quick_picks_lean)
            val leanInfo = stringResource(R.string.quick_picks_lean_info)
            val leanLine = remember(lean, quickPicksSource, chip, adventurousness) {
                LeanChoice.line(lean, quickPicksSource, chip, adventurousness / 100.0)
            }
            Column(Modifier.onGloballyPositioned { rowFoot.floatValue = it.positionInWindow().y + it.size.height }) {
                EnumListPreference(
                    modifier = Modifier.tourTarget(Tour.SETTING_QUICK_PICKS_LEAN).settingRow(R.string.quick_picks_lean),
                    title = { Text(leanTitle) },
                    icon = null,
                    trailingContent = { ExplainButton(leanTitle, leanInfo) },
                    content = leanLine?.let { line -> @Composable { MeaningLine(leanLineText(line)) } },
                    selectedValue = lean,
                    values = LeanChoice.options,
                    valueText = { stringResource(leanOptionName(it)) },
                    onValueSelected = { onLeanNameChange(LeanChoice.stored(it)) },
                )
                ExplainedSwitchPreference(
                    modifier = Modifier.settingRow(R.string.show_reasons),
                    title = stringResource(R.string.show_reasons),
                    explanation = stringResource(R.string.show_reasons_info),
                    description = stringResource(R.string.show_reasons_description),
                    checked = showReasons,
                    onCheckedChange = onShowReasonsChange,
                )
                // No "i" on the two sliders: the line under each counts the cards as it is dragged.
                PreferenceEntry(
                    modifier = Modifier.tourTarget(Tour.SETTING_ADVENTUROUSNESS).settingRow(R.string.adventurousness),
                    title = { Text(stringResource(if (newAuto) R.string.new_auto_new_songs else R.string.adventurousness)) },
                    description = when {
                        newAuto -> stringResource(R.string.new_auto_new_songs_description, LeanChoice.learnedNewCards(share, adventurousness))
                        else -> stringResource(
                            R.string.adventurousness_description,
                            LeanChoice.newCards(lean, adventurousness / 100.0, familiarity / 100.0, chip),
                        )
                    },
                    onClick = null,
                )
                Slider(
                    value = adventurousness.toFloat(),
                    onValueChange = { onAdventurousnessChange(it.toInt()) },
                    valueRange = 0f..100f,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                // Under the new Auto the familiar cards are whatever the new ones leave: nothing to set.
                if (!newAuto) {
                    PreferenceEntry(
                        modifier = Modifier.tourTarget(SettingJumps.FAMILIARITY).settingRow(R.string.familiarity),
                        title = { Text(stringResource(R.string.familiarity)) },
                        description = stringResource(R.string.familiarity_description, LeanChoice.againCards(lean, adventurousness / 100.0, familiarity / 100.0, chip)),
                        onClick = null,
                    )
                    Slider(
                        value = familiarity.toFloat(),
                        onValueChange = { onFamiliarityChange(it.toInt()) },
                        valueRange = 0f..60f,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            // Needs the Last.fm key built into the app, and the days before 1 December 2026, when
            // Last.fm's similar songs start to need Last.fm Pro (LastFmEnd). A build without a key,
            // a copy not signed with the release key, or any build from that day has nothing to ask
            // with, so the choice is not shown rather than shown doing nothing, and the app acts as
            // YouTube only. ListenBrainz in Last.fm's place (Unreleased.LB_SIMILAR) needs no key and
            // no date, and the choice and its words are its own.
            val listenBrainz = Unreleased.LB_SIMILAR
            if (listenBrainz || lastFmSimilarReachable()) {
                val similarTitle = stringResource(R.string.similar_source)
                val similarInfo = stringResource(if (listenBrainz) R.string.similar_source_listenbrainz_info else R.string.similar_source_info)
                EnumListPreference(
                    modifier = Modifier.tourTarget(SettingJumps.SIMILAR_SOURCE).settingRow(R.string.similar_source),
                    title = { Text(similarTitle) },
                    icon = null,
                    trailingContent = { ExplainButton(similarTitle, similarInfo) },
                    selectedValue = similarSource,
                    valueText = {
                        when (it) {
                            SimilarSource.BOTH -> stringResource(R.string.similar_source_both)
                            SimilarSource.YOUTUBE -> stringResource(R.string.similar_source_youtube)
                            SimilarSource.LASTFM -> stringResource(if (listenBrainz) R.string.similar_source_listenbrainz else R.string.similar_source_lastfm)
                        }
                    },
                    onValueSelected = onSimilarSourceChange,
                )
                // What Both has learned so far, beside the choice it follows from. Only with Both:
                // with one source nothing is shared, so there is no split to show.
                if (SimilarSources.showsSplit(similarSource, hasKey = true, engineOn = Unreleased.ENGINE)) {
                    val mix = sourceMix
                    StatEntry(
                        title = stringResource(R.string.similar_mix),
                        numbers = if (mix == null || !mix.compared) {
                            stringResource(R.string.similar_mix_none)
                        } else {
                            val lastFm = (mix.share * 100).roundToInt()
                            listOf(
                                stringResource(if (listenBrainz) R.string.similar_mix_share_listenbrainz else R.string.similar_mix_share, percentText(lastFm, Locale.getDefault()), percentText(100 - lastFm, Locale.getDefault())),
                                stringResource(if (listenBrainz) R.string.similar_mix_listenbrainz_line else R.string.similar_mix_lastfm_line, mix.lastFm.per100, mix.lastFm.cards.roundToInt()),
                                stringResource(R.string.similar_mix_youtube_line, mix.youTube.per100, mix.youTube.cards.roundToInt()),
                                pluralStringResource(R.plurals.similar_mix_days, mix.days, mix.days),
                            ).joinToString("\n")
                        },
                        meaning = stringResource(R.string.similar_mix_meaning),
                    )
                }
            }
            // The 0.14 engine's local part: each file looked up on YouTube Music once by its title and artist, so it has
            // similar songs as a streamed song does. Beside where they come from, since it says what is sent.
            if (Unreleased.NEW_ENGINE && localMedia) {
                ExplainedSwitchPreference(
                    modifier = Modifier.settingRow(R.string.local_files_similar),
                    title = stringResource(R.string.local_files_similar),
                    explanation = stringResource(R.string.local_files_similar_info),
                    description = stringResource(R.string.local_files_similar_description),
                    checked = localFilesSimilar,
                    onCheckedChange = { viewModel.setLocalFilesSimilar(it) },
                )
            }
            // The played-together lists (Unreleased.PLAYED_TOGETHER): got, waited for, removed here, beside where similar
            // songs come from, since it is one more of them (PlayedTogetherViews).
            if (Unreleased.PLAYED_TOGETHER && Unreleased.NEW_ENGINE) {
                val together = rememberPlayedTogetherState()
                val togetherScope = rememberCoroutineScope()
                val togetherTitle = stringResource(R.string.played_together)
                PreferenceEntry(
                    modifier = Modifier.settingRow(R.string.played_together),
                    title = { Text(togetherTitle) },
                    description = playedTogetherLine(together),
                    icon = { Icon(Icons.Rounded.Hub, null) },
                    trailingContent = { PlayedTogetherEnd(together, togetherTitle) },
                    onClick = { playedTogetherTap(context, togetherScope, together) },
                )
            }
            Spacer(Modifier.height(16.dp))

            // What it learns from, and what it is told to leave out.
            PreferenceGroupTitle(title = stringResource(R.string.recommendations_learning_title))
            ExplainedSwitchPreference(
                modifier = Modifier.tourTarget(Tour.SETTING_LEARN_FROM_LISTENING).settingRow(R.string.learn_from_listening),
                title = stringResource(R.string.learn_from_listening),
                explanation = stringResource(R.string.learn_from_listening_info),
                description = stringResource(R.string.learn_from_listening_description),
                checked = learnFromListening,
                onCheckedChange = onLearnFromListeningChange,
            )
            ExplainedSwitchPreference(
                modifier = Modifier.settingRow(R.string.rest_songs_i_skip),
                title = stringResource(R.string.rest_songs_i_skip),
                explanation = stringResource(R.string.rest_songs_i_skip_info),
                description = stringResource(R.string.rest_songs_i_skip_description),
                checked = restSongsISkip,
                onCheckedChange = onRestSongsISkipChange,
            )
            // Only means anything while rests are written, so it is only shown then.
            if (restSongsISkip) {
                SwitchPreference(
                    modifier = Modifier.settingRow(R.string.rests_everywhere),
                    title = { Text(stringResource(R.string.rests_everywhere)) },
                    description = stringResource(R.string.rests_everywhere_description),
                    checked = restsEverywhere,
                    onCheckedChange = onRestsEverywhereChange,
                )
            }
            ExplainedPreference(
                modifier = Modifier.tourTarget(Tour.SETTING_EXCLUSIONS).settingRow(R.string.exclusions),
                title = stringResource(R.string.exclusions),
                explanation = stringResource(R.string.exclusions_info),
                description = stringResource(R.string.exclusions_count, activeExclusions),
                onClick = { navController.toSettings("settings/recommendations/exclusions") },
            )
            Spacer(Modifier.height(16.dp))
        }

        // The two pages behind this one: the numbers, and the buttons that change what it keeps.
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            ExplainedPreference(
                modifier = Modifier.settingRow(R.string.recommendations_doing_title),
                title = stringResource(R.string.recommendations_doing_title),
                explanation = stringResource(R.string.recommendations_doing_info),
                description = stringResource(R.string.recommendations_doing_description),
                icon = { Icon(Icons.Rounded.Insights, null) },
                onClick = { navController.toSettings("settings/recommendations/doing") },
            )
            if (Unreleased.ENGINE) {
                PreferenceEntry(
                    modifier = Modifier.settingRow(R.string.recommendations_data_title),
                    title = { Text(stringResource(R.string.recommendations_data_title)) },
                    description = stringResource(R.string.recommendations_data_description),
                    icon = { Icon(Icons.Rounded.ManageHistory, null) },
                    onClick = { navController.toSettings("settings/recommendations/data") },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    FloatingTopBar(title = stringResource(R.string.recommendations), navController = navController)
}

/** The line under Quick picks leans toward, in words. */
@Composable
private fun leanLineText(line: LeanLine): String = when (line) {
    is LeanLine.SetAside -> stringResource(leanLineString(line), stringResource(contextChipName(line.chip)))
    is LeanLine.Leading -> stringResource(leanLineString(line), line.cards)
    is LeanLine.TryBoth -> stringResource(leanLineString(line), line.cards, line.first)
    LeanLine.NotSource -> stringResource(leanLineString(line))
}

/** Which sentence the line under Quick picks leans toward is. */
internal fun leanLineString(line: LeanLine): Int = when (line) {
    LeanLine.NotSource -> R.string.quick_picks_lean_not_source
    is LeanLine.SetAside -> R.string.quick_picks_lean_set_aside_chip
    is LeanLine.Leading -> R.string.quick_picks_lean_description
    is LeanLine.TryBoth -> R.string.quick_picks_lean_description_compare
}

/** A chip above Quick picks by the name it carries there. */
internal fun contextChipName(chip: Int): Int = when (chip) {
    ContextChip.DISCOVER -> R.string.chip_discover
    ContextChip.FAVOURITES -> R.string.chip_favourites
    ContextChip.FOCUS -> R.string.chip_focus
    ContextChip.CHILL -> R.string.chip_chill
    ContextChip.PARTY -> R.string.chip_party
    else -> R.string.chip_auto
}
