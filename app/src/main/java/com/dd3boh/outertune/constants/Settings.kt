package com.dd3boh.outertune.constants

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import com.dd3boh.outertune.R

/*
---------------------------
Appearance & interface
---------------------------
 */
enum class DarkMode {
    ON, OFF, AUTO
}

/**
 * LIVING is the blurred cover moving with the music (ui/player/LivingBackground.kt). It is offered
 * and drawn only where Unreleased.LIVING_BACKGROUND says so; anywhere else it counts as the default.
 */
enum class PlayerBackgroundStyle {
    FOLLOW_THEME, GRADIENT, BLUR, LIVING
}

/**
 * What Living blur is coloured from. MAIN is the cover's main colours, one to each range of the
 * music: the cover is a palette. COVER is the cover itself, each patch the colour of its part of
 * it: the cover is the picture, blurred.
 */
enum class LivingColours {
    MAIN, COVER
}

/**
 * The buttons around the player's title and transport controls.
 *
 * CLASSIC is the three round buttons beside the title: sleep timer, like and the menu. CONNECTED
 * puts share and like together beside the title and adds a row under the controls for lyrics, the
 * sleep timer and the menu. CLASSIC is the default because it is what the player has always looked
 * like; the other is there for anyone who wants lyrics and share without opening the menu.
 */
enum class PlayerButtonsStyle {
    CLASSIC, CONNECTED
}

/**
 * Where the Quick picks row gets its songs, and nothing else.
 *
 * YOUTUBE is the shelf YouTube Music puts at the top of its own home feed, picked for your account.
 * LIBRARY builds the row locally instead, out of songs related to what you have played, ranked by
 * how many of your recent plays point at each one.
 *
 * This governs one row. The rest of the home screen, YouTube's carousels and "Similar to" rows and
 * mood tiles, is unaffected either way.
 *
 * YOUTUBE is the default, and falls back to the library row on its own whenever YouTube sends no
 * such shelf, which is every signed-out session.
 */
/**
 * Whether playback may use the signed-in account, and when.
 *
 * Every client in the playback chain is anonymous: ANDROID_VR_NO_AUTH, VISIONOS and IOS all
 * declare loginSupported = false, so InnerTube never attaches the cookie even though /player asks
 * it to and the account is right there. That is fine almost always, and it is wrong in two cases.
 *
 * A song YouTube age gates will not play for anyone anonymous, including a listener whose own
 * account is perfectly entitled to it. And when YouTube starts refusing the address outright, an
 * anonymous request is the one thing it is refusing, so repeating it is both useless and the
 * reason the refusal lasts.
 *
 * This is not a way past the age gate. An authenticated request succeeds only if the account
 * behind it is allowed the song, which is the whole point: it asks on behalf of a real listener
 * rather than pretending to be a client the check does not apply to.
 */
/**
 * Whether the far end of the queue may change while it is not being looked at.
 *
 * Half of this listener's plays are six or more songs deep in an autoplay chain, and that band
 * skips hardest: a radio page is fetched once, when the queue runs low, and then played to the end
 * whatever happens in between. Twenty minutes later the listener has moved on and the queue has
 * not.
 *
 * Only a radio or a mix changes, whatever the value: a queue the app keeps filling, whose queue
 * has a seed for its next page (MultiQueueObject.playlistId). A playlist, an album or a list put
 * together by hand plays exactly as it was chosen. Since 0.12 the setting is a switch ([isOn]), and
 * the two values that were on are both kept as they are stored, so nothing has to be migrated and
 * an older version still reads them.
 */
enum class AdaptiveQueueMode {
    /** The queue is exactly what was put in it. */
    OFF,

    /** On: radios and mixes keep up to date. The default. */
    AUTOPLAY_ONLY,

    /**
     * On, as [AUTOPLAY_ONLY] is. Before 0.12 it meant any queue, a playlist or an album included;
     * a listener who chose it then gets radios and mixes kept up to date, and the rest as chosen.
     */
    ALWAYS,
}

/** Whether radios and mixes keep up to date: every value but [AdaptiveQueueMode.OFF]. */
val AdaptiveQueueMode.isOn: Boolean get() = this != AdaptiveQueueMode.OFF

