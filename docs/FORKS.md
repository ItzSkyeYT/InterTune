# Forks of InterTune

These rules are for sharing your own version of InterTune. If you only forked it to send us a pull request, they don't apply: keep InterTune's name, icon, app ID, version and services, and don't add an APK.

InterTune is GPL-3.0: you may fork it, change it and share it. These rules are not optional, and they apply before you share a single build.

1. **Rename it.** Your fork gets its own name and its own icon everywhere: the app, the repository, the README and any store listing. "InterTune" and its logo stay with this app.
2. **Change the app ID.** Replace `dev.skye.intertune` with your own `applicationId` in your first commit. A build that installs as InterTune gets mistaken for it and breaks people's updates.
3. **Cut InterTune's services.** The update check, news and questions, install counts, Report a problem, the share page, the invite links of Listen together, the Discord, the translation project and the donors list belong to InterTune. Point them at your own or remove them. A build not signed with InterTune's key switches them off by itself, except the invite links: change `ROOM` in `AddressBook.kt`, and the `intertune.app` links in `AndroidManifest.xml`.
4. **Your users are yours.** Keep Issues turned on in your repository and give a way to reach you, such as an email address or a Discord, so your users can report problems to you. Bug reports, questions and support for your fork go to you, never to InterTune.
5. **Credit and licence.** Say plainly that your fork is based on InterTune and OuterTune, keep GPL-3.0 and every copyright notice, and publish the full source of every build you share.

A fork that keeps InterTune's name, icon, app ID or services after being told about these rules will be reported to GitHub.
