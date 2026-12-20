# Zero Apps

App tracking and management for Android: installed apps with their sources, restore lists, APK backups, and GitHub updates.

Based on [AppShelf](https://github.com/Xtratter/appshelf) 1.38.3, commit `9232357fe716848fe9eaefffd0daf95051d455a4`.

## Build

```sh
./gradlew :app:assembleRelease
./gradlew :app:testDebugUnitTest
```

`keystore.properties` (not in git) holds the signing values. `targetSdk` must stay at 25: install detection depends on it.

## License

[GPL-3.0-or-later](LICENSE)