/**
 * What, if anything, the audio chain does to the stereo it is given.
 *
 * Two different things wear the name "spatial audio" and only one of them works on any given
 * phone, so this is a choice rather than a switch. [HEADPHONES] is done here, in the app, and
 * therefore works everywhere; [SURROUND] hands the job to the phone and works only where the
 * phone is willing to do it, which on this one it is not.
 */
enum class SpatialAudioMode {
    /** The recording as it was mixed. */
    OFF,

    /**
     * Render the stereo as two loudspeakers in front of the listener, in the app.
     *
     * The mix comes off the line between the ears, where headphones otherwise pin it. Nothing
     * outside InterTune is involved, so nothing outside InterTune can decline.
     */
    HEADPHONES,

    /**
     * Invent a 5.1 signal and let the phone's own spatialiser render it.
     *
     * Works on hardware whose spatialiser is actually on, which is worth having for anyone whose
     * is. It is not on here: Samsung routes it through Dolby and keeps it switched off, so on
     * this phone the six channels are folded straight back down and nothing happens.
     */
    SURROUND,
}

/**
 * How hard the renderer guesses ahead of the listener's head.
 *
 * Needed because the sound is old by the time it arrives. Bluetooth alone puts a fifth of a second
 * between the renderer and the ears, which is past the point most people notice the soundstage
 * lagging behind them, so the only way to feel immediate is to aim at where the head is going
 * rather than where it was. Guessing costs accuracy at the end of a movement, where a turn slows
 * down and the guess does not, so this is a preference rather than a setting with a right answer.
 */
enum class HeadTrackingResponse {
    /** Follow the head, do not anticipate. Never overshoots, always feels a beat behind. */
    SMOOTH,

    /** Take about half the gap. */
    BALANCED,

    /** Take most of it. Immediate, at the cost of a small swing back when you stop turning. */
    QUICK,

    /**
     * Take all of it, react to the turn as it starts, and allow a large lead.
     *
     * The stage arrives with the head at the cost of visibly overshooting the end of a fast turn
     * and settling back. Some people never notice that and some cannot unhear it, which is why it
     * is an option rather than the default.
     */
    INSTANT,
}

enum class PlaybackAuthMode {
    /** Never send the account with playback. What the app did before this existed. */
    NEVER,

    /** Only once the anonymous clients have failed, or while YouTube is refusing us. */
    WHEN_REFUSED,

    /** Ask as the account from the start. */
    ALWAYS,
}

enum class QuickPicksSource {
    /** YouTube's own row for the account, or the library row when signed out. */
    YOUTUBE,
    /** The classic query: songs related to what has been played. */
    LIBRARY,
    /** InterTune's own engine: seeds, five lanes, and a score that learns. Experimental. */
    ENGINE,
    /** Try both: the engine's cards and the other source's, drawn alternately, so the ledger can say which get played. */
    COMPARE,
    /** No Quick picks row at all. */
    OFF,
    ;

    companion object {
        /** The sources a listener may choose in this release. See [Unreleased]. */
        fun offered(): List<QuickPicksSource> =
            if (Unreleased.ENGINE) entries else entries.filter { it != ENGINE && it != COMPARE }
    }
}

/**
 * The chosen source, or the default when what is stored is not on offer.
 *
 * A canary build can leave [QuickPicksSource.ENGINE] in the settings of a release that does not
 * offer it. Without this the row would quietly be the engine's with no way to see or change that.
 */
fun QuickPicksSource.orOffered(): QuickPicksSource =
    if (this in QuickPicksSource.offered()) this else QuickPicksSource.YOUTUBE

/**
 * Whether Quick picks drawn from this source has the row of chips above it: only the engine's two
 * do. Home also takes the chips away while the engine has fallen back to another row, which is
 * known to Home alone and for that visit only.
 */
val QuickPicksSource.hasChips: Boolean
    get() = this == QuickPicksSource.ENGINE || this == QuickPicksSource.COMPARE

/**
 * Notes, as setup opens, whether this install has ever been through it.
 *
 * [OobeStatusKey] is missing only on an install that never has: the first Next writes it, and so
 * do finishing and the configurator in Developer. It cannot answer the question as setup finishes,
 * because by then it holds the page setup finished on, 0 after Skip on the welcome page and the
 * last page after Done, whoever is finishing. So the answer is kept in [FirstSetupKey] until then.
 * Setup opening again part way through, after a rotation or a restart, leaves it as it was.
 */
