package com.dd3boh.outertune.viewmodels

import com.dd3boh.outertune.utils.LocalMatchWork
import com.dd3boh.outertune.utils.AppLanguage
import com.dd3boh.outertune.utils.ActivityLog
import com.dd3boh.outertune.utils.TimeShown
import com.dd3boh.outertune.utils.VisibleTime
import com.dd3boh.outertune.constants.SignalKind
import com.dd3boh.outertune.constants.ContentLanguageKey
import com.dd3boh.outertune.constants.ContentCountryKey
import com.dd3boh.outertune.models.AiFilter
import com.dd3boh.outertune.models.ContentFilter
import com.dd3boh.outertune.engine.PastSeeds
import com.dd3boh.outertune.constants.EngineOverridesKey
import com.dd3boh.outertune.engine.EngineTuning
import com.dd3boh.outertune.engine.ContextChip
import com.dd3boh.outertune.constants.ContextChipKey
import com.dd3boh.outertune.constants.BatteryMode
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.playback.batteryModeNow
import com.dd3boh.outertune.constants.QuickPicksLeanKey
import com.dd3boh.outertune.constants.MixShareKey
import com.dd3boh.outertune.engine.NewAuto
import com.dd3boh.outertune.engine.LearnedOrder
import com.dd3boh.outertune.recs.rank.TreeEnsemble
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.db.Converters
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.LeanChoice
import com.dd3boh.outertune.engine.VisitLog
import com.dd3boh.outertune.engine.VisitRecorder
import com.dd3boh.outertune.engine.LeanGaveWay
import com.dd3boh.outertune.engine.LeanOnScreen
import com.dd3boh.outertune.engine.LeanRow
import com.dd3boh.outertune.engine.storedLocalToInstant
import kotlinx.coroutines.flow.StateFlow
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.constants.RestsEverywhereKey
import kotlinx.coroutines.sync.withLock
import com.dd3boh.outertune.constants.ShadowComparisonKey
import com.dd3boh.outertune.engine.dayPartBucket
import com.dd3boh.outertune.engine.RowBuildCodec
import com.dd3boh.outertune.engine.RowAge
import com.dd3boh.outertune.constants.FamiliarityKey
import com.dd3boh.outertune.constants.DiscoverRowKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.LearnFromListeningKey
import com.dd3boh.outertune.engine.EngineLearning
import com.dd3boh.outertune.db.entities.RecommendationExclusion
import com.dd3boh.outertune.engine.PlayedSong
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.constants.RankWithListeningKey
import com.dd3boh.outertune.constants.AdventurousnessKey
import com.dd3boh.outertune.constants.DefaultAdventurousness
import com.dd3boh.outertune.engine.Weights
import com.dd3boh.outertune.engine.EngineRow
import com.dd3boh.outertune.engine.EngineParams
import com.dd3boh.outertune.engine.EngineLoader
import com.dd3boh.outertune.engine.EngineInput
import com.dd3boh.outertune.engine.EngineInputKeeper
import com.dd3boh.outertune.engine.HeardSet
import com.dd3boh.outertune.engine.Card
import com.dd3boh.outertune.engine.CardImpressions
import com.dd3boh.outertune.engine.BuiltRow
import kotlinx.coroutines.withContext
import com.dd3boh.outertune.constants.TidyHomeRowsKey
import com.dd3boh.outertune.engine.TidyPass
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.PlaylistFilter
import com.dd3boh.outertune.constants.PlaylistSortType
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.Album
import com.dd3boh.outertune.db.entities.LocalItem
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.models.SimilarRecommendation
import com.dd3boh.outertune.constants.InnerTubeCookieKey
import com.dd3boh.outertune.constants.DataSyncIdKey
import com.dd3boh.outertune.constants.AccountEmailKey
import com.dd3boh.outertune.extensions.toEnum
import com.dd3boh.outertune.utils.get
import com.dd3boh.outertune.constants.QuickPicksSourceKey
import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.engine.SourceMix
import com.dd3boh.outertune.engine.DISCOVER_ROW_KEY
import com.dd3boh.outertune.engine.SHADOW_ROW_KEY
import com.dd3boh.outertune.engine.quickPicksRowKey
import com.dd3boh.outertune.utils.similarSourceOf
import com.dd3boh.outertune.utils.LastFmSimilar
import com.dd3boh.outertune.utils.LbSimilar
import com.dd3boh.outertune.utils.ListenBrainzSimilar
import com.dd3boh.outertune.listenbrainz.LbRecs
import com.dd3boh.outertune.listenbrainz.ListenBrainzRecs
import com.dd3boh.outertune.constants.ListenBrainzSimilarSinceKey
import com.dd3boh.outertune.constants.orOffered
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.db.entities.RowBuild
import com.dd3boh.outertune.db.entities.Impression
import com.dd3boh.outertune.constants.PauseListenHistoryKey
import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.utils.SyncUtils
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.Throttle
import com.dd3boh.outertune.utils.SongVersions
import com.dd3boh.outertune.utils.QuickPicksShelf
import com.dd3boh.outertune.widget.WidgetList
import com.dd3boh.outertune.widget.WidgetStore
import com.dd3boh.outertune.utils.RecentlyShown
import com.dd3boh.outertune.utils.YouTubeTrouble
import com.dd3boh.outertune.utils.reportException
import com.dd3boh.outertune.utils.LoadTiming
import com.dd3boh.outertune.utils.syncCoroutine
import com.dd3boh.outertune.home.Above
import com.dd3boh.outertune.home.DiscoverPools
import com.dd3boh.outertune.home.EngineAnswer
import com.dd3boh.outertune.home.EngineBuild
import com.dd3boh.outertune.home.FeedAnswer
import com.dd3boh.outertune.home.FeedLift
import com.dd3boh.outertune.home.FeedRows
import com.dd3boh.outertune.home.HomeKeys
import com.dd3boh.outertune.home.HomeRowsTidy
import com.dd3boh.outertune.home.HomeRunner
import com.dd3boh.outertune.home.HomeShelves
import com.dd3boh.outertune.home.HomeSources
import com.dd3boh.outertune.home.HomeTidy
import com.dd3boh.outertune.home.NextRow
import com.dd3boh.outertune.home.NextRowFile
import com.dd3boh.outertune.engine.EngineInputSnapshot
import com.dd3boh.outertune.engine.ListenLog
import com.dd3boh.outertune.home.NotAnswered
import com.dd3boh.outertune.home.QuickPicksRow
import com.dd3boh.outertune.home.QuickPicksRules
import com.dd3boh.outertune.home.ShelfKey
import com.dd3boh.outertune.home.ShelfState
import com.dd3boh.outertune.home.ShelfTidy
import com.dd3boh.outertune.home.Tidied
import com.dd3boh.outertune.home.Trigger
import com.dd3boh.outertune.home.TryBoth
import com.dd3boh.outertune.home.YouTubeRow
import com.dd3boh.outertune.home.YtShelf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.ExplorePage
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.pages.HomePage
import com.zionhuang.innertube.utils.completed
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The live log's session boundary, so "this session" here means what it means there. */
private const val SESSION_GAP_MS = 30L * 60 * 1000
/** How long the engine's input is kept before being read again. */
private const val ENGINE_INPUT_TTL_MS = 5L * 60 * 1000

/** Discover something new's own team beside 1 to 3. Its row key is DISCOVER_ROW_KEY, with the others in RowKeys. */
const val DISCOVER_TEAM = 4

/** How long a load will wait for the "Similar to" rows before giving up on them for this pass. */
private const val SIMILAR_WAIT_MS = 20_000L

/** How often a load's waits look whether a pass is waiting behind it (a pull), which it then gives way to. */
private const val NEXT_PASS_CHECK_MS = 100L

/** How long a load's circle waits for the Discover row built beside it (see HomeViewModel.discoverIn). */
private const val DISCOVER_WAIT_MS = 5_000L

/** How long Discover waits for the Quick picks its trigger asked for, at most (Unreleased.HOME_PIPELINE). */
private const val QUICK_PICKS_FIRST_MS = 30_000L

/** How long the next pull's row waits for Home to settle before it is built ahead, at most (Unreleased.HOME_PIPELINE). */
private const val AHEAD_AFTER_MS = 30_000L

/** One line under a card: a feature name and, for the seed and artist reasons, what it names. */
data class CardReason(val key: String, val arg: String?)

/** The reason of a Discover card ListenBrainz picked (Unreleased.LB_RECS). */
const val LISTENBRAINZ_REASON = "lb"

/**
 * Whether YouTube's row is the Quick picks row on screen: on the YouTube source, or when the
 * engine or Try both has fallen back to YouTube's shelf (engineFallback == 2). HomeScreen draws by
 * this and the view model tidies and logs by it, so the row that is tidied is the row that is
 * drawn. Try both shows its own drafted mix at engineFallback 0 and the library's row at 1, so
 * YouTube's pool is not on screen then, even while one is held.
 */
internal fun ytRowOnScreenFor(source: QuickPicksSource, engineFallback: Int, poolNonEmpty: Boolean): Boolean =
    poolNonEmpty && (source == QuickPicksSource.YOUTUBE || (source != QuickPicksSource.OFF && engineFallback == 2))

/**
 * Whether a most played album may be a Keep listening card: one with a cover and, unless it is
 * local, an artist. An album made from songs, as LgAlbumRepair made most of them, has no artist
 * until its YouTube page is written, and its card was a title with nothing under it; opening it
 * writes the page. A local album never has an artist, as only YouTube's pages give one, so it
 * shows as before.
 */
