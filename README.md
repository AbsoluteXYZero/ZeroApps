# Zero Apps

App tracking and management for Android: installed apps with their sources, and a history of changes.

Based on [AppShelf](https://github.com/Xtratter/appshelf) 1.38.3, commit `9232357fe716848fe9eaefffd0daf95051d455a4`.

## Build

```sh
./gradlew :app:assembleRelease
./gradlew :app:testDebugUnitTest
```

`keystore.properties` (not in git) holds the signing values. `targetSdk` must stay at 25: install detection depends on it.

## License

Zero Apps is free software under the [GPL-3.0-or-later](LICENSE).

Modified by ZeroLabs, 2026. The git history and the `[ZeroLabs]` notes in the source show each change and its date.

## Credits

| Project | Author | License | Used for |
|---|---|---|---|
| [AppShelf](https://github.com/Xtratter/appshelf) 1.38.3 | Xtratter | [GPL-3.0-or-later](LICENSE) | The base of the app: the app list, the sources, the notes and the design |
| [Installalogs](https://github.com/seoulcodingcafe/Installalogs) | seoulcodingcafe | [GPL-3.0-or-later](LICENSE) | The event log, through the DeltaLog Zero fork |
| [android-ui-kit](https://github.com/Xtratter/android-ui-kit) 1.1 | Xtratter | [Apache-2.0](LICENSE-APACHE-2.0) | The files in `app/src/main/java/zeroapps/zerolabs/fyi/uikit` |

The code that talks to Google Play is new code. It uses the request format of the Play Store app, but no code from other projects.

The Play library and the update check were inspired by [AppWatcher](https://github.com/anod/AppWatcher) by Alex Gavrishev. Zero Apps contains no code from it.