fun markFirstSetup(prefs: MutablePreferences) {
    if (prefs[OobeStatusKey] == null) prefs[FirstSetupKey] = true
}

/**
 * What a new install starts with, written once as setup finishes, whether it is completed or
 * skipped.
 *
 * Best recommendations is the Quick picks source for somebody new, meaning an install that had
 * never been through setup when it opened ([markFirstSetup]). Anybody updating went through setup
 * on an earlier version and keeps what they had, which for most is YouTube Music by default, and so
 * does anybody running setup again from Developer. A source chosen on the way through setup is
 * never overridden. A backup restored from setup brings its own settings instead.
 */
fun applyNewInstallDefaults(prefs: MutablePreferences) {
    val firstSetup = prefs[FirstSetupKey] == true
    prefs.remove(FirstSetupKey)
    // Setup's sign-in page says what signing in can cost, so nobody who has been through setup is
    // told again in a dialog. Skipped before that page, there is no account yet, and the way in
    // from Settings says it too.
    prefs[AccountNoticeSeenKey] = true
    if (firstSetup && prefs[QuickPicksSourceKey] == null && QuickPicksSource.ENGINE in QuickPicksSource.offered()) {
        prefs[QuickPicksSourceKey] = QuickPicksSource.ENGINE.name
    }
}

/** The size of the song cache a new install starts with, in MB. See [NewInstallSongCache]. */
const val NEW_INSTALL_SONG_CACHE_MB = 256

/**
 * A new install starts with a song cache of 256 MB, so that going back, playing a song again and
 * repeat one take the song from the phone instead of streaming it all over again.
 *
 * Written as the settings are first read, when they hold nothing at all: a new install, or one
 * whose data was cleared. That is before anything can read the size, AppModule's evictor included,
 * which is built with it once per run, so the cache works from the first song. Not as setup
 * finishes ([applyNewInstallDefaults]): by then the cache was built off, and setup's own page for
 * the cache would have shown Off. An install that has settings is left as it is: a size it picked
 * stays, and one it never picked still reads as 0, off, as it always did.
 */
object NewInstallSongCache : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) = currentData.asMap().isEmpty()

    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.toMutablePreferences()
            .apply { this[MaxSongCacheSizeKey] = NEW_INSTALL_SONG_CACHE_MB }
            .toPreferences()

    override suspend fun cleanUp() = Unit
}

/** Where the engine's similar songs come from. Read it through similarSourceOf, never directly. */
enum class SimilarSource {
    /** Both lists, with the similar-song places shared by how the listener takes to each. */
    BOTH,
    /** YouTube's related lists alone, which is what every build without a Last.fm key does. */
    YOUTUBE,
    /**
     * Last.fm's similar tracks, with YouTube's list for a song Last.fm has none for. With Unreleased.LB_SIMILAR,
     * ListenBrainz's similar recordings in their place: the second source, whichever it is (similarSourceOf).
     */
    LASTFM,
}

enum class LibraryViewType {
    LIST, GRID;

    fun toggle() = when (this) {
        LIST -> GRID
        GRID -> LIST
    }
}

enum class LyricsPosition {
    LEFT, CENTER, RIGHT
}

const val DEFAULT_ENABLED_TABS = "HSFM"
/** The Library's chips before anyone arranges them: Albums, Artists, Playlists and Offline (the songs the cache keeps), on by default since 9 Dec 2026, being a simple chip. */
const val DEFAULT_ENABLED_FILTERS = "ARPC"

/*
---------------------------
Sync
---------------------------
 */

enum class SyncMode {
    RO, RW, // USER_CHOICE
}

enum class SyncConflictResolution {
    ADD_ONLY, OVERWRITE_WITH_REMOTE, // OVERWRITE_WITH_LOCAL, USER_CHOICE
}

// when adding an enum:
// 1. add settings checkbox string and state
// 2. add to DEFAULT_SYNC_CONTENT
// 3. add to encode/decode
// 4. figure out if it's necessary to update existing user's keys
enum class SyncContent {
    ALBUMS,
    ARTISTS,
    LIKED_SONGS,
    PLAYLISTS,
    PRIVATE_SONGS,
    RECENT_ACTIVITY,
    NULL
}

