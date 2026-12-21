# Zero Apps

Zero Apps shows all apps on your Android phone, where each app came from, and what changed. It also shows your complete Google Play library and the updates that Google Play has for your apps.

Based on [AppShelf](https://github.com/Xtratter/appshelf) 1.38.3, commit `9232357fe716848fe9eaefffd0daf95051d455a4`.

## Why Zero Apps

The Google Play Store leaves gaps in how it handles your apps. Zero Apps fills them.

**Disabled apps miss updates.** Android disables apps that you do not use often. The Play Store does not update disabled apps. When you open such an app again, it can be many versions old. Zero Apps shows updates for disabled apps too, and it can enable and update them for you.

**Turned-off auto-updates still show.** You can turn off auto-update for one app in the Play Store. That app still shows in the Play Store's update list, so **Update all** also updates it. Zero Apps lets you ignore an app or skip one version. Then you can update everything else safely with **Update selected**.

**A complete history.** The Event log records each install, update and removal, also when Zero Apps is closed.

**Notes for each version.** Notes help when you troubleshoot, develop, or compare apps to find the right one. For example, write why an app did not work for you, or that you want to try it from another source.

**A Play library that you can search.** The Play Store's list of your past apps is slow to scroll and has no useful search. With thousands of apps, an old app is hard to find if you remember only its icon or its purpose. Zero Apps shows your whole library in one list, with search, filters and sorting. Each item shows the date when your account got it. If you know that you bought an app about 4 years ago, sort by date and go to that year. The list includes all item types: apps, games, movies, TV seasons and episodes, books, in-app items, subscriptions, top-ups, Play credit, Play Points and vouchers. It shows what you spent in total, or for the types that you select.

## Contents

- [Why Zero Apps](#why-zero-apps)
- [Features](#features)
  - [App list](#app-list)
  - [Filters and sorting](#filters-and-sorting)
  - [App card and notes](#app-card-and-notes)
  - [Event log](#event-log)
  - [Updates](#updates)
  - [Play library](#play-library)
  - [Notifications](#notifications)
  - [What runs when](#what-runs-when)
  - [Look and settings](#look-and-settings)
  - [Languages](#languages)
- [Requirements](#requirements)
- [Privacy and security](#privacy-and-security)
- [Build](#build)
- [AI disclosure](#ai-disclosure)
- [License](#license)
- [Credits](#credits)

## Features

### App list

<p align="center"><img src="docs/screenshots/app-list.jpg" width="260" alt="The app list with the summary card, the slider and the filter chips"></p>

The main screen shows all installed apps, with their version, install date and source. The summary card shows the number of apps and the most common sources.

**Sources:** Google Play, F-Droid, Aurora Store, Obtainium, Galaxy Store, AppGallery, Amazon Appstore, GetApps, RuStore, APK file, Preinstalled, and other installers by name.

**Search:** finds names, package names and notes.

**Selection:** long-press a row to select several apps. Then share the list or uninstall the apps.

### Filters and sorting

- **Filters:** source, in or not in your Play library, Removed from Play, Abandoned (no release for 2 years) and Disabled.
- **Sort:** name, newest installed, last updated or largest APK.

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

Zero Apps asks Google Play for updates of the apps that Play installed. It asks every 30 minutes by default, and each time you open the app. You can change the interval in the menu. It registers with Play as your phone, so the answer is the same as in the Play Store.

- **Correct list:** Play sometimes has a second build of the same version. The Play Store does not offer it, so Zero Apps does not show it.
- **What's new:** shows the release notes, the size, the release date and new permissions.
- **Priority apps:** tap the star on a card. Priority apps show first and send one notification for each new version.
- **Ignore and skip:** ignore all updates of an app, or skip one version only. A skipped app shows again with the next version.
- **Deferred:** sometimes Play has no Update button yet, for example during a staged release. Then the app waits for one day or for the next version.

**Update for you:** tap **Update** on a row, or select several apps and tap **Update selected**.

1. Zero Apps opens the Play Store page of each app.
2. Zero Apps taps **Update**. For a disabled app, it taps **Enable** first.
3. A status line and a ring show the progress. You can stop the run.

<p align="center"><img src="docs/screenshots/update-run.webp" width="300" alt="A tour of Zero Apps, and then the update of 11 apps: it opens each Play Store page, taps Update and shows the progress"></p>

This recording shows a short tour of the app, the accessibility permission, and the update of 11 apps. Some parts are faster than in reality: the permission 2 times, the repeated Play Store pages 3 times, and the wait for the updates 16 times.

This needs the accessibility permission "Zero Apps update button". The service reads only the Play Store, and only during a run.

Zero Apps never downloads or installs an APK. The Play Store does the update.

### Play library

<p align="center"><img src="docs/screenshots/library.jpg" width="260" alt="The Play library sorted by newest first"> <img src="docs/screenshots/library-types.jpg" width="260" alt="The type filter of the Play library"></p>

The Play library shows all items that your Google account got on Google Play. This includes items from many years ago.

- Types: apps, games, movies, TV seasons and episodes, books, in-app items, subscriptions, top-ups, Play credit, Play Points and vouchers.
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

### What runs when

| Task | When it runs | Background |
|---|---|---|
| Event log | At once, when Android reports an install, update or removal | Yes |
| Background rescan | Optional, from every 30 minutes to once a day | Yes |
| Update check | Every 30 minutes by default. You can change the interval or turn it off in the menu. Also when you open the app if the last check is older than 15 minutes, and when you tap **Check now**. | Yes |
| Removed from Play and Abandoned check | Once a day, together with an update check | Yes |
| Play library sync | When you open the Play library and the last sync is older than one day. Also when you tap **Sync**, or when you choose an account. | No |
| Update for you | Only when you tap **Update** or **Update selected** | No |

The "In my Play library" filter uses the data of the last library sync.

### Look and settings

The menu at the top right has these items:

- **Event log**
- **Background rescan**
- **Update check:** how often the app checks for updates in the background, from every 30 minutes to once a day, or off.
- **Language:** English, German, Spanish, French, Brazilian Portuguese or Russian. All except English are [experimental](#languages). By default, the app uses the language of the phone. This item needs Android 13 or newer.
- **Theme:** Follow system, Dark, Light, AMOLED black or Graphite. Transparency is optional.
- **Vibration:** the strength and the method. Each choice plays a sample.
- **System apps:** show or hide them in the list.
- **About**

### Languages

Zero Apps is available in English, German, Spanish, French, Brazilian Portuguese and Russian. On Android 12, the app always uses the language of the phone.

**All languages except English are experimental.** Claude made the translations, and no native speaker has checked them. Some text can be wrong or too long for its place.

**Update for you** looks for the button text on the Play Store page. It is tested only with the Play Store in English. It also knows the button texts in the other five languages, but these are not tested. In all other languages, it cannot find the button.

If you have a problem with a language, please [open a support ticket](https://github.com/AbsoluteXYZero/ZeroApps/issues/new) on GitHub. Write which language you use and what is wrong. A screenshot helps.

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

### Google Play token

**What it is:** a sign-in token of the type `androidmarket`. The Play Store app uses the same type of token to talk to Google Play. Android's account system gives it to Zero Apps after you choose your account. Zero Apps never sees your password. On a fresh install, Google can first ask you to approve the access.

**What it gives access to:** only the Google Play store service, as your account. It gives no access to Gmail, Drive, Photos or other Google services. The token is not read-only, because it is the Play Store's own token type.

**How Zero Apps uses it:** only for read requests:

- Register the app with Google Play as a device.
- Read your library and your purchase history.
- Read app details: names, versions, release notes and icons.

Zero Apps never buys, installs, reviews or changes anything on your account.

**Where it is saved:** nowhere in Zero Apps. Android keeps the token in its account system. Zero Apps asks for it for each request and holds it in memory only. When Google rejects an old token, the app asks for a new one.

**If someone stole it:** as far as we know, a thief could do these things until the token expires:

- Read your Play library and your purchase history.
- Add free apps to your library.
- Post or delete Play reviews in your name.

A thief could not spend money, because Google asks for an extra confirmation for paid items. A thief could also not sign in to your Google account or change its password.

**Why the risk is low:**

- Zero Apps never writes the token to storage.
- Android isolates the memory of each app. Another app cannot read the token without root access or a serious Android security flaw.
- Zero Apps sends the token only to Google, and only over HTTPS.
- The token expires. Google limits its lifetime.

To stop the use of the token, tap **Sign out** in the Play library menu. To remove the access fully, uninstall Zero Apps.

### Virus scan

No security vendor on VirusTotal flagged the APK of release 1.0. [See the full VirusTotal report](https://www.virustotal.com/gui/file/2a1185bc5db166b6cfb83f5603bc2f5f523622cc98c58016501b62cfb4aeec16).

<p align="center"><a href="https://www.virustotal.com/gui/file/2a1185bc5db166b6cfb83f5603bc2f5f523622cc98c58016501b62cfb4aeec16"><img src="docs/screenshots/virustotal.jpg" width="520" alt="VirusTotal: 0 of 65 security vendors flagged Zero-Apps-1.0.apk"></a></p>

If you have doubts, scan the APK yourself. The SHA-256 of each APK is on its [release page](https://github.com/AbsoluteXYZero/ZeroApps/releases).

## Build

```sh
./gradlew :app:assembleRelease
./gradlew :app:testDebugUnitTest
```

- `keystore.properties` holds the signing values. It is not in git.
- `targetSdk` must stay at 25, because install detection needs it.

## AI disclosure

Zero Apps is an AI-assisted project. The developer built it with [Claude](https://claude.ai) by Anthropic.

- Claude aided in writing the new code: the code that merges the features of the three source apps, and the new features.
- Claude did not write the original code. That code comes from AppShelf, Installalogs and android-ui-kit.
- The developer checked the original code and had all unnecessary features and permissions removed. Then the developer directed each new feature and each change.
- The developer tested each build on a real phone, for correct behavior, safety and security.

The code from AppShelf, Installalogs and android-ui-kit is the work of their authors. The Credits section lists them with respect.

## License

Zero Apps is free software under the [GPL-3.0-or-later](LICENSE).

Modified by ZeroLabs, 2026. The git history and the `[ZeroLabs]` notes in the source show each change and its date.

## Credits

| Project | Author | License | Used for |
|---|---|---|---|
| [AppShelf](https://github.com/Xtratter/appshelf) 1.38.3 | Xtratter | [GPL-3.0-or-later](LICENSE) | The base of the app: the app list, the sources, the notes and the design |
| [Installalogs](https://github.com/seoulcodingcafe/Installalogs) | seoulcodingcafe | [GPL-3.0-or-later](LICENSE) | The event log, through the DeltaLog Zero fork |
| [android-ui-kit](https://github.com/Xtratter/android-ui-kit) 1.1 | Xtratter | [Apache-2.0](LICENSE-APACHE-2.0) | The files in `app/src/main/java/zeroapps/zerolabs/fyi/uikit` |
| [AppWatcher](https://github.com/anod/AppWatcher) | Alex Gavrishev | [CC BY-SA 3.0](http://creativecommons.org/licenses/by-sa/3.0/) | The idea for the Play library and the update check. Zero Apps contains no code from it. |

The code that connects to Google Play is new code. It uses the request format of the Play Store app, but no code from other projects.
