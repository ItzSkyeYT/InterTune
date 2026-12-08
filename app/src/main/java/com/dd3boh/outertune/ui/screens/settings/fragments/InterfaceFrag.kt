package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.material3.Slider
import kotlin.math.roundToInt
import com.dd3boh.outertune.utils.ContentLocale
import com.dd3boh.outertune.utils.AppLanguage
import androidx.compose.material.icons.rounded.Translate
import android.content.ContextWrapper
import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.SwipeDown
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ContentCountryKey
import com.dd3boh.outertune.constants.ContentLanguageKey
import com.dd3boh.outertune.constants.CountryCodeToName
import com.dd3boh.outertune.constants.DEFAULT_ENABLED_FILTERS
import com.dd3boh.outertune.constants.DEFAULT_ENABLED_TABS
import com.dd3boh.outertune.constants.DefaultOpenTabKey
import com.dd3boh.outertune.constants.EnabledFiltersKey
import com.dd3boh.outertune.constants.EnabledTabsKey
import com.dd3boh.outertune.constants.LanguageCodeToName
import com.dd3boh.outertune.constants.ListItemHeight
import com.dd3boh.outertune.constants.SYSTEM_DEFAULT
import com.dd3boh.outertune.constants.ShareLinkKindKey
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.constants.SwipeToSkipKey
import com.dd3boh.outertune.constants.SwipeToDismissPlayerKey
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.VibrationKey
import com.dd3boh.outertune.extensions.move
import com.dd3boh.outertune.ui.component.EnumListPreference
import com.dd3boh.outertune.ui.component.FeltHaptics
import com.dd3boh.outertune.ui.component.Haptics
import com.dd3boh.outertune.ui.component.ListPreference
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.component.Vibration
import com.dd3boh.outertune.ui.dialog.ActionPromptDialog
import com.dd3boh.outertune.ui.dialog.InfoLabel
import com.dd3boh.outertune.ui.screens.Screens
import com.dd3boh.outertune.ui.screens.Screens.LibraryFilter
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.utils.OpenLinks
import com.dd3boh.outertune.utils.ShareLinkKind
import com.dd3boh.outertune.utils.ShareLinks
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.zionhuang.innertube.YouTube
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import com.dd3boh.outertune.ui.screens.settings.settingRow

