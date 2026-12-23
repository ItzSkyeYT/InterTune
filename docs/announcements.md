# Announcements

Announcements live in the same gist as polls, in a list called `announcements`. The app shows the first one that applies to it and that this phone has not dealt with yet, as a banner at the top of Home. Tapping the banner opens it full screen. Opening it, pressing any of its buttons or closing the banner deals with it for good on that phone.

Announcements exist from 0.10.9.5 (versionCode 89). Older versions only read `polls` and ignore the rest of the document.

## Signed, and on four hosts (from 0.13)

From 0.13 the app believes only a document signed with Mel's key, and asks three hosts for it at once: the gist, `https://intertune.app/news/polls.json` and `https://intertune-count.intertune.workers.dev/news/polls.json` (`polls.gistUrl` and `polls.mirrors` in services.properties). It takes the newest document it can believe, the one with the highest `seq`, wherever it is; the order above only decides between two copies with the same number. Only when those three give nothing to believe does it ask the last resort, `https://gitlab.com/itzskyeyt/intertune-news/-/raw/main/news/polls.json` (`polls.lastResort`): GitLab is not a CDN. A host that is down, or serves something unsigned, forged, older than what the phone already took, or expired, counts for nothing, and one still serving an older copy (a gist nobody can change any more) never holds phones back. So one GitHub account closed does not silence the app, and no host can make it say anything Mel did not sign.

Never write the signed part by hand. `tools/polls/gist.py apply <file>` (this tool, `tools/announce` and `site` are kept outside this repository) checks the document, signs it (`tools/announce/announce.py`), writes the copy for the other hosts into `site/news/`, updates the gist and prints the command that puts each other copy live. The file keeps the fields above, unchanged, for the builds before 0.13, and adds one:

```json
{
  "polls": [],
  "announcements": [],
  "signed": { "key": "0d7c502f69564228", "payload": "<the document, base64>", "sig": "<ECDSA P-256 signature, base64>" }
}
```

The payload is the same document plus `kind` (`news`), `seq` (when it was signed, in seconds) and `expires` (90 days on, `--days` to change). A phone keeps the highest `seq` it took and refuses a lower one, so an old document cannot be served again, and refuses one past `expires`. Publish at least every 90 days, or the news goes quiet on its own, the playback block included.

- **Pictures by hash.** The payload names each picture of the document (`image`, `images`, an option's `image`) with its SHA-256 and the other hosts that have it (`intertune.app/news/p/<sha256>.webp` and the same path on the worker and GitLab). The app takes it from its own address first, then each of those, and shows it only when the bytes match. apply reads every picture from the main checkout (`raw.githubusercontent.com/ItzSkyeYT/InterTune/<commit or tag>/<path>`, any commit it has), or downloads it once, and refuses a document with a picture it cannot read.
- **The donors and the newest version.** Both ask GitHub and a signed copy on intertune.app together, every time, so a GitHub that still answers with something old cannot hide something newer. The update check takes the higher version code of GitHub's latest release and `intertune.app/news/latest.json` (`announce.py update --code 104 --name 0.13 --apk <the apk>`: the version, the release page and the apk's address). Android installs an update only when it is signed like the app already there, wherever the apk comes from. About > Support InterTune shows README > Donors, unless `intertune.app/news/donors.json` (`announce.py donors`) holds every one of its names and more: the README has no number to compare, so the lists are. A donor taken off the README stays shown until donors.json is signed again.
- **Two keys.** The main key signs everything. The spare is kept offline for the day the main key is lost or stolen: `--key spare` signs with it, and `--key spare --revoke-main` makes every phone that reads that document refuse the main key from then on. The private keys are `~/.config/intertune/announce-keys/main.pem` and `spare.pem`, never in a repository; their public halves are in `SignedDocument.kt` and `tools/announce/public-keys.json`.
- **Builds before 0.13** read the gist alone, and only its old fields, so they hear from the app only while the gist lives. Their pictures come from GitHub alone too.
- **Checking a host's copy**: `announce.py verify https://intertune.app/news/polls.json` reads it the way the app does.

## The address book: leaving a platform in one signed edit

