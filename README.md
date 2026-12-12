<p align="center">
  <img src="docs/images/magin-x-hero.webp" width="1440" alt="Magin X presents MaginCut for Android: Make the moment move. A mint mark and an illustrated Android editor over a mountain lake at dawn.">
</p>

<h1 align="center">MaginCut for Android</h1>

<p align="center">
  <strong>Cut, caption, and export on your phone.</strong><br>
  An open-source, local-first video studio from Magin X. Start with a clip, shape it on a multi-track timeline, and save the finished cut to your gallery.
</p>

<p align="center">
  <a href="https://github.com/Divinemaginmc/MaginCut/releases"><strong>Releases</strong></a> ·
  <a href="#studio-gallery">Gallery</a> ·
  <a href="#build-from-source">Build from source</a>
</p>

<p align="center"><sub>Android 10+ · Beta · Kotlin &amp; Jetpack Compose · Rust engine · AGPL-3.0-or-later</sub></p>

## Studio gallery

<p align="center">
  <a href="docs/images/magin-x-studio.webp"><img src="docs/images/magin-x-studio.webp" width="246" alt="Studio illustration: start a project, edit a photo, resume your latest draft, or open a quick tool."></a>
  <a href="docs/images/magin-x-timeline.webp"><img src="docs/images/magin-x-timeline.webp" width="246" alt="Timeline illustration: preview a vertical cut with frame controls, a named title, video clips, an audio waveform, and a timeline marker."></a>
  <a href="docs/images/magin-x-export.webp"><img src="docs/images/magin-x-export.webp" width="246" alt="Export illustration: choose MP4, GIF, or JPEG and set resolution, frame rate, and bitrate for video."></a>
</p>

<p align="center"><sub>Magin X artwork and interface illustrations based on the Android app, not device screenshots.</sub></p>

## What you can make

| Tool | What it does |
|:---|:---|
| **Start a cut** | Bring in videos and photos from your phone. Resume the last draft, search your projects, or jump straight into a tool. New videos start in **9:16**; switch aspect ratio any time. |
| **Edit frame by frame** | Trim and split, stack text and audio, set keyframes, and work with speed curves. Step a frame at a time, jump between cuts, or snap to named markers. Expand the tracks for more editing room. |
| **Give it a look** | Add filters, effects, transitions, overlays, stickers, or titles. Use thirds and safe-zone guides without baking them into the video. The optional **Logo reveal** is an editable clip, not a forced watermark. |
| **Work with voice and sound** | Make captions on-device, add a voice-over, or separate speech from background sound. Some tools download a model on first use. |
| **Save to the gallery** | Export **MP4**, a **GIF** loop, or the current frame as a **JPEG**. Pick resolution, frame rate, and bitrate for video. A failed gallery save can be retried without rendering the video again. |

## Install on Android

Check [MaginCut Releases](https://github.com/Divinemaginmc/MaginCut/releases) for a published `magincut-android-<version>.apk`. Release builds target ARM64 phones running Android 10 or later. If no APK is published yet, try a [test APK from Actions](magincut/README.md#test-apk-without-a-release-key) or [build from source](#build-from-source).

The Android install ID is `com.magin.cut` (`com.magin.cut.debug` for debug builds). Use the same signing key for in-place updates to keep access to your existing MaginCut drafts and preferences.

## Build from source

Use **JDK 21**, **Android SDK platform 37**, **NDK 29.0.14206865**, `rustup`, CMake, Make, Clang/libclang, and curl on Linux, macOS, or WSL. Allow at least 10 GB for the toolchain and native build. The repository pins the Rust and Gradle versions.

With `ANDROID_HOME` and `JAVA_HOME` set:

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

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. For release signing, device checks, and brand assets, see the [Android contributor notes](magincut/README.md).

## Credits and license

MaginCut builds on [CapCraft for Android](https://github.com/artcraft-android/capcraft-android) by the ArtCraft Team and contributors, and the [Concat engine](https://github.com/jub0t/concat) by Jareer Abdullah and contributors. MaginCut is an independent project.

Licensed under [AGPL-3.0-or-later](LICENSE). See [NOTICE](NOTICE), [the Android notices](src/crates/magincut-android/NOTICE.md), and [third-party notices](THIRD_PARTY_NOTICES.md).
