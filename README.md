<p align="center">
  <img src="docs/images/magincut.svg" alt="MaginCut logo" width="100">
</p>

<h1 align="center">MaginCut for Android</h1>

<p align="center"><strong>Make the moment move.</strong><br>
A local-first video editor for Android, built with Kotlin, Jetpack Compose, and the Concat Rust engine.</p>

## What’s in MaginCut

- **Studio:** a new Android launcher icon, animated cold start, quick access to the last edit, searchable creator tools, and draft search and filters.
- **Precision editing:** frame stepping, frame-aligned split and trim, and jumps between main-track cuts. Expand the timeline for more track space without changing zoom. Add named timeline markers, jump to them, and snap clip edges to them. Marker edits are saved with the project and support undo and redo.
- **Framing and brand:** new video projects keep a **1080 × 1920** canvas on import. Change it using the aspect chip. Thirds and safe-zone guides are preview only. Find **Logo reveal** under Text or tool search to insert an optional 2.6-second animated intro or outro. Nothing is added automatically.
- **Existing editor tools:** multi-track text, audio and overlays, keyframes, speed curves, filters, effects, transitions, captions, stabilization, and background removal. Tools that need a model may download it the first time you use them.
- **Export:** MP4, GIF, or a JPEG of the current frame. Choose size and, for video, frame rate and bitrate before rendering. Exports save to the `MaginCut` album in Movies or Pictures. If a video or GIF renders successfully but the gallery write fails, retry the save without rendering it again.

The Android application ID stays `com.magin.cut` (`com.magin.cut.debug` for debug builds). An update signed with the same key can keep earlier MaginCut drafts and preferences. The app still installs separately from the upstream Android app and cannot read that app’s private drafts.

## Build the Android app

Requires **Android 10 or later** to run. To build from source on Linux or macOS (WSL on Windows), install JDK 21, the Android SDK platform 37 and NDK `29.0.14206865`, `rustup`, CMake, Make, Clang/libclang, and curl. Allow at least 10 GB for the toolchain and native build. The repository pins the Rust and Gradle versions.

With `ANDROID_HOME` pointed at the SDK and `JAVA_HOME` at your JDK:

```sh
cd src
rustup target add aarch64-linux-android
cargo install cargo-ndk --version 4.1.2 --locked
scripts/ffmpeg-mobile.sh aarch64-linux-android
scripts/sherpa-mobile.sh aarch64-linux-android
eval "$(scripts/mobile-env.sh aarch64-linux-android)"
cd crates/magincut-android/android
./gradlew assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on an ARM64 Android device. `./gradlew assembleRelease` uses the existing native release pipeline. See the [Android QA checklist](magincut/README.md) for device checks, unit tests, and how to regenerate the bundled logo clips.

## Credits and license

MaginCut is based on [CapCraft for Android](https://github.com/artcraft-android/capcraft-android) by the ArtCraft Team and contributors, and [Concat](https://github.com/jub0t/concat) by Jareer Abdullah and contributors. The original screenshots in `docs/images` are historical CapCraft references, not current MaginCut screenshots.

Licensed under [AGPL-3.0-or-later](LICENSE). See [NOTICE](NOTICE), [the Android notices](src/crates/magincut-android/NOTICE.md), and [third-party notices](THIRD_PARTY_NOTICES.md). MaginCut is not affiliated with or endorsed by ByteDance or CapCut.
