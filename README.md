> [!CAUTION]
> From 2027, Google wants Android phones to install only apps from developers registered with it, even outside the Play Store. **[Keep Android Open](https://keepandroidopen.org/)**

<div align="center">

<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/intertune.svg" width="140" height="140" alt="InterTune">

# InterTune

<sub>InnerTune ∩ OuterTune</sub>

### YouTube Music and your own music, in one Android app

[![release](https://img.shields.io/github/v/release/ItzSkyeYT/InterTune?label=release&color=ed5564&labelColor=1b1f24)](https://github.com/ItzSkyeYT/InterTune/releases/latest)
[![downloads](https://img.shields.io/github/downloads/ItzSkyeYT/InterTune/total?color=ed5564&labelColor=1b1f24)](https://github.com/ItzSkyeYT/InterTune/releases)
[![discord](https://img.shields.io/badge/discord-join-5865f2?logo=discord&logoColor=white&labelColor=1b1f24)](https://discord.gg/68jmqhMjXk)
[![instagram](https://img.shields.io/badge/instagram-follow-e1306c?logo=instagram&logoColor=white&labelColor=1b1f24)](https://www.instagram.com/intertune.official/)
[![donors](https://img.shields.io/badge/donors-thank%20you-ed5564?labelColor=1b1f24)](#donors)
[![translated](https://hosted.weblate.org/widget/intertune/strings/svg-badge.svg)](https://hosted.weblate.org/engage/intertune/)
[![licence](https://img.shields.io/badge/licence-GPL--3.0-ed5564?labelColor=1b1f24)](https://github.com/ItzSkyeYT/InterTune/tree/visionos-fix/LICENSE)
[![keep android open](https://img.shields.io/badge/keep%20android-open-c62828?labelColor=1b1f24)](https://keepandroidopen.org/)

[Website](https://intertune.app) · [Download](#download) · [Features](#features) · [Good to know](#good-to-know) · [Roadmap](#roadmap) · [Wiki](https://github.com/ItzSkyeYT/InterTune/wiki) · [Discord](https://discord.gg/68jmqhMjXk) · [Instagram](https://www.instagram.com/intertune.official/) · [Contributors](#contributors) · [Donors](#donors) · [Privacy](https://intertune.app/privacy/)

</div>

InterTune is a free, open-source YouTube Music client for Android, forked from [OuterTune](https://github.com/OuterTune/OuterTune) (which came from [InnerTune](https://github.com/z-huang/InnerTune)). It plays YouTube Music and the music on your phone in one queue, works out recommendations on the phone from what you skip and like, casts to Chromecast, FCast, DLNA and AirPlay, lets friends listen together, shows synced lyrics, recognises songs and works in Android Auto. No ads, no tracking, no account needed.

> **Warning:** the "InterTune" apps on Google Play and on other APK sites are not this one: they are other companies' apps, with ads. Get InterTune only from this page, Obtainium, F-Droid, Orion Store or OpenAPK.

## Download

<div align="center">

[<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/badge_github.png" alt="Get it on GitHub" height="60">](https://github.com/ItzSkyeYT/InterTune/releases/latest)
[<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/badge_obtainium.png" alt="Get it on Obtainium" height="60">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.skye.intertune%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FItzSkyeYT%2FInterTune%22%2C%22author%22%3A%22ItzSkyeYT%22%2C%22name%22%3A%22InterTune%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%20%5C%22core-release%5C%22%7D%22%7D)<br>
[<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/badge_fdroid.svg" alt="Get it on F-Droid" height="60">](https://f-droid.org/packages/dev.skye.intertune/)
[<img src="https://raw.githubusercontent.com/RookieEnough/Orion-Store/refs/heads/main/assets/orion-badge.png" alt="Get it on Orion Store" height="60">](https://rookieenough.github.io/Orion-Data/redirect.html?id=intertune)
[<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/badge_openapk.png" alt="Get it on OpenAPK" height="60">](https://www.openapk.net/intertune/dev.skye.intertune/)

Android 7.0 or later. Once installed, InterTune can look for new versions and download them by itself, and Android asks for your OK before each install.

</div>

<details>
<summary><b>Android won't install it?</b></summary>

Google wants every Android app to come from a developer who sent them their ID. I won't do that, so from 2027 your phone will block InterTune until you tell it not to. In Brazil, Indonesia, Singapore and Thailand it has started, but so far only for apps from Google Play and some phone makers' stores. It won't matter where the APK comes from: GitHub, Obtainium and F-Droid will all get blocked the same way.

Pick whatever fits you:

| Your situation | What to do |
|---|---|
| Just a phone, and waiting a day is fine | Google's switch, steps below |
| Just a phone, but you want it now | [anyapk](https://github.com/sam1am/anyapk), which installs over wireless debugging (Android 11 or newer) |
| You already use Shizuku | Obtainium, with Settings > Installation method set to Shizuku. Updates go in by themselves |
| Rooted | Any root installer, or Shizuku started with root |
| You have a computer | `adb install` the APK, same as always |
| On a ROM without Google's apps (LineageOS, GrapheneOS...) | Nothing, this doesn't touch you |
| InterTune is already installed | It keeps working, only updates get stopped. Sort out one of the above before the next one |

Google's switch:

1. Settings > About phone, tap Build number 7 times
2. Open Developer options and turn on "Allow apps from unverified developers". It'll ask for your PIN and a restart
3. Wait 24 hours (Google's choice, not mine)
4. Go back to that same setting and finish. Pick "indefinitely", the 7 day one runs out after a week

You can switch Developer options back off after that and InterTune still updates.

On a Samsung, Auto Blocker stops installs as well. Turn it off for the install and back on after if you want.

</details>

## Screenshots

<div align="center">
<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/phoneScreenshots/01.jpg" width="24%" alt="Home">
<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/phoneScreenshots/02.jpg" width="24%" alt="Player">
<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/phoneScreenshots/03.jpg" width="24%" alt="Lyrics">
<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/phoneScreenshots/04.jpg" width="24%" alt="Library">
<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/phoneScreenshots/05.jpg" width="24%" alt="Album">
<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/phoneScreenshots/06.jpg" width="24%" alt="Artist">
<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/phoneScreenshots/07.jpg" width="24%" alt="Listen together">
<img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/phoneScreenshots/08.jpg" width="24%" alt="Import from another app">
</div>

## Features

<table>
<tr>
<td width="50%" valign="top">

**Playback**

- Listen together: friends hear the same song at the same time, from a code, a link or a QR
- Songs play to the end, with several ways round it when YouTube refuses a stream
- Songs YouTube gave a new id play again, or are set aside with the reason
- Fade between tracks
- A sleep timer that fades out, at a time or at the end of the song, the album or the queue
- Radios that learn from your skips and likes, and swap in fresh picks
- Cast to a Chromecast, an FCast receiver, a DLNA TV or an AirPlay speaker
- The highest audio quality available, with the real codec and bitrate shown

</td>
<td width="50%" valign="top">

**Sound**

- A ten-band equalizer: ready curves, or the one measured for your own headphones (AutoEq)
- Spatial audio on any headphones
- Head tracking where the phone allows it
- Quieter as you walk away from the phone, on Bluetooth headphones
- Volume levelling that works, and a volume slider that goes past 100%
- Varispeed: the pitch follows the speed, like a record

</td>
</tr>
<tr>
<td width="50%" valign="top">

**Recommendations**

- Best recommendations: Quick picks made on your phone from how you listen
- See why each song is there, and steer the row with dials and moods
- A second row of songs you have never played
- Don't play this song, or block an artist: radios and Shuffle never bring them back
- Quick picks without hour-long mixes or previews

</td>
<td width="50%" valign="top">

**Song recognition**

- What's playing? names the song around you, using Shazam, and finds it to play
- Keep listening runs in the background with the screen off
- It can fill a playlist with everything it hears
- It tells a sped-up edit or a remix from the original
- It works offline, and names the song once you're back online

</td>
</tr>
<tr>
<td width="50%" valign="top">

**Library**

- Import playlists from Spotify, Apple Music, Deezer, Tidal, Amazon Music, SoundCloud, Qobuz or a CSV file
- Bring your whole library over from Metrolist
- Your own music files beside YouTube Music
- Downloads for offline listening, which can wait for Wi-Fi
- Downloads as MP3, M4A, FLAC or WAV, with the title, artist and cover (a WAV can't hold the cover), at a quality of their own
- Export to folder, for songs already on your phone
- Your playlists, albums and artists in your own order
- Sync that never loses songs, and scrobbling to Last.fm, ListenBrainz or both
- Automatic backups, a history of every play, and stats that stay on your phone
- InterTune Recap, from 2 December: your year in music, worked out on your phone

</td>
<td width="50%" valign="top">

**Lyrics**

- Synced lyrics from Better Lyrics (word by word), YouTube's captions, LRCLIB and KuGou
- Choose which lyrics sources are used, and in what order
- Search for other lyrics, or edit them yourself
- Chinese lyrics found in either script
- A line in Latin letters under Japanese (romaji, kanji kept), Korean, Chinese, Russian and more, from Android 10

</td>
</tr>
<tr>
<td width="50%" valign="top">

**Look and feel**

- Liquid glass
- Material You colours from your wallpaper
- A player background that moves with the music
- Layouts for a phone on its side and for tablets
- A home screen widget
- Android Auto with "Hey Google, play"
- Arrange the player's buttons, choose what's in the three-dot menus, and how strongly the buttons vibrate
- A three-page setup, and a page of what is new after each update

</td>
<td width="50%" valign="top">

**Privacy**

- No ads and no tracking
- Updates come through the app and wait for your OK
- Crash reports only if you say yes
- An anonymous install count only if you say yes
- The first time you open each year's Recap is counted only if you turned on "Count this install": its year and the app's version are sent, and nothing about you or your listening

</td>
</tr>
</table>

Every change in detail, and why this fork exists: [docs/FEATURES.md](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/FEATURES.md)

## Good to know

- **Coming from OuterTune?** InterTune installs beside it, as `dev.skye.intertune`. Back up in OuterTune (Settings > Backup and restore) and restore the file here.
- **Signing in is optional.** There is a small chance that YouTube restricts or closes an account used with InterTune. The app works without one: only syncing with YouTube Music, and the few songs YouTube keeps for signed-in listeners, need it.
- **Listen together** needs Android 8 or newer, and InterTune 0.13 on every phone in the room.
- **Songs on your phone** need Android's Music and audio permission (Files and media, or Storage, before Android 13). If they don't show up or don't play, allow it for InterTune in Android's settings, choose your music folders in Settings > Local media > Configure scan locations, and tap Scan.
- **On Android 13 and newer**, InterTune asks once to show notifications, the first time you start a sleep timer, a download or a room. Without them you don't see the timer's countdown or a download's progress. You can allow them any time in Android's settings.
- **Last.fm scrobbling stays free** after 1 December 2026. Only Last.fm's similar songs need a paid plan from that day, so similar songs come from YouTube alone.
- **Why playback breaks in other apps**, and what InterTune does about it: [docs/403.md](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/403.md)
- **InterTune stands with [Keep Android Open](https://keepandroidopen.org/).** It will not join Google's developer registration, which would tie every Android app to an ID handed to Google.
- If InterTune is useful to you, a star on this page helps other people find the real one.

## Roadmap

What's being worked on, roughly in order. `[x]` is done and comes with that version, `[~]` is built and being tested, `[ ]` is still to do. Nothing here has a date, and plans can change. Ideas are welcome in #feature-requests on [Discord](https://discord.gg/68jmqhMjXk) or as a [GitHub issue](https://github.com/ItzSkyeYT/InterTune/issues/new/choose).

What 0.13 brought is in [its release notes](https://github.com/ItzSkyeYT/InterTune/releases/tag/v0.13).

<details>
<summary><b>0.14: recommendations rebuilt, Discord RPC, and a lot more</b></summary>

**Recommendations**

`[~]` A new engine for Quick picks, rebuilt from the ground up. Testers have it, and everyone gets it once it beats today's picks\
`[ ]` The same engine for the queue and radios, Home's shelves and Discover\
`[~]` It learns on your phone from the songs you just played and what you find again yourself, and stays fair to new songs\
`[~]` It learns from what you skip and replay too\
`[~]` The reason for each pick, on a long press\
`[~]` Your own music files in the picks too, with a switch to keep them off YouTube\
`[x]` Similar songs from ListenBrainz, in place of Last.fm\
`[~]` ListenBrainz's playlists made for you on Home, and its picks in Discover\
`[~]` Similar artists in the Favourite artists mix

**Home, playlists and artists**

`[x]` Album and playlist pages redone: a big cover with its details under it, your likes and the most played songs marked, and the page in the cover's colours ([#289](https://github.com/ItzSkyeYT/InterTune/issues/289))\
`[x]` From the player to its album, the cover stays and the page opens around it\
`[~]` Songs on an album that YouTube keeps for paying members or other countries, dimmed and saying why\
`[x]` Smart Shuffle: songs that fit, mixed into a playlist's or album's queue and marked, with the playlist itself unchanged ([#379](https://github.com/ItzSkyeYT/InterTune/issues/379))\
`[x]` Share any playlist with a link that opens it in InterTune\
`[x]` A QR code for anything you share\
`[x]` Socials and support on an artist's page: follow them, or pay them directly\
`[x]` Search in an artist's songs and albums, from their page\
`[x]` Speed dial on Home, or Keep listening as before: your pick\
`[x]` Playlist folders\
`[x]` Make a folder from the + button, and pick several playlists at once to move, play, download or delete them\
`[x]` Sort a playlist by album, or by the day you added each song\
`[x]` Undo when you take songs out of your library or a playlist\
`[x]` The same options in a song's menu wherever you open it

**Player and lyrics**

`[x]` Every player background and its settings on one full-screen page, always there in the player's menu\
`[x]` Living blur in your own colours for a song, one to five, picked from its cover, and changed right from the player's menu with undo and redo\
`[x]` Liquid glass's layout without the glass, for the player and its buttons\
`[x]` Lyrics in big lines, each singer on their own side, with a menu to fix them or pick where they come from\
`[x]` NetEase Cloud Music as a lyrics source, for more word by word lyrics\
`[~]` Unison as a lyrics source, with its credit wherever the lyrics show ([#145](https://github.com/ItzSkyeYT/InterTune/issues/145))\
`[~]` Lyrics translated by AI with your own key, if you turn it on ([#177](https://github.com/ItzSkyeYT/InterTune/issues/177))\
`[x]` Wake up to music: the sleep timer stops it at night, and it starts again at the time you set, fading in over a minute ([#435](https://github.com/ItzSkyeYT/InterTune/issues/435))\
`[x]` A switch to hide the status bar while the player is open\
`[x]` The player's buttons in one group, or apart ([#368](https://github.com/ItzSkyeYT/InterTune/issues/368))\
`[x]` Wide covers cropped to a square, if you like ([#174](https://github.com/ItzSkyeYT/InterTune/issues/174))\
`[x]` Pause when the volume goes all the way down, and play on when it comes back up, if you turn it on\
`[~]` Spatial audio for surround recordings, and Strength, Room and Ambience controls

**The queue**

`[x]` Play next in the menu of every song in the queue ([#503](https://github.com/ItzSkyeYT/InterTune/issues/503))\
`[x]` Pick a few songs in the queue and swipe them out together\
`[~]` Every queue remembers where you were in its song, and a queue you delete can be brought back\
`[x]` With one song on repeat, adding songs says why they don't play ([#517](https://github.com/ItzSkyeYT/InterTune/issues/517))

**Casting and the car**

`[~]` A speaker that refuses every song gets it in other formats until one plays ([#511](https://github.com/ItzSkyeYT/InterTune/issues/511))\
`[x]` Your phone's own list of speakers and headphones, from the cast button\
`[x]` InterTune's own screen on Chromecasts and Google TVs: the cover, what plays next, and the lyrics\
`[~]` Android Auto finds your queue again when you reconnect ([#301](https://github.com/ItzSkyeYT/InterTune/issues/301))

**Search and links**

`[x]` Search only the music files on your phone, and search your library when YouTube can't be reached\
`[x]` Your library's search keeps your recent searches\
`[x]` Pick several songs at once in the search results ([#562](https://github.com/ItzSkyeYT/InterTune/issues/562))\
`[~]` Open a song shared from Spotify, Apple Music, Deezer, SoundCloud or Tidal in InterTune\
`[x]` Share a playlist from Spotify, Apple Music or Deezer, or paste several links at once, and they become playlists here\
`[~]` Paste or share a YouTube link to play it as a song and download it\
`[x]` A link to a setting opens InterTune right at that setting

**Downloads and importing**

`[~]` Download takes the whole of a long YouTube playlist, not only the songs loaded so far\
`[~]` Downloaded songs stay when you pick another folder, and come back with their SD card\
`[x]` Each download format says what it does to the sound\
`[~]` Playlist files (m3u) with songs that aren't on your phone: InterTune looks for them on YouTube Music

**Listen together**

`[x]` Lock a room so no one new can join, even with the code\
`[~]` InterTune's own relay for rooms, with the public ones beside it\
`[~]` Rooms that need no internet: the songs come from the host's phone, over your Wi-Fi, a hotspot, or a Wi-Fi the phone makes for the room\
`[~]` Emoji reactions, any emoji you pick from the full list\
`[~]` A room profile: a name, a colour and a photo that only the people in your room see\
`[~]` A switch to keep rooms out of your history, stats and Recap, and the host's skips never counted as yours\
`[~]` About 60% less data, for the host and for everyone listening\
`[~]` Guests can scroll back to the songs the room already played\
`[~]` A room keeps going with the host's screen off, or after a tunnel

**Discord RPC, ListenBrainz and YouTube**

`[x]` Discord Rich Presence (RPC): what you play shows on your Discord profile, off until you turn it on (it signs in to Discord as you), with a switch to hide it while the music is paused\
`[~]` Friends can ask to listen with you, from your Discord profile\
`[~]` Your ListenBrainz plays in your history, from your other apps and devices, each play once\
`[~]` Choose which of your YouTube channels InterTune uses ([#183](https://github.com/ItzSkyeYT/InterTune/issues/183))\
`[~]` A thumbs down that YouTube Music hears too, then a Dislike button in the notification ([#171](https://github.com/ItzSkyeYT/InterTune/issues/171))

**Tablets and your own files**

`[x]` Tablets on their side: lists two abreast, pages beside their songs, settings in two panes, and the player beside its queue\
`[x]` An artist or genre with & or a comma in its name stays whole\
`[x]` Lyrics saved inside your music files, timed ones in MP3s included ([#449](https://github.com/ItzSkyeYT/InterTune/issues/449))\
`[x]` A file that's gone or broken is skipped by its name, and the music goes on\
`[~]` No click between songs that run into each other, with the equalizer or spatial audio on

**Faster, lighter, and clearer when something fails**

`[~]` A faster app: Quick picks show at once, and it starts sooner\
`[~]` The first song after installing starts much sooner\
`[~]` Less battery with the player open\
`[~]` Saved queues are read only when needed, for phones with little memory ([#493](https://github.com/ItzSkyeYT/InterTune/issues/493))\
`[~]` A song YouTube turns away every other way plays from its video stream, at a lower quality, instead of failing\
`[~]` A song or a search YouTube refuses says why, and what you can do\
`[~]` Find out why: when a song doesn't play, InterTune looks for the cause, tries what can help, and goes through the rest with you\
`[x]` Something not working? Say what in Settings: InterTune looks for the cause and gives you the button that fixes it, before any report\
`[~]` When your phone's battery settings stop the music with the screen off, InterTune says so and opens the right page\
`[~]` Report a problem asks you to update first when a newer version is out, and sends your report only if the problem is still there\
`[~]` Home tells you when your automatic backups keep failing, and why\
`[x]` A crash in the app's native code can be reported too, at the next start\
`[~]` A full phone no longer closes the app, and pages load by themselves once the internet is back

**Easier for everyone**

`[x]` TalkBack names every button, and moves songs without a drag\
`[x]` Very large text keeps all its words, and the keyboard no longer covers a window's buttons\
`[x]` Small phones: the setup, the settings and the menus fit, even on a 4-inch screen\
`[x]` Arabic and Hebrew the right way round, and old translations mended in more than 40 languages

</details>

<details>
<summary><b>InterTune on your computer: Linux first, then Windows</b></summary>

`[~]` Search, albums, artists, radios, likes, playlists, the queue and lyrics\
`[~]` Home with your picks, the same tabs as on the phone, and a big player\
`[~]` Your own music files, from the folders you pick, no YouTube needed\
`[~]` Close the window and the music plays on from an icon by the clock, with most of the memory given back to your game\
`[~]` Media keys, your system's own player controls, keyboard shortcuts and right-click menus\
`[~]` Drop a backup from your phone on the window, and your library is there\
`[~]` Pair your phone with a QR code, over your own Wi-Fi, with no account and no server\
`[~]` Start a song on one, and go on from the same second on the other\
`[ ]` Your playlists, likes and plays the same on both *(in progress)*\
`[ ]` Send music files between your phone and your computer over Wi-Fi *(in progress)*\
`[ ]` Discord Rich Presence (RPC), with nothing to log in to\
`[ ]` Song recognition for what the computer is playing, a game or a video, without the microphone\
`[ ]` Karaoke: the singer goes quiet and you sing along, word by word\
`[ ]` The Mixer on a big screen\
`[ ]` A mini player that stays on top, and a small panel to change playlist without leaving your game\
`[ ]` One Recap for your phone and your computer together\
`[ ]` Listen together, downloads, the equalizer, the sleep timer, spatial audio and casting, as on the phone

</details>

<details>
<summary><b>0.15: the Mixer</b></summary>

`[~]` Make your own transitions between a playlist's songs, in an editor with presets that plays every change as you make it\
`[~]` Vocals, drums, bass and melody split on your phone, so each can come in or leave on its own\
`[~]` AutoMix, where the app makes the transitions: in beta, off until you turn it on

</details>

<details>
<summary><b>Next, in no order yet</b></summary>

`[x]` Podcasts from YouTube Music: shows and episodes in search and your library, each episode carrying on where you stopped, and kept out of your recommendations and your Recap ([#354](https://github.com/ItzSkyeYT/InterTune/issues/354))\
`[~]` A filter for AI-made songs (the poll in #general said yes)\
`[~]` Bring your library over from InnerTune, ViMusic, SimpMusic or Kreate\
`[~]` Save your recap as a video to share, with its music\
`[ ]` Listening profiles: one phone for several people, each with their own history, picks, playlists and Recap *(in progress)*\
`[ ]` A Wear OS app: a remote for your phone, and music on the watch itself *(in progress)*\
`[ ]` A look made for foldable and flip phones *(in progress)*\
`[ ]` Connect your devices over your Wi-Fi: a phone, watch, TV or tablet as the remote or the speaker, paired once, off until you turn it on\
`[ ]` Downloaded songs offers to remove the extra copies an old bug left, once it can tell which files are complete\
`[ ]` Better word by word lyrics\
`[ ]` The queue: radio choices as chips, and a lock\
`[ ]` Roomier settings, and one page for the services InterTune connects to

</details>

<details>
<summary><b>Later</b></summary>

`[ ]` Your library in sync with YouTube Music both ways, changes made offline sent when you're back\
`[ ]` Copy your library to another YouTube account\
`[ ]` Match your library from another service by logging in to it\
`[ ]` Music videos ([#96](https://github.com/ItzSkyeYT/InterTune/issues/96))\
`[ ]` Premium accounts get the 256 kbps stream\
`[ ]` Music to a speaker of your choice while a call stays on the phone ([#117](https://github.com/ItzSkyeYT/InterTune/issues/117))\
`[ ]` AirPlay 2 speakers\
`[ ]` A web player, to listen from a computer's browser\
`[ ]` Play or shuffle the whole Quick picks row from its title\
`[ ]` A page with every poll, to see or change what you answered\
`[ ]` Animations reworked to feel even smoother

</details>

## Translations

InterTune is translated on [Weblate](https://hosted.weblate.org/engage/intertune/). The chart below shows how far each language is, and every one of them can use a hand.

<a href="https://hosted.weblate.org/engage/intertune/"><img src="https://hosted.weblate.org/widget/intertune/strings/horizontal-auto.svg" alt="Translation status"></a>

Spotted a wrong translation? Fix it on Weblate, or [say so here](https://github.com/ItzSkyeYT/InterTune/issues/new?template=translation_report.yml).

## Building

```bash
git clone --recurse-submodules https://github.com/ItzSkyeYT/InterTune.git
cd InterTune
./gradlew assembleCoreDebug
```

JDK 21 and an Android SDK with `platforms;android-36`, `ndk;29.0.13113456` and `cmake;3.31.6`. The submodules matter: `taglib` pulls its own, and the build fails without them.

## Star history

<a href="https://www.star-history.com/?repos=itzskyeyt%2Fintertune&type=date&legend=top-left">
 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=itzskyeyt/intertune&type=date&theme=dark&legend=top-left" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=itzskyeyt/intertune&type=date&legend=top-left" />
   <img alt="Star history" src="https://api.star-history.com/chart?repos=itzskyeyt/intertune&type=date&legend=top-left" width="600" />
 </picture>
</a>

Thank you so much, everyone, for your support in this growing project!

## Contributors

<p align="center">People whose code is in InterTune. Thank you for building it with me!</p>

<p align="center"><a href="https://github.com/3SSF"><img src="https://github.com/3SSF.png?size=128" width="64" height="64" alt="3SSF"></a><br><b><a href="https://github.com/3SSF">3SSF</a></b><br><sub>The first code from outside: a music note on local songs with no cover (<a href="https://github.com/ItzSkyeYT/InterTune/pull/161">#161</a>) · November 2026</sub></p>

<p align="center"><b>Translators</b><br>InterTune speaks your language thanks to everyone translating it on <a href="https://hosted.weblate.org/engage/intertune/">Weblate</a>, and especially <b>Mickaël Binos</b> (French) and <b>Jacek Krewniak</b> (Polish). Thank you!</p>

<p align="center"><b>Want to help?</b> <a href=".github/CONTRIBUTING.md">CONTRIBUTING.md</a> says how to build it, and the <a href="https://discord.gg/68jmqhMjXk">Discord server</a> is the place to ask for a first task.</p>

## Donors

<p align="center">InterTune is free and has no ads. These people gave something back anyway, and that keeps the project going. It means a lot, <b>thank you!</b></p>

<p align="center"><img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/donors/dnr.png" width="64" height="64" alt="Dismorphism"><br><b>Dismorphism</b><br><sub>The very first donation · October 2026</sub></p>

<p align="center"><img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/donors/tidie.png" width="64" height="64" alt="Ti-Die"><br><b>Ti-Die</b><br><sub>The first on Ko-fi · November 2026</sub></p>

<p align="center"><img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/donors/frances.png" width="64" height="64" alt="scary slug gaming"><br><b>scary slug gaming</b><br><sub>Gave on Ko-fi · November 2026</sub></p>

<p align="center"><img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/donors/geogos.png" width="64" height="64" alt="Geogos"><br><b>Geogos</b><br><sub>The first on PayPal · November 2026</sub></p>

<p align="center"><img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/donors/tortoulitortontonbbo.png" width="64" height="64" alt="Tortouli (TortonT on bbo)"><br><b>Tortouli (TortonT on bbo)</b><br><sub>Gave on Ko-fi · November 2026</sub></p>

<p align="center"><img src="https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/assets/donors/vicrattlehead.png" width="64" height="64" alt="MejduMelodiq (Iva)"><br><b>MejduMelodiq (Iva)</b><br><sub>Gave on Ko-fi · December 2026</sub></p>

<p align="center"><sub>Some donors chose not to be named here. Thank you to them too.</sub></p>

<!-- The app's About > Support InterTune and the site read the donors' names from this table (utils/Donors.kt, tools/site/build.py):
     one cell a donor, the name in bold first. A new donor goes in both here and above.
<table><tr><td><b>Dismorphism</b></td><td><b>Ti-Die</b></td><td><b>scary slug gaming</b></td><td><b>Geogos</b></td><td><b>Tortouli (TortonT on bbo)</b></td><td><b>MejduMelodiq (Iva)</b></td></tr></table>
-->

<br>

<p align="center"><a href="https://ko-fi.com/intertune"><img src="https://ko-fi.com/img/githubbutton_sm.svg" alt="Support InterTune on Ko-fi"></a></p>

<p align="center"><b>Want your name here?</b> Give on <a href="https://ko-fi.com/intertune">Ko-fi</a> and say so in your message, or tell me on the <a href="https://discord.gg/68jmqhMjXk">Discord server</a>! Prefer crypto? Message me on Discord.</p>

## Special thanks

InterTune stands on a lot of other people's work.

#### Where it comes from

| Project | By | For |
|---|---|---|
| [InnerTune](https://github.com/z-huang/InnerTune) | [Zion Huang](https://github.com/z-huang) | The app it all started from |
| [OuterTune](https://github.com/OuterTune/OuterTune) | [Michael Zh](https://github.com/mikooomich) · [Davide Garberi](https://github.com/DD3Boh) | The fork InterTune is built on, where the most work is from |
| [AsterTune](https://github.com/yuuichi-s/AsterTune) | [yuuichi-s](https://github.com/yuuichi-s) | The same `VISIONOS` fix, found on their own; how a signed-in play reaches the right channel's YouTube history follows its request (6ea96c90), and the po token page works the way its does |
| [Metrolist](https://github.com/MetrolistGroup/Metrolist) | [MetrolistGroup](https://github.com/MetrolistGroup) | A lot of inspiration, this README included |
| [Essentials](https://github.com/sameerasw/essentials) · [sameerasw.com](https://sameerasw.com) | [Sameera Wijerathna](https://github.com/sameerasw) | The design language the app and its site learn from |

#### Libraries and data

| Project | By | For |
|---|---|---|
| [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) | Kyant0 | Liquid glass (`io.github.kyant0:backdrop`, Apache-2.0) |
| [SongRec](https://github.com/marin-m/SongRec), through the `songrecfp` crate in [Audile](https://github.com/AudileTeam/Audile) | marin-m, Aleksey Saenko | The Shazam fingerprint behind song recognition, ported to Kotlin (both GPL-3.0) |
| SADIE, from Google's [Resonance Audio](https://github.com/resonance-audio/resonance-audio) | The University of York's Audio Lab | The ear responses behind spatial audio (Apache-2.0, licence in [docs/hrtf](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/hrtf/LICENSE.SADIE)) |
| [ICU](https://icu.unicode.org) | Unicode | Matching Traditional and Simplified Chinese lyrics (Unicode License v3, notice in [docs/licenses](https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/licenses/ICU-Unicode-3.0.txt)) |

#### People

| Who | For |
|---|---|
| [rii2609](https://github.com/rii2609) | The idea for Liquid glass |
| Everyone who [reports issues](https://github.com/ItzSkyeYT/InterTune/issues) | Finding what needs fixing, as well as great ideas |
| Everyone translating on [Weblate](https://hosted.weblate.org/engage/intertune/) | InterTune in your language |

## Licence

GPL-3.0-only. See [LICENSE](https://github.com/ItzSkyeYT/InterTune/tree/visionos-fix/LICENSE).

Sharing your own version of InterTune? Read the [fork rules](docs/FORKS.md) first: they apply before you share a single build. They don't apply to pull requests.

<details>
<summary>Why "only"</summary>

The file headers say `GPL-3.0`, which SPDX deprecated because it does not say whether a later version of the licence may be used. They come from upstream, and a fork cannot hand out a permission its upstream never gave, so the project reads them the conservative way: version 3, and version 3 only. If OuterTune or InnerTune ever say otherwise, this follows them.

</details>

Copyright © 2024 z-huang/InnerTune<br>
Copyright © 2025 OuterTune Project<br>
Copyright © 2026 ItzSkyeYT