@Composable
fun ColumnScope.TabArrangementFrag() {
    val (enabledTabs, onEnabledTabsChange) = rememberPreference(EnabledTabsKey, defaultValue = DEFAULT_ENABLED_TABS)
    val (enabledFilters, onEnabledFiltersChange) = rememberPreference(
        EnabledFiltersKey,
        defaultValue = DEFAULT_ENABLED_FILTERS
    )
    val (defaultOpenTab, onDefaultOpenTabChange) = rememberPreference(DefaultOpenTabKey, defaultValue = "home")

    var dragInfo by remember {
        mutableStateOf<Pair<Int, Int>?>(null)
    }

    /**
     * ---------------------------
     * Configurable tabs
     * ---------------------------
     */

    var showTabArrangement by rememberSaveable {
        mutableStateOf(false)
    }
    val mutableTabs = remember { mutableStateListOf<Pair<Screens, Boolean>>() }
    val lazyTabsListState = rememberLazyListState()
    val reorderableState = rememberReorderableLazyListState(
        lazyListState = lazyTabsListState,
        scrollThresholdPadding = WindowInsets.systemBars.add(
            WindowInsets(
                top = ListItemHeight,
                bottom = ListItemHeight
            )
        ).asPaddingValues()
    ) { from, to ->
        val currentDragInfo = dragInfo
        dragInfo = if (currentDragInfo == null) {
            from.index to to.index
        } else {
            currentDragInfo.first to to.index
        }
        mutableTabs.move(from.index, to.index)
    }

    fun updateTabs() {
        mutableTabs.apply {
            clear()

            val enabled = Screens.getScreens(enabledTabs)
            addAll(enabled.map { it to true })
            addAll(
                Screens.getAllScreens().filterNot { it in enabled }.map { it to false }
            )
        }
    }

    LaunchedEffect(showTabArrangement, enabledTabs) {
        updateTabs()
    }


    /**
     * ---------------------------
     * Configurable filters
     * ---------------------------
     */


    var showFilterArrangement by rememberSaveable {
        mutableStateOf(false)
    }
    val mutableFilters = remember { mutableStateListOf<Pair<LibraryFilter, Boolean>>() }
    val lazyFiltersListState = rememberLazyListState()
    val filtersReorderableState = rememberReorderableLazyListState(
        lazyListState = lazyFiltersListState,
        scrollThresholdPadding = WindowInsets.systemBars.add(
            WindowInsets(
                top = ListItemHeight,
                bottom = ListItemHeight
            )
        ).asPaddingValues()
    ) { from, to ->
        val currentDragInfo = dragInfo
        dragInfo = if (currentDragInfo == null) {
            from.index to to.index
        } else {
            currentDragInfo.first to to.index
        }
        mutableFilters.move(from.index, to.index)
    }

    fun updateFilters() {
        mutableFilters.apply {
            clear()

            val enabled = Screens.getFilters(enabledFilters)
            addAll(enabled.map { it to true })
            addAll(
                LibraryFilter.entries.filterNot { it in enabled }.map { it to false }
                    // Podcasts is not arranged here yet: its chip is there whenever podcasts are.
                    .filterNot { it.first == LibraryFilter.ALL || it.first == LibraryFilter.PODCASTS })
        }
    }

    LaunchedEffect(showFilterArrangement, enabledFilters) {
        updateFilters()
    }


    PreferenceEntry(
        modifier = Modifier.tourTarget(Tour.SETTING_TAB_ARRANGEMENT).settingRow(R.string.tab_arrangement),
        title = { Text(stringResource(R.string.tab_arrangement)) },
        icon = { Icon(Icons.Rounded.Reorder, null) },
        onClick = {
            showTabArrangement = true
        }
    )
    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.filter_arrangement),
        title = { Text(stringResource(R.string.filter_arrangement)) },
        icon = { Icon(Icons.Rounded.Reorder, null) },
        onClick = {
            showFilterArrangement = true
        }
    )


    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */


    if (showTabArrangement) {
        ActionPromptDialog(
            title = stringResource(R.string.tab_arrangement),
            onDismiss = { showTabArrangement = false },
            onConfirm = {
                var encoded = Screens.encodeScreens(mutableTabs.filter { it.second }.map { it.first })

                // reset defaultOpenTab if it got disabled
                if (Screens.getScreens(encoded).find { it.route == defaultOpenTab } == null)
                    onDefaultOpenTabChange(Screens.Home.route)

                // home is required
                if (!encoded.contains('H')) {
                    encoded += "H"
                }

                onEnabledTabsChange(encoded)
                showTabArrangement = false
            },
            onReset = {
                onEnabledTabsChange(DEFAULT_ENABLED_TABS)
                updateTabs()
            },
            onCancel = {
                showTabArrangement = false
            }
        ) {
            // tabs list
            LazyColumn(
                state = lazyTabsListState,
                // Gives way to the note under it when the dialog is short, as on a phone on its
                // side at a large font: the list scrolls and the note stays in view.
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(vertical = 12.dp)
                    .border(
                        2.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        RoundedCornerShape(ThumbnailCornerRadius)
                    )
            ) {
                itemsIndexed(
                    items = mutableTabs,
                    key = { _, item -> item.hashCode() }
                ) { index, tab ->
                    ReorderableItem(
                        state = reorderableState,
                        key = tab.hashCode()
                    ) {
                        fun onChecked() {
                            mutableTabs[mutableTabs.indexOf(tab)] = tab.copy(second = !tab.second)
                        }

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
                                .fillMaxWidth()
                                .clickable { onChecked() }
                        ) {
                            Row(
                                modifier = Modifier
                                    .background(if (tab.second) MaterialTheme.colorScheme.primary else Color.Transparent)
                            ) {
                                Row(
                                    Modifier
                                        .padding(start = 8.dp)
                                        .background(MaterialTheme.colorScheme.surface)
                                ) {
                                    Text(
                                        text = stringResource(tab.first.titleId),
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = null,
                                modifier = Modifier.draggableHandle()
                            )
                        }
                    }
                }
            }

            InfoLabel(stringResource(R.string.tab_arrangement_home_required))
        }
    }

    if (showFilterArrangement) {
        ActionPromptDialog(
            title = stringResource(R.string.filter_arrangement),
            onDismiss = { showFilterArrangement = false },
            onConfirm = {
                val encoded = Screens.encodeFilters(mutableFilters.filter { it.second }.map { it.first })

                onEnabledFiltersChange(encoded)
                showFilterArrangement = false
            },
            onReset = {
                onEnabledFiltersChange(DEFAULT_ENABLED_FILTERS)
                updateFilters()
            },
            onCancel = {
                showFilterArrangement = false
            }
        ) {
            // tabs list
            LazyColumn(
                state = lazyFiltersListState,
                // Gives way to the note under it when the dialog is short, as on a phone on its
                // side at a large font: the list scrolls and the note stays in view.
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(vertical = 12.dp)
                    .border(
                        2.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        RoundedCornerShape(ThumbnailCornerRadius)
                    )
            ) {
                itemsIndexed(
                    items = mutableFilters,
                    key = { _, item -> item.hashCode() }
                ) { index, filter ->
                    ReorderableItem(
                        state = filtersReorderableState,
                        key = filter.hashCode()
                    ) {
                        fun onChecked() {
                            mutableFilters[mutableFilters.indexOf(filter)] = filter.copy(second = !filter.second)
                        }

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
                                .fillMaxWidth()
                                .clickable { onChecked() }
                        ) {
                            Row(
                                modifier = Modifier
                                    .background(if (filter.second) MaterialTheme.colorScheme.primary else Color.Transparent)
                            ) {
                                Row(
                                    Modifier
                                        .padding(start = 8.dp)
                                        .background(MaterialTheme.colorScheme.surface)
                                ) {
                                    Text(
                                        text = when (filter.first) {
                                            LibraryFilter.ALBUMS -> stringResource(R.string.albums)
                                            LibraryFilter.ARTISTS -> stringResource(R.string.artists)
                                            LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
                                            LibraryFilter.SONGS -> stringResource(R.string.songs)
                                            LibraryFilter.FOLDERS -> stringResource(R.string.folders)
                                            LibraryFilter.CACHED -> stringResource(R.string.filter_cached)
                                            else -> {
                                                // TODO: Do we even need this?
                                                stringResource(R.string.tab_arrangement_disable_tip)
                                            }
                                        },
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = null,
                                modifier = Modifier.draggableHandle()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ColumnScope.TabExtrasFrag() {
    val enabledTabs by rememberPreference(EnabledTabsKey, defaultValue = DEFAULT_ENABLED_TABS)
    val (defaultOpenTab, onDefaultOpenTabChange) = rememberPreference(DefaultOpenTabKey, defaultValue = "home")

    ListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_DEFAULT_TAB).settingRow(R.string.default_open_tab),
        title = { Text(stringResource(R.string.default_open_tab)) },
        icon = { Icon(Icons.Rounded.Tab, null) },
        selectedValue = Screens.getAllScreens().find { it.route == defaultOpenTab } ?: Screens.Home,
        onValueSelected = { screen ->
            onDefaultOpenTabChange(screen.route)
        },
        values = Screens.getAllScreens().filter { Screens.getScreens(enabledTabs).contains(it) },
        valueText = { stringResource(it.titleId) }
    )
}

@Composable
fun ColumnScope.SwipeGesturesFrag() {
    val (swipeToSkip, onSwipeToSkipChange) = rememberPreference(SwipeToSkipKey, defaultValue = false)
    val (swipe2Queue, onSwipe2QueueChange) = rememberPreference(SwipeToQueueKey, defaultValue = true)
    val (swipeToDismissPlayer, onSwipeToDismissPlayerChange) =
        rememberPreference(SwipeToDismissPlayerKey, defaultValue = true)

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.swipe2Queue),
        title = { Text(stringResource(R.string.swipe2Queue)) },
        icon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null) },
        checked = swipe2Queue,
        onCheckedChange = onSwipe2QueueChange
    )
    SwitchPreference(
        modifier = Modifier.settingRow(R.string.swipe_to_skip_title),
        title = { Text(stringResource(R.string.swipe_to_skip_title)) },
        icon = { Icon(Icons.Rounded.Swipe, null) },
        checked = swipeToSkip,
        onCheckedChange = onSwipeToSkipChange
    )
    SwitchPreference(
        modifier = Modifier.settingRow(R.string.swipe_to_dismiss_player),
        title = { Text(stringResource(R.string.swipe_to_dismiss_player)) },
        description = stringResource(R.string.swipe_to_dismiss_player_description),
        icon = { Icon(Icons.Rounded.SwipeDown, null) },
        checked = swipeToDismissPlayer,
        onCheckedChange = onSwipeToDismissPlayerChange
    )
}

/**
 * "Vibration" (Unreleased.HAPTICS_FEEL, Haptics), how the app's haptics feel: a slider of six places, Off and then five
 * steps, from faint to Strong (Ti-Die and Niko, #testers 24 Nov 2026: a five-step slider instead of none, light, strong).
 * Step 2 is Light (on the preview line the app's own feel, softer than Strong) and step 5 what Strong was, so nobody's
 * old choice is lost. Dragging it plays one buzz
 * of each place as it is reached, so the choice is felt as it is made: play and pause's firm click, nothing for Off.
 */
@Composable
fun ColumnScope.VibrationFrag() {
    val (saved, onVibrationChange) = rememberEnumPreference(VibrationKey, defaultValue = Vibration.DEFAULT)
    // What the slider shows at once; the setting itself is written a moment later.
    var vibration by remember { mutableStateOf(saved) }
    val haptic = LocalHapticFeedback.current
    // Light's buzz is Compose's own: the window's (FeltHaptics) still holds the choice before as the new one is picked.
    val platform = (haptic as? FeltHaptics)?.platform ?: haptic

    PreferenceEntry(
        modifier = Modifier.tourTarget(Tour.SETTING_VIBRATION).settingRow(R.string.vibration),
        title = { Text(stringResource(R.string.vibration)) },
        description = if (vibration == Vibration.OFF) stringResource(R.string.vibration_off)
        else stringResource(R.string.vibration_step, vibration.step),
        icon = { Icon(Icons.Rounded.Vibration, null) },
        onClick = null,
    )
    Slider(
        value = vibration.step.toFloat(),
        onValueChange = { value ->
            val picked = Vibration.ofStep(value.roundToInt())
            if (picked != vibration) {
                vibration = picked
                onVibrationChange(picked)
                Haptics.sample(picked, platform)
            }
        },
        valueRange = 0f..Vibration.STRONG.step.toFloat(),
        steps = Vibration.STRONG.step - 1,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(R.string.vibration_off), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.vibration_strong), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * "App language": the language of the app's own words, where the two rows under it are the
 * language and country YouTube Music answers in. System default, then every language the app
 * is translated into, each in its own words, "Partly translated" under those still mostly in English
 * (AppLanguage.PARTLY). A pick switches the whole app at once (AppLanguage):
 * the screen stays, the music goes on. The value is read from where the platform keeps it each
 * time the screen is made, so it agrees with Android's own App languages page.
 */
@Composable
fun ColumnScope.AppLanguageFrag() {
    val context = LocalContext.current
    var choice by remember { mutableStateOf(AppLanguage.current(context)) }
    val choices = remember {
        listOf(SYSTEM_DEFAULT) + AppLanguage.TAGS.sortedBy { AppLanguage.nameOf(it).lowercase() }
    }

    ListPreference(
        modifier = Modifier.settingRow(R.string.app_language),
        title = { Text(stringResource(R.string.app_language)) },
        icon = { Icon(Icons.Rounded.Translate, null) },
        selectedValue = choice,
        values = choices,
        valueText = {
            if (it == SYSTEM_DEFAULT) stringResource(R.string.system_default) else AppLanguage.nameOf(it)
        },
        // Under a language most of whose words are still English, a short note says so (his pick of 19 Nov 2026).
        valueDescription = { if (AppLanguage.partly(it)) stringResource(R.string.app_language_partly) else "" },
        onValueSelected = { picked ->
            var holder = context
            while (holder !is Activity && holder is ContextWrapper) holder = holder.baseContext
            (holder as? Activity)?.let { activity ->
                choice = picked
                AppLanguage.set(activity, picked)
            }
        }
    )
}

/**
 * "YouTube Music language" and "YouTube Music country": what YouTube answers in (the titles of the
 * rows on Home, song and artist names, the charts). Not the app's own words, which "App language"
 * above them sets: the labels say so, because the old "Default content language" was taken for the
 * app's language and left a Dutch phone half Dutch. Left on System default they follow the app
 * ([ContentLocale]).
 */
@Composable
fun ColumnScope.LocalizationFrag() {
    val context = LocalContext.current
    val (contentLanguage, onContentLanguageChange) = rememberPreference(
        key = ContentLanguageKey,
        defaultValue = "system"
    )
    val (contentCountry, onContentCountryChange) = rememberPreference(key = ContentCountryKey, defaultValue = "system")

    ListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_CONTENT_LANGUAGE).settingRow(R.string.youtube_language),
        title = { Text(stringResource(R.string.youtube_language)) },
        icon = { Icon(Icons.Rounded.Language, null) },
        selectedValue = contentLanguage,
        values = listOf(SYSTEM_DEFAULT) + LanguageCodeToName.keys.toList(),
        valueText = {
            LanguageCodeToName.getOrElse(it) {
                stringResource(R.string.system_default)
            }
        },
        onValueSelected = { newValue ->
            // Worked out from the pick itself: the stored value is written a moment later.
            ContentLocale.use(YouTube.locale.copy(
                hl = ContentLocale.of(newValue, null, ContentLocale.appLocale(context), ContentLocale.phoneLocale(context)).hl
            ))

            onContentLanguageChange(newValue)
        }
    )
    ListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_CONTENT_COUNTRY).settingRow(R.string.youtube_country),
        title = { Text(stringResource(R.string.youtube_country)) },
        icon = { Icon(Icons.Rounded.LocationOn, null) },
        selectedValue = contentCountry,
        values = listOf(SYSTEM_DEFAULT) + CountryCodeToName.keys.toList(),
        valueText = {
            CountryCodeToName.getOrElse(it) {
                stringResource(R.string.system_default)
            }
        },
        onValueSelected = { newValue ->
            ContentLocale.use(YouTube.locale.copy(
                gl = ContentLocale.of(null, newValue, ContentLocale.appLocale(context), ContentLocale.phoneLocale(context)).gl
            ))

            onContentCountryChange(newValue)
        }
    )
}

