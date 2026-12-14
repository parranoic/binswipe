# BinSwipe

I got tired of simple utility apps that come with a subscription and a long list of “partners.” I just wanted to clear out my camera roll, so I built the first version in about two hours with ChatGPT, then tested it on real Android phones.

BinSwipe is a free Android app for sorting photos and videos. It works offline and has no ads, accounts, subscriptions, or tracking. The app does not upload your media. An optional update check contacts GitHub only when you tap it.

## Download

Get the signed APK from the [latest GitHub release](https://github.com/parranoic/binswipe/releases/latest).

## Screenshots

<a href="docs/screenshots/01-library.png"><img src="docs/screenshots/01-library.png" width="270" alt="BinSwipe library showing device storage and two sample albums"></a>

Library screen captured on a Galaxy S7 Edge using a [demo library](docs/screenshots/README.md).

## How it works

- Swipe right to keep a photo or video. Swipe left to add it to the review queue. You can also use the buttons, skip an item, or undo a decision.
- Check the queue before moving anything to the recycle bin. Android 11 and later use Android’s system bin. Android 6–10 use a local bin when storage allows a reversible move.
- The bulk recycle-bin action stays above the list while you scroll.
- On tablets, albums and bin items can fill additional columns, and the swipe viewer keeps controls beside the preview when space allows.
- In Settings, **Check for updates** compares your installed version against GitHub and opens a newer release in your browser when available.
- Permanent deletion is a separate, confirmed action in the recycle bin. Back up files you want to keep. Permanent deletion cannot be undone.

## Build from source

Open the project in Android Studio with JDK 17 or newer and the Android 17 (API 37.0) platform installed. The app supports Android 6.0 and newer. The first build can download Gradle and dependencies.

On Windows, run `build.bat`. On macOS or Linux, run `./gradlew :app:assembleDebug`. The development APK is written to `app/build/outputs/apk/debug/app-debug.apk`. On Windows, `install.bat` installs it on an authorized ADB device.

## Device testing

- **Galaxy S7 Edge · Android 8** — Swipes, Undo, video controls, queue persistence across rotation and restart, byte-for-byte restoration, and permanent deletion of disposable media.
- **Galaxy Note 10 · Android 12** — System recycle bin, cancel and retry, and confirmed permanent deletion of a disposable photo.
- **Galaxy Z Flip 7 · Android 17** — Install, launch, disclaimer, and recycle-bin navigation. The smoke test left device media and permissions untouched.

- **Galaxy Tab S7 FE · Android 14** — Two-pane viewer in portrait and landscape, review state through rotation, and the pinned bulk action with 240 disposable bin entries. The update check showed its retry state when the tablet could not resolve GitHub.

## License

Fork it, fix it, make it your own. The source is available under the PolyForm Noncommercial License 1.0.0, which permits noncommercial use, modification, and redistribution under its terms.

See [LICENSE](LICENSE) and [third-party notices](THIRD_PARTY_NOTICES.md).