/**
 * A: Albums
 * R: Artists
 * P: Playlists
 * L: Liked songs
 * S: Library (privately uploaded) songs
 * C: Recent activity
 * N: <Unused option>
 */
val syncPairs = listOf(
    SyncContent.ALBUMS to 'A',
    SyncContent.ARTISTS to 'R',
    SyncContent.PLAYLISTS to 'P',
    SyncContent.LIKED_SONGS to 'L',
    SyncContent.PRIVATE_SONGS to 'S',
    SyncContent.RECENT_ACTIVITY to 'C'
)

/**
 * Converts the enable sync items list (string) to SyncContent
 *
 * @param sync Encoded string
 */
fun decodeSyncString(sync: String): List<SyncContent> {
    val charToSyncMap = syncPairs.associate { (screen, char) -> char to screen }

    return sync.toCharArray().map { char -> charToSyncMap[char] ?: SyncContent.NULL }
}

/**
 * Converts the SyncContent filters list to string
 *
 * @param list Decoded SyncContent list
 */
fun encodeSyncString(list: List<SyncContent>): String {
    val charToSyncMap = syncPairs.associate { (sync, char) -> char to sync }

    return list.distinct().joinToString("") { sync ->
        charToSyncMap.entries.first { it.value == sync }.key.toString()
    }
}


/*
---------------------------
Local scanner
---------------------------
 */

enum class ScannerImpl {
    MEDIASTORE,
    TAGLIB,
    FFMPEG_EXT,
}

/**
 * Specify how strict the metadata scanner should be
 */
enum class ScannerMatchCriteria {
    LEVEL_1, // Title only
    LEVEL_2, // Title and artists
    LEVEL_3, // Title, artists, albums
}

enum class ScannerM3uMatchCriteria {
    LEVEL_1, // Title only
    LEVEL_2, // Title and artists
    LEVEL_0, // Do not compare, assume it is a match
    // TODO: Do albums for m3u if that even is a thing
}


/*
---------------------------
Player & audio
---------------------------
 */
enum class SeekIncrement(val millisec: Int, val second: Int) {
    OFF(0, 0), FIVE(5000, 5), TEN(10000, 10), FIFTEEN(15000, 15), TWENTY(20000, 20);

    companion object {
        fun getString(context: Context, seekIncrement: SeekIncrement) =
            when(seekIncrement) {
                OFF -> context.getString(androidx.compose.ui.R.string.state_off)
                else -> context.resources.getQuantityString(R.plurals.second, seekIncrement.second, seekIncrement.second)
            }

    }
}
enum class AudioQuality {
    /**
     * The largest stream on offer, whatever it costs.
     *
     * Not lossless, and deliberately not named as though it were. YouTube Music serves no lossless
     * audio at all: the ceiling is 256 kbps AAC on a premium account and about 160 kbps Opus
     * otherwise. This tier takes that ceiling rather than promising something the source does not
     * have.
     */
    MAX,
    AUTO, HIGH, LOW
}

/**
 * What a download is fetched at (Unreleased.DOWNLOAD_QUALITY), stored by name under
 * DownloadQualityKey. [SAME] follows Audio quality, as every download did before the setting; the
 * others are the tiers of [AudioQuality] of the same name. Auto is not among them: it follows the
 * connection, and a download may run on Wi-Fi hours after it was asked for.
 *
 * @param tier the quality a download asks for, or null for [SAME]: whatever playback is set to.
 */
enum class DownloadQuality(val tier: AudioQuality?) {
    SAME(null),
    MAX(AudioQuality.MAX),
    HIGH(AudioQuality.HIGH),
    LOW(AudioQuality.LOW),
}

/**
 * The file a download in the download folder is saved as (Unreleased.DOWNLOAD_FORMATS), stored by
 * name under DownloadFormatKey. [ORIGINAL] is what DOWNLOAD_FILES makes: the Opus or the AAC YouTube
 * sent, rewrapped and never encoded again, the best quality there is. The others are converted on
 * the phone after the download (SongConverter).
 *
 * @param extension the file's extension, or null for [ORIGINAL], which is an .opus or an .m4a by
 *   what was sent.
 * @param mimeType what the extension stands for, or null for [ORIGINAL].
 * @param encoder what makes the file ([Encoder.NONE] for [ORIGINAL]: nothing is encoded).
 */
