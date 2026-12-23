# InterTune on F-Droid

InterTune has been on [F-Droid](https://f-droid.org/packages/dev.skye.intertune/) since 16 October 2026. Issue [#14](https://github.com/ItzSkyeYT/InterTune/issues/14) asked for it, and [merge request 49229](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/49229) added it. This page says how it works now, then how it got there.

## How it works now

- **F-Droid publishes our own APK.** It builds the `v` tags in its recipe from source (one that another follows within a day or two can be skipped) and compares the result with the APK on the GitHub release. When they match byte for byte, the signature aside, it publishes ours, signed with our key. So installs from F-Droid and from GitHub update each other, and a version that doesn't match isn't published. Both builds run Gradle on Java 21: another Java gives another APK.
- **New versions come from the tags.** F-Droid's bot adds a new tag to the recipe by itself (`AutoUpdateMode: Version`, `UpdateCheckMode: Tags ^v`), within days, and a merge request on the day of the tag is quicker. The version then shows up after F-Droid's next build run.
- **It has everything the GitHub build has**, Last.fm, news and questions included. Their keys are in the committed `services.properties` and only work in an APK signed with our key, which F-Droid's is. A copy installed by an F-Droid client gets its updates there (`utils/InstallSource.kt`).
- **Its page shows our texts.** The description, the pictures and the changelog come from `fastlane/metadata/android` at the tag. A description holds 4,000 characters at most, and F-Droid cuts the rest. Its reviewers asked for every connection the app makes to be listed there, so a new one is added to `full_description.txt` in the same change.

## What every release has to do

- Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
- Write `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`. F-Droid shows exactly this file, so it is the changelog people read.
- Build and sign the APK from that commit, check that an unsigned build from another folder is the same, tag the commit `v<version>`, and put the APK on the GitHub release as `InterTune-<version>-core-release-<versionCode>.apk`, the name the recipe looks for.

## How it got there

Everything below was written in September 2026, before F-Droid took InterTune in. It is kept as a record, not as a to-do list.

## Where the repository already stood

Checked on 12 September 2026, against the published 0.10.7 apk and the tree it was built from.

- **Licence.** GPL-3.0, with the full text in `LICENSE` and an SPDX header on every file this fork wrote.
- **No proprietary dependencies.** Nothing from Google Play services, Firebase, billing or crash reporting, in the gradle files or in the apk.
- **No prebuilt binaries in the source.** `media/` is ignored and untracked; the only jar in git is the gradle wrapper's. The one native library, `libtaglib.so`, is built by the NDK from the C++ in the `taglib` submodule.
- **The build needs no secrets.** The Last.fm API key and the poll endpoints are in the committed `services.properties`, so a build from source is the published APK. They only work in an APK signed with the release key (`utils/BuiltInKeys.kt`), which F-Droid's reproducible build is.
- **The screen shots carry nobody's library.** They were taken on a second, clean install of the app, package `dev.skye.intertune` beside the maintainer's own `dev.skye.intertune.debug`, whose library is thirteen well-known albums added by hand. No playlists, no recommendations, no listening history belonging to anyone.
- **Store metadata is in the repository** at `fastlane/metadata/android/en-US`: title, short and full descriptions, an icon, seven phone screen shots, five tablet screen shots, and a changelog for the current version code.
- **Releases are tagged.** `v0.10.7` and the rest are real tags on the default branch, which is what a build recipe points at.
- **An F-Droid install already updates through F-Droid.** `utils/InstallSource.kt` recognises the F-Droid clients and Droidify and Neo Store; the in-app updater then stands aside and points at the F-Droid page instead of offering the GitHub apk.

The signing certificate of the GitHub builds, for anyone verifying an apk or pinning it:

```
SHA-256  69c6b5fbf1220a44206e8a3a098f41c78af7f94d2fa56eb3165ca40b9199a2a7
SHA-1    b2753483bb52715810360d1e08ce1ebbe22b1abc
CN=InterTune, OU=Development, O=skye.dev, C=FR
```

## IzzyOnDroid is not a route, and here is why

Their [app inclusion policy](https://izzyondroid.org/docs/general/AppInclusionPolicy/) rejects apps created fully or in part by generative AI, rejects what it calls vibe-coded apps outright, and says that a lack of transparency about it can move a project to rejected. Using a language model to research, debug or look something up is allowed; its output ending up in the code is not.

A large part of this fork's recent work was written that way, in the open, with the maintainer directing it. That is exactly what the policy excludes. There are two honest options and neither is a submission as things stand:

1. Do not apply. The f-droid.org route below has no such rule.
2. Apply and say so in the request. Expect it to be rejected, and treat the answer as theirs to give rather than something to word around.

What is not an option is applying and staying quiet about it. The policy asks for transparency by name, and a repository that finds out afterwards is entitled to feel misled.

Everything else IzzyOnDroid asks for is already true here: an OSI licence, sources on GitHub, fastlane metadata in the repository, a release with one signed apk under thirty megabytes, no trackers, no proprietary libraries, and an in-app updater that is opt-in and off until somebody says yes.

## The f-droid.org route

Their [inclusion policy](https://f-droid.org/docs/Inclusion_Policy/) says nothing about how the code was written. It asks that the app be free software, that it build from source on their infrastructure with a free toolchain, that it carry no proprietary tracking or advertising libraries, and that anything which downloads an executable be opt-in and explained. All four hold.

Checked against the published 0.10.7 apk, by reading its dex directly: no Firebase, no Crashlytics, no Play services, no AdMob, no Facebook, Flurry, Adjust, AppsFlyer, Sentry, ACRA or Matomo, no Play billing and no install referrer. Three native libraries, two of them AndroidX and the third `libtaglib.so`, built from the C++ in the taglib submodule.

1. Open a request for packaging at <https://gitlab.com/fdroid/rfp/-/issues/new> with the template. The text below is ready to paste.
2. Offer, and better still open, a merge request to fdroiddata with `docs/fdroid/dev.skye.intertune.yml` as `metadata/dev.skye.intertune.yml`. Their submission queue says in as many words that packaging it yourself and opening a merge request saves everyone time, and that an issue on its own guarantees nothing. The recipe in, which is a draft of `metadata/dev.skye.intertune.yml` in fdroiddata. It builds the `core` flavour, pulls submodules for taglib, and names an NDK.
3. The licence identifier is settled: `GPL-3.0-only`. The headers inherited from upstream say `GPL-3.0`, which SPDX deprecated because it does not say whether a later version may be used, and a fork cannot grant a permission its upstream never gave. The README says so in as many words. If OuterTune or InnerTune ever declare or-later, this follows them and the recipe changes with it.
4. Expect two questions. The native library, answered by it being built from source in the submodule. And the anti-feature, which is `NonFreeNet` because half of what the app does is talk to YouTube Music; declare it rather than argue.

Upstream OuterTune is already in fdroiddata, and its recipe is the best documentation there is for this build: it hits the same submodule on the same infrastructure. Two things it does that a first attempt would miss. It installs cmake by hand in a prebuild line, because taglib's CMakeLists demands 3.31.6 and the server does not carry it. And it keeps the taglib submodule out of the source scanner with `scandelete`. Both are copied here. It also declares `GPL-3.0-or-later` where this says only; that is worth raising with whoever reviews, since the parent reading or-later and the fork reading only is the kind of thing a packager will notice.

The NDK question is settled rather than left open. The taglib submodule pins `29.0.13113456`, which is new enough that the buildserver may not carry it, so the recipe names `28.2.13676358` (r28c) and rewrites the submodule's pin in a prebuild line. Tested on 12 September 2026: taglib built for all four ABIs, and the whole core release apk built with it, native library and all.

The `full` flavour's ffMetadataEx pins the same NDK. The recipe builds `core`, so it does not matter, but anybody switching the recipe to `full` has a second sed to write.

### The request, ready to paste

```
App name: InterTune
Package ID: dev.skye.intertune
Source: https://github.com/ItzSkyeYT/InterTune
Issue tracker: https://github.com/ItzSkyeYT/InterTune/issues
Releases: https://github.com/ItzSkyeYT/InterTune/releases (tagged vX.Y.Z, one signed apk each)
License: GPL-3.0-only
Categories: Multimedia
Anti-Features: NonFreeNet

InterTune is a local music player and YouTube Music client for Android. It is a
fork of OuterTune, which is a fork of InnerTune, and it credits both. It plays
local files (MP3, OGG, FLAC and more, read with its own tag extractor), plays
and downloads from YouTube Music, shows synced lyrics, and keeps its
recommendations on the device.

It builds with gradle from the tag, needs no keys or secrets, and has no
proprietary dependencies: no Play services, no Firebase, no analytics library.
The Last.fm login and the occasional in-app question both read their
credentials from local.properties, which is not in the repository, so a build
from source simply does not offer them.

The one native library, libtaglib.so, is built by the NDK from the C++ in the
taglib submodule.

The in-app update check is opt-in, off until the user says yes during setup,
and it disables itself entirely when the app was installed by an F-Droid
client, pointing at the F-Droid page instead.

A build recipe is drafted at
https://github.com/ItzSkyeYT/InterTune/blob/visionos-fix/docs/fdroid/dev.skye.intertune.yml
```

## What happened to the first request, 12 September 2026

Posted as <https://gitlab.com/fdroid/rfp/-/work_items/4387> and closed by `fdroid-bot` six minutes later. The labels it left say why: `in-fdroiddata`, and `com.dd3boh.outertune`. That is upstream's package, already in F-Droid, and it is not what this app installs as. The bot read the `namespace` in `app/build.gradle.kts`, which the fork inherited along with the package structure, rather than the `applicationId` two lines below it, which is `dev.skye.intertune`.

The reply is in `docs/fdroid/rfp-reply.md`: the correction, the evidence from the published apk, and an offer to bring a merge request instead. Worth knowing for later: the namespace and the application id disagreeing will confuse more than one tool. Renaming the namespace touches every generated `R` and `BuildConfig` reference in the app, so it is a day's careful work rather than a line, but it is the real fix and it is worth doing before the next store or repository looks at this.

## Opening the merge request to fdroiddata

Their submission queue says it plainly: packaging it yourself and opening a merge request saves everyone a lot of time, and an issue on its own guarantees nothing. This is that, step by step. Nothing here needs anything from the InterTune repository except the one file.

1. **Fork fdroiddata** at <https://gitlab.com/fdroid/fdroiddata> in the browser. It is large; a shallow clone is fine.

   ```bash
   git clone --depth 1 https://gitlab.com/<your-gitlab-user>/fdroiddata.git
   cd fdroiddata
   git checkout -b dev.skye.intertune
   ```

   They ask that the branch be named after the app id, which is what that is.

2. **Add the one file.** It goes in `metadata`, named after the application id exactly.

   ```bash
   cp ~/projects/intertune/InterTune/docs/fdroid/dev.skye.intertune.yml metadata/dev.skye.intertune.yml
   ```

   Drop the commented Binaries and AllowedAPKSigningKeys lines at the bottom, and the long comment header if it reads as noise beside the other files. The rest is meant to stay.

3. **Check it, if fdroidserver is installed.** `pipx install fdroidserver` gets it. None of this is required to open the merge request, and their CI runs the same checks, but finding a problem locally is faster than finding it in a pipeline.

   ```bash
   fdroid readmeta                      # does the file parse
   fdroid rewritemeta dev.skye.intertune # their own formatting, applied
   fdroid lint dev.skye.intertune       # warnings
   fdroid build -v -l dev.skye.intertune # the real test: does it build
   ```

   The build one is the whole point and takes a while. It needs their buildserver or a local android SDK with the NDK and cmake the recipe names.

4. **Commit and push.**

   ```bash
   git add metadata/dev.skye.intertune.yml
   git commit -m "New app: InterTune"
   git push origin dev.skye.intertune
   ```

5. **Watch your fork's CI.** GitLab runs their pipeline on the push. If it fails, the log says which check, and the fix is usually one line of metadata.

6. **Open the merge request** against `fdroid/fdroiddata`, fill in their template, and link the request for packaging issue so the two are tied together. Then answer questions; commits get squashed when it is merged.
