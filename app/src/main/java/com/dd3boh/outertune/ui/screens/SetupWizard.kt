/*
 * Copyright (C) 2025 O​u​t​er​Tu​ne Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.navOptions
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AutomaticScannerKey
import com.dd3boh.outertune.constants.DEFAULT_ENABLED_FILTERS
import com.dd3boh.outertune.constants.DEFAULT_ENABLED_TABS
import com.dd3boh.outertune.constants.DownloadPathKey
import com.dd3boh.outertune.constants.EnabledFiltersKey
import com.dd3boh.outertune.constants.EnabledTabsKey
import com.dd3boh.outertune.constants.InnerTubeCookieKey
import com.dd3boh.outertune.constants.LibraryFilterKey
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.constants.YtmSyncKey
import com.dd3boh.outertune.constants.MaxSongCacheSizeKey
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.utils.AddressBook
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.viewmodels.BackupRestoreViewModel
import com.dd3boh.outertune.constants.OOBE_VERSION
import com.dd3boh.outertune.constants.OobeStatusKey
import com.dd3boh.outertune.constants.applyNewInstallDefaults
import com.dd3boh.outertune.constants.markFirstSetup
import com.dd3boh.outertune.constants.ScanPathsKey
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.ui.component.ListPreference
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.PreferenceGroupTitle
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.component.button.IconLabelButton
import com.dd3boh.outertune.ui.component.floatingGlass
import com.dd3boh.outertune.ui.dialog.ActionPromptDialog
import com.dd3boh.outertune.ui.dialog.InfoLabel
import com.dd3boh.outertune.ui.screens.Screens.LibraryFilter
import com.dd3boh.outertune.ui.screens.settings.fragments.AccountFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.LocalScannerFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.LocalizationFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.MetrolistImportDialogs
import com.dd3boh.outertune.ui.screens.settings.fragments.ThemeAppFrag
import com.dd3boh.outertune.ui.screens.settings.fragments.ThemePlayerFrag
import com.dd3boh.outertune.ui.utils.GlassSpec
import com.dd3boh.outertune.ui.utils.LocalAppBackdrop
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.LocalGlassStill
import com.dd3boh.outertune.ui.utils.rememberGlassSpec
import com.dd3boh.outertune.ui.utils.rememberHeaderBeside
import com.dd3boh.outertune.utils.dlCoroutine
import com.dd3boh.outertune.utils.formatFileSize
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.utils.scanners.FolderNesting
import com.dd3boh.outertune.utils.scanners.stringFromUriList
import com.dd3boh.outertune.utils.scanners.uriListFromString
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.zionhuang.innertube.utils.parseCookieString
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupWizard(
    navController: NavController,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // "I have a backup" used to navigate to a screen that was nothing but these two rows. That
    // screen is now a group part way down Storage and downloads, so the link landed you on
    // Downloads with a scroll ahead of you. Restoring is one file picker, so just open it.
    val backupRestoreViewModel: BackupRestoreViewModel = hiltViewModel()
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) backupRestoreViewModel.restore(uri)
    }
    // A Metrolist backup picked here is said to be one, with Import from Metrolist offered for that same file.
    MetrolistImportDialogs(backupRestoreViewModel, restore = { backupRestoreViewModel.restore(it) })
    // Restoring runs in the background (BackupRestoreViewModel.restore) and takes a while on a
    // real library, and this button is setup's only way in to it. So it shows its own spinner and
    // stays disabled until the restore is over, instead of looking idle next to Skip.
    val restoringFromSetup by backupRestoreViewModel.restoreInProgress.collectAsState()
    val layoutDirection = LocalLayoutDirection.current
    val uriHandler = LocalUriHandler.current

    // Glass for the back and forward buttons. The wizard is inside the nav host, so it can never
    // read the app backdrop (see TopBarGlass.kt). Instead the page records a backdrop of its own,
    // and the buttons, which sit in the bottom bar outside that recording, read it. Recorded over
    // the scaffold's colour, as the app backdrop is over the page's, so the blur has something
    // between the cards. Only whether glass is on is read here: the intensity is read by the
    // buttons alone, so dragging the slider recomposes them rather than the whole wizard.
    val glassOn = LocalAppBackdrop.current != null
    val pageColor = rememberUpdatedState(MaterialTheme.colorScheme.background)
    val pageBackdrop = rememberLayerBackdrop(
        onDraw = remember {
            val draw: ContentDrawScope.() -> Unit = {
                drawRect(pageColor.value)
                drawContent()
            }
            draw
        }
    )

    var oobeStatus by rememberPreference(OobeStatusKey, defaultValue = 0)

    // Whether this is a new install is settled now, while the page number is still missing on one,
    // not as setup finishes. See markFirstSetup.
    LaunchedEffect(Unit) {
        context.dataStore.edit { markFirstSetup(it) }
    }

    // Leaving setup writes a preference and then navigates. The setter behind oobeStatus is fire
    // and forget, so doing both in one breath is a race: MainActivity can re-read the old value
    // while the write is still in flight and send you straight back into the wizard, which by then
    // is showing its last page with no navigation bar, because the write has finally landed and
    // the bar's own gate now fails. You are stuck there until the app is restarted.
    //
    // Waiting for the write before navigating removes the window entirely. Same fault, and the
    // same fix, as the polls opt-in.
    //
    // Once only. Done and Skip stay live until the write lands, and a second tap ran all of this
    // again with the wizard already gone: going up from Home failed, so Home was pushed a second
    // time, and Back from Home showed Home.
    var finishing by remember { mutableStateOf(false) }
    val finishSetup: () -> Unit = {
        if (!finishing) {
            finishing = true
            coroutineScope.launch {
                context.dataStore.edit {
                    // Same edit as the status, so the mark markFirstSetup left cannot outlive setup.
                    applyNewInstallDefaults(it)
                    it[OobeStatusKey] = OOBE_VERSION
                }
                // Back to what setup was opened over: the start destination at first launch, or
                // Developer after the configurator. Popping the only entry would leave the nav host
                // empty, so with nothing under the wizard the start destination replaces it.
                if (navController.previousBackStackEntry != null) {
                    navController.popBackStack("setup_wizard", inclusive = true)
                } else {
                    navController.navigate(
                        navController.graph.startDestinationId, null,
                        navOptions { popUpTo("setup_wizard") { inclusive = true } },
                    )
                }
            }
        }
        Unit
    }

    // content prefs
    var filter by rememberEnumPreference(LibraryFilterKey, LibraryFilter.ALL)


    val innerTubeCookie by rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) {
        "SAPISID" in parseCookieString(innerTubeCookie)
    }
    // This drove LyricTrimKey, so turning sync off during setup did nothing (isAutoSyncEnabled
    // reads YtmSyncKey, which onboarding never wrote) and quietly toggled lyric trimming instead.
    val (ytmSync, onYtmSyncChange) = rememberPreference(YtmSyncKey, defaultValue = true)

    // local media prefs
    val (localLibEnable, onLocalLibEnableChange) = rememberPreference(LocalLibraryEnableKey, defaultValue = true)
    val (autoScan, onAutoScanChange) = rememberPreference(AutomaticScannerKey, defaultValue = true)
    val (enabledTabs, onEnabledTabsChange) = rememberPreference(EnabledTabsKey, defaultValue = DEFAULT_ENABLED_TABS)
    val (enabledFilters, onEnabledFiltersChange) = rememberPreference(EnabledFiltersKey, defaultValue = DEFAULT_ENABLED_FILTERS)

    LaunchedEffect(localLibEnable) {
        var containsFolders = enabledTabs.contains('F')
        if (localLibEnable && !containsFolders) {
            onEnabledTabsChange(enabledTabs + "F")
        } else if (!localLibEnable && containsFolders) {
            onEnabledTabsChange(enabledTabs.filterNot { it == 'F' })
        }

        containsFolders = enabledFilters.contains('F')
        if (!localLibEnable && containsFolders) {
            onEnabledFiltersChange(enabledFilters.filterNot { it == 'F' })
        }
    }

    // No step back or forward while finishing either: a page written after the finishing write
    // would leave setup unfinished, to open again on the next launch.
    BackHandler {
        if (oobeStatus > 0 && !finishing) {
            oobeStatus -= 1
        } else {
            // user may not dismiss via back
        }
    }

    val navBar = @Composable {
        val onFinalStep = oobeStatus == OOBE_VERSION - 1
        val canGoBack = oobeStatus > 0 && !finishing
        // The intensity is the one the slider on the look page writes, so the buttons change while
        // it is being dragged, not once the page is left.
        val glass = rememberGlassSpec()?.copy(backdrop = pageBackdrop)

        // Back, progress, forward: one row, one centre line, the two buttons the same shape at
        // either end of the content column rather than at the screen's edges.
        //
        // Back used to be a bare icon and forward a floating button in the corner, which made the
        // two halves of the same decision look like different kinds of control. They are now the
        // same button mirrored, so the pair reads as one thing.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Present but dead on the welcome page. There is nowhere back to from the first step,
            // and removing it there would leave the row lopsided on exactly the screen that sets
            // the first impression.
            OobeNavButton(
                glass = glass,
                enabled = canGoBack,
                onClick = {
                    if (canGoBack) {
                        oobeStatus -= 1
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    }
                },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }

            // The determinate indicator draws whatever value it is handed with no interpolation,
            // so the bar teleported a fifth of its width per tap. 400ms deliberately outlives the
            // 300ms step transition, so the bar is still moving as the new step settles.
            val stepProgress by animateFloatAsState(
                targetValue = oobeStatus.toFloat() / (OOBE_VERSION - 1),
                animationSpec = tween(400, easing = FastOutSlowInEasing),
                label = "oobeProgress"
            )

            if (glass == null) {
                LinearProgressIndicator(
                    progress = { stepProgress },
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 20.dp)
                        .height(4.dp),
                )
            } else {
                // With glass the page runs on under this row, and the bare line drew straight
                // across whatever text was behind it. On a pill of the same glass it stays
                // readable, and the row matches the top bar's circle and pill.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .height(28.dp)
                        .floatingGlass(glass, CircleShape)
                        .padding(horizontal = 14.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { stepProgress },
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                    )
                }
            }

            OobeNavButton(
                glass = glass,
                enabled = true,
                onClick = {
                    if (finishing) return@OobeNavButton
                    if (oobeStatus == 1) {
                        filter = LibraryFilter.ALL // hax
                    }

                    // Never leave oobeStatus at OOBE_VERSION without popping. That value fails the
                    // bar's gate, while AnimatedContent coerces the step and keeps painting the
                    // exit page, so the user would be looking at a page with no control on it.
                    if (!onFinalStep) {
                        oobeStatus += 1
                    } else {
                        finishSetup()
                    }

                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                }
            ) {
                Icon(
                    imageVector = if (onFinalStep) Icons.Rounded.Check
                    else Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = stringResource(
                        if (onFinalStep) R.string.action_done else R.string.action_next
                    ),
                )
            }
        }
    }

    Scaffold(
        bottomBar = {
            // Through to the exit page, so there is always a way back. Still excludes step 0, where
            // the BackHandler deliberately refuses to go lower and a Back control would be dead.
            if (oobeStatus < OOBE_VERSION) {
                Box(
                    Modifier
                        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom))
                        .fillMaxWidth()
                ) {
                    // Centred as a block, but given the same width the content gets, so the
                    // controls sit under the columns they belong to instead of bunching in the
                    // middle of the screen. SpaceAround around a wrap-content row was doing
                    // nothing except centring one crowded lump.
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxWidth()
                        ) {
                            navBar()
                        }
                    }
                }
            }
        },
        modifier = Modifier
            .fillMaxSize()
    ) { paddingValues ->
        // With glass, the page carries on under the buttons, since glass over the bare page colour
        // shows nothing, and a spacer at the end of the scroll lets the last card clear them.
        // Without glass the page stops at the bar, as it always has.
        val barHeight = paddingValues.calculateBottomPadding()
        Box(
            modifier = Modifier
                .padding(
                    PaddingValues(
                        start = paddingValues.calculateStartPadding(layoutDirection),
                        top = 0.dp,
                        end = paddingValues.calculateEndPadding(layoutDirection),
                        bottom = if (glassOn) 0.dp else barHeight
                    )
                )
                .fillMaxSize()
                // The page in a layer of its own under the recorder, as a destination's screen is,
                // so a change inside it re-records that layer once rather than running the
                // recorder's passes over the whole page.
                // Not while the glass is still (Battery use on Saver), when the buttons do not read it.
                .then(if (glassOn && !LocalGlassStill.current) Modifier.layerBackdrop(pageBackdrop).graphicsLayer() else Modifier)
        ) {
            // Keyed on the step. One shared ScrollState only clamps to the new step's maximum
            // rather than resetting, so advancing from a scrolled page landed you part way down a
            // page you had never seen. The saver keeps the position across a rotation.
            val stepScrollState = rememberSaveable(oobeStatus, saver = ScrollState.Saver) {
                ScrollState(0)
            }

            // The page scrolls under the status bar by design, with a spacer at its top, but
            // nothing was behind the bar, so text scrolled up ran through the clock and icons. A
            // strip of the page's own colour sits over it, above the page.
            Box(
                Modifier
                    .zIndex(1f)
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(MaterialTheme.colorScheme.background)
            )

            Column(
                modifier = Modifier
                    // Width, not size. fillMaxSize inside a vertical scroll makes the content at
                    // least a viewport tall, and the inset spacer above then pushes it over, so
                    // every page could be dragged a little even when everything already fitted.
                    // Wrapping the height means it only scrolls when there is genuinely more.
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .verticalScroll(stepScrollState),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(WindowInsets.systemBars.asPaddingValues().calculateTopPadding() + 8.dp))

                // Each step used to hard cut. Entering the wizard from MainActivity slides and
                // fades, so the wizard felt stiller than the app that launched it.
                //
                // Fade through, not cross dissolve: the incoming fade waits for the outgoing one
                // to finish, otherwise both headlines are legible at once and it reads muddy.
                // Fixed 48dp of travel rather than a fraction of the width: a fraction gives a
                // tablet a long heavy sweep and a phone a short one for the same duration.
                // The inner Column is required, because AnimatedContent stacks its children at
                // (0,0) and most branches emit a run of siblings that rely on the outer
                // horizontalAlignment. coerceIn guards the terminal state: finishing sets
                // oobeStatus to OOBE_VERSION, which has no branch.
                // The slide lambdas get no Density receiver, so resolve the travel here.
                val enterTravelPx = with(LocalDensity.current) { 48.dp.roundToPx() }
                val exitTravelPx = with(LocalDensity.current) { 24.dp.roundToPx() }

                AnimatedContent(
                    targetState = oobeStatus.coerceIn(0, OOBE_VERSION - 1),
                    transitionSpec = {
                        val forward = targetState > initialState
                        (slideIntoContainer(
                            towards = if (forward) AnimatedContentTransitionScope.SlideDirection.Start
                            else AnimatedContentTransitionScope.SlideDirection.End,
                            animationSpec = tween(300, easing = LinearOutSlowInEasing)
                        ) { enterTravelPx } + fadeIn(tween(220, delayMillis = 110, easing = LinearOutSlowInEasing)))
                            .togetherWith(
                                slideOutOfContainer(
                                    towards = if (forward) AnimatedContentTransitionScope.SlideDirection.Start
                                    else AnimatedContentTransitionScope.SlideDirection.End,
                                    animationSpec = tween(200, easing = FastOutLinearInEasing)
                                ) { exitTravelPx } + fadeOut(tween(110, easing = FastOutLinearInEasing))
                            )
                            // Snapped, and unclipped: the scroll container's maxValue would
                            // otherwise swing every frame and tug the viewport.
                            .using(SizeTransform(clip = false) { _, _ -> snap() })
                    },
                    label = "oobeStep"
                ) { step ->
                    Column(
                        modifier = Modifier.widthIn(max = 720.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        when (step) {
                            0 -> { // landing page
                                Image(
                                    painter = painterResource(R.drawable.launcher_monochrome),
                                    contentDescription = null,
                                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary, BlendMode.SrcIn),
                                    modifier = Modifier
                                        // Sized explicitly. Without this it drew at the drawable's
                                        // intrinsic 108dp, so the one screen that sets the first
                                        // impression was the one whose hero size was an accident.
                                        .size(112.dp)
                                        .clip(CircleShape)
                                        .background(
                                            MaterialTheme.colorScheme.surfaceColorAtElevation(
                                                NavigationBarDefaults.Elevation
                                            )
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        }
                                        .padding(16.dp)
                                )

                                Text(
                                    text = stringResource(R.string.oobe_welcome_message),
                                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp),
                                    textAlign = TextAlign.Center
                                )

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, top = 28.dp, end = 16.dp, bottom = 16.dp)
                                ) {
                                    OobeFeatureRow(
                                        title = stringResource(R.string.oobe_ytm_integration),
                                        description = stringResource(R.string.oobe_ytm_integration_description),
                                        icon = Icons.Rounded.MusicNote,
                                        tint = MaterialTheme.colorScheme.secondary,
                                    )
                                    OobeFeatureRow(
                                        title = stringResource(R.string.oobe_ad_free_exp),
                                        description = stringResource(R.string.oobe_ad_free_exp_description),
                                        icon = Icons.Rounded.Block,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                    OobeFeatureRow(
                                        title = stringResource(R.string.oobe_cross_platform_sync),
                                        description = stringResource(R.string.oobe_cross_platform_sync_description),
                                        icon = Icons.Rounded.Sync,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                    )
                                    OobeFeatureRow(
                                        title = stringResource(R.string.oobe_local_music_support),
                                        description = stringResource(R.string.oobe_local_music_support_description),
                                        icon = Icons.Rounded.SdCard,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }

                                Spacer(Modifier.height(24.dp))
                                InfoLabel(
                                    text = stringResource(R.string.oobe_welcome_tip),
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp)
                                )
                                Spacer(Modifier.height(24.dp))

                                // Both secondary actions on the left, together, with the right
                                // side left to the one primary action.
                                //
                                // SpaceBetween put Skip hard right, which landed it against the
                                // continue button: leaving setup and carrying on with it, touching,
                                // at the same visual weight. The end padding reserves the floating
                                // button's footprint so the row can never run under it.
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 8.dp, end = 88.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TextButton(
                                        onClick = {
                                            restoreLauncher.launch(BackupRestoreViewModel.PICK_BACKUP)
                                        },
                                        enabled = !restoringFromSetup
                                    ) {
                                        if (restoringFromSetup) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = stringResource(R.string.oobe_use_backup),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }

                                    TextButton(
                                        onClick = {
                                            finishSetup()
                                        }
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_skip),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }

                            // appearance
                            1 -> OobeStep(
                                icon = Icons.Rounded.DarkMode,
                                title = stringResource(R.string.look_and_feel),
                                subtitle = stringResource(R.string.oobe_interface_subtitle),
                                scroll = stepScrollState,
                            ) {


                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    ThemeAppFrag()

                                    // Player look, including liquid glass. Setup is where someone decides
                                    // how the app should look, and the now playing screen is the screen
                                    // they will spend the most time staring at.
                                    ThemePlayerFrag()
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    LocalizationFrag()
                                }
                            }

                            // account
                            2 -> OobeStep(
                                icon = Icons.Rounded.AccountCircle,
                                title = stringResource(R.string.oobe_ytm_logon_title),
                                subtitle = stringResource(R.string.oobe_ytm_logon_subtitle),
                                scroll = stepScrollState,
                            ) {


                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    AccountFrag(navController)
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    SwitchPreference(
                                        title = { Text(stringResource(R.string.ytm_sync)) },
                                        icon = { Icon(Icons.Rounded.Sync, null) },
                                        checked = ytmSync,
                                        onCheckedChange = onYtmSyncChange,
                                        isEnabled = isLoggedIn
                                    )
                                }
                            }

                            // local media
                            3 -> OobeStep(
                                icon = Icons.Rounded.LibraryMusic,
                                title = stringResource(R.string.oobe_local_media_title),
                                subtitle = stringResource(R.string.oobe_local_media_subtitle),
                                scroll = stepScrollState,
                            ) {

                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    SwitchPreference(
                                        title = { Text(stringResource(R.string.local_library_enable_title)) },
                                        description = stringResource(R.string.local_library_enable_description),
                                        icon = { Icon(Icons.Rounded.SdCard, null) },
                                        checked = localLibEnable,
                                        onCheckedChange = onLocalLibEnableChange
                                    )
                                }

                                AnimatedVisibility(localLibEnable) {
                                    Column {
                                        Spacer(modifier = Modifier.height(16.dp))
                                        ElevatedCard(
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            SwitchPreference(
                                                title = { Text(stringResource(R.string.auto_scanner_title)) },
                                                description = stringResource(R.string.auto_scanner_description),
                                                icon = { Icon(Icons.Rounded.Autorenew, null) },
                                                checked = autoScan,
                                                onCheckedChange = onAutoScanChange
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        ElevatedCard(
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            PreferenceGroupTitle(
                                                title = stringResource(R.string.grp_manual_scanner)
                                            )


                                            LocalScannerFrag()
                                        }
                                    }

                                }
                            }

                            // downloads
                            4 -> {
                                val downloadUtil = LocalDownloadUtil.current
                                val (downloadPath, onDownloadPathChange) = rememberPreference(DownloadPathKey, "")
                                val (maxSongCacheSize, onMaxSongCacheSizeChange) = rememberPreference(
                                    key = MaxSongCacheSizeKey,
                                    defaultValue = 0
                                )
                                val (scanPaths, onScanPathsChange) = rememberPreference(ScanPathsKey, defaultValue = "")

                                var showDlPathDialog: Boolean by remember {
                                    mutableStateOf(false)
                                }


                                OobeStep(
                                    icon = Icons.Rounded.Download,
                                    title = stringResource(R.string.oobe_downloads_title),
                                    subtitle = stringResource(R.string.oobe_downloads_subtitle),
                                    scroll = stepScrollState,
                                ) {

                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    PreferenceEntry(
                                        title = { Text(stringResource(R.string.dl_main_path_title)) },
                                        onClick = {
                                            showDlPathDialog = true
                                        },
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                InfoLabel(stringResource(R.string.dl_oobe_tooltip))

                                // Was a second 80dp hero with its own headline, which made one page
                                // look like two and pushed the cache picker off the bottom. Downloads
                                // and the cache are the same subject, so the cache is a group inside
                                // the page rather than a page of its own.
                                Spacer(Modifier.height(24.dp))
                                PreferenceGroupTitle(title = stringResource(R.string.song_cache))
                                InfoLabel(stringResource(R.string.oobe_cache_subtitle))
                                Spacer(Modifier.height(8.dp))

                                ElevatedCard(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    ListPreference(
                                        title = { Text(stringResource(R.string.song_cache_max_size)) },
                                        selectedValue = maxSongCacheSize,
                                        values = listOf(0, 128, 256, 512, 1024, 2048, 4096, 8192, -1),
                                        valueText = {
                                            when (it) {
                                                0 -> stringResource(androidx.compose.ui.R.string.state_off)
                                                -1 -> stringResource(R.string.unlimited)
                                                else -> formatFileSize(context, it * 1024 * 1024L)
                                            }
                                        },
                                        onValueSelected = onMaxSongCacheSizeChange
                                    )
                                    InfoLabel(stringResource(R.string.restart_to_apply_changes))
                                    Spacer(Modifier.height(12.dp))
                                }

                                if (showDlPathDialog) {
                                    var tempFilePath by remember {
                                        mutableStateOf<Uri?>(null)
                                    }
                                    LaunchedEffect(downloadPath) {
                                        tempFilePath = uriListFromString(downloadPath).firstOrNull()
                                    }

                                    ActionPromptDialog(
                                        titleBar = {
                                            Text(
                                                text = stringResource(R.string.dl_main_path_title),
                                                style = MaterialTheme.typography.titleLarge,
                                            )
                                        },
                                        onDismiss = {
                                            showDlPathDialog = false
                                            tempFilePath = null
                                        },
                                        onConfirm = {
                                            tempFilePath?.let { f ->
                                                val uris = stringFromUriList(listOfNotNull(f))
                                                onDownloadPathChange(uris)
                                            }

                                            showDlPathDialog = false
                                            tempFilePath = null

                                            coroutineScope.launch(dlCoroutine) {
                                                delay(1000)
                                                downloadUtil.cd()
                                                downloadUtil.scanDownloads()
                                            }
                                        },
                                        onReset = {
                                            tempFilePath = null
                                        },
                                        onCancel = {
                                            showDlPathDialog = false
                                            tempFilePath = null
                                        },
                                        isInputValid = uriListFromString(scanPaths).none {
                                            // download path cannot a scan path, or a subdir of a scan path
                                            FolderNesting.isSameOrInside(tempFilePath.toString(), it.toString())
                                        }
                                    ) {

                                        val dirPickerLauncher = rememberLauncherForActivityResult(
                                            ActivityResultContracts.OpenDocumentTree()
                                        ) { uri ->
                                            if (tempFilePath.toString() == uri.toString()) return@rememberLauncherForActivityResult
                                            if (uri?.path != null) {
                                                // Take persistable URI permission
                                                val contentResolver = context.contentResolver
                                                val takeFlags: Int =
                                                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                                contentResolver.takePersistableUriPermission(uri, takeFlags)

                                                tempFilePath = uri
                                            }
                                        }

                                        val valid = uriListFromString(scanPaths).none {
                                            // download path cannot a scan path, or a subdir of a scan path
                                            FolderNesting.isSameOrInside(tempFilePath.toString(), it.toString())
                                        }

                                        Text(
                                            text = stringResource(R.string.dl_main_path_description),
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                        Spacer(Modifier.padding(vertical = 8.dp))

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp)
                                                .border(
                                                    2.dp,
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                                    RoundedCornerShape(ThumbnailCornerRadius)
                                                )
                                                .background(if (valid) Color.Transparent else MaterialTheme.colorScheme.errorContainer)
                                        ) {
                                            tempFilePath?.let {
                                                Text(
                                                    text = it.toString(),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.padding(8.dp)
                                                )
                                            }
                                        }

                                        // add folder button
                                        Column {
                                            Button(onClick = { dirPickerLauncher.launch(null) }) {
                                                Text(stringResource(R.string.scan_paths_add_folder))
                                            }

                                            InfoLabel(
                                                text = stringResource(R.string.scan_paths_tooltip),
                                                modifier = Modifier.padding(vertical = 16.dp)
                                            )

                                            if (!valid) {
                                                InfoLabel(
                                                    text = stringResource(R.string.scanner_rejected_dir),
                                                    isError = true,
                                                    modifier = Modifier.padding(top = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                }
                            }

                            // exit page
                            5 -> {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(80.dp)
                                            .padding(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(R.string.oobe_complete_title),
                                        style = MaterialTheme.typography.headlineLarge,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.oobe_complete),
                                        style = MaterialTheme.typography.bodyLarge,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                                    )
                                    UpdateOptInCard()

                                    PollsOptInCard()

                                    NewsOptInCard()

                                    UsageCountOptInCard()

                                    LastFmSimilarOptInCard()

                                    Row(
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(vertical = 16.dp)
                                    ) {
                                        // The code, where the address book says it is (AddressBook).
                                        val code = AddressBook.current.code
                                        IconLabelButton(
                                            text = if (AddressBook.onGitHub(code)) "GitHub" else AddressBook.siteName(code),
                                            icon = Icons.Rounded.Code,
                                            onClick = { uriHandler.openUri(code) },
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )

                                        IconLabelButton(
                                            text = "Wiki",
                                            icon = Icons.Outlined.Info,
                                            onClick = { uriHandler.openUri(com.dd3boh.outertune.constants.WikiLinks.HOME) },
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )
                                    }
                                    Text(
                                        text = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) | ${BuildConfig.FLAVOR}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (glassOn) Spacer(Modifier.height(barHeight))
            }

        }
    }
}


/**
 * The back or forward button. Glass when the app is drawing glass, made the way the list screens'
 * floating button is, and otherwise the plain floating button the wizard has always had.
 *
 * [glass] reads the wizard's own page backdrop, which is safe only because these buttons are in
 * the scaffold's bottom bar, outside the layer that records the page. A disabled button keeps the
 * glass but loses the button colour, as the flat one drops to the bar's grey.
 */