enum class DownloadFormat(val extension: String?, val mimeType: String?, val encoder: Encoder) {
    ORIGINAL(null, null, Encoder.NONE),
    MP3("mp3", "audio/mpeg", Encoder.LAME),
    M4A("m4a", "audio/mp4", Encoder.AAC),
    FLAC("flac", "audio/flac", Encoder.FLAC),
    WAV("wav", "audio/x-wav", Encoder.WAV);

    /** What makes the file: see [DownloadFormat.encoder]. */
    enum class Encoder {
        /** Nothing: the stream YouTube sent is rewrapped. */
        NONE,

        /** LAME's Java port, jump3r (Mp3Encoder): Android has no MP3 encoder. */
        LAME,

        /** MediaCodec's AAC encoder (AacFileEncoder). */
        AAC,

        /** A FLAC writer of the app's own (FlacFileEncoder). */
        FLAC,

        /** 16-bit PCM in a RIFF file (WavFileEncoder). */
        WAV,
    }

    /** Lossy formats made by encoding have a Bitrate to choose: MP3 and M4A (AAC). */
    val hasBitrate: Boolean get() = this == MP3 || this == M4A
}

/**
 * The bitrate of an MP3 or an M4A (AAC) a download is converted to (Unreleased.DOWNLOAD_FORMATS),
 * stored by name under DownloadBitrateKey. [AUTO] follows the stream each song was downloaded as
 * (AudioBitrate.auto); the others are fixed rates in kilobits a second.
 */
enum class DownloadBitrate(val kbps: Int?) {
    AUTO(null),
    K128(128),
    K192(192),
    K256(256),
    K320(320),
}

/**
 * How much the app does while music plays (Battery use). FULL is the app as it always was,
 * BALANCED everyone's default, SAVER the least. What each one turns down is in
 * playback/BatteryUse.kt; the order here is the order of the choices.
 */
enum class BatteryMode {
    FULL, BALANCED, SAVER
}

/*
---------------------------
Library & Content
---------------------------
 */


enum class LikedAutodownloadMode {
    OFF, ON, WIFI_ONLY
}


/*
---------------------------
Misc preferences not bound
to settings category
---------------------------
 */
enum class SongSortType {
    CREATE_DATE, MODIFIED_DATE, RELEASE_DATE, NAME, ARTIST, PLAY_COUNT
}

/**
 * What the folders in the Folders tab go by, apart from what their songs go by (FolderSongSortType):
 * only what means something for a folder. A date is the newest among the songs under it.
 */
enum class FolderSortType {
    NAME, CREATE_DATE, MODIFIED_DATE, RELEASE_DATE
}

enum class FolderSongSortType {
    CREATE_DATE, MODIFIED_DATE, RELEASE_DATE, NAME, ARTIST, PLAY_COUNT, TRACK_NUMBER
}

enum class PlaylistSongSortType {
    CUSTOM, NAME, ARTIST, ADDED_DATE, MODIFIED_DATE, RELEASE_DATE
}

enum class ArtistSortType {
    CREATE_DATE, NAME, SONG_COUNT, CUSTOM
}

enum class ArtistSongSortType {
    CREATE_DATE, NAME
}

enum class AlbumSortType {
    CREATE_DATE, NAME, ARTIST, YEAR, SONG_COUNT, LENGTH, CUSTOM
}

enum class PlaylistSortType {
    CREATE_DATE, NAME, SONG_COUNT, CUSTOM
}

enum class LibrarySortType {
    CREATE_DATE, NAME, CUSTOM
}

enum class SongFilter {
    LIBRARY, LIKED, DOWNLOADED
}

enum class ArtistFilter {
    LIBRARY, LIKED, DOWNLOADED
}

enum class AlbumFilter {
    LIBRARY, LIKED, DOWNLOADED
}

enum class PlaylistFilter {
    LIBRARY, DOWNLOADED
}

enum class SearchSource {
    LOCAL, ONLINE
}

enum class Speed {
    SLOW, MEDIUM, FAST;

    fun toLrcRefreshMillis(): Long =
        when (this) {
            SLOW -> 125
            MEDIUM -> 33
            FAST -> 16
        }
}