The app reads every outside address it uses from one signed document, `addresses.json` (kind `addresses`), beside `polls.json` on each host of the news (the gist as a second file, `intertune.app/news/`, the worker's `/news/`, and GitLab only when those give nothing). It is fetched with the news, as often, by phones with news or questions on. The newest book signed with Mel's key wins, is kept, and stands from then on at every start, even when every host of it is gone later; a book past its expiry is not taken, but the one already taken stays. A phone with no book uses the addresses built into its version, exactly as before the book.

A book holds only what moves. A field left out keeps the built-in address; a field the app cannot use (an address that is not `https://`, a relay that is not `wss://`, a folder with a `?`) keeps it too, and the rest of the book still counts. `announce.py addresses` refuses such a field, so what is signed is what phones do.

```json
{ "code": "https://codeberg.org/intertune/InterTune",
  "issues": "https://codeberg.org/intertune/InterTune/issues",
  "releasesApi": [],
  "community": [{ "name": "Matrix", "url": "https://matrix.to/#/#intertune:matrix.org" }] }
```

| Field | What the app does with it | Built in |
|---|---|---|
| `news` | the news and questions, every copy asked at once | the gist, intertune.app, the worker (services.properties) |
| `newsLastResort` | asked only when `news` gives nothing; `[]` for none | GitLab |
| `addresses` | the book itself, asked at once with the news | `addresses.json` beside each of `news` |
| `addressesLastResort` | asked only when `addresses` gives nothing, then the built-in hosts not asked yet, so a book never strands a phone; `[]` for none | GitLab's `addresses.json` |
| `update` | the signed `latest.json`, every copy asked at once | intertune.app/news/latest.json |
| `releasesApi` | GitHub's API for the latest release (or one shaped like it, Forgejo's), asked at once with `update`; `[]` to stop asking | api.github.com/repos/ItzSkyeYT/InterTune/releases/latest |
| `donors` | the signed `donors.json`, every copy at once | intertune.app/news/donors.json |
| `donorsReadme` | README > Donors, unsigned, the first that answers; `[]` to stop asking | the README on raw.githubusercontent.com |
| `report` | Send to InterTune, tried in order: the next only when one is not there (no such name, refused, 404, a server error page), never after one answered or timed out | intertune.app/api/report |
| `count` | the counter (answers, the daily count), no `/` at the end | the worker |
| `community` | About's community row and Support InterTune's button, one per entry; `[]` hides them | Discord |
| `forum` | Help and support | GitHub Discussions |
| `code` | About's and setup's code button (GitHub's name and logo while on GitHub, else the site's name) | github.com/ItzSkyeYT/InterTune |
| `releases` | the releases' page | its /releases |
| `issues` | the tracker: the crash and problem forms and the head tracking link add `/new`, no `/` at the end | its /issues |
| `donate` | Support InterTune's buttons, the first the big one; `[]` hides them | Ko-fi, GitHub Sponsors |
| `wiki` | the wiki, its pages under it, ending with `/` | intertune.app/wiki/ |
| `translate` | Help translate | Weblate |
| `mail` | the address About shows and copies | intertune.dev@gmail.com |
| `share` | the share page, ending with `/`; links to the built-in page still open in the app | intertune.app/s/ |
| `room` | a room's web link, ending with `/`; invites to the built-in one still join | intertune.app/together/ |
| `nostr` | relays asked for the book, once there is a `nostrKey` | Listen together's relays |
| `nostrKey` | the project's Nostr key (64 hex): with one, the relays are asked for its kind 30078 event with d tag `intertune/addresses`, whose content is this same signed file | none: nothing is asked of Nostr |

A list keeps its order, drops repeats and is read up to 8 addresses (12 relays, 6 named entries). `community` and `donate` show the app's own words for Discord, Ko-fi and GitHub Sponsors, and any other entry by its `name`.

Sign it with `announce.py addresses <book.json>` (a year by default, `--days`), which writes `site/news/addresses.json` and prints each host's command, the gist's included (`gist.py addresses <file>`). Each is yours to run. `announce.py verify --kind addresses <file or address>` reads a copy as the app does. What a book cannot move: the share page's and rooms' verified links in the manifest (a new domain opens in the browser until a build names it), and the words of the screens that name a platform (the privacy notes, "Via GitHub", "For crypto, message the developer on Discord").

## Example

```json
{
  "polls": [],
  "announcements": [
    {
      "id": "discord-2026-09",
      "banner": "InterTune has a Discord server",
      "title": "Come say hi on Discord",
      "body": "Talk about the app, share what you're listening to, and see what's coming **before anyone else**.\n\n- Ask for help\n- Suggest features\n- Report bugs with screenshots",
      "image": "https://raw.githubusercontent.com/ItzSkyeYT/InterTune/visionos-fix/fastlane/metadata/android/en-US/images/tenInchScreenshots/01.jpg",
      "actions": [
        { "label": "Join the server", "url": "https://discord.gg/68jmqhMjXk" }
      ],
      "minVersionCode": 89,
      "expiresAt": "2026-12-31",
      "translations": {
        "fr": {
          "banner": "InterTune a un serveur Discord",
          "title": "Venez dire bonjour sur Discord",
          "actions": [{ "label": "Rejoindre le serveur" }]
        }
      }
    }
  ]
}
```