@Composable
private fun OobeNavButton(
    glass: GlassSpec?,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val disabledContent = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    if (glass == null) {
        FloatingActionButton(
            onClick = onClick,
            containerColor = if (enabled) FloatingActionButtonDefaults.containerColor
            else MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation),
            contentColor = if (enabled) contentColorFor(FloatingActionButtonDefaults.containerColor)
            else disabledContent,
            elevation = if (enabled) FloatingActionButtonDefaults.elevation()
            else FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            content = content,
        )
        return
    }
    val shape = FloatingActionButtonDefaults.shape
    FloatingActionButton(
        onClick = onClick,
        modifier = if (enabled) Modifier.floatingGlass(glass, shape, glass.buttonTint())
        else Modifier.floatingGlass(glass, shape),
        shape = shape,
        containerColor = Color.Transparent,
        contentColor = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else disabledContent,
        // The glass carries its own rim and shadow; the stock elevation would draw a second,
        // square-ish shadow under a transparent container.
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
        content = content,
    )
}

/**
 * The hero for one setup step: a badged icon, a headline and a line of explanation.
 *
 * Extracted because steps 1 to 4 each hand-rolled the identical block, five copies in all, with the
 * same magic numbers pasted each time. Restyling meant editing five places and hoping.
 *
 * The badge is the same construction the poll banner uses, at a larger size. A bare tinted glyph on
 * a dark page reads as an icon in a settings list; the same glyph in a filled circle reads as the
 * subject of the page, which is what a setup step wants.
 */
