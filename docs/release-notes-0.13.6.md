# InterTune 0.13.6

This update fixes search, playlists, lyrics and a few crashes, and lets you choose the buttons in the media notification.

## New

- Choose the buttons in the media notification: tap or drag one in place of previous or next, or add one at the end (#366).
- Sometimes when searching for a song it would show music videos first, but now it finds the actual song so you dont have to go to the songs tab. (helpful ik)
- The Library shows an Offline chip from the start, with the songs kept on your phone. Just think of it as a cached song filter. Not downloaded, cached. This is where a larger cache value pays off 👀 
- A download that can't be read says so and offers Download again.
- If you report a crash that a newer version already fixes, InterTune tells you to update first. Yes i'm doing this because i'm tired of receiving a crash/bug report even though it was already taken care of/fixed

## Fixed

- Tapping the bottom bar's buttons very quickly could close the app (#425).
- The app could close in the middle of a song on some phones with Android 12 or newer (#437).
- A search could leave out its top result, the very song you searched for, and show one of its extras in its place.
- A song only Premium members can play no longer slows down the songs after it (#420).
- Some songs wouldn't play on phones whose Android System WebView is older than version 93 (#466).
- On a slow network, a song that stalled partway could fail for good. InterTune now asks again the source that was playing it (#471).
- If the phone can't decode a song's AAC audio, InterTune now switches to Opus, as it already did the other way round (#478).
- Casting to some TVs stopped at once; InterTune now sends the song in a format the TV takes (#423).
- Casting to some DLNA speakers and TVs failed at once. InterTune now tries again with a simpler description of the song (#455).
- Android Auto played nothing in the car when Let other apps play at the same time was on.
- Song recognition could close the app when Android refused to let it listen (#424).
- A long saved-queue name could close the app on some phones (#456).
- Add to playlist could close the app when opened on your own files (#473).
- A play press from headphones or the widget with the app closed could close it.
- Signing in to Last.fm or YouTube could close the app when the phone's web view stopped.
- With Liquid glass on, opening a sign-in page could close the app on newer phones.
- A private song slowed down the songs after it. When one can't play, InterTune now says it's private.
- Remove download left behind the .opus and .flac songs 0.13 saved.
- A song downloaded while it played stayed stuck in the app, out of your download folder, if the app was closed first (#453).
- The app could close when a download finished with the phone's storage full. It now says the storage is full (#462).
- With transition fades on, a song started at full volume for a moment before fading in.
- Lyrics: lines already in English no longer show twice, word-timed lyrics are found for more songs, songs from search included, and lines whose translation has backing vocals are kept.
- A lyrics card shared as a song ended could show the next song's name.
- Messages like "plays next" showed twice, once under the tab bar.
- Play next from a song's menu gave no sign it had worked.
- The heart could be missing from the player's menu when it wasn't pinned to the player (#470).
- Playlists showed their views as their song count, cut counts past a thousand short, and some had no Shuffle.
- An artist's menu could miss Shuffle and Radio.
- On tablets in landscape, the glass beside the side rail looked switched off.
- Going back to Home from search left your words in the search bar.
- Samsung's long screenshots (Scroll capture) stopped early on short lists.
- Back with the player open over a search closed the search first, not the player.

essentially just fixed a bunch of annoying doodads, just to keep things running smoothly :) 
