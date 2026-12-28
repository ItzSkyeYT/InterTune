# What InterTune adds

OuterTune 0.10.1 already had local files, downloads, account sync, synced lyrics, multiple queues and Android Auto. This is what InterTune adds on top. Fixes apply to everyone. New settings start off, except where a line below says otherwise.

## Playback

- **Songs play all the way through.** Upstream 0.10.1 stops every YouTube track 30 to 60 seconds in with `Source error (2004): Response code: 403` ([#1284](https://github.com/OuterTune/OuterTune/issues/1284), [#1282](https://github.com/OuterTune/OuterTune/issues/1282)). Streams and downloads now come from a client YouTube still serves in full. [Why](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/403.md)
- **Use my account to play.** When YouTube refuses a song without an account, playback can also ask as you, if you are signed in: never, only when a song is refused (the default), or always. Whether YouTube honours it for age-restricted songs is not confirmed yet.
- **The "not a bot" block is handled rather than displayed.** It is YouTube rate limiting your connection and cannot be fixed from the app, but InterTune now says in words what is happening and stops background downloads and syncs from hammering it.
- **Playback no longer hangs until a force stop.** A token request with no time limit, and a "Wait to reconnect" that never gave up, both used to hold a song for good. The wait now has a limit, and the reconnect tries again on a timer.
- **Play starts on the first tap** after the app has been left alone. It used to take up to three.
- **Fade between tracks**, from 2 to 12 seconds. Songs do not overlap, so it is not a crossfade, and songs from one album play straight through.
- **The sleep timer fades out** (on by default) instead of cutting off. It stops the music after some minutes, at a clock time, or at the end of the song, the album or the queue, and can let the song finish. Its notification counts down, with +5 min, +15 min and Stop. It's in the player's three-dot menu, and Pinned buttons can put it on the player.
- **Listen together** (Android 8 and later): start a room, and friends with InterTune 0.13 join with its code, a link or a QR code. Everyone hears the same song at the same time, each phone streaming it from YouTube Music. Guests listen, can mute their own phone and can add songs. The host can give someone control, or let everyone control the music. Rooms talk through public relays, and every message is encrypted with the room code. What others play in a room never changes your recommendations.
- **Casting** to Chromecasts, AirPlay speakers, DLNA TVs and speakers, and FCast receivers on your Wi-Fi. Speakers that only take uncompressed audio work too. HomePods, newer Apple TVs and Macs aren't listed, as they don't play what InterTune sends.
- **Albums carry on into a radio** when they end, while Auto load more songs is on (it is by default). Playlists end where they end.
- **A radio YouTube Music refuses still plays**: InterTune asks for it other ways, then picks songs from your own listening and says so in the queue.
- **Keep radios up to date** (on by default): skip, finish or like songs, and the rest of a radio or a mix adjusts to match. The next few songs stay put, and playlists and albums never change.
- **The queue**: swipe a song out and Undo brings it back, remove several at once, and the song playing stays in sight in a long queue.
- **Let other apps play at the same time**, for music over a video. The cost is that InterTune then stops lowering itself for navigation prompts and alarms. Android still mutes it for calls.
- **Highest available audio quality**, and a readout of the codec, bitrate and sample rate actually playing. Raising the quality fetches songs cached at a lower one again the next time they play. Songs cached before 0.11 are left as they are.

## Recommendations

- **Best recommendations (experimental)**, a Quick picks source built on the phone from how you listen: what you finish, skip, search for, like and come back to. It learns from the cards you play and the ones you pass over. A new install starts on it; an update keeps the source you had.
- **Why these?** Tap the Quick picks heading to see the songs the row was built around. A line under each card (on by default) says what put it there, and a long press offers Not this song, Less of this artist or Never this artist (recommendations).
- **Adventurousness and Familiarity dials**, and context chips for Discover, Favourites, Focus, Chill and Party. Discover shows only songs you have never heard. They steer the row while Quick picks is on Best recommendations or Try both.
- **Quick picks leans toward**: Auto, or most of the row for one kind of song: artists you keep coming back to, things you loved and forgot about, or songs that fit what you are playing now.
- **Try both (experimental)** mixes Best recommendations with the YouTube Music or library row, card for card, so you can compare them.
- **Discover something new** (on by default) is a second row of songs you have never played.
- **Similar songs from Last.fm** as well as YouTube, if you say yes when asked, until 1 December 2026. From that day Last.fm wants a paid plan for them, so similar songs come from YouTube alone. Until you answer, nothing is sent to Last.fm.
- **Don't play this song** keeps a song, and other uploads of it, out of radios and autoplay. It stays in your playlists, greyed out, and still plays when you pick it. **Block artist** takes an artist out of InterTune altogether, and Settings > Library and content > Blocked artists brings them back.
- **How it's doing**, under Settings > Recommendations, shows how often you play what each source puts in front of you, and what the engine has learned against where it started. Learning can be paused, reset or exported.
- **Quick picks that behaves.** It is YouTube's real Quick picks shelf rather than a shelf of hour-long mixes, pull to refresh brings songs that were not there before, and it never shows previews or, unless you lean it toward your artists, more than two songs by one artist.
- **Rank with your listening** and **Tidy Home rows** (both on by default) order the YouTube Music and library rows by what you tend to finish, and keep out what you just heard and other versions of one song.

## Song recognition

- **What's playing?** Tap the waveform in the search bar: Shazam names the song and InterTune finds it on YouTube Music to play or add. No account needed, and on headphones your own music keeps playing while it listens.
- **Keep listening** carries on in the background with the screen off, lists everything it hears, and can put every song it hears into one playlist. Your playlists also have a listen button to fill them with what is playing around you.
- **In Keep listening it knows which version is playing**: a sped-up or slowed edit by how fast it plays, and a mashup or remix rather than its pieces.
- **With no connection** it keeps the sound fingerprint, never the recording, and asks Shazam once you're back online. The songs are then in What you have heard.

## Sound

- **A ten-band equalizer**, with ready curves, or the one measured for your own headphones (AutoEq). AirPlay speakers get it too.
- **Spatial audio on any headphones.** The stereo mix plays through a pair of virtual speakers in front of you, using measured ear responses, with a stage width from 15 to 90 degrees.
- **Head tracking** (Android 13 and later), on headphones that report their orientation and a phone that passes it on (many phones do not): the music stays where it is when you turn your head. The settings say whether yours can.
- **Quieter as you walk away** (Android 12 and later, Bluetooth headphones): the volume falls as you leave the phone behind and comes back as you return.
- **Volume levelling that levels** ([#116](https://github.com/OuterTune/OuterTune/issues/116)), plus **Fix song volumes** for songs whose loudness data went missing. It can still only turn songs down, never up, and the volume slider now goes past 100%.
- **Varispeed** (Settings > Player and audio): the pitch follows the speed, like a record. Without it, Tempo and Pitch in the player's menu moves each on its own, the tempo 1% at a time between 90% and 110%.
- **Videos and podcasts YouTube dubs** play in the language they were made in.

## Player and look

- **A landscape player built for the shape of the screen.** Bigger artwork and controls, no system bars, and a queue arrow that stops swallowing the transport buttons ([#1133](https://github.com/OuterTune/OuterTune/issues/1133)). On tablets in landscape the queue sits beside the player.
- **Sharp artwork on the player.** YouTube covers there were fetched at 120px and stretched ([#1247](https://github.com/OuterTune/OuterTune/issues/1247)).
- **Liquid glass** (off by default): the bottom bar, mini player and player controls become frosted glass over whatever scrolls beneath them. The glass needs Android 13 or newer; older phones get the floating dock without it.
- **Living blur**, one of the player backgrounds: the cover's colours, moving with the music. Edit, on its sample in Look and feel, opens its colours, intensity and smoothing on the whole screen.
- **Player buttons**: Classic, or Connected, which puts cast, share and like together by the title, and lyrics and the menu in a row under the controls. Pinned buttons, in Look and feel, draws the player's bars as boxes to drag buttons into, and almost any entry of the player's menu can be one. The seekbar is the M3E one, and top bars float the way One UI 8 draws them.
- **Vibration**: Off, or five steps from faint to strong. It's on Strong until you change it, with its own feel for each button.
- **Three-dot menus**: hold any entry of one to choose what it shows.
- **Animations off**, a switch in Look and feel for older phones, and an **App language** of its own in Settings > Library and content.
- **Keypad phones and small screens.** The D-pad reaches every list, the player and the queue, and the player has a layout for a small screen or a floating window.

## Library

- **Automatic backups** of your library, playlists, settings and listening history to a folder you pick, from every 6 hours to once a year, keeping 1 to 20.
- **Liked songs can download themselves**, all at once or as you like them, and any download can wait for Wi-Fi. Un-liking keeps the download unless Remove the download with the like is on, and a song you downloaded yourself always stays.
- **Downloads you can keep.** Settings > Storage and downloads > Where downloads go is Inside the app, or In a folder, as ordinary files with their title, artist and cover for other apps and cars. File format can make them MP3, M4A, FLAC or WAV (a WAV can't hold a cover), Download quality is apart from what you stream, and Export to folder, in a song's menu, saves songs already on your phone.
- **Moving in from another app.** Import from another app, in Settings > Backup and restore, matches a playlist export from Spotify, Apple Music, Deezer, Tidal, Amazon Music, SoundCloud, Qobuz or any CSV of songs. Import from Metrolist, beside it, brings your likes, playlists, plays and edited lyrics over from a Metrolist backup.
- **Your own order and covers.** Custom order lets you drag your playlists, albums and artists, on the Library page too. Change cover gives a playlist its first song's cover, a photo, or the cover of one of its songs.
- **Saved twice**: when Liked songs, your library or a playlist holds a song more than once, a button beside Play and Shuffle lets you keep one copy of each, or all of them.
- **Songs on your phone** can be removed from your library, or a whole folder excluded, with Undo. The files stay. Open file location, in a song's menu, shows where a file is.
- **Save the queue as a playlist**, export every playlist as M3U in one go, and remove several songs from a playlist at once ([#1172](https://github.com/OuterTune/OuterTune/issues/1172)). M3U import finds the right track again ([#679](https://github.com/OuterTune/OuterTune/issues/679)).
- **Sync that does not lose things.** Read only sync no longer changes your YouTube Music account, a failed or partial sync no longer removes songs or playlists, and signing in no longer takes back likes you made while signed out.
- **Scrobbling to Last.fm, ListenBrainz or both.** You sign in on Last.fm's own page, so InterTune never sees your password, and paste your user token for ListenBrainz. Last.fm scrobbling stays free after 1 December 2026.
- **Lyrics** come from Better Lyrics (word by word), YouTube's captions, LRCLIB, KuGou and YouTube Music. Lyrics sources, in Settings > Lyrics, sets which are asked and in what order.
- **History** lists every song you heard for 2 seconds or more, by day, with the time each play started.
- **Stats that say something**: how much you listened against the period before, the hours you listen at, the song you played most in one day, and how often you played your top songs, artists and albums. Nothing leaves the phone.
- **InterTune Recap**, from 2 December: your year as a story, with the songs and artists you played most. Two of its slides, your number one song and your year on one card, can be shared, and its songs saved as a playlist. At the end you can seal a note that next year's Recap opens. Its banner stays at the top of Stats until the end of February, and leaves Settings two days after you open the Recap, or at the end of February if you never do.

## Home screen and Android Auto

- **A home screen widget**: what's playing with its controls, and a list under it such as Quick picks or Recently played. It works with the app closed, changes shape with its size, and each one is set up on its own, on the home screen or in Settings > Widgets.
- **"Hey Google, play"** in Android Auto plays the match from your library or YouTube Music, and a list started in the car becomes the queue. Automation apps that ask for a song by name reach InterTune too.

## Updates and privacy

- **Updates that arrive in the app** ([#502](https://github.com/OuterTune/OuterTune/issues/502), [#1046](https://github.com/OuterTune/OuterTune/issues/1046)). If you let it, InterTune checks GitHub and intertune.app, shows what changed, downloads the APK and hands it to Android, which still asks you to confirm every install.
- **News and questions, only if you say yes**: they come from GitHub, intertune.app and Cloudflare, or GitLab when those are down, and InterTune only believes what is signed with its own key.
- **Crash reports**: after a crash, InterTune offers to report it the next time it opens, to us with no account or on GitHub, with the error filled in. Report a problem, in Settings > About, does the same for anything else. Nothing is sent unless you choose.
- **An anonymous install count, only if you say yes**: once a day, a random name replaced every month, the app and Android versions, and whether it came from F-Droid. Nothing about what you listen to.
- **Opening your Recap is counted only if "Count this install" is on**, once a year. InterTune's counter gets the Recap's year and the app's version, and nothing about you or your listening. With it off, opening your Recap isn't counted.

Smaller repairs are listed in [docs/CHANGES.md](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/CHANGES.md#smaller-fixes), along with [what this does and does not answer upstream](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/CHANGES.md#upstream-issues), such as searching the word "null" crashing the app ([#1190](https://github.com/OuterTune/OuterTune/issues/1190)).

## Why it exists

Since August 2026 YouTube has required a GVS proof-of-origin token from the InnerTube clients upstream streams with. A client that owes a token and sends none gets a cold-start allowance of roughly 1 MB, then `403` for everything past it. **The allowance is on data, not time**, which is why the cutoff moves with audio quality: about 31 seconds at 256 kbps, about 60 at 136. Upstream wound down in early 2026 and says it is no longer in active development, and its [playback-errors megathread](https://github.com/OuterTune/OuterTune/issues/735) was closed as not planned in April, before this particular regression began. InterTune adds the `VISIONOS` client, which is exempt, and places it ahead of `IOS`. [The write-up, with the measurements](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/403.md). Not every 403 is this one. Songs YouTube will only play for an account ([#972](https://github.com/OuterTune/OuterTune/issues/972)) may still fail, and the "not a bot" block ([#1103](https://github.com/OuterTune/OuterTune/issues/1103)) is [explained](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/CHANGES.md#when-youtube-refuses-the-connection), not fixed.

That fix was about fifty lines in three files. InterTune has grown a long way past it since, and has a [Discord](https://discord.gg/68jmqhMjXk). It is present on F-Droid but updates are a bit slow.

InterTune is pinned to upstream `v0.10.1` and does not follow upstream forward; its own version numbers carry on from there and do not correspond to upstream releases. 0.10.1's portrait now-playing screen is the reason this fork is based on 0.10.1 at all, so its layout is kept, and new controls go beside the old ones rather than moving them. I use this daily, [issues](https://github.com/ItzSkyeYT/InterTune/issues) get read, and you should [expect playback to break again](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/403.md#expect-this-to-break-again) whenever YouTube changes something.
