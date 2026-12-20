/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 OuterTune Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.playback

import com.dd3boh.outertune.constants.CountRoomPlaysKey
import com.dd3boh.outertune.together.RoomMoves
import kotlin.math.abs
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.drop
import com.dd3boh.outertune.models.blockedArtists
import com.dd3boh.outertune.models.dontPlaySongs
import com.dd3boh.outertune.constants.ContextChipKey
import com.dd3boh.outertune.db.entities.RecommendationExclusion
import com.dd3boh.outertune.constants.RestSongsISkipKey
import com.dd3boh.outertune.constants.RelatedRefreshCountKey
import com.dd3boh.outertune.constants.RelatedRefreshDayKey
import com.dd3boh.outertune.engine.DatabaseBackfillIo
import com.dd3boh.outertune.engine.LegacyBackfill
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.SQLException
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.net.ConnectivityManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.EVENT_POSITION_DISCONTINUITY
import androidx.media3.common.Player.EVENT_TIMELINE_CHANGED
import androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
import androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Timeline
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AudioDecoderKey
import com.dd3boh.outertune.constants.AudioGaplessOffloadKey
import com.dd3boh.outertune.constants.AudioNormalizationKey
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.constants.AudioOffloadKey
import com.dd3boh.outertune.constants.AudioQuality
import com.dd3boh.outertune.constants.AudioQualityKey
import com.dd3boh.outertune.constants.BatteryMode
import com.dd3boh.outertune.constants.BatteryModeKey
import com.dd3boh.outertune.constants.FollowPhoneSaverKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.cast.CastFormats
import com.dd3boh.outertune.cast.CastNetwork
import com.dd3boh.outertune.cast.CastServer
import com.dd3boh.outertune.cast.ReceiverLink
import com.dd3boh.outertune.cast.ReceiverStatus
import com.dd3boh.outertune.constants.AutoLoadMoreKey
import com.dd3boh.outertune.constants.ENABLE_FFMETADATAEX
import com.dd3boh.outertune.constants.KeepAliveKey
import com.dd3boh.outertune.constants.MAX_PLAYER_CONSECUTIVE_ERR
import com.dd3boh.outertune.constants.RELATED_RETRY_COOLDOWN_MS
import com.dd3boh.outertune.constants.MaxQueuesKey
import com.dd3boh.outertune.constants.MaxSongCacheSizeKey
import com.dd3boh.outertune.constants.MediaControlButtonsKey
import com.dd3boh.outertune.constants.MediaControlLayoutKey
import com.dd3boh.outertune.constants.MediaSessionConstants.CommandToggleLibrary
import com.dd3boh.outertune.constants.MediaSessionConstants.CommandToggleLike
import com.dd3boh.outertune.constants.MediaSessionConstants.CommandToggleDislike
import com.dd3boh.outertune.ui.menu.toggleDontPlay
import com.dd3boh.outertune.constants.MediaSessionConstants.CommandToggleRepeatMode
import com.dd3boh.outertune.constants.MediaSessionConstants.CommandToggleShuffle
import com.dd3boh.outertune.constants.MediaSessionConstants.CommandToggleStartRadio
import com.dd3boh.outertune.constants.PauseListenHistoryKey
import com.dd3boh.outertune.constants.LastFmCaughtUpAtKey
import com.dd3boh.outertune.constants.ListenBrainzCaughtUpAtKey
import com.dd3boh.outertune.constants.ListenBrainzSimilarSinceKey
import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.constants.PauseRemoteListenHistoryKey
import com.dd3boh.outertune.constants.HeadTracking3dKey
import com.dd3boh.outertune.constants.HeadTrackingCalibrateKey
import com.dd3boh.outertune.constants.HeadTrackingDriftKey
import com.dd3boh.outertune.constants.HeadTrackingKey
import com.dd3boh.outertune.constants.HeadTrackingLeadKey
import com.dd3boh.outertune.constants.HeadTrackingResponse
import com.dd3boh.outertune.constants.HeadTrackingResponseKey
import com.dd3boh.outertune.constants.StageWidthKey
import com.dd3boh.outertune.constants.SpatialAmbienceKey
import com.dd3boh.outertune.constants.SpatialBassDirectKey
import com.dd3boh.outertune.constants.SpatialStrengthKey
import com.dd3boh.outertune.constants.SpatialRoomKey
import com.dd3boh.outertune.constants.SpatialAudioKey
import com.dd3boh.outertune.constants.SpatialAudioMode
import com.dd3boh.outertune.constants.PersistentQueueKey
import com.dd3boh.outertune.constants.PlayingQueueKey
import com.dd3boh.outertune.constants.NeverHeardQueuesKey
import com.dd3boh.outertune.db.daos.playingQueueAt
import com.dd3boh.outertune.engine.EngineLoader
import com.dd3boh.outertune.engine.HeardSet
import com.dd3boh.outertune.engine.ListenLog
import com.dd3boh.outertune.engine.TagFit
import com.dd3boh.outertune.engine.SongTags
import com.dd3boh.outertune.constants.AdaptiveQueueModeKey
import com.dd3boh.outertune.constants.SmartShuffleKey
import com.dd3boh.outertune.constants.SmartShuffleListsKey
import com.dd3boh.outertune.constants.SmartShuffleNotThisKey
import com.dd3boh.outertune.constants.SmartShuffleOnKey
import com.dd3boh.outertune.constants.SmartShufflePicksKey
import com.dd3boh.outertune.constants.EqualizerEnabledKey
import com.dd3boh.outertune.constants.EqualizerGainsKey
import com.dd3boh.outertune.constants.AdaptiveQueueMode
import com.dd3boh.outertune.constants.WakeUpKey
import com.dd3boh.outertune.constants.WakeUpTimeKey
import com.dd3boh.outertune.constants.isOn
import com.dd3boh.outertune.constants.PlaybackAuthModeKey
import com.dd3boh.outertune.constants.OwnVisionosRefusedKey
import com.dd3boh.outertune.constants.VisionosRefusedKey
import com.dd3boh.outertune.constants.WebClientFirstKey
import com.dd3boh.outertune.constants.SabrOnlyKey
import com.dd3boh.outertune.constants.EveryDirectRefusedKey
import com.dd3boh.outertune.constants.PlaybackAuthMode
import com.dd3boh.outertune.constants.ResumeOnBluetoothKey
import com.dd3boh.outertune.constants.ResumePlaybackOnLaunchKey
import com.dd3boh.outertune.constants.MAX_PLAYER_VOLUME
import com.dd3boh.outertune.constants.PlayerVolumeKey
import com.dd3boh.outertune.constants.ProximityVolumeKey
import com.dd3boh.outertune.constants.RepeatModeKey
import com.dd3boh.outertune.constants.SkipOnErrorKey
import com.dd3boh.outertune.constants.SleepScheduleKey
import com.dd3boh.outertune.constants.SleepScheduleLastNightKey
import com.dd3boh.outertune.constants.SleepScheduleLengthKey
import com.dd3boh.outertune.constants.SleepScheduleStartKey
import com.dd3boh.outertune.constants.SleepTimerDefaults
import com.dd3boh.outertune.constants.SleepTimerFadeDurationKey
import com.dd3boh.outertune.constants.SleepTimerFadeKey
import com.dd3boh.outertune.constants.SleepTimerSongFinishKey
import com.dd3boh.outertune.constants.ShareAudioFocusKey
import com.dd3boh.outertune.constants.SkipSilenceKey
import com.dd3boh.outertune.constants.VarispeedKey
import com.dd3boh.outertune.constants.StopMusicOnTaskClearKey
import com.dd3boh.outertune.constants.TransitionFadeKey
import com.dd3boh.outertune.constants.AutomixKey
import com.dd3boh.outertune.constants.AutomixStyleKey
import com.dd3boh.outertune.constants.CrossfadeKey
import com.dd3boh.outertune.constants.CrossfadeSecondsKey
import com.dd3boh.outertune.constants.MixPlaylistsKey
import com.dd3boh.outertune.constants.MixQueueLinksKey
import com.dd3boh.outertune.mix.Style
import com.dd3boh.outertune.mix.edit.SongPair
import com.dd3boh.outertune.mix.pill.PlainReason
import com.dd3boh.outertune.mix.pill.PlayerFacts
import com.dd3boh.outertune.mix.pill.Pills
import com.dd3boh.outertune.mix.pill.QueueLinks
import com.dd3boh.outertune.playback.automix.AutomixAudioProcessor
import com.dd3boh.outertune.playback.automix.AutomixAudioSink
import com.dd3boh.outertune.playback.automix.AutomixController
import com.dd3boh.outertune.playback.automix.AutomixLoadControl
import com.dd3boh.outertune.playback.automix.AutomixPace
import com.dd3boh.outertune.playback.automix.AutomixProcessorChain
import com.dd3boh.outertune.playback.automix.AutomixVolume
import com.dd3boh.outertune.playback.automix.Crossfade
import com.dd3boh.outertune.playback.automix.EntryTrial
import com.dd3boh.outertune.playback.automix.HeadDecoder
import com.dd3boh.outertune.playback.automix.MixStores
import androidx.media3.common.audio.AudioProcessorChain
import com.dd3boh.outertune.constants.TransitionFadeSecondsKey
import com.dd3boh.outertune.constants.minPlaybackDurKey
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.discord.DiscordPresence
import com.dd3boh.outertune.db.entities.Event
import com.dd3boh.outertune.db.entities.SongVersionMap
import com.dd3boh.outertune.db.entities.ListenSignal
import com.dd3boh.outertune.constants.SignalKind
import com.dd3boh.outertune.constants.OutputKind
import com.dd3boh.outertune.db.entities.Listen
import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.db.entities.FormatEntity
import com.dd3boh.outertune.db.entities.RelatedSongMap
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.di.AppModule.PlayerCache
import com.dd3boh.outertune.di.DownloadCache
import com.dd3boh.outertune.extensions.SilentHandler
import com.dd3boh.outertune.extensions.collect
import com.dd3boh.outertune.extensions.collectLatest
import com.dd3boh.outertune.extensions.currentMetadata
import com.dd3boh.outertune.extensions.findNextMediaItemById
import com.dd3boh.outertune.extensions.isUserLoggedIn
import com.dd3boh.outertune.extensions.joinWithin
import com.dd3boh.outertune.extensions.metadata
import com.dd3boh.outertune.extensions.playSafe
import com.dd3boh.outertune.extensions.setOffloadEnabled
import com.dd3boh.outertune.extensions.shouldShowPlayButton
import com.dd3boh.outertune.extensions.withoutVideo
import com.dd3boh.outertune.lyrics.LyricsHelper
import com.dd3boh.outertune.models.AiFilter
import com.dd3boh.outertune.models.ContentFilter
import com.dd3boh.outertune.models.HybridCacheDataSinkFactory
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.MultiQueueObject
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.sabr.SabrAhead
import com.dd3boh.outertune.playback.sabr.SabrClock
import com.dd3boh.outertune.playback.sabr.SabrOrHttp
import com.dd3boh.outertune.playback.sabr.SabrOver
import com.dd3boh.outertune.playback.sabr.SabrStarts
import com.dd3boh.outertune.playback.ListenReporting.AddressFrom
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.queues.Queue
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.podcasts.Episodes
import com.dd3boh.outertune.together.AfterRoom
import com.dd3boh.outertune.together.ListenRequests
import com.dd3boh.outertune.together.listensOnly
import com.dd3boh.outertune.together.RoomListen
import com.dd3boh.outertune.extensions.nextRepeatMode
import com.dd3boh.outertune.together.orderHeldLine
import com.dd3boh.outertune.together.RoomTap
import com.dd3boh.outertune.together.TogetherSession
import com.dd3boh.outertune.together.RoomCode
import com.dd3boh.outertune.together.RoomMemory
import com.dd3boh.outertune.together.RoomWay
import com.dd3boh.outertune.together.WhoAdded
import com.dd3boh.outertune.together.RoomLock
import com.dd3boh.outertune.together.hexToBytes
import com.dd3boh.outertune.ui.dialog.togetherAvailable
import com.dd3boh.outertune.ui.dialog.togetherName
import com.dd3boh.outertune.ui.dialog.togetherRelays
import com.dd3boh.outertune.utils.AppLanguage
import com.dd3boh.outertune.utils.PhoneState
import com.dd3boh.outertune.utils.SoundRoute
import com.dd3boh.outertune.utils.ActivityLog
import com.dd3boh.outertune.utils.SessionBitmapLoader
import com.dd3boh.outertune.utils.ErrorText
import com.dd3boh.outertune.utils.LoudnessRepair
import com.dd3boh.outertune.utils.NetworkConnectivityObserver
import com.dd3boh.outertune.utils.Scrobbler
import com.dd3boh.outertune.utils.LastFmSimilar
import com.dd3boh.outertune.utils.ListenBrainzSimilar
import com.dd3boh.outertune.utils.similarSourceOf
import com.dd3boh.outertune.utils.SyncUtils
import com.dd3boh.outertune.utils.FailureMemo
import com.dd3boh.outertune.utils.Throttle
import com.dd3boh.outertune.utils.codecsOrEmpty
import com.dd3boh.outertune.utils.contentLengthOrZero
import com.dd3boh.outertune.utils.SongVersions
import com.dd3boh.outertune.utils.RelatedShelf
import com.dd3boh.outertune.utils.RemoteRoutes
import com.dd3boh.outertune.utils.ReportTrail
import com.dd3boh.outertune.utils.Warmup
import com.zionhuang.innertube.NewPipeUtils
import com.dd3boh.outertune.utils.RouteTimes
import com.dd3boh.outertune.utils.StepLog
import com.dd3boh.outertune.utils.StepTimedOut
import com.dd3boh.outertune.utils.StreamFamily
import com.dd3boh.outertune.utils.withinResolveTime
import com.dd3boh.outertune.utils.FaultInjection
import com.dd3boh.outertune.utils.YTPlayerUtils
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.enumPreference
import com.dd3boh.outertune.utils.get
import com.dd3boh.outertune.utils.playerCoroutine
import com.dd3boh.outertune.utils.coilCoroutine
import com.dd3boh.outertune.utils.WhyStopped
import com.dd3boh.outertune.utils.YouTubeRegion
import com.dd3boh.outertune.utils.YouTubeTrouble
import com.dd3boh.outertune.utils.reportException
import com.google.common.util.concurrent.MoreExecutors
import com.dd3boh.outertune.viewmodels.ExclusionsViewModel
import com.zionhuang.innertube.models.response.PlayerResponse
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.BrowseEndpoint
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import dagger.hilt.android.AndroidEntryPoint
import io.ktor.client.plugins.ResponseException
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import com.dd3boh.outertune.widget.WidgetCommands
import com.dd3boh.outertune.widget.WidgetLayout
import com.dd3boh.outertune.widget.WidgetSong
import com.dd3boh.outertune.widget.WidgetSongStart
import com.dd3boh.outertune.widget.WidgetStore
import com.dd3boh.outertune.widget.upNext
import com.dd3boh.outertune.widget.likeGuess
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.time.ZonedDateTime
import javax.inject.Inject
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import com.dd3boh.outertune.utils.Toaster

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
/** Silence longer than this starts a new listening session. */
private const val SESSION_GAP_MS = 30L * 60 * 1000
/** How often an open listen row records how far it got, so a death loses at most this much. */
private const val CHECKPOINT_MS = 60_000L

/**
 * Whether some MusicService instance in this process has already closed the listens an earlier
 * process left open. A top-level field, not one on the class: the gate has to outlive a single
 * instance (a newer one can replace one still tearing down), so it is shared by every instance
 * this process ever creates, for as long as the process lives.
 */
private val orphanedListensClosedThisProcess = java.util.concurrent.atomic.AtomicBoolean(false)

/**
 * How long teardown waits for the queue to be saved. The save took 3 to 134 ms over 27 teardowns
 * in the logs kept from the phone and the emulator, so this is far outside a save that works, and
 * it is under the five seconds Android gives an app to take a key press or a tap before it says
 * the app is not responding.
 */
private const val QUEUE_SAVE_WAIT_MS = 4_000L

/**
 * How long the radios' memory waits after a change before it is written (AdaptiveMemory): long
 * enough that a burst of skips or a drag writes once, short enough that a force close a moment
 * later still finds the song before it.
 */
private const val ADAPTIVE_MEMORY_WAIT_MS = 2_000L

/** How long a pass waits after the last ask: a burst of presses makes one pass. */
private const val PASS_WAIT_MS = 1_000L

/** At most one radio page this often in a run, for the adaptive queue's picks: about a song, never faster than songs play. */
private const val PAGE_EVERY_MS = 3L * 60 * 1000

/**
 * At most one radio page of a skipped song this often in a run (ADAPTIVE_SIMILAR): a run of quick skips,
 * which the pass's wait already folds into one pass, asks for one.
 */
private const val SKIP_PAGE_EVERY_MS = 20_000L

/** A related list older than this is fetched again, within the daily budget. */
private const val RELATED_STALE_MS = 90L * 24 * 60 * 60 * 1000
private const val RELATED_REFRESH_PER_DAY = 10

@AndroidEntryPoint
class MusicService : MediaLibraryService(),
    Player.Listener,
    PlaybackStatsListener.Callback {
    val TAG = MusicService::class.simpleName.toString()

    @Inject
    lateinit var database: MusicDatabase

    /**
     * The podcast episodes this service knows and their places (Unreleased.PODCASTS): never asked without the flag.
     * Every change for an episode reads [episode].
     */
    val episodes by lazy { Episodes(database) }

    /**
     * Whether [mediaId] is a podcast episode: its list said so ([metadata]), its stream's answer did, or it has a place
     * (Episodes). Asked only behind Unreleased.PODCASTS. Reads no player, so any thread may ask.
     */
    private fun episode(mediaId: String, metadata: MediaMetadata? = null): Boolean = episodes.isEpisode(mediaId, metadata)

    /**
     * Lives exactly as long as this instance, and onDestroy cancels it. Every settings observer
     * onCreate starts runs here, so while nothing cancelled it, each destroyed instance stayed
     * reachable and went on answering setting changes meant for the one after it.
     *
     * A SupervisorJob, because three jobs here swallow their errors with SilentHandler, and under a
     * plain Job the one that failed still cancelled the whole scope: a radio top-up with nothing to
     * seed from took every observer and the sleep timer with it, without a word.
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /**
     * Outlives the service on purpose, for what has to land after onDestroy: telling the widget it
     * has stopped, settings writes still on their way, and the last song's scrobble, which media3
     * only reports once the player has been released.
     */
    private val lastingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Never cancelled either: the last song's listen row is written here, from that same report. */
    private val offloadScope = CoroutineScope(playerCoroutine)

    // Critical player components
    @Inject
    lateinit var downloadUtil: DownloadUtil

    @Inject
    lateinit var lyricsHelper: LyricsHelper

    @Inject
    lateinit var mediaLibrarySessionCallback: MediaLibrarySessionCallback

    @Inject
    lateinit var loudnessRepair: LoudnessRepair

    /** Kept so onDestroy only clears the provider if it is still the one this instance installed. */
    private var installedNowPlayingProvider: (() -> String?)? = null

    private val binder = MusicBinder()
    private lateinit var connectivityManager: ConnectivityManager

    private val castLock = Any()

    /** The cast server while a casting session has one. Only ever set with Unreleased.CASTING on. */
    private var castServer: CastServer? = null
    private var castNetworkWatch: ConnectivityManager.NetworkCallback? = null

    /** Casting driven from adb, for tests on the emulator. Only with Unreleased.CASTING on. */
    private var castProbe: CastProbe? = null

    /** Choosing a receiver, handing playback to it and back. Only with Unreleased.CASTING on. */
    var castSession: CastSession? = null
        private set

    /**
     * True while a receiver plays. This service then listens to the [RemotePlayer] rather than to
     * [exoPlayer], so the queue, the notification, the widget, radio and the error handling follow
     * the receiver, and what only makes sense for sound coming out of the phone is left alone: the
     * listening history, audio effects, head tracking and proximity volume. Main thread.
     */
    var isCasting = false
        private set

    /**
     * Whether a cast is on: from the pick of a receiver until the music is back on the phone, a move from one receiver
     * straight to another included, and both hand-overs of the music inside it. A listening room's guest follows nothing
     * meanwhile (TogetherSession.castLook). Main thread.
     */
    val castOn: Boolean get() = castSession?.state?.value.let { it != null && it != CastSession.State.Off }

    val qbInit = MutableStateFlow(false)
    var queueBoard = QueueBoard(this, maxQueues = 1)
    var queuePlaylistId: String? = null

    /** Set at the top of onDestroy; see the checks in playQueue's resolve coroutine below. */
    @Volatile private var destroyed = false

    /**
     * Varispeed's switch as it stands (Unreleased.VARISPEED; false without the flag), for a Listen together
     * room, which plays the room's speed in the song's own key while it is on (TogetherSession.speed).
     */
    @Volatile var varispeedOn = false
        private set

    /** Whether this service has been torn down: anything asked of it then does nothing. See PlayerConnection.isAlive. */
    val isDestroyed: Boolean get() = destroyed

    /**
     * The save deInitQueue launched instead of waiting for, when it was reached from a swipe of
     * the mini player rather than teardown. initQueue joins this before it re-reads the saved
     * queues, or it would read the rows this save is still in the middle of writing. Written on
     * Main (deInitQueue) and read inside initQueue, which callers reach from IO (PlayerSettings,
     * a local scan) as well as Main: @Volatile so a write on one thread is visible to a read on
     * another.
     */
    @Volatile private var pendingQueueSave: kotlinx.coroutines.Job? = null

    /**
     * Held for the whole of initQueue. Two callers must never build boards at once, because each
     * QueueBoard clears the shared masterQueues it is handed: a second build would drop a queue
     * the first caller has just added and is about to set current. A caller that only needs a
     * board waits here for one in flight instead of repeating it.
     */
    private val initQueueMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Completed by the very first initQueue() of this instance, and unlike qbInit, never reset by
     * deInitQueue: a session request only needs to know that the saved queues have been read at
     * least once, not whether the board is initialised right now.
     */
    val queuesLoadedOnce = kotlinx.coroutines.CompletableDeferred<Unit>()

    @Inject
    @PlayerCache
    lateinit var playerCache: SimpleCache

    @Inject
    @DownloadCache
    lateinit var downloadCache: SimpleCache

    /**
     * The player everything talks to. With Unreleased.CASTING off it is [exoPlayer] itself, and
     * playback is exactly what it was before casting existed. With it on it is a [RoutedPlayer]
     * around [exoPlayer], which a cast sends to a [RemotePlayer] instead.
     */
    lateinit var player: Player

    /**
     * The phone's own player, for what only it has: the audio session and its effects, the output
     * format, audio focus, offload, skip silence and the volume the gain stages set. Those stay
     * with the phone's sound while casting, and must never reach a receiver.
     */
    lateinit var exoPlayer: ExoPlayer

    /** A listening room while one lasts (together/TogetherSession), null otherwise. */
    val together = MutableStateFlow<TogetherSession?>(null)

    /** A room this phone was in is on its way back with this service ([rejoinSavedRoom]): the sheet keeps showing it. */
    val togetherComing = MutableStateFlow(false)

    /** Who asks to listen together from the person's Discord profile (Unreleased.LISTEN_REQUESTS); null without it. */
    internal var listenRequests: ListenRequests? = null
        private set

    /**
     * A command the listener gives by hand comes in now: a seek, a skip or a list asked of the app's player (RoutedPlayer:
     * the screens, the notification, a headset, a car, a watch) or of the player the screens act on in the same tap
     * (PlayerConnection.loadQueueIfEmpty). A room this phone follows takes what the player does in this turn as the
     * listener's at once (TogetherSession.byHand). Main thread.
     */
    fun byHand() {
        together.value?.byHand()
    }

    /** The room this phone is in, kept so that it comes back: see [RoomMemory]. */
    private val roomMemory by lazy { RoomMemory(File(noBackupFilesDir, RoomMemory.FILE)) }

    /** Whose the songs are in the queues that rooms left behind (AfterRoom). */
    private val afterRoom by lazy { AfterRoom(File(noBackupFilesDir, AfterRoom.FILE)) }

    /**
     * Whether [songId] in the queue playing teaches this phone's recommendations: not one someone else put in, in a
     * listening room (WhoAdded) and in the queue it left once it is over (AfterRoom). Null when no room has a word on it.
     */
    private fun roomTeaches(songId: String): Boolean? =
        if (afterRoom.isTheirs(queueBoard.getCurrentQueue()?.id, songId)) false else together.value?.learnsFrom(songId)

    /** [room] is over, or stops here with the service, and its queue plays on: whose its songs are is kept for it. */
    private fun keepWhose(room: TogetherSession?) {
        val songs = room?.carriedSongs() ?: return
        afterRoom.over(queueBoard.getCurrentQueue()?.id ?: return, songs.theirs, songs.mine)
    }

    /**
     * Whether someone else put [songId] in the queue playing before the room that is on knew of it: in an earlier room with
     * that queue, or in this one before the app was ended in the middle of it (WhoAdded).
     */
    fun leftByRoom(songId: String): Boolean = afterRoom.isTheirs(queueBoard.getCurrentQueue()?.id, songId)

    /** The queue and the room's count of changes ([TogetherSession.songsChanged]) last kept, and last seen. */
    private var whoseKept: Pair<Long, Int>? = null
    private var whoseSeen: Pair<Long, Int>? = null

    /**
     * Whose [room]'s songs are, kept while it is on and not only as it ends. A process that ended in the middle of a room,
     * by a force-stop or an update, forgot it: the room came back, the host sent its whole queue as its own, and a guest's
     * songs in it taught the host's recommendations (found by a tester, 30 Nov 2026). Looked at every two seconds, and
     * written only when it changed and is the same twice in a row: never under the queue that was playing before while a
     * guest's phone loads the room's. Main thread, written off it.
     */
    fun keepRoomSongs(room: TogetherSession) {
        if (together.value !== room) return
        val now = (queueBoard.getCurrentQueue()?.id ?: return) to room.songsChanged
        if (now == whoseKept) return
        if (now != whoseSeen) {
            whoseSeen = now
            return
        }
        whoseKept = now
        val songs = room.carriedSongs()
        scope.launch(Dispatchers.IO) { afterRoom.over(now.first, songs.theirs, songs.mine) }
    }
    private var roomTouchedAt = 0L

    /**
     * A room that is on says so every few seconds: remembered as alive [at] that time, at most once a minute. A guest's
     * time is the last time it heard its host (HostAbsence.aliveAt), so a room the host has closed is not kept going by
     * the guest alone.
     */
    fun roomAlive(at: Long) {
        if (at - roomTouchedAt < 60_000L) return
        roomTouchedAt = at
        val room = together.value?.code ?: return
        // Off the main thread: a file read and written while the music plays. RoomMemory takes one at a time, and leaves
        // a room that is no longer the one kept alone.
        scope.launch(Dispatchers.IO) { roomMemory.touch(room, at) }
    }

    /** The phone with [key] is in control of the room [code] now: kept, so that the room comes back with it (RoomMemory). */
    fun roomLead(code: RoomCode, key: String) {
        scope.launch(Dispatchers.IO) { roomMemory.lead(code, key) }
    }

    /** This phone listens in the room [code] the [way] it does now: kept, so that the room comes back with it (RoomWay). */
    fun roomWay(code: RoomCode, way: RoomWay) {
        scope.launch(Dispatchers.IO) { roomMemory.way(code, way) }
    }

    /**
     * This phone hosts the room [code] now: its host handed it on as it left (together/RoomHandOn). Kept so, so that it
     * comes back to it as its host, with the key it had there (RoomMemory.hosted).
     */
    fun roomHosted(code: RoomCode) {
        scope.launch(Dispatchers.IO) { roomMemory.hosted(code) }
    }

    /**
     * This phone, the host of the room [code], is leaving it and hands it on (together/RoomHandOn): forgotten now, so that
     * a service that stops before the next host answers never brings this phone back as a second host of it.
     */
    fun roomLeaving(code: RoomCode) {
        if (together.value?.code == code) roomMemory.forget()
    }

    /** The lock of the room [code] is [lock] now (RoomLock), the owner's or as a guest heard it: kept, so that the room comes back with it. */
    fun roomLock(code: RoomCode, lock: RoomLock) {
        scope.launch(Dispatchers.IO) { roomMemory.lock(code, lock) }
    }

    /**
     * Opens a room, hosting or following, in place of any already open. Main thread. Null on a service that has
     * stopped: a room made there is held by nothing and stopped by nothing (onDestroy has run), and went on saying it
     * was the host to a screen that was no longer there. The app keeps the stopped service for a moment after it comes
     * back from another app (PlayerConnection.isAlive), and a tap on Start in that moment made one (15 Nov 2026).
     *
     * [identity] is the key a room that comes back signs with, the same as before (RoomMemory). [hostHeardAt] is, for a
     * guest's room that comes back, when it last heard the host: kept as the room's time, and the host's absence counted
     * from it. [lead] is who was in control as this phone last knew it, for a room that comes back. [way] is how this phone
     * listened in it, for a room that comes back or moves to a new code (RoomWay). [roomLock] is the room's lock as a room
     * that moves or comes back had it (RoomLock), kept with the owner's room.
     */
    fun startTogether(
        code: RoomCode,
        owner: Boolean,
        relays: List<String>,
        name: String,
        moving: Boolean = false,
        identity: ByteArray? = null,
        hostHeardAt: Long? = null,
        lead: String? = null,
        /** Whose each song was in the room this one carries on from under a new code (moveTogether). */
        carried: WhoAdded.Carried? = null,
        way: RoomWay? = null,
        roomLock: RoomLock? = null,
    ): TogetherSession? {
        if (destroyed) {
            Log.w(TAG, "No room is made on a service that has stopped")
            return null
        }
        // Already in this very room (an invite to it opened again): it stays as it is, not joined a second time.
        together.value?.takeIf { it.code == code }?.let { return it }
        // Another room in its place: the one it replaces ends, and an owner's says so. Not when the room carries on under
        // a new code (moveTogether): its people have moved with it.
        if (!moving) keepWhose(together.value)
        together.value?.let { if (moving) it.stop() else it.closeNow() }
        val lock = roomLock ?: RoomLock()
        val session = if (identity != null) TogetherSession(
            this, code, owner, relays, name, identity, hostHeardAt = hostHeardAt ?: 0L, lead = lead, carried = carried, way = way,
            roomLock = lock,
        )
        else TogetherSession(this, code, owner, relays, name, hostHeardAt = hostHeardAt ?: 0L, carried = carried, way = way, roomLock = lock)
        together.value = session
        // Another room counts its changes from the start again.
        whoseKept = null
        whoseSeen = null
        session.start()
        // Not now for a guest's room that comes back: saved as now, a room its host had closed was kept six more hours
        // by every start.
        roomTouchedAt = hostHeardAt ?: System.currentTimeMillis()
        roomMemory.save(code, owner, session.identityHex, roomTouchedAt, lead, session.way())
        // A room that is locked, or has old codes to answer at, is kept with them (RoomLock): written only then.
        if (Unreleased.ROOM_LOCK && lock.line() != null) roomMemory.lock(code, lock)
        return session
    }

    /**
     * The room carries on under [code], each phone as it was: what its owner does after sending someone out or locking
     * the room. With Unreleased.ROOM_LOCK each phone keeps its key, so that a locked room's owner knows its own people
     * (RoomLock), and the room's lock goes with it; a guest that was in the room is in the new one at once, and is not
     * told it is joining.
     */
    fun moveTogether(code: RoomCode) {
        val room = together.value ?: return
        // The songs others put in stay theirs under the new code (WhoAdded). And this phone listens as it did: paused
        // here, or on its own way (RoomWay); a new session followed and played.
        if (!Unreleased.ROOM_LOCK) {
            // Everyone has a new key there.
            startTogether(code, room.owner, room.relays, room.name, moving = true, carried = room.carriedSongs(), way = room.way())
            return
        }
        // With locks every phone keeps its key through the move (RoomLock), so that a locked room's owner knows its own
        // people at the new code, and a guest that was in the room is in it at once there.
        startTogether(
            code, room.owner, room.relays, room.name, moving = true,
            identity = room.identityHex.hexToBytes(),
            hostHeardAt = if (!room.owner && room.inRoom) System.currentTimeMillis() else null,
            carried = room.carriedSongs(), way = room.way(),
            roomLock = room.roomLock,
        )
    }

    /** The room is over, by the person's own hand or because it was closed: it is forgotten, and does not come back. */
    fun stopTogether() {
        // A room that ends while this phone is muted pauses it, rather than playing the room's song aloud by itself (the
        // host closed the room, this phone was sent out, the host is gone, the room failed: review of 27 Nov 2026).
        val wasMuted = roomMuted.value
        keepWhose(together.value)
        together.value?.stop()
        together.value = null
        if (wasMuted) player.pause()
        roomMuted.value = false
        roomMemory.forget()
    }

    /** The room stops here with the service and is remembered: the next service joins it again (rejoinSavedRoom). */
    private fun pauseTogether() {
        // How this phone listened, kept on the spot, so that the room comes back so (RoomWay): the room's own next look,
        // which keeps it as it changes, never comes for a service that ends. A pause just made (a swipe away) is in it.
        together.value?.let { roomMemory.way(it.code, it.way()) }
        // The room that comes back knows none of its songs at first, and the host's own never again.
        keepWhose(together.value)
        together.value?.stop()
        together.value = null
    }

    /**
     * The room this phone was in comes back with the service: joined again in the same role, the host as the same owner
     * and a guest as a guest, with nothing asked. Whatever the app gets, the same service, a new one, or a new process
     * after Android ended the app, finds it here. Not for a room forgotten, or last alive more than six hours ago.
     */
    private fun rejoinSavedRoom() {
        if (!togetherAvailable) return
        val saved = roomMemory.load(System.currentTimeMillis()) ?: return
        val code = RoomCode.parse(saved.code) ?: return
        togetherComing.value = true
        scope.launch {
            try {
                val relays = togetherRelays(this@MusicService)
                val name = togetherName(this@MusicService)
                if (together.value != null || destroyed) return@launch
                Log.i(TAG, "A room this phone was in comes back, as ${if (saved.owner) "its host" else "a guest"}")
                startTogether(
                    code, saved.owner, relays, name,
                    identity = saved.identity.hexToBytes(),
                    // A guest goes on from the last time it heard the host, not from now.
                    hostHeardAt = saved.aliveAt.takeIf { !saved.owner },
                    // Control where it was: a host's restart no longer takes it from the guest who has it.
                    lead = saved.lead,
                    // Paused here or on its own way as it was, and paused here unless it was with the room and playing:
                    // nothing plays aloud by itself as the app opens again (RoomWay).
                    way = RoomWay.afterRestart(saved.way),
                    // A locked room comes back locked, with its own people and its old codes (RoomLock).
                    roomLock = saved.lock,
                )
            } finally {
                togetherComing.value = false
            }
        }
    }

    private var routedPlayer: RoutedPlayer? = null

    /**
     * The player this service and the queue board drive and read themselves: [exoPlayer], or the
     * remote player while casting. Never the routed [player]. It learns what happened inside the
     * player it forwards to only once that player has called all its listeners, and most of this
     * service runs inside those very calls, where the routed player would still describe the song
     * before: the queue position saved on a song change would be the previous song's. With
     * Unreleased.CASTING off this is [player] itself.
     */
    val activePlayer: Player get() = routedPlayer?.target ?: exoPlayer
    private lateinit var mediaSession: MediaLibrarySession

    /** The session as the system knows it: what the car is handed to draw its own player from. */
    val platformToken: android.media.session.MediaSession.Token get() = mediaSession.platformToken

    /** Whether a car is showing the player: its row of buttons is then laid out for a driver. */
    private var inCar = false

    /**
     * Whether Android Auto or a car's own system is connected, in every build: a car plays only the app that holds audio
     * focus, so while one is the player takes it, whatever Let other apps play at the same time says ([applyAudioFocus]).
     */
    private var carConnected = false

    /** Let other apps play at the same time (ShareAudioFocusKey), as last read. */
    private var sharesFocus = false
    private val carType by lazy { androidx.car.app.connection.CarConnection(this).type }
    private val carWatch = androidx.lifecycle.Observer<Int> { type ->
        val now = type != androidx.car.app.connection.CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        if (now != carConnected) {
            carConnected = now
            if (::exoPlayer.isInitialized) applyAudioFocus()
        }
        // The driver's row of buttons is the held-back car rework's alone.
        val shown = Unreleased.AUTO_REWORK && now
        if (shown != inCar) {
            inCar = shown
            if (::mediaSession.isInitialized) updateNotification()
        }
    }

    /**
     * Audio focus as Let other apps play at the same time asks ([sharesFocus]), except while a car is connected: Android
     * Auto sends the car only the sound of the app holding focus, and with the setting on a 0.13.5 user's car stayed silent
     * while the phone said it played (mail of 13 Dec 2026). Shown on the desktop head unit: without focus the car never got
     * an audio stream, with it the head unit's "Audio start". The same attributes, so only the flag flips: no gap.
     */
    private fun applyAudioFocus() {
        exoPlayer.setAudioAttributes(musicAudioAttributes, !sharesFocus || carConnected)
    }

    // Player components
    @Inject
    lateinit var syncUtils: SyncUtils

    @Inject
    lateinit var scrobbler: Scrobbler

    @Inject
    lateinit var lastFmSimilar: LastFmSimilar

    /** In Last.fm's place for similar songs with Unreleased.LB_SIMILAR, asked where lastFmSimilar was. */
    @Inject
    lateinit var listenBrainzSimilar: ListenBrainzSimilar

    /** What plays, on the person's Discord profile (Unreleased.DISCORD_PRESENCE): made only with the flag on. */
    @Inject
    lateinit var discordPresence: dagger.Lazy<DiscordPresence>

    lateinit var connectivityObserver: NetworkConnectivityObserver
    val waitingForNetworkConnection = MutableStateFlow(false)
    private var networkRetryJob: Job? = null
    private var networkRetryAttempt = 0

    /**
     * Settings the transition path asks about, held rather than fetched.
     *
     * `dataStore.get` was `runBlocking(Dispatchers.IO) { data.first() }` until reads came from
     * memory (SettingsSnapshot), so every one of these was parking the player's thread for a
     * dispatch, a flow collection and a dispatch back. Three of them ran on the application
     * looper on every single song change, which is what made spamming next or previous feel
     * heavy: each press paid for all three again, one after another, and the presses queued up
     * behind each other. They are all settings that change about once a year, so they are read
     * once at start and kept current by the observers in onCreate.
     */
    /**
     * The app stopped the music because a song failed, rather than the listener stopping it.
     *
     * The two look identical to the player, both being playWhenReady false, and they are not the
     * same thing at all: someone who paused wants it paused, and someone whose song would not load
     * wants the next one to play the moment they reach for the skip button.
     */
    @Volatile private var stoppedByError = false

    /**
     * The song the music stopped on, while [stoppedByError]. Asked for again then, by Retry on
     * the player's error, Play in the app or on the notification, it is the listener asking, and
     * YouTube is asked even for a song set aside as gone (StandIns). Skipping onto a song, or a
     * radio reaching it, clears the stop first and leaves what was set aside as it is.
     */
    @Volatile private var stoppedOn: String? = null

    /**
     * The songs somebody started a play of: the player's next fetch of each asks YouTube once, even
     * for a song set aside as gone (StandIns). See [AskedFor].
     */
    private val askedSongs = AskedFor()

    /** Somebody started a play of [songId]: the song a room moves to, Retry, a tap in the queue. See [AskedFor]. */
    fun askedFor(songId: String) = askedSongs.asked(songId)

    /** Where each streamed song is fetched from, until the player fails on it: see [StreamAddresses]. */
    private val streamAddresses = StreamAddresses()

    /**
     * The player's own resolver, one for the service. The next song SABR reads ahead is resolved
     * through it ([sabrAhead]), so that the player finds the song's address there when it gets to
     * it, with or without a network: its formats are kept in it, beside the addresses.
     *
     * A lyrics clip and the transition editor resolve through it too, on calls of their own: with
     * one of their own they knew no format for the song playing, so they fetched it again, and the
     * address and format row they kept could be another route's or another encoding's than the one
     * the player was streaming, which a reopen partway into the song then read on from. With
     * AutoMix in the build, one song is fetched once at a time: see SongResolver.fetches.
     */
    private val playerResolver: SongResolver by lazy {
        SongResolver(streamAddresses).also { if (Unreleased.AUTOMIX) it.fetches = OneFetchAtATime() }
    }

    /**
     * Which songs SABR reads ahead: the one playing and the next one, told on every change of
     * song or queue (onEvents). Not with Data Saver on, and not while casting: the cast server
     * resolves with addresses of its own, and nothing would let go of what it read ahead. See
     * SabrAhead.
     */
    private val sabrAhead = SabrAhead(
        // Its resolves block for as long as a walk takes: on threads of their own, not offloadScope's four.
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        allowed = { Unreleased.SABR_AHEAD && !isCasting && !dataSaverOn() },
        resolve = { id -> resolveAhead(id) },
        cachedUpTo = { id -> playerCache.getCachedLength(id, 0, Long.MAX_VALUE).coerceAtLeast(0) },
        log = { Log.i(TAG, it) },
    )

    // Keeping the music going on its own: see Recovery, SongRoutes and StallWatch.
    private val songRoutes = SongRoutes()
    private val loadFailures = Recovery.LoadFailures()
    private val recoveryBudget = Recovery.Budget()

    /** When the network in use last changed, elapsed time: a refusal just after is the new address's. */
    @Volatile private var lastNetworkChangeAt = 0L

    /** Route changes made while the buffer still plays: see [changeRoute]. */
    private val routeChanges = Recovery.Budget()

    /**
     * An address played before its check answered, and refused when the answer came: the
     * player's next open of the song asks afresh, and the route is asked last for it. Only when
     * that address is still the one kept: the song may have moved to a route that plays. See
     * StreamCheck.playsUnchecked.
     */
    private val lateRefusal: (String, String, String) -> Unit = { id, client, address ->
        if (streamAddresses.refused(id, address)) songRoutes.mark(id, client, SystemClock.elapsedRealtime())
        castResolver?.forgetRefused(id, address)
    }

    /** The cast server's resolver, while one was made: a late refusal reaches its addresses too. */
    @Volatile private var castResolver: SongResolver? = null

    /** The song the stall watch gave up, and when: the player's own error on it afterwards is the same fault, already told. */
    private var stallGaveUp: Pair<String, Long>? = null
    private val stallWatch = StallWatch()
    private val stallHandler by lazy { Handler(Looper.getMainLooper()) }
    private var stallWatching = false
    private val stallTick = object : Runnable {
        override fun run() {
            if (!stallWatching) return
            watchStall()
            if (stallWatching) stallHandler.postDelayed(this, 1_000L)
        }
    }
    private var quietRetryJob: Job? = null

    /** Songs whose "cached part stale" has had its one quiet retry. */
    private val staleCopyRetried = HashSet<String>()

    /** Throws out a cached copy of a song that cannot be read: see [BadCachedCopy]. */
    private val badCachedCopy = BadCachedCopy(
        isCached = { id -> runCatching { playerCache.getCachedSpans(id).isNotEmpty() }.getOrDefault(false) },
        online = { isNetworkConnected.value },
        drop = { id ->
            Log.w(TAG, "PLAYING: the cached copy of $id could not be read, it is thrown out and the song read whole")
            runCatching { playerCache.removeResource(id) }.onFailure { Log.w(TAG, "Could not drop the cached copy of $id", it) }
        },
    )

    /**
     * Asks YouTube for a song's stream, and for the same recording under another id when the
     * song's own is gone: see [StandIns]. The song as the queue has it, or as its own row and its
     * artists say when it is not in the queue; where the queue has it without a length the row's
     * is taken, since without one nothing can pass as the same recording. A database that does
     * not answer leaves nothing to search for, and the song fails as it would have.
     */
    private val standIns by lazy {
        StandIns(
            resolve = { id ->
                // A song the developer set aside to be called gone again, debug builds only: see FaultInjection.setAside.
                if (FaultInjection.goneAgain(id)) Result.failure(YTPlayerUtils.SongUnavailable("This video is not available (fault injection)", byTheAccountToo = true))
                else YTPlayerUtils.playerResponseForPlayback(id, audioQuality = audioQualityNow(), connectivityManager = connectivityManager)
            },
            wanted = { id ->
                queueBoard.getCurrentQueue()?.findSong(id)?.let { queued ->
                    StandIn.Wanted(
                        queued.title,
                        queued.artists.map { it.name },
                        queued.duration.takeIf { it > 0 } ?: database.readOrNull { songRow(id) }?.duration?.takeIf { it > 0 },
                        album = queued.album?.title,
                    )
                } ?: database.readOrNull { songRow(id) }?.let { row ->
                    StandIn.Wanted(
                        row.title,
                        database.readOrNull { artistNamesOf(id) }.orEmpty(),
                        row.duration.takeIf { it > 0 },
                    )
                }
            },
            search = { query ->
                YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrThrow().items.filterIsInstance<SongItem>()
            },
            // Set aside as gone from YouTube, as the Exclusions page lists it: read each time, so
            // that a Lift there counts at the next tap. A database that does not answer sets
            // nothing aside, and the song is asked for as any other.
            setAside = { id ->
                val now = System.currentTimeMillis()
                database.readOrNull { exclusion(ExclusionsViewModel.KIND_SONG, id) }
                    ?.let { it.reason == ExclusionsViewModel.REASON_GONE && (it.expiresAt == null || it.expiresAt > now) } == true
            },
        ).also {
            it.onGone = goneSongs::gone
            it.onPlays = goneSongs::plays
            it.onDoubted = goneSongs::doubted
        }
    }

    /**
     * The songs no copy of which plays, for the recommendation rows to leave out: see [GoneSongs].
     * Only a song the library has a row for, since the Exclusions page names it by its title, and
     * only where nothing in force already keeps it out: a ban or a rest stays as it is, and a row
     * that has lapsed, this kind or another, gives way. Every write is caught: an exception on
     * the database's own threads ends the app.
     */
    private val goneSongs = GoneSongs(
        load = { at -> database.readOrNull { goneSongIds(at) } },
        mark = { id, at ->
            database.query {
                runCatching {
                    val title = songRow(id)?.title
                    val there = exclusion(ExclusionsViewModel.KIND_SONG, id)
                    val inForce = there != null && (there.expiresAt == null || there.expiresAt > at)
                    if (title != null && !inForce) {
                        insertExclusion(
                            RecommendationExclusion(
                                kind = ExclusionsViewModel.KIND_SONG, targetId = id, label = title,
                                reason = ExclusionsViewModel.REASON_GONE, createdAt = at, expiresAt = at + ExclusionsViewModel.GONE_MS,
                            )
                        )
                    }
                }.onFailure { Log.w(TAG, "Could not note a song as gone from YouTube", it) }
            }
        },
        lift = { ids ->
            database.query {
                runCatching { deleteGone(ids) }.onFailure { Log.w(TAG, "Could not take a song off the gone list", it) }
            }
        },
    )

    @Volatile private var listenHistoryPaused = false

    /** Keep rooms in my history (CountRoomPlaysKey): off, a play in a listening room is kept nowhere. */
    @Volatile private var countRoomPlays = true

    /** When a listening room last moved this phone to another song (roomMoves), by SystemClock.elapsedRealtime; 0: never. */
    @Volatile private var roomMovedAt = 0L

    /**
     * The room is about to move this phone to the song at [toIndex] (TogetherSession, following the room): the song it
     * leaves is not this phone's skip (RoomMoves). Main thread.
     */
    fun roomMoves(toIndex: Int) {
        if (toIndex != activePlayer.currentMediaItemIndex) roomMovedAt = SystemClock.elapsedRealtime()
    }
    /** Similar songs come from Both or Last.fm only, so a song played is asked about on Last.fm too. */
    @Volatile private var asksLastFm = false
    @Volatile private var autoLoadMore = true
    @Volatile private var adaptiveQueueMode = AdaptiveQueueMode.AUTOPLAY_ONLY

    /**
     * True while the queue sheet is on screen, set by the UI.
     *
     * Nothing moves while somebody is looking at it. A list that rearranges under the finger is
     * worse than a list with a few wrong songs further down, and the whole feature is only
     * acceptable because it happens out of sight.
     *
     * The pass that was turned away while it was open is asked for again the moment it closes,
     * which includes the screen going off over it (computeQueueSheetOpen): a sheet left open
     * when the phone was locked used to keep every pass away for the rest of the evening.
     */
    @Volatile var queueSheetOpen = false
        set(value) {
            val closed = field && !value
            field = value
            if (closed) scope.launch { askAgainAfterSheet() }
            // Smart Shuffle's pass held back while it was open, the same way.
            if (closed && Unreleased.SMART_SHUFFLE) scope.launch { smartAgainAfterSheet() }
        }

    /**
     * Whether the queue's far end is being chosen rather than fixed, for the queue view to say so.
     *
     * The thing this fixes is not a bug in the planning, which has been working: it dropped
     * eighteen of forty six upcoming songs in one pass and the list still looked like forty six
     * songs anyone could scroll. A queue that quietly rewrites itself while presenting as a
     * fixed list is worse than one that does not rewrite itself at all, because the listener is
     * reading something that is not true.
     */
    val adaptiveTailActive = MutableStateFlow(false)

    /** Bumped whenever the tail is replanned, so the queue view can redraw its summary. */
    val hiddenTailChanged = MutableStateFlow(0)

    /** What has played in the current queue, in the order it was heard. See [AdaptiveQueue.Heard]. */
    private val heard = AdaptiveQueue.Heard()

    /**
     * The queues kept to songs never heard, a Discover pick's (NeverHeardQueue), by id with the set
     * of songs known each was started with. The ids are kept in the settings for a restart; the
     * sets are read again from the database then, the first time a restored queue needs one.
     */
    private val neverHeardQueues = NeverHeardQueues { ids ->
        scope.launch { dataStore.edit { it[NeverHeardQueuesKey] = ids.mapTo(HashSet()) { id -> id.toString() } } }
    }

    /** Every song the listener knows, read from the database once (EngineLoader.known): nothing when the read fails. */
    private suspend fun knownSongsNow(): HeardSet = withContext(Dispatchers.IO) {
        runCatching { EngineLoader.known(database) }.onFailure { Log.w(TAG, "Discover queue: could not read the songs known", it) }.getOrDefault(HeardSet.EMPTY)
    }

    /** Whether this process has read what the last one saved of the radios (AdaptiveMemory). */
    private var adaptiveMemoryRead = false

    /** The write of AdaptiveMemory waiting out its two seconds, so a burst of skips writes once. Main thread. */
    private var adaptiveMemoryWrite: Job? = null

    /** One write of the file at a time, in the order they were asked for. */
    private val adaptiveMemoryDispatcher = Dispatchers.IO.limitedParallelism(1)

    /**
     * The songs that have been current in the current queue, for the queue view: everything up to
     * the furthest of them stays on show, however far back the listener went.
     */
    val reachedInQueue = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The songs the listener put into the current queue's run by hand (Play next, Add to queue) or
     * moved there, for the queue view: in a radio they play before the radio's own (AddToQueue),
     * and they are shown with the songs ahead rather than folded away with the radio's.
     */
    val byHandInQueue = MutableStateFlow<Set<String>>(emptySet())

    /** Whether the song that just started was reached by going back. Set in noteTransition. */
    private var transitionWentBack = false

    /**
     * Whether the song that just started was chosen, a tap in the queue sheet: the song left for it
     * was not skipped, it was set aside. Set in noteTransition.
     */
    private var transitionChosen = false

    /**
     * How far into it each play had really got when it was left: where it started plus what was
     * heard, so a song scrubbed to its end and then left is not read as heard (AdaptiveQueue.leave).
     */
    private val lastKnownHeard = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Bumped when songs go into a queue while the player holds nothing, which is how Play next and
     * Add to queue work before play after a restart. The artwork strip and the queue sheet read
     * that queue from the queue board then, and nothing the player reports tells them it changed.
     */
    val unloadedQueueChanged = MutableStateFlow(0)
    @Volatile private var contextChip = 0
    @Volatile var persistentQueue = true
        private set
    /** The two buttons picked for the phone's media controls. Read and written on the main thread. */
    private var mediaControlButtons = MediaControlButtons.DEFAULT
    /** The notification's row as the listener laid it out, or null for the two picked. Read and written on the main thread. */
    private var notificationLayout: NotificationLayout? = null
    private val isNetworkConnected = MutableStateFlow(true)

    lateinit var sleepTimer: SleepTimer

    /** Whether music is playing, which is all the sleep timer on a schedule waits on. */
    private val playingNow = MutableStateFlow(false)

    /** Counts the song changes: the schedule looks again at each one, see lookAtSleepSchedule. */
    private val songChanges = MutableStateFlow(0)

    /** The day the schedule last served (ScheduledSleep.Look.night). Read and written on the main thread. */
    private var sleepScheduleServed: LocalDate? = null

    /** Fade between tracks. Off unless asked for; one more factor in the volume combine. */
    private lateinit var transitionFade: TransitionFade

    /**
     * AutoMix's stage, the last of the audio chain, and what decides for it. Made only with
     * Unreleased.AUTOMIX on: with it off neither exists, and the chain, the sink and the volume are
     * built as they always were. With it on and the setting off the stage stays out of the chain.
     */
    private val automixStage: AutomixAudioProcessor? = if (Unreleased.AUTOMIX) AutomixAudioProcessor() else null

    /** The player's load control, which a change held far from the end may ask to load on: with AutoMix in the build only. */
    private var automixLoadControl: AutomixLoadControl? = null
    private var automix: AutomixController? = null

    /** Whether normalisation is on, for AutoMix to work out the next song's level off the main thread. */
    @Volatile private var automixNormalizeAudio = true

    /** The song whose stored loudness [normalizeFactor] was last worked out from, null when it had none. Main thread. */
    private var automixNormalizeId: String? = null

    /** Debug builds only: the style every AutoMix change is asked to take, from the developer options. */
    @Volatile private var automixForcedStyle: Style? = null

    /**
     * Mix (Unreleased.AUTOMIX_EDITOR): the library playlist the queue playing was started from,
     * whose Mix switch decides whether AutoMix mixes it; null for any other queue, and always
     * without the flag. See [refreshMix].
     */
    val mixPlaylistId = MutableStateFlow<String?>(null)

    /** Which playlist each queue was started from, as kept in the settings (QueueLinks). Main thread. */
    private var mixQueueLinks: Set<String> = emptySet()

    /** What the change after the song playing has come to, for the queue's line. Null without AutoMix. */
    val mixDecided get() = automix?.decided

    private val sleepTimerNotification by lazy { SleepTimerNotification(this) }

    /** Wake up to music ([WakeUp], Unreleased.WAKE_UP): the fade-in of its music, and the watch on its start. */
    private val wakeFade = WakeFade()
    private var wakeUpWatch: Job? = null

    /**
     * Measures the music for the player's living background, on its way into the audio output. It
     * looks at nothing unless that background is on screen (LevelTap.wanted).
     */
    val levelTap = LevelTap(timelineGrowsTo = if (Unreleased.AUTOMIX) LevelTimeline.AHEAD_CAPACITY else LevelTimeline.CAPACITY)

    /**
     * Applies gain on the PCM stream, which is the only way to exceed unity: player.volume is
     * clamped to [0,1]. Shared by both sink builders below so there is one instance whichever
     * decoder path is in use.
     */
    val gainProcessor = GainAudioProcessor()

    /** The equalizer in the app: untouched audio unless Unreleased.EQUALIZER is on and its curve is not flat. */
    val equalizerProcessor = EqualizerAudioProcessor()

    // Player vars
    val currentMediaMetadata = MutableStateFlow<MediaMetadata?>(null)

    // Off the main thread as before, but ended with the service. On offloadScope a Lazily shared
    // flow never stopped, so every destroyed instance stayed subscribed to the song table through
    // the database, which holds on to its observers, and ran its query again on every write.
    private val currentSong = currentMediaMetadata.flatMapLatest { mediaMetadata ->
        database.song(mediaMetadata?.id)
    }.stateIn(scope + playerCoroutine, SharingStarted.Lazily, null)

    /**
     * Format row for the current song, paired with the song's id and whether it is a local file.
     *
     * Paired inside the flatMapLatest rather than combined downstream on purpose. This flow is
     * derived from currentMediaMetadata, so adding the metadata as a separate combine input would
     * emit the new song's flag against the previous song's format for one round, and apply the
     * wrong gain for the opening moments of every single track change. The id rides along for the
     * same reason: a song with no row yet has no id in its row, and the observer has to know which
     * song a row is for (levelAtSongStart).
     */
    private val currentFormat = currentMediaMetadata.flatMapLatest { mediaMetadata ->
        database.format(mediaMetadata?.id).map { format ->
            PlayingFormat(mediaMetadata?.id, format, mediaMetadata?.isLocal == true)
        }
    }

    /** What [currentFormat] gives: the song's id, its format row (null before it has one), and whether it is a local file. */
    private data class PlayingFormat(val id: String?, val format: FormatEntity?, val isLocal: Boolean)

    private val normalizeFactor = MutableStateFlow(1f)

    /** The volume levelling applied to the song playing, as a linear factor: what the Signal path sheet shows. */
    val loudnessFactor: StateFlow<Float> get() = normalizeFactor

    /** Whether normalisation is on, for the raw audio cast from the phone, which reads it from its own threads. */
    @Volatile private var castNormalizeAudio = true

    /**
     * Whether normalisation is on, for a song's start: read at construction, so the first song
     * already knows it, then kept by the format row's observer in onCreate. Main thread.
     */
    private var normalizeAudioOn = dataStore.get(AudioNormalizationKey, true)

    /** The stored loudness of the songs about to play and just played, for a song's start: see [levelAtSongStart]. */
    private val knownLoudness = KnownLoudness()

    /** The song [normalizeFactor] was last set for, and whether normalisation was on then: see LoudnessRamp.ramps. Main thread. */
    private var leveledId: String? = null
    private var leveledWith: Boolean? = null

    /** The ramp the level is on, to a loudness that came once the song was heard, and where it goes: see [levelTo]. Main thread. */
    private var levelRamp: Job? = null
    private var levelRampTo = 1f

    private val audioDecoder = dataStore.get(AudioDecoderKey, DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)

    /**
     * 32 bit float through the processor chain. Off for now, whatever the stored setting says.
     *
     * media3 1.8.0 cannot do it. With float output on, DefaultAudioSink.configure builds the
     * pipeline from trimming, channel mapping and the float conversion and jumps past
     * audioProcessorChain.getAudioProcessors() (checked in the 1.8.0 bytecode, 25 Sep), and it
     * stops applying speed and pitch through processors as well. So the switch did the opposite of
     * its name: volume normalisation, spatial audio, the upmix, skip silence and tempo all stopped,
     * for every song whose decoder took the float request. The media3 sources in `media/` keep the
     * chain on float output, so this can come back with a media3 that does. The row is hidden in
     * PlayerSettings until then, and the key is kept so nothing has to be migrated.
     */
    private val highPrecisionAudio = false

    /**
     * Stereo to 5.1, so the platform spatialiser has something it will act on. Off by default.
     *
     * One instance, held here, because the switch has to reach the chain that is already running.
     */
    val spatialUpmixProcessor = StereoUpmixAudioProcessor()

    /**
     * Stereo rendered as two loudspeakers in front of the listener. Off by default.
     *
     * Held for the same reason as [spatialUpmixProcessor], and mutually exclusive with it: one
     * hands six channels to the phone, the other hands back the two it was given, and doing both
     * would mean spatialising an already spatialised signal.
     */
    val binauralProcessor = BinauralAudioProcessor()

    /**
     * Head tracking, where the phone is willing to publish a tracker at all.
     *
     * Lazy because it touches SensorManager, and created whether or not anything is available:
     * asking it to start is how you find out, and the answer changes when headphones connect.
     */
    val headTracking: HeadTracking by lazy {
        HeadTracking(this, binauralProcessor, Handler(Looper.getMainLooper())).apply {
            onCalibrated = { radiansPerSecond ->
                lastingScope.launch {
                    dataStore.edit { prefs ->
                        prefs[HeadTrackingDriftKey] = Math.toDegrees(radiansPerSecond.toDouble()).toFloat()
                    }
                }
            }
        }
    }

    /**
     * Whether the listener asked for head tracking, independent of whether it is possible. Read
     * at construction, so the first song's output is set up knowing it, then kept by the observer
     * in onCreate. Volatile: the output's buffer asks it on the player's thread.
     */
    @Volatile
    private var headTrackingWanted = dataStore.get(HeadTrackingKey, false)

    /**
     * Measure how long it takes a rendered sample to reach the ear, and tell the head tracking.
     *
     * The renderer counts what it has put out; the player reports where the audio device says it
     * actually is. The difference is everything in between: the sink's buffer, the Bluetooth
     * encoder, the link and the headphones. That total is what the prediction has to cover, and
     * it is not a number an app can assume, because it depends on a codec negotiation that
     * happens at connection time and varies by a factor of three.
     *
     * Smoothed hard and clamped to what is physically plausible, because the player's position
     * jumps around a seek and the frame count restarts with it.
     */
    private fun measureOutputLatency() {
        val processed = binauralProcessor.framesProcessed
        if (processed <= 0L) return
        val rate = exoPlayer.audioFormat?.sampleRate ?: return
        if (rate <= 0) return
        val speed = exoPlayer.playbackParameters.speed.takeIf { it > 0.01f } ?: 1f
        val renderedMs = processed * 1000.0 / rate / speed
        val heardMs = exoPlayer.currentPosition - (currentTrackStartMs ?: return)
        val latency = ((renderedMs - heardMs) / 1000.0).toFloat()
        if (latency < MIN_PLAUSIBLE_LATENCY || latency > MAX_PLAUSIBLE_LATENCY) return
        val now = headTracking.lookaheadSeconds
        headTracking.lookaheadSeconds = now + (latency - now) * LATENCY_SMOOTHING
        if (BuildConfig.DEV_BUILD) {
            Log.d(TAG, "output latency ${(latency * 1000).toInt()} ms, using ${(headTracking.lookaheadSeconds * 1000).toInt()} ms")
        }
    }

    /** Media position where the current render run began, so the two clocks share an origin. */
    private var currentTrackStartMs: Long? = null

    /**
     * Whether to trade buffer headroom for latency, asked each time the output is set up for a
     * stream (OutputBufferSize).
     *
     * media3 floors its PCM buffer at 250 ms, so a quarter of a second of already rendered audio
     * sits in front of the DAC before Bluetooth adds its own 150 to 250. That is inaudible for
     * ordinary playback and is most of the perceived lag once the soundstage is supposed to follow
     * a head turn, which is the only case this shortens it for: the switch on, Spatial audio on
     * Headphones and a tracker connected. Underruns are the cost, and with the player's thread
     * waking at half of what the output holds, wake-ups, so it is not done for anyone else. It
     * used to follow the switch alone, read once when the service started.
     */
    private val outputBufferSize = OutputBufferSize(DEFAULT_BUFFER_US, LOW_LATENCY_BUFFER_US) {
        OutputBufferSize.wantShort(headTrackingWanted, binauralProcessor.enabled) { headTracking.isAvailable }
    }
    private val isGaplessOffloadAllowed = dataStore.get(AudioGaplessOffloadKey, false)
    // Up to the bar's own ceiling: capped at 1 here, a boost past 100% was lost at every start.
    val playerVolume = MutableStateFlow(dataStore.get(PlayerVolumeKey, 1f).coerceIn(0f, MAX_PLAYER_VOLUME))

    /**
     * A guest who listens in a room muted its phone (TogetherSession.toggleMute, his word of 26 Nov 2026): the player plays
     * on in step with the room, its volume 0, so unmuting is where the room is. Off as the room is left (stopTogether).
     */
    val roomMuted = MutableStateFlow(false)

    /**
     * Battery use as it stands (BatteryUse), kept by its observer in onCreate. Read at
     * construction, as the head tracking switch is, so the first song is set up knowing it. A flow
     * for the volume, which Saver holds at 100%; the radios and the stream's resolver read its value
     * from their own threads.
     */
    private val batteryModeNow = MutableStateFlow(dataStore.current.batteryMode(PhoneBatterySaver.on.value))
    private val batteryMode: BatteryMode get() = batteryModeNow.value

    /**
     * The in-app volume as it is heard: the one chosen, held at 100% in Saver (BatteryUse.volume).
     * The player's gain line and Mix's stage read this one, so that a blend scales each song as
     * the player would.
     */
    private val heardVolume: Float get() = if (roomMuted.value) 0f else BatteryUse.volume(playerVolume.value, batteryMode)

    /**
     * Battery use in force from these settings and the phone's battery saver, which runs the app as
     * Saver while the switch under Battery use lets it (BatteryUse.modeOf). Each observer below
     * reads it beside its own setting, from the same settings, and again when the phone's saver changes.
     */
    private fun Preferences.batteryMode(phoneSaver: Boolean): BatteryMode =
        BatteryUse.modeOf(this[BatteryModeKey], this[FollowPhoneSaverKey], phoneSaver)

    /** The developer's Enable offload, as last read: offload in every mode while it is on. Main thread. */
    private var offloadSwitch = dataStore.get(AudioOffloadKey, false)

    /**
     * Quieter the further the listener gets from the phone. One unless it is switched on.
     *
     * Lazy, and not by preference: a field initialiser on a Service runs during the constructor,
     * before the base context is attached, so anything that asks for a system service there gets
     * a null Context and takes the whole app down on launch.
     */
    val proximityVolume: ProximityVolume by lazy { ProximityVolume(this) }
    private var proximityWanted = false

    /**
     * Resume when Bluetooth connects: why the music stopped last, and the Bluetooth outputs the
     * phone has, kept by [BluetoothResume]. Main thread only: the player reports there, and so do
     * the audio manager's callback below and the setting's observer.
     */
    private val bluetoothResume = BluetoothResume()

    /** Whether Resume when Bluetooth connects is on, which is when the outputs are watched. */
    private var resumeOnBluetooth = false

    /** The music starting again, a moment after a Bluetooth output connected. */
    private var bluetoothResumeJob: Job? = null

    private val bluetoothOutputs = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            bluetoothOutputsAdded(addedDevices.musicOutputs())
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            bluetoothOutputsRemoved(removedDevices.musicOutputs())
        }
    }

    /**
     * Debug and preview builds only: a Bluetooth output that comes and goes on command, for a
     * phone or an emulator with nothing to connect. It takes the path the audio manager's reports
     * take, and does nothing while the setting is off, as the watch it stands in for is not
     * running then. From a computer, with `connected` or `gone`:
     *
     *     adb shell am broadcast -p <package> -a <package>.FAKE_BLUETOOTH_OUTPUT --es state connected
     *
     * Nothing on the phone can send it: the sender has to hold DUMP, which adb's shell has and no
     * app can.
     */
    private val fakeBluetoothOutput = object : android.content.BroadcastReceiver() {
        /** Below every id the audio manager hands out, so a fake is never taken for a real one. */
        private var next = -1
        private val connected = ArrayList<Int>()

        override fun onReceive(context: Context, intent: Intent) {
            val state = intent.getStringExtra("state")
            Log.i(TAG, "A fake Bluetooth output: $state${if (resumeOnBluetooth) "" else ", ignored with the setting off"}")
            if (!resumeOnBluetooth) return
            when (state) {
                "connected" -> {
                    val id = next--
                    connected += id
                    bluetoothOutputsAdded(listOf(id))
                }

                "gone" -> {
                    bluetoothOutputsRemoved(connected.toList())
                    connected.clear()
                }
            }
        }
    }
    private var fakeBluetoothOutputRegistered = false

    /**
     * One instance, shared by the builder below and by the observer that keeps the focus flag in
     * step with the setting. ExoPlayer rebuilds the AudioTrack only when the new attributes differ
     * from the old, so handing it the same object flips the flag alone: no gap in the sound and no
     * new audio session id, which is what the equaliser is attached to.
     */
    private val musicAudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    /**
     * What the phone's equalizer apps have been told of the player's audio session: announced at
     * every play, never closed at a pause, closed when the service ends (EffectsSession, #133).
     * Main thread.
     */
    private val effectsSession = EffectsSession { open, sessionId ->
        Log.i(TAG, "EFFECTS: audio session $sessionId ${if (open) "announced to" else "closed for"} the phone's equalizer apps")
        sendBroadcast(
            Intent(if (open) AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION else AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                if (open) putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
        )
    }

    var consecutivePlaybackErr = 0

    override fun onCreate() {
        // A service that starts slowly, made on purpose in a debug build ("slowcreate <ms>", FaultInjection): the
        // proof that a media button's start is still met in time when onStartCommand comes late (issue #229).
        FaultInjection.resumeFault(this)?.createDelayMs?.takeIf { it > 0 }?.let {
            Log.w(TAG, "fault injection: onCreate held $it ms")
            Thread.sleep(it)
        }
        Log.i(TAG, "Starting MusicService")
        super.onCreate()
        isRunning = true
        instance = WeakReference(this)
        // The episodes' places, read once on the database's thread, so a change of song reads nothing (Episodes).
        if (Unreleased.PODCASTS) episodes.load()
        // For the guard of a media button's start from outside the app: Android's time for the first
        // start of a service created with its process has run since the process began
        // (MediaButtonStart.sinceStart). The app's own starts carry the moment they were handed on.
        processStartedAt = android.os.Process.getStartUptimeMillis()
        createdAt = SystemClock.uptimeMillis()
        // A fault set from the shell, debug builds only: see FaultInjection.modeFromFile.
        FaultInjection.modeFromFile(this)
        // The developer's songs set aside as gone, debug builds only: see FaultInjection.setAside.
        FaultInjection.setAside(this).forEach { id ->
            StandInMemory.set(StandInMemory.remember(StandInMemory.current, id, null, System.currentTimeMillis()))
            lastingScope.launch { goneSongs.gone(id, sure = true) }
        }
        // media3 writes this under its own name only, which Report a problem leaves out, and it is
        // the line that explains a song stopping a minute after the screen goes off (issue #26).
        setListener(object : Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                Log.w(TAG, StopReasons.NOT_IN_FOREGROUND)
                StopReasons.keep(this@MusicService, StopReasons.NOT_IN_FOREGROUND)
            }
        })
        // The app's own language changing: the buttons of the media notification were named in the
        // old one when their layout was last sent, which is not until the next song or press.
        scope.launch {
            AppLanguage.changes.collect { runCatching { updateNotification() } }
        }
        // An artist blocked while their song is the one playing: it is passed over at once.
        if (Unreleased.ARTIST_BLOCK) scope.launch {
            blockedArtists.drop(1).collect {
                runCatching { passOverBlocked() }.onFailure { Log.w(TAG, "Could not pass over a blocked song", it) }
            }
        }
        // And the song playing, when the listener has just chosen not to play it (DontPlay): passed
        // over at once as well, with nothing said, as its menu has just said what it does.
        if (Unreleased.ARTIST_BLOCK) scope.launch {
            var before = ContentFilter.current.dontPlay
            dontPlaySongs.collect { now ->
                val was = before
                before = now
                if (now == was || !::exoPlayer.isInitialized) return@collect
                // The media controls' Dislike reads this list: drawn again now, or a tap that lifted
                // the song playing (or a lift in its menu or in Exclusions) left it filled until the
                // next song, and a second tap on it disliked again.
                if (::mediaSession.isInitialized) updateNotification()
                val playing = activePlayer.currentMediaItem?.metadata ?: return@collect
                if (now.covers(playing) && !was.covers(playing)) {
                    runCatching { passOverBlocked(dontPlay = true, asked = true) }.onFailure { Log.w(TAG, "Could not pass over a song not to play", it) }
                }
            }
        }
        screenOffRegistered = runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this, screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.onFailure { Log.w(TAG, "Could not listen for the screen going off", it) }.isSuccess
        // The sleep timer notification's buttons (+5 min, +15 min, Stop). Registered for as long
        // as the service lives, which is as long as a timer does.
        sleepTimerActionRegistered = runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this, sleepTimerAction, android.content.IntentFilter(SleepTimerNotification.broadcastAction(this)),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.onFailure { Log.w(TAG, "Could not listen for the sleep timer's buttons", it) }.isSuccess
        // A room this phone was in comes back with this service.
        rejoinSavedRoom()

        // The repair scan must never rewrite the loudness of the song that is playing, because
        // after the unknown-loudness fallback an unrepaired track sits at heavy attenuation and
        // filling in its real value would make it jump louder mid-song.
        //
        // Owned here rather than by the settings screen for two reasons. The scan runs on a
        // singleton scope that outlives any screen, so a composable installing the provider means
        // navigating away silently switches the guarantee off. And the scan runs on Dispatchers.IO,
        // where touching ExoPlayer throws IllegalStateException; currentMediaMetadata is a
        // StateFlow, so reading .value is safe from any thread. It is also the same flow
        // currentFormat is derived from, so the guard cannot disagree with what it guards.
        val nowPlaying = currentMediaMetadata
        val provider: () -> String? = { nowPlaying.value?.id }
        installedNowPlayingProvider = provider
        loudnessRepair.nowPlayingIdProvider = provider

        // One instance, kept: AutoMix reads the next song's opening through the very source the
        // player reads songs through, so a song is resolved once and its address kept for both.
        val playerSource = createDataSourceFactory()
        exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(playerSource, seekableMp3Extractors()))
            // media3's analytics, told each queued period once: a period listed twice closed the app (#102, #103).
            .setAnalyticsCollector(UniqueQueueAnalytics())
            // No playback metrics for Android itself (MediaMetricsManager, Android 12 and up). The app never reads them, and
            // their listener keeps its own media3 session bookkeeping, which throws on events in an order it doesn't expect
            // and closed the app mid-song (#437), the same way the play-time counter did before GuardedPlaybackStats.
            .setUsePlatformDiagnostics(false)
            .setRenderersFactory(createRenderersFactory(isGaplessOffloadAllowed))
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(PlayerWakeMode.initial(mayHoldWakeLock))
            .setAudioAttributes(
                musicAudioAttributes,
                // handleAudioFocus. On, InterTune claims audio focus, which is what silences
                // whatever else was playing, and it also pauses InterTune when something else
                // claims it. Off does both halves of what upstream #1255 asks for: it stops
                // interrupting others and stops being interrupted.
                //
                // This is the starting value only; the observer in onCreate keeps it current. It
                // has to, because the player is built once per service and the service outlives
                // every visit to the settings screen: it is created when the interface starts and
                // then held up by its own MediaController, so nothing short of the process dying
                // ever builds another one. No car is known yet: the car watch below takes focus if one is.
                !dataStore.get(ShareAudioFocusKey, false).also { sharesFocus = it }
            )
            .setSeekBackIncrementMs(5000)
            .setSeekForwardIncrementMs(5000)
            // The player's thread wakes when there is something for it to do, not every 10 ms.
            // Left to its default it woke a hundred times a second all through a song, each time
            // to find the output still holding a quarter of a second of music: 8 to 10% of a core
            // on a Galaxy S25 Ultra, the largest share of what the app cost while it played in
            // the background (Preview build, 23 Oct 2026). Asked this way it sleeps until half of
            // what the output holds has played, or until the decoder has a buffer for it, and
            // near the end of a song it goes back to 10 ms for the change. LevelTap is asked
            // where the output is at each wake, so it allows for the longer gaps.
            .experimentalSetDynamicSchedulingEnabled(true)
            // A streamed song comes down in one burst, then the radio rests. media3's default
            // kept 50 s ahead and read a megabyte at a time, so the mobile radio woke every 30 to
            // 50 s of music for the whole song, each time with a tail of several seconds at full
            // power. Now it reads up to five minutes ahead, into the next song when the queue has
            // one, and starts again when 30 s are left: about one burst a song. The byte target
            // stays media3's for audio, 12.5 MiB, which covers five minutes at 256 kbps. A SABR
            // read is paced by the player's position (SabrClock) and blocks until its stream
            // sends more, so this does not make SABR fetch faster. Playback starts at 1 s
            // buffered, 2 s after a stall: a stream that is fast enough fills the rest in moments.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 300_000, 1_000, 2_000)
                    .build()
                    // With AutoMix in the build, a change held far from the end may ask it to load on.
                    .let { control -> if (Unreleased.AUTOMIX) AutomixLoadControl(control).also { automixLoadControl = it } else control }
            )
            .build()
            .apply {
                // listeners
                addListener(this@MusicService)
                // The sleep timer pauses whatever plays, so with casting possible it follows the
                // routed player below instead, and pauses a receiver too.
                if (!Unreleased.CASTING) {
                    sleepTimer = SleepTimer(scope, this)
                    addListener(sleepTimer)
                }
                transitionFade = TransitionFade(scope, this)
                addListener(transitionFade)
                // AutoMix follows the phone's own player too, as the fade does.
                if (Unreleased.AUTOMIX) {
                    automixStage?.let { stage ->
                        automix = AutomixController(
                            this, stage, HeadDecoder(playerSource), scope,
                            conditions = { automixConditions() },
                            normalizationOf = { id -> automixNormalization(id) },
                            lanes = Unreleased.AUTOMIX_EDITOR,
                            // The one store the editor saves to, so a change just saved is the one that plays.
                            savedChange = { from, to -> if (Unreleased.AUTOMIX_EDITOR) MixStores.transitions(this@MusicService).get(SongPair(from, to)) else null },
                            beatFix = { id -> if (Unreleased.AUTOMIX_EDITOR) MixStores.beatFixes(this@MusicService).get(id) else null },
                            // Each song's end and opening as Auto found them, so the playlist's pills can name Auto's change.
                            analysed = { id, end -> if (Unreleased.AUTOMIX_EDITOR) MixStores.analysed(this@MusicService, id, end) },
                            // Each song's beats from all of it, read once; only with the player's cache on, as it is sized at start.
                            wholeSongs = if (Unreleased.AUTOMIX_EDITOR) MixStores.wholeSongs(this@MusicService) else null,
                            readWhole = BatteryUse.songCacheMb(dataStore[MaxSongCacheSizeKey], batteryMode) != 0,
                            // Crossfade's rule: the queue playing, each start of it apart (its run), and
                            // the pairs with a change saved for them, from the one store the editor saves to.
                            queue = { queueBoard.getCurrentQueue()?.let { q -> AutomixController.QueueNow(q.id to q.runId) { q.songIds() } } },
                            savedPairs = { if (Unreleased.AUTOMIX_EDITOR) MixStores.transitions(this@MusicService).all().mapTo(HashSet()) { it.pair } else emptySet() },
                            // A change far from the end forced on every pair while its file is there: the debug app only, for trying the engine.
                            entryTrial = { if (BuildConfig.BUILD_TYPE == "debug") EntryTrial.read(java.io.File(filesDir, EntryTrial.FILE)) else null },
                            loadAhead = { on -> automixLoadControl?.ahead = on },
                            // A change into or out of a podcast episode is a plain cut (Unreleased.PODCASTS).
                            episode = { id -> Unreleased.PODCASTS && episode(id) },
                            // This phone's pace for far changes, kept between starts in a few lines of its own.
                            loadPace = { AutomixPace.read(filesDir) },
                            savePace = { pace -> AutomixPace.write(filesDir, pace) },
                        ).also { addListener(it) }
                    }
                }
                // media3's play-time counter, which closed the app when it tripped on its own
                // bookkeeping: now made again instead (GuardedPlaybackStats).
                addAnalyticsListener(GuardedPlaybackStats(this@MusicService))
                // A song whose cached copy cannot be read is given up, so a retry reads it whole. See BadCachedCopy.
                addAnalyticsListener(object : AnalyticsListener {
                    /** When each song's last failed load was written down: the player retries every few seconds. */
                    private val failedLoadNoted = HashMap<String, Long>()

                    override fun onLoadError(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData, error: IOException, wasCanceled: Boolean) {
                        if (wasCanceled) return
                        val id = loadEventInfo.dataSpec.key
                        badCachedCopy.loadFailed(id, error)
                        // A route that keeps failing, or refuses the address, is changed while the
                        // buffer still plays; a load that failed for want of a network is not the
                        // route's. See Recovery.LoadFailures. A load of a song the player only loads
                        // ahead (preloaded, or the next one once this is loaded to its end) changes
                        // that song's route as well, so that it is fetched afresh before it plays,
                        // and strikes no client in StreamOrder: nobody is listening to it yet.
                        if (loadFailures.decide(id, error, SystemClock.elapsedRealtime(), online = isNetworkConnected.value) == Recovery.Decision.CHANGE_ROUTE && id != null) {
                            val status = Recovery.status(error)
                            val playing = id == exoPlayer.currentMediaItem?.mediaId
                            changeRoute(id, if (status != null) "load refused (HTTP $status)" else "load failed twice in 30 s", refused = status == 403 || status == 410, strike = playing)
                        }
                        // A load that fails is retried without a word, and nothing was written until the
                        // player gave up: a song that stopped said "no error" (issue #20), and Report a
                        // problem had nothing to show. One line a minute a song at most, with its causes.
                        val now = SystemClock.elapsedRealtime()
                        val last = failedLoadNoted[id.orEmpty()]
                        if (last == null || now - last >= 60_000L) {
                            failedLoadNoted[id.orEmpty()] = now
                            val causes = generateSequence(error as Throwable) { it.cause }.take(4)
                                .joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message?.take(120)}" }
                            Log.w(TAG, "PLAYING: a load of $id failed, the player tries again: ${ErrorText.withoutAddresses(causes)}")
                        }
                    }

                    override fun onLoadCompleted(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
                        badCachedCopy.loadCompleted(loadEventInfo.dataSpec.key)
                    }

                    // Whether the sound went down the phone's low-power path (Saver's offload), for
                    // Report a problem: nothing said so in #90's report.
                    override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
                        PlayHealth.thisRun.audioTrack(audioTrackConfig.offload)
                        Log.i(TAG, "AUDIO: a track opened on ${if (audioTrackConfig.offload) "the phone's low-power path (offload)" else "the app's own path"}, encoding ${audioTrackConfig.encoding}, ${audioTrackConfig.sampleRate} Hz")
                    }
                })

                // The web client's video stream (Unreleased.WEB_VIDEO_STREAM) is played for its sound:
                // no video track is selected or decoded. Before the offload below, which keeps it.
                if (Unreleased.WEB_VIDEO_STREAM) trackSelectionParameters = trackSelectionParameters.withoutVideo()
                // misc. Nothing needs the app's own path yet: the effects' observers below say so
                // as they are read, through applyOffload.
                setOffloadEnabled(BatteryUse.offload(batteryMode, offloadSwitch, needsAppPath = false, outputSafe = SoundRoute.offloadSafe(this@MusicService)))
                // The next song is made ready while one plays: resolved and its first seconds
                // loaded, so that Next starts it at once instead of waiting for /player, the n
                // step, the check and the first bytes. Off by default since media3 1.5. media3
                // preloads only while it loads nothing else for the song playing, hands what it
                // preloaded to the song's real load rather than fetching it again, and reports
                // the preload's loads with that song's id: onLoadError tells the two apart. A
                // song loaded ahead is no play (onPlaybackStatsReady), owes recoverSong nothing
                // until it plays (recoverWhenPlaying), and a failed load of it strikes no client.
                // Its walk notes what it hears like any other: a client refused for it is refused
                // for the songs after it too, and not asking it again is what StreamOrder is for.
                // With the load control's five minutes ahead (above), the next song is mostly
                // loaded as part of the playing song's own load, and the preload reaches the one
                // after it, so a second Next in a row starts at once too; nothing is fetched twice
                // either way. A preload is not a load to PlayerWakeMode: it goes without the
                // Wi-Fi lock. Over SABR, the read ahead of the next song waits for a preload's
                // resolve of it (resolveAhead), so the chain is walked once.
                preloadConfiguration = ExoPlayer.PreloadConfiguration(PRELOAD_AHEAD_US)
            }
        player = exoPlayer
        if (Unreleased.CASTING) {
            val routed = RoutedPlayer(exoPlayer)
            // What the screens and the session ask of it is the listener's, by hand: a room takes it so (byHand).
            routed.onAsked = ::byHand
            routedPlayer = routed
            player = routed
            sleepTimer = SleepTimer(scope, routed)
            routed.addListener(sleepTimer)
        }
        // Discord presence follows the player everything talks to, the phone's and a cast alike. Its Listen together button
        // leads to this phone's door, which is open while the presence is there to show it (ListenRequests).
        if (Unreleased.DISCORD_PRESENCE) {
            val presence = discordPresence.get()
            if (Unreleased.LISTEN_REQUESTS && togetherAvailable) listenRequests = ListenRequests(this, player, presence.on).also { it.begin() }
            presence.attach(player, listenRequests?.offer ?: flowOf(null))
        }

        mediaLibrarySessionCallback.apply {
            service = this@MusicService
            toggleLike = ::toggleLike
            toggleStartRadio = ::toggleStartRadio
            toggleLibrary = ::toggleLibrary
            toggleDislike = ::toggleDislike
        }

        // The session is first handed a smaller cover that is on the phone, so the lock screen is
        // never without a picture while the large one downloads, and a plain stand-in (never the
        // app's logo) when no cover can be had. When something better arrives the session has to
        // be made to ask again, which only its player can do: see SessionPlayer. The loader's tries
        // run on this service's scope and end with it.
        val covers = SessionBitmapLoader(this, CoroutineScope(scope.coroutineContext + coilCoroutine))
        val sessionPlayer = SessionPlayer(player)
        // A pause through the session is the listener's own, a guest's mute when it only listens in a room; the app's own
        // pauses never go through it (TogetherSession.askedPause, review of 27 Nov 2026).
        sessionPlayer.onAskedPause = { together.value?.askedPause() == true }
        sessionPlayer.onAskedPlay = { byHand() }
        sessionPlayer.startsOverWhenEnded = { together.value?.listens != true }
        // A guest who only listens in a room: the notification and the lock screen offer no skip or seek (RoomSessionCommands).
        scope.launch {
            together.flatMapLatest { room -> room?.status?.map(::listensOnly) ?: flowOf(false) }
                .distinctUntilChanged()
                .collect { lockSessionForRoom(it) }
        }
        covers.sharper = { stored, sharp ->
            scope.launch { sessionPlayer.coverArrived(stored.toUri(), sharp.toUri()) }
        }
        // A cover that could not be had for want of a connection is tried for as soon as the
        // connection is back. Nothing else would ask before the next song: the lock screen asks
        // once a song.
        isNetworkConnected.collect(scope) { online ->
            if (online) covers.tryAgain()
        }
        // A session an earlier start of this service left registered in this process: media3
        // refuses a second one with the same id, and the service could not start at all (#181,
        // "Session ID must be unique", Android 12). onDestroy forgets the one it releases, so one
        // still here was never released: released now, as that onDestroy should have.
        leftSession?.get()?.let { left ->
            Log.w(TAG, "A session from an earlier start of the service was never released: released now")
            runCatching { left.release() }
        }
        mediaSession = MediaLibrarySession.Builder(this, sessionPlayer, mediaLibrarySessionCallback)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            // TODO: do i even want to have smaller art for media notification
            .setBitmapLoader(covers)
            // Media3 otherwise sends the position every 3 seconds while playing, to every connected
            // controller and to the platform session, which is a binder call into system_server
            // that fans out to System UI, Bluetooth and anything else listening. None of them need
            // it: a platform PlaybackState carries the position, the time it was taken and the
            // speed, and its readers extrapolate from that, as a media3 controller does from its
            // own. Play, pause, seek, speed and track changes still update everyone at once. The
            // app's own screens read the player directly and never saw these.
            .setPeriodicPositionUpdateEnabled(false)
            .build()
        leftSession = WeakReference(mediaSession)

        // In a car the player takes audio focus, in every build (applyAudioFocus), and with the car rework its row of
        // buttons is laid out for a driver (MediaControlButtons.CAR).
        carType.observeForever(carWatch)

        activePlayer.repeatMode = dataStore.get(RepeatModeKey, REPEAT_MODE_OFF)

        // Released the moment it connects, which the inherited version never did, and that is the
        // difference between a service that can stop and one that cannot.
        //
        // The token is built from a ComponentName, so it is TYPE_SESSION_SERVICE, and media3
        // connects that kind by binding the service: MediaControllerImplBase.requestConnectToService
        // calls Context.bindService with BIND_AUTO_CREATE. Holding it forever means the service
        // holds a binding on itself, and a bound service does not go away for stopSelf. So every
        // teardown path is a no-op: onTaskRemoved, media3's pauseAllPlayersAndStopSelf, all of it.
        // onDestroy is the only place that releases the player, the session, the sensors and the
        // volume receiver, and it was never reached. That is what turns a few minutes of audio into
        // a service measured in hours, and the session staying alive is what keeps the system's
        // media and Bluetooth clients talking to us all day.
        //
        // The comment it replaces said this was needed for the notification. It is not, at least
        // not on media3 1.8.0: MediaNotificationManager builds its own controller from the session
        // token, which connects in process without binding anything. Kept and released rather than
        // deleted outright because it is inherited from upstream and may still do something useful
        // at cold start; released immediately, the binding lasts milliseconds instead of hours.
        val sessionToken = SessionToken(this, ComponentName(this, MusicService::class.java))
        val controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture.addListener(
            { MediaController.releaseFuture(controllerFuture) },
            MoreExecutors.directExecutor(),
        )

        connectivityManager = getSystemService()!!
        if (Unreleased.CASTING) {
            castProbe = CastProbe(this, connectivityManager).also { it.register() }
            castSession = CastSession(this, connectivityManager)
        }

        if (BuildConfig.DEV_BUILD) {
            runCatching {
                androidx.core.content.ContextCompat.registerReceiver(
                    this, fakeBluetoothOutput, android.content.IntentFilter("$packageName.FAKE_BLUETOOTH_OUTPUT"),
                    android.Manifest.permission.DUMP, null, androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
                )
                fakeBluetoothOutputRegistered = true
            }.onFailure { Log.w(TAG, "Could not listen for a fake Bluetooth output", it) }
        }

        // Read before the first layout goes out, so a controller that connects now gets the picked
        // buttons rather than the default and then a correction. Then followed, because the
        // service outlives every visit to settings and the change should show while the
        // notification is up, not at the next start.
        mediaControlButtons = MediaControlButtons.parse(dataStore[MediaControlButtonsKey])
        dataStore.data.map { MediaControlButtons.parse(it[MediaControlButtonsKey]) }.distinctUntilChanged()
            .collect(scope) { buttons ->
                if (buttons == mediaControlButtons) return@collect
                mediaControlButtons = buttons
                updateNotification()
            }
        notificationLayout = NotificationLayouts.read(dataStore[MediaControlLayoutKey])
        dataStore.data.map { NotificationLayouts.read(it[MediaControlLayoutKey]) }.distinctUntilChanged()
            .collect(scope) { layout ->
                if (layout == notificationLayout) return@collect
                notificationLayout = layout
                updateNotification()
            }
        currentSong.collect(scope) {
            updateNotification()
        }
        // The widget's heart shows the like as stored, wherever it was given or taken back.
        WidgetStore.followLikes(this, scope) { id -> database.songLiked(id) }

        // media3's own notification, whose play button no longer demands the foreground of a
        // service that may not reach it (PlainPlayNotifications).
        setMediaNotificationProvider(
            PlainPlayNotifications(
                this@MusicService,
                { NOTIFICATION_ID },
                CHANNEL_ID,
                R.string.music_player
            )
                .apply {
                    setSmallIcon(R.drawable.small_icon)
                }
        )

        // Saver's low-power path stays off USB headphones and other digital cables: asked again
        // whenever an output comes or goes. Its first answer, for what is connected now, comes
        // once this returns.
        runCatching { getSystemService<AudioManager>()?.registerAudioDeviceCallback(offloadOutputs, Handler(Looper.getMainLooper())) }

        // lateinit tasks
        offloadScope.launch {
            Log.i(TAG, "Launching MusicService offloadScope tasks")
            // The legacy play log becomes listens, once; nothing to do after the first run. On its
            // own, because it still walks related_song_map on every start, and everything below
            // used to wait for it.
            offloadScope.launch {
                runCatching { LegacyBackfill(DatabaseBackfillIo(database)).run() }
                    .onFailure { Log.w(TAG, "Could not backfill the play log", it) }
            }
            // What 0.13.5's recorder notes of its own (Play next, Add to queue, unlikes, cards taken away) kept to the
            // newest 180 days and a few megabytes (ListenDao.trimRecorded), with the rest of the log's upkeep.
            offloadScope.launch {
                runCatching { database.trimRecorded(System.currentTimeMillis()) }
                    .onSuccess { if (it > 0) Log.i(TAG, "Recorder: $it rows past 180 days or the cap let go") }
                    .onFailure { Log.w(TAG, "Could not trim the recorder's rows", it) }
            }

            // With AutoMix there is one more reason to work the volume out again: its stage joining
            // or leaving the chain, which moves normalisation off the volume and onto the samples.
            val stageNormalises = automix?.stageNormalises
            combine(
                // Saver holds the volume at 100%: past it the gain is on the samples, which the
                // low-power path never sees (BatteryUse.volume).
                combine(playerVolume, batteryModeNow, roomMuted) { volume, mode, muted -> if (muted) 0f else BatteryUse.volume(volume, mode) },
                normalizeFactor,
                // A wake-up's fade-in beside the sleep timer's fade-out (WakeFade): never both at once.
                combine(sleepTimer.fadeFactor, wakeFade.factor) { out, up -> out * up },
                proximityVolume.factor,
                if (Unreleased.AUTOMIX && stageNormalises != null) combine(transitionFade.factor, stageNormalises) { fade, _ -> fade } else transitionFade.factor,
            ) { playerVolume, normalizeFactor, fadeFactor, proximityFactor, transitionFactor ->
                playerVolume * normalizeFactor * fadeFactor * proximityFactor * transitionFactor
            }.collectLatest(scope) { _ ->
                // The combine only decides when to recompute: applyVolume reads every part itself.
                applyVolume()
            }

            playerVolume.debounce(1000).collect(scope) { volume ->
                // Caught: on this scope a write that fails (a full phone) would end the app.
                runCatching {
                    dataStore.edit { settings ->
                        settings[PlayerVolumeKey] = volume
                    }
                }.onFailure { Log.w(TAG, "Could not keep the volume", it) }
            }

            dataStore.data
                .map { it[SkipSilenceKey] ?: false }
                .distinctUntilChanged()
                .collectLatest(scope) {
                    withContext(Dispatchers.Main) {
                        exoPlayer.skipSilenceEnabled = it
                        // The low-power path skips nothing: the song stays on the app's own.
                        applyOffload()
                    }
                }

            // Varispeed (#225): the switch acts on the song playing at once, the pitch linked to the speed when it
            // turns on and back to the song's own key when it turns off. Tempo and Pitch keeps them linked after.
            // A change of speed or pitch reaches applyOffload through onEvents.
            if (Unreleased.VARISPEED) {
                dataStore.data
                    .map { it[VarispeedKey] ?: false }
                    .distinctUntilChanged()
                    .collectLatest(scope) { linked ->
                        withContext(Dispatchers.Main) {
                            varispeedOn = linked
                            exoPlayer.playbackParameters = Varispeed.switched(exoPlayer.playbackParameters, linked)
                        }
                    }
            }

            // The four the song-change path used to read blocking. Nothing here touches the
            // player, so they stay off the main thread; the fields are volatile because the
            // readers are the application looper and Room's executors.
            dataStore.data.map { it[PauseListenHistoryKey] ?: false }.distinctUntilChanged()
                .collectLatest(scope) { listenHistoryPaused = it }
            dataStore.data.map { it[CountRoomPlaysKey] ?: true }.distinctUntilChanged()
                .collectLatest(scope) { countRoomPlays = it }
            // Found asking Last.fm, or switched to it, it unsettles the songs this process settled
            // without asking: the service can outlive the switch by days, and a song resumed at
            // launch can settle before this first read. Switched to Both or Last.fm only while
            // running, it also catches up on the songs rows are built around, and it does so once
            // for a listener who said yes but has never caught up. Switched back to YouTube only,
            // the catch-up stops. With ListenBrainz in Last.fm's place (Unreleased.LB_SIMILAR) all of
            // it is ListenBrainz's, its catch-up owed once on its own key, and the moment it first
            // stands beside YouTube is written down, for the split under Both to learn from then on.
            var similarRead = false
            dataStore.data.map { similarSourceOf(it) }.distinctUntilChanged()
                .collectLatest(scope) { mode ->
                    val on = mode != SimilarSource.YOUTUBE
                    val switchedOn = on && similarRead && !asksLastFm
                    if (on && !asksLastFm) recoverySettled.clear()
                    similarRead = true
                    asksLastFm = on
                    if (on) withContext(Dispatchers.IO) {
                        val listenBrainz = Unreleased.LB_SIMILAR
                        try {
                            if (listenBrainz && dataStore.data.first()[ListenBrainzSimilarSinceKey] == null)
                                dataStore.edit { if (it[ListenBrainzSimilarSinceKey] == null) it[ListenBrainzSimilarSinceKey] = System.currentTimeMillis() }
                            val caughtUpKey = if (listenBrainz) ListenBrainzCaughtUpAtKey else LastFmCaughtUpAtKey
                            val never = dataStore.data.first()[caughtUpKey] == null
                            if ((switchedOn || never) && (if (listenBrainz) listenBrainzSimilar.catchUp() else lastFmSimilar.catchUp()))
                                dataStore.edit { it[caughtUpKey] = System.currentTimeMillis() }
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            Log.w(TAG, "${if (listenBrainz) "ListenBrainz" else "Last.fm"} catch-up failed", e)
                        }
                    }
                }
            dataStore.data.map { it[AutoLoadMoreKey] ?: true }.distinctUntilChanged()
                .collectLatest(scope) { autoLoadMore = it }
            dataStore.data.map { it[ContextChipKey] ?: 0 }.distinctUntilChanged()
                .collectLatest(scope) { contextChip = it }
            dataStore.data.map { it[PersistentQueueKey] ?: true }.distinctUntilChanged()
                .collectLatest(scope) { persistentQueue = it }
            // Flipping the flag is not enough: a sink already configured for two channels keeps
            // producing two channels until something makes it reconfigure, and the only thing
            // that does is the track being re-prepared. So the current one is restarted where it
            // stands, which costs a short gap and is the price of the setting working when it is
            // pressed rather than whenever the app is next killed.
            dataStore.data.map { it[StageWidthKey] ?: BinauralAudioProcessor.DEFAULT_STAGE_WIDTH.toInt() }
                .distinctUntilChanged()
                .collectLatest(scope) { binauralProcessor.stageWidthDegrees = it.toFloat() }

            // Read once a buffer as well: a band is heard moving as its slider moves. As set in every
            // Battery use, Saver included (his word of 6 Nov 2026, #91): for headphones it is a
            // correction, not an effect, as in Precise Volume.
            dataStore.data.map { prefs ->
                EqualizerAudioProcessor.Settings(
                    Unreleased.EQUALIZER && (prefs[EqualizerEnabledKey] ?: false),
                    EqualizerPreset.parse(prefs[EqualizerGainsKey]),
                )
            }
                .distinctUntilChanged()
                .collectLatest(scope) {
                    equalizerProcessor.settings = it
                    // A curve that is not flat needs the app's own path, which the low-power one skips.
                    applyOffload()
                }

            // Both read by the renderer once a buffer, so they are heard as the slider moves.
            dataStore.data.map { it[SpatialStrengthKey] ?: 100 }
                .distinctUntilChanged()
                .collectLatest(scope) { binauralProcessor.strength = if (Unreleased.SPATIAL_TUNING) it / 100f else 1f }
            dataStore.data.map { it[SpatialBassDirectKey] ?: false }
                .distinctUntilChanged()
                .collectLatest(scope) { binauralProcessor.bassDirect = Unreleased.SPATIAL_TUNING && it }
            dataStore.data.map { it[SpatialRoomKey] ?: 0 }
                .distinctUntilChanged()
                .collectLatest(scope) { binauralProcessor.room = if (Unreleased.SPATIAL_TUNING) it / 100f else 0f }
            dataStore.data.map { it[SpatialAmbienceKey] ?: 0 }
                .distinctUntilChanged()
                .collectLatest(scope) { binauralProcessor.ambience = if (Unreleased.DIRECT_AMBIENT) it / 100f else 0f }

            dataStore.data.map {
                it[HeadTrackingResponseKey]?.let { name ->
                    runCatching { HeadTrackingResponse.valueOf(name) }.getOrNull()
                } ?: HeadTrackingResponse.BALANCED
            }.distinctUntilChanged()
                .collectLatest(scope) { response ->
                    // Fraction, how far the lead may run, and how fast the rate estimate reacts.
                    // All three together, because turning one up and leaving the others is what
                    // made Quick still feel slow: the clamp threw most of the lead away.
                    headTracking.predictFraction = when (response) {
                        HeadTrackingResponse.SMOOTH -> 0f
                        HeadTrackingResponse.BALANCED -> 0.5f
                        HeadTrackingResponse.QUICK -> 0.95f
                        HeadTrackingResponse.INSTANT -> 1.15f
                    }
                    headTracking.predictClamp = when (response) {
                        HeadTrackingResponse.SMOOTH -> 0.26f
                        HeadTrackingResponse.BALANCED -> 0.52f
                        HeadTrackingResponse.QUICK -> 1.05f      // 60 degrees
                        HeadTrackingResponse.INSTANT -> 1.57f    // 90 degrees
                    }
                    headTracking.rateSmoothing = when (response) {
                        HeadTrackingResponse.SMOOTH -> 0.25f
                        HeadTrackingResponse.BALANCED -> 0.35f
                        HeadTrackingResponse.QUICK -> 0.6f
                        HeadTrackingResponse.INSTANT -> 0.85f
                    }
                }

            // Tuned by ear, because the delay is mostly the Bluetooth codec and the platform
            // reports no latency for this route.
            // Changes how many harmonics there are to convolve, so the sink has to be told, and
            // the only thing that tells it is the track being re-prepared.
            // Off while Battery use is on Saver, the switch keeping what was set (BatteryUse.proximity).
            dataStore.data.combine(PhoneBatterySaver.on) { prefs, phoneSaver -> BatteryUse.proximity(prefs[ProximityVolumeKey] ?: false, prefs.batteryMode(phoneSaver)) }.distinctUntilChanged()
                .collectLatest(scope) { want ->
                    proximityWanted = want
                    withContext(Dispatchers.Main) {
                        // The phone's own player: the scan turns down sound coming out of the phone,
                        // so it never runs for a receiver.
                        if (ProximityVolume.shouldScan(want && !isCasting, exoPlayer.playWhenReady, exoPlayer.playbackState)) {
                            proximityVolume.start()
                        } else {
                            proximityVolume.stop()
                        }
                    }
                }

            // Resume when Bluetooth connects. The outputs are watched only while it is on.
            dataStore.data.map { it[ResumeOnBluetoothKey] ?: false }.distinctUntilChanged()
                .collectLatest(scope) { on ->
                    withContext(Dispatchers.Main) { watchBluetoothOutputs(on) }
                }

            dataStore.data.map { it[HeadTracking3dKey] ?: false }.distinctUntilChanged()
                .collectLatest(scope) { want ->
                    if (binauralProcessor.fullSphere == want) return@collectLatest
                    binauralProcessor.fullSphere = want
                    headTracking.fullSphere = want
                    withContext(Dispatchers.Main) {
                        if (exoPlayer.currentMediaItem != null && binauralProcessor.enabled) {
                            val at = exoPlayer.currentPosition
                            val wasPlaying = exoPlayer.playWhenReady
                            exoPlayer.stop()
                            exoPlayer.prepare()
                            exoPlayer.seekTo(at)
                            exoPlayer.playWhenReady = wasPlaying
                        }
                    }
                }

            dataStore.data.map { it[HeadTrackingLeadKey] ?: DEFAULT_LEAD_MS }.distinctUntilChanged()
                .collectLatest(scope) { headTracking.lookaheadSeconds = it / 1000f }

            // Measured once and kept, so a tracker that slides a degree a second stops taking the
            // soundstage with it.
            dataStore.data.map { it[HeadTrackingDriftKey] ?: 0f }.distinctUntilChanged()
                .collectLatest(scope) { headTracking.driftRate = Math.toRadians(it.toDouble()).toFloat() }

            // A request, not a value: the button is in the settings and the sensor is here.
            dataStore.data.map { it[HeadTrackingCalibrateKey] ?: 0L }.distinctUntilChanged()
                .collectLatest(scope) { at ->
                    // Only a request made just now. The stored time outlives it (the settings row
                    // counts down from it), and DataStore hands it back first thing on every start,
                    // so one calibration restarted the tracker on every later launch, whatever
                    // the head tracking switch said, and measured the drift again behind the
                    // listener's back, likely while they were moving.
                    val window = HeadTracking.CALIBRATION_NANOS / 1_000_000L
                    if (at == 0L || System.currentTimeMillis() - at > window) return@collectLatest
                    withContext(Dispatchers.Main) {
                        if (headTracking.start()) headTracking.startCalibration()
                    }
                    // A tracker started only to calibrate goes off again once that is over,
                    // rather than holding the sensor until the next play and pause.
                    delay(window + 5_000L)
                    withContext(Dispatchers.Main) {
                        if (!(headTrackingWanted && binauralProcessor.enabled && exoPlayer.isPlaying)) headTracking.stop(glideHome = false)
                    }
                }

            dataStore.data.map { it[HeadTrackingKey] ?: false }.distinctUntilChanged()
                .collectLatest(scope) { want ->
                    headTrackingWanted = want
                    withContext(Dispatchers.Main) {
                        if (want && binauralProcessor.enabled && exoPlayer.isPlaying) headTracking.start()
                        else if (!want) headTracking.stop(glideHome = true)
                    }
                }

            // Off while Battery use is on Saver, the setting keeping what was set (BatteryUse.spatialAudio).
            dataStore.data.combine(PhoneBatterySaver.on) { prefs, phoneSaver ->
                val chosen = prefs[SpatialAudioKey]?.let { name ->
                    runCatching { SpatialAudioMode.valueOf(name) }.getOrNull()
                } ?: SpatialAudioMode.OFF
                BatteryUse.spatialAudio(chosen, prefs.batteryMode(phoneSaver))
            }.distinctUntilChanged()
                .collectLatest(scope) { mode ->
                    val wantSurround = mode == SpatialAudioMode.SURROUND
                    val wantHeadphones = mode == SpatialAudioMode.HEADPHONES
                    if (spatialUpmixProcessor.enabled == wantSurround &&
                        binauralProcessor.enabled == wantHeadphones
                    ) {
                        return@collectLatest
                    }
                    spatialUpmixProcessor.enabled = wantSurround
                    binauralProcessor.enabled = wantHeadphones
                    withContext(Dispatchers.Main) {
                        // Rotating a field nobody is rendering does nothing, and the sensor costs
                        // battery, so tracking follows the renderer rather than being independent.
                        if (!wantHeadphones) headTracking.stop(glideHome = false)
                        else if (headTrackingWanted && exoPlayer.isPlaying) headTracking.start()
                        // Offload hands the stream to the phone's low power audio path, which
                        // skips the processor chain entirely. Leaving it on would mean the
                        // setting appears to do nothing for anyone who turned offload on, with
                        // no way to tell why, so spatial audio takes it off itself.
                        applyOffload()
                        // The upmix and other apps' effects exclude each other: asked here, now
                        // that a stop of the player no longer closes the session by itself.
                        syncEffectsSession()
                        if (exoPlayer.currentMediaItem != null) {
                            val at = exoPlayer.currentPosition
                            val wasPlaying = exoPlayer.playWhenReady
                            exoPlayer.stop()
                            exoPlayer.prepare()
                            exoPlayer.seekTo(at)
                            exoPlayer.playWhenReady = wasPlaying
                        }
                    }
                }

            dataStore.data.map {
                it[AdaptiveQueueModeKey]?.let { name ->
                    runCatching { AdaptiveQueueMode.valueOf(name) }.getOrNull()
                } ?: AdaptiveQueueMode.AUTOPLAY_ONLY
            }.distinctUntilChanged()
                .collectLatest(scope) { mode ->
                    adaptiveQueueMode = mode
                    refreshAdaptiveTail()
                    // Switched off: nothing waiting, held back or being worked out changes a radio after that.
                    if (!mode.isOn) dropPasses()
                }
            // Smart Shuffle: its switch, and a listening room, which keeps the shuffle button's two steps.
            if (Unreleased.SMART_SHUFFLE) {
                dataStore.data.map { it[SmartShuffleKey] ?: false }.distinctUntilChanged()
                    .collectLatest(scope) { on -> smartSwitchChanged(on) }
                together.map { it != null }.distinctUntilChanged()
                    .collectLatest(scope) { inRoom -> if (inRoom) smartLeftForRoom() }
            }
            // NewPipe's player script fetched a few seconds after the start, on a network that
            // costs nothing: see Warmup.
            scope.launch(Dispatchers.IO + SilentHandler) {
                delay(Warmup.AFTER_MS)
                // A song is only the page the script is found through when YouTube's own small
                // page for it fails. After a cold start the player holds nothing yet, and with no
                // song the warm-up was skipped, which left the fetch to the first song: the saved
                // queue's song then, or none.
                val id = withContext(Dispatchers.Main) {
                    activePlayer.currentMediaItem?.mediaId
                        ?: runCatching { queueBoard.getCurrentQueue()?.getCurrentSong()?.id }.getOrNull()
                }.orEmpty()
                val network = connectivityManager.activeNetwork
                val capabilities = network?.let { connectivityManager.getNetworkCapabilities(it) }
                val warm = Warmup.newPipe(
                    validated = capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                    dataSaver = connectivityManager.restrictBackgroundStatus == android.net.ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED,
                    unmetered = !connectivityManager.isActiveNetworkMetered,
                    alreadyWarmed = Warmup.warmedInProcess,
                )
                if (warm) {
                    Warmup.warmedInProcess = true
                    val started = SystemClock.elapsedRealtime()
                    val done = NewPipeUtils.warm(id)
                    Log.i(TAG, "NewPipe's player script ready ahead of the first song in ${StepLog.seconds(SystemClock.elapsedRealtime() - started)}: ${if (done.isSuccess) "ok" else "failed"}")
                }
            }
            // An address played before its check answered, and refused when the answer came: the
            // player's next open of the song asks afresh, and the route is asked last for it. See
            // StreamCheck.playsUnchecked.
            // The cast server's resolver keeps addresses of its own, and is told as well.
            YTPlayerUtils.onLateRefusal = lateRefusal
            // The starts the player reads are read ahead of it, and the next song after them.
            if (Unreleased.SABR_AHEAD) SabrOver.ahead = sabrAhead
            // Read here rather than in YTPlayerUtils, which runs on every song and would have
            // to block on the datastore to find out.
            dataStore.data.map {
                it[PlaybackAuthModeKey]?.let { name ->
                    runCatching { PlaybackAuthMode.valueOf(name) }.getOrNull()
                } ?: PlaybackAuthMode.WHEN_REFUSED
            }.distinctUntilChanged()
                .collectLatest(scope) { YTPlayerUtils.authMode = it }
            // The experiment behind Unreleased.WEB_CLIENT_FIRST, read here for the same reason.
            if (Unreleased.WEB_CLIENT_FIRST) {
                dataStore.data.map { it[WebClientFirstKey] ?: false }
                    .distinctUntilChanged()
                    .collectLatest(scope) { YTPlayerUtils.askWebClientFirst = it }
            }
            // A test tool like the switches below: never read in a release.
            if (BuildConfig.PREVIEW_FEATURES && Unreleased.SABR) {
                dataStore.data.map { it[SabrOnlyKey] ?: false }
                    .distinctUntilChanged()
                    .collectLatest(scope) { YTPlayerUtils.sabrOnly = it }
                dataStore.data.map { it[EveryDirectRefusedKey] ?: false }
                    .distinctUntilChanged()
                    .collectLatest(scope) { YTPlayerUtils.everyDirectRefused = it }
            }
            // SABR's pacing, in every build: where the player is, four times a second while a song
            // plays or buffers, once a second otherwise, and only while a SABR read paced by the
            // player is open. Paused or buffering too: after a seek the player sits at the new place
            // waiting for bytes, and a clock left at the old place had the stream wait for the
            // player. Asleep on an ordinary day, when no song is read over SABR. See SabrClock.
            SabrClock.reading.collectLatest(scope) { reading ->
                if (!reading) return@collectLatest
                while (true) {
                    SabrClock.update(activePlayer.currentMediaItem?.mediaId, activePlayer.currentPosition)
                    delay(if (activePlayer.isPlaying || activePlayer.playbackState == Player.STATE_BUFFERING) 250 else 1000)
                }
            }
            // And the switches that take VISIONOS for refused. They are a test tool, so they are
            // read only where the developer options have their row, in a debug or preview build,
            // whatever the two flags say. A restored backup can bring a switch that is on into a
            // release, which has no row to turn it off with.
            if (BuildConfig.PREVIEW_FEATURES && Unreleased.WEB_FALLBACK) {
                dataStore.data.map { it[VisionosRefusedKey] ?: false }
                    .distinctUntilChanged()
                    .collectLatest(scope) { YTPlayerUtils.takeVisionosForRefused(it) }
            }
            if (BuildConfig.PREVIEW_FEATURES && Unreleased.VISIONOS_IDENTITIES) {
                dataStore.data.map { it[OwnVisionosRefusedKey] ?: false }
                    .distinctUntilChanged()
                    .collectLatest(scope) { YTPlayerUtils.takeVisionosForRefused(it, onlyAsSaidHere = true) }
            }

            // The switch has to reach the player already running, not some later one. Without this
            // it sat inert until the process was killed, which on One UI happens often enough, and
            // unpredictably enough, to look like the setting works sometimes and not others.
            //
            // Applied at once rather than at the next song, because the listener has just asked
            // for it and a queue can run for an hour. Turning it on abandons focus immediately, so
            // anything we were ducking or waiting out comes straight back at full volume. Turning
            // it off requests focus immediately, the same request a fresh play makes, so if
            // another app holds it the music stops now rather than pretending otherwise.
            dataStore.data
                .map { it[ShareAudioFocusKey] ?: false }
                .distinctUntilChanged()
                .collectLatest(scope) { share ->
                    withContext(Dispatchers.Main) {
                        sharesFocus = share
                        applyAudioFocus()
                    }
                }

            // Same problem as the switch above: applyOffload() only ran as a side effect of the
            // spatial audio and fade observers reacting to their own keys, so toggling Audio
            // offload itself never reached the already running player. It needs its own observer,
            // and so does Battery use, which asks for the low-power path in Saver and sets how
            // often the radios read the taste and how loud the volume may go.
            dataStore.data
                .combine(PhoneBatterySaver.on) { prefs, phoneSaver -> (prefs[AudioOffloadKey] ?: false) to prefs.batteryMode(phoneSaver) }
                .distinctUntilChanged()
                .collectLatest(scope) {
                    withContext(Dispatchers.Main) {
                        offloadSwitch = it.first
                        batteryModeNow.value = it.second
                        applyOffload()
                    }
                }
            // A sleep timer counts down and fades on this thread, which the low-power path lets
            // sleep for most of a song: while one is set, the song stays on the app's own path.
            snapshotFlow { sleepTimer.isActive }.distinctUntilChanged()
                .collectLatest(scope) { applyOffload() }

            // The sleep timer's own notification, and the only thing in this app that can be a
            // Live Update: the media notification draws a custom view, which the platform refuses
            // to promote.
            //
            // It is posted when something it says changes, and not as the time passes: a timer
            // with a time carries its end time and the system counts down to it by itself
            // (SleepTimerNotification), so there is no tick here at all. What changes it is the
            // timer started, moved or stopped, a setting of it, and the song, the pause or the
            // seek that decide which song it names (SleepTimer.changes). Idle costs nothing: the
            // flow wakes only when one of those is written.
            scope.launch {
                var shown = false
                snapshotFlow { Triple(sleepTimer.triggerTime, sleepTimer.endOf, sleepTimer.changes) }.collectLatest {
                    if (!sleepTimer.isActive) {
                        if (shown) {
                            sleepTimerNotification.hide()
                            shown = false
                        }
                        return@collectLatest
                    }
                    // A song change reports through several callbacks: one post for the lot.
                    delay(SLEEP_TIMER_NOTIF_SETTLE_MS)
                    sleepTimerNotification.show(sleepTimerContent())
                    shown = true
                }
            }

            if (Unreleased.WAKE_UP) followWakeUp()

            // The fade and Let the song finish are the sleep timer sheet's switches as well as
            // Player and audio's: one stored setting each, and a running timer takes a change at once.
            combine(
                dataStore.data
                    .map { it[SleepTimerFadeKey] ?: SleepTimerDefaults.FADE_ENABLED }
                    .distinctUntilChanged(),
                dataStore.data
                    .map { it[SleepTimerFadeDurationKey] ?: SleepTimerDefaults.FADE_DURATION_SECONDS }
                    .distinctUntilChanged(),
                dataStore.data
                    .map { it[SleepTimerSongFinishKey] ?: SleepTimerDefaults.LET_SONG_FINISH }
                    .distinctUntilChanged(),
            ) { fade, seconds, letFinish -> Triple(fade, seconds, letFinish) }
                .collectLatest(scope) { (fade, seconds, letFinish) ->
                    sleepTimer.fadeEnabled = fade
                    sleepTimer.fadeDurationMs = seconds * 1000L
                    sleepTimer.letSongFinish = letFinish
                }

            // The sleep timer on a schedule (ScheduledSleep). It looks only while music plays: as
            // the music starts, at each song, as a timer starts or stops, as a setting changes,
            // and when the window opens. Paused, nothing here runs at all. It starts this
            // service's one sleep timer, so the fade and the stop are the ones set above.
            //
            // The song changes are there for the wait. A delay counts the time the processor is
            // awake, and with audio offload on it sleeps through most of a song, so the wait for
            // the window can run long; a song change always happens awake.
            scope.launch {
                sleepScheduleServed = dataStore.data.first()[SleepScheduleLastNightKey]
                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                combine(
                    dataStore.data
                        .map {
                            ScheduledSleep.Settings(
                                on = it[SleepScheduleKey] ?: false,
                                start = ScheduledSleep.startOf(it[SleepScheduleStartKey]),
                                length = ScheduledSleep.lengthOf(it[SleepScheduleLengthKey]),
                            )
                        }
                        .distinctUntilChanged(),
                    playingNow,
                    snapshotFlow { sleepTimer.isActive },
                    songChanges,
                ) { settings, playing, _, _ -> settings.takeIf { it.on && playing } }
                    .collectLatest { settings ->
                        if (settings == null) return@collectLatest
                        while (isActive) {
                            lookAtSleepSchedule(settings)
                            delay(ScheduledSleep.untilNextLook(ZonedDateTime.now(), settings.start).toMillis())
                        }
                    }
            }

            // On the service scope, which is the player's thread: both setters read the player.
            // The length goes in first, so switching on with a new length starts on its own curve.
            combine(
                // Off while Battery use is on Saver, the switch keeping what was set (BatteryUse.fade).
                dataStore.data
                    .combine(PhoneBatterySaver.on) { prefs, phoneSaver -> BatteryUse.fade(prefs[TransitionFadeKey] ?: false, prefs.batteryMode(phoneSaver)) }
                    .distinctUntilChanged(),
                dataStore.data
                    .map { it[TransitionFadeSecondsKey] ?: TransitionFadeEnvelope.DEFAULT_SECONDS }
                    .distinctUntilChanged(),
                // AutoMix carries each song into the next by itself, and the fade would only dip it;
                // so does Crossfade, wherever it is on.
                automixWanted(),
                crossfadeWanted(),
            ) { fade, seconds, automixOn, crossfade -> (fade && !automixOn && crossfade == null) to seconds }
                .collectLatest(scope) { (fade, seconds) ->
                    transitionFade.fadeMs = TransitionFadeEnvelope.fadeMsFor(seconds)
                    if (transitionFade.enabled == fade) return@collectLatest
                    transitionFade.enabled = fade
                    // The fade steps the volume from this thread. Under offload the player sleeps
                    // while the hardware plays out a long buffer and lets go of its wake lock, so
                    // the steps stop with the CPU and a fade can stay low or jump. Offload goes
                    // off while this is on, as it does for spatial audio.
                    applyOffload()
                }

            combine(
                currentFormat,
                dataStore.data
                    .map { it[AudioNormalizationKey] ?: true }
                    .distinctUntilChanged()
            ) { song, normalizeAudio ->
                song to normalizeAudio
            }.collectLatest(scope) { (song, normalizeAudio) ->
                val (id, format, isLocal) = song
                castNormalizeAudio = normalizeAudio
                normalizeAudioOn = normalizeAudio
                if (id != null) knownLoudness.remember(id, format?.loudnessDb)
                // The last song's row, read again just as the next one began: the level the new
                // song started at (levelAtSongStart) stays. Its own row is on its way.
                if (id != currentMediaMetadata.value?.id) return@collectLatest
                // The loudness kept for the song while its row has none yet: the stream's answer is
                // in hand a moment before its row is written (KnownLoudness). The rule is in
                // Normalization, which AutoMix also asks about the next song.
                val loudness = format?.loudnessDb ?: id?.let { knownLoudness[it] }
                val level = Normalization.factor(loudness, isLocal, normalizeAudio)
                // At once for the song's first level and with the switch just turned. A loudness
                // that comes once the song is heard, from its stream fetched again or a download,
                // ramps there (LoudnessRamp): it used to jump, by as much as 13 dB.
                val sameSong = id != null && id == leveledId && normalizeAudio == leveledWith
                leveledId = id
                leveledWith = normalizeAudio
                levelTo(level, ramp = LoudnessRamp.ramps(sameSong, exoPlayer.isPlaying, exoPlayer.currentPosition))
                if (Unreleased.AUTOMIX) {
                    // AutoMix's stage scales the song playing by this as well, from the moment its
                    // row is written, as the volume does: not at the player's next event.
                    automixNormalizeId = format?.id
                    automix?.levelsChanged(normalizationSettingChanged = false)
                }
            }

            // AutoMix: the setting, and what it needs to know as it changes. Only with the flag.
            if (Unreleased.AUTOMIX) {
                if (Unreleased.AUTOMIX_EDITOR) {
                    dataStore.data.map { it[MixQueueLinksKey] ?: emptySet() }.distinctUntilChanged()
                        .collectLatest(scope) { links ->
                            mixQueueLinks = links
                            refreshMix()
                        }
                    // What each change came to, so its pill names it from then on.
                    automix?.decided?.collect(scope) { decided ->
                        if (decided != null) withContext(Dispatchers.IO) { MixStores.heardChange(this@MusicService, decided.pair, decided.choice) }
                    }
                }
                // One stage for both, in the chain while either is on. With Mix, AutoMix is on only
                // for a queue from a playlist whose Mix switch is on, which keeps Crossfade out of it.
                combine(automixWanted(), crossfadeWanted()) { on, crossfade -> on to crossfade }
                    .collectLatest(scope) { (on, crossfade) ->
                        automix?.setModes(on, crossfade, mixPlaylist = Unreleased.AUTOMIX_EDITOR && on)
                        // Offload skips the chain, the stage with it.
                        applyOffload()
                    }
                dataStore.data.map { it[AudioNormalizationKey] ?: true }.distinctUntilChanged()
                    .collectLatest(scope) { on ->
                        automixNormalizeAudio = on
                        automix?.levelsChanged(normalizationSettingChanged = true)
                    }
                playerVolume.collectLatest(scope) { automix?.levelsChanged(normalizationSettingChanged = false) }
                if (BuildConfig.DEV_BUILD) {
                    dataStore.data.map { it[AutomixStyleKey] }.distinctUntilChanged()
                        .collectLatest(scope) { name -> automixForcedStyle = name?.let { runCatching { Style.valueOf(it) }.getOrNull() } }
                }
            }


            // network connectivity
            try {
                connectivityObserver.unregister()
            } catch (e: UninitializedPropertyAccessException) {
                // lol
            }
            // A new network is a new public address: the addresses kept name the old one, and a
            // pooled connection to a stream server is on the old link. See StreamAddresses.forgetAll.
            connectivityObserver = NetworkConnectivityObserver(this@MusicService) {
                lastNetworkChangeAt = SystemClock.elapsedRealtime()
                streamAddresses.forgetAll()
                runCatching { playerStreamClient.connectionPool.evictAll() }
                runCatching { SabrOver.forgetConnections() }
                // For Report a problem: the connection and the battery as they are now. See PhoneState.
                runCatching { Log.i(TAG, "PHONE: ${PhoneState.read(this@MusicService).describe()}") }
            }
            runCatching { Log.i(TAG, "PHONE: ${PhoneState.read(this@MusicService).describe()}") }

            offloadScope.launch {
                connectivityObserver.networkStatus.collect { isConnected ->
                    isNetworkConnected.value = isConnected

                    if (isConnected && waitingForNetworkConnection.value) {
                        clearNetworkWait()
                        withContext(Dispatchers.Main) {
                            // Only resume something that actually stalled. A flag that outlived its
                            // fault used to mean music starting by itself out of a pocket at the
                            // next network change.
                            if (activePlayer.playbackState == STATE_IDLE) {
                                activePlayer.prepare()
                                activePlayer.play()
                            }
                        }
                    }
                }
            }

            // Last, once everything above is watching: a queue resumed here used to start before
            // any of it, so its first moments played at full volume with no normalisation, and
            // spatial audio then restarted it to switch the renderer on.
            if (!qbInit.value) {
                initQueue(onlyIfNeeded = true)
                resumeOnLaunchIfAsked()
            }
        }
    }


// Library functions

    /**
     * Songs whose related lookup has failed, and when to allow another try.
     *
     * hasRelatedSongs is a COUNT over related_song_map, so a failed lookup writes nothing and
     * leaves the song looking exactly like one that has never been tried. Under a block that meant
     * two requests per play, on every play, forever, against the endpoint that is already
     * refusing us. Remembering the failure for a while is what stops it. In memory on purpose:
     * this is a "do not hammer it right now" note, not a fact about the song, and it should not
     * outlive the process.
     */
    private val relatedLookupFailures = FailureMemo(RELATED_RETRY_COOLDOWN_MS)

    /**
     * What each play knew about itself when it started: where its queue came from, how many songs
     * had autoplayed before it, and the wall clock. Read back when its stats arrive, because by then
     * the queue may already be a different one. Whether it sounded and how it is being left (an
     * error it stopped on, the transition that moved on from it) are kept on it too, see [PlayEnd].
     */
    private class StartInfo(
        val origin: Int,
        val originSlot: Int,
        val queueId: Long,
        val learn: Boolean,
        val autoplayDepth: Int,
        val runId: Long,
        val tappedAt: Long?,
        /** Someone else's song in a listening room or in the queue it left ([roomTeaches]): not for YouTube's history either. */
        val someoneElses: Boolean,
        /** Played in a listening room with Keep rooms in my history off: kept nowhere, as under Pause listen history. */
        val roomOff: Boolean = false,
    ) : PlayEnd() {
        /** When and where sound first came out, set when the row is opened, not when the item was loaded. */
        @Volatile var startedAt: Long = 0L
        @Volatile var startPositionMs: Long = 0L
        /** Running total written at each checkpoint; only ever grows, so a rewind cannot erase it. */
        @Volatile var accumulatedPlayedMs: Long = 0L
        /** Where the last checkpoint (or the last seek) left the position, to measure forward progress from. */
        @Volatile var lastCheckpointPositionMs: Long = 0L
        /** The open listen row for this play: 0 until its insert has run, and completed for whoever waits. */
        @Volatile var rowId: Long = 0L
        val rowReady = kotlinx.coroutines.CompletableDeferred<Long>()
        /** What its sound came out of, an OutputKind code, read when its row opened (0.13.5's recorder). */
        @Volatile var output: Int = OutputKind.UNKNOWN
    }
    /** The plays being followed, by song, and how each one is being left. */
    private val plays = PlayBook<StartInfo>()
    /** media3's reports of a play it has just reported, left out (onPlaybackStatsReady). */
    private val doubleReports = DoubleReports()
    private fun currentStart(mediaId: String): StartInfo? =
        castPlay?.takeIf { isCasting && it.songId == mediaId }?.info ?: plays.current(mediaId)

    /** Set by anything that is the listener choosing a song, read and cleared by the next transition. */
    @Volatile var userChoicePending = false
        set(value) {
            field = value
            // A choice made now is one of its own, whatever loaded under the song playing before it.
            if (value) choiceCarriedOn = false
        }

    /**
     * Set when the queue a choice loaded went in under the song already playing (carriedOnInto),
     * which makes no transition: the choice's mark is still pending, and the transition that
     * follows only moves on from that song. The adaptive queue then reads that leave by its reason,
     * where a pending choice made it a tap on another song and a skip of it was lost. Cleared by the
     * next transition.
     */
    @Volatile private var choiceCarriedOn = false
    /** The tap that started the queue being set up, handed to the listen it produces. */
    @Volatile var pendingTap: Long? = null
    /** An origin for the next play that no queue carries: a system resumption, a play from outside. */
    @Volatile var pendingOrigin: PlayOrigin? = null
    private val lastKnownPosition = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var checkpointJob: kotlinx.coroutines.Job? = null
    private var volumeReceiverRegistered = false
    private var lastRepeatMode = Player.REPEAT_MODE_OFF

    /** What the last radio hop was seeded from, so two hops running never use the same song. */
    @Volatile private var lastRadioSeed: String? = null

    /**
     * The last radio asked for at the end of an album (EndlessQueue): which run of which queue,
     * and the song it was asked from. Kept from the moment it is asked, so an album is asked once
     * for each end it has; forgotten when the ask brought nothing back or its answer was dropped,
     * so the next song change asks again (26 Nov 2026). Main thread.
     */
    private var endRadioAsked: EndlessQueue.Asked? = null

    /** How far back to look for a finished song when seeding the next radio hop. */
    private val radioAnchorLookback = 10

    /**
     * Where in the queue the last transition landed, so that going backwards can be told from
     * going forwards. Both arrive as the same seek.
     */
    private var lastQueueIndex = -1
    private var autoplayRun = 0

    /**
     * Songs whose related lookup is running right now.
     *
     * recoverSong is launched on every resolve of the data source, and one play can resolve more
     * than once, so two lookups for the same song used to run side by side: both saw no related
     * rows, both fetched, both wrote. On a fresh install five plays left 224 rows of which 109 were
     * duplicates, each seed's list written twice in YouTube's slightly different second ordering.
     */
    private val relatedInFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * Songs recoverSong has nothing left to do for, for as long as this service lives.
     *
     * The data source resolves once per 512 KB chunk rather than once per song, and every resolve
     * launches recoverSong, so an hour of streaming runs it on the order of a hundred times. Only
     * the network half was guarded. Everything above it ran on every chunk: the song read through
     * a relation Flow (a Room observer added and dropped again each time), a hop to the main thread
     * to find it in the queue, and two more queries for its length and its related list, all to
     * get the same answers the first chunk already had, and all with the screen off.
     *
     * An id goes in only once both halves are really done: the length is known, and the related
     * list is there and not being refreshed, or a fetch has just written it. A song whose length is
     * still unknown, whose lookup failed, or whose lookup is still running for an earlier chunk is
     * left out, so the next chunk tries again exactly as it always did. A stale list that the day's
     * refresh budget or the throttle turned away counts as done: the refresh is rationed anyway,
     * and it waits for a later run of the service instead of asking again on every chunk. So does a
     * fetch that came back with no related songs at all: it writes no rows, so until now the next
     * chunk found none and made both requests to YouTube again. In memory on purpose, like the
     * failure memo: it is a note about work already done in this process, not a fact about the
     * song.
     */
    private val recoverySettled: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * What a resolve owes recoverSong, by song, until the song is the one playing and the player
     * is ready to play it: see [recoverWhenPlaying]. With the answer of the resolve's own walk,
     * when it made one, so that the song's length is not asked for again.
     */
    private val recoveryOwed = ConcurrentHashMap<String, OwedRecovery>()

    private class OwedRecovery(val playbackData: YTPlayerUtils.PlaybackData?)

    /**
     * recoverSong for [mediaId], once it is the song playing and the player is ready to play it
     * (STATE_READY): paid by onEvents.
     *
     * A song is resolved before it starts, and its next, related and Last.fm requests went out
     * right then, beside the song's own /player, n step, check and first bytes. A song loaded
     * ahead (the next one once the one playing is loaded to its end, a preload, or the next song
     * SABR reads ahead, resolved with ahead) had them before it played at all, and whether or not
     * it ever did.
     */
    private fun recoverWhenPlaying(mediaId: String, playbackData: YTPlayerUtils.PlaybackData?) {
        if (mediaId in recoverySettled) return
        recoveryOwed.merge(mediaId, OwedRecovery(playbackData)) { kept, new -> if (new.playbackData != null) new else kept }
        // Paid at once when the song plays already, opened again partway through.
        scope.launch { payOwedRecovery() }
    }

    /** Pays what is owed to the song playing, when the player is ready to play it. Main thread. */
    private fun payOwedRecovery() {
        if (recoveryOwed.isEmpty()) return
        val player = activePlayer
        if (player.playbackState != Player.STATE_READY) return
        val id = player.currentMediaItem?.mediaId ?: return
        val owed = recoveryOwed.remove(id) ?: return
        offloadScope.launch { recoverSong(id, owed.playbackData) }
    }

    /** Forgets what is owed to songs that are no longer ahead in the queue. Main thread. */
    private fun forgetOwedRecoveryBehind() {
        if (recoveryOwed.isEmpty()) return
        val player = activePlayer
        recoveryOwed.keys.removeIf { player.findNextMediaItemById(it) == null }
    }

    /**
     * Returns once the player is not loading a song to start it (STATE_BUFFERING), or after
     * [NEW_SONG_WAIT_MS] at most: for requests that can wait a few seconds and that went out beside
     * a new song's own. Looked at every half second while a song loads, and not at all otherwise.
     */
    private suspend fun afterSongStarts() {
        kotlinx.coroutines.withTimeoutOrNull(NEW_SONG_WAIT_MS) {
            while (withContext(Dispatchers.Main) { activePlayer.playbackState == Player.STATE_BUFFERING }) delay(500)
        }
    }

    private suspend fun recoverSong(mediaId: String, playbackData: YTPlayerUtils.PlaybackData? = null) {
        if (mediaId in recoverySettled) return
        val song = database.song(mediaId).first()
        val mediaMetadata = withContext(Dispatchers.Main) {
            activePlayer.findNextMediaItemById(mediaId)?.metadata
        } ?: return
        val duration = song?.song?.duration?.takeIf { it != -1 }
            ?: mediaMetadata.duration.takeIf { it != -1 }
            ?: (playbackData?.videoDetails ?: YTPlayerUtils.playerResponseForMetadata(StandInMemory.idFor(mediaId))
                .getOrNull()?.videoDetails)?.lengthSeconds?.toInt()
            ?: -1
        database.query {
            // Looked up again here: the listen log inserts a song the moment it starts playing,
            // with whatever length it had, and an insert is ignored if the row already exists.
            val existing = songDurationSec(mediaId)
            if (existing == null) insert(mediaMetadata.copy(duration = duration))
            else if (existing == -1 && duration != -1) setSongDuration(mediaId, duration)
        }
        // A podcast episode (Unreleased.PODCASTS): its length and its row, and no similar songs from Last.fm or
        // ListenBrainz and no related lookup. It is recommended from nothing, and with nothing.
        if (Unreleased.PODCASTS && (episode(mediaId, mediaMetadata) ||
                playbackData?.videoDetails?.musicVideoType == MUSIC_VIDEO_TYPE_PODCAST_EPISODE)
        ) {
            if (duration != -1) recoverySettled.add(mediaId)
            return
        }
        // Last.fm's similar tracks, when similar songs come from Both or Last.fm only. Asked first
        // because YouTube's lookup below returns early when it fails, and the two do not depend on
        // each other. YouTube's is still fetched either way: Quick picks and the version links
        // come from it whichever source the engine reads. ListenBrainz's in their place with
        // Unreleased.LB_SIMILAR, asked about the same song by the same names.
        val similarTitle = song?.song?.title ?: mediaMetadata.title
        val similarArtist = mediaMetadata.artists.firstOrNull()?.name
        val similarDone = !asksLastFm ||
            if (Unreleased.LB_SIMILAR) listenBrainzSimilar.ensure(mediaId, similarTitle, similarArtist)
            else lastFmSimilar.ensure(mediaId, similarTitle, similarArtist)
        // A list is fetched once, and fetched again after 90 days for at most ten seeds a day,
        // never while YouTube is throttling us. A legacy list of unknown age (fetchedAt 0) stays.
        val fetchedAt = database.relatedFetchedAt(mediaId)
        val refresh = fetchedAt != null && fetchedAt > 0 &&
            System.currentTimeMillis() - fetchedAt > RELATED_STALE_MS && !Throttle.isBlocked && takeRelatedRefreshBudget()
        var relatedDone = fetchedAt != null && !refresh
        if ((fetchedAt == null || refresh) && relatedLookupFailures.none(mediaId) &&
            relatedInFlight.add(mediaId)
        ) try {
            val relatedEndpoint = YouTube.next(WatchEndpoint(videoId = mediaId)).getOrNull()?.relatedEndpoint
                ?: return relatedLookupFailures.note(mediaId)
            val relatedPage = YouTube.related(relatedEndpoint).getOrNull()
                ?: return relatedLookupFailures.note(mediaId)
            // Only the page's related shelf (other performances are split off in YouTube.related),
            // and never a version of the seed itself, which that shelf still sometimes carries.
            // This graph is what Quick picks is built from, so anything let in here gets
            // recommended.
            val seedTitle = song?.song?.title ?: mediaMetadata.title
            val fetchedAt = System.currentTimeMillis()
            // Never an episode either (Unreleased.PODCASTS). The same rule as a file's list (RelatedShelf).
            val related = RelatedShelf.kept(relatedPage.songs, mediaId, seedTitle)
            database.transaction {
                // Checked again here, on the serial transaction executor, so two lookups that
                // raced past the check above still write the list once. The in-flight set stops
                // most of them fetching at all; this is what makes it exact.
                if (refresh) deleteRelated(mediaId) else if (hasRelatedSongs(mediaId)) return@transaction
                related
                    .map(SongItem::toMediaMetadata)
                    .onEach(::insert)
                    .map {
                        RelatedSongMap(
                            songId = mediaId,
                            relatedSongId = it.id,
                            fetchedAt = fetchedAt,
                        )
                    }
                    .forEach(::insert)
                // YouTube's own word on which ids are versions of this song. No songs are inserted
                // for them: the engine only needs to know they are not candidates.
                insertVersionMap(relatedPage.otherPerformances.map { SongVersionMap(songId = mediaId, versionId = it.id, fetchedAt = fetchedAt) })
            }
            relatedDone = true
        } finally {
            relatedInFlight.remove(mediaId)
        }
        // Both writes above are queued on Room's executors, not awaited. That is enough to call
        // the song settled: a queued write either lands or takes the process down with it, and
        // another chunk could only queue the same writes again.
        if (duration != -1 && relatedDone && similarDone) recoverySettled.add(mediaId)
    }

    /**
     * [shown] is the song on screen, from the player's own heart and library buttons. After a
     * cold start that is the saved queue's song, while the player, which currentSong follows,
     * holds nothing yet: the heart took the tap and changed nothing. Without it (the
     * notification's buttons, which exist only while the player holds a song) it is the
     * player's song as before. The row is read as it is now, so two quick taps are two toggles.
     */
    fun toggleLibrary(shown: String? = null) {
        database.query {
            (shown ?: currentSong.value?.song?.id)?.let { songRow(it) }
                // An episode is kept in its podcast, not among the songs (Unreleased.PODCASTS): the library button puts
                // none in, and one put in before podcasts came still comes out.
                ?.takeUnless { Unreleased.PODCASTS && it.inLibrary == null && episode(it.id) }
                ?.let {
                    // Out of the library takes the like with it: an unlike, recorded before the write (0.13.5).
                    if (it.inLibrary != null) ActivityLog.unlikeNow(this@MusicService, this, it.id)
                    update(it.toggleLibrary())
                }
        }
    }

    /** See [toggleLibrary] for [shown]. The widget's heart comes here too, naming the song it shows. */
    fun toggleLike(shown: String? = null) {
        database.query {
            // An episode is played and marked, never liked (Unreleased.PODCASTS): the player's hearts and menu, the
            // notification, the car and the widget give it none, and a like it had before podcasts came can still be
            // taken back. That teaches the queue nothing either.
            val anEpisode = Unreleased.PODCASTS && (shown ?: currentSong.value?.song?.id)?.let { episode(it) } == true
            (shown ?: currentSong.value?.song?.id)
                ?.takeUnless { anEpisode && songRow(it)?.liked != true }
                ?.let { turnLike(it, downloadUtil, context = this@MusicService) }?.let { song ->
                    // A like is the clearest thing anyone says by pressing something, so the far end of
                    // the queue gets the reach a skip gets, and two picks like the song. Taken back, it
                    // puts nothing in, even in the second a pass waits.
                    if (song.id == currentSong.value?.song?.id && !anEpisode) {
                        val liked = song.liked
                        scope.launch {
                            // A song someone else put in a listening room's queue: the like is kept in Liked songs, and the
                            // queue takes nothing from it (WhoAdded).
                            if (roomTeaches(song.id) == false) return@launch
                            if (liked) heard.liked(song.id) else heard.unliked(song.id)
                            adaptiveChanged()
                            if (liked) replanQueueTail(strong = true, like = true)
                        }
                    }
                }
        }
    }

    /**
     * Dislike on the phone's media controls (Unreleased.DISLIKE): what the menus' Dislike does, to the song
     * playing, which is then passed over as any song kept from playing is (toggleDontPlay, DislikePlan).
     * The button is drawn again by the songs-not-to-play collector in onCreate, once the database has the
     * change: drawn here, it read the list as it was before the tap.
     */
    fun toggleDislike() {
        if (!Unreleased.DISLIKE) return
        val metadata = activePlayer.currentMetadata ?: return
        if (metadata.isLocal) return
        val held = ContentFilter.current.dontPlay.has(metadata.id)
        val liked = currentSong.value?.song?.takeIf { it.id == metadata.id }?.liked == true
        toggleDontPlay(this, database, metadata, held, downloadUtil, liked)
    }

    fun toggleStartRadio() {
        val mediaMetadata = activePlayer.currentMetadata ?: return
        playQueue(YouTubeQueue.radio(mediaMetadata), isRadio = true, radioAsked = true)
    }


// Queue

    /**
     * Play a queue.
     *
     * @param queue Queue to play.
     * @param playWhenReady
     * @param shouldResume Set to true for the player should resume playing at the current song's last save position or
     * false to start from the beginning.
     * @param replace Replace media items instead of the underlying logic
     * @param title Title override for the queue. If this value us unspecified, this method takes the value from queue.
     * If both are unspecified, the title will default to "Queue".
     */
    fun playQueue(
        queue: Queue,
        playWhenReady: Boolean = true,
        shouldResume: Boolean = false,
        replace: Boolean = false,
        isRadio: Boolean = false,
        title: String? = null,
        origin: PlayOrigin = PlayOrigin.UNKNOWN,
        originSlot: Int = -1,
        tappedAt: Long? = null,
        /** The card's row was the one built under the Discover chip, as Home knew it at the tap (NeverHeardQueue.isPick). */
        discoverRow: Boolean = false,
        /**
         * Start radio, asked for on a song, whose queue is the one a card's tap starts: in a listening room a whole start,
         * where a song tapped plays next and now (RoomTap).
         */
        radioAsked: Boolean = false,
    ) {
        // Radio was already a flag; it is also an origin, and the more useful of the two.
        val playOrigin = if (origin == PlayOrigin.UNKNOWN && isRadio) PlayOrigin.RADIO else origin
        // A tap that starts a queue is the listener choosing, and it begins a run: one play of
        // one queue. Queue ids name a title and are reused, so the run is what learning keys on.
        userChoicePending = true
        pendingTap = tappedAt
        val runId = System.currentTimeMillis()

        // do not use scope.launch ... it breaks randomly... why is this bug back???
        CoroutineScope(Dispatchers.Main).launch {
            // This coroutine is not a child of anything onDestroy cancels, so it checks
            // `destroyed` itself before touching the queue board or the player: here, because the
            // body runs on a later turn of the main loop than the launch, and QueueStart does
            // after each point where it suspends.
            if (destroyed) return@launch
            // On the phone in control of a listening room, a song tapped plays next and now, and the room's queue stays
            // after it (RoomTap): the queue playing is kept, and nothing below, which starts a new one, is for it.
            if (roomTap(queue, radioAsked, origin, playWhenReady)) return@launch
            queuePlaylistId = queue.playlistId
            // Whatever the last start left unsaid is for that start alone.
            radioStopped.value = null
            radioFromInterTune.value = null
            // And a whole list or a radio there keeps the songs put in by hand that have not played (roomStartEnds).
            val roomStart = roomStartBegins()
            Log.d(TAG, "playQueue: Resolving additional queue data...")
            // Before the queue loads, whose song changes are this start's: the stop on a song not
            // to play or a blocked artist's is the queue before's, and a list's Play or Shuffle
            // starts on a song nobody picked (DontPlaySkip).
            letGoOfBlockedStop()
            unpickedStart = if (DontPlaySkip.startIsPick(queue)) 0L else runId
            try {
                queueStart.run(
                    queue = queue,
                    playWhenReady = playWhenReady,
                    shouldResume = shouldResume,
                    replace = replace,
                    isRadio = isRadio,
                    title = title,
                    origin = playOrigin.code,
                    originSlot = originSlot,
                    runId = runId,
                    // Play next or Add to queue with no queue to go to: every song is the listener's,
                    // a song not to play among them as well (DontPlay).
                    byHand = Unreleased.ARTIST_BLOCK && playOrigin == PlayOrigin.QUEUE,
                    // Only a queue this tap starts is linked to its Mix playlist, or unlinked, and
                    // before its first song starts, so Mix's stage is in the chain for that song.
                    // Linked after the start, the first song played without it and its change into
                    // the second stayed plain; a start dropped for a newer tap, or whose answer
                    // failed, never gets here and leaves the queue that plays as it was.
                    beforeStart = { if (Unreleased.AUTOMIX_EDITOR) linkMixQueue((queue as? ListQueue)?.mixPlaylistId) },
                    neverHeard = NeverHeardQueue.isPick(playOrigin, discoverRow),
                    // Smart Shuffle: the queue linked to the list it came from, or to none, and on in its run when a
                    // song was picked from a list while it showed; before the first song starts, as Mix's link.
                    smartStart = { keep -> if (Unreleased.SMART_SHUFFLE) linkSmartQueue((queue as? ListQueue)?.smartList, keep) },
                )
            } catch (e: Exception) {
                reportException(e)
                val why = stoppedWhy(e)
                if (why == null) {
                    Toaster.show(this@MusicService, ErrorText.withoutAddresses("plr: ${e.message}"), Toast.LENGTH_LONG)
                } else {
                    // Plain words instead of the exception (the pale vow's "plr: Client
                    // request(POST https://music.youtube.com/youtubei/v1..."), and the queue sheet
                    // says the rest under the song left alone, with the button that fixes it.
                    Toaster.show(this@MusicService, getString(why.title), Toast.LENGTH_LONG)
                    radioStopped.value = queueBoard.getCurrentQueue()
                        ?.takeIf { queue.preloadItem != null && it.title == QueueStart.PRELOAD_TITLE }
                        ?.let { alone ->
                            RadioStopped(alone.id, why.kind) {
                                playQueue(
                                    queue,
                                    playWhenReady = playWhenReady,
                                    shouldResume = shouldResume,
                                    replace = replace,
                                    isRadio = isRadio,
                                    title = title,
                                    origin = origin,
                                    originSlot = originSlot,
                                    discoverRow = discoverRow,
                                    // The radio asked for again: in a room too, not a song tapped (RoomTap).
                                    radioAsked = true,
                                )
                            }
                        }
                }
            }
            // The steps stop where they are when the service is torn down under them.
            if (destroyed) return@launch
            // What a room's start kept goes back in where it landed, loaded or failed, once no later start will.
            roomStart?.let(::roomStartEnds)

            Log.d(TAG, "playQueue: Queue additional data resolution complete")
        }
    }

    /** The whole starts made in a room still waiting for an answer, and what they kept: see RoomTap.Starts. Main thread. */
    private val roomStarts = RoomTap.Starts<MultiQueueObject, MediaMetadata>()

    /**
     * A song tapped on the phone in control of a listening room (RoomTap): put in right after the song playing, or moved
     * there when it is further on in the queue already, and played, every song after it where it was. The room hears of
     * it as of any song change (TogetherSession's listener). False when this is no such tap, and the start goes on as
     * ever: outside a room, on a phone that follows someone, for a whole list or a radio asked for, and while the player
     * holds nothing to keep. Main thread.
     */
    private fun roomTap(queue: Queue, radioAsked: Boolean, origin: PlayOrigin, playWhenReady: Boolean): Boolean {
        if (together.value?.following != false || !qbInit.value) return false
        val song = RoomTap.songOf(queue, radioAsked) ?: return false
        val q = queueBoard.getCurrentQueue() ?: return false
        val player = activePlayer
        if (player.currentMediaItem == null || q.getSize() == 0) return false
        // This tap is the last one: a start still waiting for its answer would load over it.
        queueStart.drop()
        val (from, kept) = roomStarts.tap()
        letGoOfBlockedStop()
        unpickedStart = 0L
        val current = player.currentMediaItemIndex
        val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        val at = when (val step = RoomTap.step(ids, current, song.id)) {
            RoomTap.Step.Playing -> null
            is RoomTap.Step.Move -> step.to.also {
                if (step.from != step.to) {
                    queueBoard.moveSong(step.from, step.to)
                    player.moveMediaItem(step.from, step.to)
                }
            }
            is RoomTap.Step.Insert -> step.at.also {
                noteByHand(q, listOf(song.id))
                queueBoard.addSongsToQueue(q, it, listOf(song))
            }
        }
        if (at != null) {
            // Its listen is the tap's, from where it was tapped; the queue keeps its own origin.
            if (origin != PlayOrigin.UNKNOWN) pendingOrigin = origin
            player.seekTo(at, (queue as? ListQueue)?.position ?: 0L)
        } else {
            // The song playing plays on: no song change will read the mark.
            userChoicePending = false
            pendingTap = null
        }
        // A whole start still waiting, dropped for this tap: what it kept goes on after the song tapped.
        putBackRoomSongs(from, kept)
        player.prepare()
        player.playWhenReady = playWhenReady
        Log.i(TAG, "Room: a song tapped plays ${if (at == null) "on" else "next and now, the queue after it as it was"}")
        return true
    }

    /**
     * A start in a room: its number, and the songs put in by hand ahead in the queue playing kept for it (RoomTap.Starts),
     * while this phone is in control of a room; null otherwise. Main thread.
     */
    private fun roomStartBegins(): Long? {
        val q = queueBoard.getCurrentQueue()
        val inRoom = together.value?.following == false && q != null && activePlayer.currentMediaItem != null
        return roomStarts.begin(q.takeIf { inRoom }, if (inRoom && q != null) handAddedIn(q, playing = true) else null)
    }

    /** The start numbered [n] has loaded, or failed: what the room's starts kept goes back, when it is the last of them. */
    private fun roomStartEnds(n: Long) {
        val (from, kept) = roomStarts.end(n) ?: return
        putBackRoomSongs(from, kept)
    }

    /** The songs put in by hand after the song playing in [q] (RoomTap.handAdded): the player's place when [playing], else the queue's. */
    private fun handAddedIn(q: MultiQueueObject, playing: Boolean): List<MediaMetadata> {
        if (q.getSize() == 0) return emptyList()
        val at = if (playing) activePlayer.currentMediaItemIndex else q.getQueuePosShuffled()
        return RoomTap.handAdded(q.getCurrentQueueShuffled(), at, heard.byHandIn(q.id, q.runId)) { it.id }
    }

    /**
     * The songs put in by hand that a room's whole start left out of the queue playing now, [kept] from the queue the
     * room played, [from], and those put into it while the start waited, go back in right after the song playing, in
     * their order, put in by hand there too; and out of [from], so that they are not waiting there twice. Said once.
     */
    private fun putBackRoomSongs(from: MultiQueueObject?, kept: List<MediaMetadata>) {
        val now = queueBoard.getCurrentQueue() ?: return
        if (activePlayer.currentMediaItem == null) return
        val waited = from?.takeIf { it !== now && queueBoard.getAllQueues().any { q -> q === it } }?.let { handAddedIn(it, playing = false) }.orEmpty()
        val all = kept + waited.filter { w -> kept.none { it === w } }
        val current = activePlayer.currentMediaItemIndex
        val back = RoomTap.toPutBack(all, now.getCurrentQueueShuffled().drop(current + 1), activePlayer.currentMediaItem?.mediaId) { it.id }
        if (back.isEmpty()) return
        noteByHand(now, back.map { it.id })
        queueBoard.addSongsToQueue(now, now.playNextIndex(current).coerceIn(0, now.getSize()), back)
        if (from != null && from !== now) queueBoard.takeOut(from, back)
        Log.i(TAG, "Room: ${back.size} songs put in by hand go on after the new start's first song")
        Toaster.show(this, resources.getQuantityString(R.plurals.together_kept_added, back.size, back.size))
    }

    /** The songs put in with Play next that have not played yet. Main thread. See [PlayNextWaiting]. */
    private val playNextWaiting = PlayNextWaiting()

    /** The queue board and the player as the steps of playQueue use them. See [QueueStart]. */
    private val queueStart = QueueStart(object : QueueStart.Target {
        override val destroyed get() = this@MusicService.destroyed

        override val untitled get() = getString(R.string.queue)

        override suspend fun boardReady() {
            if (!qbInit.value) initQueue(onlyIfNeeded = true)
        }

        override fun addQueue(
            title: String,
            items: List<MediaMetadata>,
            shuffled: Boolean,
            replace: Boolean,
            startIndex: Int,
            continuationEndpoint: String?,
            startFirst: Boolean,
        ) = queueBoard.addQueue(
            title,
            items,
            shuffled = shuffled,
            replace = replace,
            continuationEndpoint = continuationEndpoint,
            startIndex = startIndex,
            startFirst = startFirst,
        )

        override val shuffleOn: Boolean
            get() = if (activePlayer.currentMediaItem != null) activePlayer.shuffleModeEnabled
            else queueBoard.getCurrentQueue()?.shuffled == true

        override val smartShuffleOn: Boolean
            get() = Unreleased.SMART_SHUFFLE && smartOn.value

        override fun playNextWaiting(): PlayNextWaiting.Taken? {
            if (!Unreleased.PLAY_NEXT_STAYS) return null
            return runCatching {
                val q = queueBoard.getCurrentQueue()
                // The player's place while it holds the queue; before play after a restart, the
                // queue's own, as Play next goes by (MultiQueueObject.playNextIndex).
                val current = if (activePlayer.currentMediaItem != null) activePlayer.currentMediaItemIndex else q?.getQueuePosShuffled() ?: -1
                playNextWaiting.take(q, current)
            }.onFailure { Log.w(TAG, "Could not read the songs waiting after Play next", it) }.getOrNull()
        }

        override fun keepPlayNext(queue: MultiQueueObject, taken: PlayNextWaiting.Taken) {
            runCatching {
                val kept = queueBoard.putInAfterStart(queue, PlayNextWaiting.toKeep(taken.songs, queue.getCurrentSong()?.id))
                if (taken.from !== queue) queueBoard.takeOut(taken.from, taken.songs)
                playNextWaiting.movedTo(queue, kept)
                // Still put in by hand in the new queue's run, so a song not to play among them plays.
                if (Unreleased.ARTIST_BLOCK) noteByHand(queue, kept.map { it.id })
                Log.d(TAG, "playQueue: ${kept.size} songs put in with Play next go on after the picked song")
            }.onFailure { Log.w(TAG, "Could not keep the songs put in with Play next", it) }
        }

        override fun putInByHand(queue: MultiQueueObject, ids: List<String>) {
            runCatching { noteByHand(queue, ids) }.onFailure { Log.w(TAG, "Could not note the songs put in by hand", it) }
        }

        override suspend fun songsReady(title: String) = queueBoard.songsReady(title)

        override fun hasQueue(title: String) = queueBoard.masterQueues.any { it.title == title }

        override fun dropQueue(title: String) {
            queueBoard.masterQueues.firstOrNull { it.title == title }?.let { queueBoard.deleteQueue(it) }
        }

        override fun renameQueue(queue: MultiQueueObject, title: String) = queueBoard.renameQueue(queue, title)

        override fun setCurrQueue(queue: MultiQueueObject?, shouldResume: Boolean) {
            // The song a start plays first is somebody's pick (a tap, a radio started from it, a
            // room's song): asked of YouTube even if it was set aside as gone, once for the start,
            // however often the start loads it (AskedFor). Before the player has it.
            queue?.let { q -> q.queue.getOrNull(q.queuePos)?.let { askedSongs.asked(it.id, start = q.runId.takeIf { run -> run != 0L }) } }
            queueBoard.setCurrQueue(queue, shouldResume)
        }

        override fun start(playWhenReady: Boolean) {
            // The player a queue was just loaded into, on the phone or on a receiver: [player]
            // hears of it a turn later.
            activePlayer.prepare()
            activePlayer.playWhenReady = playWhenReady
        }

        override val wantsToPlay get() = QueueStart.wantsToPlay(activePlayer.playWhenReady, stoppedByError)

        override suspend fun storedRelated(seed: MediaMetadata): List<MediaMetadata> {
            // A stored song keeps none of YouTube's marks, so with explicit songs hidden there is
            // no telling which of these the switch would keep out. YouTube's page says, so that
            // listener is given that instead. The page only ever lists songs, never videos, so
            // the other switches lose nothing here.
            if (ContentFilter.current.explicit) return emptyList()
            val filter = ContentFilter.current
            return withContext(Dispatchers.IO) {
                // Nor a song the listener chose not to play, or another upload of it (DontPlay).
                runCatching { AiFilter.forQueue().recommendedSongs(filter.blocked.library(database.youtubeRelatedSongs(seed.id))).map { it.toMediaMetadata() }.filterNot(filter.dontPlay::covers) }
                    .onFailure { Log.w(TAG, "Could not read the songs related to a radio's song", it) }
                    .getOrDefault(emptyList())
            }
        }

        override suspend fun fetchRelated(seed: MediaMetadata, endpoint: BrowseEndpoint?): List<MediaMetadata> {
            // Only by the answer's own link: an answer without one is what asking again gives as
            // well. And not while YouTube is refusing us, nor for a song whose lookup failed a
            // moment ago.
            if (endpoint == null || Throttle.isBlocked || !relatedLookupFailures.none(seed.id)) return emptyList()
            val page = withContext(Dispatchers.IO) { YouTube.related(endpoint).getOrNull() }
            if (page == null) {
                relatedLookupFailures.note(seed.id)
                return emptyList()
            }
            // Kept as recoverSong keeps the list it stores: never a version of the song itself.
            // And as a radio's pages are: no song not to play either (DontPlay).
            return AiFilter.forQueue().recommendations(ContentFilter.current.queue(page.songs))
                .filterNot { SongVersions.isVersionOf(it.title, seed.title) }
                .map { it.toMediaMetadata() }
        }

        override suspend fun localRadio(seed: MediaMetadata): List<MediaMetadata> = ownRadio(seed)

        // "Bye, Summer · Radio": the word every language has already, and never the title of a
        // queue the song's own name is given to elsewhere (a song played on its own).
        override fun localRadioTitle(seed: MediaMetadata): String = "${seed.title} · ${getString(R.string.radio)}"

        override fun pickedByInterTune(queue: MultiQueueObject) {
            radioFromInterTune.value = queue.id
        }

        override suspend fun knownSongs(): HeardSet = knownSongsNow()

        override fun keepNeverHeard(queue: MultiQueueObject, heard: HeardSet?) = neverHeardQueues.set(queue.id, heard)
    })

    /**
     * Whether [s] plays with no network: a local file, a download, or a whole copy in either cache.
     * A download in a folder is in neither cache: the downloads say it has landed. The song cache's
     * copy of it used to answer for it, and a download is no longer copied there (KeptOnce). The
     * download cache too, for the moment at start before the map is read. One rule for the adaptive
     * pass and the app's own radio: the radio had its own without the downloads, and offline it
     * never picked a song downloaded into a folder.
     */
    private fun playsOffline(s: MediaMetadata): Boolean =
        s.isLocal || downloadUtil.isDownloaded(s.id) || downloadCache.holdsWhole(s.id) || playerCache.holdsWhole(s.id)

    /**
     * The app's own radio from [seed], for when YouTube gives it nothing however it is asked
     * (LocalRadio, RadioLadder): read from the phone, never the network. None in a build without
     * Unreleased.RADIO_FALLBACK, and none when the database does not answer.
     */
    private suspend fun ownRadio(seed: MediaMetadata): List<MediaMetadata> {
        if (!Unreleased.RADIO_FALLBACK) return emptyList()
        val filter = ContentFilter.current
        val youtubeOut = !isNetworkConnected.value || Throttle.isBlocked
        return withContext(Dispatchers.IO) {
            runCatching {
                val id = seed.id
                val n = LocalRadio.SIZE * 2
                // A song not to play is kept out by its row below, and here by its other uploads (DontPlay).
                fun read(block: MusicDatabase.() -> List<Song>): List<MediaMetadata> =
                    filter.blocked.library(database.readOrNull(block).orEmpty()).map { it.toMediaMetadata() }.filterNot(filter.dontPlay::covers)
                val sources = LocalRadio.Sources(
                    // With ListenBrainz in Last.fm's place (Unreleased.LB_SIMILAR) its list, and Last.fm's
                    // kept from before for a song it has none for.
                    lastFm = (if (Unreleased.LB_SIMILAR) read { radioListedFor(id, RelatedSongMap.SOURCE_LISTENBRAINZ, n) } else emptyList())
                        .ifEmpty { read { radioListedFor(id, RelatedSongMap.SOURCE_LASTFM, n) } },
                    youtube = read { radioListedFor(id, RelatedSongMap.SOURCE_YOUTUBE, n) },
                    heardWith = read { radioHeardWith(id, n) },
                    listing = read { radioListing(id, n) },
                    byItsArtists = read { radioByItsArtists(id, n) },
                    nextHop = read { radioNeighboursList(id, n) },
                )
                val now = System.currentTimeMillis()
                val inForce = database.readOrNull { exclusionsInForce(now) }.orEmpty()
                val gone = inForce.filter { it.kind == ExclusionsViewModel.KIND_SONG && it.reason == ExclusionsViewModel.REASON_GONE }
                    .mapTo(HashSet()) { it.targetId }
                // A song downloaded into a folder too: it is in neither cache (playsOffline).
                val onPhone = { s: MediaMetadata -> playsOffline(s) }
                val rules = LocalRadio.Rules(
                    keptOut = inForce.filter { it.kind == ExclusionsViewModel.KIND_SONG && it.reason != ExclusionsViewModel.REASON_GONE }
                        .mapTo(HashSet()) { it.targetId },
                    artistsKeptOut = inForce.filter { it.kind == ExclusionsViewModel.KIND_ARTIST }
                        .flatMapTo(HashSet()) { listOf(it.targetId, it.label.trim().lowercase()) },
                    // With YouTube out of reach, only what is on the phone plays.
                    plays = { s -> onPhone(s) || (!youtubeOut && s.id !in gone) },
                    chosenOnly = filter.explicit || filter.videoSongs,
                    chosen = { s -> s.liked || s.inLibrary != null || onPhone(s) },
                )
                LocalRadio.pick(seed, sources, rules)
            }.onFailure { Log.w(TAG, "Could not make a radio from the phone", it) }.getOrDefault(emptyList())
        }.also { Log.d(TAG, "Radio from the phone for ${seed.id}: ${it.size} songs") }
    }

    /**
     * Add items to queue, right after current playing item
     */
    fun enqueueNext(items: List<MediaItem>) {
        // Each asked of YouTube when it comes to play, even one set aside as gone (AskedFor).
        askedSongs.asked(items.map { it.mediaId })
        scope.launch {
            // With no queue to put them in, the songs play as a new queue: the board is down (the
            // mini player swiped away) or holds none (a fresh install, Persistent queue off after a
            // restart, every queue deleted). They used to be dropped then, under a snackbar that
            // said they went in.
            if (!qbInit.value || queueBoard.getCurrentQueue() == null) {

                // when enqueuing next when player isn't active, play as a new song
                if (items.isNotEmpty()) {
                    playQueue(
                        ListQueue(
                            title = items.first().mediaMetadata.title.toString(),
                            items = items.mapNotNull { it.metadata }
                        ),
                        // The listener put these in the queue, so the queue is what they chose.
                        origin = PlayOrigin.QUEUE,
                    )
                }
            } else {
                // enqueue next
                queueBoard.getCurrentQueue()?.let { q ->
                    // The player's index means nothing while it holds nothing, which it does after
                    // a restart until play is pressed. See MultiQueueObject.playNextIndex.
                    val playerIndex = activePlayer.currentMediaItemIndex.takeIf { activePlayer.currentMediaItem != null }
                    noteByHand(q, items.map { it.mediaId })
                    val songs = items.mapNotNull { it.metadata }
                    // Held to the queue's length here as insertAtPlayIndex holds it, so the place
                    // noted below is the one the songs went to.
                    val at = q.playNextIndex(playerIndex).coerceIn(0, q.getSize())
                    queueBoard.addSongsToQueue(q, at, songs)
                    // Where they went, for a song picked out of a list to keep them (PlayNextWaiting).
                    if (Unreleased.PLAY_NEXT_STAYS) {
                        runCatching { playNextWaiting.putIn(q, at, songs.size) }
                            .onFailure { Log.w(TAG, "Could not note the songs put in with Play next", it) }
                    }
                }
            }
        }
    }

    /**
     * Add items to end of current queue
     */
    fun enqueueEnd(items: List<MediaItem>) {
        // Each asked of YouTube when it comes to play, even one set aside as gone (AskedFor).
        askedSongs.asked(items.map { it.mediaId })
        // With the queue board down, as it is once the mini player has been swiped away, the
        // songs play as a new queue, as they do from Play next. They used to go to the end of the
        // dismissed queue instead, where nothing showed them and nothing played them. A board with
        // no queue on it is the same: the songs were dropped there.
        if (!qbInit.value || queueBoard.getCurrentQueue() == null) {
            if (items.isNotEmpty()) {
                playQueue(
                    ListQueue(
                        title = items.first().mediaMetadata.title.toString(),
                        items = items.mapNotNull { it.metadata }
                    ),
                    origin = PlayOrigin.QUEUE,
                )
            }
            return
        }
        queueBoard.getCurrentQueue()?.let { addToQueue(it, items.mapNotNull { item -> item.metadata }) }
    }

    /**
     * The InterTune Recap's last song, slid into the queue as the song playing now (RecapSound): it
     * plays on from [positionMs], where the Recap had it, in front of the song that was current, and
     * when it ends the queue carries on, that song from where it was ([resumeAfterSlideIn]). Put in
     * as by the listener's hand, and the song it goes in front of is set aside, not skipped. With no
     * queue at all, a queue of its own. [from] is the Recap's own player, still sounding the song: it
     * plays on until the queue's player takes over without a gap (startSlidIn). Main thread.
     */
    fun slideIn(songId: String, positionMs: Long, from: ExoPlayer? = null) {
        if (destroyed) {
            from?.release()
            return
        }
        scope.launch {
            // The Recap's player is let go wherever this stops short of starting the song (startSlidIn).
            var handed = false
            try {
                if (destroyed) return@launch
                val song = withContext(Dispatchers.IO) { database.song(songId).first() }?.toMediaMetadata() ?: return@launch
                if (!qbInit.value) initQueue(onlyIfNeeded = true)
                if (destroyed) return@launch
                val q = queueBoard.getCurrentQueue()?.takeIf { it.getSize() > 0 }
                if (q == null) {
                    val own = queueBoard.addQueue(song.title, listOf(song), replace = true, origin = PlayOrigin.UNKNOWN) ?: return@launch
                    own.setCurrentQueuePos(0)
                    own.lastSongPos = positionMs
                    userChoicePending = true
                    queueBoard.setCurrQueue(own, shouldResume = true)
                    activePlayer.prepare()
                    handed = true
                    startSlidIn(songId, from)
                    Log.i(TAG, "Recap: $songId slid in at $positionMs ms, a queue of its own")
                    return@launch
                }
                // After a restart the player holds nothing until play: the saved queue goes in first,
                // at the song it stopped on, which is the one the Recap's song goes in front of.
                if (activePlayer.currentMediaItem == null) queueBoard.setCurrQueue(q)
                val at = activePlayer.currentMediaItemIndex
                val current = activePlayer.currentMediaItem
                val currentAt = activePlayer.currentPosition
                if (current?.mediaId == songId) {
                    // The song playing already: it plays on from where the Recap had it.
                    quietSeek = !isCasting
                    activePlayer.seekTo(positionMs)
                } else {
                    noteByHand(q, listOf(song.id))
                    queueBoard.addSongsToQueue(q, at, listOf(song))
                    userChoicePending = true
                    activePlayer.seekTo(at, positionMs)
                    if (current != null) resumeAfterSlideIn = current.mediaId to currentAt
                }
                activePlayer.prepare()
                handed = true
                startSlidIn(songId, from)
                Log.i(TAG, "Recap: $songId slid in at $positionMs ms, in front of ${current?.mediaId} at $currentAt ms")
            } finally {
                if (!handed) from?.release()
            }
        }
    }

    /**
     * Starts the queue's player on the song the Recap slid in. With [from], the Recap's own player still
     * sounding it, there is no gap (his "slight cut between when the recap ends and the end song plays",
     * 22 Nov 2026): the Recap's sings on while the queue's player makes the song ready and starts it SILENT,
     * a little ahead ([HANDOVER_LEAD_MS]). Once the queue's player is heard (playing, and [HANDOVER_SETTLE_MS]
     * more), the gap between the two is measured and put right by a silent seek that lands that much further
     * on ([HANDOVER_IN_STEP_MS], [HANDOVER_TRIES] at most); then the two cross over in [HANDOVER_FADE_MS].
     * A player takes a varying moment to be heard after it starts, which a start timed in advance cannot know:
     * the Pixel's first handovers were 14 and 143 ms apart. This phone's own player only: a cast or routed one
     * starts at once, as before, and so does a song not ready in [HANDOVER_WAIT_MS]. The Recap's player is
     * always let go here, and the queue's is never left silent. Main thread.
     */
    private fun startSlidIn(songId: String, from: ExoPlayer?) {
        val p = exoPlayer
        val sounding = from != null && from.playWhenReady &&
            (from.playbackState == Player.STATE_READY || from.playbackState == Player.STATE_BUFFERING)
        if (from == null || !sounding || activePlayer !== p) {
            from?.release()
            activePlayer.playWhenReady = true
            return
        }
        p.playWhenReady = false
        scope.launch {
            val target = p.volume
            var set = target
            try {
                val t0 = SystemClock.elapsedRealtime()
                suspend fun ready() {
                    while (!(p.playbackState == Player.STATE_READY && p.currentMediaItem?.mediaId == songId)) delay(10)
                }
                // Heard: playing, and a moment more for its sound to come out. Watching its place move does not work on
                // every phone (the Pixel 5, 22 Nov 2026: never seen moving in ten seconds, its place reported in steps).
                suspend fun heard() {
                    withTimeoutOrNull(2_000) { while (!p.isPlaying) delay(10) }
                    delay(HANDOVER_SETTLE_MS)
                }
                var tries = 0
                var gap = Long.MAX_VALUE
                val inStep = withTimeoutOrNull(HANDOVER_WAIT_MS) {
                    ready()
                    // Silent from here until the crossing, playing a little ahead of the Recap's.
                    set = 0f
                    p.volume = set
                    var lead = HANDOVER_LEAD_MS
                    quietSeek = true
                    p.seekTo(from.currentPosition + lead)
                    p.playWhenReady = true
                    while (true) {
                        ready()
                        heard()
                        gap = from.currentPosition - p.currentPosition
                        if (abs(gap) <= HANDOVER_IN_STEP_MS || tries >= HANDOVER_TRIES) break
                        tries++
                        // What the seek cost was off by the gap: the next one lands that much further on.
                        lead = (lead + gap).coerceIn(0L, HANDOVER_WAIT_MS / 4)
                        quietSeek = true
                        p.seekTo(from.currentPosition + lead)
                    }
                    abs(gap) <= HANDOVER_IN_STEP_MS
                } ?: false
                p.playWhenReady = true
                // The crossing: the queue's player from silent up to the volume the service gave it, the Recap's
                // down to nothing. The queue's is left alone from the moment anything else sets its volume.
                val loud = from.volume
                for (i in 1..HANDOVER_FADE_STEPS) {
                    delay(HANDOVER_FADE_MS / HANDOVER_FADE_STEPS)
                    val k = i.toFloat() / HANDOVER_FADE_STEPS
                    from.volume = loud * (1f - k)
                    if (p.volume == set) {
                        set = target * k
                        p.volume = set
                    }
                }
                Log.i(TAG, "Recap: handed over after ${SystemClock.elapsedRealtime() - t0} ms, " +
                    (if (inStep) "in step after $tries correction(s)" else "not in step ($tries correction(s), $gap ms apart)") +
                    ": the queue at ${p.currentPosition} ms, the Recap's at ${from.currentPosition} ms")
            } finally {
                // Never left silent, whatever stopped the crossing.
                if (p.volume == set && set != target) p.volume = target
                from.release()
            }
        }
    }

    /**
     * Sets the player's volume and the gain on the samples from everything that goes into them. On
     * the main thread: from the volume's observer in onCreate whenever any part changes, and at a
     * song's start (levelAtSongStart), which cannot wait for that observer to come round.
     */
    private fun applyVolume() {
        // Signal order is still decode -> normalise -> amplify -> soft clip. What changed
        // is WHERE each stage runs, and the split is by what survives audio offload rather
        // than by what the gain means.
        //
        // Everything at or below unity goes to player.volume, because that is the only
        // gain stage offload cannot skip: DefaultAudioSink.setVolumeInternal is guarded
        // only by "is there an AudioTrack", it never looks at outputMode. Offload skips
        // the processor chain entirely, since DefaultAudioSink.configure builds an empty
        // AudioProcessingPipeline for any sampleMimeType other than audio/raw.
        //
        // Normalisation only ever attenuates, so it is ALWAYS in that half. That is the
        // whole point: loudness normalisation now behaves identically with offload on or
        // off, and there is no setting for anyone to get wrong.
        //
        // Only gain above unity goes to the processor, which is where the soft clip lives.
        // min(total, 1f) is exactly 1f whenever total > 1, so the two stages are disjoint
        // and their product is exact, with no division to reconstruct.
        val normalize = normalizeFactor.value
        val volume = heardVolume
        val total = normalize * volume
        gainProcessor.gain = total
        // Proximity belongs on this side of the split for the same reason
        // normalisation does: it only ever attenuates, so it goes where offload
        // cannot skip it. So do both fades, the sleep timer's and the one between
        // songs. The volume's combine only decides when to recompute, so anything left
        // out of this line does nothing at all.
        //
        // While AutoMix's stage is in the chain it scales each song by its own
        // normalisation instead, so that the two songs of a blend keep theirs, and the
        // volume leaves it out; the product is the same (AutomixVolume). Without AutoMix
        // this is min(total, 1) times the rest, as it always was.
        val stageNormalises = automix?.stageNormalises
        exoPlayer.volume = AutomixVolume.playerVolume(
            normalize, volume, sleepTimer.fadeFactor.value * wakeFade.factor.value, proximityVolume.factor.value,
            transitionFade.factor.value, stageNormalises?.value == true,
        )
    }

    /**
     * Sets the new song's level the moment it starts, from its loudness kept in memory
     * ([knownLoudness]), and the volume with it. The row's observer set it only once the database
     * had answered, a moment into the song, so every song began at the level of the one before and
     * stepped to its own: as much as the whole difference between the two, under the listener.
     * With no loudness kept for the song it is left to that observer, as before. Main thread.
     */
    private fun levelAtSongStart(mediaItem: MediaItem) {
        val isLocal = mediaItem.metadata?.isLocal == true
        val loudness = knownLoudness[mediaItem.mediaId]
        if (normalizeAudioOn && !isLocal && loudness == null) {
            // Not a guess for a song whose loudness is not kept: the level it has stays until its
            // row is read, or that would be two steps. Only no longer on its way to the last song's.
            levelRamp?.cancel()
            return
        }
        leveledId = mediaItem.mediaId
        leveledWith = normalizeAudioOn
        levelTo(Normalization.factor(loudness, isLocal, normalizeAudioOn), ramp = false)
        // At once rather than when the volume's observer comes round after this callback, by
        // which time the song is playing. Both are made in onCreate before any song is loaded.
        if (::sleepTimer.isInitialized && ::transitionFade.isInitialized) applyVolume()
    }

    /**
     * Moves the levelling of the song playing to [level]: at once, or with [ramp] over a short
     * ramp (LoudnessRamp), for a loudness that came once the song was heard. Main thread.
     */
    private fun levelTo(level: Float, ramp: Boolean) {
        // On its way there already: the row read again unchanged, as any write to the table has it read.
        if (ramp && levelRamp?.isActive == true && levelRampTo == level) return
        levelRamp?.cancel()
        levelRamp = null
        val from = normalizeFactor.value
        if (!ramp || from == level) {
            normalizeFactor.value = level
            return
        }
        // In every build, for Report a problem: the level moved under the listener, from where to where.
        Log.i(TAG, "levelling: a loudness came ${exoPlayer.currentPosition} ms into the song, ramping from $from to $level")
        levelRampTo = level
        val started = SystemClock.elapsedRealtime()
        levelRamp = scope.launch {
            var elapsed = 0L
            while (true) {
                normalizeFactor.value = LoudnessRamp.factorAt(from, level, elapsed)
                // AutoMix's stage scales the song playing by it too, while it is in the chain.
                if (Unreleased.AUTOMIX) automix?.levelsChanged(normalizationSettingChanged = false)
                delay(LoudnessRamp.nextStepMs(elapsed) ?: break)
                elapsed = SystemClock.elapsedRealtime() - started
            }
        }
    }

    /**
     * Reads the stored loudness of the song [player] plays next into [knownLoudness], for its
     * start (levelAtSongStart), unless it is kept already. A song played before has its row and is
     * not fetched again, so nothing else would bring its loudness in time. Main thread; the read
     * is on IO.
     */
    private fun rememberNextLoudness(player: Player) {
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: return
        val id = runCatching { player.getMediaItemAt(next).mediaId }.getOrNull() ?: return
        if (id in knownLoudness) return
        scope.launch(Dispatchers.IO) { knownLoudness.remember(id, database.readOrNull { formatLoudnessDb(id) }) }
    }

    /**
     * The volume the app plays [songId] at, before any fade: the player's own volume and the song's
     * levelling, as the song playing gets them. For the Recap's players, so that its songs are
     * neither louder nor quieter than the app plays them, and the last one does not jump when it
     * goes on in the queue.
     */
    suspend fun volumeFor(songId: String, isLocal: Boolean): Float {
        val loudness = withContext(Dispatchers.IO) { database.readOrNull { formatRow(songId) }?.loudnessDb }
        val level = Normalization.factor(loudness, isLocal, dataStore.get(AudioNormalizationKey, true))
        return (level * heardVolume).coerceAtMost(1f)
    }

    /**
     * The song the Recap's last song went in front of, and where it was: when that song ends and
     * this one comes next, it carries on from there (slideIn). Cleared at the next change of song.
     */
    private var resumeAfterSlideIn: Pair<String, Long>? = null

    /** The next seek is the app's own, putting a song back where it was: no seek of the listener's is noted for it. */
    private var quietSeek = false

    /**
     * [songs] added to [q] with Add to queue, by the listener's hand: at the end of a list somebody
     * chose, and in a radio after the listener's own songs that follow the song playing and before
     * the radio's own, which carries on after them (AddToQueue). From the swipe on a song, and from
     * a menu's Add to queue with [q] picked (QueueBoard.addQueue), which used to end the radio.
     * Main thread.
     */
    fun addToQueue(q: MultiQueueObject, songs: List<MediaMetadata>) {
        if (songs.isEmpty()) return
        val radio = q.playlistId != null
        // The player's place while it holds this queue; before play after a restart, or for a
        // queue not playing, the queue's own, as Play next goes by (MultiQueueObject.playNextIndex).
        val playing = if (queueBoard.getCurrentQueue() === q && activePlayer.currentMediaItem != null) activePlayer.currentMediaItemIndex
            else q.getQueuePosShuffled()
        // Found before the songs are noted as his: a song of the radio's that is also being added
        // would otherwise count as his, and the place would move past it.
        val byHand = if (radio) heard.byHandIn(q.id, q.runId) else emptySet()
        val at = AddToQueue.place(q.getCurrentQueueShuffled().map { it.id }, playing, radio, byHand)
        noteByHand(q, songs.map { it.id })
        queueBoard.addSongsToQueue(q, at, songs)
    }

    /**
     * [ids] put into the list [q] by a menu's Add to queue with [q] picked, or made into the new
     * queue [q] there (QueueBoard.addQueue, PlayOrigin.QUEUE): the listener's, as the swipe's are in
     * addToQueue, so a song not to play among them plays when the player comes to it (DontPlay).
     * Noted in [q]'s run before they load. A radio picked there goes through addToQueue, which
     * notes them itself. Never throws. Main thread.
     */
    fun notePutInByHand(q: MultiQueueObject, ids: List<String>) {
        if (!Unreleased.ARTIST_BLOCK || ids.isEmpty()) return
        runCatching { noteByHand(q, ids) }.onFailure { Log.w(TAG, "Could not note the songs added to a queue", it) }
    }

    /**
     * The songs [ids] go into [q] by the listener's hand, not the radio's: the adaptive queue leaves
     * them where they are put. Before play after a restart that is the saved queue's run, which this
     * brings back first if the last process saved it. Main thread.
     */
    private fun noteByHand(q: MultiQueueObject, ids: List<String>) {
        heard.putInByHand(q.id, q.runId, ids, radio = q.playlistId != null)
        heard.takeRestored()?.let { Log.d(TAG, AdaptivePass.restoredLine(it)) }
        adaptiveChanged()
    }

    /**
     * [song] was swiped out of the queue sheet. See AdaptiveQueue.Heard.removedByHand. What it changed
     * comes back for the sheet's Undo ([notePutBackByHand]). Main thread.
     */
    fun noteRemovedByHand(song: MediaMetadata): AdaptiveQueue.Heard.Removal {
        // Someone else's song in a listening room goes, and says nothing against its artists (WhoAdded).
        val learns = roomTeaches(song.id) != false
        val removal = heard.removedByHand(song.id, song.title, song.artists.map { it.name }, learns)
        adaptiveChanged()
        return removal
    }

    /** Undo put the song of [removal] back: the run takes back what the removal said. Main thread. */
    fun notePutBackByHand(removal: AdaptiveQueue.Heard.Removal) {
        heard.putBackByHand(removal)
        adaptiveChanged()
    }

    /** [id] was dragged to a new place in the queue sheet, which is the listener's from now on. Main thread. */
    fun noteMovedByHand(id: String) {
        heard.movedByHand(id)
        adaptiveChanged()
    }

    /**
     * [q] was loaded under the song already playing, which makes no transition (QueueBoard.setCurrQueue):
     * Start radio on the song playing, whose radio begins in a queue of one with that very song.
     * The song goes on in [q]'s run as its first song, liked there if it was liked, and nothing is
     * planned for it, as for any queue just loaded. Without this the run began at the radio's
     * second song: the song the radio was started from never seeded a pick, its leave was written
     * to the queue before, and a like on it went there too, where its pass was turned away and the
     * like was lost. The top-up, Play next and shuffle load the same queue this way, which changes
     * nothing here. Main thread.
     */
    fun carriedOnInto(q: MultiQueueObject) {
        val item = activePlayer.currentMediaItem ?: return
        val before = heard.runKey
        heard.carriedOn(
            q.id, item.mediaId, item.mediaMetadata.title?.toString(),
            item.metadata?.artists?.map { it.name }.orEmpty(), item.metadata?.duration ?: -1,
            runId = q.runId, radio = q.playlistId != null,
            // Someone else's song in a listening room, carried into the queue loaded under it (WhoAdded).
            learns = roomTeaches(item.mediaId) != false,
        )
        if (heard.runKey == before) return
        heard.takeRestored()?.let { Log.d(TAG, AdaptivePass.restoredLine(it)) }
        // A list's Play or Shuffle that began on the song playing has no song change of its own:
        // that song goes on, as the listener had it (unpickedStart).
        if (q.runId == unpickedStart) unpickedStart = 0L
        choiceCarriedOn = true
        dropPasses()
        adaptiveChanged()
    }

    fun triggerShuffle() {
        val oldIndex = activePlayer.currentMediaItemIndex
        // An empty player says 0 (see MultiQueueObject.playNextIndex): its index is the queue's
        // place only while it holds a song, or shuffle from the widget moved the queue to its start.
        if (activePlayer.currentMediaItem != null) queueBoard.setCurrQueuePosIndex(oldIndex)
        val currentQueue = queueBoard.getCurrentQueue() ?: return

        // shuffle and update player playlist
        if (!currentQueue.shuffled) {
            queueBoard.shuffleCurrent()
        } else {
            // Smart Shuffle's songs leave with the shuffle, from whatever turned it off (SmartShuffle.off).
            if (Unreleased.SMART_SHUFFLE) smartOff(currentQueue, unshuffling = true)
            queueBoard.unShuffleCurrent()
        }
        queueBoard.setCurrQueue()

        updateNotification()
    }

    /**
     * Builds the queue board from the saved queues, one caller at a time.
     *
     * @param onlyIfNeeded True for callers that only need a board to exist (onCreate, playQueue, a
     * session play request): if another caller made one while this one waited for the lock, it is
     * used as it is. The default rebuilds from the database even over a live board, which is what
     * a new Max queues value and the reload after a scan rely on.
     */
    suspend fun initQueue(onlyIfNeeded: Boolean = false) {
        initQueueMutex.withLock {
            if (onlyIfNeeded && qbInit.value) return@withLock
            // Only a previous process can have left a row OPEN. initQueue() also runs mid-session
            // (Max queues, a local scan, the queue restarting after the mini player was swiped
            // away), and closing orphans there would close the row of the song still playing right
            // now.
            if (orphanedListensClosedThisProcess.compareAndSet(false, true)) closeOrphanedListens()
            Log.i(TAG, "+initQueue()")
            // A swipe-dismiss just before this queued its save on the service scope instead of
            // waiting for it (see deInitQueue); read after it lands, or this reads the rows it is
            // still in the middle of writing and treats a genuine save as if it had never happened.
            pendingQueueSave?.join()
            // The same for the save of the service before this one in this process (queueSaveUnderWay).
            queueSaveUnderWay?.takeIf { it.isActive }?.let { save ->
                Log.i(TAG, "The last service's queue save is still under way: the saved queues are read once it has landed")
                if (withTimeoutOrNull(LAST_QUEUE_SAVE_WAIT_MS) { save.join() } == null) {
                    Log.w(TAG, "The last service's queue save was not in after $LAST_QUEUE_SAVE_WAIT_MS ms: the saved queues are read without it")
                }
            }
            val persistQueue = dataStore.get(PersistentQueueKey, true)
            val maxQueues = dataStore.get(MaxQueuesKey, 19)
            // The queue playing, by its id: the board's own while it holds one (built again after a
            // scan or a new Max queues while the music goes on), else the one noted for the next
            // start. Read before the new board clears the list it shares with this one.
            val playingId = queueBoard.getCurrentQueue()?.id ?: dataStore[PlayingQueueKey]
            if (persistQueue) {
                // The queue playing comes whole, and the small ones; every other saved queue's songs are
                // read on the save lane when they are first needed (SavedSongs, #493).
                queueBoard = QueueBoard(this, queueBoard.masterQueues, database.readQueue(playingId, lane = { read -> QueueBoard.readOnLane(read) }).toMutableList(), maxQueues, playingId)
            } else {
                queueBoard = QueueBoard(this, queueBoard.masterQueues, maxQueues = maxQueues)
            }
            Log.d(TAG, "Queue with $maxQueues queue limit. Persist queue = $persistQueue. Queues loaded = ${queueBoard.masterQueues.size}, " +
                    "their songs read for ${queueBoard.masterQueues.count { it.songsRead }}")
            // A Discover pick's queue keeps to songs never heard after a restart: its id was kept,
            // and the songs known are read again the first time it asks for more.
            neverHeardQueues.restore(
                dataStore[NeverHeardQueuesKey].orEmpty().mapNotNullTo(HashSet()) { it.toLongOrNull() },
                queueBoard.masterQueues.map { it.id },
            )
            // What the radios had played, for when their queue plays again. Once a process: this
            // also runs mid-session (Max queues, a scan, the mini player swiped away), and the file
            // is older than anything the runs hold by then.
            if (persistQueue && !adaptiveMemoryRead) {
                adaptiveMemoryRead = true
                val saved = withContext(Dispatchers.IO) { readAdaptiveMemory() }
                withContext(Dispatchers.Main) {
                    heard.offer(saved)
                    if (saved.isNotEmpty()) Log.d(TAG, "Adaptive queue: ${saved.size} runs read back, waiting for their queue to play")
                }
            }
            // Smart Shuffle's marks, read back once a process for the queues restored: they come back marked, and on.
            if (Unreleased.SMART_SHUFFLE && !smartMarksRead) {
                smartMarksRead = true
                val read = SmartShuffleMarks.decode(
                    dataStore[SmartShuffleListsKey], dataStore[SmartShuffleOnKey], dataStore[SmartShufflePicksKey], dataStore[SmartShuffleNotThisKey],
                )
                val alive = queueBoard.masterQueues.mapTo(HashSet()) { it.id }
                withContext(Dispatchers.Main) { smartMarks = read.alive(alive) }
            }
            qbInit.value = true
            // The queue just restored decides whether the sheet folds its far end away, and
            // nothing else says so before its first song changes: without this, after an update
            // or a restart a radio's queue showed every song ahead until something played.
            withContext(Dispatchers.Main) { refreshAdaptiveTail() }
            queuesLoadedOnce.complete(Unit)
            Log.i(TAG, "-initQueue()")
        }
    }

    /**
     * The queues read again from the database once a scan has run, so that a local song the scan
     * moved or retagged is the new one in the queue: resolve looks there first for where a file is.
     *
     * Nothing is asked of the player. What plays goes on playing: a scan used to pause the music
     * before it began, as a way of keeping quiet a queue that was about to be read again. Only the
     * board is built again, as for a new Max queues (initQueue), and the player keeps its own songs
     * until the queue next loads.
     *
     * Not with Persistent queue off. There is nothing saved to read back then, and initQueue would
     * only empty the board under the music that goes on, leaving no queue for a radio to add its
     * next songs to or for a song's place to be kept in.
     */
    suspend fun refreshQueuesAfterScan() {
        if (!dataStore.get(PersistentQueueKey, true)) {
            Log.i(TAG, "A scan is done, and Persistent queue is off: the queues stay as they are")
            return
        }
        initQueue()
    }

    /**
     * Plays the restored queue on startup, when the user has asked for that.
     *
     * Upstream #1132: the reporter runs this on a car head unit with the app in autostart and has
     * to reach over and press play every time the device wakes. Everything needed already existed,
     * persistent queue restores it and initQueue has just finished, so all that was missing was the
     * decision to start.
     *
     * Audio focus is not bypassed. play() goes through the same request as any other start, so if
     * something else already holds focus this loses, which in a car is the right way round. It also
     * does nothing when the restored queue is empty, rather than starting silence.
     */
    private suspend fun resumeOnLaunchIfAsked() {
        if (!dataStore.get(ResumePlaybackOnLaunchKey, false)) return
        // All of it on the main thread, not just play(). initQueue runs on the offload scope and
        // ExoPlayer throws on any access from another thread, including reading mediaItemCount,
        // which took the whole service down on the first run of this.
        // All of it on the main thread. ExoPlayer means that about every access, not only the
        // mutating ones, and reading mediaItemCount from the offload scope took the whole service
        // down on the first attempt at this.
        withContext(Dispatchers.Main) {
            // initQueue restores QueueBoard and stops there. Nothing pushes the songs into the
            // player on a cold start, so waiting for them was the second wrong guess: fifteen
            // seconds passed and the player was still empty, because normally it is the UI that
            // asks for the queue when somebody presses play. Load it here instead.
            if (activePlayer.mediaItemCount == 0) {
                val loaded = queueBoard.setCurrQueue(shouldResume = true)
                if (loaded == null || activePlayer.mediaItemCount == 0) {
                    Log.i(TAG, "Resume on launch asked for, but there is no queue to restore")
                    return@withContext
                }
                Log.i(TAG, "Restored '${loaded.title}' for resume on launch")
            }

            // prepare() before play(). setMediaItems leaves ExoPlayer in IDLE and play() only
            // sets playWhenReady, so on its own it produced a player that looked like it was
            // playing, pause button and all, while never resolving a stream or opening an audio
            // track. Normally the UI's own play path does this, which is why nothing else needed it.
            Log.i(TAG, "Resuming playback on launch")
            activePlayer.prepare()
            activePlayer.play()
        }
    }

    /**
     * The saved queue into the player and played, when the player holds nothing: what [what], a
     * media button's play/pause or hook, asks of an empty player (EmptyPlayerPress). Done as the
     * app's own play button does it after a cold start (PlayerConnection.loadQueueIfEmpty) and as
     * Resume playback on launch does above: the board's current queue at its place, then
     * prepared and played. On the main thread, where the board loads the player.
     */
    fun playSavedQueue(what: String) {
        scope.launch {
            // Not before the saved queues are read: a press as the service starts would find the
            // board empty. Bounded, as for a request to play from the car (resolvePlayRequest).
            kotlinx.coroutines.withTimeoutOrNull(SAVED_QUEUES_WAIT_MS) { queuesLoadedOnce.await() }
            // The mini player swiped away since: the board is read again, as playQueue does.
            if (!qbInit.value) initQueue(onlyIfNeeded = true)
            // Something may have been loaded meanwhile, a tap in the app: that one plays as it is.
            if (activePlayer.mediaItemCount == 0) {
                // From its first song when it had played to its end, as the app's play button plays it.
                queueBoard.startOverIfEnded()
                val loaded = queueBoard.setCurrQueue(shouldResume = true)
                if (loaded == null || activePlayer.mediaItemCount == 0) {
                    Log.i(TAG, "$what with nothing loaded, and no saved queue to play")
                    return@launch
                }
            }
            Log.i(TAG, "$what with nothing loaded: the saved queue plays, as the app's play button plays it")
            activePlayer.playSafe()
        }
    }

    /**
     * @param waitForSave True for onDestroy, where teardown continues right after and the save
     * has to have landed before the process can die. False for a swipe of the mini player, which
     * calls this on the UI thread: blocking it here for the same write would freeze the swipe
     * gesture, so the save is launched on the service's own scope instead, and initQueue joins it
     * before its next read.
     */
    fun deInitQueue(waitForSave: Boolean = true) {
        Log.i(TAG, "+deInitQueue()")
        val pos = activePlayer.currentPosition
        // Null when the player holds nothing, which is most runs that never pressed play.
        val playerSongId = activePlayer.currentMediaItem?.mediaId
        queueBoard.shutdown()
        if (dataStore.get(PersistentQueueKey, true)) {
            if (waitForSave) {
                // Waited for, but not for good. This is onDestroy, on the main thread, and the
                // save is a write: with the database not answering, as on 6 Oct 2026, the wait
                // had no end. The process then lives on with its main thread parked here, and
                // opening the app again shows its splash screen until it is force stopped. On
                // the scope that outlives the service, so a save that is only slow still lands.
                // Given up when it is not in by then: the place in the queue, if the process
                // dies before it is.
                val save = lastingScope.launch { saveQueueToDisk(pos, playerSongId) }
                queueSaveUnderWay = save
                if (!save.joinWithin(QUEUE_SAVE_WAIT_MS)) {
                    Log.w(TAG, "The queue save was not in after $QUEUE_SAVE_WAIT_MS ms, teardown goes on without it")
                }
            } else {
                pendingQueueSave = scope.launch(Dispatchers.IO) {
                    saveQueueToDisk(pos, playerSongId)
                }.also { queueSaveUnderWay = it }
            }
        }
        // do not replace the object. Can lead to entire queue being deleted even though it is supposed to be saved already
        qbInit.value = false
        Log.i(TAG, "-deInitQueue()")
    }

    suspend fun saveQueueToDisk(currentPosition: Long, playerSongId: String?) {
        val data = queueBoard.getAllQueues()
        // An empty board is ordinary: a fresh install that has been opened and browsed but never
        // played has one, and so does anybody who has deleted every saved queue from the sheet.
        // last() on it throws, and this ran inside deInitQueue's runBlocking during onDestroy, so
        // the throw took out the rest of teardown with it and leaked the session and the player.
        //
        // The early return rather than lastOrNull(), which also stops the throw but is a trap:
        // updateAllQueues ends in nukeAliens(ids), and DELETE ... WHERE id NOT IN () matches every
        // row, so writing an empty list wipes every saved queue. The service can be destroyed
        // before initQueue has read them back, and that window is exactly where the quiet version
        // of this bug would delete somebody's queues instead of crashing.
        if (data.isEmpty()) return
        // The queue playing, by its id: the list keeps the order it is dragged into, and the last
        // queue in it, taken for the one playing, got the point where another queue's song stopped.
        val playing = data[playingQueueAt(data.map { it.id }, queueBoard.getCurrentQueue()?.id)]
        // Only when the player is holding this queue on its current song. A run that never loaded
        // it has an empty player at 0, and writing that sent the next resume back to the start.
        // Its song at its place, as it stands: a queue whose songs were never read was never in the player (SavedSongs).
        playing.lastSongPos = ResumePoint.onStop(
            playerSongId, playing.songAtPlaceIfRead()?.id, currentPosition, playing.lastSongPos
        )
        notePlayingQueue(playing.id)
        database.updateAllQueues(data)
    }

    /**
     * [id] noted as the queue playing (PlayingQueueKey) before the queues are saved, unless it is
     * already: the board notes it when it changes, but that write may not have landed. A write
     * that fails (a full phone) is logged, and the queues are saved all the same; not cancellable,
     * so a swipe's save cut short by teardown still reaches them.
     */
    private suspend fun notePlayingQueue(id: Long) {
        if (dataStore[PlayingQueueKey] == id) return
        try {
            withContext(NonCancellable) { dataStore.edit { it[PlayingQueueKey] = id } }
        } catch (e: Exception) {
            Log.w(TAG, "Could not note the queue playing", e)
        }
    }


// Audio playback

    /**
     * The phone's low-power audio path (offload) in Saver, or wherever the developer's switch asks
     * for it, while nothing needs the app's own path (BatteryUse.offload). The low-power path skips
     * the app's processing altogether, so spatial audio, the equalizer, skip silence and another
     * speed or pitch would do nothing under it, and it lets this thread sleep for most of a song,
     * so a fade between songs or a sleep timer's countdown would stall. Called on the main thread
     * whenever any of them, the switch or Battery use changes; media3 does nothing when the answer
     * is the one it has.
     */
    private fun applyOffload() {
        val needsAppPath = spatialUpmixProcessor.enabled || binauralProcessor.enabled || transitionFade.enabled ||
            !equalizerProcessor.settings.isFlat || exoPlayer.skipSilenceEnabled ||
            exoPlayer.playbackParameters != PlaybackParameters.DEFAULT || sleepTimer.isActive || wakeFade.running ||
            (Unreleased.AUTOMIX && automix?.enabled == true)
        val outputSafe = SoundRoute.offloadSafe(this)
        if (outputSafe != lastOutputSafe) {
            lastOutputSafe = outputSafe
            Log.i(TAG, if (outputSafe) "OUTPUTS: no USB or other digital cable, Saver may use the low-power path" else "OUTPUTS: USB or another digital cable connected, Saver keeps the app's own path")
        }
        exoPlayer.setOffloadEnabled(BatteryUse.offload(batteryMode, offloadSwitch, needsAppPath, outputSafe))
    }

    /** What [applyOffload] last found of the outputs, so the log says each change once. Main thread. */
    private var lastOutputSafe: Boolean? = null

    /**
     * The low-power path asked again whenever an output comes or goes: Saver keeps it off while USB
     * headphones or another digital cable are connected (SoundRoute.offloadSafe, #90). Registered in
     * onCreate for the service's life, on the main thread, where [applyOffload] runs.
     */
    private val offloadOutputs = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (!destroyed) applyOffload()
            if (!destroyed) wiredOutputsAdded(addedDevices)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            if (!destroyed) applyOffload()
        }
    }

    /**
     * Brings what the phone's equalizer apps know of the player's audio session in line with the
     * phone's own player, by [EffectsSession]'s rule: announced each time music starts to play,
     * and kept whatever the player does then. [playing] is that player loading or playing and
     * meant to play. Called on the main thread when the player's state, its session id or the
     * upmix changes.
     */
    private fun syncEffectsSession(
        playing: Boolean = exoPlayer.playWhenReady &&
            (exoPlayer.playbackState == Player.STATE_BUFFERING || exoPlayer.playbackState == Player.STATE_READY),
    ) {
        // Not while the upmix is on. Android disables spatialisation for any track that has
        // effects attached to its session, and this broadcast is the invitation for the system
        // equaliser, and on this phone One UI's own processing, to attach. With it sent, six
        // channels go out and nothing renders them: dumpsys reports channelMask 0x3f and
        // isSpatialized false, the system folds them straight back to stereo, and the round trip
        // works out at 0.93L + 0.07R, which is audibly nothing.
        //
        // So the two are mutually exclusive by the platform's rules, not by choice here: the
        // system equaliser, or a spatialiser that will actually render. Turning the upmix on
        // picks the second. Nor while casting: the phone's own player then makes no sound.
        effectsSession.update(exoPlayer.audioSessionId, playing, barred = isCasting || spatialUpmixProcessor.enabled)
    }

    /**
     * media3 1.8.0 makes the session id on another thread, a moment after the player is built:
     * music that started before it was made is announced here, under the id the sound has.
     */
    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        syncEffectsSession()
    }

    /**
     * The player's own stream client and its calls, one for the service: a network change clears
     * its connections, and the stall watch cancels its calls. The cast server makes its own.
     */
    private val playerStreamClient by lazy { StreamFamily.streamClient(YouTube.proxy) }
    private val playerCalls by lazy { StreamFamily.Calls(playerStreamClient) }

    private fun createCacheDataSource(
        calls: StreamFamily.Calls = StreamFamily.Calls(StreamFamily.streamClient(YouTube.proxy)),
    ): CacheDataSource.Factory {
        return CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(
                CacheDataSource.Factory()
                    .setCache(playerCache)
                    .setUpstreamDataSourceFactory(
                        DefaultDataSource.Factory(
                            this,
                            // A connection that brings the song in slower than it plays is given
                            // up and asked again on a fresh one: see StreamPace.
                            PaceGuardDataSource.Factory(
                                // A sabr: address to the SABR reader, any other as before: over the
                                // family the address was issued to, and a web client's with its page's
                                // headers, as its check was made (see StreamFamily.Calls). Inside the
                                // guard, so that the stall watch hears of SABR's bytes and its wait for
                                // a first byte too (StreamProgress). The guard only meters a stream
                                // server's https address, never a sabr: one (StreamPace.isStream), so
                                // a SABR stream paced by the player is never cut for its pace. The
                                // stall watch's cut of these calls ends a SABR read of them too.
                                // What the server sent at each stream's start, for a player error's
                                // details: see StreamAnswer.
                                StreamAnswer.Factory(SabrOrHttp.Factory(OkHttpDataSource.Factory(calls), cutWith = calls)),
                                // The player's own connections tell the stall watch how long each
                                // waits for its first byte: see StreamProgress.
                                firstBytes = calls === playerCalls,
                                // How fast its streams came in, for Report a problem: see PlayHealth.
                                health = if (calls === playerCalls) PlayHealth.thisRun else null,
                            )
                        )
                    )
                    .setCacheWriteDataSinkFactory(
                        HybridCacheDataSinkFactory(playerCache) { dataSpec ->
                            // Nothing is written while the song cache is off, its size 0, as it
                            // is on an older install that never picked one: its evictor deleted
                            // each piece the moment it was in, so every streamed byte went to
                            // storage for nothing. Asked at each write, not when the cache was
                            // built, so turning it off stops them at once. The size is as AppModule
                            // builds the cache with it: Battery use on Saver keeps 512 MB where no
                            // size was ever picked (BatteryUse.songCacheMb).
                            // Nor a download in a folder, read past the cache (downloadedKey).
                            // Nor the web client's video stream (Unreleased.WEB_VIDEO_STREAM): kept, its
                            // video would go wherever a cached copy goes, a download, a cast, an export.
                            val write = BatteryUse.songCacheMb(dataStore[MaxSongCacheSizeKey], batteryMode) != 0 &&
                                dataSpec.key?.startsWith(FOLDER_FILE_KEY) != true &&
                                queueBoard.getCurrentQueue()?.findSong(dataSpec.key ?: "")?.isLocal != true &&
                                !(Unreleased.WEB_VIDEO_STREAM && YTPlayerUtils.isVideoStreamAddress(dataSpec.uri.toString()))
                            Log.d(TAG, "SONG CACHE: $write")
                            write
                        }
                    )
                    .setFlags(FLAG_IGNORE_CACHE_ON_ERROR)
            )
            .setCacheWriteDataSinkFactory(null)
            .setFlags(FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * The way the player gets to a song's bytes from its id: its download, the cache, or the
     * stream. A lyrics video cuts its sound out of the song the same way (LyricsVideo).
     */
    fun songSource(): DataSource.Factory = createDataSourceFactory(forPlayer = false)

    /**
     * The InterTune Recap's players (RecapPlayer): as [songSource], their reads and resolves kept
     * apart from the player's stall watch, but with the player's own resolver, so that the stream a
     * song was found on is known to the player too. The Recap's last song then goes on in the queue
     * without being looked up again: with a resolver of their own the player asked YouTube afresh,
     * and the song came in 1.6 and 5.0 s after Done on the emulator (29 and 30 Oct 2026). Every
     * source reads through the player's resolver now (playerResolver), so this is [songSource]
     * under the Recap's name.
     */
    fun recapSource(): DataSource.Factory = createDataSourceFactory(forPlayer = false)

    /**
     * [forPlayer] false for a lyrics clip: its reads go through calls of their own, which the
     * stall watch never cuts, and its resolves are not taken for the player's, which pause the
     * watch. Shared, a clip's reads were cancelled by a stall of the song, and a clip resolving
     * the current song held the watch off.
     */
    private fun createDataSourceFactory(forPlayer: Boolean = true): DataSource.Factory {
        val resolver = playerResolver
        val calls = if (forPlayer) playerCalls else StreamFamily.Calls(playerStreamClient)
        return ResolvingDataSource.Factory(createCacheDataSource(calls)) { dataSpec ->
            val mediaId = dataSpec.key ?: error("No media id")
            // What the song was resolved to, and whether a resolve of it is out: see StallWatch.
            if (forPlayer) resolvingSongs.merge(mediaId, 1, Int::plus)
            val resolved = try {
                resolver.resolve(mediaId, dataSpec.position, dataSpec.length)
            } finally {
                if (forPlayer) resolvingSongs.merge(mediaId, -1) { a, b -> (a + b).takeIf { it > 0 } }
            }
            if (forPlayer) streamedSongs[mediaId] = resolved is ResolvedSong.KnownStream || resolved is ResolvedSong.NewStream
            // Where the song is read from, for its error: a download the player cannot read is a damaged one (#327).
            if (forPlayer) playedFrom[mediaId] = DamagedDownload.sourceOf(resolved) {
                downloadCache.holdsFrom(mediaId, dataSpec.position, if (dataSpec.length >= 0) dataSpec.length else 1)
            }
            when (resolved) {
                is ResolvedSong.LocalFile -> dataSpec.withUri(resolved.file.toUri())
                is ResolvedSong.Downloaded -> dataSpec.buildUpon().setUri(resolved.file.uri)
                    .setKey(downloadedKey(mediaId)).build()
                ResolvedSong.Cached -> dataSpec
                is ResolvedSong.KnownStream -> dataSpec.withUri(resolved.url.toUri())
                // Asked for whole, from where the player is to the song's end, as an address already
                // known is one line up. It used to be the first 512 KB only. The player took those
                // for the whole file, and the song went on because the cut fell inside an audio frame:
                // the frame came up short, the load failed and was made again, and that second request
                // ran to the end. Where the cut fell exactly between two frames nothing was short, the
                // file simply ended, and so did the song, at about thirty seconds and without an error.
                // The same songs every time, about one in three hundred. See WholeStreamRequestTest.
                is ResolvedSong.NewStream -> dataSpec.withUri(resolved.data.streamUrl.toUri())
            }
        }
    }

    /**
     * Decides where a song's bytes come from: a local file, a download, the caches, or a stream
     * from YouTube, fetched when nothing nearer has the song.
     *
     * This was the body of the player's data source, and the player still asks it every time it
     * opens a piece of a song. It came out so that the cast server asks the very same questions
     * (ServiceCastSource): a song cast to a TV is found, upgraded, recovered and cached exactly as
     * one played on the phone.
     *
     * The player's resolver is given the service's own [streamAddresses], so an address the player
     * failed on is forgotten for it as before (onPlayerError). The cast server's keeps its own, so
     * its resolves never disturb the player's.
     */
    /**
     * For the stall watch, the player's songs only: whether each was last resolved to a stream
     * (not a local file, a download or the cache), and the ones whose resolve is out.
     */
    private val streamedSongs = ConcurrentHashMap<String, Boolean>()
    private val resolvingSongs = ConcurrentHashMap<String, Int>()

    /** Where the player last read each of its songs from: see [isDamagedDownload]. */
    private val playedFrom = ConcurrentHashMap<String, DamagedDownload.Source>()

    /**
     * Whether [error] on [mediaId] is a damaged download: the player read the song from its download, which has landed,
     * and could not read it (DamagedDownload, #327). The error screen then says so, with Download again, and so does the
     * toast. Nothing is removed here: only that button's tap removes the download.
     */
    fun isDamagedDownload(mediaId: String?, error: PlaybackException): Boolean =
        mediaId != null && DamagedDownload.isIt(playedFrom[mediaId], downloadUtil.isDownloaded(mediaId), error)

    inner class SongResolver(
        private val addresses: StreamAddresses = StreamAddresses(),
        /** The cast server's: its walks never take the web client's video stream (YTPlayerUtils.RouteWish.audioOnly). */
        private val forReceiver: Boolean = false,
    ) {
        /**
         * What each address kept in [addresses] streams: a receiver is told the type before it
         * asks for a byte. Concurrent because the cast server resolves on several threads at once.
         */
        private val formats = ConcurrentHashMap<String, PlayerResponse.StreamingData.Format>()

        /**
         * Set, one song's stream is fetched once at a time: a resolve that finds a fetch of the
         * same song under way waits for it and takes its answer. Given to the player's resolver
         * with AutoMix in the build, which reads the next song's opening through it while the
         * player may begin to load the same song. Two fetches would ask YouTube twice, and could
         * keep for one song the address of another encoding than the one the player is reading,
         * which a reconnect partway into the song would then read on from.
         */
        var fetches: OneFetchAtATime? = null

        /**
         * The songs whose start this resolver last gave from the download cache: a download under
         * way, whose stream the reader then holds. Past the download's part an address kept from an
         * earlier play goes on only when it is that stream (keptAddressGoesOn).
         */
        private val startedInDownload: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Drops the address kept for [mediaId], after it was refused, so the next resolve asks for one afresh. */
        fun forgetStream(mediaId: String) {
            addresses.playerFailedOn(mediaId)
        }

        /** Drops [address] if it is still the one kept for [mediaId]: see StreamAddresses.refused. */
        fun forgetRefused(mediaId: String, address: String): Boolean = addresses.refused(mediaId, address)

        /**
         * Where the bytes of [mediaId] come from for a read of [length] bytes (C.LENGTH_UNSET for
         * the rest of the song) from [position]. Blocking. Throws PlaybackException when the song
         * cannot be had. [ahead]: the next song, resolved while one plays over SABR so that it is
         * read ahead (SabrAhead), and said so in the log, where a song resolved to play says
         * PLAYING.
         */
        fun resolve(mediaId: String, position: Long, length: Long, ahead: Boolean = false): ResolvedSong {
            val said = if (ahead) "AHEAD" else "PLAYING"
            // Where in the song the read starts: a read begun near the end found a song kept on the
            // phone wanting, and nothing in the log said so (#179).
            Log.i(TAG, if (position > 0L) "$said: song id = $mediaId, from byte $position" else "$said: song id = $mediaId")

            val queued = queueBoard.getCurrentQueue()?.findSong(mediaId)
            // in the case of resumption, queueBoard may not be ready yet
            //
            // Then the song's own row says where its file is. A database that does not answer is
            // taken as having no row, and the song is played from the cache or streamed, as one
            // the library has never seen. Given up for that one load: a file in a download folder
            // is not looked for, and a local file, which is nowhere else, fails as an unknown
            // video does instead of holding the player at buffering for good.
            val stored = if (queued == null) database.readOrNull { songRow(mediaId) } else null
            val localPath = queued?.localPath ?: stored?.localPath
            val isLocal = queued?.isLocal ?: (stored?.isLocal == true)
            // local song
            if (localPath != null) {
                if (isLocal) {
                    Log.i(TAG, "$said: local song")
                    val file = File(localPath)
                    if (!file.exists()) {
                        throw PlaybackException(
                            "File not found",
                            Throwable(),
                            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                        )
                    }

                    return ResolvedSong.LocalFile(file)
                } else {
                    // A file deleted outside the app is still in the list until the next scan, so
                    // it is checked, and a song whose file has gone is played from the cache or
                    // streamed instead of failing.
                    // As the app starts the list is empty until the folders are listed, and the
                    // song waits for that: the song cache no longer holds a copy of the download
                    // to play meanwhile (KeptOnce).
                    val isDownloadNew = downloadUtil.folderFileOf(mediaId, FIRST_LISTING_WAIT_MS)?.takeIf { it.exists() }
                    isDownloadNew?.let {
                        Log.i(TAG, "$said: Custom downloaded song")
                        return ResolvedSong.Downloaded(it)
                    }
                }
            }

            val isDownload =
                downloadCache.holdsFrom(mediaId, position, if (length >= 0) length else 1)
            // What the song's start is read from, for a read further in (see the kept address below).
            if (position == 0L) {
                if (isDownload) startedInDownload.add(mediaId) else startedInDownload.remove(mediaId)
            }
            // A song moved into the download folder after the queue was made: the queue's copy of
            // the song has no path, nor has a row read before the move recorded its file, and its
            // copy in the app is gone. The folder is asked whatever they say; it used to be asked
            // only for a path, and the song played from the network for the rest of the session,
            // or offline not at all.
            if (!isDownload && !isLocal && localPath == null) {
                downloadUtil.localMgr.isExists(mediaId)?.takeIf { it.exists() }?.let {
                    Log.i(TAG, "$said: Custom downloaded song, found in the folder without its path")
                    return ResolvedSong.Downloaded(it)
                }
            }
            val isCache = playerCache.holdsFrom(mediaId, position, CHUNK_LENGTH)
            // A copy fetched at a lower setting is fetched again, once, at the higher one. Only
            // upwards: re-fetching to make something worse would spend data to lose quality, and
            // the bytes are already here. Downloads are left alone whatever the setting says,
            // because someone who downloaded a song asked for it to work offline, and quietly
            // streaming instead would break the one thing they wanted.
            //
            // Only from the start of the song. Mid-song, a new stream would fill the gaps of a
            // cache entry that holds the old one, two encodings in one file.
            //
            // And only with a network. Offline the fetch cannot succeed, and the copy here is the
            // only way the song plays at all.
            val staleQuality = isCache && !isDownload && position == 0L &&
                    isNetworkConnected.value && shouldUpgradeCached(mediaId)
            // Part of the song cached, met at its start while online. The stream is resolved before
            // the copy is used, and if it is not the stream the copy came from, the copy goes: the
            // rest of the song used to be fetched as whatever stream came back and written on from
            // where the copy stopped, two encodings in one file. Offline the copy plays as it is.
            val partialCopy = !isDownload && position == 0L &&
                    isNetworkConnected.value && playerCache.holdsPartFromStart(mediaId)
            if ((isDownload || isCache) && !staleQuality && !partialCopy) {
                Log.i(TAG, "$said: remote song (cache = ${isCache}, download = ${isDownload})")
                recoverWhenPlaying(mediaId, null)
                return ResolvedSong.Cached
            }

            // The address the song was given earlier, unless the player has failed on it since:
            // onPlayerError forgets it, and the try after that asks afresh below.
            //
            // Past the start of a song begun from a download under way, only while it streams the
            // download's file: with a Download quality of its own the player's address, kept from an
            // earlier play, is another stream, and the song was the download's bytes up to where its
            // part ended and that stream's after. fetch() asks for the download's stream instead,
            // the one the format row names (RouteWish).
            val known = addresses.of(mediaId, System.currentTimeMillis())
            val notTheDownloads = position > 0L && mediaId in startedInDownload && formats[mediaId]?.let { format ->
                val row = runCatching { database.readOrNull { formatRow(mediaId) } }.getOrNull()
                !keptAddressGoesOn(row?.itag, row?.contentLength, recordedLength(downloadCache, mediaId), format.itag, format.contentLengthOrZero())
            } == true
            if (notTheDownloads) {
                // Asked once: whatever the fetch below brings is what the song goes on with, or a
                // walk that cannot offer the download's stream would be walked at every reopen.
                startedInDownload.remove(mediaId)
                if (known != null) Log.i(TAG, "$said: remote song (the address kept is another stream than the download this song began from, not taken)")
            }
            // A song's start on an Opus stream kept from before this phone's Opus decoder failed: not
            // taken, so that the song is fetched again in AAC, as every song is now (#381, DecoderDeath).
            // The same for an AAC one once its AAC decoder failed and Opus comes first (#478).
            // Further in, the player reads on in the encoding it has bytes of.
            val keptFailedFormat = position == 0L && DecoderDeath.refetches(formats[mediaId]?.mimeType)
            if (keptFailedFormat && known != null) Log.i(TAG, "$said: remote song (the address kept is in a format this phone's decoder failed on: fetched again)")
            known?.takeIf { !staleQuality && !notTheDownloads && !keptFailedFormat }?.let { address ->
                formats[mediaId]?.let { format ->
                    Log.i(TAG, "$said: remote song (temp cache)")
                    recoverWhenPlaying(mediaId, null)
                    return ResolvedSong.KnownStream(address, format)
                }
            }
            // Read ahead over SABR and held from here, its address forgotten since: a change of
            // network forgets them all, and the song needs no network to play. The start of the
            // format the player was given, whose file the bytes are. See SabrAhead.
            formats[mediaId]?.takeIf { !staleQuality && !notTheDownloads && !keptFailedFormat }?.let { format ->
                SabrStarts.heldAt(mediaId, position, format.itag, format.lastModified)?.let { address ->
                    Log.i(TAG, "$said: remote song (held, read ahead over SABR)")
                    return ResolvedSong.KnownStream(address, format)
                }
            }

            val one = fetches ?: return fetch(mediaId, position, staleQuality, partialCopy, said, ahead)
            return one.run(mediaId) {
                // Fetched by the other reader while this one waited, the upgrade or the clearing
                // of a partial copy done with it: its answer is this one's.
                val fetched = addresses.of(mediaId, System.currentTimeMillis())
                val format = formats[mediaId]
                if (fetched != null && fetched != known && format != null) {
                    Log.i(TAG, "$said: remote song (fetched for it a moment ago)")
                    ResolvedSong.KnownStream(fetched, format)
                } else {
                    fetch(mediaId, position, staleQuality, partialCopy, said, ahead)
                }
            }
        }

        /**
         * What a song the app counts as downloaded failed with when the player could not read it from
         * the phone and fetching it failed to connect ([failure]): see DownloadNotOnPhone. Says in the
         * log which of its causes it is, read from the download cache and the download folders, and
         * whether the phone was online: a refused connection or a timeout is no proof there is no network.
         */
        private fun downloadNotOnPhone(mediaId: String, position: Long, failure: Throwable, said: String): DownloadNotOnPhone {
            val length = runCatching { ContentMetadata.getContentLength(downloadCache.getContentMetadata(mediaId)) }.getOrDefault(C.LENGTH_UNSET.toLong())
            val held = runCatching { downloadCache.getCachedBytes(mediaId, 0, C.LENGTH_UNSET.toLong()) }.getOrDefault(0L)
            val inFolder = runCatching { downloadUtil.localMgr.isExists(mediaId)?.exists() == true }.getOrDefault(false)
            Log.w(TAG, "$said: ${DownloadNotOnPhone.said(mediaId, position, held, length, inFolder, failure.javaClass.simpleName, online = isNetworkConnected.value)}")
            return DownloadNotOnPhone(failure)
        }

        /**
         * The song's stream fetched from YouTube, its row and its address kept, with what a copy
         * already here needs done about it: [staleQuality] and [partialCopy] as [resolve] found
         * them, for a read from [position]. [said] names the resolve in the log, AHEAD or PLAYING,
         * and [ahead] is the read ahead's, which never takes a play's ask (AskedFor).
         */
        private fun fetch(mediaId: String, position: Long, staleQuality: Boolean, partialCopy: Boolean, said: String, ahead: Boolean): ResolvedSong {
            Log.i(TAG, "$said: remote song (online fetch)")

            // The whole resolve within RouteTimes.RESOLVE_MS of waiting: each step has its own
            // limit, and they used to add up to minutes. Past it the song fails as a timeout,
            // which the player tries again quietly (see onPlayerError).
            // The routes the player failed on lately go last, and mid-song the stream the player
            // has bytes of is taken when offered: see YTPlayerUtils.RouteWish.
            val wish = YTPlayerUtils.RouteWish(
                mediaId,
                songRoutes.avoid(mediaId, SystemClock.elapsedRealtime()),
                if (position > 0L) runCatching { database.readOrNull { formatRow(mediaId) } }.getOrNull()
                    ?.let { row -> row.itag to row.contentLength } else null,
                // Refused in the player under the visitorData the app has now: see SongRoutes.refused.
                refusedByPlayer = songRoutes.refused(mediaId, SystemClock.elapsedRealtime(), YouTube.visitorData.orEmpty()),
                audioOnly = forReceiver,
            )
            // A play somebody started asks YouTube once, even for a song set aside as gone, and so
            // does Play on the song the music stopped on. The read ahead is the app's own, and never
            // takes a play's ask: the player's fetch of the song does (AskedFor).
            val askedNow = !ahead && askedSongs.take(mediaId)
            val askedAgain = askedNow || (stoppedByError && stoppedOn == mediaId)
            // The answers of this walk come after this: the developer's "Stream over SABR only" starts from one of them.
            val resolveBegan = System.currentTimeMillis()
            val played = runBlocking(Dispatchers.IO) {
                try {
                    // The developer's "The next song fetched is gone from YouTube", debug builds only: see FaultInjection.callsGone.
                    if (FaultInjection.callsGone(mediaId)) Result.failure(YTPlayerUtils.SongUnavailable(FaultInjection.goneWords()))
                    else withinResolveTime(context = wish) { standIns.playbackData(mediaId, askedAgain = askedAgain) }
                } catch (e: StepTimedOut) {
                    Log.w(TAG, "$said: [$mediaId] no stream within ${StepLog.limit(e.ms)}, given up as a timeout")
                    // The routes asked last for the song were at the end of a walk that ran out of
                    // time, and on a slow network never reached: every try after it asked the same
                    // clients first and ran out the same way, while the route that had served the
                    // song waited at the back (#471). The next try asks them in their place.
                    if (wish.avoid.isNotEmpty()) {
                        songRoutes.askInPlace(mediaId, wish.avoid)
                        Log.i(TAG, "$said: [$mediaId] ran out of time with ${wish.avoid.sorted().joinToString(" ")} asked last: the next try asks them in their place")
                    }
                    Result.failure(e)
                }
            }.getOrElse { throwable ->
                // The upgrade could not be had (the network went, or the video is gone from
                // YouTube), but the copy it was meant to replace is still here. Play that rather
                // than fail a song that plays fine, and leave its row as it is, so the upgrade is
                // tried again next time.
                if (staleQuality || partialCopy) {
                    Log.i(TAG, "$said: remote song (cache kept, the new stream could not be fetched)", ErrorText.forLog(throwable))
                    return ResolvedSong.Cached
                }
                val error = when (throwable) {
                    is PlaybackException -> throwable

                    // A song counted as downloaded comes here only when the phone has not got what the
                    // player asked for: said so, not "No network connection", which was true and told
                    // nothing (#179). Still a network failure, so the network is waited for as before.
                    is ConnectException, is UnknownHostException -> if (downloadUtil.isDownloaded(mediaId)) PlaybackException(
                        getString(R.string.err_download_not_on_phone),
                        downloadNotOnPhone(mediaId, position, throwable, said),
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                    ) else PlaybackException(
                        getString(R.string.error_no_internet),
                        throwable,
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                    )

                    is SocketTimeoutException -> PlaybackException(
                        getString(R.string.error_timeout),
                        throwable,
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                    )

                    else -> PlaybackException(
                        getString(R.string.error_unknown),
                        throwable,
                        PlaybackException.ERROR_CODE_REMOTE_ERROR
                    )
                }
                // Mid-song, a fetch that got no answer (a Wi-Fi blip, a lift, a timeout) goes to
                // the player as a failure media3 tries again on its own while the buffer plays,
                // so a short drop is never heard. See Recovery.resolveFailed.
                throw Recovery.resolveFailed(position, throwable, error)
            }
            val playbackData = played.data
            val format = playbackData.format
            // The stream is another upload's, a stand-in for a song whose own id is gone.
            val standIn = played.from != mediaId

            // Further into a song with parts of it cached from another upload: the player has
            // that upload's index in hand, and what would be fetched now is not what it points
            // into. Nothing can be carried on. The parts go and this load fails, so that the
            // next start of the song takes it from this stream alone. Only when the format row
            // says so beyond doubt, the same itag and another length: a row that cannot be read,
            // or another quality of the same upload, is left as it has always been.
            if (position > 0L) {
                val part = runCatching { database.readOrNull { formatRow(mediaId) } }.getOrNull()
                if (anotherUpload(part?.itag, part?.contentLength, format.itag, format.contentLengthOrZero())) {
                    Log.w(TAG, "$said: remote song (what is cached of it is another upload's, dropped; this load fails)")
                    runCatching { playerCache.removeResource(mediaId) }
                        .onFailure { Log.w(TAG, "Could not drop the cached parts of $mediaId", it) }
                    throw PlaybackException(
                        getString(R.string.error_cached_part_stale),
                        null,
                        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                    )
                }
            }

            // The lower-quality copy goes now that the new stream is in hand, not before, so a
            // failed fetch never costs the copy that plays offline. It has to go at all because
            // the cache serves by the song's id whatever address comes back from here: the old
            // bytes kept playing while the row below was rewritten to the new quality, and the
            // song never counted as stale again.
            // And only for a stream that answered its status check: the last fallback client's is
            // taken unchecked, and one of those failing partway would have cost the offline copy.
            // Without the check the cached copy plays, as if the upgrade had never been asked
            // for, and nothing about the song is rewritten.
            // A copy that stops partway is not kept this way: carried on from with a stream other
            // than its own, it would hold two encodings. It goes below instead.
            // Nor is a whole copy of the song given up for a stand-in's stream, however sure the
            // match: the copy is the song, and the stand-in only very likely is.
            // Nor for the web client's video stream (Unreleased.WEB_VIDEO_STREAM): its AAC of about
            // 96 kbps is no upgrade, and the cache keeps nothing of it.
            val videoStream = Unreleased.WEB_VIDEO_STREAM && format.itag == YTPlayerUtils.VIDEO_STREAM_ITAG
            if (staleQuality && (!playbackData.validated || standIn || videoStream) && !partialCopy) {
                val why = if (standIn) "a stand-in's" else if (videoStream) "the web client's video stream" else "not checked"
                Log.i(TAG, "$said: remote song (cache kept, the new stream was $why)")
                return ResolvedSong.Cached
            }
            // The song from its start with nothing of it cached there, and parts further in: the
            // cache gives up a song's parts one at a time, the oldest first. They are held to the
            // test a part from the start is, or the song would be fetched from this stream as far
            // as them and carried on in theirs.
            val laterParts = !staleQuality && !partialCopy && position == 0L &&
                    runCatching { playerCache.getCachedSpans(mediaId).isNotEmpty() }.getOrDefault(false)
            if (staleQuality) {
                runCatching { playerCache.removeResource(mediaId) }
                    .onFailure { Log.w(TAG, "Could not drop the lower-quality copy of $mediaId", it) }
            } else if (partialCopy || laterParts) {
                // The format row was written by the fetch that filled the copy. A database that
                // does not answer is taken as a row that does not match: the part is given up and
                // the song fetched from its start, since nothing says the part is of this stream.
                // The same itag is not enough since a song can be played from a stand-in: that is
                // another upload, and its bytes are not the copy's. See sameStream.
                val copy = runCatching { database.readOrNull { formatRow(mediaId) } }.getOrNull()
                if (!sameStream(copy?.itag, copy?.contentLength, format.itag, format.contentLengthOrZero())) {
                    Log.i(TAG, "$said: remote song (partial copy was itag ${copy?.itag}, ${copy?.contentLength} bytes, the stream is ${format.itag}, ${format.contentLengthOrZero()} bytes, starting over)")
                    runCatching { playerCache.removeResource(mediaId) }
                        .onFailure { Log.w(TAG, "Could not drop the partial copy of $mediaId", it) }
                }
            }

            database.query {
                upsertFormatKeepingLoudness(
                    FormatEntity(
                        id = mediaId,
                        itag = format.itag,
                        mimeType = format.mimeType.split(";")[0],
                        codecs = format.codecsOrEmpty(),
                        bitrate = format.bitrate,
                        sampleRate = format.audioSampleRate,
                        contentLength = format.contentLengthOrZero(),
                        loudnessDb = playbackData.audioConfig?.effectiveLoudnessDb,
                        qualityTier = cacheTier(audioQualityNow(), metered()),
                        playbackTrackingUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                    )
                )
            }
            // Kept for the song's start as well: the next song is resolved ahead, before its row
            // could be read for it (levelAtSongStart).
            knownLoudness.remember(mediaId, playbackData.audioConfig?.effectiveLoudnessDb)
            // The stream's answer, when it says what it is, before any sound (Unreleased.PODCASTS): an episode reached from
            // a radio, a link or Home is then known as one from its first moment. Not every client's answer carries it;
            // an episode's own metadata says so on its way to the player too (Episodes.says, onMediaItemTransition).
            if (Unreleased.PODCASTS && playbackData.videoDetails?.musicVideoType == MUSIC_VIDEO_TYPE_PODCAST_EPISODE) episodes.know(mediaId)
            recoverWhenPlaying(mediaId, playbackData)

            // The developer's "Stream over SABR only": the same answer over SABR instead of its
            // direct address, the walk otherwise as it always is (playback/sabr/SabrOver).
            val streamed = if (BuildConfig.PREVIEW_FEATURES && Unreleased.SABR && YTPlayerUtils.sabrOnly) {
                // From the answer for the upload played, paced by the song the player asked for.
                SabrOver.over(played.from, playbackData, since = resolveBegan, clockId = mediaId) ?: playbackData
            } else {
                playbackData
            }
            val streamUrl = streamed.streamUrl

            // Kept whether or not it answered its check. The rest of the song is fetched from it,
            // and the player failing on it is what takes it out again.
            // What is kept is the stream played, the SABR one when the switch made one.
            addresses.keep(
                mediaId, streamUrl, System.currentTimeMillis() + (streamed.streamExpiresInSeconds * 1000L),
                // Under its own id only: a stand-in's route is another song's.
                client = streamed.client.takeIf { !standIn },
                checked = streamed.validated,
            )
            formats[mediaId] = format
            return ResolvedSong.NewStream(streamed)
        }
    }

    /**
     * Starts the server a receiver fetches the queue's songs from, or returns the one already
     * running.
     *
     * It listens on the phone's address on Wi-Fi, serves only songs in the current queue, finds
     * them through a [SongResolver] of its own, and stops by itself when that Wi-Fi goes. Debug
     * builds try port 47800 first and also listen on loopback there, so one adb forward covers
     * every test run. Null with casting off, without Wi-Fi, or when no socket can be opened.
     */
    fun startCastServer(): CastServer? {
        if (!Unreleased.CASTING) return null
        synchronized(castLock) {
            castServer?.let { running ->
                if (running.isRunning) return running
                stopCastServerLocked()
            }
            val wifi = CastNetwork.wifi(connectivityManager)
            if (wifi == null) {
                Log.i(TAG, "Casting needs Wi-Fi")
                return null
            }
            val source = ServiceCastSource(
                resolver = SongResolver(forReceiver = true).also { castResolver = it },
                cacheSource = createCacheDataSource(),
                downloadCache = downloadCache,
                playerCache = playerCache,
                contentResolver = contentResolver,
                // The bounded read the player's own resolver uses: a database that does not answer is a row that is not there.
                storedFormat = { id -> database.readOrNull { formatRow(id) } },
                // As the player fetches a stream: over the family the address was issued to, and a
                // web client's with its page's headers. See StreamFamily.Calls.
                directSource = DefaultDataSource.Factory(
                    this,
                    SabrOrHttp.Factory(OkHttpDataSource.Factory(StreamFamily.Calls(StreamFamily.streamClient(YouTube.proxy)))),
                ),
                isLocalFile = { id -> queueBoard.getCurrentQueue()?.findSong(id)?.isLocal == true },
                fetchAac = { id ->
                    runBlocking(Dispatchers.IO) {
                        YTPlayerUtils.playerResponseForPlayback(
                            id,
                            audioQuality = audioQualityNow(),
                            connectivityManager = connectivityManager,
                            preferredMime = CastFormats.AAC_MIME,
                        )
                    }.getOrThrow()
                },
            )
            val server = CastServer(
                source,
                wifi.address,
                isServable = { id -> queueBoard.getCurrentQueue()?.findSong(id) != null },
                port = if (BuildConfig.DEV_BUILD) CastServer.DEBUG_PORT else 0,
                alsoLoopback = BuildConfig.DEV_BUILD,
                // For a renderer that takes only raw audio: the song decoded on the phone.
                pcmDecoder = if (Unreleased.CAST_PCM) MediaCodecPcmDecoder() else null,
            )
            try {
                server.start()
            } catch (e: IOException) {
                Log.w(TAG, "The cast server could not start", e)
                return null
            }
            castServer = server
            castNetworkWatch = CastNetwork.watch(connectivityManager, wifi) { stopCastServer(server) }
            return server
        }
    }

    /**
     * Stops the cast server, which ends every song it is sending. With [only], stops it only if it
     * is still that one, so a late word about an old network cannot stop a newer server.
     */
    fun stopCastServer(only: CastServer? = null) {
        synchronized(castLock) {
            if (only != null && castServer !== only) return
            stopCastServerLocked()
        }
    }

    private fun stopCastServerLocked() {
        castNetworkWatch?.let { runCatching { connectivityManager.unregisterNetworkCallback(it) } }
        castNetworkWatch = null
        castServer?.stop()
        castServer = null
    }

    /**
     * Hands playback to a receiver. The queue, the song, where it is and whether it plays go to a new
     * [RemotePlayer]; the screens, the notification and the queue board follow it through [player];
     * and the phone's own player stops. It plays there if [play], or if the phone was playing when
     * [play] is null. Null with casting off. Main thread.
     *
     * The phone's player is stopped and emptied, not just paused. A player holding a song keeps the
     * rest of that song's cache locked, so the bytes the server reads for the receiver would not be
     * cached (seen on the emulator, 27 Sep). Emptying it also closes the play in progress there as it
     * stands, through the analytics listener that stays on it; with no transition behind it, it is
     * recorded as a stop.
     */
    internal fun handOverTo(link: ReceiverLink, server: CastServer, play: Boolean?, onLost: (ReceiverStatus) -> Unit): RemotePlayer? {
        val routed = routedPlayer ?: return null
        val exo = exoPlayer
        // After a cold start the saved queue waits unloaded until something plays, and a receiver
        // handed the empty player got nothing: no song there, and a replay button on the phone.
        // Loaded here instead, at the song and place it was left, as a play would load it.
        if (exo.mediaItemCount == 0) queueBoard.setCurrQueue()
        val remote = RemotePlayer(
            Looper.getMainLooper(),
            link,
            server,
            items = List(exo.mediaItemCount) { exo.getMediaItemAt(it) },
            startIndex = exo.currentMediaItemIndex,
            startMs = exo.currentPosition,
            playWhenReady = play ?: exo.playWhenReady,
            repeatMode = exo.repeatMode,
            shuffle = exo.shuffleModeEnabled,
            onLost = onLost,
        )
        exo.removeListener(this)
        isCasting = true
        checkpointJob?.cancel()
        // The play in progress on the phone is closed by its own stats when the player is emptied
        // below, as a stop: nothing has to be told to the play book here.
        effectsSession.close()
        headTracking.stop(glideHome = false)
        proximityVolume.stop()
        routed.routeTo(remote)
        remote.addListener(this)
        // Where the phone's play stopped, for its row: the receiver's play carries it on from there (0.13.5).
        exo.currentMediaItem?.mediaId?.let { lastKnownPosition[it] = exo.currentPosition }
        exo.stop()
        exo.clearMediaItems()
        remote.prepare()
        // The song carries on on the receiver: its play there begins as a new queue's would (0.13.5's cast listens),
        // and its row, opened at the receiver's first sound, carries on the one the phone just stopped.
        castTransition(remote.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        return remote
    }

    /**
     * Takes playback back from [remote]: the phone's player gets the list as the cast left it (the
     * queue board's changes went to the receiver), the song and the position the receiver had
     * reached, and plays if [play]. Main thread.
     */
    internal fun takeBack(remote: RemotePlayer, play: Boolean) {
        val routed = routedPlayer ?: return
        val exo = exoPlayer
        val items = List(remote.mediaItemCount) { remote.getMediaItemAt(it) }
        val index = remote.currentMediaItemIndex
        val position = remote.positionNow
        // The play on the receiver ends where it was, as a stop: the phone's, which carries it on, links to it.
        closeCastPlay(null, positionNow = position)
        remote.removeListener(this)
        // Loaded before anything is routed to it, so the screens and the session go straight from
        // the receiver's song to the same song here, never through an empty player.
        if (items.isNotEmpty()) {
            exo.setMediaItems(items, index.coerceIn(items.indices), position)
            exo.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(items.size))
            exo.prepare()
        }
        exo.repeatMode = remote.repeatMode
        exo.shuffleModeEnabled = remote.shuffleModeEnabled
        exo.playWhenReady = play
        isCasting = false
        routed.routeTo(exo)
        exo.addListener(this)
        remote.release()
        // This service missed the new list going in, so it starts on the song as a new queue would.
        noteTransition(exo.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        currentMediaMetadata.value = activePlayer.currentMetadata
        queueBoard.setCurrQueuePosIndex(activePlayer.currentMediaItemIndex)
        updateWidget()
        updateNotification()
    }

    /**
     * What the setting says right now, as Battery use has it: Low on mobile data in Saver
     * (BatteryUse.quality). Read live, because it can change between songs. A copy cached at Low
     * on mobile data is then not taken for one to fetch again there, and is fetched again on Wi-Fi.
     */
    private fun audioQualityNow(): AudioQuality {
        val quality by enumPreference(this@MusicService, AudioQualityKey, AudioQuality.AUTO)
        return BatteryUse.quality(quality, metered(), batteryMode)
    }

    /**
     * Whether the cached copy was fetched at a lower setting than the one now in force.
     *
     * Null means it was cached before any of this was recorded, which is treated as no and left
     * alone: re-fetching everybody's entire cache the first time they update is not a reasonable
     * thing to do to someone's data allowance.
     *
     * Delegates to isStaleQualityTier (DownloadUtil.kt), the same rank rule a download's own
     * resolver uses to decide whether to copy a cached file or fetch fresh.
     *
     * Also a copy in Opus once this phone's Opus decoder has failed in this run: fetched again the
     * same way, in AAC, rather than played through a decoder that died (#381, DecoderDeath).
     */
    private fun shouldUpgradeCached(mediaId: String): Boolean {
        // A database that does not answer is taken as a copy of unknown quality, so the copy plays
        // as it is. Given up: the better copy, until the song is next started with the database
        // answering.
        val stored = runCatching { database.readOrNull { formatRow(mediaId) } }.getOrNull()
        return isStaleQualityTier(stored?.qualityTier, audioQualityNow(), metered = metered(), storedBitrate = stored?.bitrate) ||
            DecoderDeath.refetches(stored?.mimeType)
    }

    /** Whether the connection is metered now, as Auto's choice of stream reads it (AudioPick); metered when it cannot be told. */
    private fun metered(): Boolean = runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)

    /** The chain with AutoMix's stage after all of it, with Unreleased.AUTOMIX on; as it is otherwise. */
    private fun withAutomix(chain: AudioProcessorChain): AudioProcessorChain {
        val stage = automixStage
        return if (Unreleased.AUTOMIX && stage != null) AutomixProcessorChain(chain, stage) else chain
    }

    /** The sink, told of for AutoMix's stage, with Unreleased.AUTOMIX on; as it is otherwise. */
    private fun withAutomix(sink: AudioSink): AudioSink {
        val stage = automixStage
        return if (Unreleased.AUTOMIX && stage != null) AutomixAudioSink(sink, stage) else sink
    }

    /** What AutoMix's guards need from this service. Main thread. */
    private fun automixConditions() = AutomixController.Conditions(
        casting = isCasting,
        sleepTimer = sleepTimer.isActive,
        // The setting, not whether it runs: with it on, the output can be set up with the short
        // buffer for any song (OutputBufferSize), and a blend's drain does not count on that.
        headTracking = headTrackingWanted,
        upmix = spatialUpmixProcessor.enabled,
        ambience = binauralProcessor.enabled && binauralProcessor.ambience > 0f,
        ffmpeg = ENABLE_FFMETADATAEX && audioDecoder != DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF,
        normalizeNow = normalizeFactor.value,
        normalizeNowId = automixNormalizeId,
        volume = heardVolume,
        forcedStyle = if (BuildConfig.DEV_BUILD) automixForcedStyle else null,
        soundBeforeMix = gainProcessor.gain > 1f || !equalizerProcessor.settings.isFlat || binauralProcessor.enabled || spatialUpmixProcessor.enabled,
    )

    /**
     * [songId]'s level as Mix's stage would scale it now (AutomixVolume.songAttenuation): its
     * loudness normalisation, and the in-app volume where it is above 100%. For the transition
     * editor's preview and its Auto; the volume under 100% stays the player's, [playerVolume].
     * Reads the database: call it off the main thread.
     */
    fun mixLevelOf(songId: String): Double =
        AutomixVolume.songAttenuation(automixNormalization(songId)?.first ?: normalizeFactor.value, heardVolume)

    /** A song's normalisation by the rule the player uses, from what is stored: the bounded read, on IO. */
    private fun automixNormalization(id: String): Pair<Float, Boolean>? {
        val normalize = automixNormalizeAudio
        val (loudness, isLocal) = storedLoudness(id)
        return Normalization.factor(loudness, isLocal, normalize) to Normalization.isFinal(loudness, isLocal, normalize)
    }

    /** A song's stored loudness, null when none, and whether it is a file on the phone: the bounded read, on IO. */
    private fun storedLoudness(id: String): Pair<Double?, Boolean> {
        val loudness = database.readOrNull { formatRow(id) }?.loudnessDb
        val isLocal = queueBoard.getCurrentQueue()?.findSong(id)?.isLocal ?: (database.readOrNull { songRow(id) }?.isLocal == true)
        return loudness to isLocal
    }

    /**
     * The equalizer and the levelling for the raw audio a cast sends (CastSound), as the phone's own
     * player has them now: a new one for each cast, which keeps the loudness of the songs it sends.
     */
    fun castSound(): CastSound = CastSound(
        equalizer = { equalizerProcessor.settings },
        normalize = { castNormalizeAudio },
        loudness = { id -> storedLoudness(id).let { (db, local) -> CastSound.Loudness(db, local) } },
    )

    private fun createRenderersFactory(gaplessOffloadAllowed: Boolean): DefaultRenderersFactory {
        if (ENABLE_FFMETADATAEX) {
            return object : NextRenderersFactory(this@MusicService) {
                // An Opus decoder made to die on purpose, in a debug build only: see FaultInjection.codecs.
                override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory =
                    super.getCodecAdapterFactory().let { if (FaultInjection.enabled) FaultInjection.codecs(it) else it }

                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean
                ): AudioSink? {
                    return DefaultAudioSink.Builder(this@MusicService)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        // The parameter was being taken and thrown away, so the chain ran in 16
                        // bit whatever anyone asked for. GainAudioProcessor has handled
                        // ENCODING_PCM_FLOAT since it was written; it had simply never been given
                        // any, and every normalised track was rounded back to 16 bit after the
                        // multiply for no reason.
                        .setEnableFloatOutput(enableFloatOutput)
                        .setAudioTrackBufferSizeProvider(outputBufferSize)
                        .setAudioProcessorChain(
                            withAutomix(
                                DefaultAudioSink.DefaultAudioProcessorChain(
                                    // Upmix last: gain works on the two channels it was written for,
                                    // and anything derived from them is derived from the gained
                                    // result rather than being gained separately. Only one of the two
                                    // spatial stages is ever on. The equalizer comes straight after the
                                    // gain, so spatial audio is handed the curve the listener chose.
                                    arrayOf(gainProcessor, equalizerProcessor, binauralProcessor, spatialUpmixProcessor),
                                    quietSilenceSkipper(),
                                    SonicAudioProcessor()
                                )
                            )
                        )
                        .setAudioOffloadSupportProvider(if (!gaplessOffloadAllowed) OtOffloadSupportProvider(context) else DefaultAudioOffloadSupportProvider(context))
                        .build()
                        .let { withAutomix(it) }
                        .let { LevelTapAudioSink(it, levelTap) }
                }
            }
                .setEnableDecoderFallback(true)
                .setEnableAudioFloatOutput(highPrecisionAudio)
                .setExtensionRendererMode(audioDecoder)
        } else {
            return object : DefaultRenderersFactory(this) {
                // An Opus decoder made to die on purpose, in a debug build only: see FaultInjection.codecs.
                override fun getCodecAdapterFactory(): MediaCodecAdapter.Factory =
                    super.getCodecAdapterFactory().let { if (FaultInjection.enabled) FaultInjection.codecs(it) else it }

                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean
                ): AudioSink? {
                    return DefaultAudioSink.Builder(this@MusicService)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        // The parameter was being taken and thrown away, so the chain ran in 16
                        // bit whatever anyone asked for. GainAudioProcessor has handled
                        // ENCODING_PCM_FLOAT since it was written; it had simply never been given
                        // any, and every normalised track was rounded back to 16 bit after the
                        // multiply for no reason.
                        .setEnableFloatOutput(enableFloatOutput)
                        .setAudioTrackBufferSizeProvider(outputBufferSize)
                        .setAudioProcessorChain(
                            withAutomix(
                                DefaultAudioSink.DefaultAudioProcessorChain(
                                    // Upmix last: gain works on the two channels it was written for,
                                    // and anything derived from them is derived from the gained
                                    // result rather than being gained separately. Only one of the two
                                    // spatial stages is ever on. The equalizer comes straight after the
                                    // gain, so spatial audio is handed the curve the listener chose.
                                    arrayOf(gainProcessor, equalizerProcessor, binauralProcessor, spatialUpmixProcessor),
                                    quietSilenceSkipper(),
                                    SonicAudioProcessor()
                                )
                            )
                        )
                        .setAudioOffloadSupportProvider(if (!gaplessOffloadAllowed) OtOffloadSupportProvider(context) else DefaultAudioOffloadSupportProvider(context))
                        .build()
                        .let { withAutomix(it) }
                        .let { LevelTapAudioSink(it, levelTap) }
                }
            }
                // A decoder that fails to start hands the song to the phone's next one for the
                // format, as in the full app, rather than stopping it. One that fails once started
                // is DecoderDeath's (#381, #478).
                .setEnableDecoderFallback(true)
                .setEnableAudioFloatOutput(highPrecisionAudio)
        }
    }


// Misc

    /**
     * Whether the queue sheet folds the far end of the queue away, said again for the queue now
     * current: on for a radio or a mix with the setting on, off for anything else.
     *
     * Only the pass used to say, and no pass runs on a queue just loaded, so after a switch from a
     * radio to a playlist the playlist stayed folded until its second song, and a radio came back
     * unfolded. Called on every song change, when the setting changes and whenever a queue is
     * loaded into the player (QueueBoard.setCurrQueue). Main thread.
     */
    fun refreshAdaptiveTail() {
        adaptiveTailActive.value = adaptiveQueueMode.isOn && queueBoard.getCurrentQueue()?.playlistId != null
        refreshMix()
        refreshSmart()
    }

    /**
     * Mix: which playlist the queue now current was started from, said again whenever the queue
     * or its links change, on the same calls as [refreshAdaptiveTail]. Main thread.
     */
    private fun refreshMix() {
        if (!Unreleased.AUTOMIX_EDITOR) return
        mixPlaylistId.value = queueBoard.getCurrentQueue()?.id?.let { QueueLinks.decode(mixQueueLinks)[it] }
    }

    /**
     * Mix: the queue just started came from [playlistId], or from no library playlist when null,
     * which also clears a link left by an earlier queue of the same title. Main thread.
     */
    private fun linkMixQueue(playlistId: String?) {
        if (!Unreleased.AUTOMIX_EDITOR) return
        val q = queueBoard.getCurrentQueue() ?: return
        val alive = queueBoard.getAllQueues().map { it.id }.toSet()
        // At once for the switch, then into the settings so a restored queue keeps it.
        mixQueueLinks = QueueLinks.with(mixQueueLinks, q.id, playlistId, alive)
        refreshMix()
        scope.launch(Dispatchers.IO) {
            dataStore.edit { it[MixQueueLinksKey] = QueueLinks.with(it[MixQueueLinksKey] ?: emptySet(), q.id, playlistId, alive) }
        }
    }

    /**
     * Mix: what keeps every change plain right now (casting, repeat one, a speed, skip silence,
     * spatial settings, the FFmpeg decoder, a sleep timer), for the playlist's Mix row and pills,
     * in the order AutoMix's guards ask. Null when nothing does, and always without the flag.
     * Main thread.
     */
    fun mixBlocker(): PlainReason? {
        if (!Unreleased.AUTOMIX_EDITOR) return null
        val c = automixConditions()
        val parameters = exoPlayer.playbackParameters
        return Pills.blocker(
            PlayerFacts(
                casting = c.casting,
                repeatOne = exoPlayer.repeatMode == REPEAT_MODE_ONE,
                speedChanged = parameters.speed != 1f || parameters.pitch != 1f,
                skipSilence = exoPlayer.skipSilenceEnabled,
                // Head tracking holds no change back, here as at playback (AutomixGuards, his word of 6 Nov 2026).
                spatial = c.upmix || c.ambience,
                decoder = c.ffmpeg,
                sleepTimer = c.sleepTimer,
            )
        )
    }

    /**
     * Whether AutoMix mixes the queue playing: the prototype's one setting, or with Mix
     * (Unreleased.AUTOMIX_EDITOR) the switch of the library playlist the queue was started from,
     * which replaces that setting. Never without Unreleased.AUTOMIX.
     */
    private fun automixWanted(): Flow<Boolean> = when {
        !Unreleased.AUTOMIX -> flowOf(false)
        Unreleased.AUTOMIX_EDITOR -> combine(
            mixPlaylistId,
            dataStore.data.map { it[MixPlaylistsKey] ?: emptySet() },
        ) { playlist, on -> playlist != null && playlist in on }
        else -> dataStore.data.map { it[AutomixKey] ?: false }
    }.distinctUntilChanged()

    /**
     * Crossfade's length in seconds while it is on, null while it is off: off when absent, and
     * never without Unreleased.CROSSFADE, nor without Unreleased.AUTOMIX, whose stage it plays on.
     */
    private fun crossfadeWanted(): Flow<Int?> = when {
        !Unreleased.AUTOMIX || !Unreleased.CROSSFADE -> flowOf(null)
        else -> dataStore.data.map { if (it[CrossfadeKey] == true) Crossfade.seconds(it[CrossfadeSecondsKey]) else null }
    }.distinctUntilChanged()

    /**
     * Something in the current run changed: the queue sheet hears of it, and the file is written two
     * seconds after the last such change. Main thread.
     */
    private fun adaptiveChanged() {
        reachedInQueue.value = heard.reached.toSet()
        byHandInQueue.value = heard.byHand.toSet()
        publishAdaptive()
        if (!persistentQueue) return
        adaptiveMemoryWrite?.cancel()
        adaptiveMemoryWrite = scope.launch {
            delay(ADAPTIVE_MEMORY_WAIT_MS)
            writeAdaptiveMemory()
        }
    }

    /**
     * Writes the radios' memory: the text made here, on the main thread that owns it, the file
     * written on the scope that outlives the service. Not while listening history is paused, for the
     * skips and keeps: what the queue played is the queue's own state and is written either way.
     */
    private fun writeAdaptiveMemory() {
        adaptiveMemoryWrite = null
        val text = AdaptiveMemory.encode(heard.saved(), withEvidence = !listenHistoryPaused)
        val file = File(filesDir, AdaptiveMemory.FILE)
        lastingScope.launch(adaptiveMemoryDispatcher) {
            runCatching {
                val atomic = AtomicFile(file)
                val out = atomic.startWrite()
                try {
                    out.write(text.toByteArray())
                    atomic.finishWrite(out)
                } catch (e: Exception) {
                    atomic.failWrite(out)
                    throw e
                }
            }.onFailure { Log.w(TAG, "Adaptive queue: could not save what the radios played", it) }
        }
    }

    /** What the last process saved of the radios, or nothing. Off the main thread. */
    private fun readAdaptiveMemory(): List<AdaptiveMemory.Run> = runCatching {
        val file = File(filesDir, AdaptiveMemory.FILE)
        if (!file.exists()) emptyList() else AdaptiveMemory.decode(String(AtomicFile(file).readFully()))
    }.onFailure { Log.w(TAG, "Adaptive queue: could not read what the radios played", it) }.getOrDefault(emptyList())

    /**
     * What a pass was asked for: [strong] reaches further, as after a seek forward or a like, for
     * the pass a release runs; [skip] next was pressed before half the song; [like] the song
     * playing was liked. [run] is the run it was asked in (AdaptiveQueue.Heard.runKey), and it
     * runs in no other: a queue switched to meanwhile has not been heard yet, and a pass carried
     * over to it judged the whole of it by its first song. [held] when the queue sheet held it
     * back: the songs it showed stay as they were seen, so the pass keeps the ordinary lock. Asks
     * for the same run that arrive within a pass's wait merge into one; one for another run takes
     * the place of the old.
     */
    private data class PassAsk(
        val run: String,
        val strong: Boolean,
        val skip: Boolean = false,
        val like: Boolean = false,
        val held: Boolean = false,
    ) {
        fun merge(other: PassAsk?) = if (other == null || other.run != run) this
            else PassAsk(run, strong || other.strong, skip || other.skip, like || other.like, held && other.held)
    }

    /** A pass turned away while the queue sheet was open. Main thread. */
    private var passWaiting: PassAsk? = null

    /** The queue sheet has closed: the pass it held back runs now, if its run is still the one playing. Main thread. */
    private fun askAgainAfterSheet() {
        if (queueSheetOpen) return
        val ask = passWaiting ?: return
        passWaiting = null
        if (ask.run != heard.runKey) {
            Log.d(TAG, "Adaptive queue: not now (the run changed)")
            return
        }
        replanQueueTail(strong = ask.strong, skip = ask.skip, like = ask.like, held = true)
    }

    /** Every pass waiting, held back by the sheet or being worked out, given up. Main thread. */
    private fun dropPasses() {
        passJob?.cancel()
        passJob = null
        passAsk = null
        passWaiting = null
    }

    /** Whether the song that just started was moved to by skip on error, which says nothing about the song left. Main thread. */
    private var transitionFromError = false

    /** Set by skipOnError just before it moves on, read and cleared by the transition that follows. */
    @Volatile private var skippingOnError = false

    /** The same, set by passOverBlocked: moving past a blocked artist's song says nothing about it either. */
    @Volatile private var skippingBlocked = false

    /**
     * The song the player was last ready to play, since the last change of song: set by onEvents,
     * cleared by onMediaItemTransition. A song YouTube calls gone before it was ever ready is
     * passed over (passOverGone); one that played some of itself first is not. Main thread.
     */
    private var readyFor: String? = null

    /**
     * The music was stopped by passOverBlocked on a blocked artist's song with nothing after it to
     * go on to. A queue that then grows, a radio filling up behind the song it started from, plays
     * on from the first song that is not blocked. Main thread.
     */
    private var stoppedOnBlocked = false

    /**
     * Where that stop was, the run of the queue and the song ([playingAt]). Songs coming in behind
     * pass over a song not to play only while it is still that song of that run: one current
     * since became so by the listener's pick. Main thread.
     */
    private var stoppedAt: String? = null

    /**
     * The run of a queue playQueue started on a song nobody picked, a list or an album of more
     * than one song started whole with its Play or Shuffle button (DontPlaySkip.startIsPick), until
     * that start's own song change reads it: a song not to play it lands on is passed over. 0 for
     * none, so the song every other load starts on plays, the car's lists and the queue restored
     * at launch among them. Main thread.
     */
    private var unpickedStart = 0L

    /**
     * The blocked song the music last stopped on and when, elapsed time: the same stop made again
     * straight after, while its queue is still loading or as its start asks to play, says nothing
     * a second time. Three lines in a row were seen on the emulator for one link (1 Nov 2026).
     */
    private var lastBlockedStop: Pair<String, Long>? = null

    /** The same, set by passOverAiSong: the AI filter moving on says nothing about the song left either. */
    @Volatile private var skippingAiSong = false

    /**
     * Drops songs further down the queue that no longer suit what is being played.
     *
     * Runs on every transition and almost always does nothing. See [AdaptiveQueue] for the rules;
     * the short version is that the next few songs are untouchable, order is never rearranged, and
     * at most a fraction of the tail can go at once.
     *
     * The session's character is read from what this queue has played, in the order it was heard
     * (AdaptiveQueue.Heard), rather than from the database: those songs are exactly "what you have
     * been listening to in this sitting", and reading them costs nothing on a thread that must not
     * block.
     *
     * With Unreleased.ADAPTIVE_PASS the pass that also puts fresh picks in runs instead, a second
     * after the last ask ([askPass]); without it, the one below, which only takes songs out, with
     * what it learns from skips, likes and plain runs.
     */
    /**
     * @param strong the listener just said something clear, so reach further and lock less.
     * @param skip next was pressed before half the song (AdaptiveQueue.Leave.SKIPPED).
     * @param like the song playing was just liked.
     * @param held the queue sheet held this back, and showed the songs it now locks as settled.
     */
    private fun replanQueueTail(strong: Boolean = false, skip: Boolean = false, like: Boolean = false, held: Boolean = false) {
        // A follower's queue is the leader's, song for song: nothing is changed in it here.
        if (together.value?.following == true) return
        if (!adaptiveQueueMode.isOn) return
        val q = queueBoard.getCurrentQueue() ?: return
        // A radio tail is one the app chose; a playlist, an album or a list made by hand is one
        // the listener chose, and it plays as chosen whatever the setting says. Before 0.12 "Any
        // queue" planned those too.
        if (q.playlistId == null) {
            Log.d(TAG, "Adaptive queue: not now (not a radio)")
            return
        }
        // While casting the phone does not know where the receiver was in a song, so it cannot
        // tell a skip from a song heard: nothing is planned until the music is back here.
        if (isCasting) {
            Log.d(TAG, "Adaptive queue: not now (casting)")
            return
        }
        val ask = PassAsk(heard.runKey, strong, skip, like, held)
        // Not while somebody is reading it. A list that rearranges under a finger is the one
        // thing this must never do. Asked for again when the sheet closes.
        if (queueSheetOpen) {
            passWaiting = ask.merge(passWaiting)
            Log.d(TAG, "Adaptive queue: not now (sheet open)")
            return
        }
        if (Unreleased.ADAPTIVE_PASS) {
            askPass(ask)
            return
        }
        // A queue that is not the run being heard, or of which only the song it began on has
        // been, is not planned: see Heard.begun. A like is the listener speaking, and is answered.
        if (AdaptiveQueue.runKey(q.id, q.runId) != heard.runKey || (!like && !heard.begun)) return
        // Skip on error moving past a song that failed is not the listener reaching further.
        val reach = strong && (like || !transitionFromError)

        val current = activePlayer.currentMediaItemIndex
        val count = activePlayer.mediaItemCount
        // Held back by the open sheet, the four songs it showed as settled stay so after it closes.
        val locked = if (reach && !held) AdaptiveQueue.STRONG_LOCKED else AdaptiveQueue.LOCKED
        // From the furthest song this queue has reached, not from the one playing: after going
        // back, the songs in between were heard and the few after them seen. See settledThrough.
        val ids = (0 until count).map { i -> runCatching { activePlayer.getMediaItemAt(i).mediaId }.getOrNull() }
        val settled = AdaptiveQueue.settledThrough(current, ids, { it }, heard.reached)
        val start = AdaptiveQueue.tailStart(settled, count, locked) ?: return

        // What was heard last, newest first. The places before the song playing are that only
        // while playback moves forward: after going back to the first song they were nothing.
        val recent = heard.titles(TagFit.WINDOW).filterNotNull()
        val context = TagFit.context(recent.map { SongTags.of(it) })
        if (!context.known) return

        // Never a song the listener put in or moved by hand: that place is theirs.
        val tail = (start until count).mapNotNull { i ->
            runCatching {
                val item = activePlayer.getMediaItemAt(i)
                Triple(i, item.mediaMetadata.title?.toString(), item.metadata?.artists?.map { it.name }.orEmpty())
                    .takeIf { item.mediaId !in heard.byHand }
            }.getOrNull()
        }
        if (tail.isEmpty()) return

        val turnedDown = heard.turnedDown()
        val plainRun = AdaptiveQueue.plainRun(heard.titles(AdaptiveQueue.PLAIN_RUN))
        val plan = AdaptiveQueue.plan(
            tail,
            { it.second },
            context,
            dropShare = if (reach) AdaptiveQueue.STRONG_DROP_SHARE else AdaptiveQueue.MAX_DROP_SHARE,
            artists = { it.third },
            turnedDown = turnedDown,
            plainRun = plainRun,
        )
        if (!plan.changed) return

        // Descending, so each removal cannot shift the index of the next one.
        var removed = 0
        plan.dropped.sortedByDescending { it.first }.forEach { (index, _) ->
            if (queueBoard.removeCurrentQueueSong(index)) {
                runCatching { activePlayer.removeMediaItem(index) }
                removed++
            }
        }
        hiddenTailChanged.value = hiddenTailChanged.value + 1
        Log.d(TAG, "Adaptive queue: dropped ${plan.dropped.size} of ${tail.size} upcoming, strong=$reach" +
            ", turned down ${turnedDown.artists.size} artists and ${turnedDown.songs.size} songs, plain run=$plainRun")
        // The queue says what it took out, as the pass that also puts picks in does.
        if (removed > 0) {
            heard.note = AdaptiveNote.Note(AdaptiveNote.Kind.DROPPED, removed, setAt = heard.played)
            adaptiveChanged()
        }
    }

    // ---- The pass that puts fresh picks in (Unreleased.ADAPTIVE_PASS): asked for on the main
    // thread, read and planned on the adaptive queue's own thread, applied on the main thread
    // again after checking that nothing it was planned for has moved.

    /** The adaptive queue's reads and its planning, one pass at a time, never on the player's thread. */
    private val adaptiveDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** The pass waiting out its second or being worked out, and what it was asked for. Main thread. */
    private var passJob: Job? = null
    private var passAsk: PassAsk? = null

    /**
     * The taste, read at most as often as Battery use has it (BatteryUse.tasteKeptMs: every five
     * minutes on Full, half an hour on Balanced, an hour on Saver, and at a new run once it is five
     * minutes old in every mode). Written on the adaptive dispatcher
     * only; the radio's top-up reads it on the main thread to leave bans and lasting dislikes out of
     * a new page.
     */
    @Volatile private var tasteCache: Pair<Long, QueueFit.Taste>? = null

    /** The run (AdaptiveQueue.runKey) that last took [tasteCache]. Adaptive dispatcher only. */
    private var tasteRun: String? = null

    /**
     * The listen log as the taste last read it, so a read fetches only the listens new since and
     * the one still open, and reads it all again only when an older one changed (ListenLog).
     * Adaptive dispatcher only.
     */
    private val listenLog = ListenLog()

    /** The related lists read in the current run, by seed, and which run they are for. Adaptive dispatcher only. */
    private var relatedRun: String? = null
    private val relatedCache = HashMap<String, AdaptivePass.Source>()

    /** Radio pages asked for in each run, by seed, and when the last was. Adaptive dispatcher only. */
    private val pagesAsked = HashMap<String, MutableSet<String>>()
    private val lastPageAt = HashMap<String, Long>()
    /** By run: the skipped songs whose radio page was asked for (skipPage), and when the last one was. */
    private val skipPagesAsked = HashMap<String, MutableSet<String>>()
    private val lastSkipPageAt = HashMap<String, Long>()

    /** This run's picks still ahead, for the queue sheet's marks. */
    val adaptivePicks = MutableStateFlow<Set<String>>(emptySet())

    /** What the queue sheet says about the last change, null for nothing. */
    val adaptiveNote = MutableStateFlow<AdaptiveNote.Note?>(null)

    /**
     * The start of a radio or a mix that failed for a clear reason (WhyStopped), for the queue
     * sheet to say why under the song it left alone in [QueueStart.PRELOAD_TITLE]'s queue. Null
     * when the last start went through, failed for no clear reason, or left no queue of its own.
     */
    val radioStopped = MutableStateFlow<RadioStopped?>(null)

    /** [queueId] is that queue's; [retry] starts the same queue again, as it was asked for. */
    class RadioStopped(val queueId: Long, val kind: WhyStopped.Kind, val retry: () -> Unit)

    /**
     * The queue whose radio goes on from the app's own picks, YouTube having given it nothing
     * (LocalRadio), for the queue sheet's line under its songs; null for none. Its start or a
     * top-up sets it, the next start clears it.
     */
    val radioFromInterTune = MutableStateFlow<Long?>(null)

    private class StoppedWhy(val kind: WhyStopped.Kind, val title: Int)

    /**
     * Why a queue's start failed with [failure], when that is clear, with the words for the toast;
     * reported for Home's note (YouTubeTrouble) either way.
     */
    private fun stoppedWhy(failure: Throwable): StoppedWhy? {
        YouTubeTrouble.failed(failure)
        val kind = WhyStopped.kindOf(failure)
        val cause = WhyStopped.cause(
            kind,
            signedIn = WhyStopped.signedIn(YouTube.cookie),
            online = isNetworkConnected.value,
            regionClosed = YouTubeRegion.closed(YouTubeRegion.seen.value),
        ) ?: return null
        return StoppedWhy(kind, when (cause) {
            WhyStopped.Cause.SIGN_IN -> R.string.why_stopped_sign_in_title
            WhyStopped.Cause.UNREACHABLE -> R.string.why_stopped_unreachable_title
            WhyStopped.Cause.REGION -> R.string.region_note_title
        })
    }

    /**
     * Asks for a pass a second from now. A newer ask before it is done takes its place, with both
     * reasons, so a burst of skips makes one pass, a skip pass; a cancelled pass never applies.
     */
    private fun askPass(ask: PassAsk) {
        val merged = ask.merge(passAsk)
        passJob?.cancel()
        passAsk = merged
        passJob = scope.launch {
            try {
                delay(PASS_WAIT_MS)
                runPass(merged)
            } finally {
                if (passAsk === merged) passAsk = null
            }
        }
    }

    /**
     * What a pass was planned on, taken on the main thread. [uids] are the board's songs', place by
     * place, [playerUids] the player's: see AdaptiveEdit for why the two can differ.
     */
    private class PassSnapshot(
        val ask: PassAsk,
        val kind: AdaptivePass.Kind,
        val queueId: Long,
        val runId: Long,
        val view: AdaptiveQueue.View,
        val current: Int,
        val locked: Int,
        val uids: List<Double>,
        val playerUids: List<Double>,
        val tail: List<AdaptivePass.Place>,
        val head: List<MediaMetadata>,
        val queue: List<MediaMetadata>,
        val online: Boolean,
        val explicitHidden: Boolean,
        val now: Long,
    )

    private suspend fun runPass(ask: PassAsk) {
        val snap = adaptiveSnapshot(ask) ?: return
        val result = try {
            withContext(adaptiveDispatcher) { computePass(snap) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Adaptive queue: pass failed, queue left as it was", e)
            return
        }
        // A newer ask cancelled this one while it was being worked out: it never applies.
        currentCoroutineContext().ensureActive()
        applyPass(snap, result)
    }

    /** The tail and the run as they are now, or null when no pass should run. Main thread. */
    private fun adaptiveSnapshot(ask: PassAsk): PassSnapshot? {
        fun notNow(why: String): PassSnapshot? { Log.d(TAG, "Adaptive queue: not now ($why)"); return null }
        if (!adaptiveQueueMode.isOn) return notNow("off")
        if (isCasting) return notNow("casting")
        // Asked in a run that has given way to another since: that queue has not been heard yet.
        if (ask.run != heard.runKey) return notNow("the run changed")
        if (queueSheetOpen) {
            passWaiting = ask.merge(passWaiting)
            return notNow("sheet open")
        }
        val q = queueBoard.getCurrentQueue() ?: return null
        if (q.playlistId == null) return notNow("not a radio")
        if (activePlayer.currentMediaItem == null) return notNow("the player holds nothing")
        // A queue loaded without a song change has not been heard as a run yet.
        if (AdaptiveQueue.runKey(q.id, q.runId) != heard.runKey) return notNow("the run has not started")
        val current = activePlayer.currentMediaItemIndex
        val count = activePlayer.mediaItemCount
        val items = (0 until count).map { i -> runCatching { activePlayer.getMediaItemAt(i) }.getOrNull() }
        val songs = items.map { it?.metadata }
        // The player must be holding this queue, song for song: a list a car started is not it.
        val board = q.getCurrentQueueShuffled()
        if (songs.any { it == null } || board.size != count || board.indices.any { board[it].id != songs[it]?.id }) {
            return notNow("the player holds another list")
        }
        val view = heard.view()
        val kind = when {
            ask.like && view.likePending != null -> AdaptivePass.Kind.LIKE
            ask.skip -> AdaptivePass.Kind.SKIP
            else -> AdaptivePass.Kind.ORDINARY
        }
        // Only the song a queue began on has been heard: nothing is planned on that alone, unless
        // the listener liked it.
        if (kind != AdaptivePass.Kind.LIKE && !heard.begun) return notNow("the run has not started")
        // A pass the open sheet held back keeps the four songs it showed as settled.
        val locked = if (kind == AdaptivePass.Kind.ORDINARY || ask.held) AdaptiveQueue.LOCKED else AdaptiveQueue.STRONG_LOCKED
        // From the furthest song this run has reached, as the queue sheet folds it.
        val ids = items.map { it?.mediaId }
        val settled = AdaptiveQueue.settledThrough(current, ids, { it }, heard.reached)
        val start = AdaptiveQueue.tailStart(settled, count, locked) ?: return notNow("nothing past the lock")
        val all = songs.filterNotNull()
        return PassSnapshot(
            ask = ask, kind = kind, queueId = q.id, runId = q.runId, view = view, current = current, locked = locked,
            uids = board.map { it.composeUidWorkaround },
            playerUids = all.map { it.composeUidWorkaround },
            tail = (start until count).map { i -> AdaptivePass.Place(i, all[i], all[i].id in view.byHand) },
            head = all.subList(current, start).toList(),
            queue = all,
            online = isNetworkConnected.value,
            explicitHidden = ContentFilter.current.explicit,
            now = System.currentTimeMillis(),
        )
    }

    /** The pass worked out: the taste, the related lists and maybe a radio page, then the plan. Adaptive dispatcher. */
    private suspend fun computePass(snap: PassSnapshot): AdaptivePass.Result {
        val taste = tasteFor(snap.now, snap.view.key)
        val key = snap.view.key
        if (relatedRun != key) {
            relatedRun = key
            relatedCache.clear()
        }
        val liked = snap.view.likePending
        val seeds = (listOfNotNull(liked) + snap.view.seeds).distinct()
        // A Discover pick's queue picks only songs never heard, by the set it was started with.
        val neverHeard = neverHeardQueues.heardFor(snap.queueId) { knownSongsNow() }
        // Never a song not to play, as the songs are now: a list is kept for the whole run, and
        // the taste that leaves them out too for half an hour or more (DontPlay, tasteFor).
        fun sources(): List<AdaptivePass.Source> {
            val dontPlay = ContentFilter.current.dontPlay
            return seeds.mapNotNull { seed -> listFor(seed, snap.explicitHidden) }
                .map { source -> if (dontPlay.isEmpty) source else source.copy(songs = source.songs.filterNot(dontPlay::covers)) }
                .let { lists ->
                    if (neverHeard == null) lists else {
                        val kept = lists.map { source -> source to NeverHeardQueue.keep(source.songs, neverHeard) }
                        Log.d(TAG, "Adaptive queue: " + NeverHeardQueue.said("its picks", kept.sumOf { it.second.songs.size }, kept.sumOf { it.second.passedOver }, 0))
                        kept.map { (source, k) -> source.copy(songs = k.songs) }
                    }
                }
        }
        val skippedRelated = snap.view.lastSkipped?.takeIf { snap.ask.skip }?.let { id ->
            runCatching { database.youtubeRelatedSongs(id).mapTo(HashSet()) { it.id } }.getOrDefault(emptySet())
        }.orEmpty()
        // With ADAPTIVE_SIMILAR the lists of the run's skipped songs, read against the seeds' own lists in
        // the pass (SkipSimilar), the song just skipped's asked for when the phone holds none.
        val similar = Unreleased.ADAPTIVE_SIMILAR
        val skippedLists = if (similar) skippedLists(snap) else emptyList()
        fun input(sources: List<AdaptivePass.Source>) = AdaptivePass.Input(
            kind = snap.kind, tail = snap.tail, head = snap.head, queue = snap.queue, view = snap.view, taste = taste,
            sources = sources, skippedRelated = skippedRelated, skippedLists = skippedLists, similar = similar, offline = !snap.online,
            playsOffline = { s -> playsOffline(s) },
        )
        val first = input(sources())
        if (similar && skippedLists.isNotEmpty()) {
            Log.d(TAG, "Adaptive queue: ${skippedLists.size} skipped songs' lists, ${first.likeSkipped.size} songs like the last skip, " +
                "${first.likeSkippedTwice.size} like two")
        }
        var result = AdaptivePass.run(first)
        // Too few picks from what is stored, or nothing stored can be used because explicit songs
        // are hidden and a stored song does not say whether it is one: the radio page of the newest
        // seed not asked yet, which comes through the content filter.
        if (result.usable < result.asking) {
            pageFor(seeds, key, snap)?.let { result = AdaptivePass.run(input(sources())) }
        }
        return result
    }

    /**
     * The related lists of the run's skipped songs (ADAPTIVE_SIMILAR), newest first as
     * AdaptiveQueue.View.skippedIds has them, each in YouTube's order and each song by its version
     * (SkipSimilar.keyOf): a radio page asked earlier in the run,
     * or the list stored on the phone. On the pass after a skip, the song just skipped with neither has its
     * radio page asked for ([skipPage]): a song skipped in its first seconds is often one whose own lookup had
     * not landed yet. Adaptive dispatcher.
     */
    private suspend fun skippedLists(snap: PassSnapshot): List<List<String>> = snap.view.skippedIds.mapNotNull { id ->
        (relatedCache[id]?.songs?.takeIf { it.isNotEmpty() }
            ?: runCatching { database.youtubeRelatedSongs(id).map { it.toMediaMetadata() } }.getOrDefault(emptyList()).takeIf { it.isNotEmpty() }
            ?: if (snap.ask.skip && id == snap.view.lastSkipped) skipPage(id, snap) else null)
            ?.map(SkipSimilar::keyOf)
    }

    /**
     * Asks for the radio page of [id], the song just skipped, which the phone holds no list for
     * (ADAPTIVE_SIMILAR): online only, never while YouTube is refusing us, once a song in a run and one every
     * [SKIP_PAGE_EVERY_MS] at most. Kept as that song's list for the run. Null when none was asked or it
     * failed. Adaptive dispatcher.
     */
    private suspend fun skipPage(id: String, snap: PassSnapshot): List<MediaMetadata>? {
        fun noPage(why: String): List<MediaMetadata>? { Log.d(TAG, "Adaptive queue: no page for the skipped song ($why)"); return null }
        if (!snap.online) return noPage("offline")
        if (Throttle.isBlocked) return noPage("throttled")
        val key = snap.view.key
        if (snap.now - (lastSkipPageAt[key] ?: 0L) < SKIP_PAGE_EVERY_MS) return noPage("too soon")
        if (!skipPagesAsked.getOrPut(key) { HashSet() }.add(id)) return noPage("asked already")
        lastSkipPageAt[key] = snap.now
        // Seen through even when a newer ask cancels this pass, as a seed's page is (pageFor).
        return withContext(NonCancellable) {
            val page = try {
                YouTubeQueue(WatchEndpoint(id)).nextPage().drop(1)
            } catch (e: Exception) {
                Log.w(TAG, "Adaptive queue: the radio page of a skipped song failed", e)
                emptyList()
            }
            Log.d(TAG, "Adaptive queue: page of the skipped song $id, ${page.size} songs")
            if (page.isEmpty()) return@withContext null
            relatedCache[id] = AdaptivePass.Source(id, page, page = true)
            page
        }
    }

    /** [seed]'s related list for this run: a radio page asked earlier, or the list stored on the phone. Adaptive dispatcher. */
    private fun listFor(seed: String, explicitHidden: Boolean): AdaptivePass.Source? {
        relatedCache[seed]?.let { return it.takeIf { !explicitHidden || it.page } }
        if (explicitHidden) return null
        val songs = try {
            AiFilter.forQueue().recommendedSongs(ContentFilter.current.blocked.library(database.youtubeRelatedSongs(seed))).map { it.toMediaMetadata() }
        } catch (e: Exception) {
            Log.w(TAG, "Adaptive queue: could not read a song's related list", e)
            return null
        }
        // Kept only once there is one: a song that started seconds ago may not have its list yet.
        if (songs.isEmpty()) return null
        return AdaptivePass.Source(seed, songs).also { relatedCache[seed] = it }
    }

    /**
     * Asks for the radio page of the newest of [seeds] whose page this run has not asked for, as
     * the radio's own top-up does, and keeps it as that seed's list. Online only, never while
     * YouTube is refusing us, once per seed in a run and one page every three minutes at most.
     * Returns the page, or null when none was asked for. Adaptive dispatcher.
     */
    private suspend fun pageFor(seeds: List<String>, key: String, snap: PassSnapshot): AdaptivePass.Source? {
        fun noPage(why: String): AdaptivePass.Source? { Log.d(TAG, "Adaptive queue: no page ($why)"); return null }
        if (seeds.isEmpty()) return noPage("nothing kept yet")
        if (!snap.online) return noPage("offline")
        if (Throttle.isBlocked) return noPage("throttled")
        if (snap.now - (lastPageAt[key] ?: 0L) < PAGE_EVERY_MS) return noPage("too soon")
        val asked = pagesAsked.getOrPut(key) { HashSet() }
        val seed = seeds.firstOrNull { it !in asked } ?: return noPage("asked already")
        lastPageAt[key] = snap.now
        // Seen through even when a newer ask cancels this pass, and kept as that seed's list for
        // the run: a page given up halfway was lost with the seed's one page of the run, and the
        // three minutes before the next. A failure is an answer too, and is not asked again.
        return withContext(NonCancellable) {
            val page = try {
                YouTubeQueue(WatchEndpoint(seed)).nextPage().drop(1)
            } catch (e: Exception) {
                Log.w(TAG, "Adaptive queue: the radio page of a seed failed", e)
                emptyList()
            }
            asked += seed
            Log.d(TAG, "Adaptive queue: page from $seed, ${page.size} songs")
            if (page.isEmpty()) return@withContext null
            // Beside the stored list where there is one: both are that seed's.
            val stored = relatedCache[seed]?.takeIf { !it.page }?.songs.orEmpty()
            AdaptivePass.Source(seed, if (snap.explicitHidden) page else stored + page, page = true).also { relatedCache[seed] = it }
        }
    }

    /**
     * The taste, read again once it is older than Battery use keeps it; the priors and no habits
     * when the read fails. Adaptive dispatcher. The read takes 0.7 to 1.4 s of a 15,000 listen
     * history and grows with it (S25U, 23 Oct 2026), so how often it runs is a mode's to say.
     */
    private fun tasteFor(now: Long, run: String): QueueFit.Taste {
        // A new run takes a taste no older than Full keeps it: its picks leave out what was just
        // heard in another queue, which only the taste knows (BatteryUse.tasteKeptMs).
        tasteCache?.takeIf { now - it.first < BatteryUse.tasteKeptMs(batteryMode, sameRun = run == tasteRun) }?.let {
            tasteRun = run
            return it.second
        }
        val started = SystemClock.elapsedRealtime()
        return try {
            QueueFit.Taste.of(EngineLoader.loadHeard(database, now, listenLog)).also { taste ->
                tasteCache = now to taste
                tasteRun = run
                Log.d(TAG, "Adaptive queue: taste read in ${SystemClock.elapsedRealtime() - started} ms, ${taste.listens} listens " +
                    "(${if (listenLog.lastWasFull) "all" else "${listenLog.lastFetched}"} fetched), " +
                    "${taste.songs.size} songs, keep share ${String.format(java.util.Locale.ROOT, "%.2f", taste.habits.base)}")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Adaptive queue: could not read the taste, going on without it", e)
            QueueFit.Taste.empty(now)
        }
    }

    /** The plan applied, when nothing it was made for has moved, and what it did noted. Main thread. */
    private fun applyPass(snap: PassSnapshot, result: AdaptivePass.Result) {
        fun abandon(why: String) { Log.d(TAG, "Adaptive queue: abandoned ($why)") }
        // Switched off while the pass was being worked out.
        if (!adaptiveQueueMode.isOn) return abandon("off")
        if (queueSheetOpen) {
            passWaiting = snap.ask.merge(passWaiting)
            return abandon("sheet opened")
        }
        if (isCasting) return abandon("casting")
        val q = queueBoard.getCurrentQueue()
        if (q == null || q.id != snap.queueId || q.runId != snap.runId || heard.runKey != snap.view.key) return abandon("queue changed")
        if (activePlayer.currentMediaItem == null) return abandon("player emptied")
        if (activePlayer.currentMediaItemIndex != snap.current) return abandon("song moved")
        val plan = result.plan
        // What the queue or the run has now, which the radio's top-up may have added to meanwhile:
        // a pick it already holds, by id or by version, would play twice.
        val live = q.getCurrentQueueShuffled()
        val liveIds = live.mapTo(HashSet()) { it.id }.apply { addAll(heard.reached) }
        val liveVersions = live.mapNotNullTo(HashSet()) { RadioPage.versionOf(it) }.apply { addAll(heard.reachedVersions) }
        fun stillNew(id: String): MediaMetadata? = result.songs[id]?.takeIf { s ->
            s.id !in liveIds && RadioPage.versionOf(s)?.let { it in liveVersions } != true
        }
        val edits = ArrayList<AdaptiveEdit>()
        for (change in plan.changes) when (change) {
            is QueuePlanner.Replace -> stillNew(change.pick.id)?.let {
                edits += AdaptiveEdit.Replace(change.slot.index, snap.uids[change.slot.index], it, snap.playerUids[change.slot.index])
            }
            is QueuePlanner.Drop -> edits += AdaptiveEdit.Drop(change.slot.index, snap.uids[change.slot.index], snap.playerUids[change.slot.index])
            is QueuePlanner.Keep -> {}
        }
        val inserts = plan.inserts.mapNotNull { pick -> stillNew(pick.id)?.let { pick to it } }
        if (inserts.isNotEmpty() && plan.insertAt > 0) {
            edits += AdaptiveEdit.Insert(plan.insertAt, snap.uids[plan.insertAt - 1], inserts.map { it.second }, snap.playerUids[plan.insertAt - 1])
        }
        val ids = (0 until activePlayer.mediaItemCount).map { i -> runCatching { activePlayer.getMediaItemAt(i).mediaId }.getOrNull() }
        val notBefore = AdaptiveQueue.settledThrough(activePlayer.currentMediaItemIndex, ids, { it }, heard.reached) + 1 + snap.locked
        val done = if (edits.isEmpty()) emptyList() else queueBoard.applyAdaptive(q, edits, notBefore)

        // What was done, as the plan named it.
        val doneReplace = done.filterIsInstance<AdaptiveEdit.Replace>().mapTo(HashSet()) { it.index }
        val doneDrop = done.filterIsInstance<AdaptiveEdit.Drop>().mapTo(HashSet()) { it.index }
        val doneInsert = done.filterIsInstance<AdaptiveEdit.Insert>().firstOrNull()
        val replaced = plan.replaced.filter { it.slot.index in doneReplace }
        val dropped = plan.dropped.filter { it.slot.index in doneDrop }
        val added = if (doneInsert == null) emptyList() else inserts.map { it.first }
        val taste = tasteCache?.second
        for (r in replaced) Log.d(TAG, AdaptivePass.replacedLine(r.slot, r.pick, taste?.heardBefore(r.pick.id) == true))
        for (d in dropped) Log.d(TAG, AdaptivePass.droppedLine(d.slot))
        for (k in plan.keptWithoutPick) Log.d(TAG, AdaptivePass.keptLine(k.slot))
        added.forEachIndexed { i, pick -> Log.d(TAG, AdaptivePass.addedLine(pick, plan.insertAt + i, taste?.heardBefore(pick.id) == true)) }

        val picked = LinkedHashMap<String, String>()
        replaced.forEach { picked[it.pick.id] = it.pick.seed }
        added.forEach { picked[it.id] = it.seed }
        if (picked.isNotEmpty()) heard.picked(picked)
        // A pick an earlier pass put in and this one took out is not picked again in this run.
        heard.dismiss((replaced.map { it.slot.id } + dropped.map { it.slot.id }).filter { it in snap.view.picks })
        val liked = snap.view.likePending
        if (liked != null && (added.isNotEmpty() || replaced.any { it.pick.seed == liked })) heard.likeAnswered(liked)
        val likedSong = liked?.let { id -> snap.queue.firstOrNull { it.id == id } }
        val note = AdaptiveNote.of(
            snap.kind, replaced, added, dropped.size, liked,
            likedSong?.let { SongVersions.plainTitle(it.title, it.artists.firstOrNull()?.name).ifBlank { it.title } },
            heard.played,
        )
        if (note != null) heard.note = note
        Log.d(TAG, AdaptivePass.summaryLine(result, replaced.size, dropped.size, added.size, plan.keptWithoutPick.size, note))
        if (done.isNotEmpty()) hiddenTailChanged.value = hiddenTailChanged.value + 1
        adaptiveChanged()
    }

    /**
     * The marks and the note for the queue sheet, from the run and the queue as they are now: the
     * picks still to come, after the song playing. A pick jumped over is not, and kept its mark
     * and the note that counted it for as long as the run lasted. Main thread.
     */
    private fun publishAdaptive() {
        val q = queueBoard.getCurrentQueue()
        val order = q?.getCurrentQueueShuffled().orEmpty()
        val current = if (activePlayer.currentMediaItem != null) activePlayer.currentMediaItemIndex
            else q?.takeIf { it.queuePos in it.queue.indices }?.getQueuePosShuffled() ?: -1
        val upcoming = order.drop(current + 1).mapTo(HashSet()) { it.id }
        val ahead = heard.unreachedPicks().filterTo(LinkedHashSet()) { it in upcoming }
        adaptivePicks.value = ahead
        heard.note?.let { if (!AdaptiveNote.stands(it, ahead, heard.played)) heard.note = null }
        adaptiveNote.value = heard.note
    }

    // ---- Smart Shuffle (Unreleased.SMART_SHUFFLE, playback/SmartShuffle.kt): the shuffle button's third step while a
    // playlist or an album plays, which mixes songs that fit into its queue. Asked for on the main thread, read and
    // planned on the adaptive queue's thread, put in on the main thread with the adaptive queue's own edits
    // (QueueBoard.applyAdaptive), each checked against the song it was planned beside. Nothing here writes a playlist:
    // only the plus in the queue sheet does, the listener's tap.

    /** Its switch under Player and audio, off until turned on. Main thread. */
    private var smartSwitch = false

    /** What it keeps (SmartShuffleMarks): each queue's list, the runs it is on in, their songs, each list's Not this one. Main thread. */
    private var smartMarks = SmartShuffleMarks()

    /** The marks were read back once in this process ([initQueue]). */
    private var smartMarksRead = false

    /** Smart Shuffle is on in the run of the queue playing: the shuffle buttons' third look. */
    val smartOn = MutableStateFlow(false)

    /** The list the queue playing was started from (SmartShuffle's keys), which its plus keeps a song in; null for none. */
    val smartList = MutableStateFlow<String?>(null)

    /** Its songs in the queue playing, by id: marked in the queue sheet, each with a plus and a minus. */
    val smartPicks = MutableStateFlow<Set<String>>(emptySet())

    /** Why its last pass found nothing to mix in, for the queue sheet's line; null once one did, and while it is off. */
    internal val smartNothing = MutableStateFlow<SmartShuffle.NoneWhy?>(null)

    /**
     * Its song that was playing as it went off, and the queue it is in: that song plays to its end and leaves the queue
     * then ([smartAfterSongChange]). Main thread.
     */
    private var smartLeaving: Pair<Long, MediaMetadata>? = null

    /** The pass waiting out its second or being worked out, and whether the listener asked for its songs. Main thread. */
    private var smartPassJob: Job? = null
    private var smartPassAsked = false

    /** A pass the open queue sheet held back, asked for again once it closes. Main thread. */
    private var smartPassWaiting = false

    /** The marks are written in order, the newest last. */
    private val smartSaveDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** The seeds' lists read in a run, by seed, the run, the seeds whose radio page it asked for, and when the last was. Adaptive dispatcher only. */
    private var smartListsRun: String? = null
    private val smartListsRead = HashMap<String, SmartShuffle.Lists>()
    private val smartPagesAsked = HashSet<String>()
    private var smartLastPageAt = 0L

    /** The flows from the queue playing, its list, its run and the marks, as they are now. Main thread. */
    private fun refreshSmart() {
        if (!Unreleased.SMART_SHUFFLE) return
        val q = queueBoard.getCurrentQueue()
        val on = q != null && smartSwitch && smartMarks.isOn(q.id, q.runId)
        smartOn.value = on
        smartList.value = q?.let { smartMarks.lists[it.id] }
        val picks = q?.let { smartMarks.picksOf(it.id, it.runId) }.orEmpty()
        smartPicks.value = if (q == null || picks.isEmpty()) emptySet() else q.queue.mapNotNullTo(HashSet()) { s -> s.id.takeIf { it in picks } }
        if (!on) smartNothing.value = null
    }

    /** The marks as they are now into the settings, so that a queue restored after a restart keeps them. Main thread. */
    private fun saveSmartMarks() {
        val encoded = smartMarks.encode()
        scope.launch(smartSaveDispatcher) {
            runCatching {
                dataStore.edit {
                    it[SmartShuffleListsKey] = encoded.lists
                    it[SmartShuffleOnKey] = encoded.on
                    it[SmartShufflePicksKey] = encoded.picks
                    it[SmartShuffleNotThisKey] = encoded.notThis
                }
            }.onFailure { Log.w(TAG, "Smart Shuffle: could not keep its marks", it) }
        }
    }

    /** Whether the player holds [order], song for song. Main thread. */
    private fun playerHolds(order: List<MediaMetadata>): Boolean {
        val player = activePlayer
        if (player.currentMediaItem == null || player.mediaItemCount != order.size) return false
        return order.indices.all { i -> runCatching { player.getMediaItemAt(i).mediaId }.getOrNull() == order[i].id }
    }

    /**
     * The queue a tap has just started is linked to [list], the list it came from, or to none when that is null, and
     * Smart Shuffle is on in its run only when [keep], a song picked out of a list while it showed, and only where the
     * tap could have turned it on ([smartOfferedFor]): a song picked from an album of three keeps shuffle and leaves
     * Smart Shuffle behind, as the button would never have offered it there. A song of its own left to leave another
     * queue leaves it now. Main thread.
     */
    private fun linkSmartQueue(list: String?, keep: Boolean) {
        if (!Unreleased.SMART_SHUFFLE) return
        val q = queueBoard.getCurrentQueue() ?: return
        smartLeaving?.let { (queueId, song) ->
            smartLeaving = null
            queueBoard.getAllQueues().firstOrNull { it.id == queueId && it !== q }?.let { queueBoard.takeOut(it, listOf(song)) }
            smartMarks = smartMarks.unpicked(queueId, listOf(song.id))
        }
        val alive = queueBoard.getAllQueues().mapTo(HashSet()) { it.id }
        // A run just begun has no songs of Smart Shuffle's yet: every song is the listener's.
        val keepOn = keep && smartOfferedFor(q, list, picks = emptySet())
        smartMarks = smartMarks.started(q.id, q.runId, list, keepOn = keepOn, alive = alive)
        smartNothing.value = null
        saveSmartMarks()
        refreshSmart()
        // Kept on: its first songs go in as the list starts.
        if (smartMarks.isOn(q.id, q.runId)) askSmartPass(asked = true)
    }

    /** Whether a tap on shuffle offers the third step now (SmartShuffle.offered). Main thread. */
    fun smartShuffleOffered(): Boolean {
        if (!Unreleased.SMART_SHUFFLE) return false
        val q = queueBoard.getCurrentQueue() ?: return false
        return smartOfferedFor(q, smartMarks.lists[q.id], smartMarks.picksOf(q.id, q.runId))
    }

    /**
     * SmartShuffle.offered for [q], linked to [list], whose songs but [picks] are the listener's: the switch on, a list
     * of [SmartShuffle.MIN_SONGS] of them or more, no room and no cast. One rule for the tap and for a pick that would
     * keep it on ([linkSmartQueue]). Main thread.
     */
    private fun smartOfferedFor(q: MultiQueueObject, list: String?, picks: Set<String>): Boolean {
        // A queue that became a radio at its end (EndlessQueue) plays on as the app picks: two steps.
        val linked = list?.takeIf { q.playlistId == null }
        val yours = q.queue.count { it.id !in picks }
        return SmartShuffle.offered(smartSwitch, linked, yours, inRoom = together.value != null, casting = isCasting)
    }

    /**
     * The shuffle button's third step: Smart Shuffle on in the run of the queue playing, which is shuffled already, and
     * its first songs put in at once, the queue sheet open or not, since the listener asked for them. Main thread.
     */
    fun turnSmartShuffleOn() {
        if (!smartShuffleOffered()) return
        val q = queueBoard.getCurrentQueue() ?: return
        if (!q.shuffled) return
        smartMarks = smartMarks.turnedOn(q.id, q.runId)
        smartNothing.value = null
        saveSmartMarks()
        refreshSmart()
        askSmartPass(asked = true)
    }

    /**
     * Smart Shuffle going off in [q], the queue playing: every song of its own leaves the queue but the one playing,
     * which plays to its end and goes then ([smartLeaving]). With [unshuffling], shuffle turned off ([triggerShuffle]),
     * only the queue board is changed, since the player is loaded again right after, and the one playing is first
     * parked after the list song before it, so that the list goes on in its own order from there (SmartShuffle.off).
     * Otherwise (its switch, a listening room) shuffle stays on, and the songs leave the player as a swipe takes them,
     * the highest place first. Main thread.
     */
    private fun smartOff(q: MultiQueueObject, unshuffling: Boolean) {
        val picks = smartMarks.picksOf(q.id, q.runId)
        if (!smartMarks.isOn(q.id, q.runId) && picks.isEmpty()) return
        smartMarks = smartMarks.turnedOff(q.id)
        smartPassJob?.cancel()
        smartPassJob = null
        smartPassAsked = false
        smartPassWaiting = false
        smartNothing.value = null
        if (picks.isNotEmpty() && q.getSize() > 0) {
            val order = q.getCurrentQueueShuffled()
            val loaded = activePlayer.currentMediaItem != null
            val holds = loaded && playerHolds(order)
            val current = if (holds) activePlayer.currentMediaItemIndex else q.getQueuePosShuffled()
            // The songs put in by hand in this queue's run, wherever that run is kept: the run playing may be another's.
            val off = SmartShuffle.off(SmartShuffle.kinds(order.map { it.id }, picks, heard.byHandIn(q.id, q.runId)), current)
            val playing = order.getOrNull(current)?.takeIf { off.playingLeaves }
            when {
                unshuffling -> {
                    q.takeOut(off.takeOut.map { order[it] })
                    if (playing != null) q.parkAfter(off.parkAfter?.let { order[it] })
                }
                // A player that holds another list (one a car started) is left alone, and the songs with it.
                loaded && !holds -> Log.w(TAG, "Smart Shuffle: off, its songs left where they are (the player holds another list)")
                else -> {
                    for (i in off.takeOut) {
                        if (queueBoard.removeSong(q, i) && holds) runCatching { activePlayer.removeMediaItem(i) }.onFailure { reportException(it) }
                    }
                    if (!loaded) unloadedQueueChanged.value += 1
                }
            }
            smartLeaving = playing?.let { q.id to it }
            smartMarks = smartMarks.unpicked(q.id, picks - setOfNotNull(playing?.id))
            Log.i(TAG, "Smart Shuffle: off, ${off.takeOut.size} of its songs out" + if (playing != null) ", the one playing goes after it" else "")
        }
        saveSmartMarks()
        refreshSmart()
    }

    /** Its switch turned [on] or off. Off, every queue loses its songs of Smart Shuffle's, shuffle staying on. Main thread. */
    private fun smartSwitchChanged(on: Boolean) {
        val was = smartSwitch
        smartSwitch = on
        if (was && !on) {
            val current = queueBoard.getCurrentQueue()
            if (current != null) smartOff(current, unshuffling = false)
            for (q in queueBoard.getAllQueues()) {
                if (q === current) continue
                val picks = smartMarks.picksOf(q.id, q.runId)
                if (picks.isNotEmpty()) queueBoard.takeOut(q, q.queue.filter { it.id in picks })
                smartMarks = smartMarks.turnedOff(q.id).unpicked(q.id, picks)
            }
            saveSmartMarks()
        }
        refreshSmart()
    }

    /** A listening room began, which keeps the shuffle button's two steps: Smart Shuffle's songs leave, shuffle staying on. Main thread. */
    private fun smartLeftForRoom() {
        val q = queueBoard.getCurrentQueue() ?: return
        smartOff(q, unshuffling = false)
    }

    /** The song at the last song change, so that the same song loaded again is not noted as a play again. Main thread. */
    private var smartBegun: String? = null

    /**
     * After every song change: its song left playing as it went off leaves the queue once another plays, a song of its
     * own that begins is noted for the engine, and the songs ahead are topped up. [reloaded]: the change came from the
     * player's list being loaded, which under the song already playing (shuffle turned, Smart Shuffle going off) is
     * the same play going on. Main thread.
     */
    private fun smartAfterSongChange(mediaItem: MediaItem?, reloaded: Boolean) {
        val begun = mediaItem?.mediaId
        val sameSong = begun != null && begun == smartBegun
        smartBegun = begun
        smartLeaving?.takeIf { (_, song) -> mediaItem?.mediaId != song.id }?.let { (queueId, song) ->
            smartLeaving = null
            // A turn of the main loop later, out of the player's own call.
            scope.launch {
                val q = queueBoard.getAllQueues().firstOrNull { it.id == queueId } ?: return@launch
                if (q === queueBoard.getCurrentQueue()) {
                    val order = q.getCurrentQueueShuffled()
                    val at = order.indexOfFirst { it === song }
                    val loaded = activePlayer.currentMediaItem != null
                    val holds = loaded && playerHolds(order)
                    val current = if (holds) activePlayer.currentMediaItemIndex else q.getQueuePosShuffled()
                    if (at >= 0 && at != current && (holds || !loaded) && queueBoard.removeSong(q, at)) {
                        if (holds) runCatching { activePlayer.removeMediaItem(at) }.onFailure { reportException(it) }
                        else unloadedQueueChanged.value += 1
                    }
                } else {
                    queueBoard.takeOut(q, listOf(song))
                }
                smartMarks = smartMarks.unpicked(queueId, listOf(song.id))
                saveSmartMarks()
                refreshSmart()
            }
        }
        val q = queueBoard.getCurrentQueue() ?: return
        val id = mediaItem?.mediaId ?: return
        // A song of its own begins: noted for the 0.14 engine to tell its songs from the list's, read by nothing yet. Once
        // a play: the queue loaded again under it wrote a second row for the same play.
        if (!(reloaded && sameSong) && !isCasting && id in smartMarks.picksOf(q.id, q.runId)) noteSignal(id, SignalKind.SMART_SHUFFLE_PICK, 0L)
        if (smartSwitch && smartMarks.isOn(q.id, q.runId)) askSmartPass(asked = false)
    }

    /**
     * Its pass, a second from now as the adaptive queue's, or at once when the listener [asked] for its songs (the third
     * step, a pick that kept it). A newer ask takes the place of one not done, keeping that it was asked for. Main thread.
     */
    private fun askSmartPass(asked: Boolean) {
        if (!Unreleased.SMART_SHUFFLE) return
        val merged = asked || smartPassAsked
        smartPassJob?.cancel()
        smartPassAsked = merged
        smartPassWaiting = false
        smartPassJob = scope.launch {
            if (!merged) delay(PASS_WAIT_MS)
            runSmartPass(merged)
            smartPassAsked = false
        }
    }

    /** The queue sheet has closed: the pass it held back runs now. Main thread. */
    private fun smartAgainAfterSheet() {
        if (queueSheetOpen || !smartPassWaiting) return
        smartPassWaiting = false
        askSmartPass(asked = false)
    }

    /** What a pass was planned on, taken on the main thread: the board's songs in play order and the player's uids beside them. */
    private class SmartSnapshot(
        val queueId: Long,
        val runId: Long,
        val runKey: String,
        val order: List<MediaMetadata>,
        val kinds: List<SmartShuffle.Kind>,
        val current: Int,
        val uids: List<Double>,
        val playerUids: List<Double>,
        val played: Set<String>,
        val playedVersions: Set<String>,
        val notThis: Set<String>,
        val online: Boolean,
        val chosenOnly: Boolean,
        val now: Long,
    )

    private suspend fun runSmartPass(asked: Boolean) {
        val snap = smartSnapshot(asked) ?: return
        val plan = try {
            withContext(adaptiveDispatcher) { computeSmart(snap) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Smart Shuffle: pass failed, queue left as it was", e)
            return
        }
        // A newer ask cancelled this one while it was being worked out: it never applies.
        currentCoroutineContext().ensureActive()
        applySmart(snap, plan, asked)
    }

    /** The queue and the run as they are now, or null when no pass should run. Main thread. */
    private fun smartSnapshot(asked: Boolean): SmartSnapshot? {
        fun notNow(why: String): SmartSnapshot? { Log.d(TAG, "Smart Shuffle: not now ($why)"); return null }
        val q = queueBoard.getCurrentQueue() ?: return null
        if (!smartSwitch || !smartMarks.isOn(q.id, q.runId)) return null
        if (isCasting) return notNow("casting")
        if (together.value != null) return notNow("in a room")
        if (!q.shuffled) return notNow("not shuffled")
        // A list that went on as a radio at its end (EndlessQueue) is the adaptive queue's from then on.
        if (q.playlistId != null) return notNow("a radio now")
        val list = smartMarks.lists[q.id] ?: return notNow("no list")
        // Not while somebody is reading the queue, unless they asked for the songs just now.
        if (queueSheetOpen && !asked) {
            smartPassWaiting = true
            return notNow("sheet open")
        }
        if (activePlayer.currentMediaItem == null) return notNow("the player holds nothing")
        val count = activePlayer.mediaItemCount
        val songs = (0 until count).map { i -> runCatching { activePlayer.getMediaItemAt(i).metadata }.getOrNull() }
        val board = q.getCurrentQueueShuffled()
        if (songs.any { it == null } || board.size != count || board.indices.any { board[it].id != songs[it]?.id }) {
            return notNow("the player holds another list")
        }
        val runKey = AdaptiveQueue.runKey(q.id, q.runId)
        val heardHere = heard.runKey == runKey
        val filter = ContentFilter.current
        return SmartSnapshot(
            queueId = q.id,
            runId = q.runId,
            runKey = runKey,
            order = board.toList(),
            kinds = SmartShuffle.kinds(board.map { it.id }, smartMarks.picksOf(q.id, q.runId), if (heardHere) heard.byHand else emptySet()),
            current = activePlayer.currentMediaItemIndex,
            uids = board.map { it.composeUidWorkaround },
            playerUids = songs.filterNotNull().map { it.composeUidWorkaround },
            played = if (heardHere) heard.reached.toSet() else emptySet(),
            playedVersions = if (heardHere) heard.reachedVersions.toSet() else emptySet(),
            notThis = smartMarks.notThisFor(list),
            online = isNetworkConnected.value,
            chosenOnly = filter.explicit || filter.videoSongs,
            now = System.currentTimeMillis(),
        )
    }

    /** The pass worked out: the seeds' lists, one radio page when they gave too few, and the plan. Adaptive dispatcher. */
    private suspend fun computeSmart(snap: SmartSnapshot): SmartShuffle.Plan {
        if (smartListsRun != snap.runKey) {
            smartListsRun = snap.runKey
            smartListsRead.clear()
            smartPagesAsked.clear()
        }
        val places = SmartShuffle.places(snap.kinds, snap.current)
        if (places.isEmpty()) return SmartShuffle.Plan(emptyList(), 0, null)
        val seeds = SmartShuffle.seedsNeeded(snap.order, snap.kinds, snap.current, snap.runId)
        val lists = HashMap<String, SmartShuffle.Lists>()
        for (seed in seeds) smartListsFor(seed)?.let { lists[seed.id] = it }
        val door = smartDoor(snap)
        var plan = SmartShuffle.plan(snap.order, snap.kinds, snap.current, snap.runId, lists, door, offline = !snap.online)
        if (plan.picks.size < places.size) {
            smartPageFor(seeds, snap)?.let { page ->
                lists[page.seed] = page
                plan = SmartShuffle.plan(snap.order, snap.kinds, snap.current, snap.runId, lists, door, offline = !snap.online)
            }
        }
        Log.d(TAG, "Smart Shuffle: ${plan.picks.size} songs for ${plan.places} places, from the lists of ${lists.size} of ${seeds.size} seeds")
        return plan
    }

    /**
     * [seed]'s songs that fit it, as the radios read them: the lists stored for it (ListenBrainz's or Last.fm's, and
     * YouTube's), and for a file the phone's own as well (LocalRadio's: heard with it, listing it, by its artists, its
     * neighbours'), taken from in turn; or its radio page asked earlier in the run. Never a song not to play, a blocked
     * artist's, or one the AI filter keeps out. Null while it has none: a song that started seconds ago may not have
     * its list yet, and is read again at the next pass. Adaptive dispatcher.
     */
    private fun smartListsFor(seed: MediaMetadata): SmartShuffle.Lists? {
        smartListsRead[seed.id]?.let { return it }
        val filter = ContentFilter.current
        val ai = AiFilter.forQueue()
        val id = seed.id
        val n = LocalRadio.SIZE * 2
        fun read(block: MusicDatabase.() -> List<Song>): List<MediaMetadata> =
            ai.recommendedSongs(filter.blocked.library(database.readOrNull(block).orEmpty())).map { it.toMediaMetadata() }.filterNot(filter.dontPlay::covers)
        val lists = ArrayList<List<MediaMetadata>>()
        lists.add(
            (if (Unreleased.LB_SIMILAR) read { radioListedFor(id, RelatedSongMap.SOURCE_LISTENBRAINZ, n) } else emptyList())
                .ifEmpty { read { radioListedFor(id, RelatedSongMap.SOURCE_LASTFM, n) } }
        )
        lists.add(read { radioListedFor(id, RelatedSongMap.SOURCE_YOUTUBE, n) })
        if (seed.isLocal) {
            lists.add(read { radioHeardWith(id, n) })
            lists.add(read { radioListing(id, n) })
            lists.add(read { radioByItsArtists(id, n) })
            lists.add(read { radioNeighboursList(id, n) })
        }
        val songs = SmartShuffle.interleave(lists)
        if (songs.isEmpty()) return null
        return SmartShuffle.Lists(id, songs).also { smartListsRead[id] = it }
    }

    /** The radios' rules at the door (SmartShuffle.Door), as ownRadio reads them, for this pass. Adaptive dispatcher. */
    private fun smartDoor(snap: SmartSnapshot): SmartShuffle.Door {
        val inForce = database.readOrNull { exclusionsInForce(snap.now) }.orEmpty()
        val gone = inForce.filter { it.kind == ExclusionsViewModel.KIND_SONG && it.reason == ExclusionsViewModel.REASON_GONE }
            .mapTo(HashSet()) { it.targetId }
        // With YouTube out of reach, only what is on the phone plays.
        val youtubeOut = !snap.online || Throttle.isBlocked
        return SmartShuffle.Door(
            inQueue = snap.order.mapTo(HashSet()) { it.id },
            inQueueVersions = snap.order.mapNotNullTo(HashSet()) { RadioPage.versionOf(it) },
            played = snap.played,
            playedVersions = snap.playedVersions,
            notThis = snap.notThis,
            keptOut = inForce.filter { it.kind == ExclusionsViewModel.KIND_SONG && it.reason != ExclusionsViewModel.REASON_GONE }
                .mapTo(HashSet()) { it.targetId },
            artistsKeptOut = inForce.filter { it.kind == ExclusionsViewModel.KIND_ARTIST }
                .flatMapTo(HashSet()) { listOf(it.targetId, it.label.trim().lowercase()) },
            plays = { s -> playsOffline(s) || (!youtubeOut && s.id !in gone) },
            chosenOnly = snap.chosenOnly,
            chosen = { s -> s.liked || s.inLibrary != null || playsOffline(s) },
        )
    }

    /**
     * One radio page of a seed, for a pass that found too few songs in what is stored: of the first seed not asked in
     * this run, never a file, online only, never while YouTube is refusing us, and one every three minutes at most, as
     * the adaptive queue asks its pages. Kept as that seed's list for the run, beside its stored one. Null when none
     * was asked or it failed. Adaptive dispatcher.
     */
    private suspend fun smartPageFor(seeds: List<MediaMetadata>, snap: SmartSnapshot): SmartShuffle.Lists? {
        fun noPage(why: String): SmartShuffle.Lists? { Log.d(TAG, "Smart Shuffle: no page ($why)"); return null }
        if (!snap.online) return noPage("offline")
        if (Throttle.isBlocked) return noPage("throttled")
        if (snap.now - smartLastPageAt < PAGE_EVERY_MS) return noPage("too soon")
        val seed = seeds.firstOrNull { !it.isLocal && it.id !in smartPagesAsked } ?: return noPage("asked already")
        smartPagesAsked += seed.id
        smartLastPageAt = snap.now
        // Seen through even when a newer ask cancels this pass, and kept: a failure is an answer too.
        return withContext(NonCancellable) {
            val asked = try {
                YouTubeQueue(WatchEndpoint(seed.id)).nextPage().drop(1)
            } catch (e: Exception) {
                Log.w(TAG, "Smart Shuffle: the radio page of a seed failed", e)
                emptyList()
            }
            val page = asked.filterNot(ContentFilter.current.dontPlay::covers)
            Log.d(TAG, "Smart Shuffle: page from ${seed.id}, ${page.size} songs")
            if (page.isEmpty()) return@withContext null
            // With a content switch on, the page alone, which has been through the switches; else beside what is stored.
            val stored = smartListsRead[seed.id]?.takeIf { !it.page }?.songs.orEmpty()
            val songs = if (snap.chosenOnly) page else SmartShuffle.interleave(listOf(stored, page))
            SmartShuffle.Lists(seed.id, songs, page = snap.chosenOnly).also { smartListsRead[seed.id] = it }
        }
    }

    /** The plan put in, when nothing it was made for has moved, and its songs marked. Main thread. */
    private fun applySmart(snap: SmartSnapshot, plan: SmartShuffle.Plan, asked: Boolean) {
        fun abandon(why: String) { Log.d(TAG, "Smart Shuffle: abandoned ($why)") }
        val q = queueBoard.getCurrentQueue()
        if (q == null || q.id != snap.queueId || q.runId != snap.runId) return abandon("queue changed")
        if (!smartSwitch || !smartMarks.isOn(q.id, q.runId)) return abandon("off")
        if (!q.shuffled) return abandon("not shuffled")
        if (isCasting || together.value != null) return abandon("casting or in a room")
        if (queueSheetOpen && !asked) {
            smartPassWaiting = true
            return abandon("sheet opened")
        }
        if (activePlayer.currentMediaItem == null || activePlayer.currentMediaItemIndex != snap.current) return abandon("song moved")
        if (plan.places == 0) return
        // What the queue or the run has now: a song it holds already, by id or by version, would play twice.
        val live = q.getCurrentQueueShuffled()
        val liveIds = live.mapTo(HashSet()) { it.id }.apply { addAll(heard.reached) }
        val liveVersions = live.mapNotNullTo(HashSet()) { RadioPage.versionOf(it) }.apply { addAll(heard.reachedVersions) }
        val picks = plan.picks.filter { p -> p.song.id !in liveIds && RadioPage.versionOf(p.song)?.let { it in liveVersions } != true }
        // The highest place first, so that none moves a place still to be filled, each after the song the plan saw there.
        val edits = picks.sortedByDescending { it.at }.mapNotNull { p ->
            val before = p.at - 1
            if (before !in snap.uids.indices || before !in snap.playerUids.indices) null
            else AdaptiveEdit.Insert(p.at, snap.uids[before], listOf(p.song), snap.playerUids[before])
        }
        val done = if (edits.isEmpty()) emptyList() else queueBoard.applyAdaptive(q, edits, snap.current + 1 + SmartShuffle.LOCKED)
        val added = done.filterIsInstance<AdaptiveEdit.Insert>().flatMap { it.songs }
        if (added.isNotEmpty()) {
            smartMarks = smartMarks.picked(q.id, q.runId, added.map { it.id })
            saveSmartMarks()
            smartNothing.value = null
        } else if (plan.picks.isEmpty()) {
            smartNothing.value = plan.none
        }
        Log.d(TAG, "Smart Shuffle: ${added.size} of ${plan.picks.size} songs in, for ${plan.places} places")
        refreshSmart()
    }

    /**
     * Not this one on [song], one of its songs in the queue playing, which the queue sheet has just taken out: never
     * suggested for that list again. Main thread.
     */
    fun smartNotThis(song: MediaMetadata) {
        if (!Unreleased.SMART_SHUFFLE) return
        val q = queueBoard.getCurrentQueue() ?: return
        val list = smartMarks.lists[q.id] ?: return
        smartMarks = smartMarks.dropped(list, song.id, System.currentTimeMillis()).unpicked(q.id, listOf(song.id))
        if (smartLeaving?.second?.id == song.id) smartLeaving = null
        saveSmartMarks()
        refreshSmart()
    }

    /** The Undo of [smartNotThis]: [song] is back in the queue, Smart Shuffle's again, and may be suggested again. Main thread. */
    fun smartNotThisUndone(song: MediaMetadata) {
        if (!Unreleased.SMART_SHUFFLE) return
        val q = queueBoard.getCurrentQueue() ?: return
        val list = smartMarks.lists[q.id] ?: return
        smartMarks = smartMarks.undropped(list, song.id).picked(q.id, q.runId, listOf(song.id))
        saveSmartMarks()
        refreshSmart()
    }

    /**
     * [song], one of its songs, was kept with its plus: a plain song of the queue from now on, where it stands, the
     * listener's as a song put in by hand is, which no pass moves and none goes in right before. Main thread.
     */
    fun smartKept(song: MediaMetadata) {
        if (!Unreleased.SMART_SHUFFLE) return
        val q = queueBoard.getCurrentQueue() ?: return
        smartMarks = smartMarks.unpicked(q.id, listOf(song.id))
        if (smartLeaving?.second?.id == song.id) smartLeaving = null
        noteByHand(q, listOf(song.id))
        saveSmartMarks()
        refreshSmart()
    }

    /**
     * The plus on one of its songs in Liked songs: [id] liked, and never a like taken back (likeOn), where the heart's
     * toggle, run twice by a quick double tap, liked the song and then unliked it. A like it gave is heard as the
     * heart's is, when the song is the one playing; never in a listening room, which takes Smart Shuffle's songs out of
     * the queue as it begins. Whether the song is liked now, false when it is not stored. Its row is written first.
     * Never on the main thread.
     */
    fun smartLike(id: String): Boolean {
        if (!Unreleased.SMART_SHUFFLE) return false
        val turned = database.likeOn(id, downloadUtil) ?: return false
        if (turned && id == currentSong.value?.song?.id) {
            scope.launch {
                heard.liked(id)
                adaptiveChanged()
                replanQueueTail(strong = true, like = true)
            }
        }
        return true
    }

    /**
     * Sends the buttons for the phone's media controls, the two picked in settings first.
     *
     * The system controls show two of these beside previous, play and next and drop the rest, so
     * the order decides what anyone sees. The rest still go out after them for controllers that
     * show more. See [MediaControlButtons].
     */
    fun updateNotification() {
        // A row the listener laid out (NotificationLayout), outside a car: each button in its place, as button
        // preferences. Without one, today's buttons below, sent exactly as before.
        val row = notificationLayout?.takeUnless { inCar }
        if (row != null) {
            val layout = notificationRow(row)
            if (layout == sentLayout) return
            sentLayout = layout
            mediaSession.setMediaButtonPreferences(layout)
            sentPreferences = true
            return
        }
        // Shuffle and repeat are the room's while this phone only listens in one (RoomSessionCommands).
        val buttons = RoomSessionCommands.buttons(
            if (inCar) MediaControlButtons.CAR else MediaControlButtons.layout(mediaControlButtons), roomLocksSession,
        )
        val layout = buttons.map(::mediaControlButton)
        // Each send has media3 post the notification anew and the system draw it again, and this
        // runs on every change to the playing song's row (a play counted, its format found), most
        // of which change no button. A realme on Android 11 closed the app when its system failed
        // to draw a notification posted several times in a moment (#206: "Couldn't inflate
        // contentViews", a ConcurrentModificationException in the system's own drawing).
        if (layout == sentLayout) return
        sentLayout = layout
        // Back from a layout of one's own (Reset, or a car): media3 lets button preferences, once sent, win over a
        // custom layout in every controller and in the system's session, so they are taken back first.
        if (sentPreferences) {
            mediaSession.setMediaButtonPreferences(emptyList())
            sentPreferences = false
        }
        mediaSession.setCustomLayout(layout)
    }

    /** This phone only listens in a listening room: the session offers no skip, seek, shuffle or repeat (RoomSessionCommands). */
    var roomLocksSession = false
        private set

    /** Gives every controller the session's commands as the room has them now, and the notification its buttons. Main thread. */
    private fun lockSessionForRoom(locked: Boolean) {
        if (roomLocksSession == locked) return
        roomLocksSession = locked
        val session = mediaSession
        val commands = mediaLibrarySessionCallback.sessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS)
        val playerCommands = RoomSessionCommands.playerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS, locked)
        session.connectedControllers.forEach { controller ->
            runCatching { session.setAvailableCommands(controller, commands, playerCommands) }.onFailure { reportException(it) }
        }
        updateNotification()
    }

    /**
     * Shuffle asked for by the listener (the player's and the queue's buttons, the notification's own) on a phone that
     * follows a room: the room's (review of 27 Nov 2026). A guest the host lets control the music asks the one in control
     * for the opposite of the room's shuffle; any other is told who decides. False outside a room, or while this phone
     * casts on its own: the player's own shuffle then.
     */
    fun roomShuffleAsked(): Boolean {
        val room = together.value?.takeIf { it.following && !it.status.value.ownWay } ?: return false
        val status = room.status.value
        if (room.controls) room.askOrder(shuffle = !RoomListen.shownShuffle(follows = true, roomShuffle = status.roomShuffle, playerShuffle = exoPlayer.shuffleModeEnabled))
        else Toaster.show(this, orderHeldLine(this, status))
        return true
    }

    /** Repeat asked for the same way: the room's next mode, off, all, one, asked of the one in control, or who decides said. */
    fun roomRepeatAsked(): Boolean {
        val room = together.value?.takeIf { it.following && !it.status.value.ownWay } ?: return false
        if (room.controls) room.askOrder(repeat = nextRepeatMode(exoPlayer.repeatMode))
        else Toaster.show(this, orderHeldLine(this, room.status.value))
        return true
    }

    /** The buttons last sent to the session by [updateNotification]. */
    private var sentLayout: List<CommandButton>? = null

    /** Whether [updateNotification] last sent a row the listener laid out, as button preferences. */
    private var sentPreferences = false

    /**
     * A row the listener laid out, each button in its place. Previous and next are the player's own commands
     * (setPlayerCommand), never a command of ours: media3 then keeps them out of the system session's own buttons, so the
     * session still says it can skip (to a watch, another app's controls, a car), the system draws its own previous and
     * next, and a listening room's lock takes them away as it takes every player command (RoomSessionCommands). A button
     * put in their place takes it, which is what the row is for; shuffle and repeat are the room's there too.
     */
    private fun notificationRow(row: NotificationLayout): List<CommandButton> {
        val shown = RoomSessionCommands.buttons(listOfNotNull(row.back, row.forward) + row.end, roomLocksSession)
        return buildList {
            if (row.back == null) add(skipButton(previous = true))
            else if (row.back in shown) add(mediaControlButton(row.back, CommandButton.SLOT_BACK))
            if (row.forward == null) add(skipButton(previous = false))
            else if (row.forward in shown) add(mediaControlButton(row.forward, CommandButton.SLOT_FORWARD))
            row.end.filter { it in shown }.forEach { add(mediaControlButton(it, CommandButton.SLOT_OVERFLOW)) }
        }
    }

    /** Previous or next in their own place of a row the listener laid out: the player's command, named as the player names it. */
    private fun skipButton(previous: Boolean): CommandButton =
        CommandButton.Builder(if (previous) CommandButton.ICON_PREVIOUS else CommandButton.ICON_NEXT)
            .setPlayerCommand(if (previous) Player.COMMAND_SEEK_TO_PREVIOUS else Player.COMMAND_SEEK_TO_NEXT)
            .setDisplayName(getString(if (previous) R.string.widget_previous else R.string.widget_next))
            .setSlots(if (previous) CommandButton.SLOT_BACK else CommandButton.SLOT_FORWARD)
            .build()

    private fun mediaControlButton(button: MediaControlButton, slot: Int? = null): CommandButton {
        val song = currentSong.value
        // Semantic icons rather than our own drawables, for every one of these.
        //
        // A controller that redraws the media controls in its own style, which on Samsung is every
        // one of them, can render an icon it recognises by name. It is under no obligation to draw
        // an arbitrary drawable handed to it by an app, and One UI does not: back when shuffle and
        // repeat carried our own drawables, they were the two that went missing from the
        // notification while like and radio, already semantic, came through. media3 ships its own
        // drawables for these names, so nothing is lost where the custom ones did work.
        //
        // A button that is not enabled is left out of the system controls altogether, and the one
        // after it moves up into its place.
        val builder = when (button) {
            // The label reads the same thing the icon does. It used to read the queue's shuffled
            // flag while the icon read the player's, and this button calls toggleShuffleMode,
            // which sets player.shuffleModeEnabled and never touches the queue. So pressing it
            // moved the icon and left the label behind, sometimes for good.
            MediaControlButton.SHUFFLE ->
                CommandButton.Builder(if (activePlayer.shuffleModeEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                    .setDisplayName(getString(if (activePlayer.shuffleModeEnabled) R.string.action_shuffle_off else R.string.action_shuffle_on))
                    .setSessionCommand(CommandToggleShuffle)

            MediaControlButton.REPEAT ->
                CommandButton.Builder(
                    when (activePlayer.repeatMode) {
                        REPEAT_MODE_OFF -> CommandButton.ICON_REPEAT_OFF
                        REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
                        REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
                        else -> throw IllegalStateException()
                    }
                )
                    // The player's three looks (#182, his pick 3B): off the plain icon at full
                    // strength, on and one a lit box with the glyph cut out. The semantic constant
                    // above stays, so One UI still knows the button; the drawable is what media3
                    // and the legacy custom action draw where they draw our own.
                    .setCustomIconResId(
                        when (activePlayer.repeatMode) {
                            REPEAT_MODE_OFF -> R.drawable.repeat_on
                            REPEAT_MODE_ONE -> R.drawable.repeat_one_box
                            else -> R.drawable.repeat_all_box
                        }
                    )
                    .setDisplayName(
                        getString(
                            when (activePlayer.repeatMode) {
                                REPEAT_MODE_OFF -> R.string.repeat_mode_off
                                REPEAT_MODE_ONE -> R.string.repeat_mode_one
                                REPEAT_MODE_ALL -> R.string.repeat_mode_all
                                else -> throw IllegalStateException()
                            }
                        )
                    )
                    .setSessionCommand(CommandToggleRepeatMode)

            MediaControlButton.LIKE ->
                CommandButton.Builder(if (song?.song?.liked == true) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                    .setDisplayName(getString(if (song?.song?.liked == true) R.string.action_remove_like else R.string.action_like))
                    .setSessionCommand(CommandToggleLike)
                    .setEnabled(song != null)

            MediaControlButton.RADIO ->
                CommandButton.Builder(CommandButton.ICON_RADIO)
                    .setDisplayName(getString(R.string.start_radio))
                    .setSessionCommand(CommandToggleStartRadio)
                    .setEnabled(song != null)

            // A plus that turns into a tick, as the add button does in other players. Off for a
            // local file: it is in the library because it is on the phone, and the player's own
            // menu does not offer to take it out either.
            MediaControlButton.LIBRARY ->
                CommandButton.Builder(
                    if (song?.song?.inLibrary != null) CommandButton.ICON_CHECK_CIRCLE_FILLED else CommandButton.ICON_PLUS_CIRCLE_UNFILLED
                )
                    .setDisplayName(getString(if (song?.song?.inLibrary != null) R.string.remove_from_library else R.string.add_to_library))
                    .setSessionCommand(CommandToggleLibrary)
                    .setEnabled(song != null && !song.song.isLocal)

            // YouTube Music's thumbs down (Unreleased.DISLIKE): filled for a song kept from playing that
            // was picked anyway, where a tap lifts it. Off for a local file, which YouTube cannot hear;
            // its Don't play this song is in the player's menu.
            MediaControlButton.DISLIKE -> {
                val held = song != null && ContentFilter.current.dontPlay.has(song.id)
                CommandButton.Builder(if (held) CommandButton.ICON_THUMB_DOWN_FILLED else CommandButton.ICON_THUMB_DOWN_UNFILLED)
                    .setDisplayName(getString(if (held) R.string.menu_dislike_lift else R.string.menu_dislike))
                    .setSessionCommand(CommandToggleDislike)
                    .setEnabled(Unreleased.DISLIKE && song != null && !song.song.isLocal)
            }
        }
        // A place in a row the listener laid out (notificationRow); none for today's, which media3 places.
        if (slot != null) builder.setSlots(slot)
        return builder.build()
    }

    /**
     * Hold the song and try it again on a timer, rather than only waiting for the network to return.
     *
     * What lands here is usually a single name resolution or connect miss thrown by our own
     * resolver, on a connection that never dropped. The observer only speaks when a network becomes
     * available, so on a healthy link nothing was ever going to release us and playback stayed dead
     * until the app was force closed. Retries run even when the phone claims to be offline, because
     * that claim has been wrong before and a retry costs one failed request.
     */
    fun waitOnNetworkError() {
        if (!waitingForNetworkConnection.value) {
            // One toast per outage. The retries stay quiet, or there is one every few seconds.
            Toaster.show(this@MusicService, getString(R.string.wait_to_reconnect), Toast.LENGTH_LONG)
        }
        waitingForNetworkConnection.value = true
        scheduleNetworkRetry()
    }

    private fun scheduleNetworkRetry() {
        networkRetryJob?.cancel()
        val attempt = networkRetryAttempt + 1
        if (!NetworkRetryPolicy.shouldRetry(attempt)) {
            networkRetryJob = null
            // Out of tries. If the phone still believes it is online then no network event is
            // coming either, so stop pretending to wait and hand the error back to the ordinary
            // path, which honours the skip-on-error choice and leaves a player whose buttons work.
            // If it believes it is offline, keep the flag: resuming when the network returns is
            // exactly what the observer is for.
            if (isNetworkConnected.value) {
                clearNetworkWait()
                if (dataStore.get(SkipOnErrorKey, false)) {
                    skipOnError()
                } else {
                    stopOnError()
                }
            }
            return
        }
        networkRetryAttempt = attempt
        networkRetryJob = scope.launch(SilentHandler) {
            delay(NetworkRetryPolicy.delayMillis(attempt))
            // Anything that recovered, or that the listener touched, has already cleared the flag,
            // and re-preparing a player that is not idle would restart the song under them.
            if (!waitingForNetworkConnection.value || activePlayer.playbackState != STATE_IDLE) return@launch
            activePlayer.prepare()
            activePlayer.play()
        }
    }

    /** One place that ends the wait, so the retry job and the counter never outlive the flag. */
    private fun clearNetworkWait() {
        networkRetryJob?.cancel()
        networkRetryJob = null
        networkRetryAttempt = 0
        waitingForNetworkConnection.value = false
    }

    fun skipOnError() {
        /**
         * Auto skip to the next media item on error.
         *
         * To prevent a "runaway diesel engine" scenario, force the user to take action after
         * too many errors come up too quickly. Pause to show player "stopped" state
         */
        consecutivePlaybackErr += 2
        val nextWindowIndex = activePlayer.nextMediaItemIndex

        if (consecutivePlaybackErr <= MAX_PLAYER_CONSECUTIVE_ERR && nextWindowIndex != C.INDEX_UNSET) {
            // The transition this makes is a seek, as next is; the adaptive queue must not read it
            // as the listener skipping the song that failed.
            skippingOnError = true
            activePlayer.seekTo(nextWindowIndex, C.TIME_UNSET)
            activePlayer.prepare()
            activePlayer.play()

            Toaster.show(this@MusicService, getString(R.string.err_play_next_on_error), Toast.LENGTH_SHORT)
            return
        }

        // Nothing after it to skip to is not "too many errors": the last song of a queue failed once.
        val tooMany = consecutivePlaybackErr > MAX_PLAYER_CONSECUTIVE_ERR
        consecutivePlaybackErr = 0
        if (!tooMany) {
            stopOnError()
            return
        }
        stopsOnError()
        Toaster.show(this@MusicService, getString(R.string.err_stop_on_too_many_errors), Toast.LENGTH_LONG)
    }

    /**
     * Block everywhere (AiFilter.skips): the AI song playing, which the player came to by itself at
     * the end of the song before, is passed over to the next song that is not one, as next would.
     * Never the song a queue starts on or one tapped, which are no transitions of their own, nor a
     * song of the artists the queue was started from (AiFilter.forQueue). With nothing but AI songs
     * left the music stops on it, unheard. Main thread.
     */
    private fun passOverAiSong() {
        val filter = AiFilter.forQueue()
        val playing = activePlayer.currentMediaItem?.metadata ?: return
        if (!filter.skips(playing)) return
        val timeline = activePlayer.currentTimeline
        if (timeline.isEmpty) return
        val shuffle = activePlayer.shuffleModeEnabled
        val repeat = if (activePlayer.repeatMode == REPEAT_MODE_ALL) REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        val from = activePlayer.currentMediaItemIndex
        var index = from
        do {
            index = timeline.getNextWindowIndex(index, repeat, shuffle)
        } while (index != C.INDEX_UNSET && index != from && activePlayer.getMediaItemAt(index).metadata?.let(filter::skips) == true)
        Toaster.show(this, getString(R.string.ai_filter_skipped), Toast.LENGTH_SHORT)
        if (index == C.INDEX_UNSET || index == from) {
            Log.d(TAG, "AI filter: nothing but AI songs after ${playing.id}, stopped")
            activePlayer.pause()
            activePlayer.seekTo(from, 0)
            return
        }
        Log.d(TAG, "AI filter: passed over ${playing.id}")
        skippingAiSong = true
        activePlayer.seekTo(index, C.TIME_UNSET)
    }

    fun stopOnError() {
        stopsOnError()
        Toaster.show(this@MusicService, getString(R.string.err_stop_on_error), Toast.LENGTH_LONG)
    }

    /**
     * Passes over the song the player stopped on with [error] when YouTube calls it gone and none
     * of it played (GoneSkip), whatever "Auto skip to next song when error occurs" says, and says
     * which song. False when GoneSkip says not to: the error then goes the way it always went.
     * It plays on only if it was playing: a listener who had paused and skipped onto it gets the
     * song after it loaded and left paused. Main thread.
     */
    private fun passOverGone(error: PlaybackException, failedId: String?): Boolean {
        val player = activePlayer
        val target = GoneSkip.target(
            error, failedId, player.currentMediaItem?.mediaId, readyFor,
            at = player.currentMediaItemIndex,
            next = player.nextMediaItemIndex,
            previous = player.previousMediaItemIndex,
            back = transitionWentBack,
            // The runaway guard of skipOnError, which this counts against as well.
            tooMany = consecutivePlaybackErr + 2 > MAX_PLAYER_CONSECUTIVE_ERR,
        ) ?: return false
        val title = player.currentMediaItem?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
        Log.i(TAG, "PLAYING: $failedId called gone by every client before any of it played, passed over")
        consecutivePlaybackErr += 2
        // The listener did not skip it: see skippingOnError.
        skippingOnError = true
        player.seekTo(target, C.TIME_UNSET)
        player.prepare()
        Toaster.show(
            this@MusicService,
            title?.let { getString(R.string.gone_song_skipped, it) } ?: getString(R.string.err_song_unavailable),
            Toast.LENGTH_LONG,
        )
        return true
    }

    /**
     * A restore is about to close the database, put the backup's in its place and restart the
     * app: the music stops first, so that playing writes nothing more into a database that is
     * closing (a listen's progress, the next song, the place in the queue). Main thread.
     *
     * Then this service's observers and reads on the database end: its own scope, whose Flows
     * collect on the main thread, and offloadScope, whose read of the saved queues was still under
     * way when the database closed under it (#287). What they still run, and what is under way on
     * lastingScope, which is not stopped, is handed back for the restore to wait for before it
     * closes the database.
     */
    fun stopForRestore(): List<Job> {
        if (::exoPlayer.isInitialized) activePlayer.pause()
        val ended = listOf(scope, offloadScope).map { it.coroutineContext.job.apply { cancel() } }
        return ended + lastingScope.coroutineContext.job.children
    }

    /**
     * The song playing, if it is a blocked artist's (ArtistBlock), or with [dontPlay] one the
     * listener chose not to play (DontPlay, DontPlaySkip), is passed over to the nearest one that
     * is neither, as BlockedSkip finds it, and a line says why. A song not to play that was put in
     * by hand is one the player may go to. With nothing left to go to, the music stops at its
     * start, unheard, and says so unless [quiet]. With [asked] nothing is said at all: the listener
     * has just asked for it. Main thread.
     */
    private fun passOverBlocked(back: Boolean = false, quiet: Boolean = false, dontPlay: Boolean = false, asked: Boolean = false) {
        val filter = ContentFilter.current
        val block = filter.blocked
        val songs = filter.dontPlay
        if (block.isEmpty && songs.isEmpty) {
            stoppedOnBlocked = false
            return
        }
        val playing = activePlayer.currentMediaItem?.metadata ?: return
        val blockedHere = block.hides(playing)
        if (!blockedHere && !(dontPlay && songs.covers(playing))) {
            stoppedOnBlocked = false
            return
        }
        val timeline = activePlayer.currentTimeline
        if (timeline.isEmpty) return
        val shuffle = activePlayer.shuffleModeEnabled
        // Repeat one would only come back to it.
        val repeat = if (activePlayer.repeatMode == REPEAT_MODE_ALL) REPEAT_MODE_ALL else REPEAT_MODE_OFF
        val from = activePlayer.currentMediaItemIndex
        val byHand = heard.byHand
        val target = BlockedSkip.target(
            from = from,
            count = timeline.windowCount,
            forward = { timeline.getNextWindowIndex(it, repeat, shuffle) },
            backward = { timeline.getPreviousWindowIndex(it, repeat, shuffle) },
            blocked = { at ->
                activePlayer.getMediaItemAt(at).metadata?.let { block.hides(it) || (songs.covers(it) && it.id !in byHand) } == true
            },
            back = back,
        )
        if (target == null) {
            Log.d(TAG, (if (blockedHere) "Blocked artists" else "Don't play") + ": nothing else to play from ${playing.id}, stopped")
            val wasPlaying = activePlayer.playWhenReady
            activePlayer.pause()
            activePlayer.seekTo(from, 0)
            stoppedOnBlocked = stoppedOnBlocked || wasPlaying
            stoppedAt = playingAt()
            val now = SystemClock.elapsedRealtime()
            val again = lastBlockedStop?.let { (id, at) -> id == playing.id && now - at < BLOCKED_STOP_QUIET_MS } == true
            lastBlockedStop = playing.id to now
            // Not while a radio's own songs are still on their way behind it: they come next.
            if (!quiet && !asked && !again && queueBoard.getCurrentQueue()?.title != QueueStart.PRELOAD_TITLE) {
                Toaster.show(this, getString(if (blockedHere) R.string.blocked_songs_left else R.string.dont_play_songs_left), Toast.LENGTH_LONG)
            }
            return
        }
        Log.d(TAG, (if (blockedHere) "Blocked artists" else "Don't play") + ": passed over ${playing.id}")
        val resume = stoppedOnBlocked
        stoppedOnBlocked = false
        skippingBlocked = true
        activePlayer.seekTo(target, C.TIME_UNSET)
        if (resume) activePlayer.play()
        if (asked) return
        if (blockedHere) {
            val who = playing.artists.firstOrNull { block.blocks(it.id, it.name) }?.name ?: playing.artists.firstOrNull()?.name.orEmpty()
            Toaster.show(this, getString(R.string.blocked_song_skipped, who), Toast.LENGTH_SHORT)
        } else {
            Toaster.show(this, getString(R.string.dont_play_skipped, playing.title), Toast.LENGTH_SHORT)
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        super.onTimelineChanged(timeline, reason)
        // Songs come in behind a blocked one the music stopped on: see stoppedOnBlocked. Said
        // nothing of when they are blocked as well: the stop was said already. A song not to play
        // the music stopped on is passed over in the same way, as it was when it stopped: that
        // very song of that run only (stoppedAt), as any other is current by the listener's pick.
        if (Unreleased.ARTIST_BLOCK && stoppedOnBlocked) {
            scope.launch {
                // Still: a play pressed meanwhile on a song not to play has picked it.
                if (stoppedOnBlocked) {
                    val same = stoppedAt != null && stoppedAt == playingAt()
                    runCatching { passOverBlocked(quiet = true, dontPlay = same) }.onFailure { Log.w(TAG, "Could not pass over a blocked song", it) }
                }
            }
        }
    }

    /** The run of the queue playing and the song playing, for [stoppedAt]; null without either. Main thread. */
    private fun playingAt(): String? {
        val q = queueBoard.getCurrentQueue() ?: return null
        val id = activePlayer.currentMediaItem?.mediaId ?: return null
        return "${AdaptiveQueue.runKey(q.id, q.runId)} $id"
    }

    /**
     * The listener starts a queue: playQueue, or a list from the car (MediaLibrarySessionCallback).
     * A stop on a blocked artist's song or a song not to play ([stoppedOnBlocked]) was the queue
     * before's, and passes nothing over in the new one, whose own song changes stop again where
     * they have to. A song not to play picked after such a stop was lost to it. Main thread.
     */
    fun letGoOfBlockedStop() {
        stoppedOnBlocked = false
    }

    /** The music stops on the current song's error, and which song that is: see [stoppedOn]. */
    private fun stopsOnError() {
        stoppedByError = true
        stoppedOn = activePlayer.currentMediaItem?.mediaId
        activePlayer.pause()
    }


// Player overrides

    override fun onPlayerError(error: PlaybackException) {
        super.onPlayerError(error)
        // For Report a problem's trail: the code's name and the HTTP status, nothing of the song or the address.
        ReportTrail.thisRun.playbackError(error.errorCodeName, Recovery.status(error))
        // However this play is left from here (skip on error seeking past it, the listener moving
        // on, the service going), it ended in this error, unless it plays again first. The play is
        // the one of the item the error names, the current one when it names none. Before
        // skipOnError below, which makes the next song current.
        plays.playerError(PlayBook.itemOf(error, player.currentTimeline), player.currentMediaItem?.mediaId)
        // A song the receiver could not play ended in that error, however it is left (0.13.5's cast listens).
        if (isCasting) castPlay?.takeIf { it.songId == player.currentMediaItem?.mediaId }?.info?.fail()

        // The stream address the song was being fetched from goes with the failure, so that the
        // next try asks for one afresh: Play, the retries of the wait below, the radio's answer
        // preparing the player. It used to be handed out again until it expired, hours later, and
        // a song that had failed on its address could only be skipped. Whatever the failure was:
        // asking again is one walk of the chain, most often a single request, and an address is
        // not worth more than that once the player has stopped on it. Here, before the wait for
        // the network, which returns, and before skipOnError, which makes the next song current.
        // See StreamAddresses.
        val failedId = PlayBook.itemOf(error, player.currentTimeline) ?: player.currentMediaItem?.mediaId
        // The route the song failed on, read before its address is forgotten: see SongRoutes.
        val failedRoute = streamAddresses.clientOf(failedId)
        val goOn = badCachedCopy.playerFailed(failedId, error)
        if (streamAddresses.playerFailedOn(failedId)) {
            Log.d(TAG, "PLAYING: the player failed on $failedId, its stream address will be asked for again")
        }
        // The stall watch already gave this song up, said so and stopped or skipped: the player's
        // own error on it is the same fault, and a second line and a second message only confused.
        stallGaveUp?.let { (id, at) ->
            if (id == failedId && !activePlayer.playWhenReady && SystemClock.elapsedRealtime() - at < STALL_ECHO_MS) {
                Log.d(TAG, "PLAYING: the player's own error on $failedId, already given up by the stall watch")
                return
            }
        }
        PlayHealth.thisRun.failed()
        // The phone's own decoder failed on Opus (#381: c2.android.opus.decoder died mid-song on a
        // Redmi 9, and the song stopped). The song goes on from where it stopped, fetched again in
        // AAC, as every song is for the rest of this run. Its address went above, and any cached copy
        // of it with badCachedCopy. Before the copy's own go-on below, which would fetch Opus again.
        // Once a song, and never a file on the phone or a download: see DecoderDeath.
        if (failedId != null && failedId == player.currentMediaItem?.mediaId && !isCasting) {
            val song = queueBoard.getCurrentQueue()?.findSong(failedId)
            val refetchable = song?.isLocal != true && song?.localPath == null && !downloadUtil.isDownloaded(failedId)
            if (DecoderDeath.goesOnInAac(failedId, error, refetchable)) {
                Log.w(TAG, StepLog.decoderDied(failedId, DecoderDeath.decoderOf(error), player.currentPosition))
                player.prepare()
                return
            }
            // The same the other way (#478: c2.android.aac.decoder refused every song's start on a
            // TECNO): the song goes on in Opus, while no Opus decoder has failed in this run.
            if (DecoderDeath.goesOnInOpus(failedId, error, refetchable)) {
                Log.w(TAG, StepLog.decoderDied(failedId, DecoderDeath.decoderOf(error), player.currentPosition, failed = "AAC", goesOnIn = "Opus"))
                player.prepare()
                return
            }
        }
        // What failed was the song's cached copy, and it is gone: the song goes on from where it
        // stopped, read from YouTube, instead of ending on an error that will not come again.
        // Once: see BadCachedCopy.
        if (goOn && failedId == player.currentMediaItem?.mediaId) {
            Log.i(TAG, "PLAYING: $failedId goes on from where it stopped, without its cached copy")
            player.prepare()
            return
        }

        // A song every client called gone, before any of it played: passed over to the next one,
        // whatever skip on error says, and named (issue #82). No network or retry can bring it
        // back, so it neither waits for the network nor is tried again. See GoneSkip.
        // In a room the host's song stays, not played, and is tried once more later: skipping it
        // only had the room send the guest back (issue #187).
        if (GoneSkip.isGone(error) && holdInRoom(error, failedId)) return
        if (passOverGone(error, failedId)) return

        // Wait for reconnection, but only where a network could help. See waitsForNetwork: a
        // local file that has gone missing used to wait here for good whenever the phone was
        // offline, instead of skipping or stopping as set.
        val causeCode = generateSequence(error.cause) { it.cause }
            .filterIsInstance<PlaybackException>()
            .firstOrNull()?.errorCode
        val localSong = activePlayer.currentMediaItem?.mediaId?.let { id ->
            queueBoard.getCurrentQueue()?.findSong(id)?.isLocal
        } == true
        if (NetworkRetryPolicy.waitsForNetwork(!isNetworkConnected.value, error.errorCode, causeCode, localSong)) {
            waitOnNetworkError()
            return
        }

        // A passing fault is tried again quietly, a moment later, from where the song stopped,
        // with the route it failed on asked last. A timeout used to stop the music here, while a
        // fresh try a second later played (20 Oct 2026). Within the budget: see Recovery.
        var gaveUp = false
        if (failedId != null && failedId == activePlayer.currentMediaItem?.mediaId && !isCasting && !localSong) {
            val staleCopy = generateSequence(error as Throwable) { it.cause }.take(8)
                .any { it is PlaybackException && it.message == getString(R.string.error_cached_part_stale) }
            val passing = if (staleCopy) staleCopyRetried.add(failedId) else Recovery.kind(error) == Recovery.Kind.PASSING
            if (passing) {
                val now = SystemClock.elapsedRealtime()
                val n = recoveryBudget.take(failedId, now)
                if (n != null) {
                    songRoutes.mark(failedId, failedRoute, now)
                    val delayMs = if (n == 1) RouteTimes.QUIET_RETRY_FIRST_MS else RouteTimes.QUIET_RETRY_LATER_MS
                    Log.w(TAG, StepLog.quietRetry(failedId, if (staleCopy) "cached part stale" else Recovery.what(error), delayMs, n, recoveryBudget.ofSong))
                    scheduleQuietRetry(failedId, delayMs)
                    return
                }
                gaveUp = true
                noteGivenUp(failedId, recoveryBudget.takenFor(failedId, now), "no answer from YouTube's servers")
            }
        }

        // The same in a room for any other failure that got this far, past the waits and tries above.
        if (holdInRoom(error, failedId)) return
        if (dataStore.get(SkipOnErrorKey, false)) {
            skipOnError()
        } else {
            stopOnError()
        }

        // YouTube turning the connection away in the words it has for a song that is gone, song
        // after song (issue #28): said as what it is, in the listener's language, where every
        // song used to read "This video is not available".
        val turnedAway = YTPlayerUtils.isConnectionTurnedAway(error)
        if (turnedAway) Log.w(TAG, "PLAYING: every song in a row called gone, taken for the connection being turned away")
        // A song YouTube no longer serves, said in plain words and once for each song. It was the
        // raw "Unexpected SongUnavailable" at every tap (21 Oct 2026: thirteen taps on one song).
        val gone = !gaveUp && !turnedAway && YTPlayerUtils.isUnavailableSong(error)
        if (gone && failedId != null && !goneSongs.tellOnce(failedId)) return
        // YouTube wanting a sign-in to play from this network, which a VPN or a shared connection is
        // given (issue #124, where it read "Unknown error"). The screen has the way out; the toast
        // says what is the matter. Signed in, a sign-in is not what is asked, and the words of a
        // connection turned away are the ones that fit.
        val signInWanted = !gaveUp && !turnedAway && !gone && YTPlayerUtils.isSignInWanted(error)
        // A song private to the account, which the app cannot play (#400, where it read "Unknown error").
        val privateSong = !gaveUp && !turnedAway && !gone && !signInWanted && YTPlayerUtils.isPrivateSong(error)
        // A download the player cannot read, which only Download again on the error screen mends (#327, where the raw
        // line said none of the player's extractors could read the stream). Said, never removed from here.
        val damagedDownload = !gaveUp && !turnedAway && !gone && !signInWanted && !privateSong && isDamagedDownload(failedId, error)
        Toaster.show(
            this@MusicService,
            if (gaveUp) getString(R.string.error_youtube_not_answering)
            else if (turnedAway) getString(R.string.error_connection_turned_away)
            else if (gone) getString(R.string.err_song_unavailable)
            else if (signInWanted) getString(if (WhyStopped.signedIn(YouTube.cookie)) R.string.error_connection_turned_away else R.string.error_sign_in_wanted)
            else if (privateSong) getString(R.string.error_private_song)
            else if (damagedDownload) getString(R.string.err_download_damaged)
            else ErrorText.withoutAddresses("plr: ${error.message} (${error.errorCode}): ${error.cause?.message ?: ""} "),
            Toast.LENGTH_LONG
        )
    }

    /**
     * A guest in a room whose player failed on the host's song keeps it there instead of skipping
     * or stopping (TogetherSession.holdsFailed), and is told once for the song. False when the
     * failed song is not the host's, or no room is followed. Main thread.
     */
    private fun holdInRoom(error: PlaybackException, failedId: String?): Boolean {
        if (together.value?.holdsFailed(failedId) != true) return false
        if (failedId != null && goneSongs.tellOnce(failedId)) {
            // What YouTube said, in the words the ordinary path has for it (issue #124 for the sign-in).
            val words = when {
                YTPlayerUtils.isConnectionTurnedAway(error) -> R.string.error_connection_turned_away
                YTPlayerUtils.isSignInWanted(error) ->
                    if (WhyStopped.signedIn(YouTube.cookie)) R.string.error_connection_turned_away else R.string.error_sign_in_wanted
                else -> R.string.err_song_unavailable
            }
            Toaster.show(this@MusicService, getString(words), Toast.LENGTH_LONG)
        }
        return true
    }

    /**
     * Prepares the song again after [delayMs], if it is still the one that stopped, the player
     * still stopped and still wanted to play: the listener may have moved on, paused or pressed
     * play meanwhile, and nothing is restarted under them.
     */
    private fun scheduleQuietRetry(id: String, delayMs: Long) {
        quietRetryJob?.cancel()
        quietRetryJob = scope.launch(SilentHandler) {
            delay(delayMs)
            if (activePlayer.currentMediaItem?.mediaId != id) return@launch
            if (activePlayer.playbackState != STATE_IDLE || !activePlayer.playWhenReady) return@launch
            activePlayer.prepare()
        }
    }

    /**
     * The route [id] was being fetched over failed: its address is forgotten and the route asked
     * last for the song, so the player's next try resolves it anew elsewhere. A cached or local
     * song has no address, and nothing changes. A stand-in's address has no route of its own,
     * but it is forgotten all the same: kept, the player retried a refused address until the
     * buffer ran out. A refusal of an address that passed its check is the route's own doing.
     *
     * These changes are made while the buffer still plays, and have a budget of their own: on a
     * long flaky session they used to spend the one the stops need, and the next stop was given
     * up without a single try.
     */
    private fun changeRoute(id: String, why: String, refused: Boolean = false, strike: Boolean = true) {
        val route = streamAddresses.clientOf(id)
        val now = SystemClock.elapsedRealtime()
        if (route == null) {
            if (streamAddresses.playerFailedOn(id)) Log.w(TAG, StepLog.loadFailed(id, why, null))
            return
        }
        if (routeChanges.take(id, now) == null) {
            // The address goes all the same: a refused one never comes back, and asking afresh is one walk.
            streamAddresses.playerFailedOn(id)
            Log.w(TAG, "PLAYING: [$id] $why, no route change left: asked afresh on the same routes")
            return
        }
        // A refusal of an address that passed its check is the route's own doing: a strike, so
        // the next songs start elsewhere too. See StreamOrder.REST_MS. Not just after a change of
        // network, where the address names the old public address, nor near its end.
        val sinceNetworkChange = now - lastNetworkChangeAt
        val sameNetwork = lastNetworkChangeAt == 0L || sinceNetworkChange >= RouteTimes.NETWORK_CHANGE_GRACE_MS
        if (strike && refused && streamAddresses.refusalIsTheRoutes(id, System.currentTimeMillis()) && sameNetwork) YTPlayerUtils.strike(route, why)
        // A refusal of an address played unchecked is no strike, its check never having
        // answered, but the song's next walk is told: it takes VISIONOS's silent check for the
        // same refusal and tries a new visitorData (issue #17), where the same refused address
        // used to go to the player again. See SongRoutes.refused.
        val refusedUnchecked = refused && sameNetwork && !streamAddresses.wasChecked(id)
        streamAddresses.playerFailedOn(id)
        songRoutes.mark(id, route, now, refusedUnder = if (refusedUnchecked) YouTube.visitorData.orEmpty() else null)
        Log.w(TAG, StepLog.loadFailed(id, why, route))
    }

    /** One line at level E, which Report a problem takes for the fault, and the same kept past the process. */
    private fun noteGivenUp(id: String, tries: Int, reason: String) {
        val line = StepLog.gaveUp(id, tries, reason)
        Log.e(TAG, line)
        ReportTrail.thisRun.gaveUp(tries)
        StopReasons.keep(this, line)
    }

    /**
     * Starts or stops the stall watch: once a second, and only while the player buffers and wants
     * to play. No timer runs at any other time.
     */
    private fun updateStallWatch(player: Player) {
        val wanted = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady && !isCasting
        // The same wait, counted and timed for Report a problem: see PlayHealth.
        PlayHealth.thisRun.waiting(wanted, SystemClock.elapsedRealtime())?.let { ReportTrail.thisRun.waited(it) }
        if (wanted && !stallWatching) {
            stallWatching = true
            // A silence from before a pause or a quiet retry is not this one's.
            stallWatch.reset()
            stallHandler.postDelayed(stallTick, 1_000L)
        } else if (!wanted && stallWatching) {
            stallWatching = false
            stallHandler.removeCallbacks(stallTick)
        }
    }

    /** One second of the stall watch: see StallWatch. */
    private fun watchStall() {
        val id = activePlayer.currentMediaItem?.mediaId
        val now = SystemClock.elapsedRealtime()
        val action = stallWatch.tick(
            StallWatch.Tick(
                songId = id,
                wantsToPlay = activePlayer.playWhenReady,
                buffering = activePlayer.playbackState == Player.STATE_BUFFERING,
                streamed = id != null && streamedSongs[id] == true,
                resolving = id != null && (resolvingSongs[id] ?: 0) > 0,
                casting = isCasting,
                waitingForNetwork = waitingForNetworkConnection.value,
                online = isNetworkConnected.value,
                bytes = StreamProgress.bytes.get(),
                now = now,
                // The maintainer's off switch: see RemoteRoutes.
                allowed = RemoteRoutes.watchdog,
                // A connection being made is not silence: see StallWatch.
                connectingMs = id?.let { StreamProgress.waitingMs(it, System.nanoTime()) },
            )
        )
        if (id == null) return
        val silentMs = stallWatch.silentMs(now)
        when (action) {
            StallWatch.Action.NOTHING -> Unit
            StallWatch.Action.CUT_CONNECTION -> {
                // Media3's own retry then asks again at once, on a new connection, from the same byte.
                loadFailures.cutByUs(id, now)
                playerCalls.cancelInFlight()
                PlayHealth.thisRun.silenceCut()
                Log.w(TAG, StepLog.stallCut(id, silentMs, activePlayer.currentPosition, 1, 3))
            }
            StallWatch.Action.CHANGE_ROUTE -> {
                val route = streamAddresses.clientOf(id)
                if (recoveryBudget.take(id, now) != null) {
                    streamAddresses.playerFailedOn(id)
                    songRoutes.mark(id, route, now)
                    loadFailures.cutByUs(id, now)
                    playerCalls.cancelInFlight()
                    PlayHealth.thisRun.silenceCut()
                    Log.w(TAG, StepLog.stallRoute(id, silentMs, activePlayer.currentPosition, route, 2, 3))
                } else {
                    stallGiveUp(id, now)
                }
            }
            StallWatch.Action.GIVE_UP -> stallGiveUp(id, now)
        }
    }

    private fun stallGiveUp(id: String, now: Long) {
        stallWatching = false
        stallHandler.removeCallbacks(stallTick)
        stallGaveUp = id to now
        PlayHealth.thisRun.failed()
        noteGivenUp(id, recoveryBudget.takenFor(id, now) + 1, "no byte from YouTube's servers for ${StepLog.limit(stallWatch.silentMs(now))}")
        if (dataStore.get(SkipOnErrorKey, false)) skipOnError() else stopOnError()
        Toaster.show(this@MusicService, getString(R.string.error_youtube_not_answering), Toast.LENGTH_LONG)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        super.onPlayWhenReadyChanged(playWhenReady, reason)
        if (playWhenReady) ReportTrail.thisRun.resumed() else ReportTrail.thisRun.paused(StopReasons.paused(reason))
        // Play on a blocked artist's song the music stopped on, everything after it blocked as
        // well: it is not played either (passOverBlocked), and it stops again. Play on a song not
        // to play that it stopped on is the listener picking it: it plays, and stoppedOnBlocked is
        // let go of, so that songs coming in behind it do not pass it over.
        if (Unreleased.ARTIST_BLOCK && playWhenReady && (!ContentFilter.current.blocked.isEmpty || stoppedOnBlocked)) {
            scope.launch { runCatching { passOverBlocked() }.onFailure { Log.w(TAG, "Could not pass over a blocked song", it) } }
        }
        // A pause nobody asked for says what did it, for Report a problem. A pause asked for (a
        // tap, a button, the sleep timer) is USER_REQUEST and writes nothing.
        if (!playWhenReady) {
            StopReasons.pausedLine(reason, screenOn(), inForeground())?.let {
                Log.i(TAG, it)
                StopReasons.keep(this, it)
            }
        }
        // Why the music stopped, for Resume when Bluetooth connects. Kept with the setting off as
        // well: it is three fields, and the setting can be turned on after the stop.
        bluetoothResume.playWhenReadyChanged(playWhenReady, reason, SystemClock.elapsedRealtime())
        // And for wired headphones that blink: always on, for the few seconds after such a stop (WiredBlink).
        wiredBlink.playWhenReadyChanged(playWhenReady, reason, SystemClock.elapsedRealtime())
    }

    /** Wired headphones that blink (WiredBlink): what stopped the music last. Main thread, as the player and the output watch report there. */
    private val wiredBlink = WiredBlink()

    /** The music starting again, a moment after wired headphones came back. */
    private var wiredBlinkJob: Job? = null

    /**
     * Wired headphones arrived: if they went a moment ago and their going stopped the music, it plays again once
     * the sound has had [WiredBlink.SETTLE_MS] to move to them. Asked again then: anything that played or paused
     * meanwhile, or the headphones going again, leaves it.
     */
    private fun wiredOutputsAdded(added: Array<out AudioDeviceInfo>?) {
        if (added.orEmpty().none { WiredBlink.isWiredOutput(it.type, it.isSink) } || !wiredBlinkWanted()) return
        wiredBlinkJob?.cancel()
        wiredBlinkJob = scope.launch {
            delay(WiredBlink.SETTLE_MS)
            if (!wiredBlinkWanted(grace = WiredBlink.SETTLE_MS)) return@launch
            Log.i(TAG, "PLAYING: the wired headphones were back within ${WiredBlink.WITHIN_MS / 1000} s, and the music their going stopped plays again")
            wiredBlink.resumed()
            player.play()
        }
    }

    private fun wiredBlinkWanted(grace: Long = 0L): Boolean = wiredBlink.shouldResume(
        now = SystemClock.elapsedRealtime(),
        playWhenReady = player.playWhenReady,
        playbackState = player.playbackState,
        hasSong = player.currentMediaItem != null,
        grace = grace,
    )

    /**
     * Starts or stops watching the Bluetooth outputs, as Resume when Bluetooth connects is turned
     * on or off. What is connected as the watch begins is there already, not arriving.
     */
    private fun watchBluetoothOutputs(on: Boolean) {
        if (on == resumeOnBluetooth) return
        val audio = getSystemService<AudioManager>() ?: return
        resumeOnBluetooth = on
        if (on) {
            bluetoothResume.outputsThere(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).musicOutputs())
            audio.registerAudioDeviceCallback(bluetoothOutputs, Handler(Looper.getMainLooper()))
        } else {
            audio.unregisterAudioDeviceCallback(bluetoothOutputs)
            bluetoothResumeJob?.cancel()
        }
    }

    /** The ids of the Bluetooth outputs for music among [this]: see [BluetoothResume.isMusicOutput]. */
    private fun Array<out AudioDeviceInfo>?.musicOutputs(): List<Int> =
        orEmpty().filter { BluetoothResume.isMusicOutput(it.type, it.isSink) }.map { it.id }

    private fun bluetoothOutputsAdded(ids: List<Int>) {
        if (!bluetoothResume.outputsAdded(ids) || !bluetoothResumeWanted()) return
        bluetoothResumeJob?.cancel()
        bluetoothResumeJob = scope.launch {
            delay(BluetoothResume.SETTLE_MS)
            // Asked again: a car may have sent a play or a pause of its own meanwhile, or the
            // output may have gone again.
            if (!bluetoothResume.anyOutput || !bluetoothResumeWanted()) return@launch
            Log.i(TAG, "PLAYING: Bluetooth audio connected, and the music its output stopped plays again")
            player.play()
        }
    }

    private fun bluetoothOutputsRemoved(ids: List<Int>) {
        bluetoothResume.outputsRemoved(ids, SystemClock.elapsedRealtime())
    }

    private fun bluetoothResumeWanted(): Boolean = bluetoothResume.shouldResume(
        enabled = resumeOnBluetooth,
        now = SystemClock.elapsedRealtime(),
        playWhenReady = player.playWhenReady,
        playbackState = player.playbackState,
        hasSong = player.currentMediaItem != null,
    )

    /**
     * One look of the sleep timer on a schedule, while music plays: the timer started, or one
     * already running left to do the job, and the day written down either way. Main thread.
     */
    private fun lookAtSleepSchedule(settings: ScheduledSleep.Settings) {
        val look = ScheduledSleep.look(LocalDateTime.now(), settings.start, sleepScheduleServed, sleepTimer.isActive) ?: return
        if (look.startTimer) {
            sleepTimer.start(settings.length)
            Log.i(TAG, "The sleep timer on a schedule started: ${settings.length} min, for ${look.night}")
        } else {
            Log.i(TAG, "The sleep timer on a schedule found a timer running, which counts for ${look.night}")
        }
        // Held here at once, so that the next look cannot start a second timer before the store
        // has answered, and stored so that a restart of the app later that night does not either.
        sleepScheduleServed = look.night
        scope.launch {
            runCatching { dataStore.edit { it[SleepScheduleLastNightKey] = look.night.toString() } }
                .onFailure { Log.w(TAG, "Could not note tonight's sleep schedule", it) }
        }
    }

    /**
     * Wake up to music while the service runs ([WakeUp]): armed as the sleep timer stops the music, called off by music
     * put on by hand before its time, and moved or called off as its row in the sheet changes.
     */
    private fun followWakeUp() {
        val stop = sleepTimer.onFinish
        sleepTimer.onFinish = {
            stop()
            scope.launch {
                if (!WakeUpAlarm.arm(applicationContext)) WakeUpNotice.show(this@MusicService, WakeUpNotice.Why.NO_ALARMS, System.currentTimeMillis())
            }
        }
        playingNow.filter { it }.collect(scope) {
            if (WakeUp.disarmedBy(WakeUpAlarm.armed(applicationContext), System.currentTimeMillis()))
                WakeUpAlarm.disarm(applicationContext, "music was put on before its time")
        }
        dataStore.data
            .map { (it[WakeUpKey] ?: false) to WakeUp.timeOf(it[WakeUpTimeKey]) }
            .distinctUntilChanged()
            .drop(1)
            .collectLatest(scope) { (on, _) ->
                if (!on) WakeUpAlarm.disarm(applicationContext, "the switch was turned off")
                else if (WakeUpAlarm.armed(applicationContext) != WakeUp.NONE) WakeUpAlarm.arm(applicationContext)
            }
    }

    /**
     * The wake-up's alarm has pressed play: the music comes up from silence, and the person is told when it did not start
     * (WakeUpNotice). It may still start by itself a little later, as the network comes back; past [WakeUp.LATE_MS] the
     * player is paused, so that it does not start at noon.
     */
    private fun wakeUp() {
        Log.i(TAG, "WAKE-UP: the alarm presses play")
        wakeUpWatch?.cancel()
        wakeFade.hold()
        val due = System.currentTimeMillis()
        wakeUpWatch = scope.launch {
            var started = false
            var told = false
            fun tell() {
                told = true
                WakeUpNotice.show(this@MusicService, WakeUpNotice.why(this@MusicService), due)
            }
            try {
                applyOffload()
                started = musicWithin(WakeUp.OFFLINE_AFTER_MS)
                // No internet: a song on the phone instead, rather than a notification that nobody asleep hears.
                if (!started && WakeUpNotice.why(this@MusicService) == WakeUpNotice.Why.NO_INTERNET) started = wakeFromThePhone()
                if (!started) started = musicWithin(WakeUp.START_WITHIN_MS - WakeUp.OFFLINE_AFTER_MS)
                // A Wi-Fi with no internet behind it, or YouTube out of reach: the same.
                if (!started) started = wakeFromThePhone()
                if (!started) {
                    Log.w(TAG, "WAKE-UP: no music, and none on the phone to play instead; player state ${player.playbackState}")
                    tell()
                    started = musicWithin(WakeUp.LATE_MS)
                    if (started) WakeUpNotice.hide(this@MusicService) else player.pause()
                }
                if (started) {
                    Log.i(TAG, "WAKE-UP: the music plays, ${System.currentTimeMillis() - due} ms after the alarm")
                    wakeFade.rise { playingNow.value }
                    // Broken off by itself in its first minute, the next song refused, say (emulator, 14 Dec 2026), with
                    // whoever it is for maybe still asleep. A pause by hand leaves no error, and is left alone.
                    if (player.playerError != null && !musicWithin(WakeUp.OFFLINE_AFTER_MS) && wakeFromThePhone()) wakeFade.rise { playingNow.value }
                }
            } finally {
                // The service stopped before any music came: nobody else is left to say so.
                if (!started && !told) tell()
                wakeFade.end()
                if (!destroyed) applyOffload()
            }
        }
    }

    private suspend fun musicWithin(ms: Long): Boolean = withTimeoutOrNull(ms) { playingNow.first { it } } != null

    /**
     * The wake-up's music from what the phone has ([WakeUp.offlineStart]): a song of the queue, or with none there the
     * downloads and the phone's own files, as a queue of their own. True once it plays. Main thread.
     */
    private suspend fun wakeFromThePhone(): Boolean {
        val timeline = player.currentTimeline
        val order = buildList {
            var index = if (timeline.isEmpty) C.INDEX_UNSET else timeline.getFirstWindowIndex(player.shuffleModeEnabled)
            while (index != C.INDEX_UNSET && size < timeline.windowCount) {
                add(index)
                index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            }
        }
        val songs = order.map { player.getMediaItemAt(it).metadata }
        val at = order.indexOf(player.currentMediaItemIndex)
        val place = withContext(Dispatchers.IO) { WakeUp.offlineStart(songs.map { it != null && playsOffline(it) }, at) }
        if (place != null) {
            Log.i(TAG, "WAKE-UP: from the phone, ${if (place == at) "the song it stopped in" else "song ${place + 1} of ${order.size} in the queue"}")
            // The song it stopped in goes on from its place; another one starts at its beginning.
            if (place != at) player.seekTo(order[place], 0L)
            player.prepare()
            player.play()
        } else {
            val kept = withContext(Dispatchers.IO) {
                (database.downloadedSongs().first() + database.allLocalSongs()).map { it.toMediaMetadata() }.filter(::playsOffline)
            }
            if (kept.isEmpty()) return false
            Log.i(TAG, "WAKE-UP: nothing of the queue is on the phone, ${kept.size} other songs are")
            playQueue(ListQueue(title = getString(R.string.wake_up), items = kept.shuffled().take(WAKE_SONGS)), origin = PlayOrigin.UNKNOWN)
        }
        return musicWithin(WakeUp.OFFLINE_AFTER_MS)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        playingNow.value = isPlaying
        // The widget is redrawn in onEvents when its button changes, not here: see widgetMeantToPlay.
        // The stream is what costs battery, so it runs only while something is playing. Glide the
        // stage home on pause rather than dropping it, since the listener may well be mid-turn.
        // Both are about sound coming out of the phone, so neither starts for a receiver.
        if (isPlaying && headTrackingWanted && binauralProcessor.enabled && !isCasting) {
            headTracking.start()
        } else if (!isPlaying) {
            headTracking.stop(glideHome = true)
        }
        // The proximity scan follows onEvents instead; see ProximityVolume.shouldScan.
        if (isPlaying) {
            // A cast play's row too, at the receiver's first sound (0.13.5): see castTransition.
            activePlayer.currentMediaItem?.mediaId?.let { id -> currentStart(id)?.takeIf { !it.opened }?.let { openListen(id, it, cast = isCasting) } }
        }
        if (!isPlaying) {
            val pos = activePlayer.currentPosition
            // A pause is where a stop will have happened if the app dies now, so the open row
            // learns the position at once rather than at the next minute mark.
            activePlayer.currentMediaItem?.mediaId?.let { id ->
                lastKnownPosition[id] = pos
                currentStart(id)?.let { if (isCasting) { if (it.opened) castTick(it, pos, write = true) } else checkpointListen(it, pos) }
                // An episode's place, at every pause (Unreleased.PODCASTS): and so at its end, where the player stops.
                if (Unreleased.PODCASTS && !isCasting) keepEpisodePlace(id, currentStart(id), pos)
            }
            // Only while the player holds a song. Emptied while playing, it reports the stop once
            // the song has gone and reads 0:00, which is not where the queue stopped.
            val q = queueBoard.getCurrentQueue()?.takeIf { activePlayer.currentMediaItem != null }
            q?.lastSongPos = pos
            // Written through at once, so a process the system kills while paused still comes back
            // where it was. Until now the position only reached the database in onDestroy.
            q?.let { mq -> database.query { runCatching { updateQueue(mq) }.onFailure { Log.w(TAG, "Could not save the paused position", it) } } }
        }
        super.onIsPlayingChanged(isPlaying)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        super.onMediaItemTransition(mediaItem, reason)
        // The song's level first: it is playing while everything below is worked out.
        if (mediaItem != null) levelAtSongStart(mediaItem)
        // The song the Recap's last song went in front of, come round by itself after it: from
        // where it was, before its listen opens, so that the listen carries on the one before.
        resumeAfterSlideIn?.let { (id, at) ->
            resumeAfterSlideIn = null
            if (reason == MEDIA_ITEM_TRANSITION_REASON_AUTO && mediaItem?.mediaId == id && at > 0 && !isCasting) {
                Log.i(TAG, "Recap: $id carries on from $at ms, after the song slid in front of it")
                quietSeek = true
                activePlayer.seekTo(activePlayer.currentMediaItemIndex, at)
            }
        }
        // A podcast episode carries on where it stopped (Unreleased.PODCASTS, EpisodeProgress.resumeAt): on the phone, and
        // not in a listening room led by someone else, where the place is the room's. Before its play is noted below,
        // as the Recap's slide-in above is, and quiet: the app moving it, not the listener seeking. Not when it comes
        // round again under repeat: it starts over, and the place in memory is still the last minute's, as its played
        // mark is written later, by the stats of the play that ended.
        if (Unreleased.PODCASTS && mediaItem != null) {
            // Known as one before its play opens, from what its metadata says (Episodes.says): a queue read back after a
            // restart has only the song's row, and an episode never heard has no place in the episode table.
            if (Episodes.says(mediaItem.metadata)) episodes.know(mediaItem.mediaId)
            if (episode(mediaItem.mediaId, mediaItem.metadata) && !isCasting && together.value?.following != true &&
                reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            ) {
                episodes.resumeAt(mediaItem.mediaId, activePlayer.currentPosition)?.let { at ->
                    Log.i(TAG, "Podcasts: ${mediaItem.mediaId} carries on from $at ms")
                    quietSeek = true
                    activePlayer.seekTo(activePlayer.currentMediaItemIndex, at)
                }
            }
        }
        songChanges.value += 1
        // Nothing of the new song has played yet: see readyFor. Before onPlayerError, which the
        // player calls after this when the song it moved on to failed while read ahead.
        readyFor = null
        // How playback has gone so far, at every song, so that a report of a run that ended
        // carries it too. Where the sound goes by kind only, never a device's name: see PlayHealth.
        if (mediaItem != null) {
            PlayHealth.thisRun.song(if (isCasting) "a cast receiver" else SoundRoute.read(this))
            Log.i(TAG, "health: ${PlayHealth.thisRun.describe(SystemClock.elapsedRealtime())}")
        }
        // A play on the phone is closed by what the phone's own player reports, and it reports nothing while casting:
        // a cast play is followed and closed by the service itself (castTransition, 0.13.5). Before, a cast left no
        // listen at all.
        if (!isCasting) noteTransition(mediaItem, reason) else castTransition(mediaItem, reason)
        // Whatever the change, a queue just loaded included: see refreshAdaptiveTail.
        refreshAdaptiveTail()
        // The car's tabs each show what is playing across their top, and the car keeps what it
        // was handed: another song, and it is told.
        if (Unreleased.AUTO_REWORK && ::mediaSession.isInitialized) {
            AutoBrowse.TABS.forEach { mediaSession.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
        }
        // Every song change, not only when the queue itself changes. A skip is the strongest
        // opinion anyone gives without pressing anything, so it reaches further than a song that
        // simply ended.
        //
        // Once per transition. The plain pass that came before this one was left at the bottom of
        // this function when the skip reach was added, and nothing in between changes what it
        // reads, so every song change planned the same tail twice: a skip got its strong pass and
        // then an ordinary one over whatever survived, and a song that simply ended got two
        // ordinary ones, each taking its own share, where AdaptiveQueue promises never more than
        // one share at once. The radio top-up further down cannot be what the second pass was for
        // either: it is launched, not awaited, so its songs have not arrived by then.
        //
        // Going back is not a skip. It says nothing against the songs ahead, all of which were
        // either heard already or seen waiting, so it gets the ordinary pass.
        //
        // How the song just left ended is what the far end learns from (AdaptiveQueue.leave): left
        // before half by moving on is a skip, from half on or run out by itself a song kept. Not a
        // move made by skip on error, which seeks to the next song just as next does: a run of
        // failing streams used to turn down every artist it reached. Not a tap on another song
        // either, nor anything while casting, where the phone does not know where the receiver was.
        val fromError = skippingOnError || skippingBlocked || skippingAiSong
        skippingOnError = false
        skippingBlocked = false
        skippingAiSong = false
        transitionFromError = fromError
        // A choice whose queue was loaded under the song playing made no transition of its own
        // (carriedOnInto): this one only moves on from that song, and its leave is read by its reason.
        val chosen = transitionChosen && !choiceCarriedOn
        choiceCarriedOn = false
        // For Report a problem's trail: how it came to be playing, never which song.
        if (mediaItem != null) ReportTrail.thisRun.songStarted(reason, chosen, transitionWentBack, fromError, isCasting)
        var leftAs: AdaptiveQueue.Leave? = null
        heard.playing?.takeIf { it.id != mediaItem?.mediaId }?.let { left ->
            val leftAt = lastKnownPosition[left.id]
            val heardThrough = lastKnownHeard.remove(left.id)
            val how = when {
                fromError -> AdaptiveQueue.Leave.NEITHER
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> AdaptiveQueue.Leave.RAN_OUT
                isCasting -> AdaptiveQueue.Leave.NEITHER
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && !transitionWentBack && !chosen ->
                    AdaptiveQueue.leave(leftAt, left.durationSec, heardThrough)
                else -> AdaptiveQueue.Leave.NEITHER
            }
            val pick = heard.isPick(left.id)
            heard.left(how)
            leftAs = heard.lastLeave
            Log.d(TAG, AdaptivePass.leftLine(left.id, how, leftAt, left.durationSec, pick))
        }
        // Repeat one: the song came round again, which is a song heard to its end.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) heard.left(AdaptiveQueue.Leave.RAN_OUT)
        mediaItem?.let {
            // By run, not by queue: a radio's queue of one and its full queue are one run. A run
            // saved by the last process comes back here, when its queue plays again.
            val q = queueBoard.getCurrentQueue()
            val runBefore = heard.runKey
            heard.note(
                q?.id ?: 0L, it.mediaId, it.mediaMetadata.title?.toString(),
                it.metadata?.artists?.map { a -> a.name }.orEmpty(), it.metadata?.duration ?: -1,
                runId = q?.runId ?: 0L, radio = q?.playlistId != null,
                // Someone else's song in a listening room: the run hears it and learns nothing from it (WhoAdded).
                learns = roomTeaches(it.mediaId) != false,
            )
            heard.takeRestored()?.let { Log.d(TAG, AdaptivePass.restoredLine(it)) }
            // A pass asked in the run before has nothing to plan here: none of this one is heard yet.
            if (heard.runKey != runBefore) dropPasses()
            adaptiveChanged()
        }
        // Not for a queue just put in the player, a new one or the one brought back when the app
        // opens again: nothing of it has been heard yet in this sitting, so the pass had only the
        // song now playing to go by. On a reopen it took 6 of 39 songs out of a queue nobody had
        // touched (emulator, 15 Oct 2026). The next song change plans it.
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
            replanQueueTail(strong = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && !transitionWentBack, skip = leftAs == AdaptiveQueue.Leave.SKIPPED)
        }
        // Smart Shuffle tops its songs up at every song change, a queue just loaded included: they were asked for.
        if (Unreleased.SMART_SHUFFLE) smartAfterSongChange(mediaItem, reloaded = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        // +2 when and error happens, and -1 when transition. Thus when error, number increments by 1, else doesn't change
        if (consecutivePlaybackErr > 0) {
            consecutivePlaybackErr--
        }

        // Skipping past a song that failed has to start the next one.
        //
        // This was gated on player.isPlaying, which means STATE_READY, and a song that errored
        // leaves the player idle. So next and previous moved the index and nothing else: the
        // listener skipped past the dead song and got silence, then skipped again and got more
        // silence, and the only way out was to force close the app. Idle after an error is
        // precisely when a skip most needs preparing.
        //
        // playWhenReady carries the intent. An error does not clear it, so someone who was
        // listening starts playing again at once; someone who had paused gets the new song loaded
        // and left paused, which is what they asked for. The runaway guard is not weakened,
        // because that counts automatic skips and this is a hand on a button.
        if (reason == MEDIA_ITEM_TRANSITION_REASON_SEEK &&
            (activePlayer.isPlaying || activePlayer.playbackState == STATE_IDLE)
        ) {
            val afterError = stoppedByError
            stoppedByError = false
            activePlayer.prepare()
            // playWhenReady carries the listener's intent, except after an error, where the app
            // cleared it on their behalf by pausing. Skipping then is them asking for the next
            // song, so it plays.
            if (activePlayer.playWhenReady || afterError) activePlayer.play()
        }

        // Auto load more songs
        val q = queueBoard.getCurrentQueue()
        val songCount = q?.getSize() ?: -1
        // An album, which has no radio of its own, that is near its end asks for the radio of its
        // last song that has a YouTube id, once for each end it has (EndlessQueue). That song is
        // the seed this transition asks from, as a radio's own is. Every other list ends where it
        // ends: the queue says it is an album by its origin, which the album page gives it.
        val endRun = q?.let { AdaptiveQueue.runKey(it.id, it.runId) }
        val endSeed = if (Unreleased.ENDLESS_QUEUE && q != null && endRun != null && mediaItem != null &&
            q.playlistId == null &&
            activePlayer.mediaItemCount - activePlayer.currentMediaItemIndex <= EndlessQueue.NEAR_END
        ) {
            EndlessQueue.seed(
                origin = q.origin,
                queue = q.getCurrentQueueShuffled(),
                playing = activePlayer.currentMediaItemIndex,
                playingId = mediaItem.mediaId,
                inPlayer = activePlayer.mediaItemCount,
                run = endRun,
                hasNextPage = false,
                autoLoadMore = autoLoadMore,
                repeatOff = activePlayer.repeatMode == REPEAT_MODE_OFF,
                online = isNetworkConnected.value && !Throttle.isBlocked,
                asked = endRadioAsked,
            )
        } else null
        val endRadio = endSeed != null
        val playlistId = q?.playlistId ?: endSeed
        // Not on a transition to no song at all. That is the player being emptied, by a swipe of
        // the mini player or a queue with nothing left in it, and an empty player reads as having
        // no songs left, so every swipe during a radio asked for another page.
        // Nor in a listening room that follows someone: its queue is the leader's, and a page of
        // its own made it longer than the leader's and different (his find of 17 Oct 2026).
        // Not while a sleep timer is set to the end of the queue: it waits for the queue to run
        // out, so nothing tops it up, and the end it stops at is the end of the songs queued.
        if (autoLoadMore &&
            sleepTimer.endOf != SleepEnd.QUEUE &&
            together.value?.following != true &&
            q != null &&
            mediaItem != null &&
            reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
            activePlayer.mediaItemCount - activePlayer.currentMediaItemIndex <= 5 &&
            playlistId != null // aka "hasNext", or the end of an album
        ) {
            Log.d(TAG, "onMediaItemTransition: Triggering queue auto load more" + if (endRadio) " (the end of an album, a radio from $endSeed)" else "")
            if (endRun != null && endSeed != null) endRadioAsked = EndlessQueue.Asked(endRun, endSeed)
            val asked = endRadioAsked.takeIf { endRun != null && endSeed != null }
            scope.launch(SilentHandler) {
                // An album's ask that brought nothing back or whose answer was dropped spent nothing: the album's next song
                // change asks again, as offline does. Kept as asked, the album played out and the music stopped (26 Nov 2026).
                fun spentNothing() { if (asked != null && endRadioAsked == asked) endRadioAsked = null }
                val endpoint = playlistId // playlistId.substringBefore("\n")
                val continuation = null // playlistId.substringAfter("\n")
                val yq = YouTubeQueue(WatchEndpoint(endpoint, continuation))
                val fromYouTube = yq.nextPage()
                if (endRadio && fromYouTube.drop(1).isEmpty()) spentNothing()
                // YouTube gave this seed nothing, however it was asked: the app's own picks keep a
                // radio going (LocalRadio). Not an album's first radio, which stays an album.
                val own = Unreleased.RADIO_FALLBACK && !endRadio && fromYouTube.drop(1).isEmpty()
                val mediaItems = if (!own) fromYouTube else {
                    val seed = q.getCurrentQueueShuffled().firstOrNull { it.id == endpoint }
                        ?: MediaMetadata(id = endpoint, title = "", artists = emptyList(), duration = -1, genre = null)
                    listOf(seed) + ownRadio(seed)
                }
                Log.d(TAG, "onMediaItemTransition: Got ${mediaItems.size} songs from radio" + if (own) " (the app's own picks)" else "")
                // Only into the queue that asked for them. A page still on its way when a list from
                // the car became current went to the end of that list instead, and reloaded it.
                // And only while the player still holds something: a page that arrived after the
                // mini player was swiped away loaded the dismissed queue back into the player,
                // which then played again. A cleared player is ended, not idle, so the state check
                // let it through. Checked before the seed below moves on, since a page that is left
                // out should not move the queue's next page on either.
                //
                // An album's first radio goes only into the album it was asked for as it was asked:
                // still no radio of its own, the same songs and the same run. One that was
                // refilled, made a radio, given a song by hand or played again meanwhile is not
                // the end that was asked about, and the radio is not wanted at the end of it.
                fun wanted() = activePlayer.playbackState != STATE_IDLE &&
                    (songCount > 1 || endRadio) && // initial radio loading is handled by playQueue()
                    activePlayer.mediaItemCount > 0 && qbInit.value &&
                    queueBoard.getCurrentQueue()?.id == q.id &&
                    (!endRadio || (q.playlistId == null && q.getSize() == songCount && AdaptiveQueue.runKey(q.id, q.runId) == endRun))
                if (!wanted()) return@launch spentNothing()
                // Seed the next page from something the listener actually finished.
                //
                // This used to be a random pick from the last four songs of the page just
                // fetched, which are songs nobody has heard yet. So page N+1 was seeded by a
                // guess out of page N, page N+2 by a guess out of that, and after half a dozen
                // hops radio is somewhere unrelated to anything that was ever chosen. Measured
                // over a week: radio runs at an 84 percent skip rate against 64 for Quick picks,
                // and it supplies half of all listening because the queue tops itself up from it.
                //
                // Anchoring each hop on a completed song keeps it tied to evidence. The old
                // behaviour remains the fallback, and is also used rather than seeding from the
                // same song twice running, because a seed that never moves gives a radio that
                // never moves.
                //
                // And only what is new to this run joins. The page is the radio of a song in this
                // queue, so much of it is the queue again, and appended whole it brought songs
                // back: in the first half of October 2026, 3.9 percent of the songs that autoplayed
                // had played earlier in the same run, and 74 percent of those were skipped. A page
                // with nothing new adds nothing, and the seed still moves on, so the next song
                // change asks somewhere else. See RadioPage.
                val anchor = lastCompletedId()?.takeIf { it != lastRadioSeed }
                val songs = q.getCurrentQueueShuffled().toList()
                val fresh = RadioPage.fresh(mediaItems.drop(1), songs, heard.reached, heard.reachedVersions)
                Log.d(TAG, "onMediaItemTransition: ${fresh.size} of them new to this run")
                // Nor, with the radio kept up to date, what this run turned down, banned songs or
                // lasting dislikes: the page joins five songs from now at most, inside the lock by
                // the next song change, where no pass looks (AdaptivePass.pageKeeps).
                val offered = if (!adaptiveQueueMode.isOn) fresh else {
                    val view = heard.view()
                    AdaptivePass.pageKeeps(fresh, view.turnedDown, view.positiveArtists, tasteCache?.second)
                }
                if (offered.size < fresh.size) Log.d(TAG, "Adaptive queue: the radio's next page left out ${fresh.size - offered.size} songs")
                // A Discover pick's queue: only songs never heard join, after whatever kept the
                // page whole above, and while too few do, more of this seed's radio is asked for.
                val neverHeard = neverHeardQueues.heardFor(q.id) { knownSongsNow() }
                val joining = if (neverHeard == null) offered else {
                    var kept = NeverHeardQueue.keep(offered, neverHeard)
                    var pages = 0
                    while (kept.songs.size < NeverHeardQueue.ENOUGH_TOP_UP && pages < NeverHeardQueue.MORE_PAGES && yq.hasNextPage()) {
                        val page = try { yq.nextPage() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
                        pages++
                        val more = NeverHeardQueue.keep(RadioPage.fresh(page, songs + kept.songs, heard.reached, heard.reachedVersions), neverHeard)
                        kept = NeverHeardQueue.Kept(kept.songs + more.songs, kept.passedOver + more.passedOver)
                        if (page.isEmpty()) break
                    }
                    Log.i(TAG, "onMediaItemTransition: " + NeverHeardQueue.said("a top-up", kept.songs.size, kept.passedOver, pages))
                    // The queue may have moved on while it was read and asked for.
                    if (!wanted()) return@launch spentNothing()
                    kept.songs
                }
                val next = RadioPage.nextSeed(anchor, joining, songs, asked = playlistId)
                // The first radio of an album makes it a radio only when it brings something: an
                // album it cannot extend stays what it was, and is not asked again from the same
                // song. A radio's own page moves the seed on whether it brought anything or not.
                if (!endRadio || joining.isNotEmpty()) q.playlistId = next.also { lastRadioSeed = it }
                if (endRadio) {
                    Log.d(TAG, "onMediaItemTransition: The end of an album, ${joining.size} of ${mediaItems.size} songs from the radio of $playlistId join")
                    // The songs the album held are the listener's own choice, which the radio now
                    // after them does not change: no pass takes one out, and Add to queue goes
                    // after them (AdaptiveQueue.Heard.putInByHand).
                    if (joining.isNotEmpty()) noteByHand(q, songs.map { it.id })
                }
                if (joining.isNotEmpty()) queueBoard.enqueueEnd(joining)
                if (own && joining.isNotEmpty()) radioFromInterTune.value = q.id
            }
        }

        // The pause point belongs to the song before this one, and the save below writes it.
        // Both are skipped for an emptied player, whose index and position read 0 whatever the
        // queue was on: swiping the mini player away moved the queue back to its first song at
        // 0:00, and the dismissal then saved it that way.
        if (mediaItem != null) {
            q?.let { it.lastSongPos = ResumePoint.afterTransition(reason, activePlayer.currentPosition, it.lastSongPos) }
            queueBoard.setCurrQueuePosIndex(activePlayer.currentMediaItemIndex)
        }

        // reshuffle queue when shuffle AND repeat all are enabled
        // no, when repeat mode is on, player does not "STATE_ENDED"
        //
        // From three songs up, keeping the song that has just started. Two songs have nothing to
        // reshuffle, since repeat all already alternates them, and below three the reshuffle used
        // to let go of the playing song: half the time it made the other one current, and loading
        // that cut the new song off after 200 ms and started the other one again.
        if (activePlayer.mediaItemCount > 2 &&
            activePlayer.currentMediaItemIndex == activePlayer.mediaItemCount - 1 &&
            (reason == MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == MEDIA_ITEM_TRANSITION_REASON_SEEK) &&
            activePlayer.shuffleModeEnabled && activePlayer.repeatMode == REPEAT_MODE_ALL
        ) {
            scope.launch(SilentHandler) {
                // or else race condition: Assertions.checkArgument(eventTime.realtimeMs >= currentPlaybackStateStartTimeMs) fails in updatePlaybackState()
                delay(200)
                // The song playing goes first, so the player never comes back to the queue's first
                // song by itself: a sleep timer set to the end of the queue or the album is told
                // that this song's end is the queue starting over, or it would wait all night.
                sleepTimer.queueStartsOverAfterThisSong()
                queueBoard.shuffleCurrent()
                queueBoard.setCurrQueue()
            }
        }

        // A blocked artist's song that still became current, from a playlist made before or a
        // shared link, is passed over (ArtistBlock), once this transition has been seen through
        // like any other. Back for one reached by going back, so the previous button still works.
        // So is a song the listener chose not to play, where the player came to it by itself
        // (DontPlaySkip): one they picked plays. The song a list's Play or Shuffle starts on is no
        // pick, read at that start's own song change only (unpickedStart).
        val startPicked = reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED || unpickedStart == 0L || q?.runId != unpickedStart
        if (!startPicked) unpickedStart = 0L
        // Not on a phone that follows a room: the room's song is the room's, and passing it over went to the room as the
        // guest's Next, or fought the room's next look for it (review of 27 Nov 2026).
        val inRoom = together.value?.following == true
        if (Unreleased.ARTIST_BLOCK && !inRoom && mediaItem != null && (!ContentFilter.current.blocked.isEmpty || !ContentFilter.current.dontPlay.isEmpty)) {
            val id = mediaItem.mediaId
            val back = !isCasting && transitionWentBack
            val dontPlay = DontPlaySkip.passes(reason, chosen = chosen, byHand = id in heard.byHand, casting = isCasting, startPicked = startPicked)
            scope.launch {
                if (activePlayer.currentMediaItem?.mediaId == id) {
                    runCatching { passOverBlocked(back, dontPlay = dontPlay) }.onFailure { Log.w(TAG, "Could not pass over $id", it) }
                }
            }
        }

        // Block everywhere: an AI song the player came to by itself is passed over, once this
        // transition has been seen through like any other (AiFilter).
        if (Unreleased.AI_FILTER && !inRoom && reason == MEDIA_ITEM_TRANSITION_REASON_AUTO && mediaItem != null) {
            val id = mediaItem.mediaId
            scope.launch {
                if (activePlayer.currentMediaItem?.mediaId == id) {
                    runCatching { passOverAiSong() }.onFailure { Log.w(TAG, "AI filter: could not pass over $id", it) }
                }
            }
        }

        updateNotification() // also updates when queue changes
    }

    override fun onPlaybackStateChanged(@Player.State playbackState: Int) {
        if (playbackState == STATE_IDLE) {
            queuePlaylistId = null
        }
    }

    /**
     * Wi-Fi is kept at full power only while the player loads: see PlayerWakeMode. The phone's
     * player is asked, not the one that called: while casting this hears the receiver's.
     */
    /** Whether the app may hold a wake lock: granted at install, taken away on one phone by something else (#356). */
    private val mayHoldWakeLock: Boolean by lazy {
        checkSelfPermission(android.Manifest.permission.WAKE_LOCK) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    override fun onIsLoadingChanged(isLoading: Boolean) {
        exoPlayer.setWakeMode(PlayerWakeMode.forLoading(exoPlayer.isLoading, mayHoldWakeLock))
    }

    override fun onEvents(player: Player, events: Player.Events) {
        // Another speed or pitch is made on the app's own path: see applyOffload.
        if (events.contains(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) applyOffload()
        // Whatever the events: a song reached without a gap is ready from its first moment, and
        // its state never changes. See readyFor.
        if (player.playbackState == Player.STATE_READY) readyFor = player.currentMediaItem?.mediaId
        if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED)) {
            // The widget's play button, redrawn when it changes: see widgetMeantToPlay.
            val meantToPlay = !activePlayer.shouldShowPlayButton()
            if (meantToPlay != widgetMeantToPlay) {
                widgetMeantToPlay = meantToPlay
                updateWidget()
            }
            val isBufferingOrReady =
                player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY
            // Music is coming out of the speaker again, so whatever stopped it is history.
            if (player.playbackState == Player.STATE_READY) stoppedByError = false
            if (!isCasting) plays.playbackState(player.currentMediaItem?.mediaId, player.playbackState)
            else if (player.playbackState == Player.STATE_READY) castPlay?.takeIf { it.songId == player.currentMediaItem?.mediaId }?.info?.recover()
            // Announced to the phone's equalizer apps at each play, and not taken back at a
            // pause, the end of the queue or a stop: their effects would leave with it and come
            // back a moment into the music at the next play (#133). See EffectsSession.
            syncEffectsSession(isBufferingOrReady && player.playWhenReady)
            // The proximity scan is decided here rather than in onIsPlayingChanged, which fires on
            // every seek and skip and not on a pause while buffering. Never while casting: this
            // player is then the receiver's, and the phone makes no sound to turn down.
            if (ProximityVolume.shouldScan(proximityWanted && !isCasting, player.playWhenReady, player.playbackState)) {
                proximityVolume.start()
            } else {
                proximityVolume.stop()
            }
            // The old clear only fired on a pause, which a player error never does, so the wait
            // outlived the fault whichever way it went: a spinner over music that had come back, or
            // a stale flag that could start playback by itself at the next network change.
            if (!NetworkRetryPolicy.stillWaiting(
                    waitingForNetworkConnection.value,
                    player.playbackState,
                    player.playWhenReady
                )
            ) {
                clearNetworkWait()
            }
            // Silence at the speaker while the song should play: see StallWatch.
            updateStallWatch(player)
        }
        if (events.containsAny(EVENT_TIMELINE_CHANGED, EVENT_POSITION_DISCONTINUITY)) {
            currentMediaMetadata.value = player.currentMetadata
            updateWidget()
        }
        // What resolves owe recoverSong: paid to the song playing once it is ready, forgotten for
        // the songs the queue has left behind. See recoverWhenPlaying.
        if (events.containsAny(EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) forgetOwedRecoveryBehind()
        if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) payOwedRecovery()
        // SABR reads ahead the song playing and the next one, and lets go of every other: a skip,
        // a jump, a new queue or a change of shuffle or repeat moves them. See SabrAhead.
        if (Unreleased.SABR_AHEAD && events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION, EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
            )
        ) {
            val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }
                ?.let { runCatching { player.getMediaItemAt(it).mediaId }.getOrNull() }
            sabrAhead.queueAt(player.currentMediaItem?.mediaId, next)
        }
        // The next song's loudness, read while this one plays, for its start: see levelAtSongStart.
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION, EVENT_TIMELINE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
            )
        ) {
            rememberNextLoudness(player)
        }
        // The songs the player has open, the one playing and the next it may read ahead: the downloads
        // neither move their files nor replace their bytes under it (HeldWhilePlaying). None once it
        // has let go of its songs: stopped, or failed and waiting to be prepared again.
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION, EVENT_TIMELINE_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
            )
        ) {
            downloadUtil.playerHas(openSongs(player))
        }
    }

    /** The songs [player] has open: none while it is idle, else the one playing and the next. */
    private fun openSongs(player: Player): Set<String> {
        if (player.playbackState == Player.STATE_IDLE) return emptySet()
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }
            ?.let { runCatching { player.getMediaItemAt(it).mediaId }.getOrNull() }
        return setOfNotNull(player.currentMediaItem?.mediaId, next)
    }

    /** Whether Data Saver holds this app back on the network in use: nothing is read ahead then. */
    private fun dataSaverOn(): Boolean = runCatching {
        connectivityManager.isActiveNetworkMetered &&
            connectivityManager.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
    }.getOrDefault(false)

    /**
     * The next song's address, resolved ahead by the player's own resolver while a song plays
     * over SABR: a sabr: one is read ahead (SabrAhead). Null for a song on the phone already.
     * Blocking, on SabrAhead's thread.
     *
     * A resolve of the song by the player, out when this is asked (SabrAhead.PLAYER_FIRST_MS), is
     * waited for: this one then finds the address it kept, and the chain is walked once.
     */
    private fun resolveAhead(id: String): String? {
        val until = SystemClock.elapsedRealtime() + RouteTimes.RESOLVE_MS
        while (resolvingSongs.containsKey(id) && SystemClock.elapsedRealtime() < until) Thread.sleep(100)
        return when (val resolved = playerResolver.resolve(id, 0L, C.LENGTH_UNSET.toLong(), ahead = true)) {
            is ResolvedSong.KnownStream -> resolved.url
            is ResolvedSong.NewStream -> resolved.data.streamUrl
            else -> null
        }
    }

    /**
     * The most recent song in this queue that the listener let finish.
     *
     * Read backwards from where playback is, over a short window: further back than that and it
     * stops being evidence about now. Null when everything recent was skipped, which is worth
     * respecting on its own, since seeding radio from a rejection is how it got lost.
     */
    private fun lastCompletedId(): String? {
        val current = activePlayer.currentMediaItemIndex
        for (i in current downTo maxOf(0, current - radioAnchorLookback)) {
            val id = runCatching { activePlayer.getMediaItemAt(i).mediaId }.getOrNull() ?: continue
            if (plays.leftAtItsEnd(id)) return id
        }
        return null
    }

    /**
     * The transition tells us how the play before it ended, and what the new one is starting as.
     *
     * The player never says "the previous song was skipped"; it says "we moved to this one, by
     * seeking". So the reason is recorded against the play that was in progress, to be picked up
     * when its playback stats arrive, and the run of consecutive autoplays is counted so a song that
     * played sixth in a radio queue is not weighed like one the listener chose.
     */
    private fun noteTransition(mediaItem: MediaItem?, reason: Int) {
        // A song the room moved this phone off is not its skip (RoomMoves).
        val left = RoomMoves.reasonFor(reason, roomMovedAt, SystemClock.elapsedRealtime())
        val (id, info) = startOf(mediaItem, reason) ?: run { plays.transition(left, null, null); return }
        // The play in progress was left for this reason, and this one begins.
        plays.transition(left, id, info)
        if (!volumeReceiverRegistered) registerVolumeReceiver()
        // A loaded item is not a listen: the queue restored at launch sits here unplayed. The row
        // opens when sound starts, which is now if playback carried straight over, and otherwise
        // in onIsPlayingChanged.
        if (activePlayer.isPlaying) openListen(id, info)
        checkpointJob = offloadScope.launch {
            while (true) {
                delay(CHECKPOINT_MS)
                // Three outcomes, where there used to be two. The loop ends when the track changes,
                // as before, but a paused track is not a finished one: it used to keep writing the
                // same position once a minute for as long as it sat there, and each write
                // invalidates every Room flow watching that table, so a paused app was re-running
                // other people's queries once a minute forever. Now it simply waits.
                // The position is read and checkpointListen accumulates it in this one Main
                // dispatch, because a seek (onPositionDiscontinuity) and the pause checkpoint
                // (onIsPlayingChanged) change the same two fields on Main. Were the accumulate to
                // run on this offload thread instead, a seek could land between the read and the
                // write and have its reference point overwritten with a stale one.
                val finished = withContext(Dispatchers.Main) {
                    when {
                        activePlayer.currentMediaItem?.mediaId != id -> true
                        !activePlayer.isPlaying -> false
                        else -> {
                            checkpointListen(info, activePlayer.currentPosition)
                            // An episode's place, each minute it plays (Unreleased.PODCASTS), as AntennaPod writes it.
                            if (Unreleased.PODCASTS) keepEpisodePlace(id, info, activePlayer.currentPosition)
                            false
                        }
                    }
                }
                if (finished) break
            }
        }
    }

    /**
     * What a play beginning at [mediaItem] is, for the transition that brings it ([reason]): where it was started from,
     * how far autoplay carried it, whether it teaches. Reads and clears the marks a choice left. Null with no item. The
     * same for a play on the phone ([noteTransition]) and on a cast receiver ([castTransition]).
     */
    private fun startOf(mediaItem: MediaItem?, reason: Int): Pair<String, StartInfo>? {
        // Depth resets when the listener chose this song (a new queue, or a tap in the queue sheet,
        // both of which set the mark) and grows otherwise: a song reached by the next button was not
        // chosen, it was the one after the one rejected. A repeat is the same choice again, and a
        // playlist change with no mark is a queue restored at launch or switched to by hand.
        val chosen = userChoicePending
        userChoicePending = false
        val tap = pendingTap.takeIf { chosen }
        pendingTap = null
        val origin = pendingOrigin
        pendingOrigin = null
        // Going back is a choice, and it used to be counted as the opposite of one. See
        // AutoplayDepth, which holds the rule so a test can hold it to account.
        val wentBack = AutoplayDepth.wentBack(reason, lastQueueIndex, activePlayer.currentMediaItemIndex)
        transitionWentBack = wentBack
        transitionChosen = chosen
        autoplayRun = AutoplayDepth.next(autoplayRun, chosen, wentBack, reason)
        lastQueueIndex = activePlayer.currentMediaItemIndex
        checkpointJob?.cancel()
        val q = queueBoard.getCurrentQueue()
        val id = mediaItem?.mediaId ?: return null
        // In a listening room, a song someone else put in the queue is heard, and written to the history, Stats and the
        // Recap as ever, but it teaches nothing (WhoAdded): his word of 23 Nov 2026.
        val roomLearns = roomTeaches(id)
        if (roomLearns != null) {
            Log.i(TAG, if (roomLearns) "Room: $id was put in by this phone, learned from as ever" else "Room: $id was put in by someone else, heard but not learned from")
        }
        return id to StartInfo(
            origin = origin?.code ?: q?.origin ?: PlayOrigin.UNKNOWN.code,
            originSlot = q?.originSlot ?: -1,
            queueId = q?.id ?: 0L,
            learn = (q?.learn ?: true) && roomLearns != false,
            autoplayDepth = autoplayRun,
            runId = q?.runId ?: 0L,
            tappedAt = tap,
            someoneElses = roomLearns == false,
            roomOff = together.value != null && !countRoomPlays,
        )
    }

    /**
     * The play on a cast receiver (0.13.5's recorder): a listen like a play on the phone, opened at its first sound by
     * [openListen] and closed here ([closeCastPlay]), where a play on the phone is closed by the player's own stats,
     * which say nothing while casting. Before 0.13.5 a cast left no listen at all, and those hours were missing from
     * History, Stats and the Recap. Main thread.
     */
    private class CastPlay(val songId: String, val info: StartInfo) {
        /** Where the receiver was in the song when the change that left it came, as that change said. */
        var leftAtMs: Long? = null
    }

    private var castPlay: CastPlay? = null
    private var castTicker: Job? = null

    /**
     * A change of song while casting: the play it left is closed as the change says ([CastPlays.endReason]), and the
     * new song's begins. The row opens at its first sound, now if the receiver is playing, else in onIsPlayingChanged.
     */
    private fun castTransition(mediaItem: MediaItem?, reason: Int) {
        closeCastPlay(reason)
        val (id, info) = startOf(mediaItem, reason) ?: return
        val play = CastPlay(id, info)
        castPlay = play
        if (activePlayer.isPlaying) openListen(id, info, cast = true)
        castTicker = scope.launch {
            var ticks = 0
            while (true) {
                delay(CastPlays.TICK_MS)
                if (castPlay !== play) break
                if (!info.opened || !activePlayer.isPlaying || activePlayer.currentMediaItem?.mediaId != id) continue
                // Every few seconds in memory, so the time heard is close however the play ends; once a minute on the row.
                castTick(info, activePlayer.currentPosition, write = ++ticks % CastPlays.TICKS_A_CHECKPOINT == 0)
            }
        }
    }

    /**
     * The time a cast play has been heard, brought up to [positionMs]: forward only, as a play on the phone is checkpointed
     * ([ListenProgress.accumulate]), and onto its row when [write].
     */
    private fun castTick(info: StartInfo, positionMs: Long, write: Boolean) {
        info.accumulatedPlayedMs = ListenProgress.accumulate(info.accumulatedPlayedMs, info.lastCheckpointPositionMs, positionMs)
        info.lastCheckpointPositionMs = positionMs
        if (!write) return
        val rowId = info.rowId.takeIf { it > 0 } ?: return
        val playedMs = info.accumulatedPlayedMs
        database.query {
            runCatching { checkpoint(rowId, playedMs, positionMs) }
                .onFailure { Log.w(TAG, "Could not checkpoint a cast listen", it) }
        }
    }

    /**
     * What the receiver's player says of a jump (0.13.5's cast listens): leaving the song, where it was then, for the
     * close that follows; a seek inside it, the time heard up to where it left from and none of the jump. No signal is
     * noted for a seek while casting, as before.
     */
    private fun castDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val play = castPlay?.takeIf { it.songId == oldPosition.mediaItem?.mediaId } ?: return
        val itemChanged = oldPosition.mediaItemIndex != newPosition.mediaItemIndex ||
            oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId ||
            reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
        if (itemChanged) {
            play.leftAtMs = oldPosition.positionMs
        } else if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            val info = play.info
            info.accumulatedPlayedMs = ListenProgress.creditBeforeSeek(info.opened, info.accumulatedPlayedMs, info.lastCheckpointPositionMs, oldPosition.positionMs)
            info.lastCheckpointPositionMs = newPosition.positionMs
        }
    }

    /**
     * The cast play in progress, closed: left by a change of song for [reason] (a Player transition reason), or with
     * none when the cast ends or stops ([positionNow], where the receiver was then). A play that never sounded wrote
     * nothing and is let go, as a song the phone only loaded is. Main thread; the row is written on the offload scope.
     */
    private fun closeCastPlay(reason: Int?, positionNow: Long? = null) {
        val play = castPlay ?: return
        castPlay = null
        castTicker?.cancel()
        castTicker = null
        val info = play.info
        if (!info.opened) return
        val end = CastPlays.endPosition(play.leftAtMs, positionNow, info.lastCheckpointPositionMs)
        castTick(info, end, write = false)
        val endReason = CastPlays.endReason(reason, info.failed)
        val playedMs = info.accumulatedPlayedMs
        offloadScope.launch {
            runCatching { logCastListen(play.songId, info, endReason, playedMs, end) }
                .onFailure { Log.w(TAG, "Could not close a cast listen", it) }
        }
    }

    /**
     * Closes a cast play's row as [logListen] closes a play on the phone's, from what the cast side counted: and a play
     * past Minimum playback duration counts, in the play counts and Most played, as one on the phone does. Nothing goes
     * to Last.fm, ListenBrainz or YouTube's history: cast plays never did, and the recorder sends nothing anywhere.
     */
    private suspend fun logCastListen(songId: String, info: StartInfo, endReason: Int, playedMs: Long, endPositionMs: Long) {
        // An episode cast (Unreleased.PODCASTS): no row was opened, and no play count or event is written either.
        if (Unreleased.PODCASTS && episode(songId)) return
        val openId = kotlinx.coroutines.withTimeoutOrNull(2_000) { info.rowReady.await() } ?: 0L
        // History paused, or the row never written: there is nothing to close, and nothing is written after the fact.
        if (openId <= 0L) return
        val endedAt = System.currentTimeMillis()
        val durationMs = (database.songDurationSec(songId)?.takeIf { it > 0 } ?: -1).let { if (it > 0) it * 1000L else -1L }
        val ratio = if (durationMs > 0) playedMs.toFloat() / durationMs else -1f
        val counted = CastPlays.counted(ratio, dataStore.get(minPlaybackDurKey, 30))
        val historyPaused = dataStore.get(PauseListenHistoryKey, false) || info.roomOff
        database.transaction {
            runCatching {
                val open = openListens().firstOrNull { it.id == openId } ?: return@transaction
                update(open.copy(
                    endedAt = endedAt, playedMs = playedMs, durationMs = durationMs, ratio = ratio,
                    endReason = endReason, counted = counted, endPositionMs = endPositionMs,
                ))
                if (counted && !historyPaused) {
                    incrementPlayCount(songId)
                    val eventId = insert(Event(songId = songId, timestamp = LocalDateTime.now(), playTime = playedMs))
                    if (eventId > 0L) setListenSource(openId, eventId)
                }
            }.onFailure { Log.w(TAG, "Could not close a cast listen", it) }
        }
    }

    /** One of the day's ten related refreshes, if any are left; the count starts over each day. */
    private suspend fun takeRelatedRefreshBudget(): Boolean {
        val today = System.currentTimeMillis() / 86_400_000L
        var taken = false
        // A write that fails (a full phone) takes no refresh, rather than ending the app.
        runCatching {
            dataStore.edit { prefs ->
                val used = if (prefs[RelatedRefreshDayKey] == today) prefs[RelatedRefreshCountKey] ?: 0 else 0
                if (used < RELATED_REFRESH_PER_DAY) {
                    prefs[RelatedRefreshDayKey] = today
                    prefs[RelatedRefreshCountKey] = used + 1
                    taken = true
                }
            }
        }.onFailure { Log.w(TAG, "Could not count a related refresh", it); taken = false }
        return taken
    }

    /**
     * Opens the listen row the moment a song starts, so a play the app dies in the middle of still
     * leaves a usable record, and links it to an earlier fragment when this is the listener coming
     * back to where they left off: same song, resumed within five seconds of where it stopped, in
     * the last day. A stop is not a verdict; the chain is graded once, as one listen.
     */
    private fun openListen(mediaId: String, info: StartInfo, cast: Boolean = false) {
        info.opened = true
        // On media3's clock too: its time for this play is held to how long the play was in progress (PlayBook.heardMs).
        info.soundedAt = SystemClock.elapsedRealtime()
        info.startedAt = System.currentTimeMillis()
        info.startPositionMs = activePlayer.currentPosition.coerceAtLeast(0L)
        info.lastCheckpointPositionMs = info.startPositionMs
        // What the sound comes out of, by kind only (0.13.5's recorder): a cast receiver, a car, or the phone's own
        // output as Android routes music now.
        info.output = if (cast) OutputKind.CAST else OutputKind.of(SoundRoute.type(this), inCar, false)
        // A podcast episode (Unreleased.PODCASTS): no listen row and no "playing now", on a cast receiver too. Its place
        // is kept instead (keepEpisodePlace), so History, Stats, the Recap and the engine never see one.
        if (Unreleased.PODCASTS && episode(mediaId)) { info.rowReady.complete(0L); return }
        if (listenHistoryPaused || info.roomOff) { info.rowReady.complete(0L); return }
        val metadata = activePlayer.currentMediaItem?.takeIf { it.mediaId == mediaId }?.metadata
        // "Playing now" on Last.fm and ListenBrainz, at the song's first sound. Not a scrobble, not
        // kept, and allowed to fail quietly. It went at every change of song, which also told them
        // of the queue put back paused when the app opens. Not for a cast play: those were never
        // told to anyone, and being written down now (0.13.5) sends nothing anywhere either.
        if (!cast) metadata?.let { meta -> scope.launch { scrobbler.nowPlaying(meta) } }
        database.transaction {
            runCatching {
                // The row points at the song table, and recoverSong may still be fetching the
                // length before it writes the song; a song with no length yet is still a song.
                if (!songExists(mediaId)) metadata?.let { insert(it) }
                val previous = lastStoppedListen(mediaId)
                val continues = previous?.takeIf {
                    ListenProgress.continues(it.endReason, it.endPositionMs, it.startedAt, it.endedAt, info.startPositionMs, info.startedAt)
                }?.id
                val last = lastListen()
                // lastListen skips open rows, and the song that just ended can still be one: its
                // close waits behind other work while this insert runs at once. The newest open
                // row competes with the last closed one under the same gap rule.
                val open = openListens().firstOrNull()
                val sessionId = ListenProgress.sessionIdFor(
                    startedAt = info.startedAt,
                    openSessionId = open?.sessionId,
                    openLastKnownAt = open?.let { it.startedAt + it.playedMs },
                    lastEndedAt = last?.endedAt,
                    lastSessionId = last?.sessionId,
                    sessionGapMs = SESSION_GAP_MS,
                )
                val rowId = insert(
                    Listen(
                        songId = mediaId, startedAt = info.startedAt, endedAt = 0L,
                        tzOffsetMin = java.util.TimeZone.getDefault().getOffset(info.startedAt) / 60_000,
                        playedMs = 0L, durationMs = -1L, ratio = -1f, endReason = EndReason.OPEN,
                        origin = info.origin, originSlot = info.originSlot, queueId = info.queueId,
                        autoplayDepth = info.autoplayDepth, sessionId = sessionId, counted = false,
                        learn = info.learn, runId = info.runId, endPositionMs = -1L,
                        continuesListenId = continues,
                        contextChip = contextChip,
                        // The card's impression was marked with the same moment by the tap itself,
                        // on this same serial executor, so it is there to be found.
                        impressionId = info.tappedAt?.let { impressionIdByTap(it) },
                        tappedAt = info.tappedAt,
                        output = info.output,
                    )
                )
                info.rowId = rowId
                info.rowReady.complete(rowId)
            }.onFailure { Log.w(TAG, "Could not open listen", it); info.rowReady.complete(0L) }
        }
    }

    /**
     * How far this play got, written to its open row: a death then loses at most a minute. An
     * accumulator, not a snapshot against the play's start: only the forward distance since the
     * last checkpoint (or the last seek) is added, so rewinding to relisten to an earlier part
     * cannot erase progress already made.
     */
    private fun checkpointListen(info: StartInfo, positionMs: Long) {
        val rowId = info.rowId.takeIf { it > 0 } ?: return
        val playedMs = ListenProgress.accumulate(info.accumulatedPlayedMs, info.lastCheckpointPositionMs, positionMs)
        info.accumulatedPlayedMs = playedMs
        info.lastCheckpointPositionMs = positionMs
        database.query {
            runCatching { checkpoint(rowId, playedMs, positionMs) }
                .onFailure { Log.w(TAG, "Could not checkpoint listen", it) }
        }
    }

    /**
     * A podcast episode's place, from the player now (Unreleased.PODCASTS): at each minute's checkpoint and at every
     * pause, so its end, where the player stops, is written too. Only for a play that sounded ([StartInfo.opened]); the
     * play's start is what a mark made during it is weighed against (EpisodeProgress.playWrites). Main thread.
     */
    private fun keepEpisodePlace(mediaId: String, info: StartInfo?, positionMs: Long) {
        if (info == null || !info.opened) return
        val item = activePlayer.currentMediaItem?.takeIf { it.mediaId == mediaId } ?: return
        if (!episode(mediaId, item.metadata)) return
        val length = activePlayer.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
        episodes.heard(mediaId, Episodes.showOf(item.metadata), positionMs, length, activePlayer.playbackState == Player.STATE_ENDED, info.startedAt)
    }

    /**
     * Mark as played or unplayed (Unreleased.PODCASTS), from the menus by way of the player connection, as a like comes
     * here: the place in memory and the play's writes after it are this service's (Episodes).
     */
    fun markEpisode(id: String, showId: String?, played: Boolean) {
        if (!Unreleased.PODCASTS) return
        episodes.mark(id, showId, played)
    }

    /**
     * Rows left open by a death are closed as stopped, from their last checkpoint, at the next
     * start. The length comes from the song table, so the ratio and the counted flag mean the same
     * as on a row the player closed itself.
     */
    private fun closeOrphanedListens() {
        val threshold = (dataStore.get(minPlaybackDurKey, 30).toFloat() / 100).coerceIn(0.01f, 0.99f)
        database.query {
            runCatching {
                openListens().forEach { open ->
                    val durationMs = songDurationSec(open.songId)?.takeIf { it > 0 }?.times(1000L) ?: -1L
                    val ratio = if (durationMs > 0) open.playedMs.toFloat() / durationMs else -1f
                    update(open.copy(
                        endReason = EndReason.STOPPED, endedAt = open.startedAt + open.playedMs,
                        durationMs = durationMs, ratio = ratio, counted = ratio >= threshold,
                    ))
                }
            }.onFailure { Log.w(TAG, "Could not close orphaned listens", it) }
        }
    }

    private fun noteSignal(mediaId: String, kind: Int, positionMs: Long = -1L, value: Float = 0f) {
        // Nothing an episode does teaches the engine (Unreleased.PODCASTS).
        if (Unreleased.PODCASTS && episode(mediaId)) return
        if (dataStore.get(PauseListenHistoryKey, false) || currentStart(mediaId)?.roomOff == true) return
        val now = System.currentTimeMillis()
        val listenId = currentStart(mediaId)?.rowId?.takeIf { it > 0 }
        database.query {
            runCatching { insertSignal(ListenSignal(listenId = listenId, songId = mediaId, kind = kind, positionMs = positionMs, value = value, at = now)) }
                .onFailure { Log.w(TAG, "Could not record signal", it) }
        }
    }

    private val volumeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != android.media.AudioManager.STREAM_MUSIC) return
            if (!activePlayer.isPlaying || isCasting) return
            val now = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
            val before = intent.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1)
            if (now < 0 || before < 0 || now == before) return
            val id = activePlayer.currentMediaItem?.mediaId ?: return
            noteSignal(id, if (now > before) SignalKind.VOLUME_UP else SignalKind.VOLUME_DOWN, activePlayer.currentPosition, (now - before).toFloat())
        }
    }

    private fun registerVolumeReceiver() {
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                this, volumeReceiver, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            volumeReceiverRegistered = true
        }.onFailure { Log.w(TAG, "Could not listen for volume changes", it) }
    }

    /**
     * Where the song that just ended was when it ended, and seeks inside the same song. Back is
     * "hear that again"; forward past a part is a mild no.
     */
    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        super.onPositionDiscontinuity(oldPosition, newPosition, reason)
        if (isCasting) { castDiscontinuity(oldPosition, newPosition, reason); return }
        val itemChanged = oldPosition.mediaItemIndex != newPosition.mediaItemIndex ||
            oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId ||
            reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
        if (itemChanged) {
            oldPosition.mediaItem?.mediaId?.let { id ->
                lastKnownPosition[id] = oldPosition.positionMs
                // Before the transition hands the play over: it is still this song's.
                currentStart(id)?.takeIf { it.opened }?.let { info ->
                    lastKnownHeard[id] = info.startPositionMs +
                        ListenProgress.accumulate(info.accumulatedPlayedMs, info.lastCheckpointPositionMs, oldPosition.positionMs)
                }
            }
            return
        }
        if (reason != Player.DISCONTINUITY_REASON_SEEK) return
        val id = newPosition.mediaItem?.mediaId ?: return
        ReportTrail.thisRun.seeked(newPosition.positionMs)
        // Credit what was played since the last checkpoint, up to where the seek left from, then
        // measure from where it landed. The jump is not played time. A play not yet started
        // credits nothing; openListen sets its reference point.
        currentStart(id)?.let {
            it.accumulatedPlayedMs = ListenProgress.creditBeforeSeek(it.opened, it.accumulatedPlayedMs, it.lastCheckpointPositionMs, oldPosition.positionMs)
            it.lastCheckpointPositionMs = newPosition.positionMs
        }
        val delta = newPosition.positionMs - oldPosition.positionMs
        // The app putting a song back where it was (slideIn), not the listener seeking in it.
        if (quietSeek) {
            quietSeek = false
            return
        }
        if (kotlin.math.abs(delta) < 3_000) return
        noteSignal(id, if (delta < 0) SignalKind.SEEK_BACK else SignalKind.SEEK_FORWARD, newPosition.positionMs, delta / 1000f)
    }

    /**
     * Writes the complete record of a stop, whatever fraction was heard, for a play [closed] has
     * already taken out of the book with how it ended (see [PlayBook.close]): [heardMs] heard, as
     * PlayBook.heardMs holds media3's time to it, and ended at [endedAt] (PlayBook.endedAt).
     */
    private suspend fun logListen(
        mediaId: String,
        closed: PlayBook.Closed<StartInfo>,
        playbackStats: PlaybackStats,
        heardMs: Long,
        endedAt: Long,
        durationSec: Int,
        ratio: Float,
        counted: Boolean,
    ): Long {
        val info = closed.play
        val endReason = closed.endReason
        // Zero is "never opened", not a time: the start info exists before its listen is opened,
        // and one that closed without opening wrote its whole row dated 1970 (one in a real
        // library, a radio play on 19 Sep). The fallback covers it the same as a missing info.
        val startedAt = info?.startedAt?.takeIf { it > 0L }
            ?: (endedAt - heardMs - playbackStats.totalPausedTimeMs)
        val offsetMin = java.util.TimeZone.getDefault().getOffset(endedAt) / 60_000
        val durationMs = if (durationSec > 0) durationSec * 1000L else -1L
        val endPosition = lastKnownPosition.remove(mediaId) ?: if (endReason == EndReason.ENDED) durationMs else -1L
        // The row was opened when the song started; this closes it. Only a missing open row (the
        // insert failed) falls through to writing a whole row now.
        val openId = info?.takeIf { it.opened }?.let { kotlinx.coroutines.withTimeoutOrNull(2_000) { it.rowReady.await() } } ?: 0L
        if (openId > 0L) {
            database.transaction {
                runCatching {
                    val open = openListens().firstOrNull { it.id == openId } ?: return@transaction
                    update(open.copy(
                        endedAt = endedAt, playedMs = heardMs, durationMs = durationMs,
                        ratio = ratio, endReason = endReason, counted = counted, endPositionMs = endPosition,
                    ))
                }.onFailure { Log.w(TAG, "Could not close listen", it) }
            }
            return openId
        }
        val written = kotlinx.coroutines.CompletableDeferred<Long>()
        database.transaction {
            // A session is a run of listening with no gap over 30 minutes, measured from the end of
            // one play to the start of the next. The same boundary Flow and the ACT-R relistening
            // work use; Spotify's own is 20. Caught, because this runs on Room's executor where an
            // exception is fatal to the process, and a lost data point is the correct failure.
            runCatching {
            val last = lastListen()
            val sessionId = if (last == null || startedAt - last.endedAt > SESSION_GAP_MS) startedAt else last.sessionId
            val rowId = insert(
                Listen(
                    songId = mediaId,
                    startedAt = startedAt,
                    endedAt = endedAt,
                    tzOffsetMin = offsetMin,
                    playedMs = heardMs,
                    durationMs = if (durationSec > 0) durationSec * 1000L else -1L,
                    ratio = ratio,
                    endReason = endReason,
                    origin = info?.origin ?: PlayOrigin.UNKNOWN.code,
                    originSlot = info?.originSlot ?: -1,
                    queueId = info?.queueId ?: 0L,
                    autoplayDepth = info?.autoplayDepth ?: 0,
                    sessionId = sessionId,
                    counted = counted,
                    learn = info?.learn ?: true,
                    // As read when the play opened, or now for a play that never did (0.13.5's recorder).
                    output = info?.takeIf { it.opened }?.output ?: OutputKind.of(SoundRoute.type(this@MusicService), inCar, false),
                )
            )
            written.complete(rowId)
            }.onFailure { Log.w(TAG, "Could not log listen", it); written.complete(0L) }
        }
        return kotlinx.coroutines.withTimeoutOrNull(2_000) { written.await() } ?: 0L
    }

    override fun onPlaybackStatsReady(eventTime: AnalyticsListener.EventTime, playbackStats: PlaybackStats) {
        // media3's second report of one play (DoubleReports) goes no further: here, in the order its sessions finish,
        // before it can take another play of the song out of the book. It wrote a second row of one listen, counted.
        val reported = runCatching { eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem.mediaId }.getOrNull()
        if (reported != null && doubleReports.repeats(reported, playbackStats.totalPlayTimeMs, SystemClock.elapsedRealtime())) {
            Log.w(TAG, "Playback stats: media3 reported one play twice (${playbackStats.totalPlayTimeMs} ms), the second is left out")
            return
        }
        offloadScope.launch {
            val mediaItem = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem
            // A podcast episode (Unreleased.PODCASTS): where it was left, or played, and nothing else. Its play leaves the
            // book as one under paused history does, before the listen, the rest of a skip, the play count, the event,
            // the scrobble and YouTube's history: Stats, History, the Recap and the engine never see an episode.
            if (Unreleased.PODCASTS && episode(mediaItem.mediaId, mediaItem.metadata)) {
                val sounded = playbackStats.totalPlayTimeMs > 0L
                if (!sounded) {
                    plays.takeUnplayed(mediaItem.mediaId)?.let { lastKnownPosition.remove(mediaItem.mediaId) }
                    return@launch
                }
                val play = plays.takeOldest(mediaItem.mediaId)
                val leftAt = lastKnownPosition.remove(mediaItem.mediaId)
                val ended = playbackStats.endedCount > 0
                if (play != null && play.opened && (leftAt != null || ended)) {
                    // Its length as its row has it (recoverSong wrote it), as a song's play reads it below: an episode left
                    // in its first minute, before any checkpoint, still gets its bar.
                    val lengthSec = mediaItem.metadata?.duration?.takeIf { it > 0 }
                        ?: database.song(mediaItem.mediaId).first()?.song?.duration?.takeIf { it > 0 }
                    episodes.heard(mediaItem.mediaId, Episodes.showOf(mediaItem.metadata), leftAt ?: 0L, (lengthSec ?: 0) * 1000L, ended, play.startedAt)
                }
                return@launch
            }
            var minPlaybackDur = (dataStore.get(minPlaybackDurKey, 30).toFloat() / 100)
            // ensure within bounds
            if (minPlaybackDur >= 1f) {
                minPlaybackDur = 0.99f // Ehhh 99 is good enough to avoid any rounding errors
            } else if (minPlaybackDur < 0.01f) {
                minPlaybackDur = 0.01f // Still want "spam skipping" to not count as plays
            }

            // A song tapped in search results reaches the player with duration -1, because the
            // Songs rows of a search response carry no length. Dividing by -1 made the ratio
            // negative, so a song played to the end was never counted, never got an event, and
            // never reached YouTube's history. recoverSong has already written the real length to
            // the database by the time playback ends, so ask there before giving up.
            val durationSec = mediaItem.metadata?.duration?.takeIf { it > 0 }
                ?: database.song(mediaItem.mediaId).first()?.song?.duration?.takeIf { it > 0 }
                ?: -1
            val playRatio =
                if (durationSec > 0) playbackStats.totalPlayTimeMs.toFloat() / (durationSec * 1000) else -1f
            Log.d(TAG, "Playback ratio: $playRatio Min threshold: $minPlaybackDur (duration ${durationSec}s)")
            // Keep rooms in my history off: a play in a room is kept nowhere, as under Pause listen history. Media3 reports a
            // play twice now and then (17 Dec 2026, in three walks of three): the second report finds no play left in the
            // book and is judged by the room as it is now, or it wrote a whole row, and counted, a scrobble.
            val roomOff = plays.oldest(mediaItem.mediaId)?.roomOff ?: (together.value != null && !countRoomPlays)
            val historyPaused = dataStore.get(PauseListenHistoryKey, false) || roomOff
            // What is written of the play: media3's time and now, until the play it closes is known below (PlayBook.heardMs).
            var heardMs = playbackStats.totalPlayTimeMs
            var endedAt = System.currentTimeMillis()
            var heardRatio = playRatio
            var counted = playRatio >= minPlaybackDur
            var listenId = 0L
            // How this play ended, once its row is written: its own, never another play's.
            var endReason: Int? = null
            // Whether it teaches: not a play of a queue told not to, nor of someone else's song in a listening room.
            var learned = true
            // Someone else's song in a listening room: not for YouTube's history (ListenReporting.pingsYouTubeHistory).
            var someoneElses = false
            // The complete record, under the same privacy switch as the counted play. Every song
            // that actually sounded goes in, however briefly: a second of something before
            // skipping it is still a fact about what was played, and the row carries `counted` so
            // the engine and the play count can tell a glance from a listen. Only a song that
            // never produced any audio at all is left out, because that is the player settling
            // rather than anything the user did.
            if (playbackStats.totalPlayTimeMs <= 0L) {
                // A play that never sounded, which has no row, or a session Media3 opened for an
                // item it only loaded ahead, which is no play at all: see PlayBook.takeUnplayed.
                plays.takeUnplayed(mediaItem.mediaId)?.let { lastKnownPosition.remove(mediaItem.mediaId) }
            } else if (historyPaused) {
                plays.takeOldest(mediaItem.mediaId)
                lastKnownPosition.remove(mediaItem.mediaId)
            } else {
                val closed = runCatching { plays.close(mediaItem.mediaId, endedByPlayer = playbackStats.endedCount > 0) { delay(300) } }
                    .onFailure { Log.w(TAG, "Could not log listen", it) }.getOrNull() ?: return@launch
                // No play of the song left in the book: every play that sounds has one, and its own stats have closed
                // it, so this is media3 reporting a play again under another of its sessions (DoubleReports). That play's
                // row is written; nothing is for this report, nor counted, nor sent to Last.fm, ListenBrainz or YouTube's
                // history. It wrote a whole row of its own before, counted (17 Dec 2026).
                val play = closed.play ?: run {
                    Log.w(TAG, "Playback stats: no play of the song left to close (${playbackStats.totalPlayTimeMs} ms), media3's report of one already closed is left out")
                    return@launch
                }
                // media3's time held to how long this play was in progress, and its end at the change that left it: a
                // session left open went on counting the next song, and closed 40 to 48 s late (PlayBook.heardMs).
                val now = SystemClock.elapsedRealtime()
                heardMs = PlayBook.heardMs(playbackStats.totalPlayTimeMs, play.soundedAt, play.leftAt, now)
                endedAt = PlayBook.endedAt(System.currentTimeMillis(), now, play.leftAt)
                if (heardMs != playbackStats.totalPlayTimeMs) {
                    heardRatio = if (durationSec > 0) heardMs.toFloat() / (durationSec * 1000) else -1f
                    counted = heardRatio >= minPlaybackDur
                    Log.w(TAG, "Playback stats: media3 counted ${playbackStats.totalPlayTimeMs} ms for a play in progress $heardMs ms, ratio $heardRatio written")
                }
                endReason = closed.endReason
                learned = closed.play?.learn ?: true
                someoneElses = closed.play?.someoneElses ?: false
                listenId = runCatching {
                    logListen(mediaItem.mediaId, closed, playbackStats, heardMs, endedAt, durationSec, heardRatio, counted)
                }.onFailure { Log.w(TAG, "Could not log listen", it) }.getOrDefault(0L)
            }
            // Rest songs I skip: a skip before the middle of a liked or often-played song rests it
            // from the engine row for a week, so a mood does not become a verdict.
            if (!historyPaused && heardRatio in 0f..0.5f && heardMs >= 30_000 &&
                endReason == EndReason.SKIPPED && learned && dataStore.get(RestSongsISkipKey, false)
            ) {
                val title = mediaItem.metadata?.title ?: mediaItem.mediaId
                database.query {
                    runCatching {
                        val liked = isLiked(mediaItem.mediaId)
                        if (liked != null && (liked || playCountOf(mediaItem.mediaId) >= 3) && exclusion(1, mediaItem.mediaId) == null) {
                            val at = System.currentTimeMillis()
                            insertExclusion(RecommendationExclusion(kind = 1, targetId = mediaItem.mediaId, label = title, reason = 3, createdAt = at, expiresAt = at + 7L * 86_400_000))
                        }
                    }.onFailure { Log.w(TAG, "Could not rest a skipped song", it) }
                }
            }
            // A counted play: the play count, the event Most played and the other play lists read,
            // YouTube's history and Last.fm. History lists the listen written above once it has
            // been heard for two seconds (HistoryRule), so it needs nothing from here.
            if (counted && !historyPaused) {
                // One transaction: History lists an event no listen points at yet from the event
                // itself, so between two separate writes the play was listed twice.
                database.transaction {
                    incrementPlayCount(mediaItem.mediaId)
                    try {
                        val eventId = insert(
                            Event(
                                songId = mediaItem.mediaId,
                                // When the play ended, as its listen says: a late report is not when (PlayBook.endedAt).
                                timestamp = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(endedAt), java.time.ZoneId.systemDefault()),
                                playTime = heardMs
                            )
                        )
                        // The listen and the legacy event are one play; the link keeps the
                        // backfill of old events from ever writing this one a second time.
                        if (listenId > 0L && eventId > 0L) setListenSource(listenId, eventId)
                    } catch (_: SQLException) {
                    }
                }

                // Last.fm, on the same condition the app uses for its own play count, and with
                // Last.fm's own rule applied inside the scrobbler on top. Fired after the local
                // write so a network stall can never delay the thing the user can actually see.
                // Not on the service scope: the song playing when the service goes is reported
                // here only after onDestroy has cancelled that.
                mediaItem.metadata?.let { meta ->
                    lastingScope.launch {
                        scrobbler.scrobble(
                            metadata = meta,
                            playedMs = heardMs,
                            // When it STARTED, which is what Last.fm orders history by. Using the
                            // finish time would shift every entry by the length of the song. From
                            // when the play ended, not when its stats came (PlayBook.endedAt).
                            startedAtSeconds = (endedAt - heardMs) / 1000,
                            // The recovered length, not the metadata's: a song started from
                            // search results still says -1 there, and never scrobbled.
                            durationSeconds = durationSec,
                        )
                    }
                }

                // TODO: support playlist id
                // Throttle names history pings as work to drop while blocked, and this one costs a
                // whole extra /player per finished song. Nobody asked for it and nobody sees it fail.
                val loggedIn = isUserLoggedIn()
                val ytHist = ListenReporting.pingsYouTubeHistory(
                    isLocal = mediaItem.metadata?.isLocal == true,
                    loggedIn = loggedIn,
                    remoteHistoryPaused = dataStore.get(PauseRemoteListenHistoryKey, false),
                    throttled = Throttle.isBlocked,
                    someoneElses = someoneElses,
                )
                Log.d(TAG, "Trying to register remote history: $ytHist")
                if (ytHist) {
                    // These stats arrive as the next song starts. Its own /player, n step, check
                    // and first bytes go first: the account's request below looks up the signature
                    // timestamp under the lock that song's n step waits on, makes a po token and
                    // asks /player, and the ping follows. See afterSongStarts.
                    afterSongStarts()
                    // The account's request first, for an address issued to the channel that is
                    // signed in, and the visitor's, the only one there used to be, when that gives
                    // none or has not answered in time.
                    val requests = ListenReporting.addressRequests(loggedIn = loggedIn, authMode = YTPlayerUtils.authMode)
                    var accountAnswer: YTPlayerUtils.AccountAnswer? = null
                    val found = ListenReporting.firstAddress(requests) { from ->
                        when (from) {
                            // By the id the song was played from: its own is gone when it has a
                            // stand-in, and YouTube gives no address for an id it does not serve.
                            AddressFrom.ACCOUNT ->
                                YTPlayerUtils.playerResponseAsAccount(StandInMemory.idFor(mediaItem.mediaId)).also { accountAnswer = it }.address
                            AddressFrom.VISITOR ->
                                YTPlayerUtils.addressIn(YTPlayerUtils.playerResponseForMetadata(StandInMemory.idFor(mediaItem.mediaId), null))
                        }
                    }
                    val playbackUrl = found?.second
                    // Whose request the address came from, said only when the account was asked.
                    val addressFrom = found?.first?.takeIf { AddressFrom.ACCOUNT in requests }
                    accountAnswer?.let { asked ->
                        val failure = asked.answer?.exceptionOrNull()
                        val line = ListenReporting.addressSourceLine(
                            used = found?.first,
                            accountStatus = asked.answer?.getOrNull()?.playabilityStatus?.status,
                            accountFailure = failure,
                            httpStatus = (failure as? ResponseException)?.response?.status?.value,
                            without = asked.without,
                            outOfTimeAt = asked.outOfTimeAt,
                        )
                        Log.d(TAG, line)
                        // Which Premium streams the account was offered (PremiumFormats), from the
                        // answer in hand: no request of its own. It lands in Report a problem's log.
                        asked.answer?.getOrNull()?.let { Log.i(TAG, PremiumFormats.offeredLine(it.streamingData?.adaptiveFormats)) }
                    }
                    // Never the address itself, nor a failure's own words, which can quote it: its
                    // parameters name the video, the session and the player.
                    Log.d(TAG, "Got playback url: ${ListenReporting.trackingAddressForLog(playbackUrl)}")
                    playbackUrl?.let {
                        YouTube.registerPlayback(null, playbackUrl)
                            .onSuccess { status ->
                                val line = ListenReporting.historyAnswerLine(status, addressFrom)
                                if (ListenReporting.historyReportTaken(status)) Log.d(TAG, line) else Log.w(TAG, line)
                            }
                            .onFailure { Log.w(TAG, ListenReporting.historyFailureLine(it)) }
                    }
                }
            }
        }
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        // Only repeat-one says something about this song; all and off say something about the queue.
        val kind = when {
            repeatMode == Player.REPEAT_MODE_ONE -> SignalKind.REPEAT_ONE_ON
            lastRepeatMode == Player.REPEAT_MODE_ONE -> SignalKind.REPEAT_ONE_OFF
            else -> null
        }
        lastRepeatMode = repeatMode
        updateNotification()
        // In a listening room that follows someone, the repeat mode is the room's: neither this
        // listener's choice to learn from nor their setting to keep.
        if (together.value?.following == true) return
        if (kind != null && !isCasting) activePlayer.currentMediaItem?.mediaId?.let { id -> noteSignal(id, kind, activePlayer.currentPosition) }
        offloadScope.launch {
            runCatching {
                dataStore.edit { settings ->
                    settings[RepeatModeKey] = repeatMode
                }
            }.onFailure { Log.w(TAG, "Could not keep the repeat mode", it) }
        }
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        // The widget's shuffle button lights with the player's.
        updateWidget()
        val q = queueBoard.getCurrentQueue()
        exoPlayer.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(exoPlayer.mediaItemCount))
        if (q == null || q.shuffled == shuffleModeEnabled) {
            // The button reads the player's flag, so it has to be redrawn even when the queue has
            // nothing to change, or it shows the old state after a resume sets the flag.
            updateNotification()
            return
        }
        triggerShuffle()
    }


    /**
     * A media button started this service with nothing running, and nothing has been decided yet ([MediaButtonStart]).
     * Written on the main thread and read by the side look from its own ([mediaButtonSideLook]), as is the next.
     */
    @Volatile
    private var mediaButtonPending = false

    /** The plain notification is up, holding the foreground for a media button's start. */
    @Volatile
    private var holdingForMediaButton = false

    /** The uptime Android's time for the start owed began at, when known: for the steps of Report a problem. */
    private var mediaButtonOrigin: Long? = null

    /** How much of Android's time for the start owed has gone, when known. */
    private fun owedFor(): Long? = mediaButtonOrigin?.let { SystemClock.uptimeMillis() - it }

    /** When the app's process started and when this service was created, in uptime ([MediaButtonStart.sinceStart]). */
    private var processStartedAt = 0L
    private var createdAt = 0L

    /** No start has reached the service yet: the first may be the one it was created for. */
    private var firstStart = true

    /**
     * This service's own media3 has asked for the foreground ([onUpdateNotification]): a start with nothing in it may
     * then be its own ([settleStartSelf]).
     */
    private var foregroundAsked = false

    /**
     * This service was made for a start the one before it sent as it stopped, and stops again at once
     * ([settleStartSelf]): it plays nothing and may not have read the saved queues by its end, so it leaves the widget
     * as the service before it left it ([onDestroy]).
     */
    private var madeForStrayStart = false

    private val mediaButtonHandler = Handler(Looper.getMainLooper())

    /**
     * The side look's thread ([mediaButtonSideLook]), started by the first media button start that needs one and ended
     * with the service: a thread of its own, so the look is taken when the main thread is held.
     */
    private val sideLookThread = lazy { HandlerThread("MediaButtonSideLook", android.os.Process.THREAD_PRIORITY_FOREGROUND).apply { start() } }
    private val sideLookHandler by lazy { Handler(sideLookThread.value.looper) }

    /** A resumption media3 asked for is being read (MediaLibrarySessionCallback). */
    @Volatile
    var resumptionRunning = false

    /**
     * Started by a media button with nothing in the player (issue #98). Android then waits for
     * startForeground: 5 or 10 s before Android 12, so the plain notification goes up at once, and
     * media3's own replaces it as the song loads. From Android 12 media3 may come into the
     * foreground from the background only while Android is still waiting for this start: held at
     * once, the foreground was gone again by the time the queue was in (media3 takes the plain
     * notification away for an empty player), and media3 could not come back (Pixel 5, a
     * resumption held 40 s, 7 Nov 2026). So there it is held only by [mediaButtonGuard], before
     * Android's time is up (10 s on Android 12, 30 s from 13: [MediaButtonStart.limitMs]), or
     * given and left at once when there is nothing to play.
     *
     * With a song in the player media3 plays and shows at once, so nothing is held: the guard
     * alone looks again, after a play press, in case the song did not start (from Android 8:
     * [MediaButtonStart.looksAgain]).
     *
     * Whatever the Android and the player, a start that reaches the service with under 2 s of
     * Android's time left is held at once, since the guard's look could come too late
     * ([MediaButtonStart.tooLateToWait], his call of 21 Nov 2026: a stop beats a crash).
     *
     * Every look runs on the main thread, so the guard's is taken once more from a thread of its
     * own, 2 s before Android's limit, for a main thread held past it ([mediaButtonSideLook], #414).
     *
     * [handedAt] is when the app handed Android this start, if it did (MediaButtonStart.markHanded):
     * Android's time runs from there, not from the process's start.
     */
    private fun holdForegroundForMediaButton(key: Int?, handedAt: Long?, atOnce: Boolean = false) {
        // Already seen to.
        if (mediaButtonPending || foregroundNow()) return
        val hasSong = ::player.isInitialized && player.mediaItemCount > 0
        // A song in the player, which media3 plays and shows at once: looked at again only after a play press.
        if (!MediaButtonStart.looksAgain(hasSong, key, Build.VERSION.SDK_INT)) return
        if (FaultInjection.resumeFault(this)?.noHold == true) {
            Log.w(TAG, "Started by a media button: left to media3 alone (fault injection)")
            return
        }
        mediaButtonPending = true
        // Nothing holds the foreground now, whatever an earlier press left here.
        holdingForMediaButton = false
        mediaButtonHandler.removeCallbacks(mediaButtonLetGo)
        mediaButtonHandler.removeCallbacks(mediaButtonEarlyLook)
        sideLookHandler.removeCallbacks(mediaButtonSideLook)
        val sinceStart = MediaButtonStart.sinceStart(handedAt, firstStart, processStartedAt, createdAt, SystemClock.uptimeMillis())
        if (MediaButtonStart.tooLateToWait(Build.VERSION.SDK_INT, sinceStart)) {
            Log.i(TAG, "Media button start: ${sinceStart}ms of Android's ${MediaButtonStart.limitMs(Build.VERSION.SDK_INT)}ms already gone, so the foreground is held at once")
        }
        // [atOnce]: the wake-up's alarm. Android 17 refuses the sound to an app in the background whose service is not in the
        // foreground yet (AudioHardening, level partial). A press on a headset is let through, an alarm is not: the song
        // was restored and paused again 0.4 s after the alarm (emulator, 14 Dec 2026). From target 37 it takes more: the
        // alarm's own sound (USAGE_ALARM), which the alarm permission allows.
        val held = (atOnce || MediaButtonStart.holdsAtOnce(Build.VERSION.SDK_INT, hasSong, sinceStart)) && holdForeground()
        mediaButtonOrigin = sinceStart?.let { SystemClock.uptimeMillis() - it }
        ReportTrail.thisRun.startedFromOutside(ReportTrail.Outside.MEDIA_BUTTON, sinceStart)
        mediaButtonHandler.postDelayed(mediaButtonGuard, MediaButtonStart.guardDelayMs(Build.VERSION.SDK_INT, held, sinceStart))
        // A press that plays nothing is met as soon as that is known: Android may stop the service before the guard looks.
        if (!held) mediaButtonHandler.postDelayed(mediaButtonEarlyLook, MediaButtonStart.EARLY_LOOK_MS)
        // And the guard's look once more, off the main thread, in case that thread is held past it (#414).
        if (!held) sideLookHandler.postDelayed(mediaButtonSideLook, MediaButtonStart.sideLookDelayMs(Build.VERSION.SDK_INT, sinceStart))
    }

    /**
     * A second after a play press Android waits on, and every second while what it asked for is on its way into the
     * player: a press that plays nothing is met at once ([MediaButtonStart.earlyLook], [meetPressThatPlaysNothing]).
     * The guard still looks at its time, at whatever this leaves.
     */
    private val mediaButtonEarlyLook = object : Runnable {
        override fun run() {
            if (!mediaButtonPending || destroyed || holdingForMediaButton || !::player.isInitialized) return
            val onItsWay = resumptionRunning || player.mediaItemCount == 0 || widgetSongOwed != null
            when (MediaButtonStart.earlyLook(foregroundNow(), onItsWay, player.playWhenReady, player.playbackState)) {
                MediaButtonStart.EarlyLook.MEDIA3 -> Unit
                MediaButtonStart.EarlyLook.AGAIN -> mediaButtonHandler.postDelayed(this, MediaButtonStart.EARLY_LOOK_MS)
                MediaButtonStart.EarlyLook.MEET -> meetPressThatPlaysNothing()
            }
        }
    }

    /**
     * The guard's look ([mediaButtonGuard]) once more, from a thread of its own, 2 s before Android's limit
     * ([MediaButtonStart.sideLookDelayMs]). With the main thread free the start is settled by then, and this does
     * nothing. With the main thread held past the guard's look, nothing else could meet the start in time (#414: held
     * from the saved queue's arrival until past Android's 30 s, on a Xiaomi with Android 16), so the plain notification
     * goes up here as the guard puts it up, under media3's id, and the guard carries on from it once the main thread
     * runs again: media3's own notification replaces it for a song that plays, and it goes, with the service, when
     * there is nothing to play. Read here: only what the main thread writes as it settles the start, and Android's own
     * record of the service. The music is the main thread's alone.
     */
    private val mediaButtonSideLook = Runnable {
        if (!mediaButtonPending || destroyed || holdingForMediaButton || foregroundNow()) return@Runnable
        Log.w(TAG, "Media button start: the main thread has not looked ${owedFor()?.let { "by ${it}ms of Android's ${MediaButtonStart.limitMs(Build.VERSION.SDK_INT)}ms" } ?: "in time"}, so the plain notification goes up from another thread")
        if (holdForeground()) ReportTrail.thisRun.owedStart(ReportTrail.Owed.MAIN_THREAD_LATE, owedFor())
    }

    /**
     * A play press that plays nothing (a queue at its end that the press paused, a song whose sound Android refused):
     * what Android waits for is met now and let go at once, so a stop that comes after, Android's own for an idle app
     * included, is an ordinary stop. The plain notification takes the foreground under an id of its own and leaves it
     * at once, as after a restart ([settleAfterRestart]): the player's notification, if one shows, stays as media3 left
     * it. That one took the foreground itself until 4 Dec 2026, posted again as Android handed it back
     * (activeNotifications), which is Android's copy with whatever the phone's system put in it and not a notification
     * the app built: every startForeground now gets one the app made, on a channel made just before (#350).
     */
    private fun meetPressThatPlaysNothing() {
        mediaButtonPending = false
        widgetSongOwed = null
        mediaButtonHandler.removeCallbacks(mediaButtonGuard)
        ReportTrail.thisRun.owedStart(ReportTrail.Owed.NOTHING_PLAYS, owedFor())
        try {
            ServiceCompat.startForeground(
                this,
                RESTART_NOTIFICATION_ID,
                MediaButtonStart.placeholder(this, CHANNEL_ID),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            Log.i(TAG, "Media button start: the press plays nothing, so the plain notification took the foreground for an instant and let it go")
        } catch (e: Exception) {
            // Asking is enough: Android drops its demand before it decides whether to refuse (settleAfterRestart).
            Log.i(TAG, "Media button start: the press plays nothing; the foreground asked for and refused (${e.javaClass.simpleName}), which meets its demand all the same")
        }
        holdingForMediaButton = false
    }

    /**
     * The service is about to stop while a media button's start may still be owed: Android closes
     * the app at once when a service it waits on stops before startForeground
     * (ActiveServices.bringDownServiceLocked), so the demand is met first. The app swiped away in
     * the seconds after a play press whose song had not started yet was such a stop.
     */
    private fun meetMediaButtonStartBeforeStop() {
        if (!mediaButtonPending) return
        ReportTrail.thisRun.owedStart(ReportTrail.Owed.MET_BEFORE_STOP, owedFor())
        mediaButtonPending = false
        widgetSongOwed = null
        mediaButtonHandler.removeCallbacks(mediaButtonGuard)
        if (holdingForMediaButton || foregroundNow()) return
        if (holdForeground()) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        holdingForMediaButton = false
    }

    /**
     * Android brought the service back by itself, with no intent, after the app's process died.
     * If it died while Android still waited for the notification of a media button's start,
     * Android waits again, on the new process, which knows nothing of the press and has nothing
     * coming that media3 would show: the app was closed a second time, with no caller in its
     * trace (issue #137). So what may be owed is met at once and taken away, under an id of its
     * own, which leaves a notification the old process left behind alone. From Android 12 the
     * call may be refused from the background, owed or not: Android drops its demand before it
     * decides (ActiveServices.setServiceForegroundInnerLocked), so asking is enough.
     */
    private fun settleAfterRestart() {
        if (mediaButtonPending || foregroundNow()) return
        if (FaultInjection.resumeFault(this)?.noHold == true) {
            Log.w(TAG, "Brought back by Android with no intent: left alone (fault injection)")
            return
        }
        ReportTrail.thisRun.startedFromOutside(ReportTrail.Outside.RESTART, SystemClock.uptimeMillis() - processStartedAt)
        try {
            ServiceCompat.startForeground(
                this,
                RESTART_NOTIFICATION_ID,
                MediaButtonStart.placeholder(this, CHANNEL_ID),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            Log.i(TAG, "Brought back by Android with no intent: in the foreground for an instant, which meets its demand if it had one")
        } catch (e: Exception) {
            // Asking is enough: Android drops its demand before it decides whether to refuse.
            Log.i(TAG, "Brought back by Android with no intent: the foreground asked for and refused (${e.javaClass.simpleName}), which meets its demand all the same")
        }
    }

    /**
     * A start with nothing in it ([MediaButtonStart.isStartSelf]) that finds the service out of the foreground. media3
     * sends it to its own service and calls startForeground in the same breath, which meets what Android waits for,
     * unless the service that sent it had already stopped: Android then makes a new service for the start and waits on
     * that one, and the old one's startForeground goes nowhere (ActiveServices.findServiceLocked wants the same
     * service). The app swiped away is such a stop: onTaskRemoved pauses and stops the service, and a notification
     * update that comes before media3's own controller has heard of the pause still asks for the foreground. Nothing
     * plays in the new service, so Android closed the app 30 s later, with no caller in its trace (issue #345; media3
     * 1.10.0 settles the same start: "Handle start intent from previous service instance").
     *
     * What may be owed is met at once and taken away, as after a restart ([settleAfterRestart], under the same id), and
     * a service made for that start alone, its own media3 never having asked for anything, stops again. Its stop names
     * this start, so a start that came after it keeps the service.
     */
    private fun settleStartSelf(startId: Int) {
        // media3's own start, met in the same call, or a press already being seen to.
        if (mediaButtonPending || foregroundNow()) return
        if (FaultInjection.resumeFault(this)?.noHold == true) {
            Log.w(TAG, "A start with nothing in it, out of the foreground: left alone (fault injection)")
            return
        }
        val strayed = firstStart && !foregroundAsked
        if (strayed) ReportTrail.thisRun.startedFromOutside(ReportTrail.Outside.AFTER_STOP, null)
        try {
            ServiceCompat.startForeground(
                this,
                RESTART_NOTIFICATION_ID,
                MediaButtonStart.placeholder(this, CHANNEL_ID),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            Log.i(TAG, "A start with nothing in it, out of the foreground: in the foreground for an instant, which meets its demand if it had one")
        } catch (e: Exception) {
            // Asking is enough: Android drops its demand before it decides whether to refuse.
            Log.i(TAG, "A start with nothing in it, out of the foreground: the foreground asked for and refused (${e.javaClass.simpleName}), which meets its demand all the same")
        }
        if (!strayed) return
        Log.i(TAG, "A start with nothing in it made this service, for the one before it that had stopped: it stops again (#345)")
        ReportTrail.thisRun.owedStart(ReportTrail.Owed.MET_BEFORE_STOP, null)
        madeForStrayStart = true
        stopSelf(startId)
    }

    /** The plain notification, under media3's notification id, in the foreground. */
    private fun holdForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            MediaButtonStart.placeholder(this, CHANNEL_ID),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        holdingForMediaButton = true
        Log.i(TAG, "Media button start: in the foreground with the plain notification")
        true
    } catch (e: Exception) {
        Log.w(TAG, "Could not hold the foreground for a media button start", e)
        false
    }

    /**
     * Whether the service is in the foreground now, media3's notification or the plain one, as
     * Android has it ([inForeground]). Before Android 8, or when Android's list cannot be read,
     * media3 says, of its own notification.
     */
    private fun foregroundNow(): Boolean = inForeground() ?: isPlaybackOngoing

    /** Before the end of Android's time for a media button's start: see [holdForegroundForMediaButton]. */
    private val mediaButtonGuard = object : Runnable {
        override fun run() {
            if (!mediaButtonPending || destroyed) return
            val hasSong = ::player.isInitialized && player.mediaItemCount > 0
            // For Report a problem's steps: media3's notification already up when the guard looks.
            if (!holdingForMediaButton && foregroundNow()) ReportTrail.thisRun.owedStart(ReportTrail.Owed.PLAYER_UP, owedFor())
            when {
                // media3's notification is up: nothing more to do.
                !holdingForMediaButton && foregroundNow() -> mediaButtonPending = false
                // The song is in and media3's notification on its way, or the song did not start:
                // Android's time is kept either way.
                hasSong -> {
                    mediaButtonPending = false
                    if (!holdingForMediaButton && !foregroundNow()) holdForeground()
                    val met = when {
                        holdingForMediaButton -> ReportTrail.Owed.HELD
                        foregroundNow() -> ReportTrail.Owed.PLAYER_UP
                        else -> ReportTrail.Owed.MISSED
                    }
                    ReportTrail.thisRun.owedStart(met, owedFor())
                    if (holdingForMediaButton) mediaButtonHandler.postDelayed(mediaButtonLetGo, MediaButtonStart.LET_GO_MS)
                }
                // Held since the press (before Android 12) while the queue is still being read.
                holdingForMediaButton && resumptionRunning -> mediaButtonHandler.postDelayed(this, 10_000)
                else -> giveUpMediaButtonStart("nothing to play in time")
            }
            // Seen to: a song the widget handed over for the start is in the player, or went to the app.
            if (!mediaButtonPending) widgetSongOwed = null
        }
    }

    /**
     * The plain notification does not outstay a song that never started: a minute after the guard
     * left it up, with media3 still not in the foreground itself and nothing playing, it goes and
     * the service leaves the foreground. media3 shows its own again at the next change.
     */
    private val mediaButtonLetGo = Runnable {
        if (destroyed || !holdingForMediaButton) return@Runnable
        holdingForMediaButton = false
        if (isPlaybackOngoing || activePlayer.isPlaying || !foregroundNow()) return@Runnable
        Log.i(TAG, "Media button start: the song did not start, so the plain notification goes")
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    /**
     * Nothing comes of a media button's start: no saved queue after all, it could not be read, or
     * it is not in yet near the end of Android's time. Android's demand for the foreground is met
     * and left at once, and the service stops; a player with a song keeps media3's notification
     * and the guard, which still looks at it.
     */
    private fun giveUpMediaButtonStart(why: String) {
        if (!mediaButtonPending || destroyed) return
        if (::player.isInitialized && player.mediaItemCount > 0) return
        // A song tapped on the widget that is not in the player by now goes to the app, as the tap always did: never
        // nothing. Android lets the app come up for a few seconds after a tap only, which this look is within on
        // Android 12 and 12L (6 s or so), and mostly not from Android 13, where it comes at 20 s.
        widgetSongOwed?.let { song ->
            widgetSongOwed = null
            Log.i(TAG, "A song tapped on the widget did not reach the player in time: the app opens on it")
            WidgetCommands.openOnSong(this, song)
        }
        mediaButtonPending = false
        mediaButtonHandler.removeCallbacks(mediaButtonGuard)
        Log.i(TAG, "Media button start: $why, so the service stops")
        ReportTrail.thisRun.owedStart(ReportTrail.Owed.GAVE_UP, owedFor())
        if (!holdingForMediaButton && !foregroundNow()) holdForeground()
        holdingForMediaButton = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** The resumption found nothing: [giveUpMediaButtonStart] after media3 has put that answer in the player. */
    fun letGoOfMediaButtonHoldSoon(why: String) {
        mediaButtonHandler.post { giveUpMediaButtonStart(why) }
    }

    /**
     * The song a tap on the widget handed over for the start Android waits on now, while it is on its way into the
     * player ([playWidgetSong]): a start given up before the song is in opens the app on it instead
     * ([giveUpMediaButtonStart]). Main thread.
     */
    private var widgetSongOwed: WidgetSong? = null

    /**
     * Whether a song tapped on the widget is the app's to play rather than this service's ([playWidgetSong]): on a
     * phone that follows a listening room, a song played plays for the room or asks first whether to leave it
     * (PlayerConnection.playQueue), and both are the app's to do.
     */
    fun songTapNeedsTheApp(): Boolean = together.value?.let { it.following && !it.status.value.ownWay } == true

    /**
     * A song tapped on the widget, played here without the app (WidgetSongStart): the queue the app gives the same
     * tap, the library's own song where it has it, alone when it is a file on the phone and with its radio otherwise.
     *
     * The widget started the service with startForegroundService, as its play button does, so Android waits on this
     * start as on a play press, and the guard looks at it the same way, ahead of the song: from Android 12 nothing is
     * held early, media3's own notification meets the wait once the song is in, and a start that came to nothing in
     * time is met and given up, its song then opened in the app ([widgetSongOwed]). A start that hands over no song, as
     * one from another app would (the service is exported for media3's controllers), plays nothing, and the guard
     * meets what Android waits for.
     */
    private fun playWidgetSong(intent: Intent, flags: Int) {
        holdForegroundForMediaButton(KeyEvent.KEYCODE_MEDIA_PLAY, MediaButtonStart.handedAtOf(intent, flags))
        val song = WidgetSongStart.take(intent) ?: return
        Log.i(TAG, "A song tapped on the widget plays here, without the app")
        widgetSongOwed = song.takeIf { mediaButtonPending }
        // media3 adds the session itself for a media button's start (MediaSessionService.onStartCommand), and this one
        // is none: added here, so that its notification follows the player before any controller has connected.
        if (::mediaSession.isInitialized && !isSessionAdded(mediaSession)) addSession(mediaSession)
        scope.launch {
            val known = runCatching { withContext(Dispatchers.IO) { database.song(song.id).first() } }.getOrNull()
            if (destroyed) return@launch
            if (songTapNeedsTheApp()) {
                widgetSongOwed = null
                WidgetCommands.openOnSong(this@MusicService, song)
                return@launch
            }
            val play = WidgetSongStart.play(WidgetSongStart.metadata(known?.toMediaMetadata(), song))
            // Started as the app starts it (PlayerConnection.playQueue, from MainActivity's playFromWidget).
            playQueue(play.queue, replace = true, isRadio = play.isRadio, origin = PlayOrigin.WIDGET)
        }
    }

    override fun onUpdateNotification(
        session: MediaSession,
        startInForegroundRequired: Boolean,
    ) {
        // FG keep alive. Never skipped when media3 has to start the foreground: a service started
        // by a headset or the widget must reach startForeground, and a cold start is still
        // buffering, not playing, so skipping it here had Android kill the app ten seconds later.
        //
        // A cast keeps it in the foreground, paused too: the receiver fetches every song from the
        // server here, and a service out of the foreground loses the network in Doze.
        if (startInForegroundRequired || activePlayer.isPlaying || isCasting || !dataStore.get(KeepAliveKey, false)) {
            // media3 sends its own service a start with nothing in it as it goes into the foreground: see settleStartSelf.
            if (startInForegroundRequired || isCasting) foregroundAsked = true
            super.onUpdateNotification(session, startInForegroundRequired || isCasting)
        }
    }

    /**
     * What the widget's play button last showed: pause while the player is meant to play, as the
     * notification and the app's own button do (shouldShowPlayButton), so buffering counts as
     * playing. It followed isPlaying, which is false while a song loads: every next tap drew play
     * for about half a second and then pause again, two redraws more (Pixel 5, 5 Nov 2026), and a
     * pause while a song loaded did not redraw it at all.
     */
    private var widgetMeantToPlay: Boolean? = null

    /**
     * What the home screen widget draws is a snapshot on disk, written here whenever the song or
     * the playback state changes. Off the main thread, never blocking playback, and when nobody
     * has added a widget it writes a line of text and fetches nothing.
     */
    private fun updateWidget(stopped: Boolean = false) {
        // Going away, the widget keeps the song its play button resumes, read now, while the queue
        // still holds it: read inside the write, which waits for the store's lock, it came after
        // deInitQueue had emptied the board. And a service that has played nothing since it started
        // has no song in the player at all (initQueue restores the queues without loading it), so
        // the song is then the one the queue stands at. Either way the widget said "Nothing playing"
        // over a paused queue (Pixel 5, 5 Nov 2026). Without Persistent queue nothing resumes, so it
        // then keeps nothing. Read without getCurrentSong, which repairs the queue as it reads.
        val kept = if (!stopped || !dataStore.get(PersistentQueueKey, true)) null else {
            val song = currentMediaMetadata.value
                ?: queueBoard.takeIf { qbInit.value }?.getCurrentQueue()?.let { q -> q.queue.getOrNull(q.queuePos) }
            song?.let { WidgetStore.NowState(it, false, likeGuess(it, currentSong.value?.song)) }
        }
        lastingScope.launch {
            runCatching {
                WidgetStore.setNowPlaying(this@MusicService) {
                    // With the first guess at a new song's heart: see likeGuess.
                    fun now(playing: Boolean) = currentMediaMetadata.value.let { song ->
                        WidgetStore.NowState(song, playing, likeGuess(song, currentSong.value?.song))
                    }
                    // The queue's shuffle and Up next are the player's, so they are read with it on the
                    // main thread. Going away, the player is not asked, and the widget keeps the last.
                    if (stopped) kept ?: WidgetStore.NowState(null, false)
                    else withContext(Dispatchers.Main) {
                        now(!activePlayer.shouldShowPlayButton()).copy(
                            shuffled = activePlayer.shuffleModeEnabled,
                            upNext = activePlayer.upNext(WidgetLayout.MAX_UP_NEXT),
                            // For the widget's session to be started shortly before the song ends (WidgetStore.wakeBeforeChange).
                            remainingMs = activePlayer.duration.takeIf { it > 0 }?.let { it - activePlayer.currentPosition },
                        )
                    }
                }
            }.onFailure { Log.w(TAG, "Could not update the widget", it) }
        }
    }

    /**
     * Debug app only, for trying Mix on a device from the shell, as a foreground service only the
     * shell can start this way:
     *
     *     adb shell am start-foreground-service -n dev.skye.intertune.debug/com.dd3boh.outertune.playback.MusicService \
     *         --es mixtrial "'play <id> <id>'"
     *
     * `play` plays those songs as the queue of a Mix playlist, `end <ms>` goes to that long before
     * the end of the song playing, `pause` pauses. `queue` plays them as the same playlist's queue
     * without touching its Mix switch, which `mix on` and `mix off` set; `crossfade on` and
     * `crossfade off` set Crossfade. Several commands are separated by `;`.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (BuildConfig.BUILD_TYPE == "debug" && Unreleased.AUTOMIX_EDITOR) intent?.getStringExtra("mixtrial")?.let { mixTrial(it) }
        // media3's media button receiver starts the service with startForegroundService, whether
        // it was running or not, and so does the widget (MediaButtonStart). The play button of
        // media3's notification is a plain start (PlainPlayNotifications) that owes Android
        // nothing, marked so the guard leaves it alone: if its song does not start, or there is no
        // saved queue, the service just stays started (from Android 8, Android stops it once the
        // app is idle). No intent at all is Android bringing the service back after the app's
        // process died, with what the old process still owed it.
        // The alarm's press of play, which goes on below as any other (WakeUpAlarm.play), held in the foreground at once.
        val wakesUp = Unreleased.WAKE_UP && WakeUpAlarm.isWakeUp(intent)
        if (wakesUp) wakeUp()
        if (intent == null) settleAfterRestart()
        else if (intent.action == Intent.ACTION_MEDIA_BUTTON && !MediaButtonStart.isPlain(intent))
            holdForegroundForMediaButton(MediaButtonStart.keyOf(intent), MediaButtonStart.handedAtOf(intent, flags), atOnce = wakesUp)
        // A song tapped on the widget, which plays here without the app (WidgetSongStart).
        else if (intent.action == WidgetSongStart.ACTION) playWidgetSong(intent, flags)
        // media3's own start, or one the service before this one sent as it stopped (#345).
        else if (MediaButtonStart.isStartSelf(intent)) settleStartSelf(startId)
        // Only the start the service was created for began with the process.
        firstStart = false
        return super.onStartCommand(intent, flags, startId)
    }

    private fun mixTrial(commands: String) {
        for (command in commands.split(';')) {
            val words = command.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            Log.i(TAG, "AutoMix trial: ${words.joinToString(" ")}")
            when (words.first()) {
                "play", "queue" -> {
                    val ids = words.drop(1)
                    val switchOn = words.first() == "play"
                    scope.launch {
                        if (switchOn) dataStore.edit { it[MixPlaylistsKey] = (it[MixPlaylistsKey] ?: emptySet()) + MIX_TRIAL_PLAYLIST }
                        val songs = withContext(Dispatchers.IO) { YouTube.queue(ids) }.getOrNull().orEmpty()
                        if (songs.isEmpty()) Log.w(TAG, "AutoMix trial: no songs for $ids")
                        // From the shell, outside the app: listens it plays are counted as another app's.
                        else playQueue(ListQueue(title = "Mix trial", items = songs.map { it.toMediaMetadata() }, mixPlaylistId = MIX_TRIAL_PLAYLIST), origin = PlayOrigin.EXTERNAL)
                    }
                }
                "end" -> {
                    val left = words.getOrNull(1)?.toLongOrNull() ?: 60_000L
                    val duration = exoPlayer.duration
                    if (duration > 0) exoPlayer.seekTo(maxOf(0L, duration - left))
                }
                "pause" -> exoPlayer.pause()
                "mix" -> {
                    val on = words.getOrNull(1) != "off"
                    scope.launch { dataStore.edit { it[MixPlaylistsKey] = (it[MixPlaylistsKey] ?: emptySet()).let { s -> if (on) s + MIX_TRIAL_PLAYLIST else s - MIX_TRIAL_PLAYLIST } } }
                }
                "crossfade" -> {
                    val on = words.getOrNull(1) == "on"
                    scope.launch { dataStore.edit { it[CrossfadeKey] = on } }
                }
            }
        }
    }

    override fun onDestroy() {
        // A room is paused with the service, not ended: the next service joins it again.
        pauseTogether()
        // The music service stops: what shows on Discord goes at once, and nobody is asked here any more.
        if (Unreleased.DISCORD_PRESENCE) discordPresence.get().detach()
        listenRequests?.end()
        // Checked by playQueue's resolve coroutine each time it resumes: that coroutine belongs to
        // no scope this method cancels (see the comment at its launch site), so this is the only
        // way it can find out the service is gone before touching the queue board or the player.
        destroyed = true
        mediaButtonHandler.removeCallbacksAndMessages(null)
        // The side look's thread ends with the service, and a look not taken yet with it.
        if (sideLookThread.isInitialized()) sideLookThread.value.quitSafely()
        // The player lets go of its songs with the service: a move held for one of them is made now.
        if (::downloadUtil.isInitialized) runCatching { downloadUtil.playerHas(emptySet()) }
        // Back on the phone before anything is saved or released: the queue then saves the
        // receiver's song and position, and the release below reaches the phone's own player.
        castSession?.release()
        castSession = null
        // An episode's place as the service goes (Unreleased.PODCASTS): its last minute's checkpoint can be a minute behind.
        if (Unreleased.PODCASTS) runCatching {
            activePlayer.currentMediaItem?.mediaId?.let { id -> keepEpisodePlace(id, currentStart(id), activePlayer.currentPosition) }
        }
        automix?.release()
        carType.removeObserver(carWatch)
        headTracking.stop(glideHome = false)
        proximityVolume.stop()
        isRunning = false
        if (instance?.get() === this) instance = null
        // The widget keeps the song and loses the pause: its play button then resumes the queue
        // through the same receiver a headset button uses. Read as stopped rather than from the
        // player, which is about to be released. A service made only for a stray start, which
        // played nothing, may end before it has read the saved queues: it would write "Nothing
        // playing" over the song the service before it left there (settleStartSelf, #345).
        if (!madeForStrayStart || currentMediaMetadata.value != null) updateWidget(stopped = true)
        if (volumeReceiverRegistered) runCatching { unregisterReceiver(volumeReceiver) }
        // The audio manager holds the callback, and through it this instance, until it is let go.
        if (resumeOnBluetooth) runCatching { getSystemService<AudioManager>()?.unregisterAudioDeviceCallback(bluetoothOutputs) }
        runCatching { getSystemService<AudioManager>()?.unregisterAudioDeviceCallback(offloadOutputs) }
        if (fakeBluetoothOutputRegistered) runCatching { unregisterReceiver(fakeBluetoothOutput) }
        checkpointJob?.cancel()
        // The observers, the sleep timer and the retry and radio jobs end here. Nothing that has to
        // finish is on this scope: the last song's listen row and scrobble are reported when the
        // player below is released, after this returns, and go through offloadScope and
        // lastingScope. A volume change still inside its one-second debounce would die with the
        // observer waiting to save it, so it is saved now.
        val volume = playerVolume.value
        lastingScope.launch { dataStore.edit { it[PlayerVolumeKey] = volume } }
        // The radios' memory, now rather than after its wait, which dies with the scope.
        if (adaptiveMemoryWrite != null) writeAdaptiveMemory()
        scope.cancel()
        // The static would keep this instance, its addresses and routes, until the next service
        // replaced it; and the stall watch's tick is not left to the player's last events.
        if (YTPlayerUtils.onLateRefusal === lateRefusal) YTPlayerUtils.onLateRefusal = null
        // And what SABR read ahead goes with the service: nothing plays it any more, and a next
        // song still being resolved ahead is not read ahead once it is.
        if (SabrOver.ahead === sabrAhead) SabrOver.ahead = null
        sabrAhead.queueAt(null, null)
        stallWatching = false
        stallHandler.removeCallbacks(stallTick)
        // The timer ran on the scope, so its notification would stay up, frozen, for a timer that
        // no longer exists.
        sleepTimer.clear()
        sleepTimerNotification.hide()
        // ConnectivityManager holds the callback, and through the collector, this instance, for as
        // long as it stays registered. The unregister in onCreate cannot let go of it: it runs on
        // the next instance, whose field is still empty.
        if (::connectivityObserver.isInitialized) runCatching { connectivityObserver.unregister() }
        // A receiver left fetching from a service that is gone gets a closed connection and says
        // so, rather than waiting on a socket nothing answers.
        castProbe?.unregister()
        castProbe = null
        stopCastServer()
        if (screenOffRegistered) runCatching { unregisterReceiver(screenOff) }
        if (sleepTimerActionRegistered) runCatching { unregisterReceiver(sleepTimerAction) }
        // Ending while the music plays is Android stopping the service, not the person: say so, and
        // keep it where Report a problem finds it after the process is gone too.
        if (activePlayer.isPlaying) {
            val line = StopReasons.endedLine(screenOn())
            Log.w(TAG, line)
            StopReasons.keep(this, line)
        }
        Log.i(TAG, "Terminating MusicService.")

        // Only clear it if it is still ours; a newer service instance may already have replaced it.
        if (loudnessRepair.nowPlayingIdProvider === installedNowPlayingProvider) {
            loudnessRepair.nowPlayingIdProvider = { null }
        }
        installedNowPlayingProvider = null
        deInitQueue()

        // The one place the phone's equalizer apps are told to let go of the session for good:
        // a pause or a stop no longer does it (#133), so the stop below would leave it announced.
        effectsSession.close()
        mediaSession.player.stop()
        mediaSession.release()
        if (leftSession?.get() === mediaSession) leftSession = null
        mediaSession.player.release()
        super.onDestroy()
        Log.i(TAG, "Terminated MusicService.")
    }

    override fun onBind(intent: Intent?) = super.onBind(intent) ?: binder

    /**
     * The screen going off while music plays (issue #26): Android stops a service that is not in
     * the foreground about a minute after the app leaves the screen, and whether this one is in it
     * can only be read while it lives. A line each time, kept with the stops when it is not.
     */
    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!activePlayer.isPlaying) return
            when (inForeground()) {
                false -> {
                    Log.w(TAG, StopReasons.SCREEN_OFF_OUT_OF_FOREGROUND)
                    StopReasons.keep(this@MusicService, StopReasons.SCREEN_OFF_OUT_OF_FOREGROUND)
                }
                true -> Log.i(TAG, "The screen went off while playing, the player's service in the foreground")
                null -> Unit
            }
        }
    }
    private var screenOffRegistered = false

    /**
     * The buttons of the sleep timer's notification: +5 min and +15 min move the stop later, Stop
     * ends the timer. The notification follows by itself, as it does for the sheet's own buttons.
     */
    private val sleepTimerAction = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!::sleepTimer.isInitialized) return
            val minutes = intent.getIntExtra(SleepTimerNotification.EXTRA_MINUTES, -1)
            when {
                minutes == SleepTimerNotification.STOP -> sleepTimer.clear()
                minutes > 0 -> sleepTimer.extend(minutes)
            }
        }
    }
    private var sleepTimerActionRegistered = false

    /**
     * What the sleep timer's notification says now. With Let the song finish, the song is named
     * only when it is the one playing when the time comes: a later one is not known by its name.
     */
    private fun sleepTimerContent(): SleepTimerNotification.Content {
        val timed = sleepTimer.triggerTime != -1L
        val afterSong = timed && sleepTimer.letSongFinish
        return SleepTimerNotification.Content(
            end = sleepTimer.endOf,
            stopAtMs = sleepTimer.triggerTime.takeIf { it != -1L },
            fadeSeconds = if (sleepTimer.fadeEnabled) (sleepTimer.fadeDurationMs / 1000L).toInt() else null,
            afterSong = afterSong,
            songTitle = if (afterSong && sleepTimer.songOutlastsTime()) activePlayer.currentMediaItem?.mediaMetadata?.title?.toString() else null,
        )
    }

    /** Whether the screen is on, for the lines that say why the music stopped. */
    private fun screenOn(): Boolean? = getSystemService<PowerManager>()?.isInteractive

    /**
     * Whether this service is in the foreground, which Android 8 and later can say: from Android 14
     * in foregroundServiceType, and on 8 to 13 in Android's list of the app's own services
     * ([MediaButtonStart.listedInForeground]): 8 and 9 have no foregroundServiceType, and 10 to 13
     * leave the type of the last startForeground there once the service has left the foreground.
     */
    private fun inForeground(): Boolean? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> foregroundServiceType != ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> MediaButtonStart.listedInForeground(this, ComponentName(this, MusicService::class.java))
        else -> null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.i(TAG, "onTaskRemoved called")
        ReportTrail.thisRun.swipedAway()
        // Both ways below may stop the service: not while Android still waits on a media button's start.
        meetMediaButtonStartBeforeStop()
        if (dataStore.get(StopMusicOnTaskClearKey, true) && !dataStore.get(KeepAliveKey, false)) {
            Log.i(TAG, "onTaskRemoved kill")
            pauseAllPlayersAndStopSelf()
            // Debug builds: a notification update at once, before media3's controller has heard of the pause (#345).
            if (FaultInjection.resumeFault(this)?.refreshOnStop == true) refreshNotificationAfterStop()
        } else {
            Log.i(TAG, "onTaskRemoved def")
            super.onTaskRemoved(rootIntent)
        }
    }

    /**
     * The notification's buttons sent again, in another order, as a button that changes sends them (FaultInjection's
     * "refreshonstop", debug builds only): media3 updates its notification at once, with what its controller knows,
     * the music still playing, and asks a service that is no longer there for the foreground ([settleStartSelf]).
     */
    private fun refreshNotificationAfterStop() {
        val layout = sentLayout ?: return
        Log.w(TAG, "fault injection: the notification's buttons sent again just after the stop")
        mediaSession.setCustomLayout(layout.reversed())
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    inner class MusicBinder : Binder() {
        val service: MusicService
            get() = this@MusicService
    }

    companion object {
        /** The Recap's last song, handed to the queue's player (startSlidIn): how long it may take to be ready, how far
         *  ahead of the Recap's the silent queue's player starts, how close is in step, the corrections tried, the crossing. */
        const val HANDOVER_WAIT_MS = 10_000L
        const val HANDOVER_LEAD_MS = 250L
        const val HANDOVER_IN_STEP_MS = 25L
        const val HANDOVER_SETTLE_MS = 250L
        const val HANDOVER_TRIES = 3
        const val HANDOVER_FADE_MS = 80L
        const val HANDOVER_FADE_STEPS = 8

        /** The Mix playlist the debug app's trial queue counts as (see mixTrial). */
        private const val MIX_TRIAL_PLAYLIST = "mix-trial"

        /**
         * The last queue save a service launched, kept for the process rather than the service: the
         * next service is made in the same process when the app is opened again soon after it was
         * closed, and its initQueue read the saved queues while that save could still be writing
         * them, once onDestroy's wait for it had run out (QUEUE_SAVE_WAIT_MS) on a database slow to
         * write. The board then held the place, the song and the queue before the close while the
         * screen, reading later, showed the ones after it: Play went back to the board's, and the
         * board's next save wrote them over the newer ones (his report of 27 Nov 2026).
         */
        @Volatile
        private var queueSaveUnderWay: kotlinx.coroutines.Job? = null

        /** How long initQueue waits for [queueSaveUnderWay]: a database that never answers is not waited on for ever, and the read after would not answer either. */
        private const val LAST_QUEUE_SAVE_WAIT_MS = 10_000L

        /**
         * Skip silence that only skips silence. media3's defaults count anything under level 1024 (about
         * -30 dBFS) for 100 ms as silence and play it faster, so the quiet start of a piano piece or a fade
         * sped up: on the Pixel 5, Clair de Lune moved 41.7 s in 40.1 s with it on, 40.0 s with it off (31 Oct
         * 2026, a poll answer said "the music player speeds up the song"). Under level 256 (about -42 dBFS)
         * for half a second is a gap, not quiet music. The rest are media3's defaults.
         */
        const val SKIP_SILENCE_THRESHOLD: Short = 256
        const val SKIP_SILENCE_MINIMUM_US = 500_000L

        fun quietSilenceSkipper() = SilenceSkippingAudioProcessor(
            SKIP_SILENCE_MINIMUM_US,
            SilenceSkippingAudioProcessor.DEFAULT_SILENCE_RETENTION_RATIO,
            SilenceSkippingAudioProcessor.DEFAULT_MAX_SILENCE_TO_KEEP_DURATION_US,
            SilenceSkippingAudioProcessor.DEFAULT_MIN_VOLUME_TO_KEEP_PERCENTAGE,
            SKIP_SILENCE_THRESHOLD,
        )

        /** How long after the music stopped on a blocked song the same stop goes unsaid (lastBlockedStop). */
        private const val BLOCKED_STOP_QUIET_MS = 5_000L

        /** How long after the stall watch gave a song up the player's own error on it is taken for the same fault. */
        private const val STALL_ECHO_MS = 60_000L

        /** The longest a request is held back while a new song loads: see afterSongStarts. */
        private const val NEW_SONG_WAIT_MS = 20_000L

        /** The longest a media button's play on an empty player waits for the saved queues to be read: see playSavedQueue. */
        private const val SAVED_QUEUES_WAIT_MS = 5_000L

        /** How much of the next song is loaded ahead while one plays: 5 s, enough to start it at once. */
        private const val PRELOAD_AHEAD_US = 5_000_000L

        /**
         * Whether a service instance is alive, which decides whether the widget's buttons can
         * speak to it directly or have to go the long way round, through the media button
         * receiver that also starts it.
         */
        @Volatile
        var isRunning: Boolean = false
            private set

        /**
         * The instance alive in this process, for the widget's heart: its tap lands in this process
         * with no controller to send it through, and a like from it has to go through [toggleLike]
         * the way the player's heart does. Weak, so a destroyed service is never held on to.
         */
        @Volatile
        private var instance: WeakReference<MusicService>? = null

        /**
         * The session the service built last, until its onDestroy releases it: one still here when
         * the service starts again was never released (#181).
         */
        private var leftSession: WeakReference<MediaLibrarySession>? = null

        /** See [instance]. */
        fun alive(): MusicService? = instance?.get()

        /**
         * Normalisation reference, in dB relative to YouTube's -14 LKFS target.
         *
         * We can only attenuate: ExoPlayerImpl.setVolume hard-clamps to [0,1], so gain above unity
         * is impossible without an AudioProcessor. That makes output loudness min(track, reference),
         * so the reference alone decides how consistent playback is. Every track louder than it is
         * pulled down to it; every track quieter is left alone.
         *
         * Set for consistency rather than loudness, which is the tradeoff that was chosen
         * deliberately: it is easy to turn the device up, and impossible to un-hear one track
         * blasting after another. Measured across 3285 tracks from a real library, whose loudness
         * ran -16.5 to +13.3 relative to the target:
         *
         *     reference   tracks at identical loudness   sd    worst attenuation
         *        +6                 53%                  high      -7 dB
         *         0                 94%                  0.87     -13 dB
         *        -3                 98%                  0.49     -16 dB
         *        -4.3               99%                  0.39     -17.5 dB
         *        -6                 99.5%                0.29     -19 dB
         *
         * -3 sits at the knee. Below it each extra dB of attenuation buys almost no consistency,
         * and playback gets quiet enough that some devices cannot make it up on the hardware side.
         *
         * Attenuation costs no audio quality worth worrying about: it is a multiply, Android mixes
         * in float, and even treating it as 16-bit integer the worst case here leaves about 80 dB
         * SNR. What it does cost is headroom on the device volume slider.
         */
        const val NORMALIZATION_REFERENCE_DB = -3f

        /**
         * Loudness assumed for a track whose real value is not known, in dB above -14 LKFS.
         *
         * Only reachable when normalisation is on and the stored loudness is null or nonsense. The
         * previous behaviour was to apply no attenuation at all, which is the loudest possible
         * answer to "I do not know" and is why a handful of tracks blared.
         *
         * Chosen against the 3178 real values in the library, not picked by feel. The residual
         * error for an unknown track is simply trueLoudness minus this number, so a high guess
         * makes it slightly quiet and a low guess makes it loud:
         *
         *     assume median  6.25 -> 50% of tracks still too loud, worst +6.3 dB
         *     assume p90     9.63 -> 10% still too loud, worst +2.9 dB
         *     assume 10.0         ->  6% still too loud, worst +2.5 dB   <- here
         *     assume max    12.56 ->  0% too loud, but everything unknown is 6 dB quiet
         *
         * 10 sits just past p90. Roughly 6% of unknown tracks stay marginally loud, by an amount
         * under the ~3 dB most people notice, and the rest play about 3.8 dB quieter than they
         * strictly should. That asymmetry is deliberate and matches how this actually gets used:
         * a track that is a bit quiet is a shrug, a track that is 16 dB loud is a jump scare.
         *
         * This is a safety net, not the fix. The fix is repairing the stored value, after which
         * almost nothing reaches this branch. See the loudness repair scan in settings.
         */
        const val UNKNOWN_LOUDNESS_DB = 10f

        const val ROOT = "root"
        const val SONG = "song"
        const val ARTIST = "artist"
        const val ALBUM = "album"
        const val PLAYLIST = "playlist"
        const val SEARCH = "search"

        /** How long the sleep timer's notification waits for a burst of changes to end before it is posted. */
        private const val SLEEP_TIMER_NOTIF_SETTLE_MS = 250L

        /** How many songs of the phone's own a wake-up with no internet queues, when its queue has none of them. */
        private const val WAKE_SONGS = 50

        const val CHANNEL_ID = "music_channel_01"
        const val CHANNEL_NAME = "fgs_workaround"
        const val NOTIFICATION_ID = 888

        /** The id of the notification that settles what a restarted service may owe Android, shown and taken away at once. */
        const val RESTART_NOTIFICATION_ID = 889
        const val ERROR_CODE_NO_STREAM = 1000001
        const val CHUNK_LENGTH = 512 * 1024L

        /**
         * How long a song with its file in a download folder waits, as the app starts, for the
         * folders to be listed (DownloadUtil.folderFileOf). A large folder takes a few seconds.
         */
        const val FIRST_LISTING_WAIT_MS = 10_000L

        /** media3's own floor, kept for everyone who is not chasing their own head. */
        /** Nothing real is quicker than this over any link, so anything under it is a miscount. */
        const val MIN_PLAUSIBLE_LATENCY = 0.02f

        /** Nor slower than this, so a seek cannot drag the prediction somewhere absurd. */
        const val MAX_PLAUSIBLE_LATENCY = 0.60f

        /** Slow, because this only has to track a codec change, not a head. */
        const val LATENCY_SMOOTHING = 0.2f

        /** Roughly LDAC over A2DP, which is the codec worth using. Tuned from here by ear. */
        const val DEFAULT_LEAD_MS = 260

        const val DEFAULT_BUFFER_US = 250_000

        /**
         * Short rather than reckless: media3 still floors the real buffer at four times whatever
         * the system says its minimum is, so this only bites where that floor is lower. If it
         * ever crackles, this is the number that did it.
         */
        const val LOW_LATENCY_BUFFER_US = 90_000

        const val COMMAND_GET_BINDER = "GET_BINDER"
    }
}
