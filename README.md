# Zero Apps

Zero Apps shows all apps on your Android phone, where each app came from, and what changed. It also shows your complete Google Play library and the updates that Google Play has for your apps.

Based on [AppShelf](https://github.com/Xtratter/appshelf) 1.38.3, commit `9232357fe716848fe9eaefffd0daf95051d455a4`.

## Contents

- [Features](#features)
  - [App list](#app-list)
  - [Filters and sorting](#filters-and-sorting)
  - [App card and notes](#app-card-and-notes)
  - [Event log](#event-log)
  - [Updates](#updates)
  - [Play library](#play-library)
  - [Notifications](#notifications)
  - [Look and settings](#look-and-settings)
- [Requirements](#requirements)
- [Privacy and security](#privacy-and-security)
- [Build](#build)
- [License](#license)
- [Credits](#credits)

## Features

### App list

<p align="center"><img src="docs/screenshots/app-list.jpg" width="260" alt="The app list with the summary card, the slider and the filter chips"></p>

The main screen shows all installed apps in alphabetical groups. Each row shows:

- The icon, the name and the package name.
- The version and the install date.
- The source.

**Summary card:** shows the number of apps and the most common sources. Its two buttons open the Event log and the Play library.

**Sources:** Zero Apps shows which app installed each app.

| Source | Meaning |
|---|---|
| A store name | Google Play, F-Droid and its clients, Aurora Store, Obtainium, Galaxy Store, AppGallery, Amazon Appstore, GetApps or RuStore installed the app. |
| APK | The app came from an APK file. "APK · via Chrome" also names the app that opened the file. |
| Preinstalled | The phone maker installed the app, and you can remove it. |
| Other installer | An installer that is not in this list. The row shows its name. |
| Unknown | Android has no record of the installer. |

**Search:** tap the bar at the top. The search finds names, package names and notes.

**Selection:** long-press a row to select several apps. Then do one of these:

- Share the list as text, with your notes.
- Uninstall the apps. Android asks you to confirm each one.

**Fast scroll:** drag the right edge of the list to move through it quickly. Only the outer edge does this, so a normal scroll does not jump.

### Filters and sorting

The chips below the summary filter the list. A chip shows only when it has apps.

| Filter | Shows |
|---|---|
| A source, for example Google Play or APK | Apps from that source |
| In my Play library | Apps that your Google account owns on Google Play |
| Not in my Play library | Apps that your Google account does not own |
| Removed from Play | Installed apps that have no page on Google Play now |
| Abandoned | Installed apps with no release on Google Play for 2 years or more |
| Disabled | Apps that are turned off on the phone |

- You can use a source filter, a library filter and one of the last three filters together.
- Long-press a chip to see what it does.

**Sort:** the first chip sets the order of the list.

| Order | Groups | Row shows |
|---|---|---|
| Name A to Z | First letter | Install date |
| Newest installed | Month | Install date |
| Last updated | Month | Update date |
| Largest APK | None | Size of the APK files |

### App card and notes

<p align="center"><img src="docs/screenshots/card.jpg" width="260" alt="The card of one app with its details, notes and actions"></p>

Tap an app to open its card. The card shows:

- The source, the installer and the version.
- The install date and the update date.
- The Play library details: since when your account owns the app, and its price.
- "No longer available" if Google Play removed the app.
- The date of the last release, if the app is abandoned.
- A waiting update: the new version, the release notes, the size, the release date and new permissions.

The card buttons do these actions:

- Open the app, its Play Store page or its Android settings.
- Copy the package name.
- Show the history of the app in the Event log.
- Uninstall the app.

**Notes:** you can add notes to each app. Each note belongs to one version of the app.

- Use notes for information such as the account that an app uses, or the settings to change after an install.
- The list row shows the start of the newest note.
- The search also finds text in notes.

### Event log

<p align="center"><img src="docs/screenshots/event-log.jpg" width="260" alt="The Event log with installs and updates"></p>

The Event log records each install, update and removal. Each entry shows the old and new version, the source and the time.

- Android reports each change at once, so the log is complete also when Zero Apps is closed.
- You can filter the log by event type.
- You can search by name, package, version or file hash.
- Each entry keeps a hash of the APK file. Compare it with the hash that the developer publishes.

**Background rescan:** this optional scan reads all APK files again. It also finds a file that changed without a new version. You can set it from every 30 minutes to once a day.

### Updates

<p align="center"><img src="docs/screenshots/updates.jpg" width="260" alt="The updates list with the time of the last check"></p>

The slider below the summary switches between **All apps** and **Updates**.

Zero Apps asks Google Play for updates of the apps that Play installed. It asks every 30 minutes and each time you open the app. It registers with Play as your phone, so the answer is the same as in the Play Store.

- **Correct list:** Play sometimes has a second build of the same version. The Play Store does not offer it, so Zero Apps does not show it.
- **What's new:** shows the release notes, the size, the release date and new permissions.
- **Priority apps:** tap the star on a card. Priority apps show first and send one notification for each new version.
- **Ignore and skip:** ignore all updates of an app, or skip one version only. A skipped app shows again with the next version.
- **Deferred:** sometimes Play has no Update button yet, for example during a staged release. Then the app waits for one day or for the next version.

**Update for you:** tap **Update** on a row, or select several apps and tap **Update selected**.

1. Zero Apps opens the Play Store page of each app.
2. Zero Apps taps **Update**. For a disabled app, it taps **Enable** first.
3. A status line and a ring show the progress. You can stop the run.

This needs the accessibility permission "Zero Apps update button". The service reads only the Play Store, and only during a run.

Zero Apps never downloads or installs an APK. The Play Store does the update.

### Play library

<p align="center"><img src="docs/screenshots/library.jpg" width="260" alt="The Play library sorted by newest first"> <img src="docs/screenshots/library-types.jpg" width="260" alt="The type filter of the Play library"></p>

The Play library shows all items that your Google account got on Google Play. This includes items from many years ago.

- Types: apps, games, movies, TV seasons and episodes, books, in-app items and subscriptions.
- Filters: type, paid or free, installed or not installed.
- Sort: date added, last purchase, name, creator, price or number of purchases.
- Search: name, creator or package.
- Totals: the number of items and the money that you spent.

The first sync of a large library takes 1 to 2 minutes. Later syncs are faster.

### Notifications

| Notification | When |
|---|---|
| App changes | An app is installed, updated or removed. |
| Updates of priority apps | A priority app has a new version. One notification for each version. |
| Apps removed from Play | Google Play removes an installed app. One notification for each app. |
| Scan progress | A background rescan or a library sync runs. |

### Look and settings

The menu at the top right has these items:

- **Event log**
- **Background rescan**
- **Theme:** Follow system, Dark, Light, AMOLED black or Graphite. Transparency is optional.
- **Vibration:** the strength and the method. Each choice plays a sample.
- **System apps:** show or hide them in the list.
- **About**

## Requirements

- Android 12 or newer.
- A Google account on the phone, for the updates and the Play library. You choose it in the Android account picker. Zero Apps never sees your password.

The app targets Android SDK 25 on purpose. Above SDK 25, Android does not send install and removal events to closed apps. The Event log would then miss changes.

## Privacy and security

- Zero Apps has no ads, no analytics and no server of its own. It connects only to Google Play.
- Zero Apps stores no password, no cookie and no sign-in token.
- Android gives the app a token for each request. The app keeps the token in memory only.
- The app saves the values that Play gives it when it registers as a device. These values identify the phone to Play. They cannot sign in to your account. The Android backup does not include them.
- All connections use HTTPS. The app blocks unencrypted connections.

## Build

```sh
./gradlew :app:assembleRelease
./gradlew :app:testDebugUnitTest
```

- `keystore.properties` holds the signing values. It is not in git.
- `targetSdk` must stay at 25, because install detection needs it.

## License

Zero Apps is free software under the [GPL-3.0-or-later](LICENSE).

Modified by ZeroLabs, 2026. The git history and the `[ZeroLabs]` notes in the source show each change and its date.

## Credits

| Project | Author | License | Used for |
|---|---|---|---|
| [AppShelf](https://github.com/Xtratter/appshelf) 1.38.3 | Xtratter | [GPL-3.0-or-later](LICENSE) | The base of the app: the app list, the sources, the notes and the design |
| [Installalogs](https://github.com/seoulcodingcafe/Installalogs) | seoulcodingcafe | [GPL-3.0-or-later](LICENSE) | The event log, through the DeltaLog Zero fork |
| [android-ui-kit](https://github.com/Xtratter/android-ui-kit) 1.1 | Xtratter | [Apache-2.0](LICENSE-APACHE-2.0) | The files in `app/src/main/java/zeroapps/zerolabs/fyi/uikit` |

The code that connects to Google Play is new code. It uses the request format of the Play Store app, but no code from other projects.

The Play library and the update check were inspired by [AppWatcher](https://github.com/anod/AppWatcher) by Alex Gavrishev. Zero Apps contains no code from it.
