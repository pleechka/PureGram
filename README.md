# PureGram for Android

A fork of the official [Telegram for Android](https://github.com/DrKLO/Telegram), version 13.4.6. It is an unofficial
client and is not affiliated with Telegram. The iPhone version is on the branch
[main](https://github.com/pleechka/PureGram).

**State: preparation.** The app has its own name, application id, icon and keys. PureGram's functions are not in it yet;
the order in which they come is in [PLAN.ru.md](PLAN.ru.md) (Russian).

## Build on GitHub

**Actions → Build PureGram APK** on the main branch builds this branch and puts the APK into a draft release. It takes
the secrets `TELEGRAM_API_ID` and `TELEGRAM_API_HASH` ([my.telegram.org](https://my.telegram.org)). To let a new APK
install over the old one, add your own signing key: `ANDROID_KEYSTORE` (the file in base64),
`ANDROID_KEYSTORE_PASSWORD` and `ANDROID_KEY_ALIAS`. Do not publish the draft: the keys can be read out of any APK.

## Build on a computer

Android Studio 2025.1.4, Android SDK 36, NDK 27.2.12479018, CMake 3.22.1, JDK 17.

1. `git clone --branch android --recursive --shallow-submodules https://github.com/pleechka/PureGram.git`
2. Put your keys into `local.properties`: `PUREGRAM_API_ID=…` and `PUREGRAM_API_HASH=…`.
3. `./gradlew :TMessagesProj_App:assembleAfatRelease`

`PUREGRAM_ABIS` in `gradle.properties` sets the processors: only 64-bit ARM by default, which every phone of the last
years has.

## Optional

- **Push notifications** need a Firebase project with the application id `org.puregram.android`: put its
  `google-services.json` into `TMessagesProj_App` and add the project's key to your app on my.telegram.org. Without it
  the app keeps its own connection in the background.
- **Maps** need a Google Maps key in the variable `PUREGRAM_MAPS_KEY`.

## Updating to a new Telegram

The branch `android-upstream` holds the unchanged official sources, one commit for each version. Commit the next version
there and merge that branch into `android`.

## License

GNU GPL version 2 or later, see [LICENSE](LICENSE). Based on Telegram for Android, © Nikolai Kudashov, changed since
December 2026.