## Fields

Only `id`, `banner` and `title` are needed.

| Field | What it does |
|---|---|
| `id` | Any text. A phone that dealt with an id never shows it again, so a new id shows an announcement again to everyone. |
| `banner` | The line on Home. Cut after two lines, so keep it short. |
| `title` | The heading on the page. |
| `body` | The text. A blank line starts a new paragraph. A line starting `- ` is a list item, `# ` a heading, and `**words**` are bold. Web addresses become links, bare ones like `discord.gg/abc` too. |
| `image` | The picture at the top, kept at its own shape between very wide (2.4:1) and 4:5. A wide picture such as 1600x900 works best. |
| `images` | More pictures, in a row under the text that scrolls sideways. Without `image`, the first of these goes at the top. Ten pictures at most in all. Tapping any picture shows it whole. |
| `actions` | Up to three buttons, each `{ "label": ..., "url": ... }`. The first is the big one. Every button also closes the announcement. With no buttons there is a single "Got it". |
| `actionLabel`, `actionUrl` | The older single button. Still read, and ignored when `actions` is there. |
| `startsAt`, `expiresAt` | When to start and stop showing it. `"2026-10-01"` is a day in UTC, and `expiresAt` runs to the end of that day. `"2026-10-01T18:00:00+02:00"` is an exact time. Milliseconds still work, and so does a timestamp in seconds. |
| `minVersionCode`, `maxVersionCode` | Which builds show it. 0.10.9.5 is 89, 0.10.9.6 is 90, 0.11 is 91, 0.11.1 is 92, 0.11.5 is 93, 0.11.6 is 94, 0.12 is 95, 0.12.1 is 96, 0.12.5 is 97, 0.12.6 is 98, 0.12.7 is 99, 0.12.8 is 100, 0.12.9 is 101, 0.12.10 is 102, 0.12.11 is 103, 0.13 is 104, 0.13.1 is 105, 0.13.5 is 106, 0.13.6 is 107, 0.13.7 is 108. |
| `minSdk`, `maxSdk` | Which Android versions show it, as API levels, both ends included. See "Some phones only" below. |
| `devices` | Which devices show it: a list of names. See "Some phones only" below. |
| `translations` | The same words in other languages, keyed by language (`"fr"`) or language and region (`"pt-BR"`). Each can have `banner`, `title`, `body` and `actions`; anything left out comes from the main text. A translated button can leave out its `url`, and takes the address of the button in the same place. The first language on the phone's list that has a translation, or that the main text is written in (see `language`), wins; a phone with neither gets the main text. |
| `language` | The language the main text itself is written in. Absent means English (`"en"`). A phone whose language list reaches this language before any translated one gets the main text, not a later translation further down the list. A translation keyed with this same language, alone or with a region, still wins at that language. Only from 0.11 (versionCode 91): 0.10.9.5 and 0.10.9.6 (89, 90) do not read this field, and simply take the first phone language that has a translation. |

## Some phones only

An announcement or a question can be kept to certain Android versions, certain devices, or both. These three fields work the same on the entries of `polls`.

```json
{
  "id": "samsung-glass-2026-10",
  "banner": "A question for Samsung phones on Android 16",
  "title": "How does Liquid glass run on yours?",
  "minVersionCode": 92,
  "minSdk": 36,
  "devices": ["samsung"]
}
```

- `minSdk` and `maxSdk` are Android API levels: 24 is Android 7.0, 26 is 8.0, 28 is 9, 29 is 10, 30 is 11, 31 is 12, 33 is 13, 34 is 14, 35 is 15, 36 is 16, 37 is 17. Leave one out for no limit on that side.
- `devices` is a list, and one entry matching is enough. An entry is compared, ignoring case, with the phone's manufacturer, its brand, its model, its code name, and manufacturer and model together, and has to be one of them whole: `"samsung"` is every Samsung, `"SM-S938B"` one model. A `*` stands for any run of characters, so `"SM-S93*"` is a family of models and `"pixel 10*"` every Pixel 10. `"pixel"` alone matches nothing, since no phone is called just that.
- With both, both have to hold.
- **Always give such an entry `minVersionCode` 92 or higher.** Versions up to 0.11 do not know these fields, ignore them, and would show the entry to everyone. 92, which is 0.11.1, is the first build that reads them.
- An audience the app cannot read (a number in quotes, a single name instead of a list) hides the entry, like a date it cannot read.