/**
 * "Links you share": what Share sends for a song or an album. It starts with nothing chosen, and
 * the first share asks (rememberShareLink); the pick made there or here is the setting from then
 * on. So the list holds the two kinds alone, and until a pick none of them is ticked and the row
 * says nothing is chosen yet.
 */
@Composable
fun ColumnScope.ShareLinksFrag() {
    val (kind, onKindChange) = rememberEnumPreference(ShareLinkKindKey, defaultValue = ShareLinks.START)

    EnumListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_SHARE_LINKS).settingRow(R.string.share_link_kind_title),
        title = { Text(stringResource(R.string.share_link_kind_title)) },
        icon = { Icon(Icons.Rounded.Share, null) },
        selectedValue = kind,
        onValueSelected = onKindChange,
        values = ShareLinks.CHOICES,
        valueText = {
            when (it) {
                ShareLinkKind.YOUTUBE_MUSIC -> stringResource(R.string.share_link_youtube_music)
                ShareLinkKind.PAGE -> stringResource(R.string.share_link_page)
                ShareLinkKind.ASK -> stringResource(R.string.share_link_not_chosen)
            }
        }
    )
}

/**
 * "Open links in InterTune": whether this install takes the YouTube Music and intertune.app links
 * tapped in other apps (OpenLinks). Off, they go to whatever else can open them, such as a Preview
 * installed beside the release. The row reads the system's own state each time the screen is
 * drawn or comes back to the front and writes it without restarting the app, so it holds no
 * setting of ours that could say otherwise.
 *
 * Android has a switch of its own for this, "Open supported links" under Settings > Apps > this
 * app > Open by default. It can only be read from here: when it is off no link opens in the app
 * and the row says so, shown off and out of reach, with the way to Android's page just under it.
 */
@Composable
fun ColumnScope.OpenLinksFrag() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(OpenLinks.isOn(context)) }
    var androidAllows by remember { mutableStateOf(OpenLinks.androidAllows(context)) }
    // Back from Android's own page, its switch may have moved.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                on = OpenLinks.isOn(context)
                androidAllows = OpenLinks.androidAllows(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.open_links_title),
        title = { Text(stringResource(R.string.open_links_title, stringResource(R.string.app_name))) },
        description = stringResource(if (androidAllows) R.string.open_links_description else R.string.open_links_android_off),
        icon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
        isEnabled = androidAllows,
        checked = OpenLinks.opens(on, androidAllows),
        onCheckedChange = { on = OpenLinks.set(context, it) },
    )
    // Under the words, where the description starts: the row's icon and its gaps, less the button's own
    // padding. Kept close to the row it belongs to: the row's own bottom padding already stands above it.
    Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 16.dp)) {
        TextButton(
            onClick = { OpenLinks.openAndroidSettings(context) },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier.heightIn(min = 32.dp).offset(y = (-10).dp),
        ) {
            Text(stringResource(R.string.open_links_android_settings))
        }
    }
}
