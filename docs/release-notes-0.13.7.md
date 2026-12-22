# InterTune 0.13.7

A small update: fewer crashes, downloads that finish for real, and lyrics that stay the ones you picked.

Security fixes: please update.

## Fixed

- InterTune could close by itself after being open for a while, mostly on phones with little memory. It now uses less (#463, #493, #494, #495).
- When YouTube listed one of your playlists twice, Home could close the app, and your library could get that playlist twice (#504).
- With ListenBrainz connected and your phone's storage full, the app closed at the end of every song.
- Pasting lyrics with an empty [offset:] closed the app, then again each time you opened that song's lyrics.
- Cancelling a scan of your music files could close the app, if it was the scan that runs when InterTune opens.
- An interrupted download could say it was done, then not play offline. Downloads now finish whole (#496).
- If some of your older downloads aren't complete, a card over Downloaded songs tells you, and one tap brings them back (#496).
- Cancelling a playlist's or an album's download also deleted its finished songs, without asking. They stay now.
- Some songs refused to download until you opened InterTune again (#355).
- Tapping a song in the queue could play another one when the queue had just changed.
- With Start playing when the app opens on, music could start by itself after your phone restarted, and a queue that had ended only played its last second.
- With Auto skip to next song when error occurs on, paused music could start again by itself after a song that can't play.
- Asking for a song by voice started your last queue when YouTube didn't answer.
- Behind a proxy that refuses the connection, InterTune said YouTube had paused it. Home now says YouTube can't be reached, with a button to your Proxy settings (#357).
- "Lyrics not found" could stay on a song for good after one bad moment of signal. InterTune now looks again. A song that's stuck already needs one Refetch, in the lyrics menu.
- Lyrics you'd just picked or written could be replaced a moment later, and the last song's lyrics could show up on the next one.
- The sleep timer's sheet could shake when it filled the screen (#488).
- Lyrics videos couldn't be made at all on Android 11 and older (#513).
- The Recap could say you found a song on the day you installed InterTune, count plays you'd removed from your history, and call a favourite "the one you kept skipping". It doesn't any more.
- With Battery use on Saver, or your phone's battery saver on, some songs played without any sound on some phones, or their clock stood still. InterTune no longer uses the phone's low-power sound path by itself (#415).
- Lowering the pitch in Tempo and Pitch could stop the music for good, until you closed InterTune (#509).
- In French, Spanish, Japanese and Chinese, the switch that stops your listening history from going to YouTube Music said the opposite of what it does. On means nothing is sent. If you use one of these languages, check yours in Settings > Privacy and history.
- Up to Android 11, a wired headset's button did nothing once Android had closed InterTune by itself in the background. It now starts your music.
- Automatic backups no longer delete a backup you made yourself in the same folder. Automatic ones from before this version stay there too, until you delete them.
- Some songs, many of them for children, could refuse to play for half a day at a time. That should happen less often now (#484, #492, #506).