@Composable
private fun OobeHero(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(34.dp),
            )
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * One setup step: its hero, and whatever it is asking for.
 *
 * Two panes when there is room, one when there is not. A tablet in landscape was showing a 720dp
 * ribbon with roughly 280dp of dead margin down each side, on every step, which made setup look
 * like a phone screen someone had forgotten to finish. Side by side, the hero explains the page
 * while the controls sit next to it, and the crammed steps stop needing to scroll at all.
 *
 * [content] is a ColumnScope lambda because every step's body is a stack of cards, and because the
 * settings fragments it calls are themselves ColumnScope extensions.
 */
@Composable
private fun OobeStep(
    icon: ImageVector,
    title: String,
    subtitle: String,
    scroll: ScrollState,
    content: @Composable ColumnScope.() -> Unit,
) {
    // On a phone on its side the hero is 200dp of the 300 there are between the status bar and
    // the buttons, and the first card started under the edge. There the hero stands in the left
    // half and the cards have the right one (Landscape.kt). The page scrolls as one piece, so
    // the hero is moved down by as much as the page has moved up, and stays where it is.
    if (rememberHeaderBeside() && LocalLandscape.current.active) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .offset { IntOffset(0, scroll.value) }
            ) {
                OobeHero(icon, title, subtitle)
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                content()
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OobeHero(icon, title, subtitle)
        Spacer(Modifier.height(28.dp))
        content()
    }
}

@Composable
private fun OobeFeatureRow(
    title: String,
    description: String?,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    // No clickable. These four cards took a tap, buzzed, and did nothing, which is worse than not
    // responding at all: it teaches somebody on their first screen that things here do not work.
    ElevatedCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            // The tint was being passed in and thrown away: every icon drew in primary, so four
            // cards meant to look distinct looked identical. Badged, so the colour actually reads.
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                description?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