The phone decides by itself from the document everyone gets. Nothing about the phone is sent anywhere to be matched, and answers still carry only the app version.

## Questions: a follow-up after an answer

A choice of a question can carry `then`: a second question, asked right after the first in the same card, to whoever picked that choice. "Keep it, but polish the details", then "Which details?", often with boxes to tick. Each picked choice that has one asks it next, in the order of the choices, with Back to the question before, and then one Send for the whole answer.

```json
{
  "id": "look-2026-11",
  "banner": "Quick question about InterTune's look",
  "question": "Should InterTune get a new look?",
  "options": [
    { "id": "keep", "label": "Keep it as it is" },
    {
      "id": "polish",
      "label": "Keep it, but polish the details",
      "then": {
        "question": "Which details?",
        "body": "Tick all that apply.",
        "multiple": true,
        "options": [
          { "id": "spacing", "label": "Spacing and alignment" },
          { "id": "icons", "label": "Icons" },
          { "id": "other", "label": "Something else", "other": true, "placeholder": "What would you polish?" }
        ]
      }
    },
    { "id": "new", "label": "A whole new look" }
  ]
}
```

- `then` takes `question` (needed), `body`, `multiple` and `options`. Its choices are written like a question's own: `id`, `label`, and `other` and `placeholder` if wanted.
- One level only: a choice inside `then` has no `then` of its own.
- It is sent in the same answer as the first question. For the example, somebody who picked polish and ticked icons and spacing sends `answer_id` `polish,polish/icons,polish/spacing` (a follow-up's picks as `<choice id>/<follow-up choice id>`), with `answer` holding the first question's label only. Words typed for an Other go in `text` as before, one box to a line if there are two. So no choice `id` may hold `/` or `,`.
- A follow-up can be left with nothing picked, so it never costs the first answer. An Other picked in it needs its words.
- Only builds with follow-ups show them: releases from 0.13 (versionCode 104), and debug and preview builds since 4 Nov 2026. Every older build ignores `then` and sends the first answer alone, so one poll works for all of them. A `then` the app cannot read is left out, never the question.
- `tools/polls/gist.py check` refuses a choice id used twice in one question, an id holding `/` or `,`, a `then` with no question or no choices, and a `then` inside a `then`.

## Trying a question first

A debug or preview build reads a poll document from the phone itself while there is one: `files/poll-stand-in.json` in the app's own storage. Start from the live document (`tools/polls/gist.py fetch`, which keeps the announcements and the playback block as they are), add the question, then:

```
adb push polls.json /data/local/tmp/poll-stand-in.json
adb shell run-as dev.skye.intertune.debug cp /data/local/tmp/poll-stand-in.json files/
```

With Questions on, the question shows at the next check (Settings, Questions and news, or the next start). While the file is there nothing is fetched and nothing is sent: an answer goes to the log instead (`adb logcat -s PollChecker`), so a test never lands among the real answers. Let me be asked again shows an answered question again. `adb shell run-as dev.skye.intertune.debug rm files/poll-stand-in.json` ends it. Releases never read it. The stand-in is read as it is, unsigned.

To try the hosts themselves (one down, an older copy, a forged one, the newest taken), a debug build reads its list of hosts from `files/news-sources.txt` while it is there, one address a line, in place of the built-in ones; addresses after a line `then` are the last resort. A local server works through `adb reverse` (debug builds allow plain http to 127.0.0.1). The documents must still be signed with a key the build holds. `adb logcat -s PollChecker SignedSources CheckedPictures` says what each host gave.

## Worth knowing

- A mistake leaves out that one announcement, never the others. A date or version the app cannot read hides it, rather than showing it early or for ever, so if one does not appear, check those first.
- Buttons and pictures take web addresses only. Use `https://`: phones refuse to load pictures over plain `http://`.
- Pictures are downloaded on the phone's connection when the announcement opens. Keep each one well under 1 MB.
- The app checks at most every six hours, so a change takes up to that long to reach phones. An apply reaches them through the gist without waiting for the other hosts: the newest copy wins wherever it is.
- Only phones with news or questions switched on fetch the document at all (Settings, Privacy and history, Questions and news). Announcements need News from InterTune on. Phones that had said yes to questions before news had its own switch have news on too.
- The first time a phone opens an announcement it sends its id, its title and the app version to InterTune's own counter, as `poll_view` with type `announcement`. That is the view count on the dashboard. Nothing else is sent. The first time a phone opens a year's Recap is counted the same way, with type `recap`, the id `recap-<year>` and the app version, but only with "Count this install" on, news switched on or not.
