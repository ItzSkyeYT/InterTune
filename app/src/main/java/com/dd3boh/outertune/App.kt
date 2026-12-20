/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 OuterTune Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune

import com.dd3boh.outertune.utils.LoadTiming
import com.dd3boh.outertune.utils.LocalMatchWork
import com.dd3boh.outertune.recap.RecapAlert
import com.dd3boh.outertune.ui.component.Haptics
import com.dd3boh.outertune.utils.AppLanguage
import com.dd3boh.outertune.utils.ChannelNames
import com.dd3boh.outertune.utils.AppProxySelector
import com.dd3boh.outertune.utils.ProxyAddress
import com.dd3boh.outertune.utils.ProxyAtStart
import com.dd3boh.outertune.models.ContentFilter
import com.dd3boh.outertune.models.DontPlay
import com.dd3boh.outertune.models.AiArtistList
import com.dd3boh.outertune.models.AiFilter
import com.dd3boh.outertune.models.AiFilterMode
import com.dd3boh.outertune.models.AiLabels
import androidx.glance.appwidget.updateAll
import com.dd3boh.outertune.widget.MusicWidget
import com.dd3boh.outertune.widget.RecognitionWidgetReceiver
import com.dd3boh.outertune.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import com.dd3boh.outertune.utils.BuiltInKeys
import android.webkit.CookieManager
import android.os.Looper
import android.os.Handler
import android.app.Application
import android.content.Context
import android.util.Log
import android.widget.Toast
import android.widget.Toast.LENGTH_SHORT
import androidx.datastore.preferences.core.edit
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import com.dd3boh.outertune.utils.DownloadCovers
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.allowHardware
import coil3.request.transitionFactory
import com.dd3boh.outertune.constants.AiLabelledSongsKey
import com.dd3boh.outertune.constants.AccountChannelHandleKey
import com.dd3boh.outertune.constants.AccountChannelsKey
import com.dd3boh.outertune.constants.AccountEmailKey
import com.dd3boh.outertune.constants.AccountNameKey
import com.dd3boh.outertune.constants.DataSyncIdKey
import com.dd3boh.outertune.constants.InnerTubeCookieKey
import com.dd3boh.outertune.constants.LastAlbumSyncKey
import com.dd3boh.outertune.constants.LastArtistSyncKey
import com.dd3boh.outertune.constants.LastFullSyncKey
import com.dd3boh.outertune.constants.LastLibSongSyncKey
import com.dd3boh.outertune.constants.LastLikeSongSyncKey
import com.dd3boh.outertune.constants.LastPlaylistSyncKey
import com.dd3boh.outertune.constants.LastRecentActivitySyncKey
import com.dd3boh.outertune.constants.MaxImageCacheSizeKey
import com.dd3boh.outertune.constants.ProxyEnabledKey
import com.dd3boh.outertune.constants.ProxyTypeKey
import com.dd3boh.outertune.constants.ProxyUrlKey
import com.dd3boh.outertune.constants.StandInsKey
import com.dd3boh.outertune.constants.StreamOrderKey
import com.dd3boh.outertune.constants.UseLoginForBrowse
import com.dd3boh.outertune.constants.VisitorDataKey
import com.dd3boh.outertune.extensions.toEnum
import com.dd3boh.outertune.playback.PhoneBatterySaver
import com.dd3boh.outertune.playback.PlayerLogger
import com.dd3boh.outertune.playback.ProximityProbe
import com.dd3boh.outertune.playback.StandInMemory
import com.dd3boh.outertune.ui.utils.CoverFade
import com.dd3boh.outertune.utils.CoilBitmapLoader
import com.dd3boh.outertune.utils.CrashLog
import com.dd3boh.outertune.utils.NativeCrash
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.utils.ReportFeed
import com.dd3boh.outertune.utils.RunLogs
import com.dd3boh.outertune.utils.Scrobbler
import com.dd3boh.outertune.utils.LocalArtworkPathKeyer
import com.dd3boh.outertune.ui.screens.recap.RecapCoverFetcher
import com.dd3boh.outertune.ui.screens.recap.RecapMadeCoverKeyer
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import com.dd3boh.outertune.utils.mayPushToYouTube
import com.dd3boh.outertune.utils.reportException
import com.dd3boh.outertune.utils.YouTubeRegion
import com.dd3boh.outertune.utils.YouTubeTrouble
import com.dd3boh.outertune.utils.StreamOrder
import com.dd3boh.outertune.utils.RemoteRoutes
import com.dd3boh.outertune.utils.AddressBook
import com.dd3boh.outertune.utils.CheckedPictureFetcher
import com.dd3boh.outertune.utils.CheckedPictureKeyer
import com.dd3boh.outertune.utils.CheckedPictures
import com.dd3boh.outertune.utils.SignedDocument
import com.dd3boh.outertune.constants.SignedNewsKey
import com.dd3boh.outertune.constants.LastPollFetchKey
import com.dd3boh.outertune.utils.YTPlayerUtils
import com.zionhuang.innertube.YouTube
import dagger.hilt.android.HiltAndroidApp
import com.dd3boh.outertune.listenbrainz.ListenBrainzWorker
import com.dd3boh.outertune.listenbrainz.ListenOutbox
import com.dd3boh.outertune.lyrics.LyricsVideo
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.net.Proxy
import java.net.ProxySelector
import com.dd3boh.outertune.utils.Toaster

