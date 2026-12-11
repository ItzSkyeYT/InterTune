# InterTune 0.13.6

This update fixes search, playlists, lyrics and a few crashes, plays your uploads when you're signed in, and lets you choose the buttons in the media notification.

## New

- Choose the buttons in the media notification: tap or drag one in place of previous or next, or add one at the end (#366).
- Searching a song opens on the song itself, with its music video just under it.
- Signed in, the songs you uploaded to YouTube Music play.
- The Library shows an Offline chip from the start, with the songs kept on your phone.
- A download that can't be read says so and offers Download again.

## Fixed

- Tapping the bottom bar's buttons very quickly could close the app (#425).
- A search could leave out its top result, the very song you searched for, and show one of its extras in its place.
- Signed in with Premium, songs only Premium members can play cut out after about a minute (#420).
- Casting to some TVs stopped at once; InterTune now sends the song in a format the TV takes (#423).
- Song recognition could close the app when Android refused to let it listen (#424).
- A play press from headphones or the widget with the app closed could close it.
- Signing in to Last.fm or YouTube could close the app when the phone's web view stopped.
- A private song slowed down the songs after it. It now says InterTune can't play it yet.
- Remove download left behind the .opus and .flac songs 0.13 saved.
- With transition fades on, a song started at full volume for a moment before fading in.
- Lyrics: lines already in English no longer show twice, word-timed lyrics are found for more songs, songs from search included, and lines whose translation has backing vocals are kept.
- A lyrics card shared as a song ended could show the next song's name.
- Messages like "plays next" showed twice, once under the tab bar.
- Playlists showed their views as their song count, cut counts past a thousand short, and some had no Shuffle.
- An artist's menu could miss Shuffle and Radio.
- On tablets in landscape, the glass beside the side rail looked switched off.
- Going back to Home from search left your words in the search bar.
- Samsung's long screenshots (Scroll capture) stopped early on short lists.
- Back with the player open over a search closed the search first, not the player.
