package com.dd3boh.outertune.ui.screens

import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.ScreenBackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.FilterChip
import com.dd3boh.outertune.engine.ContextChip
import com.dd3boh.outertune.constants.AppBarHeight
import com.dd3boh.outertune.constants.ContextChipKey
import com.dd3boh.outertune.constants.AdventurousnessKey
import com.dd3boh.outertune.constants.DefaultAdventurousness
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.LeanHeadingKind
import com.dd3boh.outertune.engine.LeanOnScreen
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import com.dd3boh.outertune.viewmodels.CardReason
import com.dd3boh.outertune.viewmodels.LISTENBRAINZ_REASON
import com.dd3boh.outertune.viewmodels.ytRowOnScreenFor
import com.dd3boh.outertune.viewmodels.KeptQuickPicks
import com.dd3boh.outertune.constants.ShowReasonsKey
import com.dd3boh.outertune.utils.seenSlots
import com.dd3boh.outertune.utils.CardBox
import android.annotation.SuppressLint
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPollChecker
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.GridThumbnailHeight
import com.dd3boh.outertune.constants.ListItemHeight
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.constants.QuickPicksSourceKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.hasChips
import com.dd3boh.outertune.constants.orOffered
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.db.entities.Album
import com.dd3boh.outertune.db.entities.Artist
import com.dd3boh.outertune.db.entities.LocalItem
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.queues.YouTubeAlbumRadio
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.AnnouncementBanner
import com.dd3boh.outertune.ui.component.AnnouncementDialog
import com.dd3boh.outertune.ui.component.AutoBlockerNote
import com.dd3boh.outertune.ui.component.PollBanner
import com.dd3boh.outertune.ui.component.RegionNoteIfClosed
import com.dd3boh.outertune.ui.component.WhyStoppedNoteIfAny
import com.dd3boh.outertune.ui.component.ThrottleBanner
import com.dd3boh.outertune.ui.component.PollDialog
import com.dd3boh.outertune.ui.component.ChipsRow
import com.dd3boh.outertune.ui.component.ExplainButton
import com.dd3boh.outertune.ui.component.HideOnScrollFAB
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.NavigationTile
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.SameTextSize
import com.dd3boh.outertune.ui.component.NavigationTitle
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.items.AlbumGridItem
import com.dd3boh.outertune.ui.component.items.ArtistGridItem
import com.dd3boh.outertune.ui.component.items.SongGridItem
import com.dd3boh.outertune.ui.component.items.SongListItem
import com.dd3boh.outertune.ui.component.items.YouTubeGridItem
import com.dd3boh.outertune.ui.component.items.YouTubeListItem
import com.dd3boh.outertune.ui.component.shimmer.GridItemPlaceHolder
import com.valentinilk.shimmer.shimmer
import com.dd3boh.outertune.ui.component.shimmer.ListItemPlaceHolder
import com.dd3boh.outertune.ui.component.shimmer.ShimmerHost
import com.dd3boh.outertune.ui.component.shimmer.TextPlaceholder
import com.dd3boh.outertune.ui.menu.AlbumMenu
import com.dd3boh.outertune.ui.menu.ArtistMenu
import com.dd3boh.outertune.ui.menu.SongMenu
import com.dd3boh.outertune.ui.menu.YouTubeAlbumMenu
import com.dd3boh.outertune.ui.menu.YouTubeArtistMenu
import com.dd3boh.outertune.ui.menu.YouTubePlaylistMenu
import com.dd3boh.outertune.ui.menu.YouTubeSongMenu
import com.dd3boh.outertune.ui.utils.SnapLayoutInfoProvider
import com.dd3boh.outertune.ui.utils.OpensOnScreen
import com.dd3boh.outertune.ui.utils.QuietPullToRefreshBox
import com.dd3boh.outertune.ui.utils.collectWhileShown
import com.dd3boh.outertune.utils.LoadTiming
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.HomeViewModel
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.models.YTItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random
import com.dd3boh.outertune.ui.screens.recap.RecapBanner
import com.dd3boh.outertune.ui.screens.recap.rememberRecapOnHome
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.TourInSheet
import com.dd3boh.outertune.ui.screens.walkthrough.WelcomeBanner
import com.dd3boh.outertune.ui.component.WaitingReportCardIfAny
import com.dd3boh.outertune.ui.screens.walkthrough.WelcomeCard
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import androidx.compose.foundation.lazy.itemsIndexed
import com.dd3boh.outertune.ui.dialog.TogetherSheet
import com.dd3boh.outertune.ui.dialog.togetherAvailable

internal enum class QuickPicksLabelKind { NONE, TRY_BOTH, LIBRARY, YOUTUBE, LEAN }

/**
 * What fills Quick picks' grid: YouTube's songs, else the library's, with the source it records them under and the
 * engine's fallback it was built with. [kept] is the row shown from before this start (Unreleased.KEPT_QUICK_PICKS).
 */
internal data class QuickPicksFill(
    val yt: List<SongItem>?,
    val local: List<Song>,
    val shownSource: Int,
    val engineFallback: Int,
    val kept: Boolean,
) {
    val ids: List<String> get() = yt?.map { it.id } ?: local.map { it.id }
    val isEmpty: Boolean get() = yt.isNullOrEmpty() && local.isEmpty()
}

/** Whether a finger is on what this modifies, watched before its children see the touch and never taken from them. */
private fun Modifier.fingerOn(onChange: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        onChange(true)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
            } while (event.changes.any { it.pressed })
        } finally {
            onChange(false)
        }
    }
}

/**
 * How wide a card of Home's sideways rows is, in a window [window] wide whose rows are [row] wide (the window less the
 * rail, a cutout and the bars). On a phone a card is nearly the whole row, 0.94 of it, with a sliver of the next one
 * showing so it is obvious the row scrolls; it used to leave a tenth, which is wide enough to read as a second column
 * starting rather than as a hint. Once two can each have 320dp of the window they stand side by side, at 0.475 of it,
 * but never more than half the row: a share of the whole window ran the second past the screen's edge on a tablet on
 * its side, its ⋮ cut in half at 960x600, and stopped every fling 19dp past a card's edge (3 Dec 2026).
 */
internal fun homeCardWidth(window: Dp, row: Dp): Dp =
    if (window * 0.475f >= 320.dp) min(window * 0.475f, row / 2) else row * 0.94f

/**
 * Which label belongs over Quick picks, named after what the row actually draws: YouTube's
 * songs, else the library's, else nothing. engineFallback == 2 alone is not enough, because
 * YouTube's shelf is not always there when the engine has fallen back that far (the opening load
 * stays on the phone, and the network or the feed can leave it out), and then the library's
 * songs, or none, are on screen.
 *
 * [leaning] is a lean applied to the engine's row on screen: its own row says what it leans
 * toward. Try both keeps its own label, since half of its row is the other source's.
 */
