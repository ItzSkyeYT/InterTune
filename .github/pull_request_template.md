<!--
Thank you for this! A small, tested pull request that does one thing is the easiest to merge.
CONTRIBUTING.md has the details, and Discord is the place to ask before something bigger:
https://discord.gg/68jmqhMjXk

Out of scope: rebases onto newer upstream, and redesigns of the portrait player, whose buttons keep
their places. Glass stays on floating controls: not on song rows, grids, artwork, the lyrics body or
the tablet nav rail. Translations go through Weblate: https://hosted.weblate.org/engage/intertune/

Keep InterTune's name, icon, app ID, version and services, and don't add an APK: the fork rules
aren't for pull requests.

Delete any section below that does not apply rather than leaving it empty.
-->

## What this changes, and why

<!-- Bullets or prose. Say what a user would notice, and what problem it solves. -->

<!-- One "Fixes #123" per line so GitHub closes each on merge. Delete the line if no issue applies. -->
Fixes #

## Before and after

<!--
UI changes only; delete this section otherwise. For anything animated, gesture-driven or inside the
landscape player, record a video rather than taking a screenshot: two defects in our own
landscape work were invisible in a still.
-->

| Before | After |
| --- | --- |
|  |  |

## Built and tested

<!-- Building it and running it is the one thing genuinely required. Build setup is in the README:
https://github.com/ItzSkyeYT/InterTune#building -->

- Device used for testing: 
- Android version used for testing:
- Variant built: <!-- coreDebug, coreRelease, fullDebug, ... -->
- What you did to convince yourself it works:
- [ ] Ran all of the tests and validated that nothing is broken

## Scope

<!-- Leave a box unticked and say why if it doesn't fit: an explained exception is fine, a silent one
is not. -->

- [ ] Stays on the `v0.10.1` base: no rebase onto newer upstream, no `lite` branch behaviour
- [ ] Leaves the portrait player alone, or is deliberately about portrait
- [ ] Any new user-facing strings are in `strings-ot.xml`
- [ ] No drive-by refactors riding along
- [ ] If ported from upstream or another fork, the original is credited above

---

Commits may be squashed or rebased on merge, and conflicts may be resolved for you. Say so here if
you would rather do that yourself.