@HiltAndroidApp
class App : Application(), SingletonImageLoader.Factory {
    private val TAG = App::class.simpleName.toString()

    /**
     * Before Android 13 the app's language is ours to apply (AppLanguage): here for everything that
     * is not a screen, the services, the widget's receivers, the workers and the notifications,
     * which all read the app's own resources. Before the content providers are made, so the
     * phone's search too.
     */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppLanguage.applyToProcess(base)
    }

    /**
     * A change of the phone's configuration puts the app's own resources back to the phone's
     * language before Android 13 (AppLanguage.applyToProcess). From Android 13 it may be the moment
     * the app's language changed under it, from Android's own App languages page, with no screen
     * made again to say so (the music playing): AppLanguage.follow takes it from here. Before 13
     * the language only changes through the row in Settings, which makes the screen again.
     */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguage.applyToProcess(this)
        if (android.os.Build.VERSION.SDK_INT >= 33) AppLanguage.follow(this)
    }

    @OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
    override fun onCreate() {
        super.onCreate()
        // First, so a crash anywhere below is kept for the next launch to offer. See CrashLog.
        CrashLog.install(this)
        // A native crash leaves CrashLog nothing: this run's version goes in Android's record of it, and the record of the
        // runs before is read for one, which the crash page then offers too. Off the main thread. See NativeCrash.
        if (Unreleased.NATIVE_CRASHES) GlobalScope.launch(Dispatchers.IO) {
            NativeCrash.markRun(this@App)
            NativeCrash.check(this@App)
        }
        // Before there is a player: what Media3 logs for itself names the phone's address too.
        PlayerLogger.install()
        // Before any request: how long loading takes, in the log on a test phone that asks for it (LoadTiming).
        LoadTiming.install()
        // This run's own lines, kept for Report a problem after the phone's log has moved on. See RunLogs.
        if (Unreleased.PREVIOUS_LOGS) GlobalScope.launch(Dispatchers.IO) { RunLogs.start(this@App) }
        // What Report a problem tells of the last few minutes: the app in front or not, the settings changed.
        ReportFeed.start(this)
        // The Vibration setting reads the settings and the vibrator from here (Unreleased.HAPTICS_FEEL). Nothing is read yet.
        Haptics.start(this)
        // Before anything can read a built-in key: until it has run they all read as empty.
        BuiltInKeys.verify(this)
        // And the signed address book taken before, so every address read from here on is where it is now.
        AddressBook.load(this)
        // Before anything reads Battery use: the phone's battery saver can turn Saver on (PhoneBatterySaver).
        PhoneBatterySaver.start(this)
        // Plays still waiting for ListenBrainz go once there is a connection: a look for the file, off the main thread.
        if (Unreleased.LISTENBRAINZ) GlobalScope.launch(Dispatchers.IO) {
            if (ListenOutbox.anyWaiting(this@App)) ListenBrainzWorker.schedule(this@App)
        }
        // Files on the phone looked up on YouTube Music a few at a time, while Similar songs for your files is on (the 0.14
        // engine's local part, LocalMatchWork): the passes kept going, or taken away once it is off. Off the main thread.
        if (Unreleased.NEW_ENGINE) GlobalScope.launch(Dispatchers.IO) { runCatching { LocalMatchWork.follow(this@App) } }

        if (BuildConfig.DEBUG) {
            System.setProperty("kotlinx.coroutines.debug", "on")
        }

        // 0.11 and 0.11.1 showed a test row that wrote the Bluetooth devices nearby to files in
        // this folder, which Android backs up. Nothing ever read them, so they go.
        GlobalScope.launch(Dispatchers.IO) { ProximityProbe.forgetOldLogs(getExternalFilesDir(null)) }
        // The lyrics videos of over an hour ago: Android clears nothing in the app's own files, where
        // they are made (LyricsVideo). In the cache too, where they were up to 0.13.
        GlobalScope.launch(Dispatchers.IO) { runCatching { for (place in listOf(filesDir, cacheDir)) LyricsVideo.clearOld(place) } }
        // Once Last.fm has refused the app's key (LastFmEnd), its account goes too, once: a
        // sign-in nobody can use stays out of the settings and of backups.
        GlobalScope.launch(Dispatchers.IO) { Scrobbler.forgetIfClosed(dataStore) }

        instance = this;
        // Every request that changes the account asks this first, so "Read only" and signed out
        // hold even where a call site forgot to check.
        YouTube.accountWritesAllowed = { mayPushToYouTube() }
        // YouTube's player script is kept here between launches, so the first song of a new
        // process does not wait for it to be fetched again: see NewPipe.kt.
        YouTube.newPipeCacheDir = cacheDir.resolve("newpipe-http")

        // What YouTube is asked in: the two content rows, else the language the app speaks. Again
        // whenever that changes (AppLanguage.follow), so a new app language shows on Home at once.
        AppLanguage.follow(this)
        // The widgets keep the words they were last drawn with: drawn again in a new language. So do
        // the names of the notification channels in Android's own settings (ChannelNames).
        GlobalScope.launch(Dispatchers.IO) {
            AppLanguage.changes.collect {
                runCatching { MusicWidget().updateAll(this@App) }
                runCatching { RecognitionWidgetReceiver.redraw(this@App) }
                ChannelNames.follow(this@App)
            }
        }
        // And at every start, for a language changed while the app was not running.
        GlobalScope.launch(Dispatchers.IO) { ChannelNames.follow(this@App) }
        // The year's Recap now out: told once, by a look planned here and never made at the start
        // itself, when a pop-up opening with the app may be about to tell (RecapAlert).
        GlobalScope.launch(Dispatchers.IO) { runCatching { RecapAlert.plan(this@App) } }
        GlobalScope.launch(Dispatchers.IO) { runCatching { RecognitionWidgetReceiver.redraw(this@App) } }

        // The proxy every client takes once, here: the settings page offers a restart while the one
        // set there differs (#68). See ProxyAtStart.
        ProxyAtStart.setting = ProxyAtStart.of(dataStore[ProxyEnabledKey], dataStore[ProxyTypeKey], dataStore[ProxyUrlKey])
        if (dataStore[ProxyEnabledKey] == true) {
            // Read as the settings page reads it, so an address typed the way proxy apps give it
            // works. Without one it can use, none typed included, the app starts without the proxy
            // and says so in the listener's language: it was an English toast.
            val proxy = ProxyAddress.parse(dataStore[ProxyUrlKey])?.let { address ->
                runCatching { Proxy(dataStore[ProxyTypeKey].toEnum(defaultValue = Proxy.Type.HTTP), address) }
                    .onFailure(::reportException)
                    .getOrNull()
            }
            if (proxy != null) {
                YouTube.proxy = proxy
                // And for everything else the app fetches, covers and downloads to a folder
                // included, which went round it (#68); the home network stays direct.
                ProxySelector.setDefault(AppProxySelector(proxy))
            } else Toaster.show(this, R.string.proxy_not_used_at_start, Toast.LENGTH_LONG)
        }

        if (dataStore[UseLoginForBrowse] != false) {
            YouTube.useLoginForBrowse = true
        }

        // A visitorData the player had to take from a /player answer, because the fetch below
        // failed or left something unusable. Saved, so the next launch has one and does not
        // fetch (and fail) again.
        YTPlayerUtils.onVisitorDataFound = { found ->
            GlobalScope.launch { dataStore.edit { it[VisitorDataKey] = found } }
        }
        // Which client served the last song, so the first one of this launch is asked of it and
        // not of one YouTube was refusing an hour ago. Read here, like the keys above, and not by
        // the player, which runs on every song. See StreamOrder.
        YTPlayerUtils.streamMemory = StreamOrder.decode(dataStore[StreamOrderKey])
        // The maintainer's playback block, from the document fetched last: see RemoteRoutes. It is
        // read again whenever the document is. Only a signed one, in date (SignedDocument).
        RemoteRoutes.read(
            dataStore[SignedNewsKey]?.takeIf { SignedDocument.inDate(it, System.currentTimeMillis()) },
            BuildConfig.VERSION_CODE,
            dataStore[LastPollFetchKey] ?: 0L,
        )
        YTPlayerUtils.warmIfTheWebClientServedLast()
        YTPlayerUtils.onStreamMemoryChanged = { changed ->
            GlobalScope.launch { dataStore.edit { it[StreamOrderKey] = changed } }
        }
        // The songs played from another id because YouTube no longer serves their own. See StandIns.
        StandInMemory.current = StandInMemory.decode(dataStore[StandInsKey])
        StandInMemory.onChanged = { changed ->
            GlobalScope.launch { dataStore.edit { it[StandInsKey] = changed } }
        }
        GlobalScope.launch {
            dataStore.data
                .map { it[VisitorDataKey] }
                .distinctUntilChanged()
                .collect { visitorData ->
                    YouTube.visitorData = visitorData
                        ?.takeIf { it != "null" } // Previously visitorData was sometimes saved as "null" due to a bug
                        ?: YouTube.visitorData().onFailure {
                            withContext(Dispatchers.Main) {
                                Toaster.show(this@App, "Failed to get visitorData.", LENGTH_SHORT)
                            }
                            reportException(it)
                        }.getOrNull()?.also { newVisitorData ->
                            dataStore.edit { settings ->
                                settings[VisitorDataKey] = newVisitorData
                            }
                        }
                }
        }
        // Where YouTube sees this connection, asked only on a phone that points to a country where
        // YouTube Music has no free plan (#68): see YouTubeRegion.
        GlobalScope.launch(Dispatchers.IO) { YouTubeRegion.refresh(this@App) }
        // What the switches under Library and content hide, read once here so that a queue started
        // straight away already follows them, then followed. See ContentFilter.
        ContentFilter.current = ContentFilter.of(dataStore.current)
        GlobalScope.launch {
            // And the songs the listener chose not to play, which the database keeps, only in a
            // build with the feature (DontPlay). None until it answers, and none if it fails: a
            // radio then brings them, which is how it was before.
            val dontPlay = if (!Unreleased.ARTIST_BLOCK) flowOf(DontPlay.NONE) else {
                EntryPointAccessors.fromApplication(this@App, WidgetEntryPoint::class.java).database()
                    .dontPlaySongs()
                    .map { DontPlay(it) }
                    .onStart { emit(DontPlay.NONE) }
                    .catch { e ->
                        Log.w(TAG, "Could not read the songs not to play", e)
                        emit(DontPlay.NONE)
                    }
            }
            combine(dataStore.data.map { ContentFilter.of(it) }, dontPlay) { filter, songs -> filter.copy(dontPlay = songs) }
                .distinctUntilChanged()
                .collect { ContentFilter.current = it }
        }
        // The AI filter: the setting and the listener's marks followed and, while it is on, the
        // songs they chose, which it never touches. Its list is read the first time it is on, so
        // with the setting Off, as it is by default, a launch reads nothing. See AiFilter.
        if (Unreleased.AI_FILTER) {
            GlobalScope.launch(Dispatchers.IO) {
                val list by lazy {
                    AiArtistList.load(this@App).also {
                        Log.d(TAG, "AI filter: ${it.ids.size} artists listed, built ${it.built}, ${it.unreadable} lines unread")
                    }
                }
                val database by lazy { EntryPointAccessors.fromApplication(this@App, WidgetEntryPoint::class.java).database() }
                // YouTube's own label on AI-made songs, asked about in the background only while the filter is on (AiLabels).
                AiFilter.onSeen = AiLabels::ask
                val labelsStarted = java.util.concurrent.atomic.AtomicBoolean(false)
                dataStore.data
                    .map { if (AiFilter.modeOf(it) == AiFilterMode.OFF) AiFilter() else AiFilter.of(it, list.ids, emptySet()) }
                    .distinctUntilChanged()
                    .flatMapLatest { filter ->
                        if (!filter.isOff && labelsStarted.compareAndSet(false, true)) {
                            AiLabels.start(this, dataStore[AiLabelledSongsKey].orEmpty()) { kept ->
                                launch { dataStore.edit { it[AiLabelledSongsKey] = kept } }
                            }
                        }
                        if (filter.isOff) flowOf(filter)
                        else combine(database.chosenSongIds(), AiLabels.labelled) { chosen, labelled -> filter.copy(chosenSongs = chosen.toHashSet(), labelled = labelled) }
                            // Not knowing what the listener chose, it hides nothing rather than risk their songs.
                            .catch { e ->
                                Log.w(TAG, "AI filter: could not read the songs the listener chose, so it hides nothing", e)
                                emit(AiFilter())
                            }
                    }
                    .distinctUntilChanged()
                    .collect { AiFilter.current = it }
            }
        }
        GlobalScope.launch {
            dataStore.data
                .map { it[DataSyncIdKey] }
                .distinctUntilChanged()
                .collect { dataSyncId ->
                    YouTube.dataSyncId = dataSyncId?.let {
                        /*
                         * Workaround to avoid breaking older installations that have a dataSyncId
                         * that contains "||" in it.
                         * If the dataSyncId ends with "||" and contains only one id, then keep the
                         * id before the "||".
                         * If the dataSyncId contains "||" and is not at the end, then keep the
                         * second id.
                         * This is needed to keep using the same account as before.
                         */
                        it.takeIf { !it.contains("||") }
                            ?: it.takeIf { it.endsWith("||") }?.substringBefore("||")
                            ?: it.substringAfter("||")
                    }
                }
        }
        GlobalScope.launch {
            dataStore.data
                .map { it[InnerTubeCookieKey] }
                .distinctUntilChanged()
                .collect { cookie ->
                    // Signed in again, or out: a refusal of the old sign-in no longer holds (WhyStopped).
                    YouTubeTrouble.signInChanged()
                    // And a radio asks YouTube Music as the account again (RadioLadder).
                    com.dd3boh.outertune.playback.RadioAnswers.forget()
                    try {
                        YouTube.cookie = cookie
                    } catch (e: Exception) {
                        // we now allow user input now, here be the demons. This serves as a last ditch effort to avoid a crash loop
                        Log.e(TAG, "Could not parse cookie. Clearing existing cookie. ${e.message}")
                        forgetAccount(this@App)
                    }
                }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val cacheSize = dataStore[MaxImageCacheSizeKey]

        // will crash app if you set to 0 after cache starts being used
        if (cacheSize == 0) {
            return ImageLoader.Builder(this)
                .components {
                    add(CoilBitmapLoader.Factory(this@App))
                    add(LocalArtworkPathKeyer())
                    // The pictures of the news, each checked against the hash its signed document gives.
                    add(CheckedPictureFetcher.Factory(cacheDir.resolve(CheckedPictures.FOLDER)))
                    add(CheckedPictureKeyer())
                    // The Recap's covers for songs that may have none (RecapMadeCover).
                    add(RecapCoverFetcher.Factory(this@App))
                    add(RecapMadeCoverKeyer())
                // A downloaded song's kept cover, served from the app's own storage: see DownloadCovers.
                add(DownloadCovers.Interceptor(filesDir))
                }
                // Covers fade in, and are there at once with animations off (CoverFade).
                .transitionFactory(CoverFade())
                .allowHardware(false)
                .memoryCache {
                    MemoryCache.Builder()
                        .maxSizePercent(context, 0.3)
                        .build()
                }
                .diskCachePolicy(CachePolicy.DISABLED)
                .build()
        }

        return ImageLoader.Builder(this)
            .components {
                add(CoilBitmapLoader.Factory(this@App))
                add(LocalArtworkPathKeyer())
                // The pictures of the news, each checked against the hash its signed document gives.
                add(CheckedPictureFetcher.Factory(cacheDir.resolve(CheckedPictures.FOLDER)))
                add(CheckedPictureKeyer())
                // The Recap's covers for songs that may have none (RecapMadeCover).
                add(RecapCoverFetcher.Factory(this@App))
                add(RecapMadeCoverKeyer())
                // A downloaded song's kept cover, served from the app's own storage: see DownloadCovers.
                add(DownloadCovers.Interceptor(filesDir))
            }
            // Covers fade in, and are there at once with animations off (CoverFade).
            .transitionFactory(CoverFade())
            // Hardware bitmaps left ON deliberately. This used to be allowHardware(false) globally,
            // which forced every image into the Java heap as ARGB_8888. That was survivable while
            // the player drew a 120px thumbnail, but artwork is now requested at the size it is
            // actually drawn, and a 1152px cover is 5.06 MB of heap. The memory cache is 30% of a
            // 192 MB heap, so it went from holding roughly a thousand covers to eleven, and every
            // new track evicted the list thumbnails behind it, which is why artwork started
            // reloading constantly.
            //
            // Nothing is lost by removing it: all three places that actually read pixels back
            // already pass allowHardware(false) on their own request, and must keep doing so.
            //   MainActivity.kt  extractThemeSource
            //   Player.kt        extractGradientColors
            //   SessionBitmapLoader, whose output is parcelled to the media session
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.3)
                    .build()
            }
            .diskCache(
                // Local images should bypass with DataSource.DISK
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil"))
                    .maxSizeBytes((cacheSize ?: 512) * 1024 * 1024L)
                    .build()
            )
            .build()
    }

    companion object {
        lateinit var instance: App
            private set

        fun forgetAccount(context: Context) {
            runBlocking {
                context.dataStore.edit { settings ->
                    settings.remove(InnerTubeCookieKey)
                    settings.remove(VisitorDataKey)
                    settings.remove(DataSyncIdKey)
                    settings.remove(AccountNameKey)
                    settings.remove(AccountEmailKey)
                    settings.remove(AccountChannelHandleKey)
                    settings.remove(AccountChannelsKey)
                    // The last sync times belong to the account that is going. Left behind,
                    // they held the next account's first sync back behind the old one's
                    // cooldowns, up to half an hour.
                    listOf(
                        LastFullSyncKey, LastLikeSongSyncKey, LastLibSongSyncKey, LastAlbumSyncKey,
                        LastArtistSyncKey, LastPlaylistSyncKey, LastRecentActivitySyncKey,
                    ).forEach { settings.remove(it) }
                }
            }
            // The sign-in page keeps the same session in the web view's own cookies, which are
            // not the app's to forget above: they stayed on the phone until that page was next
            // opened. On the main thread, where the web view's parts are at home, and a phone
            // with no web view has none to clear.
            Handler(Looper.getMainLooper()).post {
                runCatching {
                    val cookies = CookieManager.getInstance()
                    cookies.removeAllCookies { cookies.flush() }
                }
            }
        }
    }
}