internal fun quickPicksLabelKind(
    source: QuickPicksSource,
    engineFallback: Int,
    ytPicksShown: Boolean,
    localPicksNonEmpty: Boolean,
    leaning: Boolean = false,
): QuickPicksLabelKind = when {
    source == QuickPicksSource.COMPARE && engineFallback == 0 -> QuickPicksLabelKind.TRY_BOTH
    source == QuickPicksSource.ENGINE && engineFallback == 0 && leaning -> QuickPicksLabelKind.LEAN
    source != QuickPicksSource.ENGINE && source != QuickPicksSource.COMPARE -> QuickPicksLabelKind.NONE
    engineFallback == 2 && ytPicksShown -> QuickPicksLabelKind.YOUTUBE
    engineFallback >= 1 && localPicksNonEmpty -> QuickPicksLabelKind.LIBRARY
    else -> QuickPicksLabelKind.NONE
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    navController: NavController,
    viewModel: HomeViewModel = hiltViewModel(),
    /** The card for somebody back after an update, when there is one to show: welcomeCardFor. */
    welcomeCard: WelcomeCard? = null,
    onWelcomeSee: () -> Unit = {},
    onWelcomeDismiss: () -> Unit = {},
    /**
     * The word for somebody whose update Auto Blocker stopped, once it went through: whether the
     * note is up, that it has been shown (the app forgets it then), and its two buttons.
     */
    autoBlockerNote: Boolean = false,
    onAutoBlockerNoteShown: () -> Unit = {},
    onAutoBlockerNoteOpen: () -> Unit = {},
    onAutoBlockerNoteDone: () -> Unit = {},
) {
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val density = LocalDensity.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val haptic = LocalHapticFeedback.current
    // Listen together from Home too, beside Account: the player's menu is two taps further and
    // needs a song playing to be found (his word of 17 Oct 2026).
    var showTogether by rememberSaveable { mutableStateOf(false) }
    // Opened by a tap, and by Listen together's Show me on the What's new page: its second stop is
    // Start a room, in this sheet, which the tour opens here as a tap on the tile would (TourInSheet).
    // That one comes from an effect, so the sheet waits for the app to be on screen (#197).
    if (showTogether) OpensOnScreen { TogetherSheet(onDismiss = { showTogether = false }) }
    val tourAtSheet = TourInSheet.stop?.route == Tour.ROUTE_TOGETHER_SHEET
    LaunchedEffect(tourAtSheet) { if (tourAtSheet) showTogether = true }

    val isPlaying by playerConnection.isPlaying.collectWhileShown()
    val mediaMetadata by playerConnection.mediaMetadata.collectWhileShown()

    val quickPicks by viewModel.quickPicks.collectWhileShown()

    val pollChecker = LocalPollChecker.current
    val pendingPoll by pollChecker.current.collectWhileShown()
    val pendingAnnouncement by pollChecker.currentAnnouncement.collectWhileShown()
    var showPoll by rememberSaveable { mutableStateOf(false) }
    var showAnnouncement by rememberSaveable { mutableStateOf(false) }

    // Opened from its own notification. Waits for the question to have loaded, since the tap can
    // arrive before the cached document has been read back on a cold start.
    val openPollRequested by pollChecker.openRequested.collectWhileShown()
    LaunchedEffect(openPollRequested, pendingPoll) {
        if (openPollRequested && pendingPoll != null) {
            showPoll = true
            pollChecker.consumeOpenRequest()
        }
    }
    val recapYear = rememberRecapOnHome()
    val ytQuickPicks by viewModel.ytQuickPicks.collectWhileShown()
    val quickPicksLoading by viewModel.quickPicksLoading.collectWhileShown()
    // The row Quick picks showed last, until this load's is ready (Unreleased.KEPT_QUICK_PICKS).
    val keptQuickPicks by viewModel.keptQuickPicks.collectWhileShown()
    val keptQuickPicksRead by viewModel.keptQuickPicksRead.collectWhileShown()
    val keptRowHeld by viewModel.keptRowHeld.collectWhileShown()
    val keptChips by viewModel.keptChips.collectWhileShown()
    // Under Unreleased.HOME_PIPELINE, Quick picks as Home's runner shows it: its row, the kept one until then, or nothing yet.
    val homeQuickPicks by viewModel.homeQuickPicks.collectWhileShown()
    // Under Unreleased.HOME_PIPELINE every row below Quick picks is drawn from its own shelf (HomeViewModel.homeDiscover
    // and the rest), and read only where that row is drawn: in its own items, or for whether it is there at all, through
    // the small states below (discoverThere...). An answer for one shelf then redraws that row alone, never the whole of
    // Home (STEP3.md). Without the flag each is read as it always was.
    val discoverState = (if (Unreleased.HOME_PIPELINE) viewModel.homeDiscover else viewModel.discover).collectWhileShown()
    val discover by discoverState
    val discoverReasons by viewModel.discoverReasons.collectWhileShown()
    val forgottenState = (if (Unreleased.HOME_PIPELINE) viewModel.homeForgotten else viewModel.forgottenFavorites).collectWhileShown()
    val forgottenFavorites by forgottenState
    val keepListeningState = (if (Unreleased.HOME_PIPELINE) viewModel.homeKeepListening else viewModel.keepListening).collectWhileShown()
    val keepListening by keepListeningState
    val similarState = (if (Unreleased.HOME_PIPELINE) viewModel.homeSimilar else viewModel.similarRecommendations).collectWhileShown()
    val similarRecommendations by similarState
    val playlistsState = (if (Unreleased.HOME_PIPELINE) viewModel.homePlaylists else viewModel.accountPlaylists).collectWhileShown()
    val accountPlaylists by playlistsState
    val listenBrainzShelf by viewModel.listenBrainzShelf.collectWhileShown()
    val feedState = (if (Unreleased.HOME_PIPELINE) viewModel.homeFeed else viewModel.homePage).collectWhileShown()
    val homePage by feedState
    val exploreState = (if (Unreleased.HOME_PIPELINE) viewModel.homeExplore else viewModel.explorePage).collectWhileShown()
    val explorePage by exploreState
    val discoverThere by remember(discoverState) { derivedStateOf { !discoverState.value.isNullOrEmpty() } }
    val forgottenThere by remember(forgottenState) { derivedStateOf { !forgottenState.value.isNullOrEmpty() } }
    val keepListeningThere by remember(keepListeningState) { derivedStateOf { !keepListeningState.value.isNullOrEmpty() } }
    val playlistsThere by remember(playlistsState) { derivedStateOf { !playlistsState.value.isNullOrEmpty() } }
    val similarRowCount by remember(similarState) { derivedStateOf { similarState.value?.size ?: 0 } }
    val feedRowCount by remember(feedState) { derivedStateOf { feedState.value?.sections?.size ?: 0 } }
    val feedGoesOn by remember(feedState) { derivedStateOf { feedState.value?.let { it.continuation != null && it.sections.isNotEmpty() } == true } }
    val moodsThere by remember(exploreState) { derivedStateOf { exploreState.value?.moodAndGenres != null } }

    val selectedChip by viewModel.selectedChip.collectWhileShown()

    val allLocalState = viewModel.allLocalItems.collectWhileShown()
    val allLocalItems by allLocalState
    val allYtState = viewModel.allYtItems.collectWhileShown()
    val allYtItems by allYtState
    // Under Unreleased.HOME_PIPELINE the shuffle button reads only whether there is anything to shuffle.
    val shuffleThere by remember(allLocalState, allYtState) { derivedStateOf { allLocalState.value.isNotEmpty() || allYtState.value.isNotEmpty() } }

    val isLoading by viewModel.isLoading.collectWhileShown()
    // The indicator follows its own flow, which stops when Quick picks settles rather than when
    // the whole page has finished filling. See HomeViewModel.refreshIndicator.
    val isRefreshing by viewModel.refreshIndicator.collectWhileShown()
    val pullRefreshState = rememberPullToRefreshState()



    val quickPicksLazyGridState = rememberLazyGridState()
    val discoverLazyGridState = rememberLazyGridState()
    val forgottenFavoritesLazyGridState = rememberLazyGridState()

    val localLibEnable by rememberPreference(LocalLibraryEnableKey, defaultValue = true)
    val storedQuickPicksSource by rememberEnumPreference(
        QuickPicksSourceKey, defaultValue = QuickPicksSource.YOUTUBE
    )
    val quickPicksSource = storedQuickPicksSource.orOffered()

    val scope = rememberCoroutineScope()
    val lazylistState = rememberLazyListState()

    LaunchedEffect(Unit) {
        snapshotFlow { lazylistState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .collect { lastVisibleIndex ->
                val len = lazylistState.layoutInfo.totalItemsCount
                if (lastVisibleIndex != null && lastVisibleIndex >= len - 3) {
                    viewModel.loadMoreYouTubeItems(homePage?.continuation)
                }
            }
    }

    if (selectedChip != null) {
        ScreenBackHandler {
            // if a chip is selected, go back to the normal homepage first
            viewModel.toggleChip(selectedChip)
        }
    }


    val localGridItem: @Composable (LocalItem, String) -> Unit = { it, source ->
        when (it) {
            is Song -> SongGridItem(
                song = it,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {
                            if (it.id == mediaMetadata?.id) {
                                playerConnection.togglePlayPause()
                            } else {
                                val song = it.toMediaMetadata()
                                if (song.isLocal) {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = source,
                                            items = listOf(song)
                                        ),
                                        origin = PlayOrigin.HOME_ROW,
                                    )
                                } else {
                                    playerConnection.playQueue(YouTubeQueue.radio(song), isRadio = true)
                                }
                            }
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(
                                HapticFeedbackType.LongPress,
                            )
                            menuState.show {
                                SongMenu(
                                    originalSong = it,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                    ),
                isActive = it.id == mediaMetadata?.id,
                isPlaying = isPlaying,
            )

            is Album -> AlbumGridItem(
                album = it,
                isActive = it.id == mediaMetadata?.album?.id,
                isPlaying = isPlaying,
                coroutineScope = scope,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {
                            navController.navigate("album/${it.id}")
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                                AlbumMenu(
                                    originalAlbum = it,
                                    navController = navController,
                                    onDismiss = menuState::dismiss
                                )
                            }
                        }
                    )
            )

            is Artist -> ArtistGridItem(
                artist = it,
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {
                            navController.navigate("artist/${it.id}")
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(
                                HapticFeedbackType.LongPress,
                            )
                            menuState.show {
                                ArtistMenu(
                                    originalArtist = it,
                                    coroutineScope = scope,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                    ),
            )

            is Playlist -> {}
        }
    }

    val ytGridItem: @Composable (YTItem) -> Unit = { item ->
        YouTubeGridItem(
            item = item,
            isActive = item.id in listOf(mediaMetadata?.album?.id, mediaMetadata?.id),
            isPlaying = isPlaying,
            coroutineScope = scope,
            thumbnailRatio = 1f,
            modifier = Modifier
                .combinedClickable(
                    onClick = {
                        when (item) {
                            is SongItem -> playerConnection.playQueue(
                                YouTubeQueue(
                                    item.endpoint ?: WatchEndpoint(
                                        videoId = item.id
                                    ), item.toMediaMetadata()
                                ),
                                isRadio = true,
                            )

                            is AlbumItem -> navController.navigate("album/${item.id}")
                            is ArtistItem -> navController.navigate("artist/${item.id}")
                            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
                        }
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                            when (item) {
                                is SongItem -> YouTubeSongMenu(
                                    song = item,
                                    navController = navController,
                                    onDismiss = menuState::dismiss
                                )

                                is AlbumItem -> YouTubeAlbumMenu(
                                    albumItem = item,
                                    navController = navController,
                                    onDismiss = menuState::dismiss
                                )

                                is ArtistItem -> YouTubeArtistMenu(
                                    artist = item,
                                    onDismiss = menuState::dismiss
                                )

                                is PlaylistItem -> YouTubePlaylistMenu(
                                    navController = navController,
                                    playlist = item,
                                    coroutineScope = scope,
                                    onDismiss = menuState::dismiss
                                )
                            }
                        }
                    }
                )
        )
    }

    // Back to the first column whichever list fills the row, or a refresh of the YouTube row
    // left the reader looking at the middle of the new songs. With a kept row, when the cards on
    // screen change, and not when the new row only confirms the kept one.
    if (!Unreleased.KEPT_QUICK_PICKS) LaunchedEffect(quickPicks, ytQuickPicks) {
        quickPicksLazyGridState.scrollToItem(0)
    }

    // What is actually on screen in Quick picks, in slot order, from whichever source is filling
    // it. Registered as a build whenever it changes, and each card logged once it has been at least
    // half visible for half a second while this screen is resumed: a card under the player sheet
    // or a row scrolled past in a flick is not something the listener passed over.
    val engineFallback by viewModel.engineFallback.collectWhileShown()
    val engineReasons by viewModel.engineReasons.collectWhileShown()
    val leanState by viewModel.leanOnScreen.collectWhileShown()
    val showReasons by rememberPreference(ShowReasonsKey, defaultValue = true)
    // YouTube's shelf is the row when it is the source, or when it stands in for the engine. The
    // view model tidies and logs by the same rule, so the row it tidies is the row drawn here.
    val ytShelfShown = ytRowOnScreenFor(quickPicksSource, engineFallback, ytQuickPicks?.isNotEmpty() == true)
    val liveShownSource = when {
        ytShelfShown -> 1
        quickPicksSource == QuickPicksSource.COMPARE && engineFallback == 0 -> 3
        quickPicksSource == QuickPicksSource.ENGINE && engineFallback == 0 -> 2
        else -> 0
    }
    // What fills the grid, null for the skeleton: the row this load has settled, or until then, with
    // Unreleased.KEPT_QUICK_PICKS, the one kept from before this start. A different row takes the kept
    // one's place, or any other's, only with no finger on Home and no list moving, so a tap never lands
    // on a song that was not under it; the same cards take it at once, and nothing moves.
    // The row this load has settled, null while it loads with nothing to show yet.
    val settledFill: QuickPicksFill? =
        if (quickPicksSource == QuickPicksSource.OFF || (quickPicksLoading && ytQuickPicks?.takeIf { ytShelfShown } == null)) null
        else ytQuickPicks?.takeIf { ytShelfShown }.let { yt ->
            QuickPicksFill(yt, if (yt == null) quickPicks.orEmpty() else emptyList(), liveShownSource, engineFallback, kept = false)
        }
    val keptFill: QuickPicksFill? = if (!Unreleased.KEPT_QUICK_PICKS) null
        else keptQuickPicks?.let { QuickPicksFill(it.yt, it.local, it.shownSource, it.engineFallback, kept = true) }
    // Under Unreleased.HOME_PIPELINE the runner has decided it all: the kept row for the visit, a different row only with no
    // finger on Home (holdHome below), the skeleton while it loads with nothing to show, the empty text when it failed.
    val pipelineFill: QuickPicksFill? = homeQuickPicks?.let { state ->
        state.shown?.let { QuickPicksFill(it.yt, it.local, it.shownSource, it.engineFallback, kept = state.kept) }
            ?: if (state.failed) QuickPicksFill(null, emptyList(), liveShownSource, engineFallback, kept = false) else null
    }
    // His pick of 4 Dec 2026: the kept row, once on screen, stays for the whole visit (HomeViewModel.keptRowHeld); the
    // row this load settled waits for the next start, or for a pull, a chip or a setting, which let the kept one go.
    val liveFill: QuickPicksFill? = when {
        quickPicksSource == QuickPicksSource.OFF -> null
        Unreleased.HOME_PIPELINE -> pipelineFill
        keptRowHeld && keptFill != null -> keptFill
        settledFill != null -> settledFill
        else -> keptFill
    }
    if (Unreleased.KEPT_QUICK_PICKS) LaunchedEffect(keptRowHeld, settledFill?.ids) {
        val settled = settledFill
        if (keptRowHeld && settled != null && settled.ids != keptFill?.ids) {
            viewModel.keepForNextStart(settled.shownSource, settled.ids, settled.yt)
            LoadTiming.mark("quick picks kept for the next start n=${settled.ids.size} first=${settled.ids.firstOrNull()}")
        }
    }
    var fingerOnHome by remember { mutableStateOf(false) }
    // Under Unreleased.HOME_PIPELINE the runner holds a different row back while a finger is on Home or a list moves:
    // Home itself, or one of its rows' grids.
    if (Unreleased.HOME_PIPELINE) LaunchedEffect(Unit) {
        try {
            snapshotFlow {
                fingerOnHome || lazylistState.isScrollInProgress || quickPicksLazyGridState.isScrollInProgress ||
                    discoverLazyGridState.isScrollInProgress || forgottenFavoritesLazyGridState.isScrollInProgress
            }.collect { viewModel.holdHome(it) }
        } finally {
            viewModel.holdHome(false)
        }
    }
    var heldFill by remember { mutableStateOf(liveFill) }
    if (Unreleased.KEPT_QUICK_PICKS) LaunchedEffect(liveFill) {
        val next = liveFill
        if (LoadTiming.on && next != null && !next.kept) LoadTiming.mark("quick picks live ready n=${next.ids.size} same=${next.ids == heldFill?.ids} kept=${heldFill?.kept}")
        // Under Unreleased.HOME_PIPELINE the runner has waited for the finger already.
        if (!Unreleased.HOME_PIPELINE && !KeptQuickPicks.swapsNow(heldFill?.ids, next?.ids, held = true)) {
            snapshotFlow { fingerOnHome || lazylistState.isScrollInProgress || quickPicksLazyGridState.isScrollInProgress }.first { !it }
            LoadTiming.mark("quick picks swapped n=${next?.ids?.size}")
        }
        heldFill = next
    }
    // In this very frame when it may be: a row on an empty place, or the same cards.
    val fill = if (!Unreleased.KEPT_QUICK_PICKS || KeptQuickPicks.swapsNow(heldFill?.ids, liveFill?.ids, held = true)) liveFill else heldFill
    if (Unreleased.KEPT_QUICK_PICKS) LaunchedEffect(fill?.ids) { if (fill != null) quickPicksLazyGridState.scrollToItem(0) }
    val shownPicks: List<MediaMetadata> = if (Unreleased.KEPT_QUICK_PICKS) {
        remember(fill) { fill?.let { f -> f.yt?.map { it.toMediaMetadata() } ?: f.local.map { it.toMediaMetadata() } }.orEmpty() }
    } else remember(ytQuickPicks, quickPicks, quickPicksSource, engineFallback) {
        ytQuickPicks?.takeIf { ytShelfShown }?.map { it.toMediaMetadata() }
            ?: quickPicks.orEmpty().map { it.toMediaMetadata() }
    }
    val shownSource = if (Unreleased.KEPT_QUICK_PICKS) fill?.shownSource ?: liveShownSource else liveShownSource
    if (Unreleased.KEPT_QUICK_PICKS) {
        // Only a row on screen, the empty text's included; never the skeleton.
        LaunchedEffect(fill) { if (fill != null) viewModel.quickPicksShown(fill.shownSource, shownPicks, kept = fill.kept, ytSongs = fill.yt) }
    } else {
        LaunchedEffect(shownPicks) { if (quickPicksSource != QuickPicksSource.OFF) viewModel.quickPicksShown(shownSource, shownPicks) }
    }
    // For the load timing on a test phone (LoadTiming): the frame Home is first drawn in, and the frames Quick picks'
    // skeleton and its cards first show in, as the list below decides them.
    val quickPicksCardsShown = if (Unreleased.KEPT_QUICK_PICKS) fill?.isEmpty == false else quickPicksSource != QuickPicksSource.OFF &&
        !(quickPicksLoading && ytQuickPicks?.takeIf { ytShelfShown } == null) &&
        (ytQuickPicks?.takeIf { ytShelfShown } != null || quickPicks.orEmpty().isNotEmpty())
    LaunchedEffect(Unit) { if (LoadTiming.on) { withFrameNanos { }; LoadTiming.mark("home first frame") } }
    LaunchedEffect(quickPicksCardsShown, quickPicksLoading, fill?.kept) {
        if (LoadTiming.on) {
            withFrameNanos { }
            LoadTiming.mark(if (quickPicksCardsShown) "quick picks shown n=${shownPicks.size} first=${shownPicks.firstOrNull()?.id} kept=${fill?.kept}" else "quick picks not shown, skeleton=$quickPicksLoading kept read=$keptQuickPicksRead")
        }
    }
    var showWhyThese by remember { mutableStateOf(false) }
    if (showWhyThese) WhyTheseDialog(viewModel = viewModel, navController = navController, onDismiss = { showWhyThese = false })
    val lifecycleOwner = LocalLifecycleOwner.current
    // What was just played leaves Quick picks when Home comes back into view, not under the finger.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.applyTidy() }
    }
    // Under Unreleased.NEW_ENGINE, a visit to Home: from Home in view until it is left (engine/Visits.kt).
    if (Unreleased.NEW_ENGINE) LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.homeVisitStarted(System.currentTimeMillis())
            try {
                awaitCancellation()
            } finally {
                viewModel.homeVisitEnded(System.currentTimeMillis())
            }
        }
    }
    LaunchedEffect(shownPicks, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                snapshotFlow {
                    // The grid knows its own viewport; Home's list says how much of the grid is on
                    // screen at all. Both have to agree before a card counts as seen.
                    val outer = lazylistState.layoutInfo
                    val holder = outer.visibleItemsInfo.firstOrNull { it.key == "quick_picks_grid" }
                        ?: return@snapshotFlow emptySet()
                    val info = quickPicksLazyGridState.layoutInfo
                    seenSlots(
                        cards = info.visibleItemsInfo.map { CardBox(it.index, it.offset.x, it.offset.y, it.size.width, it.size.height) },
                        rowViewportStart = info.viewportStartOffset, rowViewportEnd = info.viewportEndOffset,
                        rowTop = holder.offset, screenTop = outer.viewportStartOffset, screenBottom = outer.viewportEndOffset,
                    )
                }.collectLatest { slots ->
                    // When the row moved, so a card's time on screen ends where it left (0.13.5's recorder).
                    val at = System.currentTimeMillis()
                    if (slots.isEmpty()) { viewModel.quickPicksInView(emptySet(), at); return@collectLatest }
                    delay(500)   // cancelled by the next change, so only a settled row counts
                    slots.forEach(viewModel::quickPickSeen)
                    viewModel.quickPicksInView(slots, at)
                }
            } finally {
                // Home out of sight, or another row: every card's time on screen ends now.
                viewModel.quickPicksInView(emptySet(), System.currentTimeMillis())
            }
        }
    }

    // The Discover row is recorded and watched the same way, as a row of its own, and a new list
    // starts from its first column, as Quick picks does. Under Unreleased.HOME_PIPELINE its shelf is
    // followed without being read here, so a new row redraws the row and nothing above it.
    if (Unreleased.HOME_PIPELINE) LaunchedEffect(discoverState) {
        snapshotFlow { discoverState.value }.collectLatest { songs ->
            songs?.let { viewModel.discoverShown(it) }
            discoverLazyGridState.scrollToItem(0)
        }
    } else LaunchedEffect(discover) {
        discover?.let { viewModel.discoverShown(it) }
        discoverLazyGridState.scrollToItem(0)
    }
    if (Unreleased.HOME_PIPELINE) LaunchedEffect(discoverState, lifecycleOwner) {
        snapshotFlow { discoverState.value }.collectLatest { watchDiscover(lifecycleOwner, lazylistState, discoverLazyGridState, viewModel) }
    } else LaunchedEffect(discover, lifecycleOwner) {
        watchDiscover(lifecycleOwner, lazylistState, discoverLazyGridState, viewModel)
    }

    if (Unreleased.HOME_PIPELINE) LaunchedEffect(forgottenState) {
        snapshotFlow { forgottenState.value }.collectLatest { forgottenFavoritesLazyGridState.scrollToItem(0) }
    } else LaunchedEffect(forgottenFavorites) {
        forgottenFavoritesLazyGridState.scrollToItem(0)
    }

    // One component owns the gesture, the spinner and the animation between them.
    //
    // This was a pullToRefresh modifier on the box plus an Indicator placed by hand, which meant
    // two things animating one value and disagreeing about when to put it away: it would not
    // appear for a refresh nobody pulled for, and once made to appear it would not leave. The
    // library has a composable for exactly this and it should have been used from the start.
    // That composable as the library writes it, with the pull standing aside while Android takes a
    // long screenshot, which took the screenshot's scrolling for a pull (LongScreenshots.kt).
    //
    // A pull's circle ends with its row on screen (KeptQuickPicks.circleTurns): the view model stops
    // it once the row is settled, and a different row may still wait here for the finger to leave Home.
    var pulled by remember { mutableStateOf(false) }
    val circle = KeptQuickPicks.circleTurns(isRefreshing, pulled, fill?.ids, liveFill?.ids)
    LaunchedEffect(circle) { if (!circle) pulled = false }
    // For the load timing on a test phone (LoadTiming): the frame each Quick picks row is first drawn in, and the circle
    // coming and going, so a pull is timed to the row it brought and a start shows whether the circle turned.
    LaunchedEffect(fill?.ids, fill?.kept) {
        val drawn = fill
        if (LoadTiming.on && drawn != null) { withFrameNanos { }; LoadTiming.mark("quick picks drawn n=${drawn.ids.size} first=${drawn.ids.firstOrNull()} kept=${drawn.kept}") }
    }
    LaunchedEffect(circle) { if (LoadTiming.on) { withFrameNanos { }; LoadTiming.mark("home circle $circle") } }
    QuietPullToRefreshBox(
        isRefreshing = circle,
        onRefresh = { pulled = true; viewModel.pullToRefresh() },
        state = pullRefreshState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            // Under the search bar, which the scaffold draws over the top of this box.
            Indicator(
                isRefreshing = circle,
                state = pullRefreshState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = AppBarHeight),
            )
        },
    ) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart
    ) {
        val listThumbnailSize = (ListThumbnailSize.value * density.density).roundToInt()

        // A card's width (homeCardWidth) in the row it is really in: Home's width less what the list and the row keep
        // clear of either side, the rail, a cutout and the bars, which they take off as padding.
        val layoutDirection = LocalLayoutDirection.current
        val rowSides = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)
            .add(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
        val rowWidth = maxWidth - with(density) {
            (rowSides.getLeft(this, layoutDirection) + rowSides.getRight(this, layoutDirection)).toDp()
        }
        val horizontalLazyGridItemWidth = homeCardWidth(window = maxWidth, row = rowWidth)
        // Its share of the row, which the snaps below place it by: a fling stops with a card at the row's start.
        val horizontalLazyGridItemWidthFactor = horizontalLazyGridItemWidth / rowWidth
        // Each row's snap made again whenever a column's share of the width changes: kept from Home's first
        // drawing, a Home first drawn on its side (two columns, 0.475) went on snapping upright as if the
        // columns were half as wide, and a fling stopped a quarter column in, the first column cut at the
        // left (his S25U, 15 and 18 Nov 2026). The realign below only fixed the position until the next fling.
        val quickPicksSnapLayoutInfoProvider = remember(quickPicksLazyGridState, horizontalLazyGridItemWidthFactor) {
            SnapLayoutInfoProvider(
                lazyGridState = quickPicksLazyGridState,
                positionInLayout = { layoutSize, itemSize ->
                    (layoutSize * horizontalLazyGridItemWidthFactor / 2f - itemSize / 2f)
                }
            )
        }
        val discoverSnapLayoutInfoProvider = remember(discoverLazyGridState, horizontalLazyGridItemWidthFactor) {
            SnapLayoutInfoProvider(
                lazyGridState = discoverLazyGridState,
                positionInLayout = { layoutSize, itemSize ->
                    (layoutSize * horizontalLazyGridItemWidthFactor / 2f - itemSize / 2f)
                }
            )
        }
        val forgottenFavoritesSnapLayoutInfoProvider = remember(forgottenFavoritesLazyGridState, horizontalLazyGridItemWidthFactor) {
            SnapLayoutInfoProvider(
                lazyGridState = forgottenFavoritesLazyGridState,
                positionInLayout = { layoutSize, itemSize ->
                    (layoutSize * horizontalLazyGridItemWidthFactor / 2f - itemSize / 2f)
                }
            )
        }

        // A column is as wide as the screen, so after a turn the scroll offset a row kept belonged to
        // the other width and left it halfway through a column (snapping only acts after a fling).
        // Back to a whole column, the same first one the person was looking at, whenever the width changes.
        LaunchedEffect(horizontalLazyGridItemWidth) {
            listOf(quickPicksLazyGridState, discoverLazyGridState, forgottenFavoritesLazyGridState).forEach { state ->
                state.scrollToItem(state.firstVisibleItemIndex)
            }
        }

        ScrollToTopManager(navController, lazylistState)
        val tilesBeside = LocalLandscape.current.wide
        LazyColumn(
            state = lazylistState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            modifier = if (Unreleased.KEPT_QUICK_PICKS) Modifier.fingerOn { fingerOnHome = it } else Modifier,
        ) {
            item(key = "tiles", contentType = "tiles") {
                Row(
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .animateItem()
                ) {
                    // Upright each tile has an equal share of the row, its title under its icon.
                    // On its side a share of the row is 200dp, and the row a quarter of the
                    // height, and on a tablet on its side the tiles stood 286dp apart: there they
                    // are pills at the start, title beside icon.
                    val tile = if (tilesBeside) Modifier else Modifier.weight(1f)
                    // One size for the titles: the smallest that any of them needs.
                    val titleSize = remember { SameTextSize() }
                    NavigationTile(
                        title = stringResource(R.string.history),
                        icon = Icons.Rounded.History,
                        onClick = { navController.navigate("history") },
                        modifier = tile.tourTarget(Tour.HISTORY),
                        beside = tilesBeside,
                        titleSize = titleSize,
                    )

                    NavigationTile(
                        title = stringResource(R.string.stats),
                        icon = Icons.AutoMirrored.Rounded.TrendingUp,
                        onClick = { navController.navigate("stats") },
                        modifier = tile,
                        beside = tilesBeside,
                        titleSize = titleSize,
                    )

                    if (localLibEnable) {
                        NavigationTile(
                            title = stringResource(R.string.scanner_local_title),
                            icon = Icons.Rounded.SdCard,
                            onClick = {
                                navController.navigate("settings/local")
                            },
                            modifier = tile,
                            beside = tilesBeside,
                            titleSize = titleSize,
                        )
                    }

                    NavigationTile(
                        title = stringResource(R.string.account),
                        icon = Icons.Rounded.Person,
                        onClick = {
                            navController.navigate("account")
                        },
                        modifier = tile,
                        beside = tilesBeside,
                        titleSize = titleSize,
                    )

                    if (togetherAvailable) {
                        NavigationTile(
                            title = stringResource(R.string.together_title),
                            icon = Icons.Rounded.Group,
                            onClick = { showTogether = true },
                            modifier = tile.tourTarget(Tour.HOME_TOGETHER),
                            beside = tilesBeside,
                            titleSize = titleSize,
                        )
                    }
                }
            }

            item(key = "chips", contentType = "chips") {
                // With a kept row the last feed's chips stand in until this one's, so Quick picks below does not drop.
                ChipsRow(
                    chips = (homePage?.chips ?: if (Unreleased.KEPT_QUICK_PICKS) keptChips else null)?.mapNotNull { it to it.title } ?: emptyList(),
                    currentValue = selectedChip,
                    onValueUpdate = {
                        viewModel.toggleChip(it)
                    }
                )
            }



            // The year's InterTune Recap in its season, from its reveal day to the end of January:
            // the banner at the top of Settings, the same. First of the notes here, as it comes
            // once a year and the others can wait under it.
            recapYear?.let { year ->
                item(key = "recap_banner") {
                    RecapBanner(year, Modifier.animateItem().padding(horizontal = 12.dp, vertical = 8.dp))
                }
            }

            // Same slot reasoning as the poll banner below: above Quick picks, below the chips.
            // Shown only while YouTube is actually refusing this connection, and it takes itself
            // away when the back-off expires.
            item(key = "throttle_banner") {
                ThrottleBanner(modifier = Modifier.animateItem())
            }

            // Where YouTube Music has no free plan, why Home and Search have no songs, albums or
            // mixes (#68). Shown only while YouTube sees the connection there, until Done.
            item(key = "region_note") {
                RegionNoteIfClosed(modifier = Modifier.animateItem())
            }

            // Why search, radios or Home's songs from YouTube stopped loading, where that is clear:
            // a sign-in YouTube no longer accepts, or a connection that does not reach it. Shown
            // from the last such failure anywhere in the app (YouTubeTrouble) until something says
            // otherwise. Signing in again reloads this page by itself.
            item(key = "why_stopped", contentType = "why_stopped") {
                WhyStoppedNoteIfAny(
                    onSignIn = { navController.navigate("login") },
                    onRetry = { viewModel.refresh(force = true) },
                    modifier = Modifier.animateItem(),
                )
            }

            // What is new since an update, for somebody back after one. First of the three that
            // can stand here, by the rule the announcement's comment gives below: one line from
            // the app itself costs the least attention of them.
            welcomeCard?.let { card ->
                item(key = "welcome_card") {
                    WelcomeBanner(
                        card = card,
                        onSee = onWelcomeSee,
                        onDismiss = onWelcomeDismiss,
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            // A report kept before an update, asked about on the first open after it, beside the welcome back card
            // (Unreleased.UPDATE_FIRST). Nothing is drawn without one.
            if (Unreleased.UPDATE_FIRST) {
                item(key = "waiting_report", contentType = "waiting_report") {
                    WaitingReportCardIfAny(Modifier.animateItem())
                }
            }

            // A word from the app itself too, so beside the card above and ahead of the two below.
            // Forgotten as it is first drawn: it is said once, and stays up until it is answered.
            if (autoBlockerNote) {
                item(key = "auto_blocker_note") {
                    LaunchedEffect(Unit) { onAutoBlockerNoteShown() }
                    AutoBlockerNote(
                        onOpen = onAutoBlockerNoteOpen,
                        onDone = onAutoBlockerNoteDone,
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            // Above Quick picks and below the chips: visible without being in the way, and it
            // scrolls off with everything else rather than pinning itself to the top.
            // Above the question, because a notice is read once and a question is answered once,
            // and the one that costs less attention should come first. Both can be present.
            pendingAnnouncement?.let { note ->
                item(key = "announcement_banner") {
                    AnnouncementBanner(
                        announcement = note,
                        onOpen = { showAnnouncement = true },
                        onDismiss = { scope.launch { pollChecker.dismissAnnouncement(note.id) } },
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            pendingPoll?.let { poll ->
                item(key = "poll_banner") {
                    PollBanner(
                        poll = poll,
                        onOpen = { showPoll = true },
                        onDismiss = { scope.launch { pollChecker.dismiss(poll.id) } },
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            // Same four-row grid whichever list fills it.
            //
            // The setting is read here as well as in the view model, on purpose. The view model
            // only ever fills ytQuickPicks on the YouTube source, but "only ever filled" is not the
            // same as "empty right now": a stale shelf from before the setting changed used to
            // survive here and draw YouTube's songs under the Quick picks heading while the setting
            // read Your library. On this source the row is the app's own recommendations or
            // nothing, and now no ordering inside the load can change that.
            //
            // The YouTube source does fall back to the local list, because YouTube sends no shelf
            // at all while signed out.
            val ytPicks = if (Unreleased.KEPT_QUICK_PICKS) fill?.yt else ytQuickPicks?.takeIf { ytShelfShown }
            val localPicks = if (Unreleased.KEPT_QUICK_PICKS) fill?.local.orEmpty() else quickPicks.orEmpty()

            // Skeleton while the answer is still being worked out, including during a pull to
            // refresh, so the row visibly reloads rather than sitting on the previous songs. The
            // same grid, filled with placeholders, so nothing shifts size when the songs arrive.
            if (quickPicksSource == QuickPicksSource.OFF) {
                // Nothing: the listener turned the row off.
            } else if (if (Unreleased.KEPT_QUICK_PICKS) fill == null else quickPicksLoading && ytPicks == null) {
                item(key = "quick_picks_title", contentType = HOME_TITLE) {
                    NavigationTitle(
                        title = stringResource(R.string.quick_picks),
                        modifier = Modifier.animateItem()
                    )
                }
                // The engine's chips stay put while its row builds, so they do not drop in with the
                // songs and push the page down, and a chip can be picked before the row arrives.
                if (quickPicksSource.hasChips && engineFallback == 0) {
                    item(key = "context_chips") {
                        ContextChipRow(
                            viewModel = viewModel,
                            modifier = Modifier.animateItem().tourTarget(Tour.QUICK_PICKS_CHIPS),
                        )
                    }
                }
                // While the kept row is read, a few milliseconds as Home opens, the grid's place stays
                // empty rather than shimmer for a frame or two before the songs.
                if (Unreleased.KEPT_QUICK_PICKS && !keptQuickPicksRead) item(key = "quick_picks_loading", contentType = "quick_picks_reading") {
                    Box(modifier = Modifier.fillMaxWidth().height(ListItemHeight * 4).animateItem())
                } else item(key = "quick_picks_loading", contentType = "quick_picks_loading") {
                    LazyHorizontalGrid(
                        rows = GridCells.Fixed(4),
                        userScrollEnabled = false,
                        contentPadding = WindowInsets.systemBars
                            .only(WindowInsetsSides.Horizontal)
                            .asPaddingValues(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(ListItemHeight * 4)
                            .shimmer()
                            .animateItem()
                    ) {
                        items(6) {
                            ListItemPlaceHolder(
                                modifier = Modifier.width(horizontalLazyGridItemWidth)
                            )
                        }
                    }
                }
            } else {
                // The heading is unconditional. Both sources put Quick picks at the top of Home;
                // all that differs is where its songs come from. Dropping the whole block when the
                // chosen source has nothing to show made the row look like it had been taken away,
                // when the truth is just that it has not been filled yet.
                item(key = "quick_picks_title", contentType = HOME_TITLE) {
                    NavigationTitle(
                        title = stringResource(R.string.quick_picks),
                        onClick = if ((quickPicksSource == QuickPicksSource.ENGINE || quickPicksSource == QuickPicksSource.COMPARE) && engineFallback == 0) ({ showWhyThese = true }) else null,
                        label = when (quickPicksLabelKind(quickPicksSource, if (Unreleased.KEPT_QUICK_PICKS) fill?.engineFallback ?: engineFallback else engineFallback, ytPicksShown = ytPicks != null, localPicksNonEmpty = localPicks.isNotEmpty(), leaning = leanState?.heading != null)) {
                            QuickPicksLabelKind.TRY_BOTH -> stringResource(R.string.quick_picks_try_both_label)
                            QuickPicksLabelKind.LIBRARY -> stringResource(R.string.quick_picks_showing_library)
                            QuickPicksLabelKind.YOUTUBE -> stringResource(R.string.quick_picks_showing_youtube)
                            QuickPicksLabelKind.LEAN -> leanState?.let { leanHeadingText(it) }
                            QuickPicksLabelKind.NONE -> null
                        },
                        modifier = Modifier.animateItem()
                    )
                }

                if (quickPicksSource.hasChips && engineFallback == 0) {
                    item(key = "context_chips") {
                        ContextChipRow(
                            viewModel = viewModel,
                            modifier = Modifier.animateItem().tourTarget(Tour.QUICK_PICKS_CHIPS),
                        )
                    }
                }
                if (ytPicks != null || localPicks.isNotEmpty()) {
                    item(key = "quick_picks_grid", contentType = HOME_SONG_GRID) {
                        LazyHorizontalGrid(
                            state = quickPicksLazyGridState,
                            rows = GridCells.Fixed(4),
                            flingBehavior = rememberSnapFlingBehavior(quickPicksSnapLayoutInfoProvider),
                            contentPadding = WindowInsets.systemBars
                                .only(WindowInsetsSides.Horizontal)
                                .asPaddingValues(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ListItemHeight * 4)
                                .animateItem()
                        ) {
                            // Same grid either way. Only which list fills it differs.
                            if (ytPicks != null) {
                                itemsIndexed(
                                    items = ytPicks,
                                    key = { _, it -> it.id }
                                ) { slot, song ->
                                    // The song's menu, from a long press or the row's dots: YouTube's
                                    // picks had no dots while the library's rows beside them did.
                                    val openMenu = {
                                        menuState.show {
                                            YouTubeSongMenu(
                                                song = song,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                                onExclude = if (Unreleased.ENGINE) ({ kind, reason -> viewModel.excludeYt(song, kind, reason) }) else null
                                            )
                                        }
                                    }
                                    YouTubeListItem(
                                        item = song,
                                        isActive = song.id == mediaMetadata?.id,
                                        isPlaying = isPlaying,
                                        trailingContent = {
                                            IconButton(
                                                onClick = {
                                                    openMenu()
                                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Rounded.MoreVert,
                                                    contentDescription = stringResource(R.string.options)
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .width(horizontalLazyGridItemWidth)
                                            .combinedClickable(
                                                onClick = {
                                                    if (song.id == mediaMetadata?.id) {
                                                        playerConnection.togglePlayPause()
                                                    } else {
                                                        val tappedAt = System.currentTimeMillis()
                                                        viewModel.quickPickTapped(slot, tappedAt)
                                                        playerConnection.playQueue(
                                                            YouTubeQueue.radio(song.toMediaMetadata()),
                                                            isRadio = true,
                                                            origin = PlayOrigin.QUICK_PICKS,
                                                            originSlot = slot,
                                                            tappedAt = tappedAt,
                                                            discoverRow = viewModel.quickPickKeepsToNeverHeard(shownSource),
                                                        )
                                                    }
                                                },
                                                onLongClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    openMenu()
                                                }
                                            )
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = localPicks,
                                    key = { _, it -> it.id }
                                ) { slot, originalSong ->
                                    SongListItem(
                                        song = originalSong,
                                        navController = navController,

                                        isActive = originalSong.id == mediaMetadata?.id,
                                        isPlaying = isPlaying,
                                        inSelectMode = null,
                                        isSelected = false,
                                        onSelectedChange = {},
                                        swipeEnabled = false,

                                        thumbnailSize = listThumbnailSize,
                                        caption = if (showReasons && (shownSource == 2 || shownSource == 3)) engineReasons[originalSong.id]?.firstOrNull()?.let { reasonText(it) } else null,
                                        onExclude = if (Unreleased.ENGINE) ({ kind, reason -> viewModel.excludeSong(originalSong, kind, reason) }) else null,
                                        onPlay = {
                                            val tappedAt = System.currentTimeMillis()
                                            viewModel.quickPickTapped(slot, tappedAt)
                                            playerConnection.playQueue(
                                                YouTubeQueue.radio(originalSong.toMediaMetadata()),
                                                isRadio = true,
                                                origin = PlayOrigin.QUICK_PICKS,
                                                originSlot = slot,
                                                tappedAt = tappedAt,
                                                // The row built under Discover: its queue too holds only songs never heard.
                                                discoverRow = viewModel.quickPickKeepsToNeverHeard(shownSource),
                                            )
                                        },
                                        modifier = Modifier.width(horizontalLazyGridItemWidth)
                                    )
                                }
                            }
                        }
                    }
            
                } else {
                    // Nothing to show yet. On Your library that means nothing has been played for
                    // the recommendations to be built from, which is what this string has said
                    // since upstream wrote it, in 43 languages, without ever being rendered.
                    item(key = "quick_picks_empty", contentType = "quick_picks_empty") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ListItemHeight * 2)
                                .animateItem()
                        ) {
                            Text(
                                text = stringResource(R.string.quick_picks_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 32.dp)
                            )
                        }
                    }
                }
            }

            // Under Unreleased.HOME_PIPELINE the list asks only whether the row is there, and its songs are read in its
            // grid's own item, so an answer for Discover redraws that item alone; without it, as the list was laid out.
            if (if (Unreleased.HOME_PIPELINE) discoverThere else !discover.isNullOrEmpty()) {
                val listed = if (Unreleased.HOME_PIPELINE) null else discover
                item(key = "discover_title", contentType = HOME_TITLE) {
                    NavigationTitle(
                        title = stringResource(R.string.discover_something_new),
                        modifier = Modifier.animateItem()
                    )
                }

                item(key = "discover_grid", contentType = HOME_SONG_GRID) {
                    val discover = (if (Unreleased.HOME_PIPELINE) discoverState.value else listed).orEmpty().ifEmpty { return@item }
                    val rows = min(4, discover.size)
                    LazyHorizontalGrid(
                        state = discoverLazyGridState,
                        rows = GridCells.Fixed(rows),
                        flingBehavior = rememberSnapFlingBehavior(discoverSnapLayoutInfoProvider),
                        contentPadding = WindowInsets.systemBars
                            .only(WindowInsetsSides.Horizontal)
                            .asPaddingValues(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(ListItemHeight * rows)
                            .animateItem()
                    ) {
                        itemsIndexed(
                            items = discover,
                            key = { _, song -> song.id }
                        ) { slot, originalSong ->
                            SongListItem(
                                song = originalSong,
                                navController = navController,

                                isActive = originalSong.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                inSelectMode = null,
                                isSelected = false,
                                onSelectedChange = {},
                                swipeEnabled = false,

                                thumbnailSize = listThumbnailSize,
                                caption = if (showReasons) discoverReasons[originalSong.id]?.let { reasonText(it) } else null,
                                onExclude = if (Unreleased.ENGINE) ({ kind, reason -> viewModel.excludeSong(originalSong, kind, reason) }) else null,
                                // A radio from the song, as Quick picks starts one.
                                onPlay = {
                                    val tappedAt = System.currentTimeMillis()
                                    viewModel.discoverTapped(slot, tappedAt)
                                    playerConnection.playQueue(
                                        YouTubeQueue.radio(originalSong.toMediaMetadata()),
                                        isRadio = true,
                                        origin = PlayOrigin.DISCOVER,
                                        originSlot = slot,
                                        tappedAt = tappedAt,
                                    )
                                },
                                modifier = Modifier.width(horizontalLazyGridItemWidth)
                            )
                        }
                    }
                }
            }

            if (if (Unreleased.HOME_PIPELINE) forgottenThere else !forgottenFavorites.isNullOrEmpty()) {
                val listed = if (Unreleased.HOME_PIPELINE) null else forgottenFavorites
                item(key = "forgotten_title", contentType = HOME_TITLE) {
                    NavigationTitle(
                        title = stringResource(R.string.forgotten_favorites),
                        modifier = Modifier.animateItem()
                    )
                }

                item(key = "forgotten_grid", contentType = HOME_SONG_GRID) {
                    val forgottenFavorites = (if (Unreleased.HOME_PIPELINE) forgottenState.value else listed).orEmpty().ifEmpty { return@item }
                    val queueTitle = stringResource(R.string.forgotten_favorites)
                    // take min in case list size is less than 4
                    val rows = min(4, forgottenFavorites.size)
                    LazyHorizontalGrid(
                        state = forgottenFavoritesLazyGridState,
                        rows = GridCells.Fixed(rows),
                        flingBehavior = rememberSnapFlingBehavior(forgottenFavoritesSnapLayoutInfoProvider),
                        contentPadding = WindowInsets.systemBars
                            .only(WindowInsetsSides.Horizontal)
                            .asPaddingValues(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(ListItemHeight * rows)
                            .animateItem()
                    ) {
                        itemsIndexed(
                            items = forgottenFavorites,
                            key = { _, song -> song.id }
                        ) { index, originalSong ->
                            SongListItem(
                                song = originalSong,
                                navController = navController,

                                isActive = originalSong.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                inSelectMode = null,
                                isSelected = false,
                                onSelectedChange = {},
                                swipeEnabled = false,

                                thumbnailSize = listThumbnailSize,
                                onPlay = {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = queueTitle,
                                            items = forgottenFavorites.map { it.toMediaMetadata() },
                                            startIndex = index,
                                            songPicked = true,
                                        ),
                                        origin = PlayOrigin.HOME_ROW,
                                    )
                                },
                                modifier = Modifier.width(horizontalLazyGridItemWidth)
                            )
                        }
                    }
                }
            }

            if (if (Unreleased.HOME_PIPELINE) keepListeningThere else !keepListening.isNullOrEmpty()) {
                val listed = if (Unreleased.HOME_PIPELINE) null else keepListening
                item(key = "keep_title", contentType = HOME_TITLE) {
                    NavigationTitle(
                        title = stringResource(R.string.keep_listening),
                        modifier = Modifier.animateItem()
                    )
                }

                item(key = "keep_grid", contentType = "keep_grid") {
                    val keepListening = (if (Unreleased.HOME_PIPELINE) keepListeningState.value else listed).orEmpty().ifEmpty { return@item }
                    val rows = if (keepListening.size > 6) 2 else 1
                    LazyHorizontalGrid(
                        state = rememberLazyGridState(),
                        rows = GridCells.Fixed(rows),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((GridThumbnailHeight + 24.dp + with(LocalDensity.current) {
                                MaterialTheme.typography.bodyLarge.lineHeight.toDp() * 2 +
                                        MaterialTheme.typography.bodyMedium.lineHeight.toDp() * 2
                            }) * rows)
                            .animateItem()
                    ) {
                        items(keepListening, key = { localKey(it) }, contentType = { localKind(it) }) {
                            localGridItem(it, stringResource(R.string.keep_listening))
                        }
                    }
                }
            }

            // The playlists ListenBrainz made for the connected account (Unreleased.LB_RECS), under the rows made
            // from the listener's own listening here, each played from its first song.
            listenBrainzShelf.takeIf { Unreleased.LB_RECS && it.isNotEmpty() }?.let { shelf ->
                item(key = "listenbrainz_title", contentType = HOME_TITLE) {
                    NavigationTitle(
                        title = stringResource(R.string.listenbrainz_recs_title),
                        modifier = Modifier.animateItem()
                    )
                }

                item(key = "listenbrainz_row", contentType = HOME_ROW) {
                    ListenBrainzShelf(
                        playlists = shelf,
                        onPlay = { playlist ->
                            playerConnection.playQueue(
                                ListQueue(
                                    title = playlist.name,
                                    items = playlist.songs.map { it.toMediaMetadata() },
                                ),
                                origin = PlayOrigin.HOME_ROW,
                            )
                        },
                        modifier = Modifier.animateItem()
                    )
                }
            }

            if (if (Unreleased.HOME_PIPELINE) playlistsThere else !accountPlaylists.isNullOrEmpty()) {
                val listed = if (Unreleased.HOME_PIPELINE) null else accountPlaylists
                item(key = "account_title", contentType = HOME_TITLE) {
                    NavigationTitle(
                        title = stringResource(R.string.your_youtube_playlists),
                        onClick = {
                            navController.navigate("account")
                        },
                        modifier = Modifier.animateItem()
                    )
                }

                item(key = "account_row", contentType = HOME_ROW) {
                    val accountPlaylists = (if (Unreleased.HOME_PIPELINE) playlistsState.value else listed).orEmpty().ifEmpty { return@item }
                    LazyRow(
                        contentPadding = WindowInsets.systemBars
                            .only(WindowInsetsSides.Horizontal)
                            .asPaddingValues(),
                        modifier = Modifier.animateItem()
                    ) {
                        items(
                            items = accountPlaylists,
                            key = { it.id },
                        ) { item ->
                            ytGridItem(item)
                        }
                    }
                }
            }

            // Under Unreleased.HOME_PIPELINE the list asks only how many rows Similar to has, and each reads its own in its
            // items; without it, as the list was laid out.
            val similarListed = if (Unreleased.HOME_PIPELINE) null else similarRecommendations
            repeat(if (Unreleased.HOME_PIPELINE) similarRowCount else similarListed?.size ?: 0) { index ->
                item(key = "similar_title:$index", contentType = HOME_TITLE) {
                    val it = (if (Unreleased.HOME_PIPELINE) similarState.value else similarListed)?.getOrNull(index) ?: return@item
                    NavigationTitle(
                        label = stringResource(R.string.similar_to),
                        title = it.title.title,
                        thumbnail = it.title.thumbnailUrl?.let { thumbnailUrl ->
                            {
                                val shape =
                                    if (it.title is Artist) CircleShape else RoundedCornerShape(
                                        ThumbnailCornerRadius
                                    )
                                AsyncImage(
                                    model = thumbnailUrl,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(ListThumbnailSize)
                                        .clip(shape)
                                )
                            }
                        },
                        onClick = {
                            when (it.title) {
                                is Song -> navController.navigate("album/${it.title.album!!.id}")
                                is Album -> navController.navigate("album/${it.title.id}")
                                is Artist -> navController.navigate("artist/${it.title.id}")
                                is Playlist -> {}
                            }
                        },
                        modifier = Modifier.animateItem()
                    )
                }

                item(key = "similar_row:$index", contentType = HOME_ROW) {
                    val it = (if (Unreleased.HOME_PIPELINE) similarState.value else similarListed)?.getOrNull(index) ?: return@item
                    LazyRow(
                        contentPadding = WindowInsets.systemBars
                            .only(WindowInsetsSides.Horizontal)
                            .asPaddingValues(),
                        modifier = Modifier.animateItem()
                    ) {
                        // By place as well as by id: a shelf may hold the same item twice.
                        itemsIndexed(it.items, key = { i, item -> "$i:${item.id}" }, contentType = { _, item -> ytKind(item) }) { _, item ->
                            ytGridItem(item)
                        }
                    }
                }
            }

            // The feed's rows the same way: under Unreleased.HOME_PIPELINE the list asks how many there are and whether more
            // follow, and each row reads its own, so a page scrolled in redraws only the rows it adds.
            val feedListed = if (Unreleased.HOME_PIPELINE) null else homePage
            repeat(if (Unreleased.HOME_PIPELINE) feedRowCount else feedListed?.sections?.size ?: 0) { index ->
                item(key = "home_title:$index", contentType = HOME_TITLE) {
                    val it = (if (Unreleased.HOME_PIPELINE) feedState.value else feedListed)?.sections?.getOrNull(index) ?: return@item
                    NavigationTitle(
                        title = it.title,
                        label = it.label,
                        thumbnail = it.thumbnail?.let { thumbnailUrl ->
                            {
                                val shape =
                                    if (it.endpoint?.isArtistEndpoint == true) CircleShape else RoundedCornerShape(
                                        ThumbnailCornerRadius
                                    )
                                AsyncImage(
                                    model = thumbnailUrl,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(ListThumbnailSize)
                                        .clip(shape)
                                )
                            }
                        },
                        onClick = it.endpoint?.browseId?.let { browseId ->
                            {
                                if (browseId == "FEmusic_moods_and_genres")
                                    navController.navigate("mood_and_genres")
                                else
                                    navController.navigate("browse/$browseId")
                            }
                        },
                        modifier = Modifier.animateItem()
                    )
                }

                item(key = "home_row:$index", contentType = HOME_ROW) {
                    val it = (if (Unreleased.HOME_PIPELINE) feedState.value else feedListed)?.sections?.getOrNull(index) ?: return@item
                    LazyRow(
                        contentPadding = WindowInsets.systemBars
                            .only(WindowInsetsSides.Horizontal)
                            .asPaddingValues(),
                        modifier = Modifier.animateItem()
                    ) {
                        // By place as well as by id: a shelf may hold the same item twice.
                        itemsIndexed(it.items, key = { i, item -> "$i:${item.id}" }, contentType = { _, item -> ytKind(item) }) { _, item ->
                            ytGridItem(item)
                        }
                    }
                }
            }

            if (if (Unreleased.HOME_PIPELINE) feedGoesOn else homePage?.continuation != null && homePage?.sections?.isNotEmpty() == true) {
                item(key = "home_more", contentType = HOME_SHIMMER) {
                    ShimmerHost(
                        modifier = Modifier.animateItem()
                    ) {
                        TextPlaceholder(
                            height = 36.dp,
                            modifier = Modifier
                                .padding(12.dp)
                                .width(250.dp),
                        )
                        LazyRow {
                            items(4) {
                                GridItemPlaceHolder()
                            }
                        }
                    }
                }
            }

            if (if (Unreleased.HOME_PIPELINE) moodsThere else explorePage?.moodAndGenres != null) {
                val listed = if (Unreleased.HOME_PIPELINE) null else explorePage?.moodAndGenres
                item(key = "moods_title", contentType = HOME_TITLE) {
                    NavigationTitle(
                        title = stringResource(R.string.mood_and_genres),
                        onClick = {
                            navController.navigate("mood_and_genres")
                        },
                        modifier = Modifier.animateItem()
                    )
                }
                item(key = "moods_grid", contentType = "moods_grid") {
                    val moodAndGenres = (if (Unreleased.HOME_PIPELINE) exploreState.value?.moodAndGenres else listed) ?: return@item
                    LazyHorizontalGrid(
                        rows = GridCells.Fixed(4),
                        contentPadding = PaddingValues(6.dp),
                        modifier = Modifier
                            .height((MoodAndGenresButtonHeight + 12.dp) * 4 + 12.dp)
                            .animateItem()
                    ) {
                        itemsIndexed(moodAndGenres, key = { i, it -> "$i:${it.title}" }, contentType = { _, _ -> "mood" }) { _, it ->
                            MoodAndGenresButton(
                                title = it.title,
                                onClick = {
                                    navController.navigate("youtube_browse/${it.endpoint.browseId}?params=${it.endpoint.params}")
                                },
                                modifier = Modifier
                                    .padding(6.dp)
                                    .width(180.dp)
                            )
                        }
                    }
                }
            }

            if (isLoading) {
                item(key = "loading", contentType = HOME_SHIMMER) {
                    ShimmerHost(
                        modifier = Modifier.animateItem()
                    ) {
                        TextPlaceholder(
                            height = 36.dp,
                            modifier = Modifier
                                .padding(12.dp)
                                .width(250.dp),
                        )
                        LazyRow {
                            items(4) {
                                GridItemPlaceHolder()
                            }
                        }
                    }
                }
            }
        }
        LazyColumnScrollbar(
            state = lazylistState,
        )

        HideOnScrollFAB(
            visible = if (Unreleased.HOME_PIPELINE) shuffleThere else allLocalItems.isNotEmpty() || allYtItems.isNotEmpty(),
            lazyListState = lazylistState,
            icon = Icons.Rounded.Casino,
            contentDescription = stringResource(R.string.home_play_at_random),
            onClick = {
                val local = when {
                    allLocalItems.isNotEmpty() && allYtItems.isNotEmpty() -> Random.nextFloat() < 0.5
                    allLocalItems.isNotEmpty() -> true
                    else -> false
                }
                if (local) {
                    when (val luckyItem = allLocalItems.random()) {
                        is Song -> playerConnection.playQueue(
                            YouTubeQueue.radio(luckyItem.toMediaMetadata()),
                            isRadio = true
                        )

                        is Album -> {
                            scope.launch(Dispatchers.IO) {
                                val songs = database.albumSongs(luckyItem.id).first()
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = luckyItem.title,
                                        items = songs.map(Song::toMediaMetadata)
                                    ),
                                    origin = PlayOrigin.HOME_ROW,
                                )
                            }
                        }
                        // not possible, already filtered out
                        is Artist -> {}
                        is Playlist -> {}
                    }
                } else {
                    when (val luckyItem = allYtItems.random()) {
                        is SongItem -> playerConnection.playQueue(
                            YouTubeQueue.radio(luckyItem.toMediaMetadata()),
                            isRadio = true
                        )

                        is AlbumItem -> playerConnection.playQueue(
                            YouTubeAlbumRadio(luckyItem.playlistId),
                            isRadio = true
                        )

                        is ArtistItem -> luckyItem.radioEndpoint?.let {
                            playerConnection.playQueue(YouTubeQueue(it), isRadio = true)
                        }

                        is PlaylistItem -> luckyItem.playEndpoint?.let {
                            playerConnection.playQueue(YouTubeQueue(it), isRadio = true)
                        }
                    }
                }
            }
        )

        // Below the search bar, not behind it.
    }
    }

    // Its own dialog, not inside the poll's. Nested there it only ever drew while a poll was open,
    // so with no poll pending, which is the usual case, tapping the banner did nothing and the
    // announcement's text and link could not be reached at all.
    if (showAnnouncement) {
        pendingAnnouncement?.let { note ->
            LaunchedEffect(note.id) { pollChecker.viewed(note.id, note.text.title, isAnnouncement = true) }
            AnnouncementDialog(
                announcement = note,
                onDismiss = {
                    showAnnouncement = false
                    // Opening it is what deals with it; it does not come back tomorrow.
                    scope.launch { pollChecker.dismissAnnouncement(note.id) }
                },
            )
        }
    }

    // Only ever opened by tapping the banner. Closing without answering leaves the question
    // unanswered rather than marking it dealt with, so the banner stays until it is dismissed.
    pendingPoll?.takeIf { showPoll }?.let { poll ->
        LaunchedEffect(poll.id) { pollChecker.viewed(poll.id, poll.question, isAnnouncement = false) }
        PollDialog(
            poll = poll,
            onSubmit = { chosen, otherText ->
                showPoll = false
                scope.launch { pollChecker.answer(poll, chosen, otherText) }
            },
            onClose = { showPoll = false },
        )
    }
}

/**
 * The Discover row's cards watched while Home is resumed: each one seen once it has been at least half visible for half a
 * second, and how long each stays in view, as Quick picks' are. Started again for each new row, which ends the last one's
 * times (the finally).
 */
private suspend fun watchDiscover(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    lazylistState: androidx.compose.foundation.lazy.LazyListState,
    discoverLazyGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    viewModel: HomeViewModel,
) {
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        try {
            snapshotFlow {
                val outer = lazylistState.layoutInfo
                val holder = outer.visibleItemsInfo.firstOrNull { it.key == "discover_grid" }
                    ?: return@snapshotFlow emptySet()
                val info = discoverLazyGridState.layoutInfo
                seenSlots(
                    cards = info.visibleItemsInfo.map { CardBox(it.index, it.offset.x, it.offset.y, it.size.width, it.size.height) },
                    rowViewportStart = info.viewportStartOffset, rowViewportEnd = info.viewportEndOffset,
                    rowTop = holder.offset, screenTop = outer.viewportStartOffset, screenBottom = outer.viewportEndOffset,
                )
            }.collectLatest { slots ->
                val at = System.currentTimeMillis()
                if (slots.isEmpty()) { viewModel.discoverInView(emptySet(), at); return@collectLatest }
                delay(500)
                slots.forEach(viewModel::discoverSeen)
                viewModel.discoverInView(slots, at)
            }
        } finally {
            viewModel.discoverInView(emptySet(), System.currentTimeMillis())
        }
    }
}

/** The caption's words for a reason the engine gave. */
@Composable
private fun reasonText(reason: CardReason): String = when (reason.key) {
    "x_seed" -> reason.arg?.let { stringResource(R.string.reason_seed, it) } ?: stringResource(R.string.reason_activation)
    "x_art" -> reason.arg?.let { stringResource(R.string.reason_artist, it) } ?: stringResource(R.string.reason_activation)
    "x_dorm" -> stringResource(R.string.reason_dormant)
    "x_like" -> stringResource(R.string.reason_like)
    "x_ctx" -> reason.arg?.toIntOrNull()?.let { chip ->
        val name = when (chip) { ContextChip.FOCUS -> R.string.chip_focus; ContextChip.CHILL -> R.string.chip_chill; else -> R.string.chip_party }
        stringResource(R.string.reason_context_mood, stringResource(name))
    } ?: stringResource(R.string.reason_context)
    "x_co" -> stringResource(R.string.reason_co)
    "new_to_you" -> stringResource(R.string.reason_new)
    "wildcard" -> stringResource(R.string.reason_wildcard)
    LISTENBRAINZ_REASON -> stringResource(R.string.reason_listenbrainz)
    else -> stringResource(R.string.reason_activation)
}

/** The first chip's name: Auto, or the short name of the chosen lean. */
internal fun leanChipName(lean: Lean): Int = when (lean) {
    Lean.AUTO, Lean.FAMILIAR -> R.string.chip_auto
    Lean.ARTIST -> R.string.chip_lean_artist
    Lean.FORGOTTEN -> R.string.chip_lean_forgotten
    Lean.SIMILAR -> R.string.chip_lean_similar
}

/**
 * A lean in the words of the setting, which are the poll's. The one place they are looked up, for
 * the setting's options and for Why these?, so a lean reads the same wherever it is named.
 */
internal fun leanOptionName(lean: Lean): Int = when (lean) {
    Lean.AUTO, Lean.FAMILIAR -> R.string.quick_picks_lean_auto
    Lean.ARTIST -> R.string.quick_picks_lean_artist
    Lean.FORGOTTEN -> R.string.quick_picks_lean_forgotten
    Lean.SIMILAR -> R.string.quick_picks_lean_similar
}

/** The heading over Quick picks under a lean: what it leans toward, and whether it ran short. */
@Composable
private fun leanHeadingText(state: LeanOnScreen): String? {
    val kind = state.heading ?: return null
    val context = LocalContext.current
    val base = when (state.applied) {
        Lean.AUTO, Lean.FAMILIAR -> return null
        Lean.ARTIST -> stringResource(R.string.quick_picks_leaning_artist)
        Lean.FORGOTTEN -> stringResource(R.string.quick_picks_leaning_forgotten)
        Lean.SIMILAR -> state.lastSessionEndedAt?.let { at ->
            // The time alone today, with the date before it on an earlier day.
            val sameDay = android.text.format.DateUtils.isToday(at)
            val flags = android.text.format.DateUtils.FORMAT_SHOW_TIME or
                (if (sameDay) 0 else android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH)
            stringResource(R.string.quick_picks_leaning_similar_last, android.text.format.DateUtils.formatDateTime(context, at, flags))
        } ?: stringResource(R.string.quick_picks_leaning_similar)
    }
    return when (kind) {
        LeanHeadingKind.LEANING -> base
        LeanHeadingKind.SHORT -> stringResource(R.string.quick_picks_leaning_short, base, state.onScreen)
        LeanHeadingKind.NOTHING -> if (state.forgottenHasNothing) stringResource(R.string.quick_picks_leaning_forgotten_none)
            else stringResource(R.string.quick_picks_leaning_none, base)
    }
}

/** Why these? The seeds the row was built around (each can be turned down), the lanes and their quotas, and the exclusions in force. */
@Composable
private fun WhyTheseDialog(viewModel: HomeViewModel, navController: NavController, onDismiss: () -> Unit) {
    val seeds by viewModel.engineSeeds.collectWhileShown()
    val quotas by viewModel.engineQuotas.collectWhileShown()
    val exclusions by viewModel.activeExclusions.collectWhileShown(0)
    val adventurousness by rememberPreference(AdventurousnessKey, defaultValue = DefaultAdventurousness)
    val leanState by viewModel.leanOnScreen.collectWhileShown()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.why_these)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.why_these_seeds), style = MaterialTheme.typography.titleSmall)
                seeds.forEach { (id, title) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, modifier = Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { viewModel.rejectSeed(id) }) { Text(stringResource(R.string.why_these_not_this_one)) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                // Counted on the row on screen, so it is true under Try both as well.
                leanState?.let { s ->
                    Text(stringResource(R.string.why_these_lean, stringResource(leanOptionName(s.applied)), s.onScreen, s.shown), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                }
                Text(stringResource(R.string.why_these_lanes), style = MaterialTheme.typography.titleSmall)
                Text(
                    listOf(
                        stringResource(R.string.why_these_lane_related, quotas[Lane.RELATED] ?: 0),
                        stringResource(R.string.why_these_lane_again, quotas[Lane.AGAIN] ?: 0),
                        stringResource(R.string.why_these_lane_artist, quotas[Lane.ARTIST] ?: 0),
                        pluralStringResource(R.plurals.why_these_lane_rediscover, quotas[Lane.REDISCOVER] ?: 0, quotas[Lane.REDISCOVER] ?: 0),
                        stringResource(R.string.why_these_lane_explore, quotas[Lane.EXPLORE] ?: 0),
                    ).joinToString("\n"),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.why_these_dial, adventurousness), style = MaterialTheme.typography.bodyMedium)
                Text(pluralStringResource(R.plurals.why_these_exclusions, exclusions, exclusions), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
        dismissButton = { TextButton(onClick = { onDismiss(); navController.navigate("settings/recommendations/exclusions") }) { Text(stringResource(R.string.why_these_manage)) } },
    )
}

/** The declared context, kept until changed: Auto, Discover, Favourites, and three moods that learn from what is played while they are on. */
@Composable
private fun ContextChipRow(viewModel: HomeViewModel, modifier: Modifier = Modifier) {
    val (chip, onChipChange) = rememberPreference(ContextChipKey, defaultValue = ContextChip.AUTO)
    val tagged by viewModel.engineChipTagged.collectWhileShown()
    // While a lean is chosen the first chip carries its short name, in the same place and at the
    // same size, so "Auto" means one thing on screen at a time.
    val lean by viewModel.quickPicksLean.collectWhileShown()
    val names = listOf(
        ContextChip.AUTO to stringResource(leanChipName(lean)), ContextChip.DISCOVER to stringResource(R.string.chip_discover),
        ContextChip.FAVOURITES to stringResource(R.string.chip_favourites), ContextChip.FOCUS to stringResource(R.string.chip_focus),
        ContextChip.CHILL to stringResource(R.string.chip_chill), ContextChip.PARTY to stringResource(R.string.chip_party),
    )
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                names.forEach { (value, name) ->
                    FilterChip(
                        selected = chip == value,
                        onClick = { if (chip != value) { onChipChange(value); viewModel.chipChanged() } },
                        label = { Text(name) },
                    )
                }
            }
            // Outside the scrolling row on purpose: a chip row wider than the screen would
            // otherwise carry the explanation off the right hand edge.
            ExplainButton(
                title = stringResource(R.string.context_chips),
                body = stringResource(R.string.context_chips_info),
                modifier = Modifier.padding(end = 4.dp),
            )
        }
        if (chip in ContextChip.MOODS && tagged in 0 until ContextChip.MIN_TAGGED) {
            Text(
                text = stringResource(R.string.chip_learning, names.first { it.first == chip }.second, tagged, ContextChip.MIN_TAGGED),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}

// What Home's rows are, so that a row going off screen is reused for one of its kind as the page
// scrolls, and not composed into something else.
private const val HOME_TITLE = "title"
private const val HOME_ROW = "row"
private const val HOME_SONG_GRID = "song_grid"
private const val HOME_SHIMMER = "shimmer"

/** A library item's key in a row of Home: what it is and its id, so that a song and an album can never be taken for one. */
private fun localKey(item: LocalItem): String = "${localKind(item)}:${item.id}"

private fun localKind(item: LocalItem): String = when (item) {
    is Song -> "song"
    is Album -> "album"
    is Artist -> "artist"
    is Playlist -> "playlist"
}

private fun ytKind(item: YTItem): String = when (item) {
    is SongItem -> "song"
    is AlbumItem -> "album"
    is ArtistItem -> "artist"
    is PlaylistItem -> "playlist"
}
