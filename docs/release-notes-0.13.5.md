# InterTune 0.13.5

This update gets InterTune ready for 0.14's new recommendations and fixes a crash when swiping the app away.

## New

- InterTune now keeps a record of what you do with songs: what you play next or add to the queue, what you unlike, and which suggestions you saw. It stays on your phone, and InterTune never sends it anywhere. If your phone backs up its apps to Google, it's in that backup, like the rest of your library. 0.14's recommendations will learn from it, so it'll help you get better picks!
- You can now send me a weekly count of the settings you changed, with no name or ID. It's off unless you turn it on.
- InterTune starts and moves faster: Android now compiles its busiest screens ahead of time (on Android 15 and later, right as it installs).
- If InterTune ever has to move away from GitHub, its website or Discord, the app will follow it by itself, as long as News from InterTune or Occasional questions is on.
- The setting that keeps InterTune alive now says what it does: "Keep InterTune running in the background".
- In your Recap, "Only on InterTune" shows each song you named by ear as a ticket.
- Import from another app is now in the Library too: in the Playlists menu and in the new playlist dialog.

## Fixed

- Swiping InterTune away while playing or casting could make it crash half a minute later.
- On some custom Android 15 builds, InterTune closed as a song started.
- A shelf's More page or your account's lists could close the app when YouTube listed the same album twice.
- Signed in, some age-restricted songs failed to play even with an account old enough. Signed out, they now offer to log in.
- Songs could fail to play when YouTube's server for them didn't answer. InterTune now asks a second one.
- On some phones a song stopped partway when the phone's Opus decoder failed. It now carries on from the same place.
- When YouTube turned InterTune away song after song, songs could stay unplayable. InterTune now tries YouTube Music's web player again every few minutes.
- Removing a download could delete your own file of that song, from yt-dlp for example. InterTune now deletes only the files it saved itself.
- A car stereo, a watch or another app browsing InterTune could close it.
- On Android 10, the search's keyboard closed by itself while a song was in the player.
- On some phones InterTune closed when it couldn't keep the phone awake. It now plays and casts without it.
- Wired headphones that cut out for a moment left the music paused.
- Casting to some DLNA devices stopped working.
- A song's play count could show up as its artist.
- The Recap listed "<unknown>" among your artists.
- At large text sizes, the Recap's slides could be cut off, its last page's buttons out of reach, and its headings' words spaced too wide.
- Making a lyrics video failed when Android had emptied the app's cache.
- The player's title kept scrolling under the queue, using battery for nothing.
- Report a problem now says in plain words why the music paused, like "the headphones or speaker disconnected".
- A room's QR code opens the join page on a phone without InterTune.
- "Show all contributors" opened OuterTune's list instead of InterTune's.
- The living blur went flat for a moment when you came back to the app or opened the player.
- Long screenshots of a list showed the tab bar or the mini player halfway down, or some rows twice.