internal fun keepListeningAlbum(album: Album): Boolean =
    album.album.thumbnailUrl != null && (album.artists.isNotEmpty() || album.album.isLocal)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext val context: Context,
    val database: MusicDatabase,
    val syncUtils: SyncUtils,
    private val lastFmSimilar: LastFmSimilar,
    private val listenBrainzSimilar: ListenBrainzSimilar,
    private val listenBrainzRecs: ListenBrainzRecs,
) : ViewModel() {

    // ---- Impressions: what Quick picks showed, so the engine can learn from what was passed over.
    // Every write goes through the serial transaction executor, so a card is never logged against a
    // build that has not been inserted yet, and the slot bookkeeping needs no locking. Every write
    // is also caught: a failure here is a lost data point, never a dead app. The first version
    // crashed on the YouTube row, whose songs exist only in the feed until they are inserted.
    // ---- Tidy Home rows. Every row is loaded into a pool and shown through one pass in screen
    // order (engine/Tidy.kt, its rules in home/HomeTidy.kt): nothing just played in Quick picks, no
    // song twice, no version beside its original, two cards an artist in Quick picks
    // (HomeTidy.PER_ARTIST). The pass runs again when Home comes back into view, never under the finger.
    private var quickPicksPool: List<Song> = emptyList()
    private var ytQuickPicksPool: List<SongItem>? = null

    /** What each row has shown lately, so that a refresh brings forward what it has not. */
    private val recentlyShown = RecentlyShown()

    /**
     * The tiers the YouTube row is drawn from, in order: the shelf's own songs, the songs of the
     * feed's other song shelves, and what YouTube lists as related to the shelf, fetched on a pull
     * and kept across loads. The shelf is the same for a whole session, so on its own it could only
     * ever be reordered; the other two are what a refresh has to show that is new.
     */
    private var ytShelfSongs: List<SongItem> = emptyList()
    private var ytShelfExtras: List<SongItem> = emptyList()
    private val ytRelated = ArrayDeque<SongItem>()
    private val ytRelatedSeeds = HashSet<String>()
    private val ytTier = HashMap<String, Int>()

    /** Set by a pull to refresh: this load also fetches songs related to the shelf. */
    @Volatile private var moreOnNextLoad = false
    private var forgottenPool: List<Song> = emptyList()
    private var keepListeningPool: List<LocalItem> = emptyList()
    private var similarPool: List<SimilarRecommendation>? = null
    private var homePagePool: HomePage? = null

    /**
     * Home came back into view: grade and learn from what has happened since, then tidy the rows
     * against the same just-played list as the last refresh used, so nothing moves. A card the
     * listener has just played stays where it was, playing, until they pull to refresh; an
     * exclusion written from the player's menu in the meantime is applied, since they asked for it.
     */
    fun applyTidy() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { learning.run() }.onFailure { Log.w("HomeViewModel", "The loop failed", it) }
            // Under Unreleased.HOME_PIPELINE through the runner: Playing now's new row the engine's row alone answers
            // (a return asks nothing of YouTube, Try both drafting from the shelf it has), else every row tidied again.
            if (Unreleased.HOME_PIPELINE) {
                if (similarRebuildDue()) { lastEngineBuildAt = 0L; homeAsk(Trigger(Trigger.Why.RETURN, topic = Trigger.Topic.PLAYING_NOW)) } else homeRetidy()
                return@launch
            }
            // Under Playing now, a session that has moved on brings a new row. On the engine's own
            // row that is read from the phone only; Try both drafts its mix after the feed, so it
            // takes the whole load. Every other row, and this one until then, stays as it was.
            if (similarRebuildDue()) { lastEngineBuildAt = 0L; refresh(localOnly = quickPicksSource() == QuickPicksSource.ENGINE) } else tidyRows()
        }
    }

    /**
     * What counts as just played, taken once per refresh. The pass used to read it afresh every
     * time it ran, which was also every time Home came back into view, so the card just tapped
     * had gone by the time the listener returned from the player and a pool song had slid into
     * its place. The row is not allowed to change like that: only a refresh takes a new list.
     */
    private var justPlayedSnapshot: List<PlayedSong>? = null

    private fun snapshotJustPlayed() {
        val now = System.currentTimeMillis()
        val session = runCatching {
            database.openListens().firstOrNull()?.sessionId
                ?: database.lastListen()?.takeIf { now - it.endedAt <= SESSION_GAP_MS }?.sessionId
        }.getOrNull() ?: -1L
        justPlayedSnapshot = runCatching { database.justPlayed(now - 86_400_000L, session) }.getOrDefault(emptyList())
    }

    // ---- Best recommendations: the engine's own row, and its score over the other sources.
    private var lastEngineRow: BuiltRow? = null
    private var lastEngineBuildAt = 0L
    private var lastEngineSession = -1L
    private var lastEngineBucket = -1
    private var engineInputCache: Pair<Long, EngineInput>? = null
    /** The similar-songs mode the cached input was read with; a different one reads it again. */
    private var engineInputMode: SimilarSource? = null
    private val learning by lazy { EngineLearning(context, database) }

    /**
     * The new Auto's learned order (LearnedOrder): its model, read from the app's assets the first time a build under
     * Unreleased.NEW_ENGINE asks for it. Null where it cannot be read, and the new Auto is then EngineRow's own.
     */
    private val learnedModel: TreeEnsemble? by lazy {
        runCatching { context.assets.open(LearnedOrder.ASSET).bufferedReader().use { it.readText() } }
            .onFailure { Log.w("HomeViewModel", "learned order's model not read", it) }
            .getOrNull()?.let(LearnedOrder::read)
    }

    /** The learned order's model for Auto's builds: only under the 0.14 engine, which alone sets the learned order. */
    private fun learnedForAuto(): TreeEnsemble? = if (Unreleased.NEW_ENGINE) learnedModel else null
    /** The weights the last build or ranking used, for the build record. */
    private var weightsInUse: Weights = Weights.PRIORS
    /** Try both: which team each card of the drafted row came from (1 engine, 2 library, 3 YouTube). */
    private val compareTeams = HashMap<String, Int>()
    private var enginePoolForCompare: List<Song> = emptyList()

    /**
     * Try both: the engine's cards and the other source's, drawn alternately by version group,
     * so both are on screen under the same conditions and the ledger can say which get played.
     */
    private suspend fun draftCompareRow() {
        var other: List<Song>
        val otherTeam: Int
        val shelf = ytQuickPicksPool?.take(40)
        if (!shelf.isNullOrEmpty()) {
            val metas = shelf.map { it.toMediaMetadata() }
            runCatching { database.transactionNow { metas.forEach { if (!songExists(it.id)) insert(it) } } }
            val byId = database.songsByIds(metas.map { it.id }).first().associateBy { it.id }
            other = metas.mapNotNull { byId[it.id] }; otherTeam = 3
        } else {
            other = database.quickPicks().first().take(40).shuffled(); otherTeam = 2
        }
        // Under Discover every card is a song never heard, the other source's half as well, by the
        // rule and the set the engine's half was built with.
        if (lastEngineRow != null && lastEngineChip == ContextChip.DISCOVER) {
            val heard = lastEngineHeard ?: knownNow().also { lastEngineHeard = it }
            other = other.filter { !heard.knows(it.id, it.song.title, it.artists.firstOrNull()?.name) }
        }
        // Drawn alternately by version group, up to sixty: one draft for this load and the runner's Try both (TryBoth).
        val draft = TryBoth.draft(enginePoolForCompare, other, otherTeam)
        compareTeams.clear()
        compareTeams.putAll(draft.teams)
        quickPicksPool = draft.songs
        ytQuickPicksPool = null
        ytQuickPicks.value = null
    }
    /**
     * Whether a Quick picks card tapped now starts a queue of songs never heard: the row on screen
     * ([shownSource], HomeScreen's) is the engine's own or Try both's, built under the Discover chip.
     * Told by the row the card is in, never by the chip as it stands (NeverHeardQueue).
     */
    fun quickPickKeepsToNeverHeard(shownSource: Int): Boolean =
        (shownSource == 2 || shownSource == 3) && (
            // Under Unreleased.HOME_PIPELINE by the build of the row on screen, which the runner hands with it.
            if (Unreleased.HOME_PIPELINE) homeQuickPicks.value?.shown?.build?.chip == ContextChip.DISCOVER
            else lastEngineRow != null && lastEngineChip == ContextChip.DISCOVER
        )

    /** Why each card of the current engine row (and its pool) is there, for the captions. */
    val engineReasons = MutableStateFlow<Map<String, List<CardReason>>>(emptyMap())
    /** With the engine chosen: 0 its row is showing, 1 the library's row stands in, 2 YouTube's. */
    val engineFallback = MutableStateFlow(0)
    /** The current build's seeds as (id, title), its lane quotas, and the exclusions in force, for Why these? */
    val engineSeeds = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val engineQuotas = MutableStateFlow<Map<Lane, Int>>(emptyMap())
    val activeExclusions = database.activeExclusionCount(System.currentTimeMillis())
    private val rejectedSeeds = HashSet<String>()
    /**
     * What the listener knew when the standing engine row was built, read once for it from the
     * database: Try both keeps the other source's songs to the same rule under Discover.
     */
    private var lastEngineHeard: HeardSet? = null
    private var lastEngineFamiliarity = -1
    private var lastEngineChip = -1
    /** The lean chosen when the standing engine row was built, so a change of choice builds it again. */
    private var lastEngineLean = Lean.AUTO
    /** Playing now built with no session under way: when the latest session's last listen ended. */
    private var lastEngineSimilarLastAt: Long? = null

    /**
     * What Best recommendations is built under: the lean chosen, Auto unless the listener picked one, and under the
     * 0.14 engine Auto is the new Auto, built as Familiar first (NewAuto).
     */
    private fun storedLean(): Lean = NewAuto.lean(Lean.ofName(context.dataStore[QuickPicksLeanKey]), Unreleased.NEW_ENGINE)

    /** The choice as it stands, for the first chip's label (and the settings line under it). */
    val quickPicksLean: StateFlow<Lean> = context.dataStore.data
        .map { Lean.ofName(it[QuickPicksLeanKey]) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, Lean.AUTO)

    /**
     * Under a lean, what Home shows of it: the heading over Quick picks and the line in Why these?,
     * counted on the row actually on screen. Null when no lean is applied, or the engine's row is
     * not the one showing.
     */
    val leanOnScreen = MutableStateFlow<LeanOnScreen?>(null)

    /** The engine's parameters as the developer page and Familiarity leave them. */
    private fun engineParams(familiarity: Int = context.dataStore.get(FamiliarityKey, 25)): EngineParams =
        EngineTuning.params(EngineTuning.parse(context.dataStore.get(EngineOverridesKey, ""))).withFamiliarity(familiarity / 100.0)
            // Under the 0.14 engine, Auto's row as measured on 467 Last.fm listeners: the mix learned and nudged by the
            // slider, the familiar songs in the ranker's order, three cards an artist, new songs lifted by the last songs
            // heard, and an artist's new cards counted apart from its familiar ones (NewAuto).
            .let {
                NewAuto.params(it, Lean.ofName(context.dataStore[QuickPicksLeanKey]), Unreleased.NEW_ENGINE,
                    context.dataStore.get(AdventurousnessKey, DefaultAdventurousness))
            }
    /** How many listens carry the current mood chip; below the threshold the row says it is still learning. */
    val engineChipTagged = MutableStateFlow(-1)

    /** Set by a pull to refresh: the next build reads the library afresh and shows other songs than the last row. */
    @Volatile private var varietyOnNextBuild = false

    /** Pull to refresh: a new row, not the same one again. */
    fun pullToRefresh() {
        LoadTiming.mark("home pull")
        // Under Unreleased.HOME_PIPELINE a pull is a start that asks again (Trigger.PULL): Discover's variety and the
        // related songs go with the trigger, and the engine's input is read again only when it is older than the last
        // listen (engineRow), not dropped.
        if (Unreleased.HOME_PIPELINE) {
            varietyOnNextBuild = true
            homeAsk(Trigger.PULL)
            return
        }
        varietyOnNextBuild = true
        discoverVarietyOnNextBuild = true
        moreOnNextLoad = true
        engineInputCache = null
        // At once, not when the pass starts: a pull that lands while a load is still running is
        // queued behind it, and the spinner used to bounce back and leave the row to change a few
        // seconds later with no sign anything was loading.
        refreshIndicator.value = true
        refresh(force = true)
    }

    /** The chip changed: the row is built again for it. */
    fun chipChanged() {
        lastEngineBuildAt = 0L
        forcedLoad(Trigger.Topic.ENGINE)
    }

    /**
     * A load the listener's change asks for: [refresh] with force, or under Unreleased.HOME_PIPELINE the shelves the
     * change is about ([topic]), built anew.
     */
    private fun forcedLoad(topic: Trigger.Topic?) {
        if (Unreleased.HOME_PIPELINE) homeAsk(Trigger.change(fresh = true, topic = topic)) else refresh(force = true)
    }

    // ---- Discover something new: a second engine row under Quick picks, of songs never played.
    val discover = MutableStateFlow<List<Song>?>(null)
    /** Which played song led to each Discover card, where one did: "New to you" would only repeat the heading. */
    val discoverReasons = MutableStateFlow<Map<String, CardReason>>(emptyMap())
    private var discoverPool: List<Song> = emptyList()
    /** ListenBrainz's picks for the end of the Discover row (Unreleased.LB_RECS), read at its builds. */
    private var listenBrainzPool: List<Song> = emptyList()
    /** How many Discover builds have turned ListenBrainz's picks, so each build shows the next ones. */
    private var listenBrainzTurn = 0
    private var lastDiscoverRow: BuiltRow? = null
    private var lastDiscoverBuildAt = 0L
    private var lastDiscoverSession = -1L
    @Volatile private var discoverVarietyOnNextBuild = false

    private fun discoverWanted(): Boolean = Unreleased.ENGINE && context.dataStore.get(DiscoverRowKey, true)

    /** The last Discover build from the database, when it is still fresh, as [restoreEngineRow] does for Quick picks. */
    private suspend fun restoreDiscoverRow(now: Long): BuiltRow? = withContext(Dispatchers.IO) {
        val (last, first) = latestAndFirst(DISCOVER_ROW_KEY) ?: return@withContext null
        if (!rowIsFresh(first.builtAt, first.sessionId, first.bucket, now)) return@withContext null
        val cards = RowBuildCodec.decode(last.cards)
        if (cards.size < EngineParams.DEFAULT.minCards) return@withContext null
        // Built again rather than shown with a song the listener knows now: liked, saved or played
        // since, or let in before Discover's rule was made strict (21 Nov 2026).
        val heard = knownNow()
        if (cards.any { heard.knows(it.songId, null, null) }) return@withContext null
        BuiltRow(cards, EngineLoader.parseSeeds(last.seeds), RowBuildCodec.decode(last.pool), emptyMap(), last.lastFmShare).also {
            lastDiscoverRow = it; lastDiscoverBuildAt = first.builtAt; lastDiscoverSession = first.sessionId
        }
    }

    /**
     * The Discover row's songs followed by its pool. Built by the engine like Quick picks, from
     * songs with no listen at all rather than none heard well, so a song skipped once is not
     * offered as something new. Kept on the same terms as the engine's Quick picks: until a new
     * session, three hours, or a pull to refresh, which asks for other songs than the last row.
     */
    private suspend fun buildDiscoverRow(force: Boolean): List<Song> = withContext(Dispatchers.Default) {
        if (!discoverWanted()) { lastDiscoverRow = null; return@withContext emptyList() }
        val now = System.currentTimeMillis()
        val session = currentSessionOf(now)
        val standing = lastDiscoverRow ?: if (!force) restoreDiscoverRow(now) else null
        val variety = discoverVarietyOnNextBuild && standing != null
        discoverVarietyOnNextBuild = false
        // Discover has no part of the day of its own: as before, only the session and the hours count.
        val row = if (standing != null && !force && rowStands(lastDiscoverBuildAt, session == lastDiscoverSession, sameDayPart = true, now = now)) standing
        else {
            val mode = similarMode()
            val input = engineInput(now, mode)
            // Nothing Quick picks is showing, and after a pull nothing this row has just shown:
            // what was on screen, which the pool filled in where tidying took cards out.
            val taken = quickPicksPool.take(20).mapTo(HashSet()) { it.id }
            if (variety) { standing!!.cards.forEach { taken += it.songId }; taken += discoverShownIds }
            val familiarity = context.dataStore.get(FamiliarityKey, 25)
            EngineRow.build(
                input.copy(banned = input.banned + taken, notSeeds = rejectedSeeds.toSet(), chip = ContextChip.AUTO, known = knownNow()),
                weights = runCatching { learning.weights() }.getOrDefault(Weights.PRIORS),
                p = EngineTuning.params(EngineTuning.parse(context.dataStore.get(EngineOverridesKey, ""))).withFamiliarity(familiarity / 100.0),
                dial = context.dataStore.get(AdventurousnessKey, DefaultAdventurousness) / 100.0,
                neverPlayed = true,
                lastFmShare = lastFmShare(mode, now),
            ).also {
                lastDiscoverRow = it; lastDiscoverBuildAt = now; lastDiscoverSession = session
                Log.d("HomeViewModel", "discover row: ${it.cards.size} cards, ${it.pool.size} in the pool, in ${System.currentTimeMillis() - now} ms")
                LoadTiming.mark("discover built cards=${it.cards.size}")
            }
        }
        if (row.cards.size < EngineParams.DEFAULT.minCards) return@withContext emptyList()
        val wanted = (row.cards + row.pool).map { it.songId }
        val seeds = (row.cards + row.pool).mapNotNull { it.seedId }.distinct()
        val byId = database.songsByIds(wanted + seeds).first().associateBy { it.id }
        discoverReasons.value = (row.cards + row.pool).mapNotNull { c ->
            c.seedId?.let { byId[it]?.song?.title }?.let { c.songId to CardReason("x_seed", it) }
        }.toMap()
        wanted.mapNotNull { byId[it] }
    }

    /**
     * Builds that are running. While one is, the tidy pass leaves the row as it is: a pull used to
     * show the old row without the song just played, and then the new row a few seconds later.
     */
    private val discoverBuilding = java.util.concurrent.atomic.AtomicInteger(0)

    /** One build at a time, so the last one asked for is the one whose row, pool and captions stand. */
    private val discoverLock = kotlinx.coroutines.sync.Mutex()

    /**
     * Builds the Discover row beside a load rather than inside it, so Quick picks never waits for
     * it. With the row off, or held back in this build, nothing runs at all. The build is returned,
     * so a load's circle can wait for it too: the row is on screen under Quick picks ([load]).
     */
    private fun refreshDiscover(force: Boolean): Job? {
        if (!discoverWanted()) {
            lastDiscoverRow = null
            discoverPool = emptyList()
            listenBrainzPool = emptyList()
            discover.value = null
            return null
        }
        discoverBuilding.incrementAndGet()
        return viewModelScope.launch(Dispatchers.IO) {
            discoverLock.withLock {
                val builtBefore = lastDiscoverBuildAt
                discoverPool = runCatching { buildDiscoverRow(force) }.onFailure { reportException(it) }.getOrDefault(emptyList())
                listenBrainzPool = runCatching { listenBrainzPicks(turn = lastDiscoverBuildAt != builtBefore) }.onFailure { reportException(it) }.getOrDefault(emptyList())
            }
            discoverBuilding.decrementAndGet()
            tidyRows()
        }
    }

    /**
     * ListenBrainz's picks for Discover (Unreleased.LB_RECS): the songs it recommends that were never played there,
     * none heard here either, as Discover's own rule has it, each with its caption. A new build of the row [turn]s
     * them, so it shows the next ones; a row that stands keeps its own.
     */
    private suspend fun listenBrainzPicks(turn: Boolean): List<Song> {
        if (!Unreleased.LB_RECS) return emptyList()
        val ids = listenBrainzRecs.picks.value
        if (ids.isEmpty()) return emptyList()
        val heard = knownNow()
        val byId = database.songsByIds(ids).first().associateBy { it.id }
        val songs = ids.mapNotNull { byId[it] }.filterNot { heard.knows(it.id, it.song.title, it.artists.firstOrNull()?.name) }
        if (songs.isEmpty()) return emptyList()
        discoverReasons.value = discoverReasons.value + songs.associate { it.id to CardReason(LISTENBRAINZ_REASON, null) }
        if (turn) listenBrainzTurn++
        val from = (listenBrainzTurn * LbRecs.DISCOVER_SHARE) % songs.size
        return songs.drop(from) + songs.take(from)
    }

    private var discoverShownIds: List<String> = emptyList()
    private var discoverBuildId = 0L
    /** The songs of [discoverBuildId], set with it, so a slot is always read against the build it was seen in. */
    private var discoverBuildSongs: List<String> = emptyList()
    private val discoverLogged = HashSet<Int>()
    private val discoverImpressionIds = HashMap<Int, Long>()

    /** The Discover row on screen changed: recorded as its own build, with the engine's cards, so it is scored and restored on its own. */
    fun discoverShown(songs: List<Song>) {
        val ids = songs.map { it.id }
        if (ids.isEmpty() || ids == discoverShownIds) return
        discoverShownIds = ids
        // Paused: nothing recorded against this list, and nothing against the last one either.
        if (context.dataStore.get(PauseListenHistoryKey, false)) { discoverBuildId = 0L; return }
        val now = System.currentTimeMillis()
        val row = lastDiscoverRow
        database.transaction {
            runCatching {
                discoverBuildId = insert(RowBuild(
                    builtAt = now, rowKey = DISCOVER_ROW_KEY, sessionId = currentSessionOf(now), bucket = dayPartBucket(now),
                    dial = context.dataStore.get(AdventurousnessKey, DefaultAdventurousness), contextChip = ContextChip.AUTO,
                    seeds = EngineLoader.seedsJson(row?.seeds.orEmpty()),
                    weights = runCatching { learning.weights() }.getOrDefault(Weights.PRIORS).asMap().entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" },
                    pool = row?.let { RowBuildCodec.encode(it.pool) },
                    cards = row?.let { RowBuildCodec.encode(it.cards) },
                    shownIds = ids.joinToString("\n"),
                    lastFmShare = row?.lastFmShare,
                ))
                discoverBuildSongs = ids
                discoverLogged.clear()
                discoverImpressionIds.clear()
            }.onFailure { Log.w("HomeViewModel", "Could not record the Discover build", it) }
        }
    }

    private fun discoverImpression(songId: String, slot: Int, at: Long): Impression =
        impressionOf(discoverBuildId, songId, slot, DISCOVER_TEAM, at, lastDiscoverRow?.let { r -> (r.cards + r.pool).firstOrNull { it.songId == songId } })

    /** A Discover card was seen, on the same terms as [quickPickSeen]. */
    fun discoverSeen(slot: Int) {
        if (context.dataStore.get(PauseListenHistoryKey, false) || !context.dataStore.get(LearnFromListeningKey, true)) return
        val now = System.currentTimeMillis()
        database.transaction {
            runCatching {
                val songId = discoverBuildSongs.getOrNull(slot) ?: return@transaction
                if (discoverBuildId == 0L || !discoverLogged.add(slot)) return@transaction
                insertImpressions(listOf(discoverImpression(songId, slot, now))).firstOrNull()?.let { discoverImpressionIds[slot] = it }
            }.onFailure { Log.w("HomeViewModel", "Could not record an impression", it) }
        }
    }

    /** A Discover card was tapped, on the same terms as [quickPickTapped]. */
    fun discoverTapped(slot: Int, tappedAt: Long) {
        if (context.dataStore.get(PauseListenHistoryKey, false) || !context.dataStore.get(LearnFromListeningKey, true)) return
        database.transaction {
            runCatching {
                val songId = discoverBuildSongs.getOrNull(slot) ?: return@transaction
                if (discoverBuildId == 0L) return@transaction
                val id = discoverImpressionIds[slot] ?: run {
                    discoverLogged.add(slot)
                    insertImpressions(listOf(discoverImpression(songId, slot, tappedAt))).first().also { discoverImpressionIds[slot] = it }
                }
                markImpressionTapped(id, tappedAt)
            }.onFailure { Log.w("HomeViewModel", "Could not record a tap", it) }
        }
    }

    /** Not this one: the seed is left out and the row built again. */
    fun rejectSeed(songId: String) {
        rejectedSeeds += songId
        lastEngineBuildAt = 0L
        forcedLoad(Trigger.Topic.ENGINE)
    }

    /** Not this song, less of this artist, never this artist: written, applied to every row at once, and the engine row built again. */
    fun exclude(kind: Int, targetId: String, label: String, reason: Int) {
        val now = System.currentTimeMillis()
        val exclusion = RecommendationExclusion(
            kind = kind, targetId = targetId, label = label, reason = reason, createdAt = now,
            expiresAt = if (reason == ExclusionsViewModel.REASON_SNOOZE) now + ExclusionsViewModel.SNOOZE_MS else null,
        )
        viewModelScope.launch(Dispatchers.IO) {
            // Never in place of Don't play this song, which also keeps the song out of radios.
            runCatching {
                database.transactionNow {
                    if (ExclusionsViewModel.mayReplace(this.exclusion(kind, targetId)?.reason, reason)) insertExclusion(exclusion)
                }
            }.onFailure { Log.w("HomeViewModel", "Could not write an exclusion", it) }
            lastEngineBuildAt = 0L
            // Under Unreleased.HOME_PIPELINE: every row tidied again at once from its answer, and Quick picks asked again,
            // an asked trigger, so its row takes the kept one's place when it comes, as letKeptRowGo has it.
            if (Unreleased.HOME_PIPELINE) {
                homeRetidy()
                homeAsk(Trigger.change(fresh = false, topic = Trigger.Topic.EXCLUSION))
                return@launch
            }
            tidyRows()
            letKeptRowGo()
            refresh()
        }
    }

    fun excludeSong(song: Song, kind: Int, reason: Int) {
        cardDismissed(song.id, kind, reason)
        if (kind == ExclusionsViewModel.KIND_SONG) exclude(kind, song.id, song.song.title, reason)
        else song.artists.firstOrNull()?.let { exclude(kind, it.id, it.name, reason) }
    }

    fun excludeYt(song: SongItem, kind: Int, reason: Int) {
        cardDismissed(song.id, kind, reason)
        if (kind == ExclusionsViewModel.KIND_SONG) exclude(kind, song.id, song.title, reason)
        else song.artists.firstOrNull()?.let { a -> a.id?.let { exclude(kind, it, a.name, reason) } }
    }

    /**
     * A card on Home taken away from its menu: recorded for the 0.14 engine (0.13.5), the song with what was picked,
     * kind times ten plus reason (SignalKind.CARD_DISMISSED).
     */
    private fun cardDismissed(songId: String, kind: Int, reason: Int) =
        ActivityLog.note(context, database, songId, SignalKind.CARD_DISMISSED, (kind * 10 + reason).toFloat())

    private val engineInputLock = kotlinx.coroutines.sync.Mutex()

    /** The kept input's reads, with the listen log they keep (a snapshot keeps it too). */
    private val keptReads by lazy { EngineLoader.KeptReads(database) }

    /**
     * The engine's input kept between builds (Unreleased.HOME_PIPELINE): read whole once, then only what changed. Declared
     * before the init block that reads it ahead (readInputAhead).
     */
    private val inputKeeper by lazy { EngineInputKeeper(keptReads) }

    /**
     * Where what the engine keeps outlives the process (Unreleased.HOME_PIPELINE, 12 Dec 2026, his "make it FASTER"): the
     * kept input (EngineInputSnapshot) and the next pull's row built ahead (NextRowFile). In the cache: the system may
     * clear it, which costs one whole read.
     */
    private val engineKeptDir by lazy { java.io.File(context.cacheDir, "engine") }

    /**
     * Whose those files are: this app, its version and its install (a new build is a new install time, so a file another
     * build wrote is never read), its database schema, and the database file itself (a backup put back is another file,
     * moved into place: BackupRestoreViewModel), so they are never read over another library.
     */
    private val keptIdentity by lazy {
        val installed = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        val file = runCatching { android.system.Os.stat(context.getDatabasePath(com.dd3boh.outertune.db.InternalDatabase.DB_NAME).path).st_ino }.getOrDefault(-1L)
        "${context.packageName}:${com.dd3boh.outertune.BuildConfig.VERSION_CODE}:$installed:${MusicDatabase.MUSIC_DATABASE_VERSION}:$file"
    }

    /** Whether this process has looked for the last one's snapshot yet: once, before its first read of the input. */
    @Volatile private var snapshotLooked = false

    /** The read ahead under way, if any (readInputAhead). */
    @Volatile private var inputAhead: Job? = null

    /** Where similar songs come from, as the app acts on it: YouTube only in a build without a Last.fm key. */
    private suspend fun similarMode(): SimilarSource = similarSourceOf(context.dataStore.data.first())

    /**
     * The engine's input, read at most every few minutes: the biggest read on Home is the song table. With Similar songs
     * for your files on (Unreleased.NEW_ENGINE), an edge to a YouTube song you have as a file points at the file
     * (LocalTwins); turned on or off, the next read after the few minutes follows it.
     */
    private suspend fun engineInput(now: Long, mode: SimilarSource? = null): EngineInput = withContext(Dispatchers.IO) {
        engineInputLock.withLock {
            val m = mode ?: similarMode()
            // Under Unreleased.HOME_PIPELINE kept across loads and pulls and brought up to date with what changed since
            // (new and replaced songs, likes, saves and downloads, the lists of what was just played, the new listens),
            // never dropped by a pull nor read again whole because five minutes went by (EngineInputKeeper).
            if (Unreleased.HOME_PIPELINE) return@withLock keptInput(now, m)
            engineInputCache?.takeIf { now - it.first < ENGINE_INPUT_TTL_MS && engineInputMode == m }?.second
                ?: run { LoadTiming.mark("engine input read start"); EngineLoader.load(database, now, mode = m, localTwins = LocalMatchWork.twins(context)) }
                    .also { engineInputCache = now to it; engineInputMode = m; LoadTiming.mark("engine input read end songs=${it.songs.size} listens=${it.listens.size} edges=${it.edges.size}") }
        }
    }

    /**
     * The Last.fm share a build in Both aims its similar songs at, from the impressions on disk;
     * null in the single-source modes, which draw their rows exactly as before. Worked out at
     * build time rather than cached with the input, so a play counts at the next build.
     */
    private fun lastFmShare(mode: SimilarSource, now: Long): Double? =
        if (mode != SimilarSource.BOTH) null
        else runCatching {
            SourceMix.share(database.sourceEvidence(LbSimilar.evidenceSince(now, context.dataStore[ListenBrainzSimilarSinceKey])), java.util.TimeZone.getDefault().getOffset(now) / 60_000).share
        }.onFailure { Log.w("HomeViewModel", "Could not work out the Last.fm share", it) }.getOrDefault(0.5)

    init {
        // Warmed up in the background as the app opens, so the first build or ranking does not wait
        // for the read. Not when Home opens on rows that stand: nothing reads it before they are
        // built again, by when the five minutes it is kept are long gone, and a pull reads it anew.
        // Under Unreleased.HOME_PIPELINE the input is kept until something changes it, so it is read ahead on rows that
        // stand too, for the pull that may follow the opening (readInputAhead), unless the battery is to be spared.
        if (Unreleased.HOME_PIPELINE) readInputAhead()
        else viewModelScope.launch(Dispatchers.IO) { runCatching { if (!opensOnKeptRows()) engineInput(System.currentTimeMillis()) } }
    }

    /**
     * Whether the engine's input would be read from the database for a build now, as [engineInput] decides: under
     * Unreleased.HOME_PIPELINE only when nothing is kept yet, as bringing a kept one up to date reads only what changed.
     */
    private suspend fun engineInputWouldRead(now: Long): Boolean =
        if (Unreleased.HOME_PIPELINE) inputKeeper.readsWhole(EngineInputKeeper.Key(similarMode(), LocalMatchWork.twins(context)))
        else engineInputCache?.let { now - it.first >= ENGINE_INPUT_TTL_MS } ?: true

    /** [engineInput] under Unreleased.HOME_PIPELINE, under its lock. */
    private fun keptInput(now: Long, mode: SimilarSource): EngineInput {
        val key = EngineInputKeeper.Key(mode, LocalMatchWork.twins(context))
        // The last process's, when nothing is kept yet and its snapshot stands: brought up to date below like any kept input.
        restoreSnapshot(now, key)
        val t0 = System.nanoTime()
        // The processor's time too (this thread's: the reads run on it), for what a read costs the battery.
        val cpu0 = android.os.SystemClock.currentThreadTimeMillis()
        return inputKeeper.get(now, key).also {
            LoadTiming.mark("engine input kept ${inputKeeper.lastRead} ms=${(System.nanoTime() - t0) / 1_000_000} cpu ms=${android.os.SystemClock.currentThreadTimeMillis() - cpu0} songs=${it.songs.size} listens=${it.listens.size} edges=${it.edges.size}")
            if (inputKeeper.lastRead == EngineInputKeeper.Read.WHOLE) keepSnapshot()
        }
    }

    /**
     * Under the input's lock, once a process: the kept input of the last one put back (EngineInputSnapshot), when nothing is
     * kept yet and its snapshot stands (this app's, this install's, its whole read younger than six hours). The keeper then
     * brings it up to date by its own marks, as it does what it kept in memory, instead of reading the library whole.
     */
    private fun restoreSnapshot(now: Long, key: EngineInputKeeper.Key): Boolean {
        if (snapshotLooked || inputKeeper.state() != null) return false
        snapshotLooked = true
        val t0 = System.nanoTime()
        val cpu0 = android.os.SystemClock.currentThreadTimeMillis()
        val snap = runCatching { EngineInputSnapshot.read(engineKeptDir, keptIdentity) }.onFailure { Log.w("HomeViewModel", "The engine's snapshot was not read", it) }.getOrNull()
        val took = "ms=${(System.nanoTime() - t0) / 1_000_000} cpu ms=${android.os.SystemClock.currentThreadTimeMillis() - cpu0}"
        // Read under another source of similar songs or files' twins, it would be read whole at once: not worth putting back.
        if (snap == null || snap.keeper.key != key || !EngineInputSnapshot.young(snap.keeper.readAt, now)) {
            LoadTiming.mark("engine input snapshot none found=${snap != null} $took")
            return false
        }
        keptReads.log.restore(snap.log)
        inputKeeper.restore(snap.keeper)
        LoadTiming.mark("engine input snapshot read $took songs=${snap.keeper.songs.size} edges=${snap.keeper.edges.size} age min=${(now - snap.keeper.readAt) / 60_000}")
        return true
    }

    /**
     * Under the input's lock, right after a whole read: what is kept now, and the listen log with it, written for the next
     * process (EngineInputSnapshot), in the background. Each song's base title is worked out first, which the next build
     * would do anyway, so the file holds them and a new process's first build works none out. Not where Battery use or
     * Android's saver holds back work done ahead.
     */
    private fun keepSnapshot() {
        if (!aheadAllowed()) return
        val state = inputKeeper.state() ?: return
        val log = keptReads.log.state()
        viewModelScope.launch(Dispatchers.IO) {
            val t0 = System.nanoTime()
            val cpu0 = android.os.SystemClock.currentThreadTimeMillis()
            runCatching {
                // From the end, while a build that came meanwhile works them out from the start: met in the middle, each once.
                for (s in state.songs.values.toList().asReversed()) s.baseTitle
                val keys = android.os.SystemClock.currentThreadTimeMillis() - cpu0
                val size = EngineInputSnapshot.write(engineKeptDir, EngineInputSnapshot.Snap(keptIdentity, state, log))
                LoadTiming.mark("engine input snapshot written ms=${(System.nanoTime() - t0) / 1_000_000} cpu ms=${android.os.SystemClock.currentThreadTimeMillis() - cpu0} keys cpu ms=$keys bytes=$size")
            }.onFailure { Log.w("HomeViewModel", "The engine's snapshot was not written", it) }
        }
    }

    /** Whether work done ahead for a pull to come is wanted: not where Battery use keeps to Saver, nor in Android's saver. */
    private fun aheadAllowed(): Boolean {
        if (!BatteryUse.buildsUnseenRows(context.batteryModeNow())) return false
        val power = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        return power?.isPowerSaveMode != true
    }

    /**
     * Under Unreleased.HOME_PIPELINE, the engine's input read whole in the background when none is kept yet, or the one
     * kept is old (EngineInputKeeper.MAX_AGE_MS), so a pull finds it ready: after a start that came back as it was left
     * (its row restored without reading anything), the first pull used to read the whole library. Not where Battery use
     * keeps rows nobody asked for from being built (Saver), nor in Android's battery saver. One at a time: a build that
     * comes meanwhile waits for the read under the input's lock and takes it.
     */
    private fun readInputAhead() {
        if (!Unreleased.HOME_PIPELINE || inputAhead != null) return
        if (!inputKeeper.wholeReadDue(System.currentTimeMillis())) return
        if (!BatteryUse.buildsUnseenRows(context.batteryModeNow())) return
        val power = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        if (power?.isPowerSaveMode == true) return
        inputAhead = viewModelScope.launch(Dispatchers.IO) {
            try {
                engineInputLock.withLock {
                    val now = System.currentTimeMillis()
                    val key = EngineInputKeeper.Key(similarMode(), LocalMatchWork.twins(context))
                    // The last process's kept input first, when its snapshot stands: then nothing is due (six hours).
                    val restored = restoreSnapshot(now, key)
                    if (!inputKeeper.wholeReadDue(now)) {
                        if (!restored) return@withLock
                        // Restored: brought up to date now, still ahead of the pull, which then reads only what it adds.
                        val t0 = System.nanoTime()
                        val cpu0 = android.os.SystemClock.currentThreadTimeMillis()
                        inputKeeper.get(now, key)
                        LoadTiming.mark("engine input read ahead ${inputKeeper.lastRead} ms=${(System.nanoTime() - t0) / 1_000_000} cpu ms=${android.os.SystemClock.currentThreadTimeMillis() - cpu0}")
                        if (inputKeeper.lastRead == EngineInputKeeper.Read.WHOLE) keepSnapshot()
                        return@withLock
                    }
                    val t0 = System.nanoTime()
                    val cpu0 = android.os.SystemClock.currentThreadTimeMillis()
                    inputKeeper.whole(now, key)
                    LoadTiming.mark("engine input read ahead ms=${(System.nanoTime() - t0) / 1_000_000} cpu ms=${android.os.SystemClock.currentThreadTimeMillis() - cpu0}")
                    keepSnapshot()
                }
                // And what the listener knows, which a build reads next (kept until a table it is read from changes), with
                // the input's lock let go: a build waits for neither.
                knownNow()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("HomeViewModel", "The engine's input was not read ahead", e)
            } finally {
                inputAhead = null
            }
        }
    }

    /**
     * Whether Home opens on engine rows kept from before, which stand as Battery use has them
     * ([rowStands]): Quick picks is the engine's, its last build would be restored, and so would
     * Discover's where it is shown. Looked up without restoring anything, which the first build does.
     */
    private suspend fun opensOnKeptRows(): Boolean {
        val source = quickPicksSource()
        if (source != QuickPicksSource.ENGINE && source != QuickPicksSource.COMPARE) return false
        val now = System.currentTimeMillis()
        val (engine, engineFirst) = latestAndFirst(1) ?: return false
        if (!rowIsFresh(engineFirst.builtAt, engineFirst.sessionId, engineFirst.bucket, now)) return false
        if (engine.contextChip != context.dataStore.get(ContextChipKey, 0) || engine.lean != storedLean().code) return false
        if (!discoverWanted()) return true
        val (_, discoverFirst) = latestAndFirst(DISCOVER_ROW_KEY) ?: return false
        return rowIsFresh(discoverFirst.builtAt, discoverFirst.sessionId, discoverFirst.bucket, now)
    }

    /**
     * [rowKey]'s latest build, and the build it was first shown in (RowAge): every start that showed a row again logged
     * it anew, so its age, and its session and part of the day, are its first showing's. Null when it has no build.
     */
    private fun latestAndFirst(rowKey: Int): Pair<RowBuild, RowBuild>? {
        val builds = database.lastBuilds(rowKey, RowAge.LOOK_BACK)
        val last = builds.firstOrNull() ?: return null
        return last to (RowAge.firstShowing(builds) { b -> RowBuildCodec.decode(b.cards).map { it.songId } } ?: last)
    }

    private fun currentSessionOf(now: Long): Long = runCatching {
        database.openListens().firstOrNull()?.sessionId ?: database.lastListen()?.takeIf { now - it.endedAt <= SESSION_GAP_MS }?.sessionId
    }.getOrNull() ?: -1L

    private fun rowIsFresh(builtAt: Long, session: Long, bucket: Int, now: Long): Boolean =
        rowStands(builtAt, session == currentSessionOf(now), bucket == dayPartBucket(now, java.util.TimeZone.getDefault().getOffset(now) / 60_000), now)

    /**
     * Whether a row built at [builtAt] stands when Home appears, as Battery use has it
     * (BatteryUse.rowStands): on Full until a new session, a new part of the day or three hours, as
     * before; on Balanced at least three hours and then until enough was played or a day went by;
     * on Saver until a pull to refresh. A pull, and a change of what the row is built under, are
     * decided by the callers. The listens since the build are counted only where Balanced asks.
     */
    private fun rowStands(builtAt: Long, sameSession: Boolean, sameDayPart: Boolean, now: Long): Boolean {
        // A build time of 0 is how a change of what the row is built under asks for a new one (a
        // source of similar songs, a seed or a song turned down): in every mode, Saver's included.
        if (builtAt <= 0L) return false
        val mode = context.batteryModeNow()
        val since = if (mode == BatteryMode.BALANCED) runCatching { database.listenCountSince(builtAt) }.getOrDefault(0) else 0
        return BatteryUse.rowStands(mode, now - builtAt, sameSession, sameDayPart, since)
    }

    /** The last engine build from the database, when it is still fresh: shown at once, no seconds of building. */
    private suspend fun restoreEngineRow(now: Long): BuiltRow? = withContext(Dispatchers.IO) {
        val (last, first) = latestAndFirst(1) ?: return@withContext null
        if (!rowIsFresh(first.builtAt, first.sessionId, first.bucket, now)) return@withContext null
        if (last.contextChip != context.dataStore.get(ContextChipKey, 0)) return@withContext null
        // Built under another lean than the one chosen now: not the row that was left.
        val stored = storedLean()
        if (last.lean != stored.code) return@withContext null
        val cards = RowBuildCodec.decode(last.cards)
        if (cards.size < EngineRow.fewestShown(last.contextChip)) return@withContext null
        // Under Discover, built again rather than shown with a song the listener knows now: liked,
        // saved or played since, or let in before the rule was made strict (21 Nov 2026), when the
        // chip's row was half familiar songs.
        val discoverHeard = if (last.contextChip == ContextChip.DISCOVER) knownNow() else null
        if (discoverHeard != null && cards.any { it.lane !in setOf(Lane.EXPLORE, Lane.RELATED) || discoverHeard.knows(it.songId, null, null) }) return@withContext null
        val familiarity = context.dataStore.get(FamiliarityKey, 25)
        val p = engineParams(familiarity)
        // The quotas the build had, from the settings it was built under, Familiarity included:
        // they were taken at the dial alone, so Why these? gave the wrong Again count after a cold start.
        val shape = EngineRow.shape(p, last.dial / 100.0, false, last.contextChip, stored)
        val applied = Lean.ofCode(last.leanApplied)
        val lead = applied.lane
        // A lane was to lead and the build followed no lean: the lean had too little and the row
        // is Auto's, with Auto's quotas. Which of the two reasons is not kept, so the heading
        // takes the usual one, a lane with nothing.
        val gaveWay = if (shape.lead != null && lead == null) LeanGaveWay(shape.lean, nothing = true) else null
        // The most lead cards one artist holds, which is at least what the build allowed; the
        // build's own figure is not kept, and the tidy pass only needs one that lets them all stay.
        val cap = if (lead == null) p.maxPerArtist else {
            val leadIds = cards.filter { it.lane == lead }.map { it.songId }
            val byArtist = runCatching { database.songsByIds(leadIds).first() }.getOrDefault(emptyList())
                .groupingBy { it.artists.firstOrNull()?.name?.trim()?.lowercase() }.eachCount().filterKeys { !it.isNullOrEmpty() }
            maxOf(p.maxPerArtist, byArtist.values.maxOrNull() ?: 0)
        }
        BuiltRow(
            cards, EngineLoader.parseSeeds(last.seeds), RowBuildCodec.decode(last.pool), if (gaveWay != null) shape.autoQuotas else shape.quotas, last.lastFmShare,
            lean = applied, leanPlaced = if (lead == null) 0 else cards.count { it.lane == lead }, leadArtistCap = cap, leadWeight = last.leadWeight,
            gaveWay = gaveWay,
        ).also {
            lastEngineRow = it; lastEngineBuildAt = first.builtAt; lastEngineSession = first.sessionId; lastEngineBucket = first.bucket
            lastEngineFamiliarity = familiarity; lastEngineChip = last.contextChip
            lastEngineHeard = discoverHeard
            lastEngineLean = stored
            lastEngineSimilarLastAt = if (it.asked == Lean.SIMILAR && last.sessionId == -1L) runCatching { database.lastListen()?.endedAt }.getOrNull() else null
        }
    }

    /**
     * Whether Home can open without going to YouTube: only when Quick picks is the engine's row
     * and a fresh build of it comes back from the database, so the row is the one that was left.
     * The restore is kept, and the opening pass shows it without building.
     */
    private suspend fun opensAsLeft(): Boolean =
        quickPicksSource() == QuickPicksSource.ENGINE && restoreEngineRow(System.currentTimeMillis()) != null

    /**
     * With another source showing, the engine still builds its row in the background and keeps
     * it, unseen, so a day later How it's doing can say whether it would have held what was
     * played. Skipped while the last one is fresh, and on battery saver.
     */
    private fun shadowBuild() {
        if (!context.dataStore.get(ShadowComparisonKey, true)) return
        // Not while Battery use is on Saver: a row nobody sees (BatteryUse.buildsUnseenRows).
        if (!BatteryUse.buildsUnseenRows(context.batteryModeNow())) return
        val power = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        if (power?.isPowerSaveMode == true) return
        viewModelScope.launch(Dispatchers.Default) {
            runCatching {
                val now = System.currentTimeMillis()
                val last = database.lastBuild(SHADOW_ROW_KEY)
                // Under the lean chosen now, so "would Best recommendations have held it" judges the
                // row this listener would actually get; chip Auto, as the shadow always was.
                val stored = storedLean()
                if (last != null && rowIsFresh(last.builtAt, last.sessionId, last.bucket, now) && last.lean == stored.code) return@launch
                val mode = similarMode()
                val input = engineInput(now, mode)
                val weights = runCatching { learning.weights() }.getOrDefault(Weights.PRIORS)
                val row = EngineRow.build(input, weights = weights, p = engineParams(), dial = context.dataStore.get(AdventurousnessKey, DefaultAdventurousness) / 100.0, lastFmShare = lastFmShare(mode, now), stored = stored, learned = learnedForAuto())
                if (row.cards.isEmpty()) return@launch
                database.transactionNow {
                    insert(RowBuild(
                        builtAt = now, rowKey = SHADOW_ROW_KEY, sessionId = currentSessionOf(now), bucket = input.bucket, dial = context.dataStore.get(AdventurousnessKey, DefaultAdventurousness),
                        seeds = EngineLoader.seedsJson(row.seeds), weights = weights.asMap().entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" },
                        pool = RowBuildCodec.encode(row.pool), cards = RowBuildCodec.encode(row.cards),
                        shownIds = row.cards.joinToString("\n") { it.songId },
                        lastFmShare = row.lastFmShare,
                        lean = stored.code, leanApplied = row.lean.code, leadWeight = row.leadWeight,
                    ))
                }
            }.onFailure { Log.w("HomeViewModel", "Shadow build failed", it) }
        }
    }

    private fun reasonOf(key: String, card: Card, input: EngineInput): CardReason = when (key) {
        "x_seed" -> CardReason(key, card.seedId?.let { input.songs[it]?.title })
        "x_art" -> CardReason(key, input.songs[card.songId]?.artistName)
        "x_ctx" -> CardReason(key, if (input.chip in ContextChip.MOODS) input.chip.toString() else null)
        else -> CardReason(key, null)
    }

    /**
     * The engine row, rebuilt when Home appears after a new session, in a new day part, three
     * hours after the last build, or on pull to refresh; otherwise the last build stands and only
     * the tidy pass moves it. Returns the row followed by its pool, as songs, or nothing when
     * there was not enough to build from.
     */
    private suspend fun buildEngineRow(force: Boolean): List<Song> = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis()
        LoadTiming.mark("engine build start force=$force")
        // Under Unreleased.HOME_PIPELINE a pull's learning run goes on beside its input and the row built ahead for it (12
        // Dec 2026, his "make it FASTER": a second of each pull): that row was built with the weights it had and is shown
        // as it is, and what this run learns reaches the row built after it (buildAhead waits for it). A row built now
        // waits for it, as before.
        val pullLearning = if (Unreleased.HOME_PIPELINE && force) viewModelScope.async(Dispatchers.Default) {
            runCatching { learning.run(now) }.onFailure { Log.w("HomeViewModel", "The loop failed", it) }
            Unit
        }.also { learningAfterPull = it } else null
        if (pullLearning == null) {
            runCatching { learning.run(now) }.onFailure { Log.w("HomeViewModel", "The loop failed", it) }
            weightsInUse = runCatching { learning.weights() }.getOrDefault(Weights.PRIORS)
            LoadTiming.mark("engine learning done")
        }
        // A build asked again meanwhile (a pull during a start's build, Unreleased.HOME_PIPELINE) gives way here and after
        // the input, not at its end: the input it read stays for the next one, and the build lock is let go at once.
        ensureActive()
        if (lastEngineRow == null && !force) restoreEngineRow(now)
        val restored = lastEngineRow
        val session = currentSessionOf(now)
        val familiarityNow = context.dataStore.get(FamiliarityKey, 25)
        val leanNow = storedLean()
        // A row that stands, restored from the database or kept from the last build, is shown as it
        // was without reading the library first, whenever that read would be needed: on Balanced
        // and Saver a row stands for hours, and the read kept in memory only for five minutes.
        if (restored != null && !force && familiarityNow == lastEngineFamiliarity && context.dataStore.get(ContextChipKey, 0) == lastEngineChip &&
            leanNow == lastEngineLean && engineInputWouldRead(now) &&
            rowStands(lastEngineBuildAt, session == lastEngineSession, lastEngineBucket == dayPartBucket(now, java.util.TimeZone.getDefault().getOffset(now) / 60_000), now)) {
            engineReasons.value = (restored.cards + restored.pool).associate { c -> c.songId to c.reasons.map { CardReason(it, null) } }
            engineSeeds.value = restored.seeds.map { it to it }; engineQuotas.value = restored.quotas
            val wanted = (restored.cards + restored.pool).map { it.songId }
            // The seeds are looked up as well. They are songs that were played, rarely among the
            // row's own cards, so with only the cards read, Why these? listed video ids under
            // "Built around" after every cold start, and the captions lost their "Because you
            // played" song.
            val byId = database.songsByIds((wanted + restored.seeds + (restored.cards + restored.pool).mapNotNull { it.seedId }).distinct()).first().associateBy { it.id }
            engineSeeds.value = restored.seeds.map { id -> id to (byId[id]?.song?.title ?: id) }
            val chipNow = context.dataStore.get(ContextChipKey, ContextChip.AUTO)
            engineReasons.value = (restored.cards + restored.pool).associate { c -> c.songId to c.reasons.map { key -> when (key) { "x_seed" -> CardReason(key, c.seedId?.let { byId[it]?.song?.title }); "x_art" -> CardReason(key, byId[c.songId]?.artists?.firstOrNull()?.name); "x_ctx" -> CardReason(key, if (chipNow in ContextChip.MOODS) chipNow.toString() else null); else -> CardReason(key, null) } } }
            LoadTiming.mark("engine row stands")
            return@withContext wanted.mapNotNull { byId[it] }
        }
        val mode = similarMode()
        // Playing now follows the session, so it never builds from an input older than the last
        // listen: the five-minute cache would otherwise miss the songs just played and the related
        // lists fetched for the one playing. Every other row keeps the cache as it was.
        if (Lean.applied(leanNow, context.dataStore.get(ContextChipKey, ContextChip.AUTO), false) == Lean.SIMILAR) {
            val cached = engineInputCache
            if (cached != null && LeanRow.inputBehind(runCatching { database.latestListenStart() }.getOrNull(), cached.second.listens.maxOfOrNull { it.startedAt })) engineInputCache = null
        }
        val input = engineInput(now, mode)
        LoadTiming.mark("engine input in")
        // The whole app's processor time from here to the row (the build, and the compiler and collector meanwhile).
        val rowCpu0 = android.os.Process.getElapsedCpuTime()
        ensureActive()
        val standing = lastEngineRow
        // A refresh asks for something else: the last row's songs sit this build out and its
        // seeds are damped as if they had just been used, which they were. Under Playing now the
        // lead cards past the first column may come back, see LeanRow.pullBanned.
        val variety = varietyOnNextBuild && standing != null
        varietyOnNextBuild = false
        val varied = if (variety) input.copy(
            pastSeeds = input.pastSeeds + PastSeeds(now, standing!!.seeds),
            banned = LeanRow.pullBanned(standing.cards, standing.lean, EngineParams.DEFAULT.columns),
        ) else input
        val familiarity = context.dataStore.get(FamiliarityKey, 25)
        val chip = context.dataStore.get(ContextChipKey, ContextChip.AUTO)
        engineChipTagged.value = if (chip in ContextChip.MOODS) input.listens.count { it.contextChip == chip } else -1
        // Under Unreleased.HOME_PIPELINE a pull takes the row built ahead for it (buildAhead), when it is still the row this
        // build would make; else it builds, as always.
        val builtAhead = if (Unreleased.HOME_PIPELINE && force) takeAhead(standing, underNow(mode), input) else null
        // None to take: this pull builds its own row, with what its learning run learned.
        if (pullLearning != null && builtAhead == null) {
            pullLearning.await()
            weightsInUse = runCatching { learning.weights() }.getOrDefault(Weights.PRIORS)
            LoadTiming.mark("engine learning done")
        }
        val row = if (standing != null && !force && familiarity == lastEngineFamiliarity && chip == lastEngineChip && leanNow == lastEngineLean &&
            rowStands(lastEngineBuildAt, session == lastEngineSession, input.bucket == lastEngineBucket, now)) standing
        else (builtAhead?.let { ahead -> lastEngineHeard = ahead.heard; weightsInUse = ahead.weights; ahead.row }
            ?: EngineRow.build(varied.copy(notSeeds = rejectedSeeds.toSet(), chip = chip, known = knownNow().also { lastEngineHeard = it }), weights = weightsInUse, p = engineParams(familiarity), dial = context.dataStore.get(AdventurousnessKey, DefaultAdventurousness) / 100.0, lastFmShare = lastFmShare(mode, now), stored = leanNow, learned = learnedForAuto())).also {
            lastEngineRow = it; lastEngineBuildAt = now; lastEngineSession = session; lastEngineBucket = input.bucket; lastEngineFamiliarity = familiarity; lastEngineChip = chip
            // The share the row was given, for the Recommendations page's picture of the new Auto.
            it.mixShare?.let { share -> viewModelScope.launch(Dispatchers.IO) { context.dataStore.edit { prefs -> prefs[MixShareKey] = share.toFloat() } } }
            lastEngineLean = leanNow
            lastEngineSimilarLastAt = if (it.asked == Lean.SIMILAR && session == -1L) runCatching { database.lastListen()?.endedAt }.getOrNull() else null
            Log.d("HomeViewModel", "engine row: ${it.cards.size} cards, ${it.pool.size} in the pool, ${it.seeds.size} seeds, lean ${it.lean} (${it.leanPlaced} of ${it.lean.lane?.let { l -> it.quotas[l] } ?: 0})${it.gaveWay?.let { g -> ", ${g.lean} gave way" }.orEmpty()}, from ${input.songs.size} songs, ${input.listens.size} listens, ${input.edges.size} edges in ${System.currentTimeMillis() - now} ms")
        }
        engineReasons.value = (row.cards + row.pool).associate { c -> c.songId to c.reasons.map { reasonOf(it, c, input) } }
        engineSeeds.value = row.seeds.map { it to (input.songs[it]?.title ?: it) }
        engineQuotas.value = row.quotas
        LoadTiming.mark("engine row ready cards=${row.cards.size} built=${row !== standing} app cpu ms=${android.os.Process.getElapsedCpuTime() - rowCpu0}")
        if (row.cards.size < EngineRow.fewestShown(chip)) return@withContext emptyList()
        val wanted = (row.cards + row.pool).map { it.songId }
        val byId = database.songsByIds(wanted).first().associateBy { it.id }
        wanted.mapNotNull { byId[it] }
    }

    /** What the engine's row is built under now, beside its input (NextRow.Under). */
    private fun underNow(mode: SimilarSource) = NextRow.Under(
        chip = context.dataStore.get(ContextChipKey, ContextChip.AUTO),
        lean = storedLean(),
        familiarity = context.dataStore.get(FamiliarityKey, 25),
        dial = context.dataStore.get(AdventurousnessKey, DefaultAdventurousness),
        mode = mode,
        notSeeds = rejectedSeeds.toSet(),
    )

    /** The next pull's row, built ahead after [after], with what it was built under and from once it has read them. */
    private class Ahead(val after: BuiltRow) {
        lateinit var job: Deferred<NextRow.Built?>

        /** Past its wait for Home to settle, building: a pull that comes meanwhile waits for it rather than build twice. */
        @Volatile var building = false

        /** When it read its input (System.currentTimeMillis), once building. */
        @Volatile var at = 0L
        @Volatile var under: NextRow.Under? = null
        @Volatile var stamp: NextRow.Stamp? = null
    }

    @Volatile private var ahead: Ahead? = null

    /** The learning run of the last pull, which may go on after its row is shown (buildEngineRow): a row built ahead waits for it. */
    @Volatile private var learningAfterPull: Deferred<Unit>? = null

    /** Whether this process has looked for the row the last one built ahead: once, at its first row of the engine's. */
    @Volatile private var keptAheadLooked = false

    /**
     * The row the last process built ahead (NextRowFile), once a process, when it followed [after], the row on screen now
     * (the same cards in the same order, the same seeds): one it read back from the database as the row that was left.
     * Whether it is the row a pull would build now, NextRow decides at that pull. Any other is let go.
     */
    private fun keptAhead(after: BuiltRow): NextRowFile.Saved? {
        if (keptAheadLooked) return null
        keptAheadLooked = true
        val saved = runCatching { NextRowFile.read(engineKeptDir, keptIdentity) }.getOrNull() ?: return null
        if (NextRowFile.followed(saved, after)) return saved
        NextRowFile.delete(engineKeptDir)
        LoadTiming.mark("engine next row kept from the last process let go: another row on screen")
        return null
    }

    /**
     * Under Unreleased.HOME_PIPELINE, the next pull's row built ahead once Quick picks' row is in, a start's or a pull's
     * (NextRow): the build that pull would make, from the same kept input and by the same rule (the engine's last row
     * sits it out, its seeds damped), so the next pull shows it at once. It begins once Home has settled (every shelf of this pull in, or half a minute),
     * never in front of what is loading, and not where Battery use or Android's saver holds back rows nobody asked for.
     * One at a time: a newer one replaces it.
     */
    private fun buildAhead() {
        if (!Unreleased.HOME_PIPELINE) return
        if (!BatteryUse.buildsUnseenRows(context.batteryModeNow())) return
        val power = context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        if (power?.isPowerSaveMode == true) return
        val after = lastEngineRow ?: return
        val runner = homeNow?.runner
        // The row the last process built ahead after this very row, kept (NextRowFile): put in place at once, so a pull
        // made as Home opens can take it by NextRow's rules, and checked again once Home has settled, where a row built
        // ahead now would be built: standing, nothing is built; not, it is built as below.
        keptAhead(after)?.let { kept ->
            val held = Ahead(after).apply {
                job = kotlinx.coroutines.CompletableDeferred(NextRow.Built(kept.row, null, kept.weights))
                at = kept.at; under = kept.under; stamp = kept.stamp; building = true
            }
            ahead?.job?.cancel()
            ahead = held
            LoadTiming.mark("engine next row kept from the last process cards=${kept.row.cards.size} age min=${(System.currentTimeMillis() - kept.at) / 60_000}")
            viewModelScope.launch(Dispatchers.Default) {
                runner?.let { withTimeoutOrNull(AHEAD_AFTER_MS) { it.busy.first { busy -> !busy } } }
                if (ahead !== held) return@launch
                val stands = try {
                    val mode = similarMode()
                    val input = engineInput(System.currentTimeMillis(), mode)
                    NextRow.stands(held.after, lastEngineRow, held.under, underNow(mode), held.stamp, NextRow.stampOf(input), input.now - held.at)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("HomeViewModel", "The kept next row was not checked", e)
                    false
                }
                LoadTiming.mark("engine next row kept ${if (stands) "stands" else "built again"}")
                if (!stands && ahead === held) buildAhead()
            }
            return
        }
        val made = Ahead(after)
        made.job = viewModelScope.async(Dispatchers.Default) {
            runner?.let { withTimeoutOrNull(AHEAD_AFTER_MS) { it.busy.first { busy -> !busy } } }
            made.at = System.currentTimeMillis()
            made.building = true
            // The processor's time it takes, for the timing lines: the whole app's from here (the input's update, what
            // the listener knows, the build, and the collector's and compiler's threads meanwhile), and the build's own.
            val t0 = System.nanoTime()
            val cpu0 = android.os.Process.getElapsedCpuTime()
            try {
                val now = made.at
                val mode = similarMode()
                made.under = underNow(mode)
                val input = engineInput(now, mode)
                made.stamp = NextRow.stampOf(input)
                val under = made.under!!
                // What the last pull's learning run learned, which may still be under way.
                learningAfterPull?.await()
                val weights = runCatching { learning.weights() }.getOrDefault(Weights.PRIORS)
                val heard = knownNow()
                val varied = input.copy(
                    pastSeeds = input.pastSeeds + PastSeeds(now, after.seeds),
                    banned = LeanRow.pullBanned(after.cards, after.lean, EngineParams.DEFAULT.columns),
                )
                val buildCpu0 = android.os.SystemClock.currentThreadTimeMillis()
                val row = EngineRow.build(
                    varied.copy(notSeeds = under.notSeeds, chip = under.chip, known = heard), weights = weights, p = engineParams(under.familiarity),
                    dial = under.dial / 100.0, lastFmShare = lastFmShare(mode, now), stored = under.lean, learned = learnedForAuto(),
                )
                val buildCpu = android.os.SystemClock.currentThreadTimeMillis() - buildCpu0
                LoadTiming.mark("engine next row built ahead cards=${row.cards.size} ms=${(System.nanoTime() - t0) / 1_000_000} app cpu ms=${android.os.Process.getElapsedCpuTime() - cpu0} build cpu ms=$buildCpu")
                // Kept for the first pull of the next process too, should this one be let go before that pull (NextRowFile).
                val stamp = made.stamp
                if (stamp != null && row.cards.isNotEmpty()) viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        NextRowFile.write(engineKeptDir, NextRowFile.Saved(keptIdentity, after.cards.map { it.songId }, after.seeds, now, under, stamp, row, weights))
                    }.onFailure { Log.w("HomeViewModel", "The next row was not kept", it) }
                }
                NextRow.Built(row, heard, weights)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("HomeViewModel", "The next row was not built ahead", e)
                null
            }
        }
        ahead?.job?.cancel()
        ahead = made
    }

    /**
     * The row built ahead for this pull, when it is still the row the pull would build: [standing] on screen, built
     * [under] the same, from an input that has not changed since (NextRow.stands). One under way that can still stand
     * is waited for: it is this pull's own build, begun earlier. Null otherwise, and it is let go.
     */
    private suspend fun takeAhead(standing: BuiltRow?, under: NextRow.Under, input: EngineInput): NextRow.Built? {
        val a = ahead ?: return null
        ahead = null
        // Taken or let go, it is used up: the next one is built after this pull's row, and kept in its place.
        withContext(Dispatchers.IO) { NextRowFile.delete(engineKeptDir) }
        val s0 = System.nanoTime()
        val stamp = NextRow.stampOf(input)
        val stampMs = (System.nanoTime() - s0) / 1_000_000
        val age = input.now - a.at
        // Still waiting for Home to settle: nothing built yet, the pull builds at once.
        if (!a.building || !NextRow.mayStand(a.after, standing, a.under, under, a.stamp, stamp, age)) {
            a.job.cancel()
            LoadTiming.mark("engine next row let go stamp ms=$stampMs")
            return null
        }
        val built = try {
            a.job.await()
        } catch (e: CancellationException) {
            if (!currentCoroutineContext().isActive) throw e
            null
        }
        val stands = built != null && NextRow.stands(a.after, standing, a.under, under, a.stamp, stamp, age)
        LoadTiming.mark("engine next row ${if (stands) "taken" else "let go"} stamp ms=$stampMs")
        return built?.takeIf { stands }
    }

    /**
     * Every song the listener knows, read from the database once for the row being built
     * (EngineLoader.known): what Discover keeps out, and what may never be called "New to you".
     * Nothing, rather than no row, if the read fails; the engine still keeps to the rule from its
     * own input then, playlists aside.
     */
    private suspend fun knownNow(): HeardSet = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        // With the kept input's rows under the flag, whose base titles its builds work out anyway (HeardSet.of).
        runCatching { EngineLoader.known(database, if (Unreleased.HOME_PIPELINE) inputKeeper.state()?.songs else null) }.onFailure { reportException(it) }.getOrDefault(HeardSet.EMPTY)
            .also { LoadTiming.mark("engine known in ms=${(System.nanoTime() - t0) / 1_000_000}") }
    }

    /**
     * Rank with your listening: the chosen source's pool in the engine's order. The shelf is only
     * ranked once it has been fetched afresh, never the stale one still on screen, or a pull to
     * refresh would reshuffle the old shelf and then replace it, which reads as a glitch.
     */
    private suspend fun rankPools(includeShelf: Boolean) {
        val src = quickPicksSource()
        // The engine's row is in the order it was built in and has its own way of varying.
        if ((src == QuickPicksSource.ENGINE || src == QuickPicksSource.COMPARE) && engineFallback.value == 0) return
        val (ranked, shelf) = rankedPools(quickPicksPool, if (includeShelf) ytQuickPicksPool else null, ytTier)
        quickPicksPool = ranked
        if (includeShelf) ytQuickPicksPool = shelf
    }

    /**
     * [local] and YouTube's [yt] pool in the engine's order (Rank with your listening), YouTube's inside each of its
     * [tier]s, then what each row has shown lately at the back: [rankPools], and the runner's Quick picks
     * (Unreleased.HOME_PIPELINE).
     */
    private suspend fun rankedPools(local: List<Song>, yt: List<SongItem>?, tier: Map<String, Int>): Pair<List<Song>, List<SongItem>?> {
        var ranked = local
        var shelf = yt
        if (context.dataStore.get(RankWithListeningKey, true)) {
            val ids = ranked.map { it.id } + shelf.orEmpty().map { it.id }
            val order = if (ids.isEmpty()) null else runCatching { withContext(Dispatchers.Default) {
                val input = engineInput(System.currentTimeMillis())
                runCatching { learning.run() }.onFailure { Log.w("HomeViewModel", "The loop failed", it) }
                weightsInUse = runCatching { learning.weights() }.getOrDefault(Weights.PRIORS)
                EngineRow.rankSampled(input, ids, weightsInUse).withIndex().associate { it.value to it.index }
            } }.onFailure { reportException(it) }.getOrNull()
            if (order != null) {
                ranked = ranked.sortedBy { order[it.id] ?: Int.MAX_VALUE }
                // Ranked inside each tier: the shelf's own songs first however they score, so the
                // row as it opens is YouTube's Quick picks and the other tiers are what a refresh
                // reaches for.
                shelf = shelf?.sortedWith(compareBy({ tier[it.id] ?: 9 }, { order[it.id] ?: Int.MAX_VALUE }))
            }
        }
        // Whatever the order so far, what the row has shown lately goes to the back, so that a
        // refresh is new songs and not the same ones again.
        synchronized(recentlyShown) {
            ranked = recentlyShown.order("lib", ranked) { it.id }
            shelf = shelf?.let { pool -> recentlyShown.order("yt", pool) { it.id } }
        }
        return ranked to shelf
    }

    /** One of the widget's lists, filled from the row the app is showing. Cheap when no widget exists. */
    private fun fillWidget(which: WidgetList, songs: List<MediaMetadata>) {
        if (songs.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { WidgetStore.setList(context, which, songs) }
                .onFailure { Log.w("HomeViewModel", "Could not fill the widget", it) }
        }
    }

    /**
     * One pass at a time. The Discover row's build ends in a pass of its own, beside a load's, and
     * one that read the last refresh's just-played list could otherwise finish after the load's
     * and put back a song that had just been played.
     */
    private val tidyLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun tidyRows() = withContext(Dispatchers.IO) { tidyLock.withLock { tidyRowsNow() } }

    /**
     * The lean as the row on screen shows it, or null with none applied. Under Try both only the
     * engine's own cards count, so Why these? says what is really there.
     */
    private fun leanOnScreenOf(row: BuiltRow?, shown: List<Song>, laneOf: Map<String, Lane>, source: QuickPicksSource, chosen: Lean = lastEngineLean): LeanOnScreen? {
        // The lean had too little to give and the row is Auto's: none of its cards are the lean's.
        row?.gaveWay
            ?.let { return LeanOnScreen(chosen, it.lean, 0, 0, 0, shown.size, lastEngineSimilarLastAt, it) }
        val lead = row?.lean?.lane ?: return null
        val onScreen = shown.count { laneOf[it.id] == lead && (source != QuickPicksSource.COMPARE || compareTeams[it.id] == 1) }
        return LeanOnScreen(chosen, row.lean, row.quotas[lead] ?: 0, row.leanPlaced, onScreen, shown.size, lastEngineSimilarLastAt)
    }

    /**
     * Playing now follows the session: when Home comes back into view and enough listens heard
     * well have started since the row was built, none of them from the row or its widget, the
     * row is due to be built again. See [EngineParams.leanSimilarRebuildListens]; 0 turns it off.
     * A row that gave way to Auto's for want of related songs follows the session too, since the
     * songs played since may be the ones that have some.
     */
    private suspend fun similarRebuildDue(): Boolean = runCatching {
        // On Battery use's Saver only a pull to refresh builds the row (BatteryUse.rowFollowsSession).
        if (!BatteryUse.rowFollowsSession(context.batteryModeNow())) return false
        val row = lastEngineRow ?: return false
        if (row.asked != Lean.SIMILAR || engineFallback.value != 0) return false
        val source = quickPicksSource()
        if (source != QuickPicksSource.ENGINE && source != QuickPicksSource.COMPARE) return false
        val p = engineParams()
        if (p.leanSimilarRebuildListens <= 0) return false
        val listens = database.listensSince(lastEngineBuildAt)
        if (listens.size < p.leanSimilarRebuildListens) return false
        val likedAt = database.songsByIds(listens.map { it.songId }.distinct()).first().associate { s ->
            s.id to s.song.likedDate?.let { d -> storedLocalToInstant(Converters().dateToTimestamp(d)!!) }?.takeIf { s.song.liked }
        }
        LeanRow.similarRebuildDue(row.asked, LeanRow.heardWellSince(listens, { likedAt[it] }, p), p)
    }.onFailure { Log.w("HomeViewModel", "Could not count the listens since the build", it) }.getOrDefault(false)

    /**
     * The rules every row is tidied by, read now (HomeTidy): the pass's switch, what the switches under Library and
     * content hide (out of every row YouTube fills; the library's rows lose a blocked artist's songs, as stored songs do
     * not keep YouTube's marks), the AI filter (never a song of the library itself or of a playlist the listener made),
     * and with the pass on, the just-played list taken at the last load and the bans and snoozes, which filter every
     * recommendation row whatever the source. Today's pass and the runner's (Unreleased.HOME_PIPELINE) read them alike.
     */
    private suspend fun homeTidyNow(): HomeTidy {
        val tidy = context.dataStore.get(TidyHomeRowsKey, true)
        val hidden = ContentFilter.current
        val ai = AiFilter.current
        if (!tidy) return HomeTidy(on = false, hidden = hidden, ai = ai)
        val now = System.currentTimeMillis()
        if (justPlayedSnapshot == null) snapshotJustPlayed()
        val played = justPlayedSnapshot.orEmpty()
        val restsHere = quickPicksSource() == QuickPicksSource.ENGINE || context.dataStore.get(RestsEverywhereKey, false)
        val exclusions = runCatching { database.engineExclusions(now) }.getOrDefault(emptyList()).filter { it.reason != ExclusionsViewModel.REASON_REST || restsHere }
        // A song gone from YouTube is left out by its id and nothing more. As a ban it would take
        // every card of the same title and artist with it, the upload that could be played in its
        // place included, which is the one thing a row should offer instead.
        val goneIds = exclusions.filter { it.kind == ExclusionsViewModel.KIND_SONG && it.reason == ExclusionsViewModel.REASON_GONE }
            .mapTo(HashSet()) { it.targetId }
        val bannedSongs = exclusions.filter { it.kind == ExclusionsViewModel.KIND_SONG && it.reason != ExclusionsViewModel.REASON_GONE }.map { it.targetId }
            .takeIf { it.isNotEmpty() }?.let { ids -> runCatching { database.songsByIds(ids).first() }.getOrDefault(emptyList()) }
            ?.map { PlayedSong(it.id, it.song.title, it.artists.firstOrNull()?.name) }.orEmpty()
        val bannedArtists = exclusions.filter { it.kind == ExclusionsViewModel.KIND_ARTIST }.flatMap { listOf(it.targetId, it.label.trim().lowercase()) }.toSet()
        return HomeTidy(on = true, hidden = hidden, ai = ai, played = played, bannedSongs = bannedSongs, bannedArtists = bannedArtists, goneIds = goneIds)
    }

    /** Every row through one pass, in screen order, by HomeTidy's rules: the same rules the runner tidies one shelf at a time by. */
    private suspend fun tidyRowsNow() {
        val rows = homeTidyNow()
        // The engine's row behind Quick picks, when it is the one showing (on its own or in Try
        // both), and its cards' lanes, for the lean's heading and what the pass keeps in place.
        val source = quickPicksSource()
        val engineRow = lastEngineRow?.takeIf { (source == QuickPicksSource.ENGINE || source == QuickPicksSource.COMPARE) && engineFallback.value == 0 }
        val laneOf = HomeTidy.lanes(engineRow)
        val pass = rows.pass()
        // The Again lane is allowed to offer something heard in the last day, because that is the
        // whole point of it. Nothing else is. See TidyPass.row.
        val againIds = HomeTidy.again(lastEngineRow)
        // Whichever Quick picks row is on screen goes first; the other is not shown and must not
        // claim songs from the rows below it.
        val ytShown = rows.on && ytRowOnScreen(ytQuickPicksPool)
        val picks = rows.quickPicks(pass, source, quickPicksPool, ytQuickPicksPool, engineFallback.value, engineRow, againIds)
        if (ytShown) {
            ytQuickPicks.value = picks.yt
            Log.d("HomeViewModel", "showing the YouTube row: ${ytQuickPicks.value?.size} of a pool of ${ytQuickPicksPool?.size} after tidy, first ${ytQuickPicks.value?.firstOrNull()?.title}")
            quickPicks.value = picks.local
        } else {
            quickPicks.value = picks.local
            ytQuickPicks.value = picks.yt
        }
        leanOnScreen.value = leanOnScreenOf(engineRow, if (ytShown) emptyList() else quickPicks.value.orEmpty(), laneOf, source)
        if (rows.on) LoadTiming.mark("home rows tidied yt=${ytQuickPicks.value?.size} picks=${quickPicks.value?.size} ytShown=$ytShown")
        // Under Quick picks, so it gives way to it; nothing just played, like Quick picks.
        // Held while a build is running, and claiming nothing then, as it is not what will be shown.
        // ListenBrainz's picks after the engine's own, which keep the first places (LbRecs.intoDiscover).
        if (discoverBuilding.get() == 0) discover.value = rows.discover(pass, discoverPool, listenBrainzPool, discoverWanted(), againIds)
        forgottenFavorites.value = rows.forgotten(pass, forgottenPool, againIds)
        keepListening.value = rows.keepListening(pass, keepListeningPool)
        similarRecommendations.value = rows.similar(pass, similarPool)
        // The widget's other two lists are these same rows, filled here where they settle, whichever way: with the tidy
        // pass off they used to stay empty or frozen.
        fillWidget(WidgetList.FORGOTTEN_FAVOURITES, forgottenFavorites.value.orEmpty().map { it.toMediaMetadata() })
        fillWidget(WidgetList.KEEP_LISTENING, keepListening.value.orEmpty().filterIsInstance<Song>().map { it.toMediaMetadata() })
        homePage.value = rows.feed(pass, homePagePool)
    }

    private var shownBuildIds: List<String> = emptyList()
    private var currentBuildId = 0L
    private var currentBuildSongs: List<String> = emptyList()
    private var currentTeam = 0
    private val loggedSlots = HashSet<Int>()
    private val impressionIds = HashMap<Int, Long>()

    /**
     * A new set of songs is on screen. Called whenever the shown list changes, including on refresh.
     *
     * With Unreleased.KEPT_QUICK_PICKS the row this load settled is also kept for the next start ([keepShown]), YouTube's
     * from [ytSongs], and a [kept] row, shown from before this start until the new one is ready, is recorded like any
     * other, except the engine's own and Try both's: their cards' lanes and scores belong to the build they came from,
     * read back with it when it stands, and a build recorded without them would teach the engine nothing.
     */
    fun quickPicksShown(source: Int, songs: List<MediaMetadata>, kept: Boolean = false, ytSongs: List<SongItem>? = null) {
        val ids = songs.map { it.id }
        // Before every return below: the visit's cards are those on screen, a kept row's included (homeVisitStarted).
        if (Unreleased.NEW_ENGINE) { visitRowIds = ids; visitRowKey = quickPicksRowKey(source) }
        if (kept) holdKeptRow()
        if (Unreleased.KEPT_QUICK_PICKS && !kept) keepShown(source, ids, ytSongs)
        if (kept && (source == 2 || source == 3)) return
        if (ids.isEmpty() || ids == shownBuildIds) return
        shownBuildIds = ids
        // The home screen widget shows the row the app is showing, so it is filled from the same
        // moment: what is on screen, whatever source it came from. This is deliberately outside
        // the history switch below, since a widget is a display and not a record of listening.
        fillWidget(WidgetList.QUICK_PICKS, songs)
        // Paused, nothing is recorded, and the last build has to go with it: left standing, a tap
        // after unpausing was logged against the old list's song in that slot, and the new
        // song's listen was graded as if it had been that one.
        if (context.dataStore.get(PauseListenHistoryKey, false)) {
            currentBuildId = 0L
            currentBuildSongs = ids
            return
        }
        // Under Unreleased.HOME_PIPELINE the row on screen comes with the build it was made from (QuickPicksRow.build):
        // the record is that build's, never one built since and not shown (his visit hold, a finger down).
        val shown = if (Unreleased.HOME_PIPELINE) homeQuickPicks.value?.shown?.takeIf { it.ids == ids } else null
        val now = System.currentTimeMillis()
        database.transaction {
            runCatching {
                // The song table is the anchor for everything the engine will ever say about a
                // song, and YouTube's row arrives from the feed, not from the table.
                songs.forEach { if (!songExists(it.id)) insert(it) }
                val sessionId = currentSessionOf(now)
                val rowKey = quickPicksRowKey(source)
                val engineRow = (if (Unreleased.HOME_PIPELINE) shown?.build?.row else lastEngineRow)?.takeIf { source == 2 || source == 3 }
                val weights = shown?.build?.weights ?: weightsInUse
                val lean = shown?.build?.lean ?: lastEngineLean
                currentBuildId = insert(RowBuild(
                    builtAt = now, rowKey = rowKey, sessionId = sessionId, bucket = dayPartBucket(now),
                    dial = context.dataStore.get(AdventurousnessKey, DefaultAdventurousness), contextChip = context.dataStore.get(ContextChipKey, 0),
                    seeds = EngineLoader.seedsJson(engineRow?.seeds.orEmpty()),
                    weights = if (engineRow != null) weights.asMap().entries.joinToString(",", "{", "}") { "\"${it.key}\":${it.value}" } else "{}",
                    pool = engineRow?.let { RowBuildCodec.encode(it.pool) },
                    cards = engineRow?.let { RowBuildCodec.encode(it.cards) },
                    // Every source, not just the engine's, so all three can be scored the same way.
                    shownIds = ids.joinToString("\n"),
                    lastFmShare = engineRow?.lastFmShare,
                    // The engine's own row and Try both carry the lean; every other row has none.
                    lean = if (engineRow != null) lean.code else 0,
                    leanApplied = engineRow?.lean?.code ?: 0,
                    leadWeight = engineRow?.leadWeight ?: 1.0,
                ))
                currentBuildSongs = ids
                currentTeam = rowKey
                recordedQuickPicks = shown
                loggedSlots.clear()
                impressionIds.clear()
            }.onFailure { Log.w("HomeViewModel", "Could not record the Quick picks build", it) }
        }
    }

    /** Weekday or weekend, times night 0 to 5, morning 6 to 11, afternoon 12 to 17, evening 18 to 23. */
    private fun dayPartBucket(at: Long): Int {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = at }
        val weekend = cal.get(java.util.Calendar.DAY_OF_WEEK).let { it == java.util.Calendar.SATURDAY || it == java.util.Calendar.SUNDAY }
        val part = cal.get(java.util.Calendar.HOUR_OF_DAY) / 6
        return (if (weekend) 4 else 0) + part
    }

    /** An impression, with the engine's record of the card when the engine placed it. */
    private fun impression(songId: String, slot: Int, at: Long): Impression {
        // Under Unreleased.HOME_PIPELINE against the build and the teams recorded with the row on screen.
        val recorded = if (Unreleased.HOME_PIPELINE) recordedQuickPicks else null
        val team = if (currentTeam == 5) (if (recorded != null) recorded.teams[songId] else compareTeams[songId]) ?: 1 else currentTeam
        val card = (if (Unreleased.HOME_PIPELINE) recorded?.build?.row else lastEngineRow)?.takeIf { team == 1 }?.let { r -> (r.cards + r.pool).firstOrNull { it.songId == songId } }
        return impressionOf(currentBuildId, songId, slot, team, at, card)
    }

    /** Under Unreleased.HOME_PIPELINE, the row on screen as recorded last, with its build and teams: on the transaction queue. */
    private var recordedQuickPicks: QuickPicksRow? = null

    /** The card's Provenance bits and, since the 0.14 engine's step 3, its origins from 16 up: one writer, CardImpressions. */
    private fun impressionOf(buildId: Long, songId: String, slot: Int, team: Int, at: Long, card: Card?): Impression =
        CardImpressions.shown(buildId, songId, slot, team, at, card)

    /** How long each Quick picks card and each Discover card stays on screen (0.13.5's recorder): see [VisibleTime]. */
    private val quickPicksTime = VisibleTime()
    private val discoverTime = VisibleTime()

    /**
     * The Quick picks cards in [slots] are in view since [at], as Home's settled row says them; none when Home goes out
     * of sight. The time of every card that left goes onto its impression. On the transaction queue, as the impressions
     * are written, so the build is the one they are written against and the time lands after the card's insert.
     */
    fun quickPicksInView(slots: Set<Int>, at: Long) {
        database.transaction { addTimeShown(quickPicksTime.update(currentBuildId, slots, at)) }
    }

    /** The same for the Discover row's cards: see [quickPicksInView]. */
    fun discoverInView(slots: Set<Int>, at: Long) {
        database.transaction { addTimeShown(discoverTime.update(discoverBuildId, slots, at)) }
    }

    private fun MusicDatabase.addTimeShown(times: List<TimeShown>) {
        if (times.isEmpty() || context.dataStore.get(PauseListenHistoryKey, false)) return
        runCatching { times.forEach { addVisibleMs(it.buildId, it.slot, it.ms) } }
            .onFailure { Log.w("HomeViewModel", "Could not keep how long a card was on screen", it) }
    }

    /** A card has been at least half visible for long enough to count as seen. */
    fun quickPickSeen(slot: Int) {
        if (context.dataStore.get(PauseListenHistoryKey, false) || !context.dataStore.get(LearnFromListeningKey, true)) return
        if (Unreleased.NEW_ENGINE) visitRowIds.getOrNull(slot)?.let { visits.seen(it, visitRowKey) }
        val now = System.currentTimeMillis()
        database.transaction {
            runCatching {
                val songId = currentBuildSongs.getOrNull(slot) ?: return@transaction
                if (currentBuildId == 0L || !loggedSlots.add(slot)) return@transaction
                insertImpressions(listOf(impression(songId, slot, now))).firstOrNull()?.let { impressionIds[slot] = it }
            }.onFailure { Log.w("HomeViewModel", "Could not record an impression", it) }
        }
    }

    /**
     * A card was tapped. The impression is marked with the moment, and the listen the tap starts
     * carries the same moment, so the two meet without an id crossing the player boundary. A tap
     * before the card had settled long enough to be logged as seen logs it now.
     */
    fun quickPickTapped(slot: Int, tappedAt: Long) {
        if (context.dataStore.get(PauseListenHistoryKey, false) || !context.dataStore.get(LearnFromListeningKey, true)) return
        if (Unreleased.NEW_ENGINE) visitRowIds.getOrNull(slot)?.let { visits.tapped(it, visitRowKey, tappedAt) }
        database.transaction {
            runCatching {
                val songId = currentBuildSongs.getOrNull(slot) ?: return@transaction
                if (currentBuildId == 0L) return@transaction
                val id = impressionIds[slot] ?: run {
                    loggedSlots.add(slot)
                    insertImpressions(listOf(impression(songId, slot, tappedAt))).first().also { impressionIds[slot] = it }
                }
                markImpressionTapped(id, tappedAt)
            }.onFailure { Log.w("HomeViewModel", "Could not record a tap", it) }
        }
    }

    // ---- Visits to Home, the 0.14 engine's step 2 (Unreleased.NEW_ENGINE, engine/Visits.kt): from Home in view to Home
    // left, the Quick picks cards that stayed in view and those tapped, kept on the phone for How it's doing's For
    // developers. On the main thread, as Home calls them; the file is written past it. Nothing reads them to build a row.
    private val visits = VisitRecorder()

    /** The row on screen as Home last said it ([quickPicksShown]), a kept row's too: what a slot seen or tapped holds. */
    private var visitRowIds: List<String> = emptyList()
    private var visitRowKey = 0
    private val visitDir by lazy { java.io.File(context.noBackupFilesDir, VisitLog.DIR) }

    /** A visit is kept only with the listen history recorded and Learn from listening on: otherwise nothing is inferred. */
    private fun visitsKept(): Boolean =
        !context.dataStore.get(PauseListenHistoryKey, false) && context.dataStore.get(LearnFromListeningKey, true)

    /** Home in view from [at] (HomeScreen, on RESUMED): a visit starts. */
    fun homeVisitStarted(at: Long) {
        if (!Unreleased.NEW_ENGINE) return
        visits.start(at, LeanChoice.selected(context.dataStore[QuickPicksLeanKey]).code, visitsKept())
    }

    /** Home left at [at]: the visit is kept when a card stayed in view or was tapped. */
    fun homeVisitEnded(at: Long) {
        if (!Unreleased.NEW_ENGINE) return
        val visit = visits.end(at) ?: return
        if (!visitsKept()) return
        Log.d("HomeViewModel", "visit kept: row ${visit.rowKey}, ${visit.seen.size} cards seen, ${visit.taps.size} tapped, ${(at - visit.startedAt) / 1000} s")
        viewModelScope.launch(Dispatchers.IO) { VisitLog.append(visitDir, visit, at) }
    }

    val isRefreshing = MutableStateFlow(false)

    /**
     * What the pull to refresh indicator follows, which is not the same thing as [isRefreshing].
     *
     * [isRefreshing] has to stay true for the whole load, because it is also the guard that stops
     * two loads running at once. But the load keeps going long after the row the listener pulled
     * for has settled: the explore page, the recent activity sync, nine similar lookups, all of
     * them for rows further down that nobody is waiting on. So the songs would change and the
     * spinner would keep turning for seconds afterwards, which reads as the app still working when
     * it has already finished the part that was asked for.
     *
     * This one goes false the moment Quick picks is settled. The rest of the page carries on
     * filling behind it, as it always did.
     */
    val refreshIndicator = MutableStateFlow(false)
    val isLoading = MutableStateFlow(false)

    val quickPicks = MutableStateFlow<List<Song>?>(null)

    /**
     * YouTube Music's own Quick picks for this account, when it sends them.
     *
     * Preferred over [quickPicks] when present. The local one is a query over songs related to
     * things already played, which can only ever recirculate the library; this is YouTube's model
     * of the user. Null when signed out, offline, or when the shelf is simply absent.
     */
    val ytQuickPicks = MutableStateFlow<List<SongItem>?>(null)

    /**
     * True while the Quick picks row has no settled answer yet.
     *
     * Separate from [isLoading], which covers the whole page. This one goes false the moment Quick
     * picks are decided, which for the library source is as soon as the query returns and for the
     * YouTube source is after its shelf has been looked for. The row shows a skeleton while it is
     * true, so a refresh replaces the songs rather than leaving the old ones sitting there.
     *
     * True to begin with: init starts the first load straight away, and the moment before it has
     * read the source showed the empty text for a frame on every cold start.
     */
    val quickPicksLoading = MutableStateFlow(true)

    /**
     * The row Quick picks showed last, from before this start (KeptQuickPicks, Unreleased.KEPT_QUICK_PICKS): what the
     * screen shows in place of the skeleton until this load's row is ready. Its songs as the row had them, YouTube's
     * whole and the library's read back from the database, in their order, minus what has been hidden since.
     * [keptQuickPicksRead] is false only while the file is being read, a few milliseconds after Home opens.
     */
    val keptQuickPicks = MutableStateFlow<KeptQuickPicks.Row?>(null)
    val keptQuickPicksRead = MutableStateFlow(!Unreleased.KEPT_QUICK_PICKS)

    /**
     * His pick of 4 Dec 2026 (Unreleased.KEPT_QUICK_PICKS): once the kept row is on screen it stays for the whole visit,
     * and the row this start builds is kept for the next start instead of taking its place (nothing moves; the row is one
     * visit old). What the listener does to ask for a new row (a pull, a chip, a setting: a forced load; or a song
     * excluded) lets it go once that load's row is settled, so the new row comes in one step. Automatic rebuilds never do.
     *
     * Settled, not finished (8 Dec 2026, his "the spinner spins, goes away and then 5s later the new things appear"): it
     * used to let go only when the whole load had ended, after the Similar to lookups (up to 20 s) and Explore, rows
     * further down that the circle never waits for, so the circle stopped over the kept row and the pulled row came
     * seconds later. Now it lets go where the row settles, just before the circle stops ([letKeptRowGoNow]).
     */
    val keptRowHeld = MutableStateFlow(false)
    @Volatile private var keptRowLetGo = false
    @Volatile private var keptRowGoesAfterLoad = false

    /**
     * Whether the pass running now lets the kept row go when its row settles: a row asked for before the pass began. One
     * asked for while it runs waits for the pass that follows, so the row let in is always the one it asked for, never
     * the row of a pass that was already under way (a start's).
     */
    @Volatile private var keptRowGoesThisPass = false

    private fun holdKeptRow() {
        // Under Unreleased.HOME_PIPELINE the runner holds the kept row for the visit (keptStaysForVisit).
        if (Unreleased.HOME_PIPELINE) return
        if (Unreleased.KEPT_QUICK_PICKS && !keptRowLetGo) keptRowHeld.value = true
    }

    private fun letKeptRowGo() {
        if (keptRowHeld.value) keptRowGoesAfterLoad = true else keptRowLetGo = true
    }

    /** The row asked for is settled: the kept row lets go now, in one step, and is not held again this visit. */
    private fun letKeptRowGoNow() {
        keptRowGoesAfterLoad = false
        keptRowGoesThisPass = false
        keptRowLetGo = true
        keptRowHeld.value = false
    }

    /** The row this load settled, kept for the next start while the kept one is held on screen ([keptRowHeld]). */
    fun keepForNextStart(shownSource: Int, ids: List<String>, ytSongs: List<SongItem>?) {
        if (Unreleased.KEPT_QUICK_PICKS) keepShown(shownSource, ids, ytSongs)
    }

    /**
     * The last feed's mood chips (Podcasts, Energize...), drawn above Quick picks until this feed's come, in the same
     * place, so the row does not drop when they do (KeptQuickPicks.Chips, Unreleased.KEPT_QUICK_PICKS).
     */
    val keptChips = MutableStateFlow<List<HomePage.Chip>?>(null)

    init {
        if (Unreleased.KEPT_QUICK_PICKS) viewModelScope.launch(Dispatchers.IO) {
            try {
                val source = quickPicksSource()
                keptChips.value = KeptQuickPicks.readChips(context.filesDir)?.takeIf { KeptQuickPicks.chipsUsable(it, accountNow(), languageNow()) }?.chips
                // Under Unreleased.HOME_PIPELINE the kept row is Quick picks' shelf's own, read by the runner (keptQuickPicksOf).
                if (Unreleased.HOME_PIPELINE) return@launch
                val saved = KeptQuickPicks.read(context.filesDir)
                if (KeptQuickPicks.usable(saved, source, accountNow())) keptQuickPicks.value = keptRowOf(saved!!)
                LoadTiming.mark("kept quick picks read source=$source shown=${saved?.shownSource} saved=${saved?.ids?.size} used=${keptQuickPicks.value?.size}")
            } catch (e: Exception) {
                Log.w("HomeViewModel", "Could not read the kept Quick picks", e)
            } finally {
                if (!Unreleased.HOME_PIPELINE) keptQuickPicksRead.value = true
            }
        }
    }

    /** The language and country YouTube answers in now, which the feed's chips are written in. */
    private fun languageNow(): String = YouTube.locale.let { "${it.hl} ${it.gl}" }

    /** The feed's chips, kept for the next start; a feed without them clears what was kept. */
    private fun keepChips(chips: List<HomePage.Chip>?) {
        viewModelScope.launch(keepWrites) {
            runCatching {
                if (chips.isNullOrEmpty()) KeptQuickPicks.clearChips(context.filesDir)
                else KeptQuickPicks.writeChips(context.filesDir, KeptQuickPicks.Chips(accountNow(), languageNow(), chips))
            }.onFailure { Log.w("HomeViewModel", "Could not keep the feed's chips", it) }
        }
    }

    /** The account the rows are built for now, as KeptQuickPicks tells them apart: 0 signed out. */
    private fun accountNow(): Int = KeptQuickPicks.accountOf(
        cookie = context.dataStore.get(InnerTubeCookieKey, ""),
        dataSyncId = context.dataStore.get(DataSyncIdKey, ""),
        email = context.dataStore.get(AccountEmailKey, ""),
    )

    private suspend fun keptRowOf(saved: KeptQuickPicks.Saved): KeptQuickPicks.Row? {
        val hidden = ContentFilter.current
        val ai = AiFilter.current
        val yt = saved.yt?.let { hidden.apply(it) }?.let(ai::recommendations)
        val local = saved.localIds?.let { ids ->
            val byId = database.songsByIds(ids).first().associateBy { it.id }
            ai.recommendedSongs(hidden.blocked.library(ids.mapNotNull(byId::get)))
        }.orEmpty()
        if (yt.isNullOrEmpty() && local.isEmpty()) return null
        return KeptQuickPicks.Row(yt = yt?.takeIf { it.isNotEmpty() }, local = if (yt.isNullOrEmpty()) local else emptyList(), shownSource = saved.shownSource, engineFallback = saved.engineFallback)
    }

    /** One write at a time, in the order the rows were shown. */
    private val keepWrites = Dispatchers.IO.limitedParallelism(1)

    /**
     * The row on screen, kept for the next start: YouTube's songs whole, the library's by id. A row that settled with
     * nothing in it clears what was kept, so the next start shows the skeleton rather than a row that is gone, and so
     * does the library's own source, which keeps nothing (KeptQuickPicks.keeps).
     */
    private fun keepShown(shownSource: Int, ids: List<String>, ytSongs: List<SongItem>?) {
        // Under Unreleased.HOME_PIPELINE Quick picks' shelf keeps its own row, as the runner hands it (writeKept).
        if (Unreleased.HOME_PIPELINE) return
        writeKept(quickPicksSource(), shownSource, ids, ytSongs, engineFallback.value)
    }

    /** [ids] (YouTube's [ytSongs] whole) kept as the row of [source], shown at [fallback], for the next start. */
    private fun writeKept(source: QuickPicksSource, shownSource: Int, ids: List<String>, ytSongs: List<SongItem>?, fallback: Int) {
        viewModelScope.launch(keepWrites) {
            runCatching {
                if (ids.isEmpty() || !KeptQuickPicks.keeps(source)) KeptQuickPicks.clear(context.filesDir)
                else KeptQuickPicks.write(
                    context.filesDir,
                    KeptQuickPicks.Saved(
                        source = source.name, account = accountNow(), shownSource = shownSource, engineFallback = fallback,
                        savedAt = System.currentTimeMillis(), yt = ytSongs, localIds = if (ytSongs == null) ids else null,
                    ),
                )
            }.onFailure { Log.w("HomeViewModel", "Could not keep the Quick picks row", it) }
        }
    }
    val forgottenFavorites = MutableStateFlow<List<Song>?>(null)
    val keepListening = MutableStateFlow<List<LocalItem>?>(null)
    val similarRecommendations = MutableStateFlow<List<SimilarRecommendation>?>(null)
    val accountPlaylists = MutableStateFlow<List<PlaylistItem>?>(null)
    /** The playlists ListenBrainz made for the connected account (Unreleased.LB_RECS), ready to play. */
    val listenBrainzShelf = listenBrainzRecs.shelf
    val homePage = MutableStateFlow<HomePage?>(null)
    val selectedChip = MutableStateFlow<HomePage.Chip?>(null)

    // A reload asked for while one was already running, and whether it asked to bypass the back-off.
    /**
     * The Quick picks source the last load ran under, and whether that load found YouTube's shelf.
     *
     * Both exist so a refresh can leave the row alone. See [load].
     */
    private var lastQuickPicksSource: QuickPicksSource? = null
    private var foundQuickPicksThisLoad = false

    /**
     * The shelf lifted into the row by this load, chosen over the whole feed at once. A batch
     * scrolled in later lends the row its songs but never replaces the shelf.
     */
    private var lifted: QuickPicksShelf.Lift? = null

    @Volatile private var pendingRefresh = false
    @Volatile private var pendingRefreshForce = false
    private val previousHomePage = MutableStateFlow<HomePage?>(null)
    val explorePage = MutableStateFlow<ExplorePage?>(null)
    val playlists = database.playlists(PlaylistFilter.LIBRARY, PlaylistSortType.NAME, true)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    val allLocalItems = MutableStateFlow<List<LocalItem>>(emptyList())
    val allYtItems = MutableStateFlow<List<YTItem>>(emptyList())

    /**
     * @param localOnly stop after the parts that come from the database, and do not go out to the
     *   network. What was built last time is restored and shown as it was.
     */
    private suspend fun load(force: Boolean, localOnly: Boolean = false) {
        isLoading.value = true
        // ListenBrainz's picks for a connected account (Unreleased.LB_RECS), in the background and only what is due.
        listenBrainzRecs.refresh()
        val source = quickPicksSource()
        LoadTiming.mark("home load start source=$source force=$force local=$localOnly yt=${ytQuickPicks.value?.size} picks=${quickPicks.value?.size}")
        foundQuickPicksThisLoad = false
        lifted = null
        ytShelfExtras = emptyList()

        // What this pass asks of YouTube is asked here, at once, before the database and the engine's build, and each
        // answer is still taken in where it always was, in the same order, so every row is made as before. Only the
        // waiting is done together (8 Dec 2026, his "the spinner spins, goes away and then 5s later the new things
        // appear"): a pull of the engine's row, signed in, waited on the engine's build, then on every page of Your
        // playlists, then on the feed's four answers, one after another, though none of them needs another. The feed's
        // own answers still follow each other, as each asks for the one after it. What is asked, and when anything goes
        // out at all, is as before: Your playlists on every pass, signed in; the rest only when the pass goes to
        // YouTube (see the gate below: not on opening as left, nor while YouTube is refusing us unless asked).
        val goesOut = !(localOnly || (!force && Throttle.isBlocked))
        val fromTimeStamp = System.currentTimeMillis() - 86400000 * 7 * 2
        val playlistsAsked = askAccountPlaylists()
        val feedAsked = if (goesOut) viewModelScope.async(syncCoroutine) { askFeed() } else null
        // The Similar to lookups fill similarPool, which only tidyRows reads, and tidyRows runs again once the feed has
        // landed. So three to five seconds of artist and related lookups sat between the pull and the row the listener
        // is actually looking at, on behalf of rows further down the screen that nobody is waiting on; asked here they
        // wait on nothing and nothing waits on them. The body reads the database and YouTube and returns a list without
        // writing anything, so a load cancelled before the await simply drops it.
        val similar = if (goesOut) viewModelScope.async(syncCoroutine) { fetchSimilar(fromTimeStamp) } else null

        // Blanked only when the source changed, not on every load.
        //
        // Clearing unconditionally is what made a refresh feel slow: the row emptied to a shimmer
        // the instant you pulled, and stayed empty for the second or so the home request takes,
        // even though the songs that came back were usually the same ones. YouTube returns the
        // same Quick picks shelf for the whole session, so that was a second of blank screen to
        // arrive back where it started.
        //
        // It does still have to blank when the source changes. Switching from YouTube to Your
        // library used to leave YouTube's shelf sitting under the heading for the whole load,
        // because the screen draws whatever this flow holds and has no way to know better.
        if (source != lastQuickPicksSource) {
            ytQuickPicksPool = null
            ytQuickPicks.value = null
        }
        lastQuickPicksSource = source

        // Only while there is nothing to show. A shimmer over a row that already has songs in it
        // is the same lie as blanking it. YouTube waits on the network. The engine waits on its
        // build, seconds on a phone when no fresh row can be restored, and with only the empty
        // text in the meantime the row told someone with thousands of listens to listen to songs.
        quickPicksLoading.value = when (source) {
            QuickPicksSource.YOUTUBE -> ytQuickPicks.value == null
            QuickPicksSource.ENGINE, QuickPicksSource.COMPARE -> quickPicks.value.isNullOrEmpty()
            else -> false
        }

        // The query already ranks by how many of your seed songs point at each result, strongest
        // first. Shuffling all 100 of them threw that away and gave the 100th the same odds as the
        // 1st. Shuffle inside the strongest 40 instead: still different on each refresh, but drawn
        // from the good end.
        // Into the pool once, when it is settled: the Discover row's pass can run at any moment of
        // a load, and it used to find the library's songs standing in while the engine built.
        val libraryPicks = database.quickPicks()
            .first().take(60).shuffled()
        LoadTiming.mark("home library picks in n=${libraryPicks.size}")
        if (source == QuickPicksSource.ENGINE || source == QuickPicksSource.COMPARE) {
            val engine = runCatching { buildEngineRow(force) }.onFailure { reportException(it) }.getOrDefault(emptyList())
            enginePoolForCompare = engine
            // Under Discover nothing stands in: the library's row and YouTube's shelf are songs
            // heard, so a Discover row with nothing yet stays empty, the chips above it to leave by.
            val discover = context.dataStore.get(ContextChipKey, ContextChip.AUTO) == ContextChip.DISCOVER
            val (pool, fallback) = QuickPicksRules.engineFallback(engine, libraryPicks, discover)
            quickPicksPool = pool
            engineFallback.value = fallback
        } else {
            quickPicksPool = libraryPicks
            engineFallback.value = 0
            shadowBuild()
        }
        rankPools(includeShelf = false)

        // Twice a row's worth, with what was shown lately at the back, so a refresh is the other
        // half rather than the same twenty shuffled.
        forgottenPool = recentlyShown.order("forgotten", database.forgottenFavorites().first().shuffled().take(40)) { it.id }

        val keepListeningSongs = recentlyShown.order("keep", database.mostPlayedSongs(fromTimeStamp, limit = 30, offset = 5).first().shuffled()) { it.id }
            .take(10)
        val keepListeningAlbums = database.mostPlayedAlbums(fromTimeStamp, limit = 8, offset = 2)
            .first().filter(::keepListeningAlbum).shuffled().take(5)
        val keepListeningArtists = database.mostPlayedArtists(0, 1)
            .first().filter { it.artist.isYouTubeArtist && it.artist.thumbnailUrl != null }.shuffled().take(5)
        keepListeningPool = (keepListeningSongs + keepListeningAlbums + keepListeningArtists).shuffled()
        // Rebuilt on a pull only, not on every forced load (a chip, a turned-down seed, signing in).
        val discoverBuilt = refreshDiscover(force = discoverVarietyOnNextBuild)
        snapshotJustPlayed()
        tidyRows()
        // The engine's row is in, or the library standing in for it; only YouTube's still has the
        // network ahead of it. So has YouTube's shelf standing in for an engine with nothing, as on
        // a new install: with a kept row (Unreleased.KEPT_QUICK_PICKS) the row is not settled until
        // the feed is in, so the kept row or the skeleton stays, not the empty text for a second
        // before the songs (Pixel 5, 4 Dec 2026: 1.1 s of it on every cold start of a new install).
        val waitsOnFeed = Unreleased.KEPT_QUICK_PICKS && ytShelfWanted() && quickPicks.value.isNullOrEmpty()
        if (source != QuickPicksSource.YOUTUBE && !waitsOnFeed) quickPicksLoading.value = false

        allLocalItems.value =
            (quickPicks.value.orEmpty() + forgottenFavorites.value.orEmpty() + keepListening.value.orEmpty())
                .filter { it is Song || it is Album }

        // The Quick picks source governs the Quick picks row and nothing else. It briefly governed
        // the whole page, hiding YouTube's carousels, its "Similar to" rows and its mood tiles when
        // the library was chosen, and that was wrong: choosing where one row's songs come from is
        // not a request to empty the home screen. See takeQuickPicks, which is the whole of it.

        // Everything below here is remote recommendation work, and opening the app fires all of it:
        // an artist lookup per seed, a related lookup per seed, home, and explore. While YouTube is
        // refusing this network that is a pile of requests that cannot succeed and that make the
        // refusal last longer. Pulling to refresh passes force and still tries, because the user
        // asked for it and one request doubles as the probe that clears the block.
        // Everything above this line came out of the database; everything below goes to YouTube.
        // Opening the app stops here: the row built last time is restored rather than fetched
        // again, so the feed is the one that was left behind rather than a new one that arrives a
        // few seconds later and moves everything. Decided as the pass starts (goesOut), so nothing
        // more is asked: Your playlists alone was.
        if (feedAsked == null || similar == null) {
            if (!localOnly) Log.d("HomeViewModel", "Skipping remote home load, backing off")
            noteShown()
            quickPicksLoading.value = false
            // A row asked for lets the kept one go before the circle stops (keptRowHeld).
            if (keptRowGoesThisPass) letKeptRowGoNow()
            discoverIn(discoverBuilt)
            // Unless a pull is waiting behind this pass, whose spinner is already turning.
            if (!pendingRefresh) refreshIndicator.value = false
            playlistsAsked?.await()
            isLoading.value = false
            return
        }

        feedAsked.await().onSuccess { (page, batches) ->
            val merged = takeQuickPicks(page)
            LoadTiming.mark("home feed done, Quick picks found=$foundQuickPicksThisLoad")
            Log.d(
                "HomeViewModel",
                "Home loaded: ${merged.sections.size} sections, " +
                        "${merged.sections.sumOf { it.items.size }} items, $batches continuations"
            )
            homePagePool = merged
            if (Unreleased.KEPT_QUICK_PICKS) keepChips(merged.chips)
            YouTubeTrouble.answered(asAccount = YouTube.useLoginForBrowse)
        }.onFailure {
            reportException(it)
            YouTubeTrouble.failed(it)
        }
        // Asked once the feed is in, so it never shares the network with the row's own answers,
        // and taken in after the row, where it always was: Moods and genres, at the foot of Home.
        val exploreAsked = viewModelScope.async(syncCoroutine) { askExplore() }
        // The row is kept across loads now, so a shelf that has actually disappeared has to be
        // cleared here or last load's songs would sit there indefinitely.
        if (ytShelfWanted() && !foundQuickPicksThisLoad) {
            ytQuickPicksPool = null
            ytQuickPicks.value = null
        }
        // A pull's related songs (fetchRelatedToShelf, six requests in a row) held its row for 2.5 to 4.4 s after the
        // feed was in (Pixel 5, 4 Dec 2026). With Unreleased.PULL_ROW_FIRST the row is made from the feed and what
        // earlier pulls brought, and the related songs are asked for once it is on screen, for the next pull: the
        // same requests, none of them in front of the row.
        val relatedAfter = Unreleased.PULL_ROW_FIRST && moreOnNextLoad
        if (foundQuickPicksThisLoad) {
            if (moreOnNextLoad && !relatedAfter && !Throttle.isBlocked) runCatching { fetchRelatedToShelf() }.onFailure { reportException(it) }
            ytQuickPicksPool = ytRowPool()
            rankPools(includeShelf = true)
        }
        moreOnNextLoad = false
        if (source == QuickPicksSource.COMPARE && engineFallback.value == 0) runCatching { draftCompareRow() }.onFailure { reportException(it) }
        tidyRows()
        noteShown()

        // Settled either way: found, or looked for and not there. Leaving it true on failure would
        // leave a skeleton shimmering over a row that is never going to fill.
        quickPicksLoading.value = false
        LoadTiming.mark("home quick picks settled yt=${ytQuickPicks.value?.size} picks=${quickPicks.value?.size}")

        // The row asked for (a pull, a chip, a setting) is the one settled just above: the kept row
        // lets go here, before the circle stops, so the circle never ends over the kept row. It used
        // to let go only when the whole load had ended, seconds after the circle (keptRowHeld).
        if (keptRowGoesThisPass) letKeptRowGoNow()
        // Discover's row under it, built beside the load, is on screen too (discoverIn).
        discoverIn(discoverBuilt)

        // And the spinner stops here, with the row it was pulled for. What follows is the explore
        // page, the activity sync and the similar lookups, none of which the listener is watching.
        // A pull queued behind this load keeps it turning until its own row is in.
        if (!pendingRefresh) refreshIndicator.value = false

        // Only now: the row the listener pulled for has already settled above, and the rows
        // further down can arrive late without anybody minding.
        //
        // Bounded, because this is the last thing the load waits for and the spinner does not stop
        // until the load returns. One request refusing to answer used to leave the songs on screen
        // under a spinner that never stopped, and since that spinner is also what stops two loads
        // running at once, the next pull did nothing at all. If it misses, these rows keep what
        // they had and fill on the next load.
        //
        // Nor any longer once a pass is waiting behind this one (a pull, a setting): that pass asks
        // for these rows again, and its own row would wait on these lookups (8 Dec 2026).
        similarPool = withTimeoutOrNull(SIMILAR_WAIT_MS) {
            if (doneUnlessAskedAgain(similar)) similar.await() else null
        } ?: similarPool
        similar.cancel()
        // The pass waiting behind this one asks again for all that follows, Moods and genres and
        // the next pull's related songs included, and its circle is turning: it starts now.
        if (pendingRefresh) {
            exploreAsked.cancel()
            playlistsAsked?.await()
            LoadTiming.mark("home load end, a pass waiting behind it")
            return
        }
        tidyRows()

        exploreAsked.await().onSuccess { page ->
            explorePage.value = page.copy(newReleaseAlbums = AiFilter.current.recommendations(ContentFilter.current.apply(page.newReleaseAlbums)))
        }.onFailure {
            reportException(it)
        }

        // No syncUtils.syncRecentActivity() here: nothing shows recent activity any more, so the
        // browse it made every half hour with auto sync on fetched the account's history for no one.

        allYtItems.value = AiFilter.current.recommendations(ContentFilter.current.apply(
            similarPool?.flatMap { it.items }.orEmpty() + homePagePool?.sections?.flatMap { it.items }.orEmpty()
        ))

        // Last of all, nothing waiting on them: into the pool the next pull draws from.
        if (relatedAfter && foundQuickPicksThisLoad && !Throttle.isBlocked) runCatching { fetchRelatedToShelf() }.onFailure { reportException(it) }

        // In long since, asked as the pass began; awaited so the pass ends with all it asked for.
        playlistsAsked?.await()
        isLoading.value = false
        LoadTiming.mark("home load end")
    }

    /**
     * Your own playlists, asked as a load starts, beside its other requests (see [load]); signed out, nothing is
     * asked and the row is emptied at once.
     *
     * Exempt from both of the load's gates. Asking YouTube for the playlists you made is not a recommendation, so the
     * source does not govern it. It is also not the kind of request the back-off is protecting you from: the back-off
     * exists to stop a pile of recommendation lookups hammering a network that is already refusing us, and this is one
     * request for your own data. It used to sit below the back-off guard, which meant a back-off silently cost you your
     * own playlists too.
     *
     * Assigned on every path, including failure and signed out, because leaving the previous value in place shows a
     * signed-out user the last account's playlists. Asked before the feed, one page after another, it held every load
     * up by a request or more (8 Dec 2026); its row is far down Home, below Keep listening, so nothing waits on it now.
     */
    private fun askAccountPlaylists(): Deferred<Unit>? {
        if (YouTube.cookie == null) {
            accountPlaylists.value = null
            return null
        }
        return viewModelScope.async(syncCoroutine) {
            likedPlaylists().onSuccess {
                // Asked as the account always: the request that tells a sign-in still works.
                YouTubeTrouble.answered(asAccount = true)
                accountPlaylists.value = it.items.filterIsInstance<PlaylistItem>()
            }.onFailure {
                // Left as it was. A transient failure blanking your playlists is worse than
                // briefly showing the previous list, and this runs on every home load.
                reportException(it)
                // A sign-in YouTube no longer accepts shows here first: the note above (WhyStopped).
                YouTubeTrouble.failed(it)
            }
            Unit
        }
    }

    /** Moods and genres and the new releases (Explore): the one place they are asked, by load() and the runner alike. */
    private suspend fun askExplore() = YouTube.explore()

    /** Your own playlists as YouTube lists them, every page: the one place they are asked, by load() and the runner alike. */
    private suspend fun likedPlaylists() = YouTube.library("FEmusic_liked_playlists").completed()

    /**
     * The feed as a load reads it, the first answer and up to [HOME_REFRESH_BATCHES] continuations merged, with how
     * many continuations were read; YouTube's failure for the first. It only asks and writes nothing, so a load asks
     * for it as it starts and takes it in where it always did (see [load]).
     */
    private suspend fun askFeed(): Result<Pair<HomePage, Int>> {
        LoadTiming.mark("home feed asked")
        return YouTube.home().map { page ->
            LoadTiming.mark("home feed page 0: ${page.sections.size} sections")
            // Read past the first response, because on its own it is not a home feed.
            //
            // Measured against the live API on 8 Sep, signed out: the first response is 3 sections
            // and 25 items, and that is the whole of what a refresh used to show. Two refreshes back
            // to back share about half their items, so pulling to refresh mostly reprinted what was
            // already there, in a different order, and the rest of the feed was only reachable by
            // scrolling far enough to trigger loadMoreYouTubeItems. Walking the continuations
            // instead: batch 1 adds 22 items that were not in batch 0, batch 2 adds 24 more, and
            // then the continuation goes null. 71 unique items rather than 25, so a refresh draws
            // from a pool nearly three times the size and genuinely lands on new songs.
            //
            // Capped rather than exhaustive. That feed ended on its own after two continuations,
            // but a signed-in feed is longer and there is no reason to let one refresh walk it to
            // the end; HOME_REFRESH_BATCHES is the ceiling and scrolling picks up from wherever
            // this left off, since the surviving continuation is carried into merged.
            //
            // Quick picks is one reason to read on: YouTube puts that shelf at index 0 of the first
            // continuation rather than in the first response. It is lifted out once the batches
            // are together (takeQuickPicks, in load), so the choice is made over the whole feed and
            // not batch by batch.
            var merged = page
            var batches = 0
            while (batches < HOME_REFRESH_BATCHES) {
                val next = merged.continuation ?: break
                val page2 = YouTube.home(next).getOrNull() ?: break
                merged = merged.copy(
                    sections = merged.sections + page2.sections,
                    continuation = page2.continuation,
                )
                batches++
                LoadTiming.mark("home feed page $batches: ${page2.sections.size} sections")
            }
            merged to batches
        }
    }

    /**
     * Discover's build of this pass, when it started one and the circle is turning, waited for before the circle stops:
     * its row is on screen under Quick picks, and with the feed asked beside the engine's build it can now come after
     * the row, which left new songs landing under a circle already gone. Bounded, so a slow build never holds the
     * circle; it then lands when it is done, as it always did. Not for a pass another waits behind, whose circle turns
     * on anyway: that pass builds the row again.
     */
    private suspend fun discoverIn(build: Job?) {
        if (build != null && refreshIndicator.value) withTimeoutOrNull(DISCOVER_WAIT_MS) { doneUnlessAskedAgain(build) }
    }

    /**
     * Waits for [job] to end, unless a pass is asked for behind this load meanwhile (a pull, a setting), which this load
     * then gives way to at once: whether [job] ended.
     */
    private suspend fun doneUnlessAskedAgain(job: Job): Boolean {
        while (!job.isCompleted && !pendingRefresh) withTimeoutOrNull(NEXT_PASS_CHECK_MS) { job.join() }
        return job.isCompleted
    }


    /**
     * The "Similar to" rows: two or three artists you play, and two songs, each asked of YouTube.
     *
     * Nine requests and three to five seconds, none of which Quick picks needs. Pulled out so it
     * can run alongside the feed rather than in front of it. It writes nothing; the caller decides
     * what to do with the answer.
     */
    private suspend fun fetchSimilar(fromTimeStamp: Long): List<SimilarRecommendation> {
            // Similar to artists
            val artistRecommendations =
                database.mostPlayedArtists(0, 1, limit = 10).first()
                    .filter { it.artist.isYouTubeArtist }
                    .shuffled().take(3)
                    .mapNotNull {
                        val items = mutableListOf<YTItem>()
                        YouTube.artist(it.id).onSuccess { page ->
                            items += page.sections.getOrNull(page.sections.size - 2)?.items.orEmpty()
                            items += page.sections.lastOrNull()?.items.orEmpty()
                        }
                        SimilarRecommendation(
                            title = it,
                            items = items
                                .shuffled()
                                .ifEmpty { return@mapNotNull null }
                        )
                    }
            // Similar to songs
            val songRecommendations =
                database.mostPlayedSongs(fromTimeStamp, limit = 10).first()
                    .filter { it.album != null }
                    .shuffled().take(2)
                    .mapNotNull { song ->
                        val endpoint = YouTube.next(WatchEndpoint(videoId = song.id)).getOrNull()?.relatedEndpoint
                            ?: return@mapNotNull null
                        val page = YouTube.related(endpoint).getOrNull() ?: return@mapNotNull null
                        SimilarRecommendation(
                            title = song,
                            // A row titled "Similar to Bohemian Rhapsody" must not offer Bohemian
                            // Rhapsody live at Live Aid, and the related shelf does sometimes carry a
                            // version of the seed.
                            items = (page.songs
                                .filterNot { it.id == song.id || SongVersions.isVersionOf(it.title, song.song.title) }
                                .shuffled().take(8) +
                                    page.albums.shuffled().take(4) +
                                    page.artists.shuffled().take(4) +
                                    page.playlists.shuffled().take(4))
                                .shuffled()
                                .ifEmpty { return@mapNotNull null }
                        )
                    }
        return (artistRecommendations + songRecommendations).shuffled()
    }

    /**
     * YouTube's Quick picks shelf in one batch of the feed, chosen by [QuickPicksShelf]: the one
     * carrying that title, else the first list of songs that is mostly songs rather than hour-long
     * mixes. Every song shelf in the batch is logged with its share of songs, since the choice is
     * only as good as the feed it is made from.
     */
    private fun picksShelf(page: HomePage): QuickPicksShelf.Lift? {
        page.sections.filter(QuickPicksShelf::isSongShelf).forEach { c ->
            Log.d("HomeViewModel", "song shelf \"${c.title}\": ${c.items.size} items, ${c.itemsPerColumn} per column, ${"%.0f".format(100 * QuickPicksShelf.songShare(c))}% songs")
        }
        val lift = QuickPicksShelf.choose(page, context.getString(R.string.quick_picks))
        Log.d("HomeViewModel", "picks shelf: ${lift?.section?.title ?: "none"}${if (lift?.titled == true) " (by title)" else ""}")
        return lift
    }

    private fun quickPicksSource(): QuickPicksSource =
        context.dataStore.get(QuickPicksSourceKey, QuickPicksSource.YOUTUBE.name)
            .toEnum(QuickPicksSource.YOUTUBE)
            .orOffered()

    /** Whether YouTube's shelf is the Quick picks row: chosen as the source, or standing in for the engine. */
    private fun ytShelfWanted(): Boolean {
        val source = quickPicksSource()
        return source == QuickPicksSource.YOUTUBE || source == QuickPicksSource.COMPARE || (source == QuickPicksSource.ENGINE && engineFallback.value == 2)
    }

    /**
     * [ytRowOnScreenFor] for the current source, fallback step and YouTube pool. Unlike
     * [ytShelfWanted], which decides whether the shelf is lifted out of the feed, Try both counts
     * here only at engineFallback == 2.
     */
    private fun ytRowOnScreen(pool: List<SongItem>?): Boolean =
        ytRowOnScreenFor(quickPicksSource(), engineFallback.value, !pool.isNullOrEmpty())

    /**
     * Lifts YouTube's Quick picks shelf out of the feed into the row, and lends the row the songs
     * of the feed's other song shelves, which stay where they are. With [canLift] false, as for a
     * batch scrolled in after the row is on screen, only the lending happens: the row does not
     * change under the finger.
     */
    private fun takeQuickPicks(page: HomePage, canLift: Boolean = true): HomePage {
        val lift = if (canLift) picksShelf(page) else null
        ytShelfExtras = ytShelfExtras + page.sections.filter { it !== lift?.section && QuickPicksShelf.lendsSongs(it) }.flatMap { it.items.filterIsInstance<SongItem>() }
        lift ?: return page

        // Set to Your library and YouTube's shelf is left where it is, rendering as an ordinary
        // section of the feed rather than being lifted into the row. The row on that setting is the
        // app's own recommendations, so there is nothing to lift it for, and removing it would just
        // lose a section of the feed.
        //
        // It does get renamed. YouTube calls that shelf "Quick picks" too, so leaving its title
        // alone put two rows with the same heading on the same screen, one of them the library row
        // and one of them the thing that row exists instead of. That reads as a bug even though
        // both rows are correct. Only the shelf that really carries the title needs it; one found
        // by content has a title of its own that does not clash.
        if (!ytShelfWanted()) {
            if (!lift.titled) return page
            return page.copy(
                sections = page.sections.map {
                    if (it === lift.section) it.copy(title = context.getString(R.string.youtube_picks)) else it
                }
            )
        }

        lifted = lift
        foundQuickPicksThisLoad = true
        ytShelfSongs = lift.section.items.filterIsInstance<SongItem>()
        Log.d("HomeViewModel", "lifted \"${lift.section.title}\" into Quick picks: ${ytShelfSongs.size} songs, first ${ytShelfSongs.firstOrNull()?.title}")
        return page.copy(sections = page.sections - lift.section)
    }

    /** The YouTube row's pool, tier by tier, no song twice. */
    private fun ytRowPool(): List<SongItem> {
        val row = YouTubeRow.pool(ytShelfSongs, ytShelfExtras, ytRelated)
        ytTier.clear()
        ytTier.putAll(row.tier)
        Log.d("HomeViewModel", "YouTube row pool: ${ytShelfSongs.size} from the shelf, ${ytShelfExtras.size} from the feed's other song shelves, ${ytRelated.size} related, ${row.pool.size} in all")
        return row.pool
    }

    /**
     * A pull to refresh asks for songs that were not there before, and the shelf is the same for a
     * whole session. So two of its songs not yet used are taken as seeds and what YouTube lists as
     * related to them joins the pool: songs only, no mixes, kept across loads up to a hundred with
     * the oldest out first. Two seeds is four requests, about what the Similar to rows already
     * spend on every load.
     */
    private suspend fun fetchRelatedToShelf() = relatedTo(ytShelfSongs, ytShelfSongs + ytShelfExtras)

    /**
     * Two of [shelf]'s songs not yet used as seeds, and what YouTube lists as related to them, songs only, into the pool
     * the next fill draws from, none of [around] or of what is in it already: [fetchRelatedToShelf], and the runner's
     * related shelf (Unreleased.HOME_PIPELINE), whose asks can overlap, hence the lock on the pool.
     */
    private suspend fun relatedTo(shelf: List<SongItem>, around: Collection<SongItem>) {
        val seeds = synchronized(ytRelated) { shelf.filter { it.id !in ytRelatedSeeds }.shuffled().take(RELATED_SEEDS_PER_PULL) }
        for (seed in seeds) {
            synchronized(ytRelated) { ytRelatedSeeds += seed.id }
            val endpoint = YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint ?: continue
            val songs = YouTube.related(endpoint).getOrNull()?.songs.orEmpty().filter { (it.duration ?: 0) <= QuickPicksShelf.SONG_MAX_SEC }
            val inPool = synchronized(ytRelated) {
                val known = HashSet<String>()
                ytRelated.forEach { known += it.id }; around.forEach { known += it.id }
                songs.filter { known.add(it.id) }.forEach { ytRelated.addLast(it) }
                while (ytRelated.size > RELATED_POOL_MAX) ytRelated.removeFirst()
                ytRelated.size
            }
            Log.d("HomeViewModel", "related to ${seed.title}: ${songs.size} songs, $inPool related in the pool")
        }
    }

    /** What the rows are showing after this load, remembered so the next refresh brings forward what they have not. */
    private fun noteShown() {
        val src = quickPicksSource()
        val ytShown = ytRowOnScreen(ytQuickPicksPool)
        val libraryShown = !ytShown && (src == QuickPicksSource.LIBRARY || src == QuickPicksSource.YOUTUBE || engineFallback.value == 1)
        if (ytShown) recentlyShown.note("yt", ytQuickPicks.value.orEmpty().map { it.id })
        if (libraryShown) recentlyShown.note("lib", quickPicks.value.orEmpty().map { it.id })
        recentlyShown.note("forgotten", forgottenFavorites.value.orEmpty().map { it.id })
        recentlyShown.note("keep", keepListening.value.orEmpty().mapNotNull { (it as? Song)?.id })
    }

    private val _isLoadingMore = MutableStateFlow(false)
    fun loadMoreYouTubeItems(continuation: String?) {
        if (continuation == null || _isLoadingMore.value) return

        viewModelScope.launch(Dispatchers.IO) {
            _isLoadingMore.value = true
            val nextSections = YouTube.home(continuation).getOrNull() ?: run {
                _isLoadingMore.value = false
                return@launch
            }
            // Under Unreleased.HOME_PIPELINE the page joins the feed's rows as the runner holds them, tidied with them.
            if (Unreleased.HOME_PIPELINE) {
                homeMore(continuation, nextSections)
                _isLoadingMore.value = false
                return@launch
            }
            val cleaned = takeQuickPicks(nextSections, canLift = lifted == null)
            homePagePool = cleaned.copy(
                chips = homePagePool?.chips,
                sections = homePagePool?.sections.orEmpty() + cleaned.sections
            )
            // Try both clears YouTube's pool once it has drafted its row (see draftCompareRow): the
            // draft already holds the shelf's songs, and nothing draws YouTube's row at that step.
            // Building the pool again here would set ytQuickPicks, and HomeScreen scrolls Quick
            // picks back to its first column whenever that changes, under a listener who has
            // scrolled down Home.
            val compareDrafted = quickPicksSource() == QuickPicksSource.COMPARE && engineFallback.value == 0
            if (foundQuickPicksThisLoad && ytQuickPicksPool == null && !compareDrafted) {
                ytQuickPicksPool = ytRowPool()
                rankPools(includeShelf = true)
            }
            tidyRows()
            _isLoadingMore.value = false
        }
    }

    fun toggleChip(chip: HomePage.Chip?) {
        // Under Unreleased.HOME_PIPELINE a mood chip asks the feed's rows alone (Trigger.chip), selected once its page is
        // in; letting it go puts the feed's own rows back from its last answer, asking YouTube nothing.
        if (Unreleased.HOME_PIPELINE) {
            if (chip == null || chip == selectedChip.value) {
                homeChip = null
                selectedChip.value = null
                homeAsk(Trigger.chip(null))
                applyTidy()
            } else {
                homeChip = chip
                homeAsk(Trigger.chip(chip.endpoint?.params))
            }
            return
        }
        if (chip == null || chip == selectedChip.value && previousHomePage.value != null) {
            homePagePool = previousHomePage.value
            previousHomePage.value = null
            selectedChip.value = null
            applyTidy()
            return
        }

        if (selectedChip.value == null) {
            // store the actual homepage for deselecting chips
            previousHomePage.value = homePagePool
        }
        viewModelScope.launch(Dispatchers.IO) {
            val nextSections = YouTube.home(params = chip?.endpoint?.params).getOrNull() ?: return@launch
            homePagePool = nextSections.copy(
                chips = homePagePool?.chips,
                sections = nextSections.sections,
                continuation = nextSections.continuation
            )
            tidyRows()
            selectedChip.value = chip
        }
    }

    /**
     * Reloads the page.
     *
     * The old guard was `if (isRefreshing.value) return`, which threw the request away whenever a
     * load happened to be in flight. That is fine for a second pull on the refresh indicator and
     * wrong for everything else: the sign-in watcher below is the only thing that reloads when a
     * cookie appears, its upstream is distinctUntilChanged, so a dropped emission never comes back
     * and the page stays signed out for the life of the view model.
     *
     * So a dropped request is remembered instead, and the running load repeats when it finishes.
     * The try/finally matters too: without it a thrown load latched isRefreshing true and disabled
     * both this watcher and pull to refresh permanently.
     */
    fun refresh(force: Boolean = false, localOnly: Boolean = false) {
        if (force) letKeptRowGo()
        // Under Unreleased.HOME_PIPELINE the one caller left is the note's Retry (WhyStopped): every shelf asked again.
        if (Unreleased.HOME_PIPELINE) {
            homeAsk(Trigger.change(fresh = force))
            return
        }
        if (isRefreshing.value) {
            // Force first: the loop reads pendingRefresh and then the force, so written the other way
            // round a pull landing in between ran as an unforced pass, which the back-off can skip.
            pendingRefreshForce = pendingRefreshForce || force
            pendingRefresh = true
            return
        }
        viewModelScope.launch(syncCoroutine) {
            isRefreshing.value = true
            // No spinner for the restore on open. Nothing is being fetched, so a spinner would be
            // claiming work that is not happening, and the rule is that it turns when and only
            // when something is loading.
            try {
                var nextForce = force
                // Only the opening pass is local. A pass queued behind it was asked for while it
                // ran (a pull, signing in, another source) and has to go out. The check used to be
                // `localOnly && !pendingRefreshForce` after pendingRefreshForce had been cleared,
                // so every queued pass stayed local too, and a pull during the seconds of the
                // opening load never fetched anything: the spinner bounced back and it took a
                // second pull.
                var passLocal = localOnly
                do {
                    pendingRefresh = false
                    // A row asked for before this pass is let in when this pass's row settles (keptRowHeld).
                    keptRowGoesThisPass = keptRowGoesAfterLoad
                    refreshIndicator.value = !passLocal
                    load(nextForce, passLocal)
                    passLocal = false
                    nextForce = pendingRefreshForce
                    pendingRefreshForce = false
                } while (pendingRefresh)
            } finally {
                isRefreshing.value = false
                // Backstop for a pass that ended before its row settled: load() lets the kept row go
                // there, just before the circle stops (keptRowHeld).
                if (keptRowGoesThisPass) letKeptRowGoNow()
                // Backstop. load() drops it as soon as Quick picks settles; this catches the
                // paths that return before reaching that point.
                refreshIndicator.value = false
                // The same for the skeleton, which would otherwise shimmer for good over a row a
                // failed load never filled.
                quickPicksLoading.value = false
            }
        }
    }

    // ---- Home's one run (Unreleased.HOME_PIPELINE): steps 2 and 3 of HOME-PATHS.md's "one pipeline", STEP2.md and
    // STEP3.md beside it. Every way into Home goes through one runner (home/HomeRunner.kt) whose shelves
    // (home/HomeShelves.kt) ask today's code for their answers (Sources below). Each answer is tidied on its own by
    // today's rules (home/HomeTidy.kt), and the shelves below it again only when it changes them; the screen draws each
    // row from its own shelf (homeDiscover and the rest), and what follows the rows on screen (the widget's lists, the
    // shuffle button, what each row showed lately) is read from the shelves too. The impressions and the kept files stay
    // today's. Without the flag none of this is made, and Home loads through load() and refresh() as before.

    /** A finger on Home or one of its lists moving, written by the screen: the runner holds a different row back then. */
    private val homeHeld = MutableStateFlow(false)

    fun holdHome(held: Boolean) {
        homeHeld.value = held
    }

    /** The runner, its scope and its run, for what Home is built for now: another source, account or language makes new ones. */
    private class HomeNow(val runner: HomeRunner, val scope: CoroutineScope, val run: HomeRun)

    @Volatile private var homeNow: HomeNow? = null
    private val homeRunner = MutableStateFlow<HomeRunner?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> runnerFlow(none: T, of: (HomeRunner) -> Flow<T>): Flow<T> = homeRunner.flatMapLatest { runner -> runner?.let(of) ?: flowOf(none) }

    /**
     * Quick picks as the runner shows it: its row, the kept one until then, the skeleton. Null without the flag. Its
     * loading is left out (always false): the screen draws the skeleton for a row with nothing to show, and a trigger alone
     * then redraws nothing.
     */
    val homeQuickPicks: StateFlow<ShelfState<QuickPicksRow>?> =
        runnerFlow<ShelfState<QuickPicksRow>?>(null) { runner -> runner.state(HomeKeys.QUICK_PICKS).map { it.copy(loading = false) } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * What [key]'s row shows, as its shelf laid it, for the screen to draw that row from alone: an answer for one shelf
     * changes that flow and no other (step 3). Null without the flag, and until the shelf shows something.
     */
    private fun <T, R> homeRow(key: ShelfKey<T>, of: (T & Any) -> R?): StateFlow<R?> =
        runnerFlow<R?>(null) { runner -> runner.state(key).map { state -> state.shown?.let(of) } }
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    val homeDiscover: StateFlow<List<Song>?> = homeRow(HomeKeys.DISCOVER) { it.songs }
    val homeForgotten: StateFlow<List<Song>?> = homeRow(HomeKeys.FORGOTTEN) { it }
    val homeKeepListening: StateFlow<List<LocalItem>?> = homeRow(HomeKeys.KEEP_LISTENING) { it }
    val homePlaylists: StateFlow<List<PlaylistItem>?> = homeRow(HomeKeys.PLAYLISTS) { it }
    val homeSimilar: StateFlow<List<SimilarRecommendation>?> = homeRow(HomeKeys.SIMILAR) { it }
    val homeFeed: StateFlow<HomePage?> = homeRow(HomeKeys.FEED_ROWS) { it.page }
    val homeExplore: StateFlow<ExplorePage?> = homeRow(HomeKeys.EXPLORE) { it }

    /** The mood chip asked for last, selected once its page is in. */
    @Volatile private var homeChip: HomePage.Chip? = null

    /** Triggers that turn the pull's circle and wait for Quick picks. */
    private val homeCircles = java.util.concurrent.atomic.AtomicInteger(0)

    /** The engine's builds one at a time: an ask cancelled by a newer trigger goes on building on the CPU until it ends. */
    private val engineBuildLock = kotlinx.coroutines.sync.Mutex()

    private val homeSources = Sources()

    /** Home's first load: a runner, every kept copy at once, then a start. On the main thread, as the view model is made. */
    private fun startHome() {
        newHomeRunner()
        val made = homeNow
        val asked = homeAsked.get()
        viewModelScope.launch {
            // Nothing from YouTube when the page comes back as it was left, as refresh(localOnly = opensAsLeft()) had it.
            val asLeft = withContext(syncCoroutine) { runCatching { opensAsLeft() }.getOrDefault(false) }
            // Unless a change has made a runner of its own meanwhile, which asks every shelf itself, or the listener asked
            // for something already (a pull in Home's first moments): that asks every shelf it needs, and a start coming
            // after it would ask them again and throw its answers away.
            if (homeNow === made && homeAsked.get() == asked) homeAsk(if (asLeft) Trigger(Trigger.Why.START, topic = Trigger.Topic.AS_LEFT) else Trigger.START)
        }
    }

    /** Triggers the listener asked for (a pull, a chip, a change): a start not yet asked gives way to them. */
    private val homeAsked = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * What Home is built for changed (the account, the source, the language or country): a new runner, whose kept copies
     * are this account's and source's, or the skeleton, and every shelf asked anew. On the main thread.
     */
    private fun restartHome() {
        newHomeRunner()
        homeAsk(Trigger.change(fresh = true))
    }

    /** A runner for Quick picks' source now, the old one's asks ended with its scope. On the main thread. */
    private fun newHomeRunner(): HomeRunner {
        homeNow?.scope?.cancel()
        val scope = CoroutineScope(SupervisorJob(viewModelScope.coroutineContext[Job]) + Dispatchers.IO)
        val run = HomeRun(quickPicksSource())
        val shelves = HomeShelves(
            source = run.source,
            sources = homeSources,
            keptPicks = { keptQuickPicksOf(run.source) },
            // The row turned off keeps nothing and clears nothing, as the screen never drew it to keep.
            keepPicks = { row -> if (run.source != QuickPicksSource.OFF) writeKept(run.source, row.shownSource, row.ids, row.yt, row.engineFallback) },
        )
        val runner = HomeRunner(scope, shelves.shelves, run, homeHeld, keptStaysForVisit = Unreleased.KEPT_QUICK_PICKS) { key, e ->
            // Each source reports its own failure where today's load did; a shelf with nothing to be made from is not one.
            if (e !is NotAnswered) Log.w("HomeViewModel", "Home's $key failed", e)
        }
        homeNow = HomeNow(runner, scope, run)
        homeRunner.value = runner
        followShown(runner, scope, run.source)
        LoadTiming.mark("home runner made source=${run.source}")
        return runner
    }

    /** What [key]'s shelf shows, each time it changes. */
    private fun <T> shownOf(runner: HomeRunner, key: ShelfKey<T>): Flow<T?> = runner.state(key).map { it.shown }.distinctUntilChanged()

    /**
     * What follows the rows on screen, read from the shelves as they show them, so it changes when a row does and with
     * no other row: the widget's two lists, what each row showed lately (so a pull brings forward what it has not), the
     * shuffle button's songs, and the mood chip lit once its rows show. Today's pass wrote these after every pass.
     */
    private fun followShown(runner: HomeRunner, scope: CoroutineScope, source: QuickPicksSource) {
        scope.launch {
            shownOf(runner, HomeKeys.QUICK_PICKS).collect { row ->
                row ?: return@collect
                synchronized(recentlyShown) {
                    when {
                        row.yt != null -> recentlyShown.note("yt", row.yt.map { it.id })
                        source == QuickPicksSource.LIBRARY || source == QuickPicksSource.YOUTUBE || row.engineFallback == 1 ->
                            recentlyShown.note("lib", row.local.map { it.id })
                    }
                }
            }
        }
        scope.launch {
            shownOf(runner, HomeKeys.FORGOTTEN).collect { songs ->
                songs ?: return@collect
                synchronized(recentlyShown) { recentlyShown.note("forgotten", songs.map { it.id }) }
                fillWidget(WidgetList.FORGOTTEN_FAVOURITES, songs.map { it.toMediaMetadata() })
            }
        }
        scope.launch {
            shownOf(runner, HomeKeys.KEEP_LISTENING).collect { items ->
                items ?: return@collect
                val songs = items.filterIsInstance<Song>()
                synchronized(recentlyShown) { recentlyShown.note("keep", songs.map { it.id }) }
                fillWidget(WidgetList.KEEP_LISTENING, songs.map { it.toMediaMetadata() })
            }
        }
        scope.launch {
            combine(shownOf(runner, HomeKeys.QUICK_PICKS), shownOf(runner, HomeKeys.FORGOTTEN), shownOf(runner, HomeKeys.KEEP_LISTENING)) { picks, forgotten, keep ->
                (picks?.local.orEmpty() + forgotten.orEmpty() + keep.orEmpty()).filter { it is Song || it is Album }
            }.collect { allLocalItems.value = it }
        }
        scope.launch {
            combine(shownOf(runner, HomeKeys.SIMILAR), shownOf(runner, HomeKeys.FEED_ROWS)) { similar, rows ->
                AiFilter.current.recommendations(ContentFilter.current.apply(
                    similar?.flatMap { it.items }.orEmpty() + rows?.page?.sections?.flatMap { it.items }.orEmpty()
                ))
            }.collect { allYtItems.value = it }
        }
        scope.launch { shownOf(runner, HomeKeys.FEED_ROWS).collect { rows -> if (rows?.chip == true) selectedChip.value = homeChip } }
    }

    /**
     * Home loads for [trigger] through the runner. A load takes the just-played list again first and asks ListenBrainz
     * for what is due, as load() did; the circle turns until Quick picks is in, for a trigger that turns it.
     */
    private fun homeAsk(trigger: Trigger) {
        val now = homeNow ?: return
        if (trigger.asked) homeAsked.incrementAndGet()
        val circle = HomeShelves.turnsCircle(trigger)
        if (circle) {
            homeCircles.incrementAndGet()
            refreshIndicator.value = true
        }
        now.scope.launch {
            var turned = circle
            try {
                if (HomeShelves.loads(trigger)) {
                    listenBrainzRecs.refresh()
                    snapshotJustPlayed()
                    now.run.rulesChanged()
                }
                LoadTiming.mark("home run ${trigger.why} topic=${trigger.topic} fresh=${trigger.fresh} chip=${trigger.chip}")
                val started = now.runner.run(trigger, if (circle || HomeShelves.mayTurnCircle(trigger)) HomeShelves.ON_SCREEN else emptySet())
                // A start turns the circle only over an empty Quick picks: with a row on screen (the one kept from the last
                // visit) it comes in quietly, and a pull is never kept waiting behind it (12 Dec 2026, his "when I open
                // the app it immediately refreshes (spinner), blocking me from actually refreshing"). Decided once every
                // kept copy is read, a few milliseconds in.
                if (!circle && HomeShelves.mayTurnCircle(trigger)) {
                    now.runner.keptRead.first { it }
                    if (HomeShelves.startTurnsCircle(trigger, now.runner.state(HomeKeys.QUICK_PICKS).value)) {
                        turned = true
                        homeCircles.incrementAndGet()
                        refreshIndicator.value = true
                    }
                }
                started.join()
                if (turned) now.runner.done.first { it }
            } finally {
                if (turned && homeCircles.decrementAndGet() == 0) refreshIndicator.value = false
            }
        }
    }

    /** Every row tidied again from its latest answer, nothing asked: a filter, a ban or Home shown again. */
    private fun homeRetidy() {
        val now = homeNow ?: return
        now.run.rulesChanged()
        now.runner.retidy()
    }

    /**
     * A page of the feed scrolled in, at the end of the rows it continues (the page the screen shows ends where it
     * starts): the feed's rows grow by it, tidied with them, on screen at once as nothing above it moves.
     */
    private fun homeMore(continuation: String, page: HomePage) {
        val now = homeNow ?: return
        now.runner.extend(HomeKeys.FEED_ROWS) { rows ->
            if (rows.page.continuation != continuation) null
            else FeedRows(rows.page.copy(sections = rows.page.sections + page.sections, continuation = page.continuation), rows.lift, rows.chip)
        }
    }

    /** Discover alone again: its switch turned, or ListenBrainz's picks came in. */
    private fun discoverAgain() {
        if (Unreleased.HOME_PIPELINE) homeAsk(Trigger.change(fresh = false, topic = Trigger.Topic.DISCOVER)) else refreshDiscover(force = false)
    }

    /** The Discover row on screen: the runner's shelf under Unreleased.HOME_PIPELINE, else what today's pass wrote. */
    private fun discoverOnScreen(): List<Song>? =
        if (Unreleased.HOME_PIPELINE) homeNow?.runner?.state(HomeKeys.DISCOVER)?.value?.shown?.songs else discover.value

    /**
     * Quick picks' kept row for [source] and the account now, as the screen draws it (keptRowOf), or null for none; with
     * whether YouTube's shelf was its row, so the feed's rows under it lose the shelf or keep it as they did then.
     */
    private suspend fun keptQuickPicksOf(source: QuickPicksSource): QuickPicksRow? {
        if (!Unreleased.KEPT_QUICK_PICKS) return null
        val saved = KeptQuickPicks.read(context.filesDir)
        val row = if (KeptQuickPicks.usable(saved, source, accountNow())) keptRowOf(saved!!) else null
        LoadTiming.mark("kept quick picks read source=$source shown=${saved?.shownSource} saved=${saved?.ids?.size} used=${row?.size}")
        return row?.let {
            QuickPicksRow(yt = it.yt, local = it.local, engineFallback = it.engineFallback, shownSource = it.shownSource, shelfWanted = HomeShelves.shelfWanted(source, it.engineFallback))
        }
    }

    /**
     * One runner's life, and its tidy hook: each shelf's answer tidied on its own by today's rules (HomeRowsTidy, step 3),
     * against what the rows above it show and took; the rules read once and kept until something they read changes (a
     * load's just-played list, a ban, a setting that hides songs). Quick picks is tidied with the build that came with its
     * pool, never the engine's last (STEP2.md's risk 3), and leaves today's pools and heading as load() did. Called under
     * the runner's lock, one shelf at a time.
     */
    private inner class HomeRun(val source: QuickPicksSource) : ShelfTidy {
        /** The rules as last read; null once something they read has changed. */
        @Volatile private var rules: HomeTidy? = null

        private val rows = HomeRowsTidy(
            source = source,
            rules = { rules ?: homeTidyNow().also { rules = it } },
            discoverWanted = { discoverWanted() },
            renamed = context.getString(R.string.youtube_picks),
        )

        /** The last Quick picks answer tidied, to tell a new answer from a row tidied again. */
        private var lastPicks: QuickPicksRow? = null

        /** What the rules read has changed: the next shelf tidied reads them again. */
        fun rulesChanged() {
            rules = null
        }

        override fun tidiesBelow(key: ShelfKey<*>): Boolean = rows.tidiesBelow(key)

        override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T = tidyTaking(key, answer, above).shown

        override suspend fun <T> tidyTaking(key: ShelfKey<T>, answer: T, above: Above): Tidied<T> {
            val tidied = rows.tidyTaking(key, answer, above)
            if (key === HomeKeys.QUICK_PICKS) picksTidied(answer as QuickPicksRow, tidied.shown as QuickPicksRow)
            return tidied
        }

        /**
         * Quick picks' answer [raw], tidied as [row]: today's pools (Discover's build leaves Quick picks' songs out), the
         * fallback the chips and Playing now read, Try both's teams, and the lean's heading, from this answer's own build.
         */
        private fun picksTidied(raw: QuickPicksRow, row: QuickPicksRow) {
            quickPicksPool = raw.local
            ytQuickPicksPool = raw.yt
            engineFallback.value = raw.engineFallback
            compareTeams.clear()
            compareTeams.putAll(raw.teams)
            val engine = raw.build?.row?.takeIf { (source == QuickPicksSource.ENGINE || source == QuickPicksSource.COMPARE) && raw.engineFallback == 0 }
            leanOnScreen.value = leanOnScreenOf(engine, if (row.yt != null) emptyList() else row.local, HomeTidy.lanes(engine), source, raw.build?.lean ?: lastEngineLean)
            if (raw !== lastPicks) LoadTiming.mark("home quick picks tidied by the runner yt=${row.yt?.size} picks=${row.local.size}")
            lastPicks = raw
        }
    }

    /** Where each shelf's answer comes from under Unreleased.HOME_PIPELINE: today's code for it, as load() asked it. */
    private inner class Sources : HomeSources {
        override suspend fun feed(): FeedAnswer? {
            var answer: FeedAnswer? = null
            // As load() reads it (askFeed): the first answer and up to HOME_REFRESH_BATCHES continuations, and the shelf
            // chosen over all of them at once.
            askFeed().onSuccess { (merged, batches) ->
                val lift = picksShelf(merged)
                LoadTiming.mark("home feed done, $batches continuations, Quick picks shelf found=${lift != null}")
                answer = FeedAnswer(merged, lift)
                if (Unreleased.KEPT_QUICK_PICKS) keepChips(merged.chips)
                YouTubeTrouble.answered(asAccount = YouTube.useLoginForBrowse)
            }.onFailure {
                reportException(it)
                YouTubeTrouble.failed(it)
            }
            return answer
        }

        override suspend fun chipPage(params: String): HomePage = YouTube.home(params = params).getOrThrow()

        override suspend fun libraryPicks(): List<Song> = database.quickPicks().first().take(60).shuffled()

        override suspend fun engineRow(fresh: Boolean): EngineAnswer = engineBuildLock.withLock {
            val songs = orNothing { buildEngineRow(fresh) }
            val row = lastEngineRow
            EngineAnswer(songs, if (songs.isEmpty() || row == null) null else EngineBuild(row, weightsInUse, lastEngineLean, lastEngineChip, lastEngineHeard))
        }.also {
            // The row is in: the input read ahead for the next build, when none is kept (a row restored as it was left
            // reads nothing) or the one kept is old. Never in front of the row.
            readInputAhead()
            // And the next pull's row, after a start's row as after a pull's: the first pull of a visit was the slow one
            // left, as a new process builds its first row cold (12 Dec 2026, his "when I open the app ... blocking me").
            if (it.songs.isNotEmpty()) buildAhead()
        }

        override fun discoverChip(): Boolean = context.dataStore.get(ContextChipKey, ContextChip.AUTO) == ContextChip.DISCOVER

        override suspend fun ranked(local: List<Song>, yt: YtShelf?): Pair<List<Song>, List<SongItem>?> =
            rankedPools(local, yt?.pool, yt?.tier.orEmpty())

        override suspend fun tryBothOther(shelf: List<SongItem>?, build: EngineBuild?): Pair<List<Song>, Int> {
            // As draftCompareRow takes it: YouTube's shelf as songs of the table, else the library's.
            var other: List<Song>
            val team: Int
            if (!shelf.isNullOrEmpty()) {
                val metas = shelf.map { it.toMediaMetadata() }
                runCatching { database.transactionNow { metas.forEach { if (!songExists(it.id)) insert(it) } } }
                val byId = database.songsByIds(metas.map { it.id }).first().associateBy { it.id }
                other = metas.mapNotNull { byId[it.id] }; team = 3
            } else {
                other = database.quickPicks().first().take(TryBoth.OTHER_HALF).shuffled(); team = 2
            }
            // Under Discover every card is a song never heard, the other source's half as well, by the rule and the set
            // the engine's half was built with.
            if (build != null && build.chip == ContextChip.DISCOVER) {
                val heard = build.heard ?: knownNow()
                other = other.filter { !heard.knows(it.id, it.song.title, it.artists.firstOrNull()?.name) }
            }
            return other to team
        }

        override fun shadowBuild() = this@HomeViewModel.shadowBuild()

        override fun relatedSoFar(): List<SongItem> = synchronized(ytRelated) { ytRelated.toList() }

        override suspend fun fetchRelated(shelf: YtShelf) = relatedTo(shelf.shelf, shelf.pool)

        override suspend fun discover(pull: Boolean): DiscoverPools {
            if (!discoverWanted()) {
                lastDiscoverRow = null
                return DiscoverPools(emptyList(), emptyList())
            }
            // Quick picks first: Discover leaves out what Quick picks shows (buildDiscoverRow reads its pool), and its build
            // beside Quick picks' took the processor from the row the listener pulled for (12 Dec 2026). It waits for the
            // Quick picks the same trigger asked for, never for long; for a trigger that does not ask it, not at all.
            homeNow?.runner?.let { runner -> withTimeoutOrNull(QUICK_PICKS_FIRST_MS) { runner.state(HomeKeys.QUICK_PICKS).first { !it.loading } } }
            // The pass holds Discover's row while it builds, as refreshDiscover had it.
            discoverBuilding.incrementAndGet()
            try {
                return discoverLock.withLock {
                    // A pull asks for other songs than the row shows (buildDiscoverRow's variety).
                    discoverVarietyOnNextBuild = pull
                    val builtBefore = lastDiscoverBuildAt
                    val songs = orNothing { buildDiscoverRow(pull) }
                    val picks = orNothing { listenBrainzPicks(turn = lastDiscoverBuildAt != builtBefore) }
                    DiscoverPools(songs, picks)
                }
            } finally {
                discoverBuilding.decrementAndGet()
            }
        }

        override suspend fun forgotten(): List<Song> {
            // Twice a row's worth, with what was shown lately at the back, as load() reads it.
            val songs = database.forgottenFavorites().first().shuffled().take(40)
            return synchronized(recentlyShown) { recentlyShown.order("forgotten", songs) { it.id } }
        }

        override suspend fun keepListening(): List<LocalItem> {
            val fromTimeStamp = System.currentTimeMillis() - 86400000 * 7 * 2
            val played = database.mostPlayedSongs(fromTimeStamp, limit = 30, offset = 5).first().shuffled()
            val songs = synchronized(recentlyShown) { recentlyShown.order("keep", played) { it.id } }.take(10)
            val albums = database.mostPlayedAlbums(fromTimeStamp, limit = 8, offset = 2)
                .first().filter(::keepListeningAlbum).shuffled().take(5)
            val artists = database.mostPlayedArtists(0, 1)
                .first().filter { it.artist.isYouTubeArtist && it.artist.thumbnailUrl != null }.shuffled().take(5)
            return (songs + albums + artists).shuffled()
        }

        override suspend fun playlists(): List<PlaylistItem>? {
            // Signed out: none, never the last account's.
            if (YouTube.cookie == null) return null
            val page = likedPlaylists()
                .onSuccess { YouTubeTrouble.answered(asAccount = true) }
                .onFailure { reportException(it); YouTubeTrouble.failed(it) }
                .getOrThrow()
            return page.items.filterIsInstance<PlaylistItem>()
        }

        override suspend fun similar(): List<SimilarRecommendation> =
            withContext(syncCoroutine) { fetchSimilar(System.currentTimeMillis() - 86400000 * 7 * 2) }

        override suspend fun explore(): ExplorePage {
            val page = askExplore().onFailure { reportException(it) }.getOrThrow()
            return page.copy(newReleaseAlbums = AiFilter.current.recommendations(ContentFilter.current.apply(page.newReleaseAlbums)))
        }

        override fun blocked(): Boolean = Throttle.isBlocked

        /** [block]'s songs, or none when it fails, reported as today's load did; a cancellation goes on being one. */
        private suspend fun <T> orNothing(block: suspend () -> List<T>): List<T> = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reportException(e)
            emptyList()
        }
    }

    init {
        // Local only when the page can come back as it was left: the engine's row, restored fresh
        // from the database, with anything from YouTube waiting for a pull. Every other Quick picks
        // source lives in memory, and so does YouTube's feed, so after a cold start there is nothing
        // to keep in place, and holding the fetch back only left the row and the feed empty until a
        // pull. That was every start for most people updating, who keep YouTube as the source.
        // Under Unreleased.HOME_PIPELINE through the runner: every kept copy at once, then a start (startHome).
        if (Unreleased.HOME_PIPELINE) startHome() else viewModelScope.launch(syncCoroutine) {
            refresh(localOnly = opensAsLeft())
        }
        viewModelScope.launch(syncCoroutine) {
            syncUtils.tryAutoSync()
        }

        // Signing in changes what this whole page should show, and nothing recreated this view
        // model when it happened, so the feed sat there showing the signed-out page until the app
        // was restarted. Signing out has the same problem in reverse. Changing where Quick picks
        // come from is the same situation: the setting is read while building the page, so without
        // this it would appear to do nothing until something else happened to reload.
        //
        // force, because this is a real change of state rather than a routine open, so it should go
        // out even while backing off. drop(1) because init above has already loaded once, and the
        // flow replays its current value the moment it is collected.
        viewModelScope.launch {
            context.dataStore.data
                .map {
                    // The language and the country YouTube answers in too: the feed and Explore on
                    // screen are in the old one until they are asked for again. And the channel of
                    // the account, another one picked in Account settings (AccountChannels): the
                    // feed is that channel's.
                    listOf(
                        it[InnerTubeCookieKey].orEmpty(), it[QuickPicksSourceKey].orEmpty(),
                        it[ContentLanguageKey].orEmpty(), it[ContentCountryKey].orEmpty(),
                        it[DataSyncIdKey].orEmpty(),
                    )
                }
                .distinctUntilChanged()
                .drop(1)
                // Under Unreleased.HOME_PIPELINE a new runner, for the kept copies of what Home is built for now.
                .collect { if (Unreleased.HOME_PIPELINE) restartHome() else refresh(force = true) }
        }
        // The app's own language changing, which no setting stored here tells of: the titles of
        // the rows are made from its words (Quick picks) and YouTube's from the language it was
        // just set to answer in (AppLanguage.follow), so both are asked for again.
        viewModelScope.launch {
            AppLanguage.changes.collect { if (Unreleased.HOME_PIPELINE) restartHome() else refresh(force = true) }
        }
        // Where similar songs come from changes the engine's whole graph; the input cache notices
        // the mode by itself, and these are the rebuilds, at once for any change, so the row on
        // screen always matches the setting. A switch toward Last.fm rebuilds a second time once
        // the service has caught up (below): at the moment of the switch little has been asked
        // yet, and without that the row would stand for up to three hours looking as if the
        // switch did nothing.
        viewModelScope.launch {
            context.dataStore.data
                .map { similarSourceOf(it) }
                .distinctUntilChanged()
                .drop(1)
                .collect { engineInputCache = null; lastEngineBuildAt = 0L; lastDiscoverBuildAt = 0L; forcedLoad(Trigger.Topic.GRAPH) }
        }
        // A new choice under Quick picks leans toward is a new row at once, like a new source of
        // similar songs, when the row on screen is the engine's. On another source nothing on
        // screen changes, and the shadow build notices the change by itself at its next turn.
        viewModelScope.launch {
            context.dataStore.data
                .map { Lean.ofName(it[QuickPicksLeanKey]) }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    val source = quickPicksSource()
                    if (source == QuickPicksSource.ENGINE || source == QuickPicksSource.COMPARE) { lastEngineBuildAt = 0L; forcedLoad(Trigger.Topic.ENGINE) }
                }
        }
        // The Discover row appears or goes the moment its switch is turned, not at the next refresh.
        viewModelScope.launch {
            context.dataStore.data
                .map { it[DiscoverRowKey] ?: true }
                .distinctUntilChanged()
                .drop(1)
                .collect { discoverAgain() }
        }
        // A switch under Library and content changes the rows at once, both ways.
        viewModelScope.launch {
            ContentFilter.changes.drop(1).collect { if (Unreleased.HOME_PIPELINE) homeRetidy() else tidyRows() }
        }
        // So does the AI filter's setting, or an artist marked from its menu; not every change
        // to the library, which only ever brings songs back that the rows could not have held.
        viewModelScope.launch {
            AiFilter.changes.map { listOf(it.mode, it.markedAi, it.notAi, it.labelled) }.distinctUntilChanged().drop(1).collect { if (Unreleased.HOME_PIPELINE) homeRetidy() else tidyRows() }
        }
        viewModelScope.launch {
            // ListenBrainz's in Last.fm's place with Unreleased.LB_SIMILAR, whichever has just caught up.
            merge(lastFmSimilar.caughtUpAt.drop(1), listenBrainzSimilar.caughtUpAt.drop(1)).collect {
                engineInputCache = null
                lastEngineBuildAt = 0L
                // Discover walks the same graph, and without this it kept the old source's row for
                // up to three hours after the switch.
                lastDiscoverBuildAt = 0L
                forcedLoad(Trigger.Topic.GRAPH)
            }
        }
        // ListenBrainz's picks as they come (Unreleased.LB_RECS): a Discover row with nothing to show takes them at
        // once; one on screen keeps its songs until its next build, as it does for its own.
        if (Unreleased.LB_RECS) viewModelScope.launch {
            listenBrainzRecs.picks.drop(1).collect { if (discoverOnScreen().isNullOrEmpty()) discoverAgain() }
        }
        // Under Unreleased.HOME_PIPELINE the shimmer at Home's foot and the place kept for the kept row follow the runner;
        // Quick picks' skeleton is its shelf with nothing to show (homeQuickPicks), so quickPicksLoading is left alone.
        if (Unreleased.HOME_PIPELINE) {
            viewModelScope.launch { runnerFlow(false) { it.busy }.collect { isLoading.value = it } }
            viewModelScope.launch { runnerFlow(false) { it.keptRead }.collect { keptQuickPicksRead.value = it } }
        }
    }
}

/**
 * How many home continuations one load is allowed to read past the first response.
 *
 * Three is the measured shape of the signed-out feed plus headroom: batches 0 to 2 hold the whole
 * of it, and the fourth request is the one that discovers the continuation has gone null. A
 * signed-in feed runs longer, and this is the point at which a refresh stops walking it and leaves
 * the rest to scrolling.
 */
private const val HOME_REFRESH_BATCHES = 3

/** Seeds taken from the shelf on each pull to refresh, for songs related to them. */
private const val RELATED_SEEDS_PER_PULL = 2

/** How many related songs the YouTube row keeps across loads. */
private const val RELATED_POOL_MAX = 100